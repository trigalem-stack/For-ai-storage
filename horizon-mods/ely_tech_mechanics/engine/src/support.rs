//! Shared machinery: settings, dimensions, block reads and writes, the learned
//! block-state-id table, and the tick budget the three mechanics share.
//!
//! # What a trait mod can and cannot see
//!
//! Horizon's `mod_api::Host` is deliberately narrow. It hands out **names**
//! (`Host::block`, `Host::block_property`, `Host::setting`) and writes by name
//! (`Host::edit_blocks`, whose palette is what `/setblock` takes), but it has no
//! name↔id conversion: there is no `Host::block_state_id`, no
//! `Host::block_state_string`, and `mod_api` re-exports the `BlockStateId` *type*
//! without the `BlockRegistry` that could resolve it. A trait mod therefore cannot
//! turn an id into a block name.
//!
//! The level hooks (`Hooks::piston_move`, `Hooks::random_tick`,
//! `Hooks::update_shape`, `Hooks::block_changed`) hand out `BlockStateId`s and no
//! `Host`. So the mod **learns** the ids it cares about: whenever a level hook
//! reports an id at a position, the position is queued, and the first time a hook
//! with a `Host` runs afterwards (`Hooks::level_tick_post`), the block's name is
//! read and bound to the id. Ids are process-wide, so one table serves every
//! world. A position whose id the mod has not learnt yet is skipped — the
//! mechanically correct degradation, and one a duper fills within a tick or two
//! because every piston move is preceded by shape and neighbour updates.
//!
//! # Writes
//!
//! All writes go through [`put`]: `Host::edit_blocks` with a one-block run. That
//! takes the state exactly as a command writes it, works in any dimension
//! (`Host::run_command`'s server source is always the overworld), and never drops
//! items the way `/setblock … destroy` or `Level.destroyBlock` would. Vanilla's own
//! `removeBlock` for a piston head does not drop either, so deleting through
//! `put(…, "minecraft:air")` is the same event with the same absence of loot.

use std::collections::HashMap;
use std::sync::Mutex;

use horizon_client::mod_api::*;

/// What the mod may do: Options > Mods (`Host::on`) plus the per-mechanic
/// switches `/elytech` writes through `Host::set_setting`.
#[derive(Clone, Debug)]
pub struct Config {
    /// The whole mod, from Options > Mods.
    pub enabled: bool,
    /// Carpet duping (mechanic 1).
    pub carpets: bool,
    /// The dead-coral-fan TNT duper (mechanic 2).
    pub tnt: bool,
    /// The headless piston (mechanic 3).
    pub headless: bool,
    /// `/elytech` answers in chat and a small HUD line.
    pub verbose: bool,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            enabled: true,
            carpets: true,
            tnt: true,
            headless: true,
            verbose: false,
        }
    }
}

impl Config {
    /// Reads the settings: `Host::on` for the world's switch,
    /// `Host::setting(MOD_ID, key)` for each mechanic (a string, the settings
    /// file's own shape). A missing key keeps its default.
    pub fn read(host: &dyn Host) -> Self {
        let flag = |key: &str, default: bool| match host.setting(super::MOD_ID, key) {
            Some(value) => !matches!(
                value.trim().to_ascii_lowercase().as_str(),
                "false" | "off" | "0" | "no"
            ),
            None => default,
        };
        Self {
            enabled: host.on(super::MOD_ID),
            carpets: flag("carpets", true),
            tnt: flag("tnt", true),
            headless: flag("headless", true),
            verbose: flag("verbose", false),
        }
    }

    /// Writes one switch back, so it survives a restart like any mod setting.
    pub fn write(host: &mut dyn Host, key: &str, on: bool) {
        host.set_setting(super::MOD_ID, key, if on { "true" } else { "false" });
    }

    /// Whether `key` (`carpets`, `tnt`, `headless`, `verbose`) is on. `None` for
    /// an unknown key.
    pub fn get(&self, key: &str) -> Option<bool> {
        match key {
            "carpets" => Some(self.carpets),
            "tnt" => Some(self.tnt),
            "headless" => Some(self.headless),
            "verbose" => Some(self.verbose),
            _ => None,
        }
    }

    /// Sets one switch in place; `false` for an unknown key.
    pub fn set(&mut self, key: &str, on: bool) -> bool {
        match key {
            "carpets" => self.carpets = on,
            "tnt" => self.tnt = on,
            "headless" => self.headless = on,
            "verbose" => self.verbose = on,
            _ => return false,
        }
        true
    }
}

/// The three vanilla dimensions, as a value to key state by.
///
/// The level hooks report a [`LevelDimension`] and the `Host` hooks a dimension id
/// (`"minecraft:overworld"`); both become a `Dim`, so no `&'a str` from an event
/// is ever stored.
#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum Dim {
    Overworld,
    Nether,
    End,
}

impl Dim {
    /// The id every `Host` helper takes.
    pub fn id(self) -> &'static str {
        match self {
            Dim::Overworld => "minecraft:overworld",
            Dim::Nether => "minecraft:the_nether",
            Dim::End => "minecraft:the_end",
        }
    }

    /// A dimension id as a `Host` hook reported it.
    pub fn parse(text: &str) -> Option<Self> {
        match text {
            "minecraft:overworld" => Some(Dim::Overworld),
            "minecraft:the_nether" => Some(Dim::Nether),
            "minecraft:the_end" => Some(Dim::End),
            _ => None,
        }
    }
}

impl From<LevelDimension> for Dim {
    fn from(dimension: LevelDimension) -> Self {
        match dimension {
            LevelDimension::Overworld => Dim::Overworld,
            LevelDimension::Nether => Dim::Nether,
            LevelDimension::End => Dim::End,
        }
    }
}

/// Every block name the mod looks for. Interned once, so a name learnt from the
/// world is a `&'static str` the rest of the mod can compare with `==`.
pub const INTERESTING: &[&str] = &[
    // Mechanic 1
    "minecraft:white_carpet",
    "minecraft:orange_carpet",
    "minecraft:magenta_carpet",
    "minecraft:light_blue_carpet",
    "minecraft:yellow_carpet",
    "minecraft:lime_carpet",
    "minecraft:pink_carpet",
    "minecraft:gray_carpet",
    "minecraft:light_gray_carpet",
    "minecraft:cyan_carpet",
    "minecraft:purple_carpet",
    "minecraft:blue_carpet",
    "minecraft:brown_carpet",
    "minecraft:green_carpet",
    "minecraft:red_carpet",
    "minecraft:black_carpet",
    "minecraft:slime_block",
    "minecraft:honey_block",
    // Mechanic 2
    "minecraft:tnt",
    "minecraft:dead_tube_coral_fan",
    "minecraft:dead_brain_coral_fan",
    "minecraft:dead_bubble_coral_fan",
    "minecraft:dead_fire_coral_fan",
    "minecraft:dead_horn_coral_fan",
    "minecraft:dead_tube_coral_wall_fan",
    "minecraft:dead_brain_coral_wall_fan",
    "minecraft:dead_bubble_coral_wall_fan",
    "minecraft:dead_fire_coral_wall_fan",
    "minecraft:dead_horn_coral_wall_fan",
    // Mechanic 3, and the vocabulary the others reason with
    "minecraft:piston",
    "minecraft:sticky_piston",
    "minecraft:piston_head",
    "minecraft:moving_piston",
    "minecraft:bedrock",
    "minecraft:air",
];

/// What the hook that queued an id already knew about it.
///
/// A trait mod learns names by reading a position back through `Host`. That works
/// for a block that is still there, but not for one the engine has just removed:
/// the id is still meaningful (it is registry-wide, and the same id appears at
/// every position holding that state), yet no position holds it any more. The
/// hooks that see such an id know more than the position does:
///
/// * `Hooks::piston_move` reports the block *behind* a piston head, and the block a
///   push destroys — for a duper that is the dead coral fan;
/// * `Hooks::update_shape` reports the state a block is about to become, which for
///   a carpet losing its support is `minecraft:air`.
///
/// [`Hint`] therefore carries a name the mod is willing to *guess* from the
/// moment, and [`Names::learn`] records it only when nothing better was found.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum Hint {
    /// Nothing beyond the id: learn it from a position, if one still holds it.
    #[default]
    Any,
    /// The state is air: a block that has just been removed.
    Air,
    /// The state is a dead coral fan (a push's `destroy` list).
    DeadFan,
    /// The state is a carpet (a shape update of a carpet whose support went).
    Carpet,
}

impl Hint {
    /// The name to record when the read finds nothing.
    pub fn fallback(self) -> Option<&'static str> {
        match self {
            Hint::Any => None,
            Hint::Air => Some("minecraft:air"),
            Hint::DeadFan => Some("minecraft:dead_tube_coral_fan"),
            // A colour cannot be guessed: `carpets::settle` keeps the last colour
            // it saw in the dimension for exactly this reason.
            Hint::Carpet => None,
        }
    }
}

/// `name` as one of [`INTERESTING`], or `None` when the mod does not care about it.
pub fn intern(name: &str) -> Option<&'static str> {
    INTERESTING.iter().copied().find(|other| *other == name)
}

/// Block-state ids the mod has learnt, keyed by name.
///
/// Ids are process-wide (`BlockRegistry` ids do not change while the game runs),
/// so one table serves the window's game, its server thread and a LAN host.
#[derive(Default)]
pub struct Names {
    names: Mutex<HashMap<u32, &'static str>>,
    /// Ids still waiting for a `Host` to read a name, with what the hook already
    /// knew about them: at most [`MAX_PENDING_IDS`] entries.
    pub pending: Mutex<Vec<(Dim, [i32; 3], BlockStateId, Hint)>>,
}

/// How many id reads may wait for a `Host` between two ticks. A piston move
/// queues at most 12 ids and a shape-update storm a few dozen.
pub const MAX_PENDING_IDS: usize = 256;

impl Names {
    /// Queues `id` at `pos` for the next `Host` that can name it.
    ///
    /// `hint` is what the hook that saw the id already knew: a piston move says
    /// "this is the piston's head slot", a shape update "this is a plant", and so
    /// on. It is used only when the read cannot name the id (a block that has just
    /// been removed has no state left at that position) — see [`Hint`].
    pub fn queue(&self, dimension: Dim, pos: [i32; 3], id: BlockStateId) {
        self.queue_hinted(dimension, pos, id, Hint::Any);
    }

    /// [`Names::queue`] with an explicit hint.
    pub fn queue_hinted(&self, dimension: Dim, pos: [i32; 3], id: BlockStateId, hint: Hint) {
        if self.names.lock().unwrap_or_else(|e| e.into_inner()).contains_key(&id.0) {
            return;
        }
        let mut pending = self.pending.lock().unwrap_or_else(|e| e.into_inner());
        if pending.len() >= MAX_PENDING_IDS {
            pending.clear();
        }
        if let Some(slot) = pending
            .iter_mut()
            .find(|(d, p, other, _)| *d == dimension && *p == pos && other.0 == id.0)
        {
            // A hint from a later hook is more specific than an earlier one's.
            if slot.3 == Hint::Any && hint != Hint::Any {
                slot.3 = hint;
            }
            return;
        }
        pending.push((dimension, pos, id, hint));
    }

    /// Binds `id` to `name`, ignoring a name the mod does not care about.
    pub fn learn(&self, id: BlockStateId, name: &str) -> bool {
        let Some(name) = intern(name) else {
            return false;
        };
        let mut names = self.names.lock().unwrap_or_else(|e| e.into_inner());
        names.insert(id.0, name);
        true
    }

    /// The learnt name of `id`.
    pub fn get(&self, id: BlockStateId) -> Option<&'static str> {
        self.names
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .get(&id.0)
            .copied()
    }

    /// Forgets everything: a new world can have a different registry only if the
    /// game's resources changed, which cannot happen inside one process, but a new
    /// epoch is also the cheapest place to drop a table that is only a cache.
    pub fn clear(&self) {
        self.names.lock().unwrap_or_else(|e| e.into_inner()).clear();
        self.pending.lock().unwrap_or_else(|e| e.into_inner()).clear();
    }

    /// The name of the block at `pos`, through the level host and the learnt table.
    /// `None` while the id is not known yet.
    pub fn at(&self, level: &dyn LevelHost, pos: [i32; 3]) -> Option<&'static str> {
        self.get(level.block_state(pos))
    }

    /// How many ids the mod knows (`/elytech status` prints it).
    pub fn len(&self) -> usize {
        self.names.lock().unwrap_or_else(|e| e.into_inner()).len()
    }

    /// The ids waiting for a name, taken out of the queue.
    ///
    /// The caller reads each position through a `Host` *outside* the mod's mutex and
    /// then calls [`Names::learn`], so no `Host` call ever runs with the lock held.
    pub fn take_pending(&self) -> Vec<(Dim, [i32; 3], BlockStateId, Hint)> {
        let mut pending = self.pending.lock().unwrap_or_else(|e| e.into_inner());
        std::mem::take(&mut *pending)
    }

    /// Puts reads the caller could not make this tick back in the queue.
    pub fn requeue(&self, items: Vec<(Dim, [i32; 3], BlockStateId, Hint)>) {
        let mut pending = self.pending.lock().unwrap_or_else(|e| e.into_inner());
        for item in items {
            if pending.len() >= MAX_PENDING_IDS {
                break;
            }
            let id = item.2;
            if !pending
                .iter()
                .any(|(d, p, other, _)| *d == item.0 && *p == item.1 && other.0 == id.0)
            {
                pending.push(item);
            }
        }
    }
}

/// The block name at `pos` in the level in place (`mymod:cable`, `minecraft:air`).
///
/// A chunk that is not loaded answers `minecraft:air`, so every caller treats
/// "air" as "nothing to do" rather than as a fact about the world.
pub fn name(host: &dyn Host, pos: [i32; 3]) -> String {
    host.block(pos)
}

/// Whether the block at `pos` is one of `names`.
pub fn is_any(host: &dyn Host, pos: [i32; 3], names: &[&str]) -> bool {
    let here = host.block(pos);
    names.iter().any(|other| here == *other)
}

/// Property `key` of the block at `pos` (`facing`, `extended`), if it has it.
pub fn prop(host: &dyn Host, pos: [i32; 3], key: &str) -> Option<String> {
    host.block_property(pos, key)
}

/// Whether property `key` of the block at `pos` is `value`.
pub fn has_prop(host: &dyn Host, pos: [i32; 3], key: &str, value: &str) -> bool {
    prop(host, pos, key).is_some_and(|found| found == value)
}

/// Sets the block at `pos` to `state`, written as `/setblock` writes it
/// (`minecraft:air`, `minecraft:piston[facing=up,extended=true]`).
///
/// One run of height one through `Host::edit_blocks`: no item drops, no neighbour
/// updates (the engine has already sent its own for this tick), any dimension,
/// and nothing at all for a chunk that is not loaded. `false` when nothing
/// changed.
#[cfg(not(feature = "android-state-ids"))]
pub fn put(host: &mut dyn Host, dimension: &str, pos: [i32; 3], state: &str) -> bool {
    let edit = NativeBlockEdit {
        palette: vec![state.to_owned()],
        filters: Vec::new(),
        runs: vec![NativeBlockRun {
            x: pos[0],
            z: pos[2],
            y: pos[1],
            height: 1,
            surface: None,
            block: 0,
            only: None,
        }],
    };
    matches!(host.edit_blocks(dimension, &edit), Ok(changed) if changed > 0)
}

/// The same write where `Host::edit_blocks` takes block states by id
/// (`BlockStateId`) and the API has no call that turns a name into one.
///
/// The console's `setblock` reaches the same `Level.setBlock` the runs do, so the
/// block and its block entity end up as `/setblock` leaves them, and it drops
/// nothing. What it adds: shape and neighbour updates, which vanilla's own
/// mechanics get anyway, and which here can make a piston hear its own edit a
/// tick later. The mechanics are written to settle on the block they find, not
/// on how many times they were told about it.
#[cfg(feature = "android-state-ids")]
pub fn put(host: &mut dyn Host, dimension: &str, pos: [i32; 3], state: &str) -> bool {
    // `setblock` names a position then the block; the dimension is whatever level
    // the console acts in, which is the one being ticked (where these hooks run).
    let _ = dimension;
    if state.eq_ignore_ascii_case("minecraft:air") {
        // Air needs no block entity and no updates: `replace` with air is the
        // quietest the command gets.
        return host.run_command(&format!("setblock {} {} {} air replace", pos[0], pos[1], pos[2]));
    }
    host.run_command(&format!(
        "setblock {} {} {} {state} replace",
        pos[0], pos[1], pos[2]
    ))
}

/// Takes the block at `pos` away, as `Level.removeBlock` does: air, no drops.
pub fn remove(host: &mut dyn Host, dimension: &str, pos: [i32; 3]) -> bool {
    put(host, dimension, pos, "minecraft:air")
}

/// Summons one `kind` at the middle of `pos` with `nbt`, as `/summon` would.
///
/// `Host::summon` refuses another dimension, a chunk that is not loaded and a kind
/// Horizon cannot load; the callers ignore a `None` because a duper that fell out
/// of the world has nothing left to dupe.
pub fn summon_at(
    host: &mut dyn Host,
    dimension: &str,
    kind: &str,
    pos: [i32; 3],
    nbt: Compound,
) -> Option<u32> {
    let centre = [
        f64::from(pos[0]) + 0.5,
        f64::from(pos[1]),
        f64::from(pos[2]) + 0.5,
    ];
    host.summon(dimension, kind, centre, nbt)
}

/// The six directions in `Direction.ALL`'s order (down, up, north, south, west,
/// east), with the names `facing` and `Host::block_property` use.
pub const DIRECTIONS: [([i32; 3], &str); 6] = [
    ([0, -1, 0], "down"),
    ([0, 1, 0], "up"),
    ([0, 0, -1], "north"),
    ([0, 0, 1], "south"),
    ([-1, 0, 0], "west"),
    ([1, 0, 0], "east"),
];

/// The name of `step` (`[0, 1, 0]` is `"up"`), or `None` for a step that is not
/// one of the six.
pub fn direction_name(step: [i32; 3]) -> Option<&'static str> {
    DIRECTIONS
        .iter()
        .find(|(other, _)| *other == step)
        .map(|(_, name)| *name)
}

/// The step a direction name stands for.
pub fn direction_step(name: &str) -> Option<[i32; 3]> {
    DIRECTIONS
        .iter()
        .find(|(_, other)| *other == name)
        .map(|(step, _)| *step)
}

/// `step`'s opposite.
pub fn opposite(step: [i32; 3]) -> [i32; 3] {
    [-step[0], -step[1], -step[2]]
}

/// `pos` moved by `step` `n` times.
pub fn rel(pos: [i32; 3], step: [i32; 3], n: i32) -> [i32; 3] {
    [
        pos[0] + step[0] * n,
        pos[1] + step[1] * n,
        pos[2] + step[2] * n,
    ]
}

/// Whether two positions are the same block or touch (Chebyshev distance ≤ 1).
pub fn touching(a: [i32; 3], b: [i32; 3]) -> bool {
    (a[0] - b[0]).abs() <= 1 && (a[1] - b[1]).abs() <= 1 && (a[2] - b[2]).abs() <= 1
}

/// The block a `minecraft:item` entity's stack names, as the HUD and the logs
/// print it.
pub fn short(name: &str) -> &str {
    name.strip_prefix("minecraft:").unwrap_or(name)
}

/// The one line `/elytech status` prints.
pub fn summary(config: &Config) -> String {
    let mark = |on: bool| if config.enabled && on { "on" } else { "off" };
    format!(
        "carpets {}, tnt {}, headless {}",
        mark(config.carpets),
        mark(config.tnt),
        mark(config.headless)
    )
}

/// A tick budget, so a mechanic that walks a push list cannot spend a whole tick.
/// The server thread has 50 ms a tick; a push list is at most twelve blocks and an
/// explosion's list a few hundred, so this is a rule rather than a hope.
pub struct Budget {
    left: u32,
}

impl Budget {
    pub fn new(n: u32) -> Self {
        Self { left: n }
    }

    /// Takes one unit; `false` once the budget ran out.
    pub fn take(&mut self) -> bool {
        if self.left == 0 {
            return false;
        }
        self.left -= 1;
        true
    }
}

/// The largest budget one tick's worth of scanning may use. A push list holds at
/// most twelve blocks and the headless pass a handful of positions; 256 leaves
/// room for a whole wall of dupers running at once.
pub const TICK_BUDGET: u32 = 256;

/// How many pistons, explosions and popped carpets one dimension may have in
/// flight. A real farm holds dozens; past this the oldest are dropped, so a
/// runaway cannot grow the mod's memory without bound.
pub const MAX_WATCHED: usize = 512;
