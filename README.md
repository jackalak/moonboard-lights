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
- **At the wall together:** a shared **queue** and "what's lit now", **rest timers** shown on the
  wall for two climbers, the **beta** (which hand goes where), **videos** of a problem, your own
  **lists**, **circuits** and a session builder.
- **Games:** five for climbing on your own (lights out, on the minute, mystery grade, handicap
  dice, twins and mirrors of a problem on the other holds of your wall) and seven for climbing
  together (duel with handicap, H-O-R-S-E, endurance duel, pointer, Simon, add-on, eliminate).
- **Messages:** type "SEND IT" and the board shows it a letter at a time; two boards next to each other show it two at a time.
- **Party mode:** random colours on the whole board for 5 seconds, then back to the last problem.
- **Backup:** your own problems, sends and favourites are copied to a computer at home and shared
  between your devices; that computer can also keep a copy in a private GitHub repository.
- **Our home wall:** a **mixed wall** mode for two boards with two hold sets each:
  - **Moonboard A** (left, the official LED box): 2024, with 2016 half a hold down and to the left.
  - **Moonboard B** (right, a Raspberry Pi; see the `moonboard-pi` repo): 2017, with 2019 half a
    hold down and to the right.
- **One Menu button:** **☰ Menu** at the top left goes from anywhere (an AI problem, a game, the
  endless climb) back to all the tools with the list of climbs under them.
- **Every screen:** phones upright and on their side, folding phones, small and large tablets.
- **Two ways to learn it:** a one-minute **tutorial** that taps for you, and a long
  **walkthrough** in which you do every step yourself.
- **Its own music:** 17 albums of 24 tracks, each in another kind of electronic music (techno
  first; four dark, bass-heavy ones last), shuffled or in order, made by a small synthesizer inside
  the app (no sound files), with a mute button, **Change album**, and the choice to keep it playing
  while you climb; and a **hooray** (clapping and whistles) when you log a send.
- **A climbing coach:** twelve cartoon coaches to choose from, each drawn to its own height and
  build, to scale with the board. Yours stands on the screen where there is room (touch and hold
  it to put it somewhere else), says something every 10 to 60 seconds, cheers a send, stretches,
  walks about, climbs the side of the board, goes through the hand moves of the problem that is
  up, and climbs on the wall: a problem's beta, to show the moves, and the endless **∞ Climb**,
  hold by hold as the lights change.
- **Says when a newer version is out:** a note on the start screen, from one small request to
  GitHub a day, with a switch for it in Set up.
- **Also in a browser and on a desktop computer:** a smaller version that runs in any browser, an
  iPhone's included (added to its home screen), for finding, setting and logging problems; it
  lights the wall from Chrome or Edge, or through a small desktop program for Linux and Windows.

Android 10 (API 29) or newer.

## Screenshots

| A problem on a phone | A message on the board | The AI setter on our mixed wall |
|---|---|---|
| <img src="docs/v4-phone.jpg" width="230" alt="A 2024 problem on a phone: the board with its holds, the problem's holds ringed"> | <img src="docs/v4-message.jpg" width="230" alt="The message SEND IT on the mixed wall: both boards are dimmed, the left one shows the letter S in lit LEDs and the right one the letter E"> | <img src="docs/v4-ai-mixed.jpg" width="400" alt="A tablet on its side: an AI problem on the mixed wall, both boards next to each other"> |

## Install the app

1. **Download the APK** on the phone or tablet: open the
   **[latest release](https://github.com/jackalak/moonboard-lights/releases/latest)** and tap the
   `.apk` file under *Assets*.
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

### The start screen
The app opens on a start screen with the Real World Climbing picture. **Begin** (or the back
button) goes on to the board. **▶ Real World Climbing on YouTube** opens the channel
(youtube.com/@RealWorldClimbing) in your browser. Under it are the pictures of the channel's
**latest videos**: swipe along them and tap one to watch it. They are fetched again each time
the app opens (from the channel's public feed); the last ones are kept for when there is no
connection. Further down, two small buttons open the GitHub pages of the Pi's LED program and
of this app. Under them are four links to the original MoonBoard by
Moon Climbing: its app on Google Play and on the App Store, its community site (moonboard.com) and
its shop (moonclimbing.com). The screen shows once each time the app starts, not when you come back
to it.

**⚙ Set up** is where you make the app yours:
- **Boards you have:** untick the boards you don't own and they no longer show when you choose a
  board.
- **Buttons to show:** each group of tools (AI, lists, queue, games, random, rest timer, beta,
  videos, lights off) can be hidden, so the screen only has what you use.
- **Holds on the wall**, **Missing or broken holds** and the **Light test** (see below).
- **Sound when you press Begin:** pick any sound file on the device.
- **Hooray when you log a send:** clapping and whistles, a chime, or none. Each plays as you
  tap it.
- **Tell me when a newer version is out:** on (as it starts out), the start screen asks GitHub for
  the latest release's version when it opens, at most once in 20 hours, and shows a green note
  when that is newer than yours; a tap on the note opens the page with the download. The request
  says nothing about you or the device. Off, the app asks nothing.
- **Privacy:** what the app keeps and sends, in short, with a link to [the whole policy](PRIVACY.md).

**? Tutorial** walks through the app in about a minute: a pointer goes to each thing on the real
screen and taps it. It starts by itself the first time and after each update, and has a Skip
button. Nothing is lit or saved while it runs. In the app, **⌂ Home** comes back to this screen.
Since 4.22 it also points out the music's buttons (the speaker, **Change album**, **Climb with
music**) and **Choose your climbing coach**. Since 4.23 it also names Sort, the menu behind a
problem's name, the **⋮** menu, the Walkthrough and Help. Since 4.24 it shows the **Wall** button
on the start screen and the **☰ Menu** button in the app.

**Walkthrough** (since 4.20) is the long one, and here you do the tapping. A card on the real
screen says what to tap and an orange ring goes around it; when the app sees that you did it, the
next step comes by itself. It never starts by itself: tap **Walkthrough** on the start screen, or
**⋮ → Walkthrough: try it all yourself**. It has about 145 steps in 16 parts. Every step knows which
screen it is about, and since 4.24 the app goes there by itself when you are elsewhere, also after
**Skip** or an early **Begin** (before, the steps could go on while the start screen stayed up). Since 4.22 you tap
**Change album**, **Climb with music** and **Choose your climbing coach** yourself in part 1, and
the parts on sends, the beta, the endless route and the ⋮ menu say what the coach and the music
do there; the last part mentions the browser and desktop versions. Since 4.23 you also tap
**Shuffle / In order** and move your coach by hand (since 4.25 after **Begin**, as the start screen has no coach), and it tells of the note about a newer
version, **Copy onto the mixed wall**, the editor's **Feet only**, **Jugs on** and **Beta**, the
endless route's **Go now**, **Slower** and **Faster**, the wider rest timer, the beta editor's
buttons, **½ speed** for a video, renaming a list, and the colours in the ⋮ menu. The parts:

1. The start screen
2. The Menu button, and the lights
3. The list: search, filters, sort
4. Find by hold
5. Open a problem and light it
6. Sends, favourites, logbook
7. Set a problem of your own
8. The AI setter
9. ∞ Climb: the endless route
10. Rest timer, beta, videos
11. Lists, circuits, sessions, queue
12. Random pick and games
13. A message on the board
14. Lights off and the ⋮ menu
15. Set up
16. Backup, sharing and help

You choose the part to start at, and the parts you went through get a ✓. On the card: **Skip**
passes a step, **Stop** ends the walkthrough (it carries on from that part next time), **⇅** moves
the card to the other end of the screen, and a tap on the part's name jumps to another part. While
a dialog is open, the step is written at the top of the dialog. Steps for buttons you have
switched off, or that your screen doesn't have, are left out.

What you do in the walkthrough is real: the lights light, and what you save is saved. Where it has
you make something (a problem, a list, a send), a later step has you take it out again, and you
can skip that step to keep it. The problem it has you save is deleted together with its copy for
the other wall angle.

**Music.** While the start screen is in front the app plays its own music. It starts with the
album **Board Lights · Techno**: 24 tracks between 120 and 148 beats a minute, about 69 minutes.
There are no sound files: a small synthesizer in the app (drums, bass, arpeggio, lead, chords,
echo, a room) makes each track as it plays, from a score of a few lines. **🔊** mutes the music and the app remembers that; the button beside
it names the track and goes on to another one.

- **Shuffle or in order.** The button after the track's name says how the tracks follow each
  other, and a tap changes it (the **⋮** menu has **♪ Shuffle** too while the music stays on).
  **Shuffle**, as it starts out: the tracks come in an order drawn by chance, drawn afresh every
  time the music starts (when the app starts, and each time you come back to the start screen);
  every track comes once before any comes again, none comes twice in a row, and the music never
  starts with the track it played last. **In order**: the album plays from its first track to its
  last and round again, going on after the track that played last. The change takes hold with
  the next track.
- **Climb with music.** Normally the music stops when you press Begin. Tap **Climb with music** on the
  start screen and it keeps playing in the app; the **⋮** menu then has **♪ Next track** and
  **♪ Music off**. It plays while the app is on the screen, and steps back for a moment under the
  hooray.
- **Change album.** Sixteen more albums of 24 tracks each, every one in another kind of electronic
  music and named after another side of climbing (table below). The album you choose plays at
  once and is what plays from then on, on the start screen and while you climb; the **⋮** menu has
  **♪ Change album…** too while the music stays on. Every album plays shuffled or in order, as
  the button says.
- It does not start over music that is already playing on the device (tap the track button to hear
  ours instead), and it gives way to a call or to another app's sound.

| | | | |
|---|---|---|---|
| 1 Chalk Up | 2 Send Train | 3 Dyno | 4 Crimp Machine |
| 5 Heel Hook | 6 Top Out | 7 Campus Rung | 8 Flash Pump |
| 9 Beta Break | 10 Sloper Groove | 11 Deadpoint | 12 Lock Off |
| 13 Barn Door | 14 Solar Garage | 15 Project | 16 Last Go Best Go |
| 17 Tape Up | 18 Skin Left | 19 Core Tension | 20 Toe Catch |
| 21 Cut Loose | 22 Match the Finish | 23 Night Session | 24 Gaston |

**The albums** (408 tracks, about 20 hours):

| | Album · kind of music | Named after | Beats a minute | Minutes |
|---|---|---|---|---|
| 1 | **Board Lights · Techno** | A board session, from warm-up to the last go | 120 to 148 | 69 |
| 2 | **Legends · Synthwave** — neon, big drums, tunes to hum | Famous climbers | 84 to 118 | 74 |
| 3 | **Home Wall · Chiptune** — old game-console sounds, fast and bright | Building a wall | 120 to 168 | 66 |
| 4 | **Training Board · Phonk** — cowbell riffs over a hard, low bass | Training | 118 to 150 | 66 |
| 5 | **Redpoint · Trap** — half-time drums, rolling hats, a long low bass | Sport climbing | 130 to 160 | 65 |
| 6 | **Dry Tooling · Industrial** — machines, iron and a driven bass | Mixed climbing, ice and rock | 100 to 134 | 75 |
| 7 | **Blue Ice · Glitch** — brittle beats that stutter, glassy bells | Ice climbing | 96 to 150 | 66 |
| 8 | **On Gear · Trip hop** — slow, heavy drums, a deep bass, smoke | Trad climbing | 72 to 96 | 79 |
| 9 | **Sticky Rubber · Dub** — off-beat chords, long echoes, a round bass | Climbing shoes | 62 to 78 | 79 |
| 10 | **Skin Care · Downtempo** — an easy groove, warm and unhurried | Looking after your skin | 86 to 108 | 78 |
| 11 | **Van Life · Lo-fi** — dusty keys, lazy drums, a crackling record | Road trips and camping | 68 to 90 | 69 |
| 12 | **Gear Shop · Vaporwave** — slowed-down shop music from an old tape | Shopping for gear | 60 to 88 | 78 |
| 13 | **Alpine Start · Ambient** — no drums to speak of: long chords, bells, thin air | Alpine climbing | 54 to 72 | 74 |
| 14 | **Testpieces · Darksynth** — heavy metal on synthesizers: a sawing low riff, two kick drums | Famous hard boulders | 100 to 132 | 74 |
| 15 | **Big Wall · Synth metal** — epic metal on synthesizers: a galloping low riff, soaring tunes, big drums | Big walls | 130 to 170 | 70 |
| 16 | **Death Zone · Dark ambient** — foreboding: deep drones, slow war drums, bells far off | Above 8000 metres | 50 to 66 | 75 |
| 17 | **The Great Ranges · Epic soundtrack** — a fantasy film score: low strings, horns, drums of war | The great mountains | 84 to 132 | 69 |

How the sixteen were written: each track is put down as its name, tempo, key, scale and chords
(`Albums.java`). Its drums, bass line, broken chords and two tunes are then worked out from those
and from its name by the rules of its kind of music, the same every time. So every track has its
own tempo, key, chords and tunes, and the tracks of an album share its sounds and feel. A check on
a computer renders all of them and measures them: all different, none clipping, about as loud as
each other, between 2½ and 3¾ minutes long. Nobody has listened to all 20 hours.

The last four are the dark ones: low and heavy, with most of their energy under 150 Hz. They need
headphones or a speaker with bass; a phone speaker plays only their upper part.

The names of climbers, mountains, routes, boulders, makers and products in the track names
belong to their owners. None of them has anything to do with this app.

<details><summary>2 Legends · Synthwave</summary>

Lynn Hill · Honnold · Caldwell · Sharma · Ondra · Garnbret · Güllich · Messner · Bonatti · Bachar · Croft · Harding · Robbins · Destivelle · Edlinger · Ben Moon · Moffatt · Dawes · Ashima · Puccio · Megos · Narasaki · Margo Hayes · Tenzing

</details>
<details><summary>3 Home Wall · Chiptune</summary>

T-Nut · Plywood · Two by Six · Kicker · Impact Driver · Forty Degrees · Stud Finder · Wood Screws · Setter Bolt · Allen Key · Spinner · Volume · Grid Lines · Sawdust · Hinge Wall · Garage Door · Crash Mats · Hold Wash · LED Strip · Spirit Level · Joist · Texture Paint · Stripped Bolt · First Session

</details>
<details><summary>4 Training Board · Phonk</summary>

Hangboard · Max Hangs · Ladder Up · Repeaters · Dead Hang · One Arm · Offset Pulls · 4x4s · Limit Boulder · Power Endurance · Front Lever · Antagonists · Deload Week · Half Crimp · Three Finger Drag · Pinch Block · No Hangs · Weighted Pull · Core Day · ARC · Board Session · Pyramids · Recruitment · Rest Between Sets

</details>
<details><summary>5 Redpoint · Trap</summary>

Quickdraw · Onsight · Redpoint · Whipper · Take · Crux · Kneebar · Stick Clip · Chains · Pinkpoint · Beta Burn · Project Draws · Soft Catch · Z-Clip · Back Clip · Hang Dog · Lower Off · Belay Glasses · Pumped · Shake Out · Clipping Stance · Extended Draw · Run It Out · Clean Send

</details>
<details><summary>6 Dry Tooling · Industrial</summary>

Dry Tool · Torque · Stein Pull · Figure Four · Figure Nine · M-Grade · Hook · Turf · Rime · Choss · Spurs · Can Opener · Thin Seam · Cold Steel · Scottish Winter · Snow Mushroom · Scratching · Tool Swap · Heel Spur · Roof Tools · Iced Crack · Mixed Line · Fruit Boots · Leashless

</details>
<details><summary>7 Blue Ice · Glitch</summary>

First Swing · Ice Screw · Front Point · Dinner Plate · Screaming Barfies · V-Thread · Pillar · Curtain · Chandelier · Hero Ice · Brittle · WI6 · Abalakov · Pick · Adze · Crampon · Monopoint · Daggers · Ice Mushroom · Fat Ice · Thin Ice · Spray Ice · Frozen Fall · Thaw

</details>
<details><summary>8 On Gear · Trip hop</summary>

Rack Up · Nut Tool · Hand Jam · Offwidth · Splitter · Hexes · Tricam · Stopper · Finger Lock · Ring Lock · Chimney · Stemming Corner · Runout · Gear Anchor · Zipper · Sandbag · Flared Crack · Leader Must Not Fall · Second Pitch · Rope Drag · Clean Lead · Bomber · Chicken Wing · Walk Off

</details>
<details><summary>9 Sticky Rubber · Dub</summary>

La Sportiva · Scarpa · Evolv · Five Ten · Tenaya · Unparallel · Butora · Mad Rock · Red Chili · Ocún · Boreal · So iLL · Solution · Instinct · Drago · Miura · Katana · Skwama · Shaman · Anasazi · TC Pro · Mythos · Resole · Downturn

</details>
<details><summary>10 Skin Care · Downtempo</summary>

Split Tip · Flapper · Salve · Sandpaper · Liquid Chalk · Pink Tips · Finger Tape · Callus · Rhino Skin · Antihydral · Nail Clippers · Sweaty Palms · Glassy · Dry Fire · Gobies · Brush the Holds · Chalk Bucket · Rest the Skin · Thin Skin · Good Conditions · Humidity · Super Glue · Hand Wash · New Skin

</details>
<details><summary>11 Van Life · Lo-fi</summary>

Dirt Road · Camp Coffee · Tailgate · Rest Day · Bishop · Red Rocks · Hueco · Font · Indian Creek · Camp 4 · Crash Pad Bed · Gas Station Burrito · Guidebook · Dirtbag · Sunset Session · Headlamp Dinner · Rain Day · Free Camping · Trailhead · Washboard · Border Crossing · Tick List · Campfire · Long Drive Home

</details>
<details><summary>12 Gear Shop · Vaporwave</summary>

REI Garage Sale · Black Diamond · Petzl · Metolius · Mammut · Edelrid · Wild Country · DMM · Trango · Organic · Friction Labs · Sterling Rope · Add to Cart · Pro Deal · Member Dividend · Free Shipping · Used Gear Bin · Rope Spool · Sizing Chart · Gift Card · Checkout Line · Window Shopping · Chalk Aisle · New Rack Smell

</details>
<details><summary>13 Alpine Start · Ambient</summary>

Alpine Start · Headlamp · Moraine · Bergschrund · Couloir · Névé · Spindrift · Serac · Cornice · Col · Arête · Thin Air · Alpenglow · False Summit · Summit Ridge · Whiteout · Weather Window · Bivouac · Verglas · Glacier · Crevasse · Cairn · Scree · Descent

</details>
<details><summary>14 Testpieces · Darksynth</summary>

Burden of Dreams · Return of the Sleepw · Sleepwalker · Alphane · Soudain Seul · Shaolin · Hypnotized Minds · The Process · Gioia · Lucid Dreaming · Box Therapy · Terranova · Dreamtime · The Story of Two Wor · Midnight Lightning · The Mandala · Esperanza · Black Lung · The Swarm · Warpath · Evilution · Spectre · Nagual · The Nest

</details>
<details><summary>15 Big Wall · Synth metal</summary>

The Nose · Dawn Wall · Salathé Wall · Freerider · Zodiac · Half Dome · The Captain · Portaledge · Haul Bag · Jumar · Pendulum · King Swing · Great Roof · Changing Corners · Monster Offwidth · Hollow Flake · Texas Flake · Boot Flake · Stovelegs · Sickle Ledge · Camp Six · Pitons · Aid Ladder · Summit Tree

</details>
<details><summary>16 Death Zone · Dark ambient</summary>

Death Zone · Hypoxia · Icefall · Khumbu Cough · Fixed Lines · Summit Fever · Turnaround Time · Frostbite · Windslab · Avalanche · Storm Front · Lenticular · Last Light · Long Night · Oxygen Debt · Jet Stream · Rockfall · Black Ice · The Bottleneck · Hillary Step · South Col · Brocken Spectre · Snow Blind · Wind Chill

</details>
<details><summary>17 The Great Ranges · Epic soundtrack</summary>

Everest · K2 · Kangchenjunga · Lhotse · Makalu · Cho Oyu · Dhaulagiri · Manaslu · Nanga Parbat · Annapurna · Gasherbrum · Broad Peak · Cerro Torre · Fitz Roy · Eiger · Matterhorn · Grandes Jorasses · Mont Blanc · Denali · Meru · Trango Tower · Ama Dablam · Aconcagua · The Ogre

</details>

**Coaches.** **Choose your climbing coach** on the start screen puts a cartoon coach on the
screen; **No coach** takes it away again (that is how the app starts). The start screen itself has
no coach and no speech bubbles on it (since 4.25): the coach is there, and greets you, once you are
in the app.

| Coach | Drawn as | Coach | Drawn as |
|---|---|---|---|
| Chris Sharma | 183 cm, 75 kg, muscular, bare chest | Alex Megos | 173 cm, 57 kg, lean |
| Magnus Midtbø | 173 cm, 70 kg, very muscular | Brooke Raboutou | 158 cm, 50 kg, long braid |
| Janja Garnbret | 164 cm, 50 kg, long ponytail | Daniel Woods | 170 cm, 61 kg, beard, tattoos |
| Adam Ondra | 186 cm, 70 kg, thin, long neck, glasses | Ben Moon | 175 cm, 64 kg, all in yellow |
| Jakob Schubert | 176 cm, 63 kg, wiry | Hoseok Lee | 165 cm, 54 kg (estimated) |
| Paul Robinson | 178 cm, 59 kg, very thin, beanie | Ravioli Biceps | 178 cm, 72 kg, hood and mask |

- **Where it stands.** Every second or two the app measures what is on the screen (buttons, texts,
  list rows, the board) and the coach takes a place that none of them covers, the nearest to the
  lower right corner first. Where the full size has no room it is drawn smaller (down to about
  two thirds). Where there is no room at all, as on a phone's full screens, it stands faint in
  the lower right corner. Now and then it walks to another free place. A tap goes through it:
  whatever is under it works as before.
- **Put it where you like** (since 4.23). Touch and hold the coach with one finger until it
  lifts, drag it and let go: it stays there. Five minutes later it walks to the board, climbs up
  its side, waves and walks back to where you put it. When the screen shows something else (the
  list, the filters, a dialog, the start screen) it goes back to a place of its own choosing.
- **What it does on the ground** (since 4.23). Besides walking it cheers, stretches with its hands
  over its head, shakes out one arm and then the other, and climbs a few moves up the side of the
  board to wave from there. With a problem open it turns its back to you and goes through the
  problem's hand moves in the air, in the order of the beta (the one you wrote, else the app's).
- **What it says.** A speech bubble comes 10 to 60 seconds after the one before (35 seconds on
  average) and stays 5 seconds; a long line comes in two or three bubbles, 3 seconds
  apart. Every coach has the lines all of them share ("You got this!", "Next go, best go!",
  "Light weight!" …) and a few of its own. A shouted line throws both arms up, and so does a send
  you log.
- **On the wall.** Open a problem's **🖐 Beta** and the coach gets on the board and climbs it, over
  and over; ◀ ▶ make it do one move at a time. The hands go where the beta says, the app's or
  the one you wrote. The beta has no feet in it, so the coach works its own out: for every move
  it tries the problem's holds and the kicker's footholds within reach of its legs and takes
  the pair it hangs best from, one foot where only one can be used, none where nothing can (it
  campuses). Since 4.24 a hold counts only if the knee is in a natural place there. That depends
  on its size: on the same 200 test climbs the shortest coach has both feet on for 68 moves in
  100 and none for 4.6, the tallest both for 84 and none for 0.4. The kicker is drawn under the
  board while a coach climbs, with "ft" on the footholds in use.
- **In front of everything** (since 4.25). On a beta and on an endless climb the coach is drawn
  over the whole screen, not inside the board's picture: when it leans past the edge it covers
  the row numbers, the legend and the buttons beside the board, where before it went behind them
  and was cut off. It is solid, so it also covers the beta's numbers and the L, R and ft marks
  while it is over them. Taps go through it to what is under it. Zoomed in, it is cut off where
  the board's view ends, as the board is.
- **On an endless climb** (since 4.22). Start an **∞ Climb** and the coach climbs it with you:
  every time a new hold lights, it moves to it, one hand or foot at a time (a move takes
  1.6 seconds, so it is there well before the next hold). With the feet shown, its
  hands are on the holds marked L and R and its feet only on the holds lit for the feet, and on
  the kicker at the bottom of the wall; while no hold is lit for the feet they stay where they
  were, if they still reach. With **any feet** it stands on whatever holds of the wall its legs
  reach best (of all the holds in reach it tries the ten that lie best, and the kicker). On a
  climb of your own, which names no hands, the two newest holds are its hands, turn about. On
  the test routes (twelve coaches, five walls, both angles, 172,800 stances) every hand and
  foot was on a hold it may use: with the feet shown both feet were on for 80 stances in 100,
  one for 17 and none for 3, with any feet both every time (4.23). With the natural knees of 4.24
  it is both for 66, one for 34 and
  none for 0.6, with the longer moves across the top of 4.25 63, 36 and 0.7, and with any feet still both every time. Working a stance out takes 0.02 to
  0.23 s on the 2017 tablet with the feet shown, on its own thread. The Endurance duel, with two routes at once,
  has no coach on it.
- **How it moves on the wall** (since 4.23). It is seen from behind, so an arm that reaches across
  its body is hidden by the body. Elbows hang: with a hand on a hold below the shoulder the
  elbow stays under the shoulder, close to the body, and the arm straightens as the body goes
  up. A hand keeps its hold while the other one reaches; when a move is too far to keep both, it
  holds on with a straight arm for as long as it reaches and lets go last. On a really big move
  (a hand goes 0.7 of the coach's height or more, or a hand has to let go) the feet cut loose
  and swing under the body until the catch.
- **Knees and feet** (since 4.24). From behind, most of a knee's bend points into the wall, so the
  thigh and the shin are drawn shorter for it and the knee stays between the hip and the foot,
  close under the body. Going up or across, the hand goes first and the legs push the body up;
  the feet step up after it. Going down the feet go first. A foot takes a hold only where the
  knee is natural: the hold under the hip (at least 0.22 of the leg's length), not so near that
  the leg folds up, and not across under the other leg. For a **high foothold** the coach leans
  over to its other side, up to about 35 degrees, so that the foot may be as high as the hip.
  Where that doesn't do, the leg **flags**: it swings smoothly down from the hold it left and
  hangs straight under its hip. On an endless climb with nothing lit for the feet they stay on
  the kicker while they reach it.
- **A thin dark edge** round every coach (since 4.26), so that arms and legs stand out on the plywood.
- **To scale.** A hold step is 20 cm, as on a real MoonBoard, whose board is 12 ft (3.66 m) high;
  every coach stands exactly its height against it (Chris Sharma's 183 cm is half the board).
  Only the head is drawn larger than life.
- **Languages.** The coaches whose first language is not English say a few lines in it (Spanish,
  Norwegian, Slovenian, Czech, German, Korean) and the rest in English.
- They are **fan cartoons**, drawn by the app's own code from height, weight, hair and clothes
  (no pictures of anyone are in the app). The climbers have nothing to do with this app and have
  not approved it. What the cartoons say are jokes written for the app, not the climbers' words.
  Heights and weights are from public sources, some estimated. The list to choose from opens with:
  "Just for fun! Any resemblance to the real climbers is all in good fun and doesn't reflect how
  awesome they are in real life."

Board Lights is free fan material inspired by MoonBoard. It is not affiliated with, or approved by, MoonBoard or Moon Climbing.

### Pick your wall
Tap **Wall** on the start screen, beside **Begin** (since 4.24; before, the board name in the app).
In the app **⌂ Home** goes to the start screen. The button at the top left of the app is now
**☰ Menu**, with the name of your wall on it.
- **Home wall** is our two boards: 2016 (A), 2017 (B), 2019 (B), 2024 (A) or the **Mixed wall**.
- **The other entries** (2010 … Mini 2025) are for any MoonBoard anywhere. Pick its type, then stand near it and pick its LED
  box from the list (nearest first). The app remembers the box. A box that another phone is
  connected to doesn't show up until that phone lets go.
- **⋮ → Holds on the wall…** sets which hold sets are on the board. Problems that need other
  holds are hidden.

**☰ Menu** goes back to the tools (AI problem, ∞ Climb, Games, Set a problem …) with the list of
climbs under them, from wherever you are: a problem, its beta, the endless climb, a game, an AI
problem. It asks first where something would be lost: a problem you haven't saved, a game, an
endless climb or a circuit that is running. The rest timer goes on.

The dots next to the Menu button are the LED boxes (A and B at home, one dot elsewhere). Green
means connected. Tap a dot, or the yellow line under the buttons, to connect.

### Without a Raspberry Pi
The app works with any MoonBoard that has MoonBoard's own LED box: a friend's board, or a board
in another gym. The first time it starts it asks what you climb on. Pick **A MoonBoard with its
own LED box** and the home wall's boards go away; you choose your board's type and its LED box,
and nothing on the screen looks for or speaks of the Pi. Later, **Set up → Boards you have →
Official boards only** does the same, and ticking the home wall's boards there brings them back.

With no board on the Pi ticked:
- the app doesn't look for "Moonboard B", and there is one dot for the LED box
- the AI setter offers only the boards you have, and "Copy onto the mixed wall" is gone
- lights are the three standard colours (green start, blue hold, red finish). A problem of
  your own with holds for the **feet only** is the exception: its hands light blue and its feet
  red (see [Your own problems](#your-own-problems))

Without a backup computer (see Backup) the **Queue** buttons stay hidden. They show by
themselves once one has been found or its address typed in.

### Find and light a problem
1. Tap a problem in the list. It shows on the board with its grade, stars, repeats and setter.
2. Tap **Light it**. (**⋮ → Light a problem when I tap it** lights every problem you tap.)
3. **◀ ▶** step through the list. On an upright screen (phones, an opened-up Galaxy Fold, a
   tablet held upright) the list and the problem each have the whole screen: **☰** (phones) or
   **‹ List** goes back to the list. On an opened Fold and a tablet held upright, one board stands in
   the middle, as large as the screen allows, with the buttons at its left and right; the mixed wall
   is as wide as the screen, with the buttons above and under it. The search and the row with
   **+ New** are on the list's screen (**☰ Menu**). On its side, the screen shows the list on the
   left and the board on the right.
4. Pinch the board to zoom, drag to move around, double-tap to zoom in or out.
5. **🎲 Random** picks a problem from the list for you.
6. Tap the text above the board for more: copy the problem, log a send, or edit and delete one of
   yours.

**Filters** has: show (all, benchmarks only, not benchmarks, my problems, favourites, my sends, my AI climbs),
the wall's angle, grade range, sort order and **Hide problems I've sent**. A dot on the button means a filter
is on. The search box finds problems by name or setter. All of it is remembered. Change a filter
while a problem has the screen and the app goes back to the list (since 4.17): the problem may not
be in it any more. Sideways, where the list is beside the board, nothing moves.

**The wall's angle is 40° or 25°**, never both (since 4.15): the wall stands at one angle, so
the list is for that one. A problem of yours is kept for both angles, and the list shows the
copy for the angle chosen (one that has no copy at this angle still shows). Your favourites
and sends show whatever the angle and the hold sets on the wall.

### Sends, favourites and the logbook
- **✓** logs the problem as sent and asks how many goes it took. Tap it again to remove the send.
  A logged send gets a **hooray**, made by the app's own synthesizer: people clapping, each at
  their own pace, with a few whistles. There are no voices in it (voices made by the app sounded
  creepy, so they went in 4.23). **Set up → Hooray when you log a send** has a chime instead, or
  none, and plays each as you tap it. It follows the media volume and is no louder than the music.
- **♡** keeps a favourite.
- Sent problems get a green ✓ in the list and favourites a red ♥.
- **⋮ → My logbook** shows your sends on this board: how many, flashes, hardest grade, sends per
  grade and the latest ones.

### Your own problems
1. Tap **+ New**. At home, pick **Mixed wall** first to use both sides of the wall.
2. Tap holds on the board. Each tap changes the hold: **start → hand → finish → off**.
3. Give it a name, grade and angle. **Light it** tries it on the wall, **↶** takes back the last
   change, **Clear** starts over, **Save** keeps it, **‹ List** goes back to the list of problems
   (it asks first if there is something to lose; it was called Cancel up to 4.14). **🖐 Beta**
   shows how the hands go, as for a saved problem. **Guess** climbs the problem the way the AI setter does (which hand
   takes which hold, and how each is held) and says what grade that looks like. A small
   network turns what that climb found into the grade (see [The grade guess](#the-grade-guess)).
4. Find your problems with **Filters → Show → My problems**. Hold a finger on one to **Edit** or
   **Delete** it. A send or a heart goes along when you change a problem.
5. Hold a finger on any problem to **copy it into a new problem of yours** or (at home) **copy it
   onto the mixed wall**.

**Saved for both angles.** Saving a problem (one you made, or an AI problem you keep) saves it
twice: for the angle you chose, and the same holds under the same name for the other angle with
the grade two steps away, harder at 40°: a 6B at 25° is also saved as a 6C at 40°, and a 6C at
40° as a 6B at 25° (never below 5+, or "5" for a problem that is at least half our own jugs).
Changing and saving either one brings the other up to date.
Deleting one leaves the other. Problems saved before 4.5 get their second angle the next time
you save them.

A problem you haven't saved is still there if Android closes the app in the meantime.

**Red on the mixed wall** means one of two things, and the pill **Red: both holds / Red: feet
only** under the help line says which for the problem you are setting:
- **Red: both holds** (the usual): tap the hold above a light and the hold beside it, and that
  light shows red, for "both of these".
- **Red: feet only:** tap a hold above its light a fourth time (start → hand → finish → foot) to
  make it a hold for the feet, not to be taken with a hand. It lights red. A light is then for
  one hold: the two holds that share it can't both be in the problem.

A problem is one or the other, so the pill won't switch while the problem still has the other
kind in it. The line under the board always says what red means for the problem on screen.

**Holds for the feet only, on any board.** MoonBoard's own app has no such thing: it gives a
problem a foot *rule* (feet follow hands, screw-ons, footless) and lights green, blue and red
for start, hand and finish. Here the pill **Feet only: off / on** under the help line (on a
single board, or a wall with nothing beside its lights) adds a fourth tap, **start → hand →
finish → foot**. A foot hold is red with an **F** on it, in the editor and wherever the problem
is shown. Red hands (both holds of a light, on the mixed wall) have no letter. Red is the
finish in the standard colours, so a problem with feet-only holds is always lit our way: the
hands blue (light = start, full = hand, dark = finish in the app; one blue on an LED box),
the feet red. Problems without them keep whatever colours the board is set to (see
[Colours on the wall](#colours-on-the-wall)). Only a hold above its light can be one.

### The AI setter
**✨ AI problem** sets a problem for you. Choose:
- **The wall** is the one you are on (since 4.24; choose another with **Wall** on the start screen).
  Our two boards
  touch, so the app takes the grid as carrying straight on from board A's column K to board B's
  column A. On a board away from home it uses that board. On the mixed wall (since 4.18):
  - **A problem starts anywhere along the wall**, from the far left of board A to the far right
    of board B. A place is drawn evenly from end to end, and the start holds are taken within
    two holds of it from the holds that MoonBoard's own problems start on (five problems or
    more), on rows 3 to 7. Before, the setter chose the start itself, and it chose the stretch
    from the middle of board A to the middle of board B nearly every time: of 140 problems none
    started on the left third of board A or the right third of board B, and they used 20 to 31
    different start holds. Now each sixth of the wall gets 13 to 22 in 100 of the starts, on
    105 to 118 different holds (560 problems).
  - **A problem that starts on the inner half of a board** (the half next to the other board)
    **always uses both boards. One that starts on the outer half may stay on its board.** Made
    to reach the other board from out there, a problem came out 13 to 14 holds wide, and 57 to
    71 in 100 had a cross of the hands or another awkward move; free to stay it is 5 to 8 holds
    wide and 0 to 3 in 100 have one. A little over half of all problems are on both boards.
  - **Too hard from there, another place.** The easiest grades cannot be set from everywhere: at
    40° board A's two sets have no benchmark under 6B+. When the best problem from the place drawn is
    harder than asked by three quarters of a grade step or more, another place is drawn, up to
    three in all. Of 40 problems asked at 6A+ at 40°, 11 are still that much too hard; in 4.17,
    which started where the setter liked, 29 were.
- **Hand holds are never below the start holds** (since 4.19), on any board. MoonBoard's own
  problems list low holds for the feet among their holds, and the setters learned it: in 4.18,
  156 of 2,200 problems had a hand hold under their start holds (42 of 120 on the Mini 2020, 12
  in 100 on the mixed wall). Now none has. A hold for the feet is asked for with its own box. On
  the mixed wall half a row counts as level, because two of the sets sit half a hold lower than
  the other two. **More like this** adds none either.
- **Grade** (5+ to 7A) and **angle**. 40° and 25° have their own setters. Where a board has no
  benchmarks as easy as you ask (at 40° the easiest are 6B+ on 2016 and 2024, 6A+ on the others),
  the dialog says so and the problem comes out about that hard: 25° goes easier.
- **Holds:** any number, few, medium or many.
- **Style:** classic, balanced or wild (how far it strays from typical problems).
- **Reach, 1 to 11** (6 is the default): how long the biggest move may be; 1 is for short
  reaches and 11 for long ones. The dialog shows the distance in centimetres (at 6: about 67 cm
  for 6A, 74 cm for 6B+, 82 cm for 7A), and no move is more than 10 cm longer than that. Left at
  6, it mixes things up: about 15 problems in 100 are set at reach 5, 15 at 7 and 10 at 8, and
  the note says so ("reach 8 this time").
- **How hard for the grade** (a slider, "usual" in the middle): slide left if the problems feel
  too hard for their grade, right if too easy. Three steps each way, each a little under a grade.
- **Add foot holds where the hands have no feet below** (off by default; with them the problems
  come out easier, so the setter then aims half a grade higher). On a MoonBoard the
  feet use the same holds as the hands. The setter climbs its own problem, and wherever the body
  would hang with no hold of the problem under it (roughly 50 to 120 cm below the chest, within
  three columns), it adds one hold there for the feet: three at most, and the note above the
  board names them. A foot hold lights like any hand hold, so one is only added where the hands
  would gain nothing by grabbing it, and never right next to another hold of the problem.
  The setter knows the **kicker**: where its holds would serve (a full board has two rows of
  five under columns B, D, F, H and J; a Mini one row of ten; on the mixed wall each offset set
  has its own ten as well, half a hold over), no hold is lit for the feet. That
  halves the foot holds low on the board (on the 2024 board at 40°: 1.1 a problem before, 0.6 now).
  On the mixed wall a foot hold can be on any of the four sets, and a problem with foot holds
  can still use both holds of one light.
- **Make them feet-only holds (red)** is a second box, and a different thing. Ticked, the foot
  holds the setter adds are for the **feet only**: they light red and show an **F**, and no hand
  goes on them. So a foot hold can then go wherever the feet need one, also where a hand could
  have used it. Ticking it ticks the box above too, and clearing that one clears it. On the
  mixed wall only a hold above its light can be one (2024 on A, 2017 on B), and no problem set
  this way uses both holds of a light: red means feet only for that problem. A board whose
  holds sit beside their lights (2016 or 2019 by itself) can't show one, so the box is grey
  there. Until 4.13 one box did both things at once: it added the foot holds and made them red.
- **A foot under a gaston** needs no setting. A gaston with no hold of the problem below it has
  nothing to push against. Up to 6B the setter puts a hold there for a foot (the note says
  "Foot under the gaston: ..."), whether or not the foot-hold box is ticked; it is red only
  with the feet-only box. From 6B+ on it
  leaves the gaston bare, says so in the note ("gaston (no foot under it)") and counts the
  problem half a grade harder for each.

The problem opens in the editor with a made-up name. Change any hold, then **Save** to keep it
(it is saved as yours, with "Board Lights AI" as the setter), or **Another** for a new one; **↶**
brings the one before back. **⚙** next to Another opens the AI's settings again, so you can change
the grade, reach or anything else from there.

On the mixed wall about one problem in four uses **both holds of one light**: the hold above it
and the one beside it, 14 cm apart. That light shows red, and the note names the two holds. That
also goes for a problem with foot holds added. Only with **Make them feet-only holds (red)**
ticked it doesn't: red is then for the feet. A problem the AI has just set opens in the editor
with the red pill the way it was asked for.

**Our own jugs in the AI's problems.** Tick **Use our own jugs in the empty spots** and the AI
mixes them in with the MoonBoard holds. It takes a jug to be as good as the best holds on the
board, good from below and from either side (so as a side pull or a gaston too), never as an
undercling. With the jugs on, the grade list has one more step under the easiest: **5** at 25°
and **6A** at 40° ("mostly jugs"). Asked for that, it builds the problem mostly from jugs, and
it names the problem by what came out: the low step when at least half the hand holds are jugs,
otherwise the usual easiest grade (5+ at 25°, 6A+ at 40°).
**Filters → Show → My AI climbs** lists the ones you kept.

The note above the board lists the hands in order with how each hold is held, for example
`L F5 down, R G8 side pull, L H10 gaston, R E12 undercling` (on a phone, tap the note to see it).

How it works (all inside the app, no internet):
- **One small neural network per board and angle** (about 230 KB each), and one per angle for
  our mixed wall. They learned only from problems graded 5+ to 7A that are either
  **benchmarks** or have been **climbed by more than 100 people**: one shared network first,
  then tuned on each board and angle. That is 115 to 1,774 problems a board and angle (the
  benchmarks alone were 44 to 346), still few enough that the networks suggest and the rules
  below decide. The mixed wall has no problems of its own: its networks learned from the bottom
  of such a problem on one board joined to the top of one on the other, where the joining move
  is a short one, using only holds on our wall.
  The 2010 board has no benchmarks, so no AI setter; the Minis only have 40°.
- **Which way each hold faces.** Every MoonBoard hold has an arrow, and its best edge faces the
  arrow. The app knows the arrows of 934 of the 1022 holds. For the 2016, 2017, 2019 and 2024
  boards they are all from MoonBoard's hold setup lists (hold number, position, direction for
  every position), so every hold on our wall is known. The Mini 2020 has a list for 96 of its
  120 holds; the Mini 2025 and the 2010 board have none, and their arrows come from matching
  hold pictures to holds whose arrow is known (right for 126 of the 136 that the lists later
  let us check). Holds without an arrow are taken as neutral and get no label.
- **The moves.** For each candidate the app works out the easiest hand sequence (left and right
  hands, matches, crosses, where the body hangs), and from the hold's arrow and where the body
  is, whether each hold is a straight **down** pull, a **side pull**, a **gaston** or an
  **undercling**. From that, the usual grade of each hold at that angle and the size of the
  moves, it estimates the grade: on problems it had never seen that is about one grade off on
  average (0.9 at 40°, 1.1 at 25°; within two grades for 9 in 10 at 40°, 8 in 10 at 25°).
- **Gastons.** A hold whose good edge faces sideways is a side pull from one side and a gaston
  from the other: a hold best pulled to the left (arrow to the right) is a side pull when the
  hand you come from, and so your body, is to its left, and a gaston when you come to it from
  the right. On our wall 64 holds of 2016, 67 of 2017, 98 of 2019 and 53 of 2024 can be gastons
  that way. A
  gaston needs a foot under it to push against, and the feet only have the problem's own holds:
  with none of them 60 to 160 cm below the gaston and within a column and a half (and the
  gaston too high for the kickboard) it is a **bare gaston**. In the real problems a bare gaston
  adds 0.2 to 0.3 of a grade over one with a foot; the app counts half a grade, because on our
  wall they felt clearly harder and the fit undercounts what it can only guess at.
  It can't see gastons on holds whose arrow it doesn't know (some holds of the Minis).
- **Room for two hands.** Matching on a hold, or starting on one hold with both hands, is easy
  on a hold with room and hard on one without. Each hold's room comes from its length in the
  pictures (about 15 cm is half-way; two hands with all their fingers take about 16) and, less,
  from how often real problems start on it alone. The setter never starts a problem on one hold
  that has no room for two, the solver prefers not to match on such a hold, and each such match
  raises the estimate. Up to 4.14 half-way was 14 cm and a start counted twice as much: holds
  came out as fine for a match that take two fingers of each hand. Now 161 of the 1,022 holds
  say "yes" to two hands, 249 "tight" and 612 "no" (see [The hold labels](#the-hold-labels)).
- **Awkward moves (since 4.15).** Three kinds of move made easy problems feel harder than their
  grade on our wall: a **cross** of the hands (the hands a hole and a half or more past each
  other), a **gaston taken while the other hand is on a gaston too**, and a **match in the
  middle of a problem on a hold that is tight for two hands**. Of the problems 4.14 set at 6B
  and under, about one in five hinged on one of them. Now:
  - Up to 6B the setter all but rules them out: in 480 problems made as a check (each of our
    boards and the mixed wall, both angles) not one had such a move. At 6B+ and 6C a few do
    (1 to 5 in 80). From 6C+ they are part of the climbing, as before.
  - Where a problem has one, it is graded harder: a cross adds 0.4 of a grade on top of what
    the fitted line gives it, two gastons at once 0.5, any gaston 0.2, a long move to a gaston
    0.15 for each hole over three between the hands, a tight match up to 0.6. A long move to a
    side pull takes a little off (it is easier than the same move to a hold pulled straight
    down). The grades of problems with none of these stay where they were (checked on 1,120
    problems 4.14 had set: on average 0.00 of a grade different at 40° and 0.02 at 25°).
  - The weights for a cross, two gastons at once and a tight match are set by feel from the
    wall, like the bare gaston's. Pooled over every board and hold, the logged problems give
    them next to nothing (`tools/fit_extras.py` prints it): real setters put such moves on
    good holds. What the problems do show, one board at a time, is the side a hold is taken
    from: see the next point.
  - The beta says so where a move is one of these ("crossing", "both hands on gastons", "tight
    for both hands", "its hard side").
- **The side a hold is taken from (since 4.16).** Fitted **one hold set at a time** (the holds
  of each set face their own way), with a number for each hold and a second number for the
  side it is come to from, the real problems do tell which side of a hold is the hard one
  (`tools/fit_window.py`; "from the right" = the other hand, and so the body, is a column or
  more to its right):
  - At 40°, 459 holds are used often enough from both sides to tell. For 158 of them one side
    is clearly harder; for 45 by a third of a grade or more, up to nine tenths (2016 C8, J9,
    F7; 2019 C16). 101 measure the same from both sides.
  - The arrow rule of the hold labels has the harder side right for 70 of the 100 clear holds
    it gives a side to (32 of 38 where the difference is a third of a grade or more). It is
    wrong for a few, 50 holds it calls the same from both sides are not, and 44 it calls
    one-sided measure the same. So where a hold has a measurement, the measurement is used and
    not the rule; `hold_labels.tsv` shows it in the column **harder from**.
  - On problems left out of the fit it helps a little at 40° on every board, and at 25° on
    2017, the one board with enough problems there:

    | grades off on average | the board's own line | + a number for each hold | + its side |
    |---|---|---|---|
    | 2016 at 40° | 0.73 | 0.71 | 0.70 |
    | 2017 at 40° | 0.88 | 0.85 | 0.84 |
    | 2019 at 40° | 0.89 | 0.86 | 0.85 |
    | 2024 at 40° | 0.75 | 0.75 | 0.74 |
    | 2017 at 25° | 1.08 | 1.07 | 1.06 |

  - In the grade a measured side counts as it is (at 25° for 0.7 of it: the same holds
    measured at both angles give half to three quarters of the 40° figure, and the 40° sides
    tried on the 25° problems fit best at 0.75). It is set so that
    over a hold's real uses it comes to nothing: a hold nearly always taken from its good
    side adds nearly the whole difference from the bad side and takes next to nothing off
    from the good one. The flat 0.2 for "any gaston" is now only for holds without a
    measurement. A hold come to from a side that is a third of a grade harder is an awkward
    move like the three above (without a measurement: a gaston by its label with the hands
    two and a half holes or more apart).
- **The mixed wall (since 4.16).** This is where the awkward moves were. A problem across both
  boards is about ten holes wide where one on a single board is four or five, with three
  sideways moves of three holes or more where a single board has about one. Of the problems 4.14
  set up to 6B, 6 in 100 on one board had an awkward move; on the mixed wall 88 in 100 (two
  in three had a cross of the hands). So on the mixed wall such a move counts against a try at
  every grade (3.0 up to 6B as everywhere, 1.5 up to 6C, 0.75 above). In 224 mixed-wall
  problems made as a check: 4 in 100 up to 6B and 6 in 100 from 6B+ to 7A have one (4.15: 22
  and 52 by the same count). The problems are as wide as before; the holds are taken from
  their good side.
- **Hard to hold.** Not the hold's size: for every board and angle, what each hold adds to the
  grades of the real problems it is in, worked out for all the holds together, so a good hold
  is not blamed for the bad holds it usually sits among. The holds the hands use count toward
  the estimate by this (the holds only the feet use don't).
- **What it aims for.** The grade estimate is fitted to what other climbers logged, but the
  problems made here felt harder than their estimate on our wall: one made for 6A felt like 6B,
  one made for 6B+ like 7A+. So the setter aims lower than the grade you ask for (for 6A about
  an estimated 5+/6A, for 6B+ about 6A+, for 7A about 6B+; that is half a grade up from 4.4,
  which came out a little too easy), with shorter moves and the holds
  that are usual on easier problems. The slider above moves that aim.
- **40° and 25°.** Each angle has its own network and its own grade estimate. The same holds
  are taken as **two grades harder at 40° than at 25°**: the aim above is the one for 25° (the
  angle it was tuned at by climbing), and a problem asked for as 6B at 40° is made of holds
  that would be asked for as 6A at 25°. Measured on 1,000 problems the setter made, the two
  estimates of the same holds are 2.2 grades apart on average (2.3 on our mixed wall, 2.8 on
  2016 and 2024, 1.6 on 2017, 1.8 on 2019), and each board's own figure is used, so by the
  setter's labels the same holds come out 2.0 apart on average on every board.
- **The choice.** It makes about fifty candidates and keeps the one whose biggest move is nearest
  the reach you asked for and whose estimated grade is nearest that aim, harder counting four
  times as much as easier. Gastons and underclings count against the easier grades. It never keeps a copy of a
  problem that exists, and avoids being one hold off a benchmark. If what it kept still looks
  like another grade, the note says so. It can't feel how good a hold is, so treat the grade as
  a guess and adjust.

### The grade guess
**Guess** in the editor first climbs the problem (which hand takes which hold, how each is
held, how far each move is), which gives 20 numbers. Until 4.11 the grade was a straight-line
sum of them. Since 4.12 a small network (20 → 24 → 24 → 1, about 1,200 numbers for each angle,
worked out in plain Java) reads the same 20 numbers; it never strays more than a grade and a
half from the straight line, so it can't go far wrong on the mixed wall or with our own jugs,
which it has not seen. On problems left out of both fits:

| | straight line | network |
|---|---|---|
| 40°: grades off on average | 0.89 | 0.69 |
| 40°: within one grade | 65 in 100 | 76 in 100 |
| 25°: grades off on average | 1.14 | 1.06 |
| 25°: within one grade | 55 in 100 | 63 in 100 |

The network was fitted again for 4.15, on the same problems climbed with the new hold labels:
it does the same as before on problems left out of the fit (0.69 at 40°, 1.06 at 25°).

**A window sliding along the climb (tried for 4.16).** `tools/fit_window.py
--net` fits a small convolutional network for each board and angle by itself: a window of
three holds slides along the climb in the order the hands take them. On the same problems left
out:

| grades off on average | Guess | each hold by itself | a window of 3 holds | + where the hands are | + the 20 numbers |
|---|---|---|---|---|---|
| all boards at 40° | 0.69 | 0.78 | 0.76 | 0.70 | 0.67 |
| all boards at 25° | 1.06 | 1.26 | 1.24 | 1.14 | 1.04 |

The neighbours of a hold do tell something (0.76 against 0.78 from the holds alone), and with
everything it is a little better than Guess (0.67 against 0.69; better on 2017, 2019 and the
Minis, level on 2016, a little worse on 2024). It only works on one hold set at a
time, so not on the mixed wall. What came out of it for 4.16 is the side each hold is taken
from, which adds up hold by hold on any wall.

**Since 4.17 the window is in the app** (`WindowNet.java` reads `assets/windownets.txt`, which
`tools/fit_window_nets.py` fits), in two kinds:

- **A single board has a network of its own**, fitted on that board's problems alone at that
  angle. Every hold has six numbers of its own in it. All six boards have one at 40°.
- **The mixed wall has one network for the four full boards and both angles.** No hold has
  numbers of its own in it. A hold goes in as what its own set's labels and problems say of it,
  in words every set shares: how it is held from the side the hand comes from (down pull, side
  pull, gaston, undercling), what its measured side adds, whether a foot is under a gaston, a
  cross of the hands, its room for two hands, how hard it is to hold, the usual grade of its
  problems. So the sets can be fitted together although the same shape faces another way on
  every board. Three are fitted from different starts: the app takes their mean, and where the
  three are more than a grade apart it keeps the old Guess. At 25° no board has enough problems
  for a network of its own to beat the old Guess, so a single board at 25° is graded by this
  one too.

Whatever comes out is still held within a grade and a half of the straight line. A problem
with one of our own jugs in it, and a board outside the four full ones and the two Minis, keep
the old Guess. On problems left out of every fit (grades off on average, as the app shows the
grade; in brackets: fitted but not used, because on the problems set aside to choose with it
did not beat the old Guess):

| | straight line | old Guess | the board's own | all boards |
|---|---|---|---|---|
| 2016 at 40° | 0.830 | 0.599 | 0.595 | 0.575 |
| 2017 at 40° | 0.940 | 0.754 | 0.721 | 0.709 |
| 2019 at 40° | 1.007 | 0.750 | 0.731 | 0.694 |
| 2024 at 40° | 0.838 | 0.652 | 0.665 | 0.633 |
| Mini 2020 at 40° | 1.136 | 0.705 | 0.667 | |
| Mini 2025 at 40° | 1.399 | 0.987 | 0.880 | |
| 2016 at 25° | 1.413 | 1.361 | (1.367) | 1.371 |
| 2017 at 25° | 1.110 | 0.985 | (0.975) | 0.916 |
| 2019 at 25° | 1.303 | 1.131 | (1.106) | 1.064 |
| 2024 at 25° | 1.289 | 1.119 | (1.147) | 1.100 |

Over every board the app now gives 0.68 at 40° (old Guess 0.70) and 1.01 at 25° (1.07). The
network of all boards is the closer one on each full board at 40° as well (0.65 against 0.67
over the four); a single board at 40° has its own all the same, as it was asked for.

**How far the network of all boards can be trusted on the mixed wall.** Nobody ever logged a
grade for a climb across two boards, so it cannot be tested there. What can be tested
(`tools/fit_window_nets.py --tests`):

1. *Three ways to give it the holds.* Every hold of every set with six numbers of its own (the
   sets sharing only the part that reads the window); the holds only in the shared words; both
   together. On problems left out: 0.63, 0.65 and 0.63 at 40°; 1.01, 1.01 and 1.00 at 25°.
2. *Holds never seen together*, the nearest thing to the mixed wall the real problems have. On
   one board, a network is fitted only on problems that stay inside one group of hold sets
   (2016: set A or set B; 2017: set C or sets A and B; 2019: set A or set B; 2,000 to 2,900
   problems), then scored on the problems that mix the groups:

   | fitted on | shared words | the 20 numbers alone (as the old Guess) | own numbers | both | line |
   |---|---|---|---|---|---|
   | problems that never mix the groups | 0.77 | 0.79 | 0.80 | 0.80 | 0.86 |
   | as many problems that do | 0.64 | 0.66 | 0.64 | 0.65 | |

   The shared words lose least and a number for every hold loses most: that is why the app has
   the shared words. Every kind loses here, the one with no hold in it at all as much as the
   others, and all grade those problems 0.1 to 0.3 too low: a wall with only part of the holds
   on it has other problems than a full one. So most of this loss is not from the mixing.
3. *A board never seen at all* (fitted on three boards, the fourth graded as it stands): 2017
   0.77 (0.72 when seen), 2019 0.74 (0.71), 2024 0.76 (0.64), 2016 0.84 (0.58, no better than
   the line). It has to have seen each board; it has seen all four.
4. *An angle never seen for a set* (fitted without the board's 25° problems): 2017 1.03 (0.92
   when seen), 2019 1.08 (1.07), 2024 1.14 (1.12), 2016 1.47 (1.38). 2016 has few problems at
   25° (634 to fit on): at 25° it is the weakest of the four.
5. *The AI's own problems* (1,120 made as a check). On the mixed wall the three networks are
   less than 0.2 to 0.5 apart for half the problems and less than 0.4 to 0.6 for 90 in 100 (on
   real problems left out: 0.22 and 0.59). Their mean stays within a grade and a half of the
   line for 96 to 100 in 100, and differs from the old Guess by a third to half a grade, about
   as on single boards at 25°. On single-board problems at 40° it and the board's own network
   agree to a quarter of a grade.

What would settle it is grades for climbs on the mixed wall itself; there are none yet.
`tools/WinCheck.java` holds the app's Java against the PC's arithmetic on 760 real problems:
the furthest apart is 0.00002 of a grade.

The idea of learning the grade from the climbed sequence is from Duh and Chang's *Recurrent
Neural Network for MoonBoard Climbing Route Classification and Generation* (arXiv 2102.01788).
A network that only sees which holds are lit, as in the *moon-board-climbing* project on
GitHub, did no better than our straight line when both were run on that project's 32,000
climbs. The AI setter still uses the straight line: its grades were tuned by feel on it.

### The hold labels
[`hold_labels.tsv`](hold_labels.tsv) has one row for every hold of every board (1,022 holds),
board by board, from the bottom row up and from A to K. It is the app's knowledge of the holds
in words, **there to be corrected by someone who knows the holds**:

| column | what it says |
|---|---|
| board, hold | 2016 ... mini2025, and the place on the board (A1 ... K18) |
| hold set, no. in set | the set the hold belongs to and its number in MoonBoard's setup list |
| arrow | the way the hold's arrow points on the wall: N, NE, E, SE, S, SW, W, NW (? = not known) |
| from the left | how the hold is held when you come to it from the left: **down pull**, **side pull**, **gaston** or **undercling** |
| from the right | the same coming from the right |
| harder from | what the real problems say about its two sides: **left 0.5** = half a grade harder when you come to it from the left, **right 0.3**, **neither** = the same from both sides, empty = they don't tell (the two columns before it decide) |
| two hands | **yes**, **tight** or **no**: can both hands be on it |
| how good | **easy** (a jug), **medium**, or **hard** (small or slippery) |
| arrow from | setup list, picture (matched by eye where MoonBoard has no list), unknown, or you (corrected in the spreadsheet) |
| note | anything you like |

How the two "from" columns follow from the arrow, when nobody has said otherwise. The arrow
points at the hold's best edge, and the hold is pulled the other way:

| arrow | from the left | from the right |
|---|---|---|
| N | down pull | down pull |
| NE, E | side pull | gaston |
| NW, W | gaston | side pull |
| S | undercling | undercling |
| SE | undercling | gaston |
| SW | gaston | undercling |

"Harder from" is measured, one board at a time, on the problems climbers logged (see **The
side a hold is taken from** under the AI setter): 158 holds have a harder side, 101 are the
same from both sides, the rest are not used often enough from both sides to tell. For 14 holds
the problems say the opposite of the arrow by a fifth of a grade or more (the note in their
row says so, and `python3 tools/hold_data.py` lists them when it fills the column in): worth a
look at the hold on the wall. Change the cell to what you find; like every cell, what the file
says wins. The app uses "harder from" for the grade and the two "from" columns for the words
of the beta.

"Two hands" starts from the hold's length and how real problems start on it; "how good" from
what the hold adds to the grades of the real problems it is in (a third of the holds each way;
the top row is a guess, since every problem ends there).

**To correct holds with their pictures beside them** (since 4.26):

1. `python3 tools/hold_sheet.py make <cache-dir>` writes `hold_labels.xlsx`: a tab for each board, a row
   for each hold with its picture the way it sits on the wall, and lists to choose the words from.
2. Open it in Google Sheets, Excel or LibreOffice and change the columns with a blue heading. When you
   change an arrow, the two "from" words follow by themselves. Filter as you like, but don't sort: in Google
   Sheets the pictures may stay behind.
3. Save it as .xlsx (Google Sheets: File, Download) and run `python3 tools/hold_sheet.py back <file.xlsx>`.
   It lists every change and writes `hold_labels.tsv`; with `--look` it only lists them.

**To correct one hold by hand:** open the file in a text editor or on GitHub, change the words in its
row, and save it as it was (tab-separated text). An empty
"from" cell is filled in from the arrow, so after changing an arrow either correct the two
cells beside it or empty them. Then `python3 tools/hold_data.py` writes the app's
`assets/holds.tsv` from it: what the file says wins over what was worked out. It prints how
many cells differ and any word it did not understand. The next build of the app uses them:
the solver holds each hold the way its row says, the setter matches only where the row allows,
and "how good" counts in the grade.

### The endless route
**∞ Climb** (in the row with **+ New** and **AI problem**; Set up shows and hides it together
with the AI setter) is a route that goes on, for training on the board on screen:

1. Two hand holds light up. You have 20 seconds to get on (**Go now** skips the wait).
2. They flash, and the next two holds light. From then on a new hold lights every few seconds
   and an old one goes out.
3. It climbs to the top, goes across the top row until one hand is at the side that is furthest
   away, comes down on the biggest holds with small moves (our own jugs, if they are turned on)
   until your hands are on rows 4 to 6, and sets off up again on other holds. A third of the ways up go
   straight up, a third on a diagonal, and a third some of each; one way down in three is
   straight down, the others go part of the way on a diagonal.

With a coach chosen on the start screen, the coach climbs the route on the picture, moving to
every new hold as it lights (since 4.22; see **Coaches** above).

**The last six holds stay lit** (since 4.14; four before). The holds in use are lit, and behind
them the ones you left last, six in all:

- A way up starts with only its own holds: they all stay lit until there are six, and from then
  on the oldest goes out as a new one lights.
- Across the top and on the way down it stays at six: every new hold puts the oldest out.
- At the bottom the trail runs out and the foot holds go out one by one, so for a moment only
  the two hand holds are lit, and the next way up builds up from there.
- A hold that has gone out does not come on again, and a hold that is still lit is never picked
  as the new one.

**Feet** has two settings:

- **Hands and feet:** of the six, four are in use: two for the hands and two for the feet. The
  app's board says what each is for: **L** and **R** for the hands, **ft** for the feet, and no
  letter for a hold left behind. The lights on the wall are the same for all of them.
  - Going up the hands lead: the new hold is a hand hold, the hold that hand lets go of becomes
    one for the feet, and the lowest foot hold goes out. When a move goes so far to the side
    that no foot hold would be under you, a foot hold under the new place lights first and the
    hand moves on the next step. How far is too far grows with the grade: about 1.3 holds to
    the side on the easiest step, a third of a hold more for each grade.
  - Across the top the hands are on the top row and the feet get holds of their own well
    below (since 4.18): once both hands are on the top row two low foot holds light, about six
    rows under it (five to eight and a half), then lead hand, other hand, a foot hold further
    along, and again. A hand goes on **four columns** at a time (since 4.25; two before), so the
    hands are side by side, then five columns (1 m) apart, and side by side again. It is less
    where they start further apart, at a gap in the top row and at the far side. That is about 3
    hand holds from one side to the other on a single board, where it was 5, and 7 on the mixed
    wall, where it was 13. Where the feet would be left behind, a foot hold lights between the
    two hand moves as well, and one under you when you get to the far side.
  - Going down the feet lead: the new hold is a foot hold under your feet, your higher hand
    comes down onto the hold your upper foot was on (the other hand, if that would cross your
    arms), and the hold that hand was on goes out. Off the top row one foot and one hand step
    down first, to get the hands and feet close enough.
  - **Your hands never go below row 4** (since 4.18; before, they came down onto the lowest
    foot holds, which is too low to hang from). The feet go on down to rows 1 to 3. With the
    hands on rows 4 to 6 your feet go on to the kicker, which has holds but no lights: the
    foot holds go out one at a time, the lowest first, until only the two hand holds are lit.
    The next hold is the first one up.
  - The kicker is drawn under the board while the route runs, with its holds where MoonBoard's
    template puts them, and **ft** on the two your feet go to whenever no hold is lit for them
    (at the start and at the bottom of every way down). On the mixed wall it shows both sets of
    foot holds on each board: those under the holds on the grid, and those of the offset set, half
    a hold to its side and half a hold lower (since 4.26). The coach uses both.
- **Any feet:** only hand holds are lit, the last six, and the hands lead all the way. The way
  down ends when both hands are on rows 4 to 6.

Choose the **pace** (a new hold every 3 to 20 seconds, 5 to begin with; **Slower** and **Faster**
change it while you climb), **how long** (5, 10, 15, 20 or 30 minutes, or no limit; the clock
runs only while you climb), the **reach**, and the **grade**. The grades start three steps under
the AI setter's easiest and stop at 6C: at 40° "Jugs only", 5+, 6A, then 6A+ to 6C; at 25°
"Jugs only", 4+, 5, then 5+ to 6C. "Jugs only" uses our own jugs in the empty spots; it takes a
jug that is further away before any MoonBoard hold, and a MoonBoard hold only where no jug is
in reach (on a board with no empty spots, the best holds there are). The grade is that of each
way up, graded the way the AI setter grades a problem; across the top and down it always takes
the best holds. **Pause** stops the clock, **✕** or **Lights off** ends it.

### An endless climb of your own
**∞ Climb → Your own…** is for routes you set yourself, hold by hold.
- **+ Set one of your own:** tap the holds in the order you climb them. Each gets its number
  (1, 2, 3, …), and a hold can come more than once (it then shows both numbers, like 3·7).
  The board shows **ten moves at a time**, the newest ten while you add holds; from the eleventh
  hold on a **slider** under the bar picks which ten you see, from hold 1 at the left to the
  newest at the right. A tap always adds at the end. **Undo** takes the last hold off, **Jugs**
  shows or hides our own jugs.
- **Save…** asks for a name, the **time for each move** (3 to 20 seconds), how many holds are
  **lit at a time** (3 to 6) and whether it **loops** back to hold 1 at the end. **Save and climb**
  starts it straight away.
- **Climbing it** is like the endless route: holds 1 and 2 light, 20 seconds to get on, they
  flash, and then a new hold lights every so many seconds while the oldest goes out. The app
  shows each lit hold's number. **Slower**, **Faster** and **Pause** work as usual. Without the
  loop it ends a move after the last hold.
- Tap a saved one to **climb**, **change** or **delete** it. They are kept on the device, per
  board, through updates of the app; one you haven't saved yet is kept too and offered again.

### Messages
**💬 Message**: type some words (or tap a ready-made one), choose the colour and speed, and tap
**Send**. The board shows one letter at a time; the app shows the same letters. On the mixed wall,
with two boards next to each other, it is two letters at a time, one on each board: "SEND IT" is
**SE**, **ND**, nothing for the space, **IT**. The last letter of a word with an odd number of
letters is on the left board by itself. With only one of the two boards connected, that one writes
the whole message, a letter at a time. It can repeat until you tap **Stop the message**. Letters,
digits, common punctuation and ♥ (type `<3`).

### Colours on the wall
A standard board shows the usual MoonBoard colours: green start, blue hand, red finish.

On our home wall each LED sits between two holds, so the colour says which hold it means:
- **Blue:** the hold **above** the LED (2024 on A, 2017 on B; circles in the app).
- **Green:** the hold **beside** the LED (2016 to the left on A, 2019 to the right on B; squares
  in the app).
- **Red** on the mixed wall is one of two things, by problem. In a problem with no holds for the
  feet: **both holds of that light** are in the problem, the one above and the one beside. In a
  problem with foot holds: a hold for the **feet only**, no hands (only a hold above its LED can
  be one: 2024 on A, 2017 on B), and then no light is shared. The line under the board says
  which. See [Your own problems](#your-own-problems) for the pill that chooses.
- **Red** on a single board whose holds are above their lights (2024, 2017): feet only, with
  an **F** in the app.
- On the wall both boards show plain blue or green, all at the same brightness. Which hold is
  the start, a hand or the finish is in the app's picture (light / full / dark shades).
- **⋮ → Standard colours** gives green / blue / red on a single home board, and on a wall of
  two boards with nothing beside the lights. It starts **on** for a wall with no set beside
  its lights and **off** for a staggered wall like ours; changing the wall in **Set up → My
  wall** from one kind to the other puts it back to that start.
- A problem with holds for the **feet only** is lit in blue and red whatever this is set to.

On another board, **⋮ → Also light the LED above each hold** does what the official app's setting
of that name does.

### Tools for the open problem
Under the problem's name is a row of small buttons (hide any of them under Set up):
- **⏱ Rest:** a rest timer on the wall, for climber 1 (green, left side) or climber 2 (blue, right
  side). It is one column of lights at the edge of the wall, in a column the problem leaves free
  where there is one, and runs down from the top, one light at a time. When the last light goes
  out, climb. With both timers running each has its own edge. "On the wall" makes it wider if
  you want: three columns, or a whole side of the wall (a hold of the problem under a wide timer
  shows again once the timer has passed). Up to 4.14 a timer took a whole side with the Pi.
- **🖐 Beta:** writes the hand sequence on the holds (the number is the order, L or R the hand).
  ◀ ▶ step through it, and each step lights just the holds your hands are on.
  With a coach chosen on the start screen, the coach climbs the sequence on the board.
  The same button is in the editor (since 4.15), so **a problem the AI has just set shows its
  beta before it is saved**: the sequence the setter had in mind. A beta you write there stays
  with the problem when you save it, and from then on yours is the one shown, never the app's.
  **Edit** lets you write your own in its place: tap the holds in the order your hands take them.
  The hands take turns; **L↔R** gives the last step to the other hand, tapping a hold twice in a
  row brings the second hand onto it, and **More** adds a short note (a heel hook, a drop knee),
  starts over, or deletes yours so the app's comes back. **Save** keeps it on the device, for that
  problem at both angles. It stays through updates of the app; uninstalling the app removes it.
- **▶ Video:** record a video of the problem or pick one from the phone. It is kept on the device
  and on the backup computer, where the other phones find it. Tap to pause, ½ speed to see a move.
  A video belongs to its problem by the problem's own key (its holds), which is in the file's
  name, so it is found again at either angle and on another device. The files are in the app's
  own folder on the device (`Android/data/local.boardlights/files/videos/<board>/`): they stay
  through updates and go when the app is uninstalled.
  **＋ Add a link** keeps a link to somebody's video of the problem (Instagram, YouTube, anything
  that opens in a browser; a link you copied is filled in for you), and **Look for it on YouTube /
  on Instagram** searches there for the problem's name. Links are kept on the device.
- **+ Queue:** lines the problem up for the wall (see below).
- **+ List:** puts it on one of your lists.
- **✨ Like this** (**✨ Like** on a phone)**:** the AI makes a new problem much like it: as hard, a step harder or a step easier.

### Lists, circuits and sessions
**☰ Lists** keeps your own lists per board (Projects, Warm-ups ...). A list keeps its order.
**Climb it as a circuit** goes through it top to bottom: **Done, next ▶** lights the next problem
and starts the rest timer beside it. **✨ Build a session** asks how long and how hard, and makes
a list that warms up, works at your top grade and cools down, picking problems you haven't sent;
where the board has too few it has the AI set new ones.

### The queue and what's lit now
**👥 Queue** shows what was lit on the wall last and by whom, and the problems people have lined
up. Anyone at the wall adds to it with **+ Queue** on their own phone; **Light it** opens and
lights the next one (switching board if needed). It is kept by the backup computer, so it works
where that is reachable, and its buttons are hidden until the app has found one.

### Find by hold
**Filters → Find by hold…**, then tap one or more holds: the list shows only the problems that
use all of them.

### Missing holds and our own jugs
- **Set up → Missing or broken holds:** tap a hold that is lost or spinning. It gets a cross,
  problems that need it are hidden and the AI leaves it out. Tap again when it's back.
- **Our own jugs:** for a wall with a jug of your own wherever the MoonBoard has no hold. With
  them on, every such spot gets a dot on the board's picture (all the same size and colour) and
  can be tapped like any hold. They are switched on and off in three places, all the same
  setting: **+ New → Jugs on / Jugs off** beside the help line, **AI problem → Use our own jugs
  in the empty spots**, and the same box in **∞ Climb**.
  - **Your own problems:** set one from jugs only, or from jugs and MoonBoard holds together.
    The jug's light is the one of its spot. A saved problem keeps its jugs whether they are
    showing or not.
  - **The AI** may use those spots (it says which), and the endless route uses them at every
    grade; "Jugs only" uses nothing else. See [The AI setter](#the-ai-setter) for the easier
    grade the jugs make possible.
- **AI problem → Work on:** gastons, underclings, side pulls, long moves, small holds or crossing
  moves. The AI picks the problem with the most of that.

### A wall like ours, built differently
**Set up → My wall: boards and layers of holds…** describes a wall whose lights each serve two
holds, like ours, but put together another way. Ours stays the one the app starts with, and
**Back to our wall** returns to it.
- **One board or two** next to each other.
- For each board: the hold set **on the grid** (above its lights), and a **second layer** that
  sits half a hole to the **left or right** of the lights: nothing, another MoonBoard set, or
  **holds of our own** (jugs). For holds of your own, **Mark where our own holds are** opens the
  board to tap each spot.
- Each board's **LED box**: MoonBoard's own, or a Raspberry Pi.
- A tick for a jug of your own in the grid spots that have no MoonBoard hold.

Your own problems, the endless route and the lights work on any such wall. The AI sets across
both boards only on our own layout; on another wall it sets on one board at a time and leaves a
layer of holds of your own out. A problem keeps its holds if the layout changes.

### Games
**🎮 Games** has three groups: on your own, together, and lights (messages and party lights). A
game keeps a line in the bar under the buttons while it runs, with its own buttons and **✕** to
end it. Nothing a game shows is saved unless you press its **Save**.

#### On your own
**Lights out:** the open problem shows for 5 to 30 seconds (10 to begin with), then the wall and
the board on screen go dark with a beep, and you climb it from memory. **Peek** shows it for three
seconds, **Again** starts over, **Next** takes another problem from the list. Any problem you open
while the game is on is played the same way.

**On the minute:** a new problem lights up every 1 to 5 minutes for 5 to 20 rounds: climb it and
rest for what is left of the time. The problems come from the list as it is filtered, within the
grades you choose, or the AI sets them (5+ to 7A; the next one is made while you climb). A beep
counts the last three seconds. **Sent?** marks the round, **Skip** goes on, **Pause** holds the
clock, and at the end you get the list of what you climbed.

**Mystery grade:** a problem lights up as "Mystery problem 1" with its grade hidden (from the list,
or a new AI problem). Climb it, press **Guess** and pick a grade: the app shows the real one and
keeps count of how often you were right or one off.

**Handicap dice:** **Roll** gives the open problem a rule. Twelve are just said (no matching, slow
motion, silent feet, feet follow hands, down again and so on); "One hold out" takes a hold between
start and finish off the wall; "Mirror image" lights the problem flipped left to right; "Lights
out" turns the wall dark after ten seconds. **Next problem** throws for another one.

**Twins and mirrors:** every way the open problem can be put on the other holds of the wall as you
have set it up, each one to look at, **Light** or **Save** (also by holding a finger on a problem):

- the **mirror** of the problem on its own board;
- the **twin** on each other hold set: the same grid positions on the other board, and on the sets
  beside the lights, half a hold down and to the side;
- the **mirror twin** on each of those, and the **whole-wall mirror**: flipped about the line
  between the two boards, so a 2024 problem lands on 2017 and a 2016 problem on 2019;
- for a problem of the mixed wall that uses several sets, the whole thing mirrored or moved (for
  example "Mirror of the whole wall", "Moved half a hold down and left").

The positions come from the wall's layout (**Set up → My wall**), so a wall built differently gets
its own versions; a board in a gym has just its mirror. A version is offered only if every hold
lands on a hold that is on the wall (one of our own jugs counts while the jugs are on); the others
are listed with the reason. Each version shows what grade it looks like (the same guess as the
editor's **Guess**), since a twin is another climb on other holds. On a single board, a twin on
another board switches to that board. **Save** keeps it as a problem of yours named after what it
is ("Klingon Easy (twin 2017)"), with its copy for the other angle like any saved problem.

#### Together
**Duel with handicap:** two to six climbers, each with their own grade. Every round each one gets
a problem at their grade (set by the AI, or taken from the list) and the result is tapped in:
**Flash** 3 points, **2nd go** 2, **3rd go** 1, **No send** 0. **Scores** shows the table, **Undo**
takes the last result back, and after the last round (3, 5, 7 or 10) the app names the winner.

**H-O-R-S-E:** one climber sets a problem (any problem that is open, made in the editor, set by
the AI, or tapped together with **Tap holds**) and climbs it first. Then the others try it in turn,
and whoever can't repeat it takes a letter. If the setter falls on their own problem nobody takes
one. Then the next climber sets. Whoever has the whole word (HORSE, SEND, MOON, PIG or GO) is out;
the last one in wins. **Undo** takes back the last thing tapped.

**Endurance duel:** on the mixed wall, two endless routes at once, one on each board, each climber
at their own grade. Both get two holds to get on, then a new hold lights for both at the same
moment: every 4 to 10 seconds to begin with, a tenth sooner every half minute, down to one every
two seconds. **… fell** ends it and says how long the other one lasted.

**Pointer:** whoever holds the screen taps a hold and it lights; the last one to five holds stay
lit (the newest in the start colour, numbered on screen), so the climber is led move by move. Tap
a lit hold to take it off again. **Save** opens the whole way as an endless climb of your own, to
name and keep.

**Simon:** the add-on game from memory. The wall lights only the newest hold (the two start holds
at first), the screen shows every hold with its number for whoever is judging, and **Show** lights
the whole climb for five seconds.

**Add-on:** climbers take turns; each climbs everything so far, then taps one new hold.
A fall is a strike, three strikes is out. The wall shows the problem as it grows, and **Save**
puts it in the editor.

**🎮 Games → Eliminate:** the AI sets a climb with plenty of holds (10 to begin with; 5 to 14,
and you choose how hard it starts and the angle). Everyone climbs it, then **Take one off**: one
hold goes, and the wall shows what is left. The first start hold and the finish never go. The
hold that goes is the one whose loss leaves the others most evenly spread, so the climb thins
out all the way up instead of losing a whole stretch, and the last hold standing between start
and finish is the one nearest the middle. It ends at three holds. **Put one back** goes a round
back, and the bar says what grade each round looks like where the app can tell.

### Light test
**Set up → Light test** lights one column after the other, or every light at once, in green, blue
or red, to find a dead LED. It is sent like a problem, so it works with the MoonBoard's own LED
box and with the Pi. Before every light at once goes to MoonBoard's own box the app asks first:
that is a lot of light for a box and power supply made to show one problem.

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

### Sharing climbs with someone next to you
**⋮ → Share climbs with someone nearby…** passes the problems you set to another device with
this app, without a backup computer.
- **Over Wi-Fi** (both on the same network, or one on the other's hotspot): one taps **Send**,
  chooses what to send (the board on screen or all boards) and leaves the window open; the other
  taps **Get** and sees the sender's name in a list by itself. The receiver sees how many climbs
  there are per board before taking them. Tick **Their videos too** to fetch the beta videos of
  those climbs as well; video links always come along.
- **As a file:** **Send as a file** opens Android's share sheet, so the file can go by Nearby
  Share / Quick Share, Bluetooth, e-mail or a chat. The other one opens it with **Open a file
  someone sent me**. Videos don't go in the file.
- Climbs you already have are left as they are. Mixed-wall climbs are only taken when both walls
  have the same layout.

### Sharing a board with other phones
An official LED box takes one phone at a time, so the app lets go of it a few seconds after each
problem lights and reconnects for the next one. Turn that off with **⋮ → Share Moonboard A with
other phones** (at home) or **Let other phones use the board too** (elsewhere) to stay connected.
Moonboard B (the Pi) takes several phones at once.

## In a browser: iPhone, any phone, any computer

`web/` is a version of Board Lights that runs in a browser. It is for trying the app, for an
iPhone, and for a computer. It is a smaller app than the Android one.

<img src="docs/web-phone.jpg" width="230" alt="The browser version on a phone: a problem on its board"> <img src="docs/web-desktop.jpg" width="560" alt="The browser version on a wide screen: the list beside the board">

**What it has**

- The problems of every MoonBoard: 2016, Masters 2017 and 2019, 2024, the two Minis and 2010.
  They are the Android app's own lists (`assets/`), read by the page as they are.
- Search by name or setter; filters for grade, benchmarks, favourites, your own, sends, repeats and
  the hold sets on the wall; six ways to sort; 40° or 25° where a board has both.
- The problem on a picture of its board. On a phone the list is one screen and the problem the
  next (swipe sideways for the next problem); on a wide screen the list is beside the board (the
  arrow keys step through it, `L` lights, `F` marks a favourite).
- Favourites and a log of your sends.
- Problems of your own: tap the holds, name it, grade it.
- A backup file (Menu) to carry favourites, sends and your problems to another device.
- It keeps itself and every board you have opened on the device, so it starts without a
  connection.
- The lights, where the browser has Bluetooth or the desktop program runs (below): green start,
  blue hold, red finish, as in MoonBoard's own app.

**What only the Android app has:** the home wall of two boards with holds beside the lights and
its colours, the AI setter, the endless climb, the games and rest timers, beta and videos,
sharing with climbers nearby, the music and the coaches. Favourites, sends and problems made in
the browser version are its own: they are not shared with the Android app.

**Getting it on a phone.** The page has to come from a web server (over `https`, or from the
same computer). It is plain files, so any server does. GitHub Pages is the easy one: with Pages
on for a copy of this repository (Settings → Pages → Deploy from a branch → `main`, `/ (root)`)
the app is at `https://<GitHub name>.github.io/<repository>/web/`.

- **iPhone or iPad:** open the address in Safari, tap the Share button, then **Add to Home
  Screen**. It then opens full screen like an app. It takes iOS 16.4 or newer (the page unpacks
  the problem lists itself). There are **no lights on an iPhone**: Safari has no Bluetooth for web
  pages, and Chrome, Firefox and Edge on an iPhone are Safari underneath. (The free Bluefy
  browser adds Bluetooth for web pages; we have not tried this app in it.)
- **Android:** open it in Chrome and choose **Install as an app** on the start screen (or Add to
  Home screen in Chrome's menu). Chrome has Bluetooth: the lights work.
- A real iPhone app would need a Mac and Apple signing (free for 7 days at a time, or $99 a
  year). Boardsesh has a free iPhone app that lights MoonBoards.

**The lights from a browser.** *Connect* under the board (or Menu → Bluetooth and lights) opens
the browser's list of Bluetooth devices; pick the LED box. With *Light each problem as I open it*
on, every problem you open goes to the wall.

| Browser | Bluetooth for the page |
|---|---|
| Chrome, Edge on Windows, macOS, Android, ChromeOS | yes |
| Chrome on Linux | only with a switch: `chrome://flags` → *Experimental Web Platform features*, then restart it. Checked with Chrome 158: without the switch the page finds no Bluetooth, with it it does. The desktop program below needs no switch |
| Safari, Firefox, every browser on an iPhone | no |

What was checked: the page's message for the lights was compared with the Android app's own
code for all 294,141 problems of the seven boards, and is the same for every one. The app was
run in a browser at phone and desktop sizes, and without a connection. It has **not** been on a
real iPhone yet, and the browser's own Bluetooth has not lit a wall yet.

## On a desktop computer, with Bluetooth (Linux, Windows)

`desktop/board_lights_desktop.py` runs the browser version on a computer: it serves `web/` and
`assets/` to that computer only, opens the app in a window of its own, and does the Bluetooth.
It needs Python 3 and nothing else.

```bash
python3 desktop/board_lights_desktop.py
```

On Linux `desktop/board-lights.sh` does the same; on Windows double-click
`desktop\board-lights.bat` (Python 3 from python.org or the Microsoft Store).

| System | Who does the Bluetooth | Tried |
|---|---|---|
| Linux | the program, through BlueZ (the system's Bluetooth service). It uses `python3-gi`, which Ubuntu, Debian and Fedora desktops come with | started, found the adapter, refused to look while the adapter was off; **not yet lit a wall** |
| Windows | Edge or Chrome, in the window the program opens (they have Bluetooth for a page from the same computer) | **not run on Windows by us** |
| Anywhere with the `bleak` package (`pip install bleak`) | the program, through bleak | **written, not run** |

- In the app, *Connect* → **Look for LED boxes** lists the boxes that answer (about 6 seconds);
  pick one. If this computer's Bluetooth is off it says so.
- `--bluetooth browser` leaves the Bluetooth to the browser; `--open tab` opens a browser tab
  instead of a window, `--open none` opens nothing; `--port` picks another port. The browser keeps
  favourites, sends and your problems for the address **with its port**: keep to one port.
- It listens on `127.0.0.1` only, so nothing else on the network reaches it. It hands out the
  files of `web/` and `assets/` and nothing else. A Bluetooth command is taken only from the page
  it served itself (a web page elsewhere cannot send one through your browser), and only plain
  text of the kind the LED boxes read.
- `Ctrl+C` stops it and lets go of the LED box.

## Backup server

`tools/backup_server.py` is a small Python 3 program (no extra packages) for a computer at home
that is always on.

```bash
python3 tools/backup_server.py --data ~/boardlights-backup
```

- It listens on port 8765. The app finds it on the home network by itself.
- It also keeps the **queue** and what's lit, your **lists**, and the **videos**. Videos and the
  queue go in a second folder, `<data>-media` (or `--media <folder>`), so they stay out of the
  online copy: videos are large.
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
- the Android SDK at `~/Android/Sdk` (or `$ANDROID_HOME`), with build-tools 36.0.0 and the
  android-36 platform;
- a JDK 21 at `~/Android/jdk-21*`;
- for the Google Play file only: [bundletool](https://github.com/google/bundletool) 1.18.1 and the
  libraries it needs, as .jar files in `~/Android/bundletool/lib`.

```bash
./build.sh
```

Each run makes two files from the same code (since 4.26):
- **`BoardLights.apk`**, the one to install by hand (Android 10 and newer);
- **`BoardLights.aab`**, the same app in the form Google Play takes. What to paste and tick there is in [`play/GOOGLE-PLAY.md`](play/GOOGLE-PLAY.md); the
  privacy policy is [`PRIVACY.md`](PRIVACY.md).

Both are signed with `~/.android/boardlights.keystore`. If that key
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
| `assets/wood.webp`, `assets/wood_logo.webp` | The plywood the boards are drawn on, and the Real World Climbing logo painted on it. Made by `tools/build_wood.py`: the wood is computed, not a photo; the logo is cut out of `art/rwc-logo-original.jpg` |
| `assets/holds_<board>_<set>.webp` | A see-through picture of each hold set, stacked in the app to draw any other board or combination of hold sets |
| `assets/setter_<board>_<angle>.bin`, `setter_mix_<angle>.bin` | The AI setter's trained networks |
| `hold_labels.tsv` | Every hold in words, to read and to correct: arrow, how it is held from the left and from the right, two hands or not, easy / medium / hard (see [The hold labels](#the-hold-labels)) |
| `assets/holds.tsv` | The same for the app, in numbers: every hold's arrow, its usual grade at 40° and 25°, its room for two hands, how hard it is to hold, how it is held from each side, and how many problems start on it (the AI's start holds on the mixed wall). Made by `tools/hold_data.py` |
| `tools/build_assets.py`, `tools/sharp.py` | Makes the problem lists, hold sets and hold pictures from the Boardsesh data. The pictures there have about 50 pixels a hold, and no sharper ones exist (the MoonBoard app shows the same ones, enlarged): `sharp.py` enlarges them once, to 96, without blurring them |
| `tools/icon.py`, `res/`, `play/` | The icons of the app and of the browser version, and Google Play's pictures, from the logo; and the texts and answers for Google Play |
| `tools/hold_sheet.py` | The hold list as a spreadsheet with a picture of every hold, and back |
| `tools/train_setter.py` | Trains the AI setter's networks (PyTorch) on the benchmarks and the problems climbed by more than 100 people, 5+ to 7A |
| `tools/hold_arrows.tsv`, `tools/hold_data.py` | The holds' arrows and where each came from; makes `assets/holds.tsv`, adds missing rows to `hold_labels.tsv` and lets what that file says win |
| `tools/fit_extras.py` | Asks the real problems what a cross, two gastons at once and a tight match are worth (very little: those weights are set by feel) |
| `tools/DumpSeq.java`, `tools/fit_window.py`, `tools/hold_sides.tsv` | Every real problem as the sequence of holds the hands take; the fits over it, one hold set at a time (each hold and the side it is come to from, and the sliding-window networks); and what came out: every hold's uses from each side and how much harder it is from the right than from the left |
| `tools/hold_sizes.py`, `tools/hold_sizes.tsv` | Every hold's size, measured in the hold pictures (for "room for two hands") |
| `tools/DumpMoves.java`, `tools/fit_grade.py` | Fit the grade estimate in `Moves` to the real problems |
| `tools/fit_grade_net.py`, `assets/gradenet.txt` | The small network behind **Guess** up to 4.16, still what a problem with our own jugs gets: fitted on the same problems, and compared with the straight-line fit on problems left out of both |
| `tools/fit_window_nets.py`, `assets/windownets.txt`, `src/local/boardlights/WindowNet.java`, `tools/WinCheck.java` | The networks behind **Guess** since 4.17 (a board's own, and one for all four boards for the mixed wall): fitting them and testing how far the second can be trusted, the numbers the app reads, the Java that works them out, and the check of that Java against the PC |
| `src/local/boardlights/Kicker.java` | Where the kicker's foot holds are, from MoonBoard's template guides |
| `src/local/boardlights/Nearby.java`, `ShareProvider.java` | Sharing climbs between two devices: the text that is sent, the little server and its finder on the Wi-Fi, and the file for the share sheet |
| `src/local/boardlights/Eliminate.java` | The eliminate game's order: which hold goes next so the rest stay evenly spread |
| `src/local/boardlights/Games.java` | The rules of the other games that need no screen: a problem's twins and mirrors on the wall as it is built, the handicap dice, the duel's points, H-O-R-S-E's turns and letters, the endurance duel's pace |
| `src/local/boardlights/Route.java` | An endless climb set by hand, as it is kept |
| `src/local/boardlights/Videos.java` | The start screen's row of the channel's latest videos |
| `src/local/boardlights/Welcome.java`, `assets/home.jpg` | The start screen and its picture (the Real World Climbing channel's banner) |
| `src/local/boardlights/Latest.java` | Whether a newer version is out: asks GitHub for the latest release's version, at most once in 20 hours, while the switch in Set up is on |
| `src/local/boardlights/Tour.java` | The one-minute tutorial: a veil, a card and a pointer that taps for you |
| `src/local/boardlights/Guide.java`, `Dlg.java` | The walkthrough: the card and the ring over the real screen, and the dialogs' builder, which knows which dialogs are open and writes the step into them. The steps themselves are in `MainActivity` (`guideSteps`) |
| `src/local/boardlights/Synth.java`, `Songs.java`, `Music.java` | The music: the synthesizer (plain Java, so a computer can render every track to a file and measure it), the first 24 tracks as scores, and the player |
| `src/local/boardlights/Albums.java` | The sixteen other albums: each track as a line (name, tempo, key, scale, chords), and the rules of each kind of music that turn a line into drums, bass, broken chords and tunes |
| `src/local/boardlights/Coach.java` | The twelve coaches: sizes and looks, what they say and when, the figure standing and on the wall (two-bone arms and legs, the body placed where it hangs best from its hands and feet), and how a beta's hand moves become stances with feet. Plain Java, so a computer can draw every coach and check climbs |
| `src/local/boardlights/CoachLayer.java` | The coach over the screen: finds a free place, walks, cheers, stretches, goes through the open problem's hand moves, climbs the side of the board, is carried by a finger (touch and hold), draws the speech bubble; and the pen that draws a coach on a canvas |
| `web/index.html`, `app.css`, `app.js` | The browser version: the start screen, the list (only the rows in view exist), a problem on its board, setting your own, the dialogs |
| `web/core.js` | The browser version's boards, problem files, filters and the message for the lights. No page code, so it also runs under Node for a check against the Android app |
| `web/ble.js` | The browser version's link to an LED box: the browser's own Bluetooth, or the desktop program |
| `web/sw.js`, `web/manifest.webmanifest`, icons | Keep the browser version on the device (it starts without a connection) and let it be put on a home screen |
| `desktop/board_lights_desktop.py` | The desktop program: serves the browser version to this computer only and does the Bluetooth for it (BlueZ on Linux, or the bleak package); `board-lights.sh` and `board-lights.bat` start it |
| `src/local/boardlights/Cheer.java` | The hooray for a send, synthesized, in two kinds: people clapping with a few whistles, or a chime with clapping under it. No voices |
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
saves the problem in the editor first; `--ei show N` picks the Show filter. `--es do guide` runs
the walkthrough with a stand-in doing each step in the user's place (`--ei part N` starts at a
part, `--ei stop N` stops at step N for the picture) and writes to the log what each step came to;
`--ez skip true` goes through it with Skip alone and logs every step whose screen isn't the one up.
`--ez menu true` taps **☰ Menu** after any of the `do` steps and logs where that led.
No music and no hooray play in these tests; `--es do music --ei album N --ei track N` measures,
through a muted player, how fast the device makes a track (a 2017 tablet with a Snapdragon 425
makes the first album's 19 to 39 times as fast as they play, the others' 12 to 21 times). The picture
`--ei coach N` puts coach N on the screen for the picture, standing still, with `--es say WORDS`
in its bubble; with `--es do tool:beta --ei step K` it is on the wall at move K, and with
`--es do endless:1:3:5 --ei wait 42000` on an endless route some holds in (the log says how
long each stance took). `--es do hometour --ei step K` shows the short Tutorial on the start
screen at step K, and with `--ez skip true` the Tutorial goes through by itself and the log says
on which screen each step was. `--es coachact cheer|stretch|shake|carried|walk|mime|side|put` with
`--ef coachphase X` shows one thing the coach does, part of the way through it (`mime` needs a
problem up: `--es do tool:none`); `--es newer 4.99` shows the note about a newer version and
`--ez order true` the music's button as In order. The picture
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
- **Moonboard B (the Pi)** also knows `U/V/W` (start / hand / finish in blue) and `X/Y/Z`
  (the same in green); it lights all of them at the same brightness. It takes bigger pieces once the link allows them.
- **Messages** are ordinary lit LEDs: each letter is a 5 by 7 pattern of dots, one LED per dot,
  spread over the board. On the mixed wall each board gets its own letter of the two.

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
| `release-1.9` | 4.4 (code 32) | A new AI setter. It learned only from benchmark problems of 5+ to 7A, with its own small network for each board at 40° and at 25° and for our mixed wall. It knows which way 765 holds face, works out the hand sequence and labels every hold as a down pull, side pull, gaston or undercling, and lists the moves above the board. Problems are easier for their grade (it aims lower than the grade asked for, with shorter moves: about 74 cm for 6B+ at reach 6, it was 100), with a slider for how hard they should be for the grade. Foot holds go where the body would have nothing under it. About ten times faster. Grade guess for the mixed wall too. A Galaxy Fold opened up has the list on its own screen with a List button, and a tablet held upright has a List button that gives the list the whole screen |
| `release-1.10` | 4.5 (code 33) | AI setter: it also learned from the problems that more than 100 people have climbed, not only the benchmarks. A gaston with no hold under it for a foot counts half a grade harder; up to 6B the setter puts a foot hold under it, from 6B+ on it leaves it bare. It knows which holds have room for two hands (no start on one small hold, matches on small holds count) and which are hard to hold apart from their size. Problems are half a grade harder for their grade than in 4.4, a whole one with foot holds, and foot holds are off by default. Reach 6 varies a little (5, 7, now and then 8). On the mixed wall one problem in four uses both holds of one light, shown red. A ⚙ button next to Another changes the AI's settings without leaving the problem. The app opens on a start screen: Begin, a button to the Real World Climbing YouTube channel, and links to the two GitHub pages. Saving a problem saves it for both angles, the grade two steps apart, and the AI setter grades the same holds two steps harder at 40° than at 25° |
| `release-1.11` | 4.6 (code 34) | Start screen: four links to the original MoonBoard by Moon Climbing (its app on Google Play and on the App Store, moonboard.com for the community, moonclimbing.com for the shop) and a line saying this app is inspired by MoonBoard but not affiliated with it. A screen lying on its side gets its own layout: the picture on top, the buttons in a low strip under it |
| `release-1.12` | 4.7 (code 35) | Tools for climbing together. Start screen: Set up (the boards you have, the buttons you want), a tutorial with a pointer, the channel's latest videos, your own sound on Begin; ⌂ Home goes back to it. On the wall: rest timers for one or two climbers that run down the lights, the beta written on the holds and lit move by move, red for holds that are feet only, a light test. Together: a shared queue and what's lit now, videos of a problem, lists, circuits, a session builder, an add-on game. Find by hold, missing holds, and an AI setter that can use your own jugs, work on a weakness or make a variation. Upright screens show a full list and then the problem on its own screen with a big board |
| `release-1.13` | 4.8 (code 36) | For a MoonBoard with only its own LED box (a friend's board, another gym). A first-start question, and **Set up → Boards you have → Official boards only**, hide the home wall and everything that needs the Raspberry Pi: no search for "Moonboard B", one dot, the AI setter offers only the boards you have. The Queue buttons stay hidden until a backup computer has been found. "Every light at once" asks first on MoonBoard's own box; the rest timer there starts at three columns and keeps the box while it runs. The AI's own-jugs choice is kept apart for the home wall and other boards. |
| `release-1.14` | 4.9 (code 37) | Your own beta. With the beta showing, **Edit** lets you tap the holds in the order your hands take them (the hands take turns; L↔R, Undo, a second tap on a hold brings the other hand on), add a short note, and **Save** it on the device for that problem at both angles. It is shown in place of the app's from then on, stays through updates, and can be deleted again. An edit closed before saving is kept until the app closes. |
| `release-1.15` | 4.10 (code 38) | The endless route. **∞ Climb** lights two holds to get on, then a new hold every 3 to 20 seconds, for 5 to 30 minutes or with no limit: up the wall (straight, diagonal, or some of each), across the top row to the far side, down to the very bottom on the biggest holds, and up again another way. With hands and feet, four holds are lit and the app says which are for the hands and which for the feet (the feet lead on the way down and finish on the kicker); with any feet, the last three hand holds. Grades from "Jugs only" (our own jugs) to 6C. |
| `release-1.16` | 4.11 (code 39) | Every hold's direction on the 2016, 2017, 2019 and 2024 boards now comes from MoonBoard's hold setup lists: the whole 2024 board (sets D, E, F and the wooden sets) is known for the first time, 24 more holds of 2019, and nine directions that had been guessed from pictures are put right. The AI setter is trained again with them, so it sees side pulls, gastons and underclings on every hold of our wall |
| `release-1.17` | 4.12 (code 40) | **Our own jugs** show as dots that switch on and off, and your own problems can be jugs only or jugs with MoonBoard holds. The **AI setter** can mix the jugs in and then goes a step easier ("5" at 25°, 6A at 40°). **Set up → My wall** describes a wall built differently from ours: one or two boards, a second layer of a MoonBoard set or of your own holds, left or right of the lights. **Share climbs with someone nearby** over Wi-Fi (found by itself) or as a file, with their videos if wanted. **Links** to Instagram or YouTube videos on a problem. **Games → Eliminate:** an AI climb loses a hold every round, down to three. **∞ Climb → Your own:** set an endless climb hold by hold, numbered, with its own seconds per move. Mixed wall: **red** is both holds of a light again, or feet only by the pill in the editor, and the line under the board says which. **Feet-only holds on any board** (pill **Feet only** in the editor): red with an **F**, the hands then blue; MoonBoard's own app has no such hold. **Standard colours** (green, blue, red) start on for a wall with nothing beside its lights. The Minis and every board drawn from hold pictures get the **board's artwork**. The **kicker's foot holds** (from MoonBoard's template guides) are known to the AI setter and drawn under the board in the endless route. **Guess** uses a small network: within one grade 76 times in 100 at 40° (65 before) |
| `release-1.18` | 4.13 (code 41) | **Ten more games.** On your own: **Lights out** (the problem shows, then the wall and screen go dark), **On the minute** (a new problem every minute or two, from the list or the AI), **Mystery grade** (climb, then guess), **Handicap dice** (a rule thrown for the problem, among them one hold out and the mirror image), and **Twins and mirrors**: the open problem mirrored, on each other hold set of the wall, and flipped about the whole wall, every version to look at, light or save, with the grade it looks like. Together: **Duel with handicap** (each at their own grade, 3-2-1 points, a score table), **H-O-R-S-E**, **Endurance duel** (two endless climbs side by side, one per board, faster and faster), **Pointer** (tap holds and the lights lead the climber) and **Simon** (add-on from memory). The Games menu is in groups |
| `release-1.19` | 4.14 (code 42) | **AI setter: the foot-hold box is two boxes.** *Add foot holds where the hands have no feet below* adds holds to stand on that light like any other hold; a problem with them can still use both holds of one light. *Make them feet-only holds (red)* is the separate choice to light them red with an **F**, no hands. In 4.12 and 4.13 the one box did both. An AI problem opens in the editor with the red pill the way it was asked for. **∞ Climb: the last six holds stay lit** (four before; with any feet six hand holds, three before): a way up keeps all its holds until there are six, across the top and down the oldest goes out as a new one lights, and at the very bottom it still comes down to the two hand holds |
| `release-1.20` | 4.15 (code 43) | **Hold labels:** `hold_labels.tsv` lists all 1,022 holds with their arrow, how each is held coming from the left and from the right (down pull, side pull, gaston, undercling), whether two hands fit, and easy / medium / hard; it is there to be corrected, and the app is built from it. **AI setter:** up to 6B no more problems that hinge on a cross of the hands, two gastons at once, or a match on a hold too small for two hands; where a problem has one it is graded harder; fewer holds count as fine for a match. **Beta for AI problems:** the 🖐 Beta button is in the editor, so a problem the AI has just set shows its hand sequence before it is saved, and a beta you write there is kept and shown from then on. **‹ List** in the editor (was Cancel) goes straight back to the problems; modes started from the list go back to it. **Filters:** the angle is 40° or 25°, never both; your own problems show the copy for that angle. **Rest timer:** one column of lights at the edge of the wall (was a whole side with the Pi). |
| `release-1.21` | 4.16 (code 44) | **AI setter on the mixed wall:** problems across both boards are ten holds wide and that is where the awkward moves were (88 in 100 of the easy ones 4.14 set there, 6 in 100 on one board). A cross of the hands, two gastons at once, a match on a hold too small for two hands and a hold taken from its hard side now count against a mixed-wall problem at every grade: 4 to 6 in 100 still have one. **Each hold's harder side, measured:** fitted one hold set at a time on the logged problems, 158 holds have a clearly harder side (up to three quarters of a grade) and 101 are the same from both sides; the AI's grade uses the measurement where there is one, and `hold_labels.tsv` has it in a new column, **harder from**, to check and correct (14 holds measure the opposite of their arrow). The beta says "its hard side" on such a move. |
| `release-1.22` | 4.17 (code 45) | **Guess has new networks.** A single board has one of its own, fitted on that board's problems alone, in which every hold has its own numbers and a window of three holds slides along the climb. The mixed wall has one for all four boards: no hold has numbers of its own in it, each goes in as what its own set's labels and problems say of it (how it is held from the side the hand comes from, its measured harder side, its room, how hard it is). On problems left out the app is now 0.68 grades off at 40° (it was 0.70) and 1.01 at 25° (1.07). How far the mixed-wall one can be trusted was tested four ways, since nobody ever logged a grade on two boards: see [The grade guess](#the-grade-guess). **Filters:** changing a filter while a problem has the screen goes back to the list |
| `release-1.23` | 4.18 (code 46) | **∞ Climb:** across the top two low foot holds light first, about six rows under the top row, and a hand goes on two columns a move (91 to 100 in 100 of the moves on a full wall). On the way down the hands never go below row 4 and stop on rows 4 to 6; the feet go on to rows 1 to 3 and then to the kicker, and the foot holds go out one by one until only the two hand holds are lit. A lap with the feet shown is about 24 holds, down from 28. **AI setter on the mixed wall:** a problem starts anywhere along the wall, on a hold MoonBoard problems start on, rows 3 to 7; before, none started on the outer third of either board. A problem that starts on the outer half of a board may stay on that board; from the inner half it uses both. `assets/holds.tsv` has a column for how many problems start on each hold |
| `release-1.24` | 4.19 (code 47) | **AI setter:** a hand hold is never below the start holds, on any board. The setters had learned from MoonBoard's own problems to list a low hold for the feet among the hand holds: 156 of 2,200 problems in 4.18 had one (42 of 120 on the Mini 2020, 12 in 100 on the mixed wall); now none has. **More like this** adds none either |
| `release-1.25` | 4.20 (code 48) | **Walkthrough:** a long, optional tutorial in which you do every step yourself. A card on the real screen says what to tap, with a ring around it, and goes on when the app sees you did it; about 125 steps in 16 parts, from the start screen to the backup. Start it from the start screen or the ⋮ menu; it never starts by itself. **Music:** the start screen plays 24 techno tracks that the app's own synthesizer makes as they play (no sound files), with a mute button and a button for the next track. **Hooray** when you log a send (Set up turns it off). |
| `release-1.26` | 4.21 (code 49) | **Hooray reworked:** the first one sounded distorted. Now three kinds to pick by ear in Set up (voices in harmony, a crowd, a chime, or none), softer and no louder than the music. **Music in random order,** drawn afresh every time it starts. **Climb with music** on the start screen keeps the music playing in the app; the ⋮ menu then has Next track, Change album and Music off. **Sixteen more albums** of 24 tracks, each in another kind of electronic music and named after another side of climbing (synthwave, chiptune, phonk, trap, industrial, glitch, trip hop, dub, downtempo, lo-fi, vaporwave, ambient, and four dark, bass-heavy ones: darksynth, synth metal, dark ambient, epic soundtrack): **Change album** on the start screen; the one you choose is what plays from then on. **Sixteen more albums** of 24 tracks, each in another kind of electronic music and named after another side of climbing (synthwave, chiptune, phonk, trap, industrial, glitch, trip hop, dub, downtempo, lo-fi, vaporwave, ambient, and four dark, bass-heavy ones: darksynth, synth metal, dark ambient, epic soundtrack): **Change album** on the start screen; the album you choose is what plays from then on. **Climbing coaches:** twelve cartoon coaches, each drawn to its own height and build; yours stands where the screen has room, speaks in speech bubbles, cheers a send, and climbs a problem's beta on the wall with feet it works out from its own reach. **Browser version** (`web/`): the problems of every MoonBoard, search and filters, a problem on its board, favourites, sends, your own problems, a backup file; it can be put on an iPhone's home screen and starts without a connection; lights from Chrome or Edge. **Desktop program** (`desktop/`) for Linux and Windows: runs the browser version in its own window and does the Bluetooth |
| `release-1.27` | 4.22 (code 50) | **The coach climbs the endless climbs.** On an **∞ Climb** the coach is on the picture and moves to every new hold as it lights: hands on the hand holds, feet on the holds lit for the feet, or with any feet wherever its legs reach; on a climb of your own the two newest holds are its hands. **The Tutorial and the Walkthrough show what 4.21 added.** The Tutorial points out the music's buttons, the albums and the coach. In the Walkthrough you now tap Change album, Climb with music and Choose your climbing coach yourself, and its parts on sends, the beta, the endless route, the ⋮ menu and the end say what the coach and the music do there and mention the browser and desktop versions. |
| `release-1.28` | 4.23 (code 51) | **Coaches that move like climbers.** On the wall the coach is seen from behind, so an arm that crosses its body is now hidden by the body; elbows hang under the shoulder and an arm straightens on its hold; a hand keeps its hold while the other reaches and lets go last, with the arm still straight; on a really big move the feet cut loose and swing; with only one foothold in reach the other leg is held out for balance. Every coach stands exactly its height against the board. **More life on the ground:** it speaks every 10 to 60 seconds, cheers, stretches, shakes out, climbs up the side of the board and waves, and goes through the hand moves of the open problem. **Touch and hold** carries it to a place you choose; five minutes later it takes a trip up the board's side and comes back; a change of view sends it back to its own place. English lines for Hoseok Lee, and lines in their own language for Midtbø, Garnbret, Ondra, Schubert and Megos. **Music: Shuffle / In order**, a button after the track's name and **♪ Shuffle** in the ⋮ menu. **Hooray:** people clapping with a few whistles, no voices any more (they sounded creepy); a chime or none in Set up. **A note when a newer version is out**, on the start screen, from one small request to GitHub a day, with a switch in Set up. **Tutorials:** the Walkthrough has you tap Shuffle / In order and move the coach, and tells of the features it had left out (the editor's Feet only, Jugs on and Beta, Copy onto the mixed wall, the endless route's Go now, Slower and Faster, and more); the Tutorial names Sort, the menu behind a problem's name, the ⋮ menu, the Walkthrough and Help. |
| `release-1.29` | 4.24 (code 52) | **The coach's knees.** The legs bend as a climber's do on a steep wall, the knees close under the body; the hand goes first and the feet step up after it. A foot takes a hold only where the knee is in a natural place; for a high foothold the coach leans over to its other side, and where that doesn't do, the leg swings down smoothly and hangs straight (a flag). **☰ Menu** is now the button at the top left: from an AI problem, a game, the endless climb or a problem it goes back to all the tools, with the list of climbs under them; it asks first where something would be lost. **The wall is chosen on the start screen**, with the Wall button beside Begin, and the AI setter builds on the wall you are on. **Walkthrough:** it could go on with its steps while the start screen stayed up (after Skip, or Begin tapped early); now the app goes to the screen each step is about |
| `release-1.30` | 4.25 (code 53) | **The climbing coach is in front of everything:** on a beta and on an endless climb it covers the row numbers, legend and buttons it leans over, where before it went behind them. **No coach and no speech bubbles on the start screen;** the coach comes, and greets you, with **Begin**. **∞ Climb:** across the top a hand goes four columns a move, twice as far as before, so it takes about 3 hand holds instead of 5 on one board and 7 instead of 13 on the mixed wall |
| `release-1.31` | 4.26 (code 54) | **Plywood boards:** the boards are drawn on grainy plywood with the Real World Climbing logo on it, in the Android app and in the browser and desktop versions; MoonBoard's yellow boards with its logo are gone. **Sharper holds:** drawn anew from the best pictures there are, at 96 pixels a hold instead of 56, with crisp edges and their bolts, so they stay sharp when you zoom in. **Coaches** have a thin dark edge, which shows their arms and legs on the wood, and Ben Moon climbs in yellow. **Kickboard of the mixed wall:** it shows the foot holds of the offset sets too, half a hold over, and the coach, the endless climb and the AI's foot holds use them. **A larger board on a tablet held upright and on an opened Fold:** one board stands exactly in the middle with its buttons in a column at each side, and the search and the action buttons stay on the list's screen; the mixed wall uses the whole width. An AI problem has one short line above the board, and a tap on it shows the moves; before, a tablet had up to six lines there. **The board never touches the edge of the screen** any more, on any device: a clear strip stays on every side, and a single board on a narrow screen is no longer cut off at its right. Turning the device upright in the middle of an endless climb, a game or a beta keeps the board up instead of the list. **A new icon,** the same logo with its climber. **Made for the newest Android too** (15 and 16); Android 10 is still the oldest it runs on. **Set up → Privacy** says what the app keeps and sends. The start screen says that the app is free fan material inspired by MoonBoard. **For correcting the holds:** a spreadsheet with a picture of every hold |
| `release-1.32` | 4.27 (code 55) | **Messages on the mixed wall, two letters at a time:** with two boards next to each other each board shows a letter, so "SEND IT" is SE, ND, nothing for the space, IT. With only one of them connected, that one writes the whole message a letter at a time, as before. |

The newest version is the `.apk` on the
[latest GitHub release](https://github.com/jackalak/moonboard-lights/releases/latest). The releases
before it, back to 3.6 (`release-1.4`), keep their `.apk` too; older versions can be built from their tags.
