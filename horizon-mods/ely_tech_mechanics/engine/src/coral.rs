//! Mechanic 2's marker bookkeeping — the dead coral fan as a *required* part of
//! the machine.
//!
//! # Why the fan is not decoration
//!
//! In vanilla the TNT duper does not work without a dead coral fan in the middle.
//! The fan is what makes it work, twice over:
//!
//! * **It is the thing destroyed.** `CoralFanBlock`/`CoralWallFanBlock` has
//!   `PushReaction.DESTROY`, so `PistonStructureResolver.addBlockLine` puts it in
//!   `toDestroy` rather than in `toPush`. `PistonBaseBlock.moveBlocks` therefore
//!   calls `setBlock(air)` on it *inside* the push, which is a block update the
//!   TNT behind it did not ask for.
//! * **That update is the BUD.** `TntBlock.updateShape` sees a changed neighbour,
//!   and with the piston powered and the TNT still in the grid, `TntBlock.prime`
//!   spawns a primed entity. The TNT *block* then continues through the same
//!   `moveBlocks` call and is removed by `deleteAfter`, i.e. turned into a
//!   `moving_piston` carrying TNT — which lands as TNT again.
//!
//! So the fan is simultaneously the marker (the slot must hold a *dead* fan, a
//! live one is waterlogged and pushes differently) and the trigger. A duper with
//! any other block in that slot does nothing.
//!
//! # What this module keeps
//!
//! A trait mod cannot read a block name out of a `BlockStateId`, so the fan the
//! push destroyed cannot be read back afterwards. This module remembers every fan
//! the mod sees, per position: its exact id (a wall fan keeps its `facing`, and
//! the block a fan stands on may be a piston with a particular `facing`), so
//! `tnt::rearm` can put **the same fan** back rather than a generic one.
//!
//! It also answers the one question `tnt.rs` asks before it arms anything: was
//! there really a dead fan here, or is this a TNT block a player is pushing with a
//! fan-shaped gap in front of it?

use std::collections::BTreeMap;

use horizon_client::mod_api::*;

use crate::support::{self, MAX_WATCHED};
use crate::tnt::DEAD_FANS;

/// A fan the mod has seen, with what is needed to place it again.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Fan {
    /// The fan's block id, one of [`DEAD_FANS`].
    pub name: &'static str,
    /// Its `facing` property, for a wall fan (`north`, `south`, `east`, `west`);
    /// `None` for a standing fan, which has none.
    pub facing: Option<String>,
    /// The tick it was last seen in place.
    pub tick: u64,
}

impl Fan {
    /// The state to write, as `/setblock` takes it: a standing fan by name, a wall
    /// fan with the `facing` it had.
    pub fn state(&self) -> String {
        match &self.facing {
            Some(face) if self.name.contains("wall_fan") => {
                format!("{}[facing={face}]", self.name)
            }
            _ => self.name.to_owned(),
        }
    }

}

/// The fans one dimension remembers.
#[derive(Default)]
pub struct Fans {
    /// Keyed by position; a duper has one, and a world has a few dozen.
    pub known: BTreeMap<[i32; 3], Fan>,
}

impl Fans {
    /// Notes the fan at `pos` if there is one, through `Host::block` and
    /// `Host::block_property`.
    ///
    /// Called from the push scan (`tnt::Dupers::observe`, once per candidate) and
    /// from `Hooks::random_tick` for fans the engine ticks; a fan that is never
    /// seen cannot be restored, and one that is seen once stays known for the
    /// process's lifetime because positions of dupers do not move.
    pub fn note(&mut self, host: &dyn Host, pos: [i32; 3], tick: u64) {
        let name = support::name(host, pos);
        if !crate::tnt::is_dead_fan(&name) {
            return;
        }
        let facing = support::prop(host, pos, "facing");
        self.remember(pos, &name, facing, tick);
    }

    /// The same, from a name already read: the split exists so no `Host` call
    /// happens with the mod's mutex held.
    pub fn remember(&mut self, pos: [i32; 3], name: &str, facing: Option<String>, tick: u64) {
        let Some(name) = DEAD_FANS.iter().find(|fan| **fan == name).copied() else {
            return;
        };
        if self.known.len() >= MAX_WATCHED && !self.known.contains_key(&pos) {
            // Keep the map bounded; a player with more than 512 dupers in one
            // dimension is past anything this mod needs to remember.
            if let Some(oldest) = self
                .known
                .iter()
                .min_by_key(|(_, fan)| fan.tick)
                .map(|(pos, _)| *pos)
            {
                self.known.remove(&oldest);
            }
        }
        self.known.insert(
            pos,
            Fan {
                name,
                facing,
                tick,
            },
        );
    }

    /// The fan remembered at `pos`, if any.
    pub fn get(&self, pos: [i32; 3]) -> Option<&Fan> {
        self.known.get(&pos)
    }

    /// Forgets a position whose fan the mod itself put back, so the next cycle
    /// re-reads it instead of trusting a stale `facing`.
    pub fn forget(&mut self, pos: [i32; 3]) {
        self.known.remove(&pos);
    }

}
