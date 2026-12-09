//! Mechanic 2 — the TNT duper, with the dead coral fan as the marker *and* the BUD.
//!
//! # The vanilla machine
//!
//! ```text
//!   [piston] -> [dead coral fan] [tnt]
//! ```
//!
//! The dead coral fan is the trick. `DeadCoralFanBlock` is a `CoralFanBlock`, and
//! `CoralFanBlock`'s `PushReaction` is `DESTROY`, so the resolver puts the fan in
//! `toDestroy` instead of `toPush` (`PistonStructureResolver.addBlockLine` →
//! `is_pushable` → `PushReaction::Popped` → `allow_destroyable`). Vanilla's
//! `PistonBaseBlock.moveBlocks` then:
//!
//! 1. destroys `toDestroy` (`drop_resources` + `set_block(air)`), fan included;
//! 2. writes a `moving_piston` for every pushed block, TNT included;
//! 3. deletes the pushed blocks' old positions.
//!
//! Step 1's `setBlock` is a neighbour update the TNT never asked for — a **BUD** —
//! and `TntBlock.updateShape` answers it by priming: a `minecraft:tnt` entity with
//! an 80-tick fuse. That happens while the TNT *block* is still in the grid, so
//! steps 2 and 3 still move the block: it becomes a `moving_piston` carrying TNT
//! and lands as a TNT block one step along. Next cycle the same thing happens
//! again. **The entity is created, the block is never consumed.** That is the dupe,
//! and the fan is both the marker (only a dead fan is destroyed this way; a live
//! fan is waterlogged and pushes) and the trigger.
//!
//! # What Horizon already does
//!
//! Horizon 26.3 ports the resolver faithfully — `is_pushable` checks
//! `facts(state).push == PushReaction::Popped` and returns `allow_destroyable`, and
//! `piston_resolve` pushes that position to `to_destroy` — and its own test
//! `tnt_duper_3856_piston_keeps_original_and_primes_one_tnt` pins the outcome
//! ("the original must survive" and exactly one prime). The mechanic is therefore
//! *latent*, and this module's job is to make it **reliable and self-rearming**
//! rather than to invent it:
//!
//! * `Hooks::piston_move` sees the resolved structure, so the mod knows before any
//!   write that this push is a duper: a `minecraft:tnt` in the push list with a
//!   dead coral fan against its back face (one block toward the piston).
//! * `Hooks::entity_join_level` sees the primed `minecraft:tnt` entity the engine
//!   makes, and marks the candidate as *paid*.
//! * At the end of the tick `Hooks::level_tick_post` checks the two facts that
//!   distinguish a dupe from an accident: the TNT **block** must have travelled
//!   (`minecraft:tnt` or `minecraft:moving_piston` one step along the push) and a
//!   primed entity must have appeared. Whatever is missing, the mod supplies:
//!   the block is put back where the push would have carried it, and the entity is
//!   summoned with vanilla's default fuse.
//! * The fan the push destroyed is put back by [`rearm`] once the piston has
//!   retracted, so a duper armed once keeps cycling without a hopper feeding the
//!   popped fan back — the single-player convenience this mod exists for. The exact
//!   fan (a wall fan keeps its `facing`) comes from `coral::Fans`.
//!
//! Everything is in names (`minecraft:tnt`, the ten dead fan ids,
//! `minecraft:moving_piston`) through `Host::block`, because a level hook only
//! hands out `BlockStateId`s the mod cannot name — see `support.rs`.

use horizon_client::mod_api::*;

use crate::support::{self, Budget, Dim, Names, MAX_WATCHED};

/// The ten dead coral fans vanilla has: five colours, standing (`dead_*_coral_fan`)
/// and wall-mounted (`dead_*_coral_wall_fan`). Every one is `PushReaction::DESTROY`,
/// which is what makes it a BUD trigger rather than cargo.
pub const DEAD_FANS: &[&str] = &[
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
];

/// Whether `name` is a dead coral fan.
pub fn is_dead_fan(name: &str) -> bool {
    DEAD_FANS.iter().any(|fan| *fan == name)
}

/// One duper a push resolved.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Candidate {
    /// Where the `minecraft:tnt` block was when the structure resolved.
    pub tnt: [i32; 3],
    /// The push direction (the piston's facing, when it extends).
    pub direction: [i32; 3],
    /// The dead fan the push is about to destroy: `tnt - direction`.
    pub marker: [i32; 3],
    /// The tick the push was seen on.
    pub tick: u64,
    /// Whether the engine primed an entity for this push
    /// (`Hooks::entity_join_level`).
    pub primed: bool,
}

impl Candidate {
    /// The position the TNT block is carried to: one step along the push.
    pub fn to(&self) -> [i32; 3] {
        support::rel(self.tnt, self.direction, 1)
    }
}

/// The TNT dupers one dimension is watching.
#[derive(Default)]
pub struct Dupers {
    pub watching: Vec<Candidate>,
}

impl Dupers {
    /// Reads a resolved push list for TNT dupers.
    ///
    /// A candidate is a pushed `minecraft:tnt` with a dead coral fan against its
    /// back face — the fan the piston pushes *through*, the one vanilla's resolver
    /// destroys. The fan may also sit one block further back
    /// (`tnt - 2 * direction`) in a build with a gap; both destroy a fan inside the
    /// same `moveBlocks` call, so both are dupers.
    pub fn observe(
        &mut self,
        names: &Names,
        level: &dyn LevelHost,
        push: &[[i32; 3]],
        direction: [i32; 3],
        tick: u64,
    ) {
        if direction == [0, 0, 0] {
            return;
        }
        if self.watching.len() >= MAX_WATCHED {
            self.watching.drain(..MAX_WATCHED / 2);
        }
        for pos in push {
            let pos = *pos;
            if names.at(level, pos) != Some("minecraft:tnt") {
                continue;
            }
            let back = support::rel(pos, direction, -1);
            let far_back = support::rel(pos, direction, -2);
            let Some(marker) = [back, far_back]
                .into_iter()
                .find(|at| names.at(level, *at).is_some_and(is_dead_fan))
            else {
                continue;
            };
            if self
                .watching
                .iter()
                .any(|c| c.tnt == pos && c.marker == marker && c.tick == tick)
            {
                continue;
            }
            self.watching.push(Candidate {
                tnt: pos,
                direction,
                marker,
                tick,
                primed: false,
            });
        }
    }

    /// Marks the candidate the primed entity at `pos` belongs to, if any: the
    /// entity a prime makes stands in the TNT block's own position.
    pub fn mark_primed(&mut self, pos: [i32; 3]) {
        if let Some(c) = self.watching.iter_mut().rev().find(|c| c.tnt == pos) {
            c.primed = true;
        }
    }

    /// Forgets candidates from before `tick`.
    pub fn forget_before(&mut self, tick: u64) {
        self.watching.retain(|c| c.tick + 1 >= tick);
    }
}

/// What checking one duper at the end of the tick found.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Outcome {
    /// The block travelled and an entity was primed: the vanilla dupe, untouched.
    Duped,
    /// The block travelled but nothing was primed: the mod lit it.
    Lit,
    /// The block vanished: the mod put it back and lit it (a duper must not eat
    /// its block once).
    Restored,
    /// The block is still in place: the push was refused or is still in flight.
    Pending,
    /// The budget ran out before this duper was checked.
    Skipped,
}

/// Checks one duper and completes whatever the engine left undone.
pub fn settle(
    host: &mut dyn Host,
    dimension: Dim,
    candidate: &Candidate,
    budget: &mut Budget,
) -> Outcome {
    if !budget.take() {
        return Outcome::Skipped;
    }
    let to = candidate.to();
    let here = support::name(host, candidate.tnt);
    if here == "minecraft:tnt" {
        // Never moved: a refused push, or one whose block events have not run yet.
        return Outcome::Pending;
    }
    let there = support::name(host, to);
    let travelled = there == "minecraft:tnt" || there == "minecraft:moving_piston";
    match (travelled, candidate.primed) {
        (true, true) => Outcome::Duped,
        (true, false) => {
            // The fan went and the block moved, but no entity: light it, which is
            // what the BUD should have done.
            light(host, dimension, candidate.tnt);
            Outcome::Lit
        }
        (false, _) => {
            // Nothing along the line: the block was destroyed instead of moved,
            // which the vanilla dupe never does. Put it back where the push would
            // have carried it, then light it, so the cycle pays out once more.
            if !support::put(host, dimension.id(), to, "minecraft:tnt") {
                return Outcome::Pending;
            }
            if !candidate.primed {
                light(host, dimension, candidate.tnt);
            }
            Outcome::Restored
        }
    }
}

/// The primed TNT entity's NBT, as `PrimedTnt`'s save writes it: `fuse` (a short,
/// 80 by default — `entity_nbt::tnt_to_nbt` writes the same lowercase key) and the
/// `block_state` it shows. A `minecraft:tnt` entity summoned this way behaves
/// exactly as one a redstone signal lit.
pub fn tnt_nbt(fuse: i16) -> Compound {
    let mut nbt = Compound::new();
    nbt.insert("fuse".into(), Tag::Short(fuse));
    nbt.insert("block_state".into(), Tag::String("minecraft:tnt".into()));
    nbt
}

/// Primes a TNT block at `pos`: a primed entity above the block's floor, as
/// `new PrimedTnt(level, x + 0.5, y, z + 0.5, null)` places it.
pub fn light(host: &mut dyn Host, dimension: Dim, pos: [i32; 3]) {
    let _ = support::summon_at(host, dimension.id(), "minecraft:tnt", pos, tnt_nbt(80));
}

/// Re-arms a duper whose marker the push destroyed.
///
/// A vanilla duper's fan is popped as an item and a hopper feeds it back; a
/// player-built one that misses the feed runs once. While a duper is known, the
/// piston is retracted (`extended=false`) and the marker's slot is air, the mod
/// places the fan again — the same fan, `facing` and all, from `coral::Fans`.
pub fn rearm(
    host: &mut dyn Host,
    dimension: Dim,
    fan_state: Option<String>,
    candidate: &Candidate,
    budget: &mut Budget,
) -> bool {
    if !budget.take() {
        return false;
    }
    if is_dead_fan(&support::name(host, candidate.marker)) {
        return false;
    }
    // The piston has to be there and retracted; a fan placed into a moving
    // piston's slot, or beside an extended piston, would be undone at once.
    let back = support::rel(candidate.marker, candidate.direction, -1);
    let name = support::name(host, back);
    if name != "minecraft:piston" && name != "minecraft:sticky_piston" {
        return false;
    }
    if support::has_prop(host, back, "extended", "true") {
        return false;
    }
    // The fan the mod had on file (a wall fan keeps its `facing`), else the
    // standing tube fan every tutorial uses.
    let text = fan_state.unwrap_or_else(|| DEAD_FANS[0].to_owned());
    support::put(host, dimension.id(), candidate.marker, &text)
}

