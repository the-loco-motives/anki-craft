# AnkiCraft: plan

A client-side Minecraft mod that talks to a running Anki desktop instance through the
[AnkiConnect](https://foosoft.net/projects/anki-connect/) add-on, so players can review their
due cards in an in-game screen without alt-tabbing.

---

## 1. Goals and non-goals

**Goals (v1)**
- Open a review screen with a keybind (default `K`).
- Pick a deck, see due counts (new / learning / review).
- Show the card front, reveal the back, answer with Again / Hard / Good / Easy, with Anki's
  own interval labels on the buttons.
- Answers go through Anki's real scheduler (FSRS or SM-2, whatever the user has set), so the
  results are the same as reviewing in Anki.
- Clear status when Anki is not running or AnkiConnect is missing.

**Non-goals (v1)**
- Editing, adding or deleting cards.
- Full HTML/CSS rendering (MathJax, JavaScript card templates, complex layouts).
- Audio playback.
- Any server-side component. The mod is client-only and works on any server. (The flashcard
  item and rewards that would need one are parked in section 6a.)

---

## 2. Key decisions

| Decision | Choice | Why |
|---|---|---|
| Build | **Architectury Loom**, Mojang mappings, `common/` + one module per loader | Same setup as `mc-multi-lang`, so the shared code ports across loaders unchanged and the build files can be copied from there. |
| Versions and loaders | 1.20.1 (Fabric + Forge), 1.21.1 (Fabric + NeoForge), 26.3 (Fabric + NeoForge) | The same matrix `mc-multi-lang` ships. See section 2a. |
| Language | Java 17 / 21 / 25, one per version branch | What each Minecraft version requires. `java.net.http` exists in all three. |
| Side | **Client only** for v1 | AnkiConnect runs on the player's own machine at `127.0.0.1:8765`. A server cannot and should not reach it. Fabric: `"environment": "client"`. Forge/NeoForge: client-dist entrypoint and a display test that ignores the server, so servers without the mod still accept the player. |
| HTTP | `java.net.http.HttpClient`, async (`sendAsync`) | Built into the JDK, no extra dependency to shade. Never block the render thread. |
| JSON | Gson (already bundled with Minecraft) | No extra dependency. |
| HTML parsing | A small lenient parser of our own (`render/CardHtml`), no dependency | Real Anki markup is too messy for regex, but a tag-and-style walker covers it; jsoup would add ~450 KB to every jar for features we don't use. |
| Config | `config/ankicraft.json`; optional Cloth Config screen (Mod Menu button on Fabric, Config button on Forge/NeoForge) | Same pattern as `mc-multi-lang`: works without either mod. |

### 2a. Versions, branches and releases (copied from mc-multi-lang)

- **One branch per Minecraft version.** `main` = 1.20.1, plus branches `1.21.1` and `26.3`.
  Each has its own `gradle.properties` (`minecraft_version`, `java_version`, loader and
  Fabric API versions, `enabled_platforms`) and `settings.gradle` (`fabric`+`forge` on 1.20.1,
  `fabric`+`neoforge` on the others).
- **26.3 is not obfuscated**, so that branch uses the `dev.architectury.loom-no-remap` plugin
  instead of regular Architectury Loom and needs JDK 25 to compile (Gradle still runs on 21).
- **Features land on every branch** as one PR per branch, named with the version suffix
  (`feat/review-screen-1.20.1`, `feat/review-screen-1.21.1`, `feat/review-screen-26.3`).
  Build the feature on `main` first, then port it; differences are mostly in rendering
  (`GuiGraphics`/`DrawContext` changes) and loader event wiring.
- **Release workflow lives only on `main`** (`.github/workflows/release.yml`). A `v1.2.3` tag
  on `main` or a manual run builds every branch at its tip in a matrix, checks that every
  branch has the same `mod_version`, renames jars to
  `ankicraft-<loader>-<minecraft>-<version>.jar`, and creates one **draft** GitHub release
  with a version/loader table in its notes.
- **Release steps:** bump `mod_version` on every branch → tag `main` → check the draft → publish.
- **README** on each branch carries the same Status table (Minecraft / Loader / Branch / Status)
  and says which branch you're on.
- Per-loader code to expect: keybind registration, the client command for `/ankicraft ping`
  (Fabric client command API vs Forge/NeoForge's client command event), the HUD overlay hook,
  and the config-screen button. Everything else lives in `common/`.

### Review strategy: drive Anki's own reviewer

AnkiConnect offers two ways to review:

1. **GUI reviewer actions (recommended)**: `guiDeckReview` → `guiCurrentCard` →
   `guiShowAnswer` → `guiAnswerCard(ease)`. Anki picks the next card, handles learning steps,
   new/review mixing, daily limits and burying exactly as it does normally. `guiCurrentCard`
   already returns the rendered question/answer HTML, the deck's CSS, the available buttons and
   the next-interval labels (`nextReviews`), which is everything the screen needs.
2. **Headless actions**: `findCards("deck:X is:due")` + `cardsInfo` + `answerCards`. This
   needs no Anki window but makes us re-create queue ordering and learning-step timing, which
   is easy to get subtly wrong.

v1 uses option 1. The cost: Anki's main window switches to the reviewer while the player
reviews in game. That's acceptable, and arguably reassuring, since the user can see it working.
Keep option 2 behind the `AnkiClient` interface as a possible "background mode" later.

---

## 3. AnkiConnect API surface used

All requests are `POST http://127.0.0.1:8765` with body
`{"action": ..., "version": 6, "params": {...}, "key": <optional apiKey>}`.
Responses are `{"result": ..., "error": null | "message"}`.

| Action | Used for |
|---|---|
| `version` | Connection check at startup / on screen open; require version ≥ 6. |
| `requestPermission` | First-run handshake; tells us whether an API key is required. |
| `deckNames` / `deckNamesAndIds` | Deck picker. |
| `getDeckStats` | New / learning / review counts per deck. |
| `guiDeckReview(name)` | Start reviewing a deck. |
| `guiCurrentCard` | Question, answer, CSS, buttons, `nextReviews`, cardId, deckName. Returns `null` when the deck is finished. |
| `guiStartCardTimer` | Make Anki's time-taken stats reflect in-game time. |
| `guiShowAnswer` | Keep Anki's reviewer state in sync when the player reveals the answer. |
| `guiAnswerCard(ease)` | Submit the answer (1 = Again ... 4 = Easy). |
| `guiUndo` | Undo the last answer (stretch goal). |
| `retrieveMediaFile(filename)` | Base64 image data for `<img>` tags (milestone 3). |
| `getNumCardsReviewedToday` | "Reviewed today" counter on the HUD/screen. |

Note: AnkiConnect rejects browser requests by `Origin`; a Java client sends no `Origin`
header, so the default `webCorsOriginList` works as is.

---

## 4. Architecture

```
common/src/main/java/dev/ankicraft/
├── AnkiCraft.java                // shared init: config, client instance (called by each loader)
├── config/
│   └── AnkiCraftConfig.java      // host, port, apiKey, timeoutMs, pauseGame
├── anki/
│   ├── AnkiClient.java           // interface: version(), decks(), startReview(deck), currentCard(), ...
│   ├── AnkiConnectClient.java    // HttpClient + Gson implementation, all CompletableFuture-based
│   ├── AnkiException.java        // connection refused, API error, timeout, bad version
│   └── model/                    // Deck, DeckStats, ReviewCard (question, answer, css, buttons, nextReviews)
├── render/
│   ├── CardHtmlParser.java       // Anki HTML -> list of styled lines (Minecraft Text)
│   └── MediaCache.java           // filename -> NativeImageBackedTexture (milestone 3)
├── review/
│   └── ReviewSession.java        // state machine; the only thing the screen talks to
└── screen/
    ├── DeckSelectScreen.java
    ├── ReviewScreen.java
    └── ConnectionErrorScreen.java

fabric/   Fabric client entrypoint: keybind, client command, HUD callback, Mod Menu button
forge/    (1.20.1) Forge client entrypoint and mod-list Config button
neoforge/ (1.21.1, 26.3) NeoForge client entrypoint and mod-list Config button
```

### Threading rule
Every AnkiConnect call returns a `CompletableFuture`. Results are applied with
`MinecraftClient.getInstance().execute(...)` so screen state only changes on the render
thread. The screen shows a small "loading" state while a request is in flight and ignores
input that would send a second, conflicting request.

### ReviewSession state machine

```
IDLE ──open──▶ CONNECTING ──ok──▶ DECK_SELECT ──pick──▶ LOADING_CARD
                   │                                       │
                   └──fail──▶ ERROR ◀──────fail────────────┤
                                                           ▼
                        ┌──── ANSWERED ◀──answer(1-4)── SHOWING_ANSWER
                        │                                  ▲
                        └──▶ LOADING_CARD ──card──▶ SHOWING_QUESTION ──reveal──┘
                                     │
                                     └──null──▶ DECK_FINISHED
```

### Card rendering (CardHtmlParser)
Anki gives us rendered HTML. v1 converts it to Minecraft `Text` lines:
- Block tags (`<div>`, `<p>`, `<br>`, `<li>`, `<hr>`) → line breaks; `<li>` gets a bullet.
- `<b>`, `<i>`, `<u>`, `<s>` → Minecraft text styles.
- `<span class="cloze">` and inline `color:` styles → coloured text (cloze in a highlight colour).
- `<img>` → `[image]` placeholder in v1, real texture in milestone 3.
- `[sound:...]` → `🔊` placeholder.
- On the answer side, strip the repeated front: Anki puts `<hr id=answer>` between them;
  render what comes after it, with the front shown dimmed above.
- Entities decoded, scripts/styles dropped, long lines word-wrapped to the panel width with
  `TextRenderer.wrapLines`, and a scrollable panel when content overflows.

*As built (M2):* the parser is our own (`common/.../render/CardHtml.java`), not jsoup. It also
turns `<ruby>` furigana into "base(reading)", drops `display:none`/`hidden` elements, and turns
`[anki:play:…]` audio tags into the placeholder. The answer is shown the way Anki renders it
(front, rule, back) rather than stripping the front. Known limit: templates that build their
content with JavaScript show only their static text.

---

## 5. User experience

**Review screen layout**
```
┌───────────────────────────────────────────────┐
│ Japanese::Vocab            12 new · 3 lrn · 40 │
│───────────────────────────────────────────────│
│                                               │
│                 食べる                          │
│                                               │
│  ─────────────── (after reveal) ────────────── │
│                 to eat                        │
│                                               │
│───────────────────────────────────────────────│
│ [Again <1m] [Hard 6m] [Good 10m] [Easy 4d]    │
│          Space: show answer · 1-4: answer      │
└───────────────────────────────────────────────┘
```

**Controls**: `Space`/`Enter` shows the answer, `1`–`4` answer, `Esc` closes,
`Ctrl+Z` undo (stretch), mouse works for all buttons.

**Pause behaviour**: `isPauseScreen()` follows the "Pause the game" setting, off by default, and
only takes effect in singleplayer. Whenever the game isn't paused, show a one-line note:
"The game keeps running while you review."

**Errors**: one friendly screen covering "Anki isn't running", "AnkiConnect isn't installed
(add-on code 2055492159)", "API key needed/wrong", and "AnkiConnect too old", with a Retry
button.

**Optional HUD (milestone 4)**: small corner text "Anki: 43 due", refreshed every few
minutes in the background, toggleable.

---

## 6. Milestones

### M0 – Project setup
- Copy the build skeleton from `mc-multi-lang`'s `main` branch: root `build.gradle`,
  `settings.gradle`, `gradle.properties`, Gradle wrapper, `common/` + `fabric/` + `forge/`
  build files. Strip the JEI/EMI/REI/Jade/WTHIT dependencies; keep Cloth Config and Mod Menu.
- Mod id `ankicraft`, client-only metadata on each loader.
- `git init`, `.gitignore`, `README.md` with the Status table, LICENSE.
- Create the `1.21.1` and `26.3` branches from `mc-multi-lang`'s matching branches the same
  way (26.3 with `loom-no-remap`).
- **Done when** `./gradlew :fabric:runClient` and the Forge/NeoForge `runClient` launch with
  the mod listed, on all three branches.
- **Status: done (2026-12-08).** All six dev clients reach the title screen with AnkiCraft
  loaded. One change from mc-multi-lang's build files: the Forge/NeoForge modules have no
  `loom.mods` block grouping common into the mod. With both that block and
  `developmentForge`/`developmentNeoForge`, Forge/NeoForge refused to start (two modules with
  package `dev.ankicraft`). Dropping the `development…` line instead (the first attempt) made
  the dev client load common from the plain classpath, where `Minecraft.getInstance()` is null;
  `/ankicraft ping` caught that on 26.3 NeoForge. So keep the `development…` line and no
  grouping; common then shows up as a separate "Generated Mod" in the dev client only.
  *Revised in M2:* that copy on the plain classpath came from `runtimeClasspath.extendsFrom
  common`, not from the grouping. Forge/NeoForge now group common into the mod with `loom.mods`
  and keep common's jar off the runtime classpath and out of `development…`, so the dev client
  lists one AnkiCraft. Fabric keeps the grouping and drops `developmentFabric` (the transformer
  stamps a placeholder `fabric.mod.json` into every jar listed there).

### M1 – AnkiConnect client (no UI)
- `AnkiConnectClient` with `version`, `deckNamesAndIds`, `getDeckStats`, `guiDeckReview`,
  `guiCurrentCard`, `guiShowAnswer`, `guiAnswerCard`.
- Error mapping: `ConnectException` → `ANKI_NOT_RUNNING`, timeout, API `error` string,
  version < 6.
- Unit tests against a tiny fake AnkiConnect (JDK `HttpServer` returning JSON fixtures).
- Debug command `/ankicraft ping` (client command) that prints the AnkiConnect version in chat.
- **Done when** tests pass and `/ankicraft ping` works with Anki open and gives a clear
  message with Anki closed.
- **Status (2026-12-08):** client, config and command written; 24 tests pass against a fake
  AnkiConnect, and `-PliveAnki` passes against a real Anki (read-only calls only). The in-game
  `/ankicraft ping` check is done by hand on each version. Found while testing: AnkiConnect's
  `getDeckStats` leaves out an empty "Default" deck, so M2's deck picker should only list
  decks that come back with stats.

### M2 – Playable review loop (MVP)
- Keybind → connection check → `DeckSelectScreen` → `ReviewScreen`.
- `ReviewSession` state machine, `CardHtmlParser` (text, styles, cloze, wrapping, scrolling).
- Interval labels on the buttons from `nextReviews`; buttons limited to what `buttons` says.
- "Deck finished" state with a "pick another deck" button.
- Remember the last deck in config.
- **Done when** a full deck session can be completed in game and the review log in Anki's
  browser shows the same answers.
- **Status (2026-12-08):** built on 1.20.1 as one `ReviewScreen` (deck picker and card view are
  states of the same screen) opened with **K**. Before answering, the session checks that Anki
  still shows the same card, so answering in Anki meanwhile can't misplace an answer. 56 tests
  pass; the in-game check is done by hand.

### M3 – Rich content
- Images: `retrieveMediaFile` → decode → `NativeImage` → registered dynamic texture,
  scaled to fit, cached per session and released on close.
  *Done early, in the M2 PR:* decoded off the game thread with the JDK's ImageIO (PNG, JPEG,
  GIF, BMP) and TwelveMonkeys' pure-Java WebP reader (bundled, relocated under
  `dev.ankicraft.shadow`, about 400 KB; mining tools save WebP); SVG still shows `[image]`; shrunk to at most 512 px, sized like a browser
  at 100% (CSS pixels ÷ GUI scale, honouring `width`/`height` attributes), capped at 3/5 of the
  card view's height, and released when the card changes or the screen closes.
- Better CSS support: honour `text-align`, font colour, and the card's `.card` background
  colour if it's readable.
- Basic LaTeX/MathJax fallback: show the source text in a monospace style.
- **Done when** an image-occlusion-free picture deck and a cloze deck both render legibly.
- *Built:* the `<style>` block Anki puts at the top of each card is read for simple rules (a tag,
  a class, or both, optionally after `.card`/`html`/`body`): colour, bold, italic, underline,
  strike-through, `display: none` and `text-align`. Lines follow `.card`'s `text-align`, then
  their block's (also `<center>` and `align=`); with no stylesheet at all they stay centred. The
  screen is dark, so cards show the way Anki's night mode shows them: night-mode rules
  (`.nightMode .cloze`, `.card.night_mode`) win, a `.card` background is drawn only when it's
  dark or comes from a night-mode rule (the default white is ignored), and any colour with a
  contrast under 3:1 against the background falls back to a readable one. MathJax source
  (`\(...\)`, `\[...\]`) loses its delimiters and shows in the game's Unicode font; display
  maths gets its own line.

### M4 – Polish and config
- Mod Menu + Cloth Config screen: host, port, API key, timeout, pause in singleplayer, HUD
  on/off, default deck.
- HUD due counter, "reviewed today" counter.
- Undo via `guiUndo`.
- GUI scale and long-content testing; translation keys (`en_us.json`).
- **Done when** settings persist and the mod feels finished at GUI scales 1–4.
- *Built:* the settings screen is the mod's own (no Cloth Config needed), opened from Mod Menu
  or the Forge/NeoForge mods list: review key, pause in singleplayer (off by default), AnkiConnect host/port/API
  key/timeout, and a Test connection button. It saves on Done or Escape and reconnects with the
  new settings. Undo (button in the corner, or Ctrl+Z) takes back answers given in the current
  session through `guiUndo`. The answer buttons shrink to fit narrow screens.
- *Dropped:* the HUD due counter and a default deck (the review key always opens the deck
  list). Both were built and then taken out to keep the mod simple.

### M4.5 – Port and release
- Port M1–M4 to the `1.21.1` and `26.3` branches (one PR per branch, version-suffixed names).
- Add the release workflow to `main`, adapted from `mc-multi-lang` (jar name `ankicraft`,
  same three-branch matrix, draft release).
- **Done when** a `v1.0.0` tag produces a draft release with six jars (three versions × two
  loaders), each tested once in its dev client.
- *Built:* M1–M4 were ported to every branch as they were made. `main` has
  `.github/workflows/release.yml`: a `v*` tag (or Run workflow) builds `main`, `1.21.1` and
  `26.3`, stops if their `mod_version`s differ from the tag, and creates a draft release with
  `ankicraft-<loader>-<minecraft>-<version>.jar` for each. Every branch is at `1.0.0`, and the
  README has a Download section.

### Client-only extras (optional)
- Prompt "Review 5 cards?" when the player sleeps, dies or opens the pause menu.
- Streak tracking, stored locally.

---

## 6a. Later: features that need the mod on server and client

Deferred on purpose. Both turn AnkiCraft from a client-only mod into one that must be
installed on both sides, so they change the metadata (Fabric `environment: "*"`, a normal
display test on Forge/NeoForge) and mean players without the mod can't join a server that has
it. Keep v1 clean enough that this is an addition, not a rewrite: all AnkiConnect code stays
client-side, and nothing in `common/` assumes there is no server.

**Flashcard item**
- A registered item (`ankicraft:flashcard`) with its own texture, craftable (paper + book?)
  or given by command.
- Right-click on the client opens the review screen; the server only needs the item to exist.
  Registering an item is what forces the server-side install.
- Fun options: it shows the due count in its tooltip, or the stack size mirrors due cards.

**Gameplay rewards**
- Client sends a C2S packet ("answered a card, ease N") after each `guiAnswerCard` succeeds.
- Server grants a reward (XP, a short buff, an item) per answer.
- The server can't check Anki, so the client can lie. Mitigate with a server-side rate limit
  (for example at most one reward per few seconds and a daily cap), a server config toggle,
  and off by default.
- Possibly only while holding the flashcard item, which ties the two features together.

Implementation then needs: a shared networking layer (Fabric networking API vs
Forge/NeoForge payload registration, which differs per version branch), item registration
per loader, and a server config file.

---

## 6b. Later: a 1.12.2 port

1.12.2 is still widely played, mostly in big Forge modpacks. A port is mostly a rewrite of
the screens, so it is planned as its own track, not a fourth row in the current setup.

### What changes

| Area | Current branches | 1.12.2 |
|---|---|---|
| Loader | Fabric + Forge/NeoForge via Architectury Loom | **Forge only** (14.23.5.2860). Architectury Loom can't build 1.12. Legacy Fabric exists but has few players, so it's not planned. |
| Build | Architectury Loom, Mojang mappings | Single-project Forge build on **RetroFuturaGradle** (as in CleanroomMC's 1.12.2 template), MCP `stable_39` names, Gradle 8 |
| Java | 17 / 21 / 25 | Game runs on **Java 8**. Source can use modern syntax through **Jabel**, but not newer APIs or records |
| Metadata | `fabric.mod.json`, `mods.toml` | `mcmod.info`; `@Mod(clientSideOnly = true, acceptableRemoteVersions = "*")` |
| Lang | `en_us.json` | `en_us.lang` (`key=value`) |
| Input | GLFW key codes, `KeyEvent` | LWJGL 2 `Keyboard` codes, `keyTyped(char, int)`, `Mouse.getEventDWheel()` |

### Shared code (about 1,600 lines without Minecraft imports: `anki/`, `review/`, `render/`, `config/`)

This code ports as Java 8. The parser, session logic and their tests stay the same; only the
Java features change:
- `java.net.http.HttpClient` (Java 11) → `HttpURLConnection` on a small worker pool. This
  touches only `AnkiConnectClient`; it still returns `CompletableFuture`s, which Java 8 has.
- 21 `record`s → small final classes (Jabel can't do records: they need `java.lang.Record`).
- The `sealed` session `State` → a plain interface. Pattern-matching `instanceof` and arrow
  `switch` stay, through Jabel.
- `List.of`/`Map.of`, `Stream.toList()`, `isBlank()`/`strip()` → Java 8 equivalents.
- Gson is bundled with 1.12.2 (2.8.0), so the config and JSON code stays.
- TwelveMonkeys WebP needs Java 8 support. Pin the newest release that still has it, and
  shade and relocate it as now.
- The 76 JUnit 5 tests run on Java 8 unchanged, apart from the record accessors.

To keep fixes in step, the shared code could later move to Java 8 on every branch. That's a
separate decision, not part of this port.

### Screens (about 1,150 lines, rewritten against 1.12 GUI classes)

| Now | 1.12.2 |
|---|---|
| `Screen`, `GuiGraphics`/extractor, `Button.builder` | `GuiScreen.drawScreen`, `GuiButton` + `actionPerformed`, `Gui.drawRect` |
| `Component` runs with RGB, bold, italic | `FontRenderer.drawString(text, x, y, color)` per run; bold/italic via `§l`/`§o` |
| `uniform` font for maths | No such font: maths uses the normal font (the unicode font only if the player turned it on) |
| `NativeImage` + `DynamicTexture` | `BufferedImage` → `DynamicTexture`, drawn with `GlStateManager` + `Gui.drawModalRectWithCustomSizedTexture` |
| Tooltips | `drawHoveringText` |
| Pause | `doesGuiPauseGame()` |
| Settings via Mod Menu / `IConfigScreenFactory` | `IModGuiFactory` (Config button in the Forge mods list); the edit boxes are `GuiTextField` |
| `KeyMapping` | `KeyBinding` + `ClientRegistry.registerKeyBinding` |
| `/ankicraft ping` (client command API) | `ClientCommandHandler.instance.registerCommand` with a `CommandBase` |
| Client tick | `TickEvent.ClientTickEvent` on `MinecraftForge.EVENT_BUS` |

Layout code (rows, alignment, wrapping, scrolling, the button row shrinking to fit, Undo
top-left, × top-right) carries over; only the drawing and widget calls change.

### Milestones

- **P0 – Scaffold.** `1.12.2` branch from the RetroFuturaGradle/Jabel template; an empty
  client-only mod loads in `runClient` on Java 8; README notes the branch. *Done when* the
  dev client starts and the jar loads in a plain Forge 1.12.2 install.
- **P1 – Shared code on Java 8.** Copy `anki/`, `review/`, `render/`, `config/` and their tests,
  then down-port as above. *Done when* all tests pass with Java 8 and `-PliveAnki` works.
- **P2 – Review screen.** Deck list, card text with colours/alignment/background, images,
  scrolling, answer buttons, audio replay, Undo, ×. *Done when* the M2–M3 manual checklist
  passes in game.
- **P3 – Settings, key, command.** Settings screen via `IModGuiFactory`, the K key,
  `/ankicraft ping`. *Done when* the M4 checklist passes.
- **P4 – Release.** Add `1.12.2` to the release matrix: JDK 8 next to 21/25, and the jar
  comes from `build/libs/` rather than `<loader>/build/libs/`. The branch joins the shared
  `mod_version`, and the README tables gain a row. *Done when* a tag produces seven jars.

### Risks

- **Old toolchain.** RetroFuturaGradle and the 1.12 Maven repositories are community-run.
  Pin versions, and let the release workflow's retries cover flaky downloads.
- **Fonts.** The 1.12 font lacks some glyphs the modern one has (CJK comes from the unicode
  pages and looks different). Check with real Japanese and maths cards in P2.
- **Two copies of the shared code.** A fix to the parser or session must be applied to
  `1.12.2` by hand, like the screen code on the other branches today.
- **Java 8 TLS/HTTP** don't matter: AnkiConnect is plain HTTP on localhost.
- **Cleanroom** (a Java 21+ 1.12.2 loader) runs Forge mods. Check once that the jar works
  there, but don't target it.

---

## 7. Testing

- **Unit**: `CardHtmlParser` with a folder of real card HTML fixtures (basic, reversed,
  cloze, lists, images, Japanese furigana `<ruby>`), and `AnkiConnectClient` against the
  fake server, including error and timeout cases.
- **Manual checklist** per release: Anki closed; Anki open without AnkiConnect; API key set;
  each of the four answers; deck finishes mid-session; closing the screen mid-card and
  reopening; GUI scale 1 and 4; singleplayer and a multiplayer server.
- **Scheduler parity check**: review 20 cards in game, then confirm in Anki's Browse →
  Card Info that review entries and intervals match.

---

## 8. Risks and open questions

| Risk | Mitigation |
|---|---|
| Anki's main window must be open and the GUI actions take it over | Document it; Anki can sit minimised. Consider headless mode (option 2) later. |
| Complex card templates (JS, heavy CSS) render poorly as plain text | Text fallback is readable for most decks; show a "view in Anki" hint when the parser drops scripts. |
| AnkiConnect is single-threaded; a slow request stalls the next | One request in flight at a time per session; 5 s default timeout. |
| Player gets hurt while reviewing in multiplayer | Warning on first use; optional auto-close when taking damage. |
| MC version churn breaks screens/rendering APIs across the three branches | Keep rendering code in `screen/`/`render/` only so a port touches few files. |
| Branches drift apart | Port each feature to all three branches before starting the next; the release workflow refuses mismatched `mod_version`s. |
| `<ruby>` (furigana) has no Minecraft equivalent | Render as `base(reading)` in v1. |

**Decided**
- Versions and loaders follow `mc-multi-lang`: 1.20.1 Fabric/Forge, 1.21.1 and 26.3
  Fabric/NeoForge, one branch each, one combined draft release.
- The flashcard item and gameplay rewards are wanted but deferred (section 6a), because they
  need the mod on the server too.
