//! Ely Tech Mechanics — three vanilla Java Edition technical mechanics, restored
//! for Horizon 26.3 in single player and on a world opened to LAN, as a Horizon
//! **trait mod** (`[api]` package; `docs/native-mods.md`, "Trait mods").
//!
//! | Mechanic | The vanilla bug | What this mod does |
//! |---|---|---|
//! | Carpet duping | a carpet on a slime/honey block that a piston pulls is popped as unsupported *and* still carried, because the resolver copied its state before the arm's old position was deleted | the popped half is made to exist as an item entity, once per push |
//! | TNT duper | a piston pushing TNT through a dead coral fan primes a TNT entity while the TNT *block* is moved rather than consumed | the duper is recognised in the resolved push, completed when the engine stops halfway, and re-armed once the fan is destroyed |
//! | Headless piston | a blast that removes a piston head in the tick the piston retracts leaves `piston[extended=true]` with no head, whose final `removeBlock` then eats whatever is in the head's slot — bedrock included | the blast-and-retract race is recognised across the tick boundary, vanilla's deletion is performed, and the base is left retracted |
//!
//! # Where the code runs
//!
//! Every hook used here fires on the **authoritative server**: the single player's
//! server thread, a LAN host's server thread, or a dedicated server. Nothing is
//! client-side, so a LAN guest plays in the world the host's mechanics produce.
//! `Host::on` gates the whole mod (Options > Mods); `/elytech` gates each mechanic
//! inside a world.
//!
//! # The hooks, and why each one
//!
//! * [`Hooks::piston_move`] — `PistonBaseBlock.moveBlocks`, once the structure
//!   resolved and before anything is written. The only place a push list is handed
//!   out, and therefore the only place a carpet dupe or a TNT duper can be
//!   recognised *before* the engine acts on it.
//! * [`Hooks::explosion_detonate`] — the blocks a blast is about to break; the
//!   piston heads in that list are the ones whose removal starts the headless race.
//! * [`Hooks::block_changed`] — every committed `Level.setBlock`: a doomed head
//!   that is gone means the base behind it is headless.
//! * [`Hooks::neighbor_changed`] / [`Hooks::update_shape`] / [`Hooks::random_tick`] —
//!   the ids of the blocks around a machine, so the mod can name what it meets
//!   (see `support.rs`: a trait mod has no registry, so ids are learnt from the
//!   world).
//! * [`Hooks::entity_join_level`] — an entity entering the level: the primed TNT the
//!   engine's own BUD makes.
//! * [`Hooks::level_tick_post`] — the end of a level's tick pass, after its block
//!   events (piston moves included). Everything the three mechanics owe the world is
//!   settled here, so the engine's own order — push, retract, prime — is never
//!   fought.
//! * [`Hooks::server_tick`] — the tick clock every candidate is stamped with, and
//!   where the settings are read once per world.
//! * [`Hooks::register_commands`] / [`Hooks::perform_command`] — `/elytech`.
//! * [`Hooks::hud`] — one line saying what is armed (`/elytech hud`).
//!
//! Nothing here changes an engine code path: the mod calls the same `Host` helpers
//! (`edit_blocks`, `summon`) that `/setblock` and `/summon` end in, and the same
//! `Level.setBlock` removal vanilla's own retraction performs.

mod carpets;
mod coral;
mod headless;
mod support;
mod tnt;

use std::collections::BTreeMap;
use std::sync::Mutex;

use horizon_client::mod_api::*;

use carpets::is_carpet;
use support::{Budget, Config, Dim, Hint, TICK_BUDGET};

/// The mod's id: the `[mod] id` of `horizon-mixin.toml`, the key `Host::on` and
/// `Host::setting` are asked about, and the name a panic in a hook reports.
pub const MOD_ID: &str = "ely_tech_mechanics";

/// The one `Hooks` object the launcher's generated executable asks for.
///
/// The object is process-wide: the window's game and the server thread share it,
/// and a hook can fire again inside one call (`Host::edit_blocks` commits a block
/// change, which fires [`Hooks::block_changed`]), so it keeps no state of its own —
/// everything lives in [`State`] behind one mutex, and no `Host` call is ever made
/// while that mutex is held.
pub fn hooks() -> Box<dyn Hooks> {
    Box::new(Mod::default())
}

/// The mod's `Hooks` implementation.
///
/// Every method starts by asking for the settings: a world where the player turned
/// the mod off in Options > Mods behaves exactly like vanilla, and so does a client
/// of a remote server (none of the server hooks fire there anyway).
#[derive(Default)]
pub struct Mod {
    state: Mutex<State>,
}

/// Everything the mod remembers, across every world and dimension.
#[derive(Default)]
pub struct State {
    /// The settings, read from the first `Host` a hook gets in a world and re-read
    /// for each new one. `/elytech` writes back through the same value.
    config: Option<Config>,
    /// The open world's epoch (`NativeLifecycleContext::epoch`): a new world gets a
    /// new one and starts from a clean slate.
    epoch: u64,
    /// The authoritative server tick.
    tick: u64,
    /// One entry per dimension, made on demand.
    levels: BTreeMap<Dim, LevelState>,
    /// The `BlockStateId` → name table (`support::Names`).
    names: support::Names,
}

/// One dimension's pending work.
#[derive(Default)]
pub struct LevelState {
    /// The tick this dimension last ran a pass on.
    pub tick: u64,
    /// The carpets a push queued to check at the end of the tick.
    pub carpets: carpets::Dupes,
    /// The TNT dupers a push queued.
    pub tnt: tnt::Dupers,
    /// The piston heads a blast doomed, and the headless pistons it left behind.
    pub headless: headless::Watch,
    /// Bases to look at when the pass runs: a doomed head that went away while no
    /// `Host` was available names its base, and the pass asks `headless::headless_at`.
    pub arms: Vec<[i32; 3]>,
    /// The dead coral fans the mod has seen, so a duper can be re-armed with the
    /// fan it had.
    pub coral: coral::Fans,
    /// The last carpet colour seen in this dimension: a trait mod cannot read a
    /// carpet's name back once the engine has removed it.
    pub colour: &'static str,
}

impl LevelState {
    /// The colour to drop, white until the mod has seen a carpet here.
    pub fn carpet_colour(&self) -> &'static str {
        if self.colour.is_empty() {
            "minecraft:white_carpet"
        } else {
            self.colour
        }
    }
}

/// What one hook needs from the shared state, copied out before any `Host` call.
#[derive(Clone)]
struct Snapshot {
    /// The settings as `/elytech` left them.
    pub config: Config,
    /// The tick the pass runs on.
    pub tick: u64,
}

impl Mod {
    /// Runs `f` on the locked state. Never called with a `Host` around `f`.
    fn with<R>(&self, f: impl FnOnce(&mut State) -> R) -> R {
        let mut state = self.state.lock().unwrap_or_else(|e| e.into_inner());
        f(&mut state)
    }

    /// The settings and the tick, or `None` when the mod is off.
    ///
    /// A world the mod has not seen yet reads its settings here (`Host::on` and
    /// `Host::setting`), which is the only place the mod talks to the settings
    /// file.
    fn snapshot(&self, host: &dyn Host) -> Option<Snapshot> {
        let known = self.with(|state| state.config.clone());
        let config = match known {
            Some(config) => config,
            None => {
                let config = Config::read(host);
                self.with(|state| state.config = Some(config.clone()));
                config
            }
        };
        if !config.enabled {
            return None;
        }
        let tick = self.with(|state| state.tick);
        Some(Snapshot { config, tick })
    }

    /// The tick alone, for a hook that has no `Host`.
    fn tick(&self) -> u64 {
        self.with(|state| state.tick)
    }

    /// Runs `f` on one dimension's state, stamping its tick.
    fn with_level<R>(&self, dimension: Dim, tick: u64, f: impl FnOnce(&mut LevelState) -> R) -> R {
        self.with(|state| {
            let level = state.levels.entry(dimension).or_default();
            if level.tick < tick {
                level.tick = tick;
            }
            f(level)
        })
    }

    /// Queues the ids of a handful of positions for the name table.
    ///
    /// The positions are read through `level` *before* the lock is taken: the level
    /// host and the shared state are two different borrows of the same `&self`, and
    /// a hook that held both would not compile.
    fn queue_ids(&self, dimension: Dim, level: &dyn LevelHost, positions: &[[i32; 3]]) {
        let ids: Vec<(Dim, [i32; 3], BlockStateId)> = positions
            .iter()
            .map(|pos| (dimension, *pos, level.block_state(*pos)))
            .collect();
        self.with(|state| {
            for (dimension, pos, id) in ids {
                state.names.queue(dimension, pos, id);
            }
        });
    }
}

impl Hooks for Mod {
    /// The authoritative tick's start: the mod's clock and its settings.
    ///
    /// `ServerTickStart` runs before any level ticks, so the number every candidate
    /// is stamped with is the one the level hooks will see in the same tick. A new
    /// epoch (a world closed and reopened) drops the previous world's work and
    /// forgets the settings, so `/elytech` never leaks across worlds.
    fn server_tick(&self, host: &mut dyn Host, event: &mut ServerTickEvent<'_>) {
        // `ServerTickPhase` is `#[non_exhaustive]`: neither a `let ... else` nor a
        // `match` without a wildcard compiles, and later phases must be ignored.
        let world_running = if let ServerTickPhase::ServerTickStart { world_running } = event.phase {
            world_running
        } else {
            return;
        };
        let tick = event.context.tick.get();
        self.with(|state| {
            if state.epoch != event.context.epoch.get() {
                state.epoch = event.context.epoch.get();
                state.levels.clear();
                state.names.clear();
                state.config = None;
                state.tick = 0;
            }
            state.tick = tick;
        });
        if world_running {
            // Reads the settings the first time in a world; later calls find them.
            let _ = self.snapshot(&*host);
        }
    }

    /// The end of a level's tick pass: everything the three mechanics owe.
    ///
    /// This runs after the level's scheduled ticks, random ticks and block events —
    /// piston moves and the retraction a blast can cut in half among them — which is
    /// the earliest moment the engine's own writes for this tick are final, and the
    /// latest that still counts as "the same tick" for the headless race.
    fn level_tick_post(&self, host: &mut dyn Host, event: &mut LevelTickPostEvent<'_>) {
        let Some(dimension) = Dim::parse(event.dimension) else {
            return;
        };
        let Some(snap) = self.snapshot(&*host) else {
            return;
        };
        let tick = snap.tick;
        let mut budget = Budget::new(TICK_BUDGET);

        // 1. Learn the ids the level hooks queued, so a name is available the next
        //    time a machine around them moves. The reads go through `Host` with the
        //    mutex released; only the small table is written back under it.
        let pending = self.with(|state| state.names.take_pending());
        let mut unresolved = Vec::new();
        for (of, pos, id, hint) in pending {
            if !budget.take() {
                unresolved.push((of, pos, id, hint));
                continue;
            }
            let here = host.block(pos);
            self.with(|state| {
                if !state.names.learn(id, &here) {
                    if let Some(name) = hint.fallback() {
                        state.names.learn(id, name);
                    }
                }
            });
        }
        if !unresolved.is_empty() {
            self.with(|state| state.names.requeue(unresolved));
        }

        // 2. Headless pistons: vanilla's retraction step for every base a blast left
        //    extended with no head in the tick it was retracting.
        self.with_level(dimension, tick, |level| level.headless.expire(tick));
        let bases: Vec<[i32; 3]> = self.with(|state| {
            state
                .levels
                .get(&dimension)
                .map(|level| level.arms.clone())
                .unwrap_or_default()
        });
        for base in bases {
            let armed = headless::headless_at(&*host, base);
            self.with(|state| {
                let level = state.levels.entry(dimension).or_default();
                level.arms.retain(|other| *other != base);
                if let Some(direction) = armed {
                    level.headless.push_armed(headless::Headless {
                        base,
                        direction,
                        armed: tick,
                    });
                }
            });
        }
        let armed: Vec<headless::Headless> = self.with(|state| {
            state
                .levels
                .get(&dimension)
                .map(|level| level.headless.armed.clone())
                .unwrap_or_default()
        });
        let mut broke = 0u32;
        for piston in &armed {
            match headless::pass(host, dimension, piston, &mut budget) {
                headless::Outcome::Broke { pos } => {
                    broke += 1;
                    if snap.config.verbose {
                        let what = support::short(&host.block(pos)).to_owned();
                        host.feedback(Text::literal(format!(
                            "elytech: headless piston at {},{},{} broke {what}",
                            piston.base[0], piston.base[1], piston.base[2]
                        )));
                    }
                }
                headless::Outcome::Empty => {}
                headless::Outcome::Gone => {
                    self.with(|state| {
                        let level = state.levels.entry(dimension).or_default();
                        level.headless.armed.retain(|h| h.base != piston.base);
                    });
                }
            }
        }

        // 3. TNT dupers: complete what the engine left half done, then re-arm the
        //    marker once the piston is back.
        if snap.config.tnt {
            let candidates: Vec<tnt::Candidate> = self.with(|state| {
                let level = state.levels.entry(dimension).or_default();
                level.tnt.forget_before(tick);
                level.tnt.watching.clone()
            });
            let mut fired = 0u32;
            for candidate in &candidates {
                // Remember the fan before anything touches it: a duper's marker is
                // destroyed by the push it triggers.
                let marker_name = host.block(candidate.marker);
                let facing = host.block_property(candidate.marker, "facing");
                self.with(|state| {
                    let level = state.levels.entry(dimension).or_default();
                    level.coral.remember(candidate.marker, &marker_name, facing, tick);
                });
                match tnt::settle(host, dimension, candidate, &mut budget) {
                    tnt::Outcome::Duped => fired += 1,
                    tnt::Outcome::Lit | tnt::Outcome::Restored => {
                        fired += 1;
                        if snap.config.verbose {
                            host.feedback(Text::literal(format!(
                                "elytech: duper at {},{},{} completed by the mod",
                                candidate.tnt[0], candidate.tnt[1], candidate.tnt[2]
                            )));
                        }
                    }
                    tnt::Outcome::Pending | tnt::Outcome::Skipped => {}
                }
            }
            for candidate in &candidates {
                let fan = self.with(|state| {
                    state
                        .levels
                        .get(&dimension)
                        .and_then(|level| level.coral.get(candidate.marker))
                        .map(|fan| fan.state())
                });
                if tnt::rearm(host, dimension, fan, candidate, &mut budget) {
                    self.with(|state| {
                        let level = state.levels.entry(dimension).or_default();
                        level.coral.forget(candidate.marker);
                    });
                    if snap.config.verbose {
                        host.feedback(Text::literal(format!(
                            "elytech: coral fan replaced at {},{},{}",
                            candidate.marker[0], candidate.marker[1], candidate.marker[2]
                        )));
                    }
                }
            }
            if fired > 0 && snap.config.verbose {
                host.action_bar(Text::literal(format!("elytech: {fired} duper(s) fired")));
            }
        }

        // 4. Carpets: one item per carpet the engine popped this tick.
        if snap.config.carpets {
            let (due, colour) = self.with(|state| {
                let level = state.levels.entry(dimension).or_default();
                level.carpets.forget_before(tick);
                (level.carpets.queued.clone(), level.carpet_colour())
            });
            // Learn the colour of every carpet still in place before deciding; a
            // carpet the engine already popped cannot be named any more.
            let mut colour = colour;
            for queued in &due {
                if let Some(found) = carpets::colour_of(&host.block(queued.pos)) {
                    colour = found;
                }
            }
            // Only a version a carpet was really seen in is worth keeping: the
            // fallback must not overwrite a colour learnt earlier.
            if is_carpet(colour) {
                self.with(|state| {
                    state.levels.entry(dimension).or_default().colour = colour;
                });
            }
            let dropped = carpets::settle(host, dimension, &due, colour, &mut budget);
            if dropped > 0 && snap.config.verbose {
                host.action_bar(Text::literal(format!(
                    "elytech: {dropped} carpet(s) duped"
                )));
            }
        }

        // 5. Tidy: candidates from before this tick are done with.
        self.with(|state| {
            let level = state.levels.entry(dimension).or_default();
            level.tnt.watching.retain(|c| c.tick + 1 >= tick);
            level.headless.doomed.retain(|d| d.tick + 1 >= tick);
        });
        if broke > 0 && snap.config.verbose {
            host.action_bar(Text::literal(format!(
                "elytech: {broke} headless piston(s) fired"
            )));
        }
    }

    /// A resolved piston structure, before anything is written.
    ///
    /// Three things are read out of it, all through the learnt id table because this
    /// hook gets a `LevelHost` and no `Host`:
    ///
    /// * every carpet in the push list that sits on a slime or honey block is queued
    ///   for the end of the tick (`carpets::Dupes::observe`);
    /// * every `minecraft:tnt` with a dead fan against its back face is queued as a
    ///   duper (`tnt::Dupers::observe`);
    /// * the ids of the piston, the first push and the destroyed blocks are queued
    ///   for learning, so the next push around them is named at once.
    fn piston_move(&self, level: &dyn LevelHost, event: &mut PistonMoveEvent<'_>) -> Flow {
        let dimension = Dim::from(event.dimension);
        let tick = self.tick();
        let direction = event.direction;
        let piston = [event.piston.x, event.piston.y, event.piston.z];
        let push: Vec<[i32; 3]> = event.push.iter().map(|at| [at.x, at.y, at.z]).collect();
        let destroy: Vec<[i32; 3]> = event.destroy.iter().map(|at| [at.x, at.y, at.z]).collect();
        self.with(|state| {
            let mut level_state = state.levels.remove(&dimension).unwrap_or_default();
            if level_state.tick < tick {
                level_state.tick = tick;
            }
            level_state.carpets.observe(&state.names, level, &push, tick);
            level_state
                .tnt
                .observe(&state.names, level, &push, direction, tick);
            // Queue what this push is made of, so the names are known next time.
            state
                .names
                .queue(dimension, piston, level.block_state(piston));
            for pos in &push {
                state.names.queue(dimension, *pos, level.block_state(*pos));
            }
            // A destroyed block has no position left to read once the push has run:
            // the resolver only destroys what it cannot push, and for a duper that
            // is the dead fan that fires the BUD. The hint lets its id be learnt
            // even though the block is gone by the time the read happens.
            for pos in &destroy {
                state
                    .names
                    .queue_hinted(dimension, *pos, level.block_state(*pos), Hint::DeadFan);
            }
            state.levels.insert(dimension, level_state);
        });
        Flow::Continue
    }

    /// A committed block change: the headless race, second half.
    ///
    /// A doomed head that is no longer a head means the base behind it lost its arm;
    /// the base is queued and the pass decides (it has the `Host` that can read the
    /// base's `extended` and `facing`, which this hook cannot).
    fn block_changed(&self, level: &dyn LevelHost, event: &mut BlockChangedEvent) {
        if event.old == event.new {
            return;
        }
        let dimension = Dim::from(event.dimension);
        let pos = [event.pos.x, event.pos.y, event.pos.z];
        let tick = self.tick();
        let doomed = self.with(|state| {
            state
                .levels
                .get(&dimension)
                .and_then(|level| level.headless.doomed_at(pos, tick))
        });
        self.queue_ids(dimension, level, &[pos]);
        let Some(doomed) = doomed else {
            return;
        };
        // The slot must really be empty of a head now: a retraction writes a moving
        // piston, a blast writes air, and a piston extending again writes a fresh
        // head — which `headless_at` refuses when the pass runs.
        self.with(|state| {
            let level = state.levels.entry(dimension).or_default();
            level.headless.doomed.retain(|d| d.head != pos);
            if !level.arms.contains(&doomed.base) {
                level.arms.push(doomed.base);
            }
        });
    }

    /// The blocks a blast is about to break: the piston heads among them are the
    /// ones whose removal starts the headless race.
    fn explosion_detonate(&self, host: &mut dyn Host, event: &mut ExplosionDetonateEvent<'_>) {
        let Some(snap) = self.snapshot(&*host) else {
            return;
        };
        if !snap.config.headless {
            return;
        }
        let Some(dimension) = Dim::parse(event.dimension) else {
            return;
        };
        // The list is read through `Host` (a head's name and `facing`), so it is
        // built before the lock and only the result is stored.
        let blocks: Vec<[i32; 3]> = event.blocks.clone();
        let doomed = headless::doomed_from_blast(&*host, &blocks, snap.tick);
        if doomed.is_empty() {
            return;
        }
        self.with(|state| {
            let level = state.levels.entry(dimension).or_default();
            for entry in doomed {
                level.headless.push_doomed(entry);
            }
        });
    }

    /// An entity entering a level: the primed TNT the engine's own BUD made.
    ///
    /// Only the kind and the position are needed, so this hook never names a block.
    /// A `minecraft:tnt` entity appearing where a duper's TNT block stands marks that
    /// duper as paid; anything else is left alone.
    fn entity_join_level(
        &self,
        _host: &mut dyn Host,
        event: &mut EntityJoinLevelEvent<'_>,
    ) -> Flow {
        if event.kind != "minecraft:tnt" {
            return Flow::Continue;
        }
        let Some(dimension) = Dim::parse(event.dimension) else {
            return Flow::Continue;
        };
        let pos = [
            event.pos[0].floor() as i32,
            event.pos[1].floor() as i32,
            event.pos[2].floor() as i32,
        ];
        let tick = self.tick();
        self.with_level(dimension, tick, |level| level.tnt.mark_primed(pos));
        Flow::Continue
    }

    /// A block's neighbour changed: one of the cheapest, most frequent moments to
    /// learn an id, since a machine's blocks all report here before it moves.
    fn neighbor_changed(&self, level: &dyn LevelHost, event: &mut NeighborChangedEvent) {
        let dimension = Dim::from(event.dimension);
        let pos = [event.pos.x, event.pos.y, event.pos.z];
        self.queue_ids(dimension, level, &[pos]);
    }

    /// A block is recomputing its shape: the plants and fans around a duper report
    /// here, which is when their ids are worth learning.
    fn update_shape(
        &self,
        level: &mut dyn LevelTicksHost,
        event: &mut UpdateShapeEvent,
    ) -> Option<BlockStateId> {
        let dimension = Dim::from(event.dimension);
        let pos = [event.pos.x, event.pos.y, event.pos.z];
        let neighbour = [event.neighbour_pos.x, event.neighbour_pos.y, event.neighbour_pos.z];
        // `event.state` is the state the block is *about* to take and may not be in
        // the world yet (vanilla's own documentation says to decide from it, not
        // from the position): a carpet losing its support is the interesting one.
        let ids = [
            (dimension, pos, event.state, Hint::Air),
            (dimension, neighbour, event.neighbour, Hint::Any),
        ];
        self.with(|state| {
            for (dimension, pos, id, hint) in ids {
                state.names.queue_hinted(dimension, pos, id, hint);
            }
        });
        // Never answers: the mechanics restore vanilla behaviour, they do not
        // change any block's shape.
        let _ = level;
        None
    }

    /// A block's own random tick: a dead fan is noted here so a duper's marker is on
    /// file even if it was built before the mod loaded.
    fn random_tick(&self, level: &mut dyn LevelWriteHost, event: &mut RandomTickEvent) -> Flow {
        let dimension = Dim::from(event.dimension);
        let pos = [event.pos.x, event.pos.y, event.pos.z];
        self.with(|state| state.names.queue(dimension, pos, event.state));
        let _ = level;
        Flow::Continue
    }

    /// The commands the mod adds: `/elytech`.
    fn register_commands(&self, _host: &mut dyn Host, event: &mut RegisterCommandsEvent<'_>) {
        for usage in [
            "elytech status",
            "elytech hud",
            "elytech on",
            "elytech off",
            "elytech carpets <on:boolean>",
            "elytech tnt <on:boolean>",
            "elytech headless <on:boolean>",
            "elytech verbose <on:boolean>",
        ] {
            event.commands.push(NativeCommand::new(usage));
        }
    }

    /// `/elytech …`: `status`, `on`, `off`, `hud`, and one switch per mechanic.
    ///
    /// Level 0, so the single player's owner runs it without turning cheats on; the
    /// answers go through `Host::feedback`, as any command's output does.
    fn perform_command(
        &self,
        host: &mut dyn Host,
        event: &mut PerformCommandEvent<'_>,
    ) -> Flow {
        let line = event.command.trim();
        let Some(rest) = line.strip_prefix("elytech") else {
            return Flow::Continue;
        };
        let mut config = match self.snapshot(&*host) {
            Some(snap) => snap.config,
            // `/elytech on` has to work when the mod is off: read the settings
            // even then, which `snapshot` refuses to do.
            None => self.with(|state| state.config.clone()).unwrap_or_default(),
        };
        let mut words = rest.split_whitespace();
        let Some(verb) = words.next() else {
            host.feedback(Text::literal(format!(
                "elytech: {} — /elytech status | on | off | carpets|tnt|headless|verbose <on|off>",
                support::summary(&config)
            )));
            return Flow::Cancel;
        };
        match verb {
            "status" => {
                let learned = self.with(|state| state.names.len());
                host.feedback(Text::literal(format!(
                    "elytech: {} ({} block states learnt)",
                    support::summary(&config),
                    learned
                )));
            }
            "on" | "off" => {
                let on = verb == "on";
                config.enabled = on;
                Config::write(host, "enabled", on);
                self.save_config(config.clone());
                host.feedback(Text::literal(format!(
                    "elytech: {}",
                    if on { "on" } else { "off" }
                )));
            }
            "hud" => {
                config.verbose = !config.verbose;
                Config::write(host, "verbose", config.verbose);
                self.save_config(config.clone());
                host.feedback(Text::literal(format!(
                    "elytech: hud {}",
                    if config.verbose { "on" } else { "off" }
                )));
            }
            "carpets" | "tnt" | "headless" | "verbose" => {
                let on = match words.next() {
                    Some("on" | "true" | "1" | "yes") => true,
                    Some("off" | "false" | "0" | "no") => false,
                    None => !config.get(verb).unwrap_or(false),
                    Some(_) => {
                        host.feedback(Text::literal(format!("elytech: {verb} takes on or off")));
                        return Flow::Cancel;
                    }
                };
                config.set(verb, on);
                Config::write(host, verb, on);
                self.save_config(config.clone());
                host.feedback(Text::literal(format!(
                    "elytech: {verb} {}",
                    if on { "on" } else { "off" }
                )));
            }
            other => {
                host.feedback(Text::literal(format!(
                    "elytech: no mechanic {other} (carpets, tnt, headless, verbose, hud, status)"
                )));
            }
        }
        Flow::Cancel
    }

    /// One HUD line saying what is armed, when `/elytech hud` is on and a world runs.
    fn hud(&self, host: &mut dyn Host, event: &mut HudEvent<'_>) {
        let Some(snap) = self.snapshot(&*host) else {
            return;
        };
        if !snap.config.verbose {
            return;
        }
        let line = format!("ElyTech  {}", support::summary(&snap.config));
        // The corners list keeps the mod clear of the minimap and the status effects.
        let at = event.corners.place(Corner::TopLeft, 96.0, 10.0);
        host.fill(&mut *event.batch, [at.0, at.1, 94.0, 9.0], 0x7800_0000);
        host.text(
            &mut *event.batch,
            &line,
            [at.0 + 2.0, at.1 + 1.0],
            0x00C8_C8C8,
            true,
        );
    }
}

impl Mod {
    /// Stores settings `/elytech` changed, so the next hook sees them at once.
    fn save_config(&self, config: Config) {
        self.with(|state| state.config = Some(config));
    }
}
