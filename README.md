# Board Lights

An Android app that browses MoonBoard problems and lights them on the board over Bluetooth, the
same way the official MoonBoard app does. It was made for our home wall (two boards side by side),
and since version 4 it also works on any MoonBoard, for example at a gym. For private use.

- **Boards:** MoonBoard 2010, 2016, 2017 (Masters), 2019 (Masters), 2024, Mini 2020 and Mini 2025.
  Each is drawn with its real holds, and you tick which hold sets are on the wall.
- **Problems:** about 300,000 problems from the [Boardsesh](https://www.boardsesh.com) snapshots,
  built in. The app fetches newer lists by itself once a week on Wi-Fi. Sort, filter and search
  them; problems that need holds you don't have are hidden.
- **Your own problems:** set them by tapping holds, or let the **AI setter** make one at the grade
  and reach you ask for.
- **Sends and favourites:** log a send (✓) with how many goes it took, keep favourites (♡), hide
  what you've already sent, and see a logbook with your sends by grade.
- **Messages:** type "SEND IT" and the board shows it a letter at a time.
- **Party mode:** random colours on the whole board for 5 seconds, then back to the last problem.
- **Backup:** your own problems, sends and favourites are copied to a computer at home and shared
  between your devices; that computer can also keep a copy in a private GitHub repository.
- **Our home wall:** a **mixed wall** mode for two boards with two hold sets each:
  - **Moonboard A** (left, the official LED box): 2024, with 2016 half a hold down and to the left.
  - **Moonboard B** (right, a Raspberry Pi; see the `moonboard-pi` repo): 2017, with 2019 half a
    hold down and to the right.
- **Every screen:** phones upright and on their side, folding phones, small and large tablets.

Android 10 (API 29) or newer.

## Screenshots

| A problem on a phone | A message on the board | The AI setter on our mixed wall |
|---|---|---|
| <img src="docs/v4-phone.jpg" width="230" alt="A 2024 problem on a phone: the board with its holds, the problem's holds ringed"> | <img src="docs/v4-message.jpg" width="230" alt="The message SEND IT: the board is dimmed and the letter N is shown in lit LEDs"> | <img src="docs/v4-ai-mixed.jpg" width="400" alt="A tablet on its side: an AI problem on the mixed wall, going from board A to board B"> |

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

### Pick your board
Tap the board name at the top left.
- **Home wall** is our two boards: 2016 (A), 2017 (B), 2019 (B), 2024 (A) or the **Mixed wall**.
- **The other entries** (2010 … Mini 2025) are for any MoonBoard anywhere. Pick its type, then stand near it and pick its LED
  box from the list (nearest first). The app remembers the box. A box that another phone is
  connected to doesn't show up until that phone lets go.
- **⋮ → Holds on the wall…** sets which hold sets are on the board. Problems that need other
  holds are hidden.

The dots next to the board name are the LED boxes (A and B at home, one dot elsewhere). Green
means connected. Tap a dot, or the yellow line under the buttons, to connect.

### Find and light a problem
1. Tap a problem in the list. It shows on the board with its grade, stars, repeats and setter.
2. Tap **Light it**. (**⋮ → Light a problem when I tap it** lights every problem you tap.)
3. **◀ ▶** step through the list. On phones, **☰** goes back to the list.
4. Pinch the board to zoom, drag to move around, double-tap to zoom in or out.
5. **🎲 Random** picks a problem from the list for you.
6. Tap the text above the board for more: copy the problem, log a send, or edit and delete one of
   yours.

**Filters** has: show (all, benchmarks only, not benchmarks, my problems, favourites, my sends, my AI climbs),
angle, grade range, sort order and **Hide problems I've sent**. A dot on the button means a filter
is on. The search box finds problems by name or setter. All of it is remembered. Your favourites
and sends show whatever the angle and the hold sets on the wall.

### Sends, favourites and the logbook
- **✓** logs the problem as sent and asks how many goes it took. Tap it again to remove the send.
- **♡** keeps a favourite.
- Sent problems get a green ✓ in the list and favourites a red ♥.
- **⋮ → My logbook** shows your sends on this board: how many, flashes, hardest grade, sends per
  grade and the latest ones.

### Your own problems
1. Tap **+ New**. At home, pick **Mixed wall** first to use both sides of the wall.
2. Tap holds on the board. Each tap changes the hold: **start → hand → finish → off**.
3. Give it a name, grade and angle. **Light it** tries it on the wall, **↶** takes back the last
   change, **Clear** starts over, **Save** keeps it, **Cancel** leaves (it asks first if there is
   something to lose). **Guess** (single boards) has the AI setter's network say what grade the
   holds look like.
4. Find your problems with **Filters → Show → My problems**. Hold a finger on one to **Edit** or
   **Delete** it. A send or a heart goes along when you change a problem.
5. Hold a finger on any problem to **copy it into a new problem of yours** or (at home) **copy it
   onto the mixed wall**.

A problem you haven't saved is still there if Android closes the app in the meantime.

### The AI setter
**✨ AI problem** sets a problem for you. Choose:
- **Build it on** (home wall): the mixed wall, or one of the four single boards. On the mixed
  wall every problem uses both boards: it starts on one and finishes on the other, and uses
  both hold sets of each. Our two boards touch, so the app takes the grid as carrying straight
  on from board A's column K to board B's column A. On a board away from home it uses that board.
- **Grade** and **angle**.
- **Holds:** any number, few, medium or many.
- **Style:** classic, balanced or wild (how far it strays from typical problems).
- **Reach, 1 to 11** (6 is the default): how long the biggest move may be. 6 is the usual biggest
  move of benchmark problems at that grade; 1 is for short reaches and 11 for long ones. The
  dialog shows the distance in centimetres.

- **Add foot holds where the feet would have nothing** (on by default). The setter works out
  hand holds, and on a MoonBoard the feet use the same holds. Where a hand hold has no hold of
  the problem 4 to 9 rows below it to stand on, or the start has nothing below it, one hold is
  added for the feet (three at most, on top of the number of holds you chose) and the note above
  the board names it. It lights like any hand hold, so it is only put where grabbing it would not
  help. The app works out the easiest way up to every hold, counting the foot holds as hand
  holds too, and drops any that would make a way with shorter moves; it is also never right next
  to another hold of the problem. If no hold on the wall passes, none is added.

The problem opens in the editor with a made-up name. Change any hold, then **Save** to keep it
(it is saved as yours, with "Board Lights AI" as the setter), or **Another** for a new one; **↶**
brings the one before back.
**Filters → Show → My AI climbs** lists the ones you kept.

How it works: a small neural network (about 2.9 MB, inside the app, no internet) was trained on
the problems of all seven boards. It picks holds one at a time. The app only lets it use holds
that are on your wall, and it knows the holds are 20 cm apart: every hold has to be within reach
of a lower hold. It makes a dozen candidates and keeps the best, going by its biggest move and by
the grade the network itself would give it. On 583 popular problems it had never seen, that grade
was 0.9 grades off on average, and within two grades for 89 in 100. If the one it kept still looks
like another grade, the note says so. It doesn't copy problems that already exist. It can't feel
how good a hold is, so treat the grade as a guess and adjust.

### Messages
**💬 Message**: type some words (or tap a ready-made one), choose the colour and speed, and tap
**Send**. The board shows one letter at a time; the app shows the same letters. It can
repeat until you tap **Stop the message**. Letters, digits, common punctuation and ♥ (type `<3`).

### Colours on the wall
A standard board shows the usual MoonBoard colours: green start, blue hand, red finish.

On our home wall each LED sits between two holds, so the colour says which hold it means:
- **Blue:** the hold **above** the LED (2024 on A, 2017 on B; circles in the app).
- **Green:** the hold **beside** the LED (2016 to the left on A, 2019 to the right on B; squares
  in the app).
- **Red (mixed wall):** both holds of that LED are in the problem.
- Moonboard B shows light / full / dark shades for start / hand / finish. Moonboard A can only
  show plain blue or green.
- **⋮ → Standard colours** gives green / blue / red on a single home board.

On another board, **⋮ → Also light the LED above each hold** does what the official app's setting
of that name does.

### New problem lists
The app has the problem lists built in and looks for newer ones once a week when it is on Wi-Fi
(they come from Boardsesh's public snapshots, a few megabytes per board). **⋮ → Check for new
problems** does it now for the board you are on.

### Backup
**⋮ → Backup…** Enter your name once. After that, whenever the app can reach the backup computer
it sends your own problems, sends and favourites there and brings back what your other devices
sent. Problems are shared by everyone who uses that backup; sends and favourites are kept per
name. At home the backup computer is found by itself. Away from home, type its address (for
example its Tailscale address) in the Backup screen.

**⋮ → Save my problems to a file** and **Import problems from a file** still work without any
backup computer.

To set up the backup computer, see [Backup server](#backup-server).

### Sharing a board with other phones
An official LED box takes one phone at a time, so the app lets go of it a few seconds after each
problem lights and reconnects for the next one. Turn that off with **⋮ → Share Moonboard A with
other phones** (at home) or **Let other phones use the board too** (elsewhere) to stay connected.
Moonboard B (the Pi) takes several phones at once.

## iPhone

There is no iPhone version. What we found out:
- A web page can't do it in Safari: Safari on iPhone has no Web Bluetooth, and Chrome, Firefox and
  Edge on iPhone are Safari underneath, so they don't have it either.
- A web page **can** talk to a MoonBoard in the free **Bluefy** browser, which adds Web Bluetooth.
  A web version of this app would have to be used in Bluefy.
- Boardsesh has a free iPhone app that lights MoonBoards.
- A real iPhone app needs a Mac and Apple signing: free for 7 days at a time, or $99 a year.

## Backup server

`tools/backup_server.py` is a small Python 3 program (no extra packages) for a computer at home
that is always on.

```bash
python3 tools/backup_server.py --data ~/boardlights-backup --apk BoardLights.apk
```

- It listens on port 8765. The app finds it on the home network by itself.
- `--apk` also offers that file for download at `http://<the computer>:8765/BoardLights.apk`.
- **Online copy:** if the data folder is a git repository with a remote, changes are committed and
  pushed once things have been quiet for a minute (five minutes at most), and tried again later if
  that fails. A private GitHub repository is free:
  `cd ~/boardlights-backup && git init -b main && git remote add origin <your private repo>`.
- For each problem, send and favourite it keeps the copy that was changed last. A deletion is kept
  as a marked line, so it reaches the other devices too. If two were changed at the same moment,
  every device and the server pick the same one. A change dated in the future (a wrong clock)
  counts as made now.
- Before it writes to a data file with damage in it, it keeps a copy with `.bad` after the name.
- **There is no password.** Anyone on the same network can read the problems and add to them. Run
  it only on a network you trust.

To keep it running, make it a service. `~/.config/systemd/user/boardlights-backup.service`:

```ini
[Unit]
Description=Board Lights backup server
After=network-online.target

[Service]
ExecStart=/usr/bin/python3 -u %h/moonboard-lights/tools/backup_server.py --data %h/boardlights-backup
Restart=always

[Install]
WantedBy=default.target
```

```bash
systemctl --user enable --now boardlights-backup.service
```

```bash
loginctl enable-linger $USER
```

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
| `src/local/boardlights/` | The app. `MainActivity` (screens), `BoardView` (the board), `BleLink` (Bluetooth), `Board` (boards, LEDs, colours, hold sets), `Problem`, `ProblemStore` (files, sends, favourites), `ProblemSetter` and `SetterModel` (the AI setter), `Letters` (the message font), `Updater` (new problem lists), `Sync` (backup), `Grades` |
| `assets/problems_*.tsv.gz` | Problems per board: name, grade, setter, repeats, benchmark, angle, start, moves, end, date, stars |
| `assets/holdsets_*.txt` | The hold set of each position on each board |
| `assets/bg_<board>.jpg`, `assets/cut_<board>.png` | Photos of our four home boards, and the holds of 2016 and 2019 cut out for the mixed wall. Used when the hold sets on the wall are the ones in the photo |
| `assets/holds_<board>_<set>.webp` | A see-through picture of each hold set, stacked in the app to draw any other board or combination of hold sets |
| `assets/setter.bin` | The AI setter's trained network |
| `tools/build_assets.py` | Makes the problem lists, hold sets and hold pictures from the Boardsesh data |
| `tools/train_setter.py` | Trains the AI setter (PyTorch) and writes `setter.bin` |
| `tools/backup_server.py` | The backup server |
| `data/holds_*.txt` | Hold positions per board |
| `docs/` | Pictures |

The problem data and hold pictures come from [Boardsesh](https://github.com/boardsesh/boardsesh)
(Apache-2.0). MoonBoard, its hold designs and its problems belong to Moon Climbing; this app is not
connected with them.

### Testing layouts without touching the screen
The app can draw itself at any screen size into a picture file:

```bash
adb shell am start -n local.boardlights/.Test --es shot phone --ei w 360 --ei h 760 --es do problem
```

`w` and `h` are the screen size in dp; `--es board home:2024` or `gym:mini2025` picks the board;
`do` is `problem`, `edit`, `ai:<board or mix2>`, `message`, `sync` or `update`; `--ez save true`
saves the problem in the editor first; `--ei show N` picks the Show filter. The picture
goes to `Android/data/local.boardlights/files/` on the device. `.Test` only answers to `adb`: it
asks for a permission that other apps can't have.

## Bluetooth messages

Problems go out as `l#S<led>,P<led>,E<led>#` in 20-byte pieces, like the official app; `l##`
clears the board.

- **LED numbers:** serpentine, counting up the first column and down the next. With `rows` rows
  (18, or 12 on a Mini), even column `c`: `c*rows + (row-1)`; odd column: `c*rows + (rows-row)`.
- **Official boxes** know `S` (green), `P` (blue) and `E` (red). Before the problem the app sends
  `~M*` for a Mini board and `~D*` for "also light the LED above each hold" (`~D,M*` for both),
  as the official app does.
- **Moonboard B (the Pi)** also knows `U/V/W` (light / full / dark blue) and `X/Y/Z`
  (light / full / dark green). It takes bigger pieces once the link allows them.
- **Messages** are ordinary lit LEDs: each letter is a 5 by 7 pattern of dots, one LED per dot,
  spread over the board.

## Releases

| Tag | App version | What changed |
|---|---|---|
| `release-1` | 2.9 (code 20) | First release |
| `release-1.1` | 3.0 (code 21) | Mixed wall: an LED whose hold above and hold beside are both in the problem lights red |
| `release-1.2` | 3.1 (code 22) | Phones: the top buttons are on two rows so none are cut off. A Galaxy Fold opened up uses the tablet layout |
| `release-1.3` | 3.5 (code 26) | Phones: shorter directions and legend so the board is bigger while setting a problem. Mixed wall: a line from each 2016/2019 hold to the LED it shares; row numbers no longer cut off. Grid: a pinch no longer counts as a tap; tap the zoom note to fit |
| `release-1.4` | 3.6 (code 27) | Tablet and Fold: the short directions and legend too, editor buttons on one row, bigger board while setting a problem |
| `release-1.5` | 4.0 (code 28) | Version 4: any MoonBoard anywhere (2010, 2016, 2017, 2019, 2024, Mini 2020, Mini 2025), drawn hold pictures for every hold set, an AI problem setter with a reach setting, messages on the board, sends, favourites and a logbook, newer problem lists downloaded by the app, backup to a computer at home, and layouts for every screen size |
| `release-1.6` | 4.1 (code 29) | Our two boards touch, so the mixed wall is drawn with no gap and the AI takes the grid as carrying on across them. The board photos are back wherever they show the hold sets on the wall. AI problems on the mixed wall always use both boards. A "My AI climbs" filter for the AI problems you saved, and many more made-up names. Shorter board list |
| `release-1.7` | 4.2 (code 30) | The AI setter adds holds for the feet where the hands would have nothing to stand on, only where grabbing them is no shortcut. Marked 2016 and 2019 holds are plain squares, without the line to their LED |
| `release-1.8` | 4.3 (code 31) | A check of the whole app. AI setter: foot holds can no longer open an easier way up (in 4.2 about 3 in 100 problems with foot holds had one), the grade is checked by the network itself, it uses several processor cores, and Cancel really stops it. Setting problems: undo, a grade guess, nothing unsaved is lost without asking or when Android closes the app, and easier tapping on the mixed wall. Lights: a problem that was cut off is sent again, and nothing stays lit from a message or the other board. Backup: every board with changes is backed up, not only the one on screen, and wrong clocks can't wipe anything. New problem lists that look broken are refused |

The newest version is the `.apk` on the
[latest GitHub release](https://github.com/jackalak/moonboard-lights/releases/latest). The releases
before it, back to 3.6 (`release-1.4`), keep their `.apk` too; older versions can be built from their tags.
