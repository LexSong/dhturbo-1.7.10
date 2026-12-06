# AGENTS.md

A Distant Horizons (DH) addon for Minecraft 1.7.10 on Forge 10.13.4.1614. It registers a DH world generator that builds
distant terrain from the world noise, so no chunks get generated. The target is the FTB Infinity Evolved modpack in
`D:/minecraft/instances/FTB Infinity Evolved`.

Reference sources sit next to this repo: `../distant-horizons` is DH itself, with its 1.7.10 port in `forge17/`.
`../dhturbo` is the addon this one follows, written for Minecraft 1.20.1 and newer.

## Workflow

- Commit at each natural step without waiting for review. The owner decided this for this repo, so it overrides the
  global rule to wait for approval.
- The repo is public on GitHub as `origin`. Push only when the owner asks.

## Build

- `./gradlew build`. `gradlew` starts on the JDK in `JAVA_HOME`, which must be 17 or newer. The build downloads its own
  JDKs: 25 for the Gradle daemon, pinned in `gradle/gradle-daemon-jvm.properties`, and 8 and 17 for the game.
- The DH jar we compile against comes from the target modpack's mods folder; see `dependencies.gradle`.
- Spotless fails the build on formatting. Fix it with `./gradlew spotlessApply`.
- Run `./gradlew --stop` before `./gradlew clean`. The Gradle daemon keeps `build/rfg/recompiled_minecraft-1.7.10.jar`
  open, so on Windows `clean` fails halfway while a daemon runs.
- Never look up a Minecraft field or method by name through reflection. Unit tests run with readable names, but the
  game's names are obfuscated, so such code passes the tests and fails in the game. Find the member by type, as
  `PrivateOverworld.setField` does.

## Tests

- `./gradlew test`. The vanilla reference is `PrivateOverworld`: vanilla's own generator run without a server. Tests
  that compare with decorated chunks read the test server's world through `ServerChunks`, so they skip themselves
  until `just pregen` has run once. Gradle does not see that world as a test input, so after `just pregen` run
  `./gradlew test --rerun`, or Gradle reports the old results.
- `just pregen` runs the mod in a Forge 1.7.10 dedicated server in `run/dhserver`, with only DH and UniMixins beside
  it. `run/` is gitignored, so on a new machine set it up again: run Forge's 10.13.4.1614 installer there with
  `--installServer`, copy DH and UniMixins from the modpack into `mods/`, and have the owner accept Mojang's EULA in
  `eula.txt`. Its `server.properties` sets a fixed seed and `server-ip=127.0.0.1`. Read DH's stored terrain from
  `world/data/DistantHorizons.sqlite`. Its `Mapping` column is zstd.
- For a check only the owner can do in the game, copy the jar into the modpack's mods folder as `dhturbo17-dev.jar`
  and ask them to test.
- Every approximation of the game's generation gets a test that runs the game's own generator on the same seed and
  reports the agreement as a number, such as the share of columns with the exact height.
