# Board Lights

An Android app for our home MoonBoard wall. It browses MoonBoard problems and lights them on the
boards over Bluetooth, the same way the official MoonBoard app does. For private use.

- **Boards:** 2016, 2017 (Masters), 2019 (Masters) and 2024, plus a **mixed wall** mode for our
  wall:
  - **Moonboard A** (left, the official LED box): 2024, with 2016 half a hold down and to the left.
  - **Moonboard B** (right, a Raspberry Pi; see the `moonboard-pi` repo): 2017, with 2019 half a
    hold down and to the right.
- **Problems:** about 280,000 problems from the Boardsesh snapshots. They can be sorted, filtered,
  searched and limited to the hold sets on our wall.
- **Your own problems:** set them with **+ New**, then save, edit or delete them. They work on
  single boards and across the mixed wall.
- **Colours on the wall:** blue = the hold above the LED, green = the hold beside it, red (mixed
  wall) = both of them. Moonboard B
  shows light / full / dark shades for start / hand / finish. A switch in Filters gives the
  standard MoonBoard colours on a single board.
- **Both boards at once:** a phone can connect to A and B at the same time. Moonboard A is let go
  4 s after each send, so other phones can use it.
- **Layouts:** a phone layout and a tablet layout. Pinch to zoom on the grid. Photos of our boards
  are behind the grid.
- **Party mode:** random colours on both boards for 5 seconds, then back to the last problem.

Android 10 (API 29) or newer.

## Screenshots

| A problem on the phone | Setting a problem on the mixed wall (A and B side by side) |
|---|---|
| <img src="docs/screenshot-phone.jpg" width="300" alt="A 2024 problem on the phone: the grid over a photo of the board, with the holds ringed"> | <img src="docs/mixed-wall-preview.jpg" width="420" alt="The mixed wall: 2024 with the 2016 holds on the left, 2017 with the 2019 holds on the right"> |

## Install the app

1. **Download the APK** on the phone or tablet:
   - **From GitHub:** open the **[latest release](https://github.com/jackalak/moonboard-lights/releases/latest)**
     and tap the `.apk` file under *Assets*.
   - **At the wall:** join the D-Link Wi-Fi, open <http://192.168.0.10> in Chrome and tap
     **Download the app**. The Pi always has the newest build.
2. **Open the downloaded file.** Use Chrome or the Files app, not a link inside Messenger or
   another app's built-in browser (those often won't download APKs).
3. **Allow the install.** Android asks to allow installs from that app (Chrome or Files): tap
   **Settings**, turn on **Allow from this source**, go back and tap **Install**. If Play Protect
   warns about an unknown app, tap **More details → Install anyway**. It's not in the Play Store,
   which is why the warning appears.
4. **Open Board Lights and allow Bluetooth** ("Nearby devices") when asked. Turn on Bluetooth.
   The A and B dots at the top turn green when each board is connected.

**Updating:** install the new APK over the old one the same way. Saved problems are kept. If
Android says the app "conflicts with an existing package", that copy was signed with a different
key: uninstall it first (this deletes its saved problems).

## How to use it

### The top bar
| Button | What it does |
|---|---|
| Board menu | Pick the board: **2016 (A)**, **2017 (B)**, **2019 (B)**, **2024 (A)** or **Mixed wall** (both sides together). |
| **+ New** | Set a new problem of your own. |
| **Filters** | Show (all, benchmarks only, not benchmarks, my problems), angle (40°/25°), grade range, sort, **Holds on our wall…**, and standard MoonBoard colours. A dot on the button means a filter is on. |
| **Sort** | Most repeats, best rated, newest, grade easiest/hardest first, or name. |
| **🎉 Party** | Random colours on both boards for 5 seconds, then the last problem comes back. |
| **A**, **B** | Green when that board is connected. |
| **⋮** | Light on tap, connect/disconnect the boards, share Moonboard A with other phones, import problems, export my problems. |

On phones the top bar is two rows. The search box under it finds problems by name or setter.
Filters, sort and search are remembered when you close the app.

### Lighting a problem
1. Pick the board, then tap a problem in the list. It shows on the grid with its grade, stars,
   repeats and setter.
2. Tap **Light it** (or turn on **⋮ → Light on tap** to light every problem you tap).
3. **Prev** / **Next** step through the list. On phones, **☰ List** goes back to the list.
4. Pinch to zoom on the grid, drag to move around, double-tap to zoom in or out.

### Colours on the wall
Each LED sits between two holds, so the colour tells you which hold it means:
- **Blue:** the hold **above** the LED (2024 on A, 2017 on B; circles in the app).
- **Green:** the hold **beside** the LED (2016 to the left on A, 2019 to the right on B; squares
  in the app).
- **Red (mixed wall):** both holds of that LED are in the problem.
- Moonboard B shows light / full / dark shades for start / hand / finish. Moonboard A can only show
  plain blue or green.
- For the standard MoonBoard colours (green start, blue hand, red finish) on a single board, turn
  them on in **Filters**.

### Your own problems
1. Tap **+ New**. To use both sides of the wall, pick **Mixed wall** first.
2. Tap holds on the grid. Each tap changes the hold: **start → hand → finish → off**. Zoom in if
   the holds are small for your thumbs.
3. Give it a name, grade and angle. **Light it** tries it on the wall, **Clear holds** starts over,
   **Save** keeps it, and **Cancel** leaves without saving.
4. Find your problems with **Filters → Show → My problems**. Long-press one to **Edit** or
   **Delete** it.
5. Long-press any MoonBoard problem to **copy it into a new problem of yours** or **copy it onto
   the mixed wall**.
6. **⋮ → Export my problems** saves them to a file. **Import problems** loads that file on another
   phone.

### Which holds we have
**Filters → Holds on our wall…** sets which hold sets are on each board. Problems that need holds
we don't have are hidden. The defaults: 2024 blue holds only, 2017 everything except the wooden
holds, 2016 and 2019 all holds.

### Connecting
The app finds Moonboard A and B by itself when Bluetooth is on; no pairing in Android settings.
Several phones can use Moonboard B at once. Moonboard A takes one phone at a time, so the app lets
go of it a few seconds after each problem lights (turn off **⋮ → Share Moonboard A with other
phones** to keep it). If a board's dot stays grey, use **⋮ → Boards: connect / disconnect**.

## Build

No Gradle: `build.sh` calls the Android SDK tools directly.

Needs:
- the Android SDK at `~/Android/Sdk` (or `$ANDROID_HOME`), with build-tools 35.0.0 and the
  android-34 platform;
- a JDK 21 at `~/Android/jdk-21*`.

```bash
./build.sh
```

The script writes `BoardLights.apk`, signed with `~/.android/boardlights.keystore`. If that key
doesn't exist it makes one. **Keep a backup of that keystore**: Android only installs an update
over the app if it's signed with the same key. A new key means uninstalling first, which loses
saved problems.

Install with `adb install -r BoardLights.apk`, or download the APK on the phone and open it.

## Files

| Path | What it is |
|---|---|
| `src/local/boardlights/` | The app: `MainActivity` (screens), `BoardView` (the grid), `BleLink` (Bluetooth), `Board` (wall geometry, LEDs, colours, hold sets), `Problem`, `ProblemStore`, `Grades` |
| `assets/problems_*.tsv.gz` | Problems per board: name, grade, setter, repeats, benchmark, angle, start, moves, end, date, stars |
| `assets/holdsets_*.txt` | The hold set of each grid position, from Boardsesh's `moonboard-cell-sets` |
| `assets/bg_*.jpg`, `assets/cut_*.png` | Board photos behind the grid, and hold cut-outs for the offset sets on the mixed wall |
| `data/holds_*.txt` | Hold positions per board |
| `docs/` | Pictures |

## Bluetooth messages

Problems go out as `l#S<led>,P<led>,E<led>#` in 20-byte pieces, like the official app; `l##`
clears the board.

- **LED numbers:** serpentine. Even column `c`: `c*18 + (row-1)`; odd column: `c*18 + (18-row)`.
- **Moonboard A:** only knows `S` (green), `P` (blue) and `E` (red).
- **Moonboard B (the Pi):** also knows `U/V/W` (light / full / dark blue) and `X/Y/Z`
  (light / full / dark green). It takes bigger pieces once the link allows them.

## Releases

| Tag | App version | What changed |
|---|---|---|
| `release-1` | 2.9 (code 20) | First release |
| `release-1.1` | 3.0 (code 21) | Mixed wall: an LED whose hold above and hold beside are both in the problem lights red |
| `release-1.2` | 3.1 (code 22) | Phones: the top buttons are on two rows so none are cut off. A Galaxy Fold opened up uses the tablet layout |
| `release-1.3` | 3.5 (code 26) | Phones: shorter directions and legend so the board is bigger while setting a problem. Mixed wall: a line from each 2016/2019 hold to the LED it shares; row numbers no longer cut off. Grid: a pinch no longer counts as a tap; tap the zoom note to fit |
| `release-1.4` | 3.6 (code 27) | Tablet and Fold: the short directions and legend too, editor buttons on one row, bigger board while setting a problem |

Only the latest version is offered for download, as the `.apk` on the
[latest GitHub release](https://github.com/jackalak/moonboard-lights/releases/latest) and on the
Pi's page. Older versions can be built from their tags.
