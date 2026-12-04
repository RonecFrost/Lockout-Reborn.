# Lockout Reborn v0.2.6

Press H (rebind under Controls > Lockout Reborn) to toggle only the gameplay HUD. Inventory and pause boards remain available. Display button opens independent local scale controls (25–200% of default, fit capped); settings persist. Cancel round is accessible directly in inventory, pause and match setup for host/operators, with confirmation. Fresh starts generate candidate chunks, scan adjacent terrain, preload a 3x3 chunk area and add temporary teleport tickets. Teleports are checked before clearing inventory/XP, with best-effort rollback on failure. World generation may briefly pause the server.

# Lockout Reborn v0.2.5

Match setup shows the live majority target beside Board size (5/9, 13/25, 25/49, or 41/81). Changing the size updates the target immediately. Victory rules are unchanged.

# Lockout Reborn v0.2.4

Click a task in inventory, pause menu, or full board to open its guide. Item objectives show the exact required item ID and acquisition hints; crafting/collection objectives can show matching recipes from the current server recipe manager, including rotating ingredient alternatives. All 33 biome guides include terrain descriptions and an optional Minecraft Wiki photo link (no bundled third-party images). Music disc titles now name the exact track and item icons derive from required item IDs. No objective IDs or win rules changed.

# Lockout Reborn v0.2.3

Mining is now driven by confirmed player block breaks, and generic overworld ore goals accept their deepslate variants. Hunting uses player-attributed living-entity deaths. All matches begin with a three-second countdown and stopwatch starts at GO. Optional Fresh start (off by default, requires confirmation) erases participant inventory and XP, restores health/hunger, teleports everyone to a safe randomly chosen Overworld surface location 2–10k blocks from world spawn and sets individual respawn points. Existing advancements are preserved and previously completed advancement goals remain excluded. Advancement descriptions now explain how to earn them.

# Lockout Reborn v0.2.2

Every board tile shows a small category item in its lower-right corner: chest (obtain), crafting table (craft), sword (kill), pickaxe (mine), nether star (advancement), compass (biome), eye of ender (dimension), clock (activity), golden apple (condition). Open the normal inventory or pause menu and hover a tile to read its exact objective, difficulty and owner. The inventory board adapts to the available side space and does not intercept inventory slots. The full board and objective browser remain available. No match rules or objective catalog changes.

# Lockout Reborn v0.2.1

Open your inventory and click **Lockout** to configure and start matches. Choose Solo, Free-for-all or Teams, board size 3/5/7/9, and Easy, Quick, Normal or Long. Easy uses only easy objectives. Creative is permitted for solo testing; multiplayer excludes creative and spectators. The host/operator controls matches. Current board opens the detailed board. All objectives opens the searchable exclusions browser. Commands remain available. If start fails, the menu/chat shows the cause and server log records the exception.

# Lockout Reborn v0.2.0 — prototype source
Target: Minecraft Java 1.21.1, NeoForge 21.1.200 or newer within 21.1.x, Java 21. No other mods required.

## Build on Windows
1. Extract the whole ZIP. Install a Java 21 **JDK** (e.g. Eclipse Temurin), with `java` and `javac` available on PATH.
2. Double-click `BUILD_MOD.bat`. It downloads Gradle 8.14.3 from the official distribution service, checks the published SHA-256, and lets Gradle fetch Minecraft/NeoForge dependencies. Internet required. Alternatively run `gradle build` from an existing Gradle 8.14.3 installation.
3. If the build succeeds, find `build/libs/lockout-reborn-0.2.0.jar`. Do not put the source ZIP in a mods folder. If it fails, retain `build-log.txt`.
4. In CurseForge create a Minecraft 1.21.1 NeoForge profile, open its folder, and copy the JAR into `mods`. Every client and the dedicated server (if using one) needs the same mod version. Open a fresh world to LAN or use a dedicated server.

GitHub Actions workflow included as another build route, if you choose to put the source into your own GitHub repo. No repository was created or modified.

## Commands
World owner (even with cheats off) or server operator for management; status and preset export are available to all players. The game does not reset, teleport, clear inventories, or change worlds.
- `/lockout size 5` — next board size (3, 5, 7, 9)
- `/lockout difficulty quick` — quick/normal/long for next match
- `/lockout start` — all online non-creative/non-spectator players in free-for-all (2–8 sides), or solo automatically if only one eligible player is online
- `/lockout start solo` — start a stopwatch trial for yourself, even with other players online
- `/lockout start ffa @a` — explicit player selection; e.g. `@a[tag=contestant]`
- `/lockout start teams @a` — use vanilla scoreboard teams; unteamed players excluded
- `/lockout status` — score summary
- `/lockout stop` — clear current board
- `/lockout preset export` — copy the current preset as plain text to your clipboard (server console prints it)
- `/lockout preset disable hold:coal` — exclude an objective from future boards; autocomplete lists IDs
- `/lockout preset enable hold:coal` — re-enable the objective
- `/lockout preset reset` — enable every objective again, preserving size and difficulty

For team play use `/team add blue`, `/team add red`, `/team join blue PLAYER`, `/team join red PLAYER`. Side colors are assigned by the mod, not inherited from vanilla teams. Teams and participants are fixed at start. Late joiners can observe; reconnecting participants keep their place while the server remains running. Team members share claimed tiles, but cumulative individual tasks must be completed by one member. Two sides need a majority; more sides can win early when no other side can tie or overtake. Fully claimed tied boards are draws. Finished boards remain until cleared or a new match begins.

## Solo stopwatch mode
Complete a strict majority (5/9, 13/25, 25/49 or 41/81). Timer starts at board creation after baselines are established and freezes on the winning claim. Uses elapsed real time, not server ticks, so lag and pause menus count; the displayed timer is updated by the server roughly once per second of normal ticking. Death does not reset the timer or the claimed tiles. The final board/time remain visible until the next match or stop. There is no countdown, time limit or saved leaderboard. The host can launch solo in a survival world without enabling cheats. The same objective detection is used in solo and multiplayer.

## Objective browser and persistent presets
The Lockout inventory button is available even before a match. Open it and click **All objectives** to view the full catalog of 486 candidates. Search by title, description or stable ID. Cycle the filter buttons for category, difficulty and enabled/disabled state; sort by name ascending/descending, difficulty or type. Scroll the list or use page buttons. Click an objective to inspect the description, or click its status/Enable/Disable button to toggle it. Selecting an active board tile before opening the browser takes you to that objective. The full catalog also lives at `src/main/resources/lockout-goals.tsv`.

Changes are server-authoritative and immediately saved in `config/lockout-reborn-preset.txt` in the host's Minecraft installation (or dedicated server directory). The same installation shares the preset across worlds. Guests can browse/export but only the world owner or operators may edit. Exclusions affect the **next** board, never alter an active board or its completion threshold. If a tier is depleted, the generator fills available slots from other eligible tiers (Quick never uses hard objectives); if not enough unique objectives remain, it refuses to start with an explanatory message. The browser shows the full catalog, including goals that may be ineligible for the current world/player. The Copy preset button or `/lockout preset export` produces text such as:
```
# Lockout Reborn preset v1
size=5
difficulty=normal
disabled=hold:coal
disabled=kill:warden
```
Paste this text into chat when requesting permanent removals. Exclusions are reversible until the catalog is actually changed. To transfer a preset to another installation, close the server and replace its `config/lockout-reborn-preset.txt` with the exported text. The network protocol has changed; update every client and server to v0.2.0 together.

## UI
HUD is top-left, compact and translucent (tile backgrounds; icons remain opaque). Tile color and numeric side marker indicate ownership; scores below the board. Open your survival inventory and press `Lockout v` in the top-left to open a separate non-pausing detail screen, even when no match is active. Hover or click cells to inspect descriptions. Back returns to inventory. This is not an inline inventory dropdown yet. Use F1 to hide the HUD along with vanilla GUI.

## Objective tracking
The TSV catalog has 486 candidates, including 174 easy, 220 medium and 92 hard. Entries with unknown vanilla registry IDs and already-earned selected advancements are excluded before board generation. Exact target duplicates are prevented. Crafted, mined, killed and activity statistics use match-start baselines; item objectives are checked against carried inventory, including armor/offhand. Biome, dimension, XP and altitude use current player state. Advancements must be newly earned. Claims are authoritative on the server. Most checks run once per player tick; events in the same tick are resolved in server processing order. Players with prior items or current biome can claim immediately, so a fresh survival world is strongly recommended. Creative/spectator participants cannot claim; do not switch into these modes midmatch as statistic changes may otherwise be counted upon returning to survival. Some rare tasks require long travel or progression and may be impractical on certain seeds. No terrain feasibility scan or progression-aware filtering yet.

## Test status and limitations
- Plain Java rules and catalog compiled with JDK 21. Passed 12,000 ordinary and 3,000 exclusion-filtered randomized board generation checks, every solo score threshold for each size, stopwatch freeze tests, multiplayer victory/draw checks, preset round-trip and persistence tests. Reproduce by compiling `Goal.java`, `Goals.java`, `Rules.java`, `Presets.java`, `Stopwatch.java`, and `tests/LockoutTest.java`, copying the catalog resource to the output classpath and running LockoutTest.
- NeoForge dependency download unavailable in the authoring environment; the Minecraft integration has **not** been compiled or launched. This source is a prototype, not a tested or prebuilt JAR. API compatibility, rendering, network login and in-game task tracking need validation.
- Match state is in memory only: stopping/restarting the server clears it. Preset settings persist, but active/finished match state does not. No countdown, best-time leaderboard, progress bars per goal, configurable HUD opacity or per-goal seed feasibility checks yet. Vanilla objectives only. No automatic world reset or PvP restrictions.

## First multiplayer smoke test
1. Two players in a new survival world, `/lockout size 3`, `/lockout difficulty quick`, `/lockout start`.
2. Confirm identical board, distinct colors and score on both clients; open inventory and inspect a tile.
3. Complete one goal; verify only one side gets it. Repeat that action on the other player and verify no change.
4. Die/rejoin, check ownership persists, then complete five tasks or use stop. Test teams and a dedicated server next.

## First solo smoke test
1. Open inventory in a new survival world; click Lockout and All objectives before starting a match.
2. Search for `coal`, disable `hold:coal`, filter Disabled and verify it appears. Export and paste into Notepad to check the exact ID. Re-enable if desired.
3. `/lockout size 3`, `/lockout difficulty quick`, `/lockout start solo`. Check a 9-square board and an ascending timer with 0–5 progress (starting-state goals may claim immediately).
4. Complete five goals. Check the frozen time, final board and finish announcement; wait and verify that the result does not change.
5. Disable another objective and verify the current board is unchanged. Exit to title, open a new world in the same profile and verify exclusions persist.
