# SkySwordPlugin — full decompilation and 1.21.11 rewrite

## What was inspected

The repository originally contained only `SkySwordPlugin-1.0-1.21.11.jar`. I fetched the CFR 0.152 JavaScript/WebAssembly port from the npm registry, decompiled every plugin class from that JAR, and saved the recovered main-class source at [`SkySwordPlugin-original-decompiled.java`](SkySwordPlugin-original-decompiled.java). The resulting source matches the actual classes in the input JAR, including command handling, sword metadata, cooldown/use counters, platform ownership/restoration, and event handlers.

The original JAR's embedded Maven POM declared Paper API `1.21.4-R0.1-SNAPSHOT`; the filename alone did not make it a 1.21.11 build. The replacement Maven project now compiles against `paper-api:1.21.11-R0.1-SNAPSHOT` using Java 21, and sets the matching `api-version: '1.21.11'`. Paper's 1.21.11 source confirms that patch-level API versions are accepted and that `Player#getCurrentInput()` plus `org.bukkit.Input` are available.

## Prediction and collision changes

The old predictor only extrapolated a smoothed position delta and used a linear vertical estimate. It ignored control changes and camera turns, disabled its forward prediction during much of a jump, and could place a full snow block into the player's current body. Its Paper fail-move listener could also explicitly allow movement into one of its own blocks, explaining why a player could clip through a platform.

The replacement predictor now:

- Reads `Player#getCurrentInput()` every server tick: forward/back, left/right, sprint, sneak, and jump.
- Converts directional keys through the player's current yaw, so pressing forward after turning predicts along the new look direction; combines diagonal input without increasing diagonal speed.
- Blends current input with observed displacement and server velocity. Input gets more weight as ping rises, allowing a turn to affect the forecast before several delayed position updates arrive.
- Uses `ceil(ping / 40 ms) + 4` lead ticks, clamped to 4–18. At 200 ms this is 9 server ticks, giving the next 3×3 segment more warning before the player reaches the current platform edge. A fresh jump forecasts up to its estimated landing time (capped at 12 ticks), while falling estimates vertical motion with gravity and places the candidate below the future feet level.
- Remembers the last safe support plane for an airborne player, so jumping predicts the landing surface instead of chasing the rising Y coordinate.
- Checks the actual player bounding box against every block in the proposed 3×3 platform before placing it. This prevents the new platform itself from intersecting the player.
- Adds a narrow `PlayerFailMoveEvent` grace path for `MOVED_WRONGLY` only when the proposed player box is collision-free, supported by a plugin-owned snow block, and within a ping-scaled movement limit. `CLIPPED_INTO_BLOCK` and unsupported movement are never allowed, so it avoids the old rubber-band without opening a path through solid blocks.

The rest of the original sword, command, cooldown, charge, and platform restoration behavior is retained in the recovered source.

## Build and tests

The project is a normal Maven build now. Run `mvn clean verify` with Java 21; the dependency is the exact Paper API 1.21.11 snapshot. `MovementPredictionTest` tests look-yaw direction, strafing/diagonal normalization, sprint/sneak speed, inertial motion without directional input, and the 200 ms lead window.

The GitHub Actions workflow `.github/workflows/build-skysword.yml` is manually dispatched on the current branch. It compiles against Paper 1.21.11, runs the unit tests, uploads the build artifact, and commits the resulting JAR back to that same branch. The local workspace does not contain a running Paper server, so a real multiplayer test at 200 ms still needs to be performed on a server; no server plugin can guarantee perfect prediction during server TPS drops, packet loss, or abrupt movement changes the client has not yet sent.
