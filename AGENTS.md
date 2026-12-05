# AGENTS.md

A Distant Horizons (DH) addon for Minecraft 1.7.10 on Forge 10.13.4.1614. It registers a DH world generator that builds
distant terrain from the world noise, so no chunks get generated. The target is the FTB Infinity Evolved modpack in
`D:/minecraft/instances/FTB Infinity Evolved`.

Reference sources sit next to this repo: `../distant-horizons` is DH itself, with its 1.7.10 port in `forge17/`.
`../dhturbo` is the addon this one follows, written for Minecraft 1.20.1 and newer.

## Workflow

- Commit at each natural step without waiting for review. The owner decided this for this repo, so it overrides the
  global rule to wait for approval.

## Build

- `./gradlew build`. JDK 21 from `JAVA_HOME` runs Gradle, and the build downloads its own JDKs 8, 17 and 25.
- Spotless fails the build on formatting. Fix it with `./gradlew spotlessApply`.
- Do not run `./gradlew clean`. The Gradle daemon keeps `build/rfg/recompiled_minecraft-1.7.10.jar` open, so on Windows
  `clean` fails halfway.

## Tests

- Every approximation of the game's generation gets a test that runs the game's own generator on the same seed and
  reports the agreement as a number, such as the share of columns with the exact height.
