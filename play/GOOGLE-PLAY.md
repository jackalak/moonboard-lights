# Board Lights on Google Play: everything to paste and tick

The file to upload is `BoardLights.aab` (every `./build.sh` makes it beside `BoardLights.apk`).
Google changes its forms now and then; where a question is worded differently, go by its meaning.

## 1. Store page

**App name** (30 characters at most)

    Board Lights

**Short description** (80 at most)

    Light up climbing problems on an LED training board, set your own, and log them.

**Full description** (4,000 at most)

    Board Lights turns your phone or tablet into the remote control of an LED climbing board. Pick a problem and its holds light up on the wall over Bluetooth. No board near you? Everything but the lights works without one.

    FIND A PROBLEM
    • More than 290,000 problems set by the climbing community, for the 2010, 2016, 2017, 2019 and 2024 boards and both Mini boards, at 25° and 40°
    • Filter by grade, stars, repeats, hold sets, jugs, and what you have sent
    • Lists, favourites, a queue and circuits

    SET YOUR OWN
    • Tap the holds, see them light up, save and share
    • Let the problem setter build one at the grade, length and reach you ask for
    • A grade guess for your own problems

    TRAIN AND PLAY
    • Endless climb: the wall keeps lighting new holds as you go, up, across and down
    • Games for one climber or a group, with a rest timer and a race clock
    • See the beta move by move, and change it to yours
    • Link videos, or film your own ascent

    YOUR WALL
    • Works with the boards' own Bluetooth LED boxes
    • Works with a home-made LED controller on a Raspberry Pi (the program is open source)
    • Mixed walls: two layouts on one board, one offset by half a hold
    • Tell the app which hold sets you own and which holds are missing

    MADE FOR THE GYM AND THE GARAGE
    • Phones, folding phones and tablets, upright or sideways
    • Music made by the app itself, and a cheer when you send
    • Works offline
    • No account, no ads, no trackers

    Board Lights is fan material inspired by MoonBoard. It is not affiliated with, or approved by, MoonBoard or Moon Climbing.

**Pictures**

| What | File |
|---|---|
| App icon, 512 x 512 | `play/icon-512.png` |
| Feature graphic, 1024 x 500 | `play/feature-1024x500.png` |
| Phone and tablet screenshots | `play/screenshots/`: 5 phone pictures (1080 x 1920) and 4 tablet pictures (two sideways 1920 x 1080, two upright 1080 x 1920), from version 4.26 |

**App or game:** App. **Category:** Sports. **Price:** Free (a free app can't become a paid one later).
**Contact email:** yours; Google shows it on the store page.
**Privacy policy:** `https://github.com/jackalak/moonboard-lights/blob/main/PRIVACY.md` (opens once `PRIVACY.md` is pushed)

## 2. App content

| Question | Answer |
|---|---|
| Is part of the app restricted (login, payment, place)? | No. If there is room for a note: "All parts can be opened without an account and without the LED hardware. Tap Begin on the start screen." |
| Ads | No |
| Target age | 13 and over (13-15, 16-17, 18 and over). Under 13 brings in Google's rules for families |
| Might it appeal to children without meaning to? | No |
| News app, government app, financial features | No |
| Health features | Fitness only (it keeps a list of climbs); nothing medical |
| Advertising ID | Not used |

**Content rating questionnaire.** Kind: any other app (not a game, not social). Violence, fear, sex, language, drugs,
gambling: no to all. Can users exchange content with each other? **Yes** (climbs and videos to someone nearby, started by
the user, not public). Is the user's place shared with others? No. Can things be bought? No.

## 3. Data safety

Google calls data "collected" when it leaves the phone, wherever it goes. The app's maker receives nothing, but
the optional backup sends data to the user's own computer, and Google's page has no exception for that.
The careful answers:

| Question | Answer |
|---|---|
| Does the app collect or share any of the listed data? | Yes |
| Name | Collected, optional, for: app functionality |
| Videos | Collected, optional, for: app functionality |
| Other user-generated content (climbs, sends, lists) | Collected, optional, for: app functionality |
| Is any of it shared with third parties? | No (what the user sends to someone is the user's own action) |
| Is all of it encrypted on the way? | **No** (the home backup is plain http on the home network) |
| Can users ask for deletion? | The maker holds nothing; users delete the data on their own phone and computer |
| Location, contacts, messages, payments, health data, device or advertising IDs | Not collected |

If the backup to an own computer is left out of the Google Play version, the first answer becomes **No** and the rest falls away.

## 4. Right before the upload

- [ ] Take out the "newer version" note: the request to GitHub (`Latest.java`), its switch in Set up, the words about it in the
      Walkthrough, and its line in `PRIVACY.md`. An app from Google Play may only update through Google Play.
- [ ] Take out the `.Test` entry in `AndroidManifest.xml`.
- [ ] The logo in the icon and on the boards is Real World Climbing's, and it shows a person: have the channel's and
      that person's OK at hand.
- [x] Take the screenshots (`play/screenshots/`). When one is taken again: no person's name may be readable in them, not even a
      problem's setter in the list, and no cartoon figure. The same goes for every text on the store page, "What's new" too.
- [ ] Push `PRIVACY.md`, so that its address opens.
- [ ] Give Google the key the app is signed with now ("use your own key", when setting up Play App Signing, before the first open
      test). Otherwise the app from Google Play can't be installed over the one people already have, and they would lose their data.
- [ ] Never change the app's ID, `local.boardlights`: it is fixed with the first upload.

## 5. What only you can do

1. Open a Play Console account with your **personal** Google account (US$25 once, ID check, a check from an Android phone).
2. Create the app, paste the texts above, upload `BoardLights.aab` to **Internal testing** and send the link to up to 100 people.
   This works straight away and is not public.
3. For the public store: a closed test with at least 12 people for 14 days in a row, then ask for production access.
