# SkySwordPlugin: recovered behavior and movement fix

## Input and target

The only upstream implementation available in this repository was `SkySwordPlugin-1.0-1.21.11.jar`; there were no Java sources. Its class files are Java 21 bytecode (class-file major 65). I inspected the class methods and their Bukkit/Paper symbols and preserved the original classes rather than replacing the plugin's sword, command, cooldown, or platform-lifecycle behavior.

The embedded Maven metadata declares Paper API `1.21.4-R0.1-SNAPSHOT`, while the filename says 1.21.11. The original bytecode uses Bukkit/Paper APIs that remain present in Paper 1.21.11. The descriptor continues to use `api-version: '1.21'`, which is the Bukkit API-version format (not a patch-version field).

## Problems identified

`handlePlayerTick` runs once per server tick. It estimates horizontal movement from a smoothed previous displacement and current position, predicts a future block using `1.5 + leadTicks * 0.5`, and checks if the projected vertical position is within one block of the current floor. Two implementation choices caused missed support:

1. While jumping, it applied `vy * horizon` to the projected Y. That could move the estimate several blocks above the take-off surface, fail the one-block check, and suppress the forward platform even while the player was moving horizontally.
2. Its positive-vertical-speed branch skipped forward placement outright. A player who jumped while running therefore kept only the block directly under the take-off point; that is not sufficient to cover the landing point.

For falling, the target Y was estimated with only `vy * 3`, and the ping lead was capped at an effective 5.5-tick total horizon. That delayed/block-height estimate did not leave enough time for client-visible movement at higher latency.

## Changes in 1.1.0

- The projected horizontal route now stays on the current support level while computing the route. Vertical ascent no longer invalidates horizontal prediction.
- Horizontal route placement is permitted during ascent as well as descent; it still requires detected horizontal motion and still passes the original occupied-block, support, and platform checks.
- Ping lead now scales at 3 ticks per 100 ms of reported ping, rounded and clamped to 2–8 ticks. With the original extra 1.5 ticks and 0.5 weighting, a reported 200 ms ping yields a 4.5-tick route horizon (instead of 3.5 ticks).
- Falling placement looks 4.5 ticks ahead instead of 3 ticks.
- The original collision avoidance and owned-platform checks are retained. In particular, `tryPlace` rejects a block inside the player's current body, and the Paper fail-move hook only permits clipping into the plugin's own snow blocks.

## Build and verification

Run `python3 tools/patch_skysword.py` from the repository root to reproduce the patched JAR. This is a bytecode-preserving patch/repack, not a source-level Maven rebuild: there is no upstream Java source and the build sandbox cannot retrieve Paper's Maven repository. The script validates the exact original Java 21 class layout before modifying it; it fails closed if that layout changes.

Run `python3 -m unittest discover -s tests -v` to check the bytecode edit locations, Java 21 class-file version, latency math and metadata. The produced JAR also passes `unzip -t`; the patch tool parses the classfile structure and enforces the expected Java 21 layout before making its edits. A live Paper server/player session was not available in this workspace, so networked in-game behavior still needs a real server test. No predictor can guarantee a perfect landing under arbitrary packet loss, server lag, or latency spikes; this widens the prediction window but does not change network physics.
