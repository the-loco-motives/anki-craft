# AnkiCraft

Review your [Anki](https://apps.ankiweb.net/) cards inside Minecraft. The mod talks to Anki on
your own computer through the [AnkiConnect](https://ankiweb.net/shared/info/2055492159) add-on.

**Status: early development (M2).** You can pick a deck and review its cards in game, images
included (PNG, JPEG, WebP, GIF, BMP). Audio and a config screen come later. See [PLAN.md](PLAN.md) for the roadmap.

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

## Usage

1. Install the [AnkiConnect](https://ankiweb.net/shared/info/2055492159) add-on in Anki
   (Tools → Add-ons → Get Add-ons, code `2055492159`) and keep Anki open.
2. In Minecraft, pick a review key in AnkiCraft's settings (Mod Menu, or the mods list on
   Forge/NeoForge) or under Controls → AnkiCraft; it starts unbound. Press it to open the
   review screen, pick a deck, and review:

   | Key | Does |
   |---|---|
   | Space / Enter | Show the answer, then answer **Good** |
   | 1 2 3 4 | Again, Hard, Good, Easy |
   | R (or the ♪ button) | Play the card's audio again (Anki plays it, on your computer) |
   | ↑ ↓ / mouse wheel | Scroll a long card, or move through the deck list |
   | Esc | Close |

   Answers go straight to Anki's own reviewer, so Anki's scheduler and review log stay in charge.
   The game pauses in singleplayer; on servers it keeps running.
3. `/ankicraft ping` checks the connection if something isn't working.

## Configuration

`config/ankicraft.json` is created on first launch:

| Option | Default | What it does |
|---|---|---|
| `host` | `127.0.0.1` | Where AnkiConnect listens |
| `port` | `8765` | AnkiConnect's port |
| `apiKey` | empty | AnkiConnect's API key, if you set one in its config |
| `timeoutMs` | `5000` | How long to wait for Anki, in milliseconds |
| `lastDeck` | empty | The deck you opened last; the picker highlights it |

## Building

Needs JDK 21 or newer for Gradle, plus JDK 25 to compile (Gradle downloads it if it isn't installed).

```
./gradlew build
```

Jars are written to `fabric/build/libs/ankicraft-fabric-<version>.jar` and
`neoforge/build/libs/ankicraft-neoforge-<version>.jar`.

Tests (`./gradlew build` runs them too). They use a fake AnkiConnect, so Anki doesn't need to
be open. Add `-PliveAnki` to also run read-only checks against a running Anki:

```
./gradlew :common:test
./gradlew :common:test -PliveAnki
```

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
