# CG Splits

A RuneLite plugin with LiveSplit-style auto-splits and personal bests for the Corrupted Gauntlet.

Times are counted in game ticks (0.6s each) from entering the instance. When a run finishes, the game's own "Challenge duration" and "Preparation time" chat messages are stored as the official times.

## Splits

Splits are milestones, like on paceman.gg. Each milestone is recorded the first time it happens, in whatever order your prep route reaches it, and compared with the tick your PB reached the same milestone.

| Milestone | Trigger |
|---|---|
| 1st Weapon | Any corrupted staff, bow or halberd in your inventory or equipment |
| Demi Killed | First demi-boss (bear, dragon or dark beast) killed |
| Perfected Weapon / 2nd Perfected | First and second distinct perfected weapon types |
| Preparation | Entering the Hunllef room |
| 75% / 50% / 25% | The Hunllef first below that much health (49.9% counts for 50%, 50.0% doesn't), timed from the start of the run. Uses the exact HP from the boss health bar at the top of the screen when it's there |
| Hunllef | The whole fight, from Enter to the kill. Listed under it, each quarter of the Hunllef's HP on its own: **100-75**, **75-50**, **50-25** and **25-0**, so you can see where your damage dropped off |
| Finish | When the kill counts: the game's clock runs a few ticks past the Hunllef's HP hitting 0, so the timer keeps going through the death animation and then locks to the official "Challenge duration" |

Every run is saved as JSON in `~/.runelite/plugin-data/cg-splits/` (RuneLite moves runs from the older `~/.runelite/cg-splits/` folder there automatically), completed or not. Runs that reached the Hunllef room each get their own file in `runs/`. Resets (runs that never got there) all share one file, `resets.json`, with one run per line, so thousands of resets don't mean thousands of files. Resets saved as separate files by older versions are moved into `resets.json` the next time the plugin starts. Each run records how the run ended (completed, died, left or abandoned), whether you entered the Hunllef room with **T1 armour** (helm, body and legs, any tier) or **No Armour**, and which perfected weapons you'd made by then. Partial sets (one or two pieces) count as an **erm Enter**.

Overall play time (session time added up across every session, including ones you reset) is saved to `~/.runelite/plugin-data/cg-splits/playtime.json`. A **reset** is a run that ended before reaching the Hunllef room.

Entering the Hunllef room without ever holding a corrupted weapon isn't treated as a real enter: the run isn't saved and doesn't count towards EPH or average enter.

Runs on special worlds (Leagues, Deadman, Fresh Start, beta, tournament, quest speedrunning and similar) are timed on screen but never saved, and don't count towards your PB, splits or session.

Times under a minute are shown without minutes (`6.0`, not `0:06.0`).

## On-screen boxes

- **Timer:** **Preparation:**, optionally **75%:**, **50%:** and **25%:**, and **Finish:**, all timed from the start of the run and shown only while you're inside the instance. The colours follow **Set Threshold** (below). Turn it off with **Show Timer**. **Show 75% HP Split**, **Show 50% HP Split** and **Show 25% HP Split** each add a line with the time until the Hunllef reached that much health, shown once it does. **Timer Precision** switches between live ticks (`6.0`, `6.6`, `7.2`) and seconds (`6`, `7`, `8`). Prep counts up until you enter the Hunllef room; Finish appears in the boss room and stops when the Hunllef dies.
- **Session:** EPH (shown without decimals, not rounded) and AVG by default. Under the **Session Overlay** settings you can also turn on Hunllef Enters, T1/No Arm (e.g. `5/12`), Resets and Session Time. It shows while you're in the instance or the Prifddinas Gauntlet lobby. Turn it off with **Show Session Overlay**. Hold Alt and drag either box to move it.

The session clock that EPH is based on keeps running between runs, so quick resets through the lobby count as play time. If you stay outside the instance for more than 10 ticks (AFK, banking, logged out) it pauses, and the sidebar shows **(paused)** in red until your next run.

## Completion screenshots

Turn on **Screenshot Completions** (off by default) to save a screenshot the moment "Your Corrupted Gauntlet completion count is" shows in chat, with the kill and your final times on the Timer. RuneLite's own Screenshot plugin only takes one when you open the reward chest. They're saved like its boss kill screenshots, in `~/.runelite/screenshots/<your name>/Boss Kills/`, named e.g. `Corrupted Gauntlet(1385) 2026-12-01_14-03-22.png`.

## Sidebar

The hourglass icon in the sidebar opens the tab below. You can hide it with the **Show Sidebar Tab** option. It has two views, **Run Overview** (shown first) and **Stats**, picked at the top. Right-click a section's title to hide or show it (all but Personal Best and the run box); hidden sections stay hidden after a restart.

### Run Overview

- **Personal Best**, always at the top: your fastest completed run, its time in gold. Click it to show its splits below.
- **Last Run** (or **Selected Run** when you've clicked an older one), with its date on the right of the title (`Nov 14/2026, 21:07`): the result and final time, then exactly what you entered the Hunllef room with: the armour's tier and each weapon's, in the order Armour, Halberd, Staff, Bow (`T1` basic, `T2` attuned, `T3` perfected, `--` none; a mixed set shows helm/body/legs as `T2/1/1`, a partial one as `T1 2/3`; hover Armour for each piece). Beside that, Prep, 75%, 50%, 25% and End, coloured against your PB (hover for the gap). To the right of each HP split is the time that quarter took (`+46.8`): gold when it's your best ever for that quarter, otherwise green when it's faster than your average quarter, white when it's exactly your average and red when it's slower. Your average quarter is taken over every quarter (100-75, 75-50, 50-25 and 25-0) of every run; hover a quarter to see it. Splits the run didn't reach show `-`, and every line and column is always there, so the box stays the same size whichever run is selected.
- **Pinned:** runs you've pinned to keep at hand. Right-click any run and choose **Pin Run** (or **Unpin Run**). Right-click a pinned run and choose **Add Note** to give it a note of up to 80 characters (e.g. `first sub 6`), shown under the run; **Edit Note** changes it, and leaving it blank removes it. Pins and notes are saved with the run.
- **Logged Runs:** every run that reached the Hunllef room, 10 to a page (the **First**, left arrow, right arrow and **Last** buttons under the list move between pages, and the page stays put when you click a run). Each shows its enter time and armour (`2:18.6  T1` or `1:19.2  No Arm`) on the left, its finish time (or Died at Hunllef / Reset at Hunllef) on the right, and when it happened underneath (`Today 14:32`, `Yesterday 09:05` or `Nov 14/2026, 21:07`). Resets are left out of this list but still count in the split stats.
  - **Sort:** Date (newest to oldest), Date (oldest to newest), Fastest Prep, or Fastest Completion (runs that weren't completed come after the completed ones).
  - **Filter** (top right of the section) opens a filter for this list: armour on entering (Any, T1, No armour, erm, T2, T3; a set counts at its weakest piece), which weapons had to be tier 3, and **Preparation under** / **Finish under** times (`1:30`, at or under; Finish under hides runs that weren't completed). It shows how many runs match, and **Clear** resets it. The filter resets when RuneLite restarts.

Click any run to show it in the box at the top, or right-click it to pin it or choose **Delete Run** to remove it for good (e.g. a test kill), from your PB, splits, averages and session stats.

### Stats

- **Stats**, with a **Session** / **Overall** toggle:
  - Runs, Hunllef Enters, Enters Per Hour (one decimal) and Average Enter
  - T1/No Arm: how many enters had T1 armour vs no armour, e.g. `5/12`
  - Kills, with the share of enters that ended in one, e.g. `6 (67%)`
  - **Session:** Session Time, with **(paused)** in red while the clock is paused, and a **Reset Session** button
  - **Overall:** every saved run, and Play Time added up across all sessions. Overall Enters Per Hour only counts enters made since play time started being tracked, since older runs have no play time.
- **Splits**, with **Main** / **Prep** / **Hunllef** tabs. Like paceman.gg's stats page, these count incomplete runs too. For each split: how many runs reached it (hover for %), with the average and best time.
  - **Main** holds what the Timer shows: Preparation, 75%, 50%, 25% and Finish, all from the start of the run.
  - **Prep** holds 1st Weapon, Demi Killed and the perfected weapons, then enters by armour (T1 Armour Enter, No Armour Enter; hover the count for the kill rate).
  - **Hunllef** holds the whole fight and its four quarters, then **Average time to deal 25%**: your average quarter over every quarter of every run, which the run box colours each quarter against.

## Development

You need **JDK 11–21** to run Gradle. Gradle 8.x can't run on JDK 26. RuneLite plugins compile to Java 11 either way.

1. Open this folder in IntelliJ IDEA and import it as a Gradle project.
2. In Settings → Build Tools → Gradle, set **Gradle JVM** to `jdk-21`. Leave "Use Gradle from" on `gradle-wrapper.properties`.
3. Run `CGSplitsPluginTest.main`, or the Gradle `run` task, to start a dev client with the plugin loaded.
4. Run the tests with the Gradle `test` task. `RunTrackerTest` covers the split logic without a game client.

## TODO before first real use

These IDs are from memory and need checking in a dev client, using the Varbit inspector and the developer tools' location overlay:

- `CGSplitsPlugin.VARBIT_GAUNTLET_ENTERED` (9178) and `VARBIT_GAUNTLET_FINAL_ROOM_ENTERED` (9177)
- `REGION_CORRUPTED_GAUNTLET` (7768) and `REGION_GAUNTLET` (7512)
- `REGION_GAUNTLET_LOBBY` (12127), the Prifddinas Gauntlet lobby. If it's wrong, the Session box will disappear as soon as you leave the instance.
- The exact item names for corrupted weapons and armour, which `RunTracker` matches with regexes
- The completion chat message wording, which `CGSplitsPlugin.DURATION` and `PREP` match

## Set Threshold

The **Set Threshold** settings section picks what the Timer's colours compare against:

| Compare Against | Targets |
|---|---|
| **Personal** (default) | Your PB run's splits. Gold marks your best-ever time at that split. |
| **Custom** | The times you type into **Custom Preparation**, **Custom 75%**, **Custom 50%** and **Custom 25%** (`1:50`, `1:50.4` or plain seconds like `58`). A blank box means no target for that split. Finish has no custom target. |

A reached split turns green if it beat the target and red if it didn't. While a split is still counting, it turns red as soon as it passes the target, so you can see you're behind before you get there.

Turn on **Show Gap** (off by default) to also show how far ahead or behind the target each split is, e.g. `4:41.4 (-3.0)`. While a split is still counting, the gap appears once you're behind.
