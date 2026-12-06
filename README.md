# dhturbo-1.7.10

An addon for [Distant Horizons](https://www.curseforge.com/minecraft/mc-mods/distant-horizons) (DH) on Minecraft
1.7.10. DH normally generates real chunks to build its distant terrain. This addon gives DH a generator that builds that
terrain straight from the world noise instead, with distant trees, so no chunks get generated.

It follows [Turbo for Distant Horizons](https://github.com/Pocky-l/dhturbo) by Pocky, which covers Minecraft 1.20.1 and
newer. This is an unofficial, separate project for 1.7.10.

## Requirements

- Minecraft 1.7.10 with Forge 10.13.4.1614
- Distant Horizons 3.4.0 for 1.7.10
- UniMixins

The addon takes over only the vanilla overworld. A world with a modded generator or biome source, and every other
dimension, stays with DH's own generator.

## Install

Download the jar from the [latest release](https://github.com/LexSong/dhturbo-1.7.10/releases/latest) and put it in your
`mods` folder next to DH.

## Build

You need JDK 17 or newer in `JAVA_HOME`. DH publishes no 1.7.10 jar to a maven repository, so point the build at your DH
jar:

```sh
./gradlew build -PdhJar=/path/to/DistantHorizons-3.4.0-1.7.10-forge.jar
```

The jar lands in `build/libs/`. Use the one without `-dev` or `-sources` in its name.

## License

MIT, see [LICENSE](LICENSE).
