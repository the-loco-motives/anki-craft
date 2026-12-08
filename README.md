# AnkiCraft

Review your [Anki](https://apps.ankiweb.net/) cards inside Minecraft. The mod talks to Anki on
your own computer through the [AnkiConnect](https://ankiweb.net/shared/info/2055492159) add-on.

**Status: early development (M0, project setup).** It loads, but doesn't do anything yet.
See [PLAN.md](PLAN.md) for the roadmap.

## Status

| Minecraft | Loader | Branch | Status |
|---|---|---|---|
| 1.20.1 | Fabric | `main` | In development |
| 1.20.1 | Forge | `main` | In development |
| 1.21.1 | Fabric | `1.21.1` | In development |
| 1.21.1 | NeoForge | `1.21.1` | In development |
| 26.3 | Fabric | `26.3` | In development |
| 26.3 | NeoForge | `26.3` | In development |

Each Minecraft version lives on its own branch. **This is the `26.3` branch.**

The mod is client-only: servers don't need it, and you can join servers that don't have it.

## Building

Needs JDK 21 or newer for Gradle, plus JDK 25 to compile (Gradle downloads it if it isn't installed).

```
./gradlew build
```

Jars are written to `fabric/build/libs/ankicraft-fabric-<version>.jar` and
`neoforge/build/libs/ankicraft-neoforge-<version>.jar`.

Dev clients:

```
./gradlew :fabric:runClient
./gradlew :neoforge:runClient
```

## Project layout

Built with [Architectury Loom](https://github.com/architectury/architectury-loom) and Mojang's
official mappings, so the shared code ports across loaders unchanged.

```
common/   Loader-independent code (vanilla classes only)
fabric/   Fabric client entrypoint
neoforge/ NeoForge client entrypoint (never loaded on a dedicated server)
```

## License

MIT
