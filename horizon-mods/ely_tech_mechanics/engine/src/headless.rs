//! Mechanic 3 — bedrock breaking with the headless piston.
//!
//! # The vanilla bug
//!
//! A piston's *base* block carries `extended: bool`, and its *head*
//! (`minecraft:piston_head`) is a separate block one step along `facing`, written
//! by `PistonBaseBlock.moveBlocks` when the base extends. `triggerEvent(a = 0)`
//! extends, `triggerEvent(a = 1 or 2)` retracts, and the retraction path is:
//!
//! ```text
//! moving_piston_final_tick(pos + direction);   // make sure no arm is left moving
//! set_block(pos, moving_piston, 276);          // the base becomes a moving piston
//! ...
//! remove_block(pos + direction, false);        // the head's slot is emptied
//! ```
//!
//! That last line **does not check what is there.** It is vanilla's
//! `level.removeBlock(pos.relative(direction), false)`, and it removes *whatever
//! block occupies the head's position*: bedrock, barrier, end portal frame,
//! reinforced deepslate.
//!
//! Now the trick: nothing keeps `extended = true` married to an actual head. If a
//! blast (or any other removal) destroys the piston head **in the same tick that
//! the piston retracts**, the base still reaches `triggerEvent(a = 1)` with
//! `extended = true`, runs its retraction, and the final `remove_block` eats
//! whatever a player has placed in the head's slot — bedrock included. A base
//! left `extended = true` with no head is a **headless piston**, and a headless
//! piston re-armed and retracted deletes the block in front of it again.
//!
//! # What this mod does
//!
//! * `Hooks::explosion_detonate` hands over the list of positions a blast is about
//!   to break. Every `minecraft:piston_head` in that list is noted with the
//!   blast's tick and the position of the base behind it (`head - facing`).
//! * `Hooks::block_changed` sees the head being replaced (by air, or by the moving
//!   piston a retraction writes). When a noted head disappears **within one tick of
//!   the blast**, the base is now headless; the mod records it in `Watch`.
//! * At the end of that tick (`Hooks::level_tick_post`, which is after the level's
//!   block events, so after the retraction ran) each headless base is completed:
//!   with `extended=true` and an air head slot, the mod performs vanilla's own
//!   final `remove_block` on the slot — the bedrock goes — and then restores the
//!   base to `extended=false`, which is what a retraction leaves behind. The
//!   player gets the vanilla outcome (bedrock broken) without needing frame-perfect
//!   timing, which is exactly what a technical player wants from a mod.
//! * A headless base is remembered for [`REARM_TICKS`] so a machine that retracts
//!   it twice (a clock) keeps breaking the block it is aimed at, as the vanilla
//!   glitch does.
//!
//! Bedrock's own mining hardness (-1, unbreakable) is untouched: the block is
//! removed by the piston's retraction, not by a tool.

use horizon_client::mod_api::*;

use crate::support::{self, Budget, Dim, MAX_WATCHED};

/// How long a headless piston stays armed after the blast that made it. Vanilla's
/// glitch is one retraction; a clock that retracts again within a few ticks
/// repeats it, and two seconds is long enough for any reasonable updater without
/// leaving a stray deletion armed forever.
pub const REARM_TICKS: u64 = 40;

/// A piston head a blast is about to destroy, waiting for the head to actually go.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Doomed {
    /// The head's position.
    pub head: [i32; 3],
    /// The base behind it (`head - direction`).
    pub base: [i32; 3],
    /// The blast's tick.
    pub tick: u64,
}

/// A base with `extended = true` and no head: the state vanilla only reaches
/// through the same-tick race.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Headless {
    pub base: [i32; 3],
    /// The direction the missing head pointed, from the base's `facing`.
    pub direction: [i32; 3],
    /// The tick the mod decided it was headless; it expires after
    /// [`REARM_TICKS`].
    pub armed: u64,
}

/// The headless pistons one dimension is watching, and the heads a blast doomed.
#[derive(Default)]
pub struct Watch {
    /// Heads a blast listed this tick. Cleared every tick: a blast's window is
    /// one tick, exactly as vanilla's race is.
    pub doomed: Vec<Doomed>,
    /// Bases that lost their head to a blast and are still `extended=true`.
    pub armed: Vec<Headless>,
}

impl Watch {
    /// Forgets the blasts of the previous tick and the pistons that stayed armed
    /// too long. Called once per level tick, before anything else.
    pub fn expire(&mut self, tick: u64) {
        self.doomed.retain(|d| d.tick + 1 >= tick);
        self.armed.retain(|h| h.armed + REARM_TICKS >= tick);
    }

    /// Adds a doomed head, merging a duplicate of the same tick.
    pub fn push_doomed(&mut self, doomed: Doomed) {
        if self.doomed.len() >= MAX_WATCHED {
            self.doomed.drain(..MAX_WATCHED / 2);
        }
        if !self
            .doomed
            .iter()
            .any(|d| d.head == doomed.head && d.tick == doomed.tick)
        {
            self.doomed.push(doomed);
        }
    }

    /// Adds an armed base unless one with the same direction is already armed
    /// within [`REARM_TICKS`].
    pub fn push_armed(&mut self, head: Headless) {
        if self.armed.len() >= MAX_WATCHED {
            self.armed.drain(..MAX_WATCHED / 2);
        }
        if !self.armed.iter().any(|h| {
            h.base == head.base
                && h.direction == head.direction
                && h.armed + REARM_TICKS >= head.armed
        }) {
            self.armed.push(head);
        }
    }

    /// The base behind a doomed head that `pos` just stopped being, if `pos` is a
    /// head a blast doomed within the last two ticks.
    pub fn doomed_at(&self, pos: [i32; 3], tick: u64) -> Option<Doomed> {
        self.doomed
            .iter()
            .copied()
            .find(|d| d.head == pos && tick <= d.tick + 1 && tick + 1 >= d.tick)
    }
}

/// Reads the piston heads out of an explosion's break list, through `Host`.
///
/// The event itself only offers `[i32; 3]` positions; a head's name and its
/// `facing` come from `Host::block` and `Host::block_property`. Kept out of
/// [`Watch`] so no `Host` call ever runs with the mod's mutex held.
pub fn doomed_from_blast(host: &dyn Host, blocks: &[[i32; 3]], tick: u64) -> Vec<Doomed> {
    let mut found = Vec::new();
    for pos in blocks {
        let pos = *pos;
        if support::name(host, pos) != "minecraft:piston_head" {
            continue;
        }
        let Some(face) = support::prop(host, pos, "facing") else {
            continue;
        };
        let Some(direction) = support::direction_step(&face) else {
            continue;
        };
        found.push(Doomed {
            head: pos,
            base: support::rel(pos, direction, -1),
            tick,
        });
    }
    found
}

/// Whether the piston at `base` is now headless: a piston or sticky piston, still
/// `extended=true`, whose head slot holds neither a head nor a moving piston (what
/// vanilla's `piston_head_can_survive` accepts).
///
/// `Some(direction)` when it is, `None` when it is not.
pub fn headless_at(host: &dyn Host, base: [i32; 3]) -> Option<[i32; 3]> {
    let name = support::name(host, base);
    if name != "minecraft:piston" && name != "minecraft:sticky_piston" {
        return None;
    }
    if !support::has_prop(host, base, "extended", "true") {
        return None;
    }
    let face = support::prop(host, base, "facing")?;
    let direction = support::direction_step(&face)?;
    let head = support::name(host, support::rel(base, direction, 1));
    if head == "minecraft:piston_head" || head == "minecraft:moving_piston" {
        return None;
    }
    Some(direction)
}

/// What one headless piston's pass did.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Outcome {
    /// The head slot held a block; it was removed (this is the bedrock break),
    /// and the base was left retracted.
    Broke { pos: [i32; 3] },
    /// The slot was already air: the retraction had nothing left to eat.
    Empty,
    /// The base is no longer a `extended=true` piston (a player broke it, or it
    /// retracted on its own): the watch entry is dropped.
    Gone,
}

/// Performs vanilla's retraction step for one armed base.
///
/// This is `piston_trigger_event`'s `a == 1` path reduced to what a headless base
/// needs, in the same order:
///
/// 1. `remove_block(pos + direction, false)` on the head's slot — the block
///    there goes, whatever it is;
/// 2. the base is set back to its `extended=false` state, which is what the
///    retraction's `set_block(pos, moving_piston, 276)` leaves behind once the
///    moving piston's two ticks are over.
///
/// Step 1 goes through `Host::edit_blocks`, not `Level.destroyBlock`, so the
/// bedrock does not drop. Vanilla's `removeBlock(false)` drops nothing either.
pub fn pass(
    host: &mut dyn Host,
    dimension: Dim,
    headless: &Headless,
    budget: &mut Budget,
) -> Outcome {
    if !budget.take() {
        return Outcome::Empty;
    }
    let base_name = support::name(host, headless.base);
    if base_name != "minecraft:piston" && base_name != "minecraft:sticky_piston" {
        return Outcome::Gone;
    }
    if !support::has_prop(host, headless.base, "extended", "true") {
        return Outcome::Gone;
    }
    let Some(face) = support::prop(host, headless.base, "facing") else {
        return Outcome::Gone;
    };
    let Some(direction) = support::direction_step(&face) else {
        return Outcome::Gone;
    };
    let head = support::rel(headless.base, direction, 1);
    let state = support::name(host, head);

    // A piston that grew its head back (a reloaded world, a second extension) is
    // not headless any more; retract it properly by leaving it alone.
    if state == "minecraft:piston_head" {
        return Outcome::Gone;
    }

    // The base is put back to `extended=false` first: if the deletion below were
    // to fail (an unloaded chunk), the piston must not stay in the extended state
    // that would let it try again next tick.
    // `facing` and `extended` are the only two properties a piston has, so the
    // state text is decided without asking the game for a default.
    let name = format!("{base_name}[facing={face},extended=false]");
    support::put(host, dimension.id(), headless.base, &name);

    if state == "minecraft:air" || state == "minecraft:cave_air" || state == "minecraft:void_air" {
        return Outcome::Empty;
    }
    if support::remove(host, dimension.id(), head) {
        Outcome::Broke { pos: head }
    } else {
        Outcome::Empty
    }
}

/// The blocks vanilla considers unbreakable by a piston's retraction. For the
/// documentation and for a reader wondering why bedrock is in the vocabulary at all:
/// the pass does not consult this list — it removes whatever is in the head's slot,
/// just as vanilla's `removeBlock` does.
pub const HARD: &[&str] = &[
    "minecraft:bedrock",
    "minecraft:barrier",
    "minecraft:end_portal_frame",
    "minecraft:reinforced_deepslate",
    "minecraft:command_block",
    "minecraft:chain_command_block",
    "minecraft:repeating_command_block",
    "minecraft:structure_block",
    "minecraft:jigsaw",
];
