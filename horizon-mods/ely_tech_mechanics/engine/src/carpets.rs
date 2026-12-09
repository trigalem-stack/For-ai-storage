//! Mechanic 1 — carpet duping on a slime or honey push.
//!
//! # The vanilla bug
//!
//! `PistonStructureResolver` collects a push list, and `PistonBaseBlock.moveBlocks`
//! then works in an order that leaves a hole:
//!
//! 1. it drops and destroys the blocks it cannot move (`toDestroy`);
//! 2. it writes a `moving_piston` at `pos + direction` for every pushed block,
//!    from the far end of the list back to its start — `shapes[i]` is read
//!    *before* anything is deleted;
//! 3. it deletes the pushed blocks' old positions (`deleteAfter`) in one pass.
//!
//! A carpet resting on a slime (or honey) block that a piston pulls is in the push
//! list: the slime's branch (`addBranchingBlocks`) adds every block attached to it.
//! In step 3 the block it rests on leaves its old position at the same moment the
//! carpet's *moved* copy was already written in step 2. Vanilla's
//! `CarpetBlock.updateShape` then runs with the arm's old position already air, so
//! the carpet that was going to be carried is popped as unsupported — **and the
//! moving piston still carries a carpet**, because step 2 copied its state first.
//!
//! One carpet therefore becomes a `moving_piston` that places a carpet again two
//! ticks later *and* a dropped item. That is the dupe: push a carpet on a slime,
//! get two.
//!
//! # What this mod does
//!
//! Horizon 26.3 ports the resolver faithfully, ordering included, and its own test
//! (`tnt_duper_3856_piston_keeps_original_and_primes_one_tnt`) pins the same
//! ordering for TNT, so the *moving* copy already happens. What does not always
//! follow is the second half: the popped carpet has to reach
//! `Level.destroyBlock`/`dropResources` in the same tick to become an item. This
//! module watches the push lists (`Hooks::piston_move`, the one place the resolved
//! structure is handed out) and, at the end of that tick
//! (`Hooks::level_tick_post`), makes sure every carpet the push carried and the
//! engine then popped exists as an item entity exactly once:
//!
//! * the old position is read back — if a carpet is still there the engine kept it
//!   (a slide), the moving copy is the only copy, and nothing is dropped;
//! * if it is gone, one `minecraft:item` entity of that carpet is summoned in
//!   vanilla's `Block.popResource` shape (`PickupDelay: 10`, `Age: 0`, a small
//!   upward `Motion`);
//! * an entry keyed by the tick the push was seen on keeps one carpet from being
//!   dropped twice when two pistons push it in the same tick.
//!
//! Both halves are reads through `Host::block` — one per pushed carpet, never more
//! than twelve — and one `Host::summon`. Nothing scans a chunk.

use horizon_client::mod_api::*;

use crate::support::{self, Budget, Dim, Names, MAX_WATCHED};

/// Every carpet colour, so a push list can be read by name. A content mod's own
/// carpet is not this mechanic's business.
pub const CARPETS: &[&str] = &[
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
];

/// Whether `name` is one of the carpets above.
pub fn is_carpet(name: &str) -> bool {
    CARPETS.iter().any(|carpet| *carpet == name)
}

/// The blocks a carpet can be duped off: the sticky ones a piston arm drags, and
/// the ones whose branch adds a carpet above them in the first place.
pub const CARRIERS: &[&str] = &["minecraft:slime_block", "minecraft:honey_block"];

/// One carpet the engine queued to move, kept for the end of the tick.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Queued {
    /// Where the carpet is *now* — its old position; the moved copy is a
    /// `moving_piston` along the push direction.
    pub pos: [i32; 3],
    /// The tick the push list was handed out on.
    pub tick: u64,
}

/// The carpets one dimension is waiting to check.
#[derive(Default)]
pub struct Dupes {
    pub queued: Vec<Queued>,
}

impl Dupes {
    /// Records a push list. `push` is `PistonMoveEvent::push`, in the resolver's
    /// own order; a carpet only counts when the block *below* it is a slime or
    /// honey block, because that is the arm whose removal pops it.
    ///
    /// Names come from the learnt id table (`support::Names`), because a level hook
    /// is the only place a push list is handed out and it has no `Host`.
    pub fn observe(&mut self, names: &Names, level: &dyn LevelHost, push: &[[i32; 3]], tick: u64) {
        if self.queued.len() >= MAX_WATCHED {
            // A very large farm: keep the freshest lists only.
            self.queued.drain(..MAX_WATCHED / 2);
        }
        for pos in push {
            let pos = *pos;
            if !names.at(level, pos).is_some_and(|name| is_carpet(name)) {
                continue;
            }
            let below = support::rel(pos, [0, -1, 0], 1);
            if !names
                .at(level, below)
                .is_some_and(|name| CARRIERS.iter().any(|carrier| *carrier == name))
            {
                continue;
            }
            if !self.queued.iter().any(|q| q.pos == pos && q.tick == tick) {
                self.queued.push(Queued { pos, tick });
            }
        }
    }

    /// Forgets entries from before `tick`: a chunk that unloaded, or a push whose
    /// tick never came.
    pub fn forget_before(&mut self, tick: u64) {
        self.queued.retain(|q| q.tick + 1 >= tick);
    }
}

/// The end of the tick a push was seen on: one dropped carpet per queued position
/// the engine popped.
///
/// Takes the queue by value so no `Host` call runs while the mod's mutex is held
/// (`Host::summon` can join the level, which fires `Hooks::entity_join_level` on
/// the same thread). Returns how many carpets were dropped.
pub fn settle(
    host: &mut dyn Host,
    dimension: Dim,
    due: &[Queued],
    colour: &str,
    budget: &mut Budget,
) -> u32 {
    let mut dropped = 0;
    for queued in due {
        if !budget.take() {
            break;
        }
        if is_carpet(&support::name(host, queued.pos)) {
            // Still there: the engine kept the carpet, so the moving copy is the
            // only copy, and dropping one here would be a second dupe.
            continue;
        }
        drop_carpet(host, dimension, queued.pos, colour);
        dropped += 1;
    }
    dropped
}

/// The carpet entity's NBT, as `ItemEntity`'s own save writes it.
///
/// `Item` is the stack: `id` and `count` are the lowercase keys Horizon's item
/// codec reads (`item_from_nbt`); `PickupDelay` ten ticks is what
/// `Block.popResource`'s item gets from `ItemEntity`'s default constructor; `Age`
/// zero so a fresh dupe does not despawn early; a little upward motion so a row of
/// dupes does not fold into one pile the instant it appears.
pub fn carpet_item_nbt(colour: &str) -> Compound {
    let stack = Tag::compound([
        ("id", Tag::String(colour.into())),
        ("count", Tag::Int(1)),
    ]);
    let mut nbt = Compound::new();
    nbt.insert("Item".into(), stack);
    nbt.insert("Health".into(), Tag::Short(5));
    nbt.insert("Age".into(), Tag::Short(0));
    nbt.insert("PickupDelay".into(), Tag::Short(10));
    nbt.insert(
        "Motion".into(),
        Tag::List(vec![
            Tag::Double(0.0f64.to_bits()),
            Tag::Double(0.2f64.to_bits()),
            Tag::Double(0.0f64.to_bits()),
        ]),
    );
    nbt.insert("OnGround".into(), Tag::Byte(0));
    nbt
}

/// Summons one carpet item at the block `pos`; `summon_at` centres it in the
/// block, as `Block.popResource` does.
pub fn drop_carpet(host: &mut dyn Host, dimension: Dim, pos: [i32; 3], colour: &str) {
    let nbt = carpet_item_nbt(colour);
    let _ = support::summon_at(host, dimension.id(), "minecraft:item", pos, nbt);
}

/// The carpet a block name is, as the `&'static str` the colour table stores.
pub fn colour_of(name: &str) -> Option<&'static str> {
    CARPETS.iter().copied().find(|carpet| *carpet == name)
}
