package local.boardlights;

import static local.boardlights.Synth.*;

import local.boardlights.Synth.Song;
import local.boardlights.Synth.Tone;

/**
 * The 24 tracks of the start screen, written for this app's synthesizer (Synth.java): each has
 * its own tempo, key, chords, drums, bass line, melody and order of things. How the patterns
 * are written is said at Synth.Song.
 */
final class Songs {
    private Songs() {
    }

    // The lowest tonic of a track, as a MIDI note.
    private static final int E = 28, F = 29, FS = 30, G = 31, GS = 32, A = 33, BB = 34, B = 35, C = 36, CS = 37, D = 38, EB = 39;

    // Drum bars that many tracks share.
    private static final String K4 = "x...x...x...x...", K4B = "x...x...x...x.x.", K4C = "x...x...x..xx...";
    private static final String CL = "....x.......x...", CLG = "....x.......x..x";
    private static final String HO = "..o...o...o...o.", H16 = "x-x-x-x-x-x-x-x-", H16O = "x-o-x-o-x-o-x-o-", HOFF = "-.o--.o--.o--.o-";
    private static final String OFFBEAT = "..0...0...0...0.", ROLL = ".000.000.000.000";

    // ---- sounds

    private static Tone subBass() {
        return tone(SUB, 0, 420, 700, 0.2f, 0.09f, 0, 0.7f);
    }

    private static Tone sawBass(float cut) {
        return tone(SAW, 0, cut, 1500, 0.3f, 0.1f, 0, 0.6f);
    }

    private static Tone squareBass() {
        return tone(SQUARE, 0, 520, 1300, 0.25f, 0.1f, 0, 0.55f);
    }

    private static Tone acid(float cut) {
        return tone(SAW, 0, cut, 2600, 0.86f, 0.13f, 0, 1.05f).glide(0.045f);
    }

    private static Tone reese() {
        return tone(REESE, 0, 600, 600, 0.2f, 0.2f, 0, 0.85f).detune(0.011f);
    }

    private static Tone rumble() {
        return tone(SUB, 0, 300, 500, 0.15f, 0.06f, 0.12f, 0.8f);
    }

    private static Tone pluck(int octave) {
        return tone(SAW, octave, 700, 3200, 0.3f, 0.07f, 0.16f, 0.5f).echo(0.5f);
    }

    private static Tone squarePluck(int octave) {
        return tone(SQUARE, octave, 800, 2600, 0.25f, 0.08f, 0.2f, 0.5f).echo(0.45f);
    }

    private static Tone superLead(int octave) {
        return tone(SUPER, octave, 1700, 2200, 0.15f, 0.3f, 0, 0.9f).echo(0.35f).detune(0.007f);
    }

    private static Tone squareLead(int octave) {
        return tone(SQUARE, octave, 1500, 1800, 0.2f, 0.2f, 0, 0.85f).echo(0.35f).vibrato(0.004f);
    }

    private static Tone bell(int octave) {
        return tone(FM, octave, 6000, 0, 0, 0.25f, 0.4f, 0.9f).echo(0.5f);
    }

    private static Tone softLead(int octave, float gate) {
        return tone(SOFT, octave, 5000, 0, 0, 0.2f, 0, gate).echo(0.4f).vibrato(0.005f);
    }

    private static Tone hoover(int octave) {
        return tone(REESE, octave, 1300, 1500, 0.3f, 0.3f, 0, 0.9f).detune(0.012f).echo(0.25f);
    }

    private static Tone siren(int octave) {
        return tone(SQUARE, octave, 2200, 0, 0.3f, 0.2f, 0, 1.1f).glide(0.18f).echo(0.4f);
    }

    private static Song[] all;

    static synchronized Song[] all() {
        if (all == null) all = write();
        return all;
    }

    private static Song[] write() {
        return new Song[]{
                // 1. A warm-up: easy tempo, a tune you can hum.
                new Song("Chalk Up", 124, A, MINOR, "1 1 6 7")
                        .kick(K4, K4B).clap(CL).hat(HO, "x-o-x-o-x-o-x-ox").perc(RIM, "...x..x....x..x.")
                        .bass(subBass(), OFFBEAT, "..0..00...0..07.")
                        .arp(pluck(2), "0.4.7.4.2.4.7.4.")
                        .lead(squareLead(3),
                                "4...4..2..4...6.|4...2..0........|5...5..4..5...7.|6...4..1........",
                                "7...6.4...6.7...|9...7.6.4.......|7...5.4...5.7...|8..6..4.6.4.1...")
                        .pad(1, 1500)
                        .plan("8:kh 8:khrb 16:khcrba 8:pa< 16:khcrbalp! 8:pl^_ 16:KHcrBaLp! 8:khb"),

                // 2. Trance-like: a rolling bass and a big held melody.
                new Song("Send Train", 128, F, MINOR, "1 6 3 7")
                        .kick(K4, K4C).clap(CL, CLG).hat(HO, HOFF)
                        .bass(rumble(), ROLL, ".007.000.007.004")
                        .arp(pluck(3), "0427042704270427")
                        .lead(superLead(3),
                                "4---2--4--6-----|5---4--2--0-----|6---4--2--4-----|6---4--3--1-----",
                                "7---6--4--7-----|7---5--4--5-----|9---8--6--4-----|8---6--4--3-1---")
                        .pad(0.9f, 1700)
                        .plan("8:kb< 8:khb 16:khcba 8:alp< 8:alp^_ 16:khcbalp! 8:khcba 8:ap 16:KHCBaLp! 4:kh"),

                // 3. Fast and dark: the half step of the Phrygian scale over a galloping bass.
                new Song("Dyno", 138, E, PHRYGIAN, "1 1 1 2")
                        .kick(K4, K4C).kickSound(50, 0.19f, 2.0f).clap(CL).hat(H16, H16O).perc(TOM, "......x.......xx")
                        .bass(sawBass(380), ".00..00..00..00.", ".00..00..07..00.")
                        .stab(2600, 0.14f, "..x..x....x..x..")
                        .lead(squareLead(3), "7..7..6.7..7..8.|7..7..6.4.......|7..7..6.7..7..8.|8..8..7.5.......")
                        .fill("............x.xx")
                        .plan("4:k 8:kh 8:khbr 16:khcbrs 8:hsl< 4:l^_ 16:khcbrsl! 8:khcbr 8:sl^_ 16:KHcBrsl! 4:k"),

                // 4. Acid: one squelching bass line that the filter opens and closes.
                new Song("Crimp Machine", 130, C, MINOR, "1 7 6 7")
                        .kick(K4, K4B).clap(CL).hat(H16, H16O).perc(BELL, "x..x..x...x.x...")
                        .bass(acid(300), "00.07.0.3.00.7.5", "0.70.0.7.30.0.75").accent("x...x.....x..x..")
                        .lead(squareLead(2), "7.....6.....4...|7.....6...9.8...", "7..7..6..6..4...|7..7..6...9.8.6.")
                        .pad(0.7f, 1200)
                        .plan("8:kb< 8:khb 8:khcbr 16:khcbrl 8:br< 8:hb^_ 16:KHcBrl! 16:khcBrLp 8:khb"),

                // 5. Swung and funky, with bells.
                new Song("Heel Hook", 122, D, DORIAN, "1 1 4 4")
                        .feel(0.1f, 0.5f)
                        .kick(K4, "x...x...x...x..x").clap(CL, CLG).hat(H16, H16O).perc(CONGA, "..x...x..x....x.")
                        .bass(squareBass(), "0..0..0.7..0..4.", "0..0.70.0..0.74.")
                        .arp(squarePluck(2), "..47..47..47..47")
                        .lead(bell(2),
                                "....7.9.7.6.4...|........4.6.7...|....7.9.7.6.4...|..4.6.4.2.0.....",
                                "7.7...9.7.6.4.6.|7.......4.6.7...|9.9...7.9.7.6.4.|6...4...2.0.....")
                        .pad(0.8f, 1400)
                        .plan("8:khr 8:khrb 16:khcrbl 8:rbpa< 16:khcrblpa! 8:hrl^_ 16:KHCrBLpa! 8:khrb"),

                // 6. The one for the top of the board: it climbs to the tonic and stays there.
                new Song("Top Out", 132, G, MINOR, "6 7 1 1")
                        .kick(K4, K4B).clap(CL).hat(HO, HOFF)
                        .bass(sawBass(420), "..0...0...0..07.", ".00..00..00..07.")
                        .arp(pluck(3), "0247420702474207")
                        .lead(superLead(3),
                                "2..2.4...5.4....|3..3.4...6.4....|4..4.6...7.6.4..|2-------0-------",
                                "7..7.9...7.5....|8..8.7...6.4....|7..6.4...6.7.9..|7---------------")
                        .pad(1, 1800)
                        .plan("8:ka< 8:khab 16:khcab 8:pl 8:pla^_ 16:khcabpl! 8:khab 8:pLa^_ 16:KHcBapL! 4:pa"),

                // 7. Hard techno: one chord, one riff, a heavy kick.
                new Song("Campus Rung", 140, B, MINOR, "1 1 1 1")
                        .kick(K4, K4C).kickSound(52, 0.18f, 2.4f).clap(CL).hat(H16, H16O).perc(TOM, "..........x.x..x")
                        .bass(reese(), OFFBEAT, "..0...0...0..0a.")
                        .stab(2200, 0.13f, "x..x..x...x..x..")
                        .lead(hoover(2), "0..0..2.0..0..4.|0..0..2.6.4.2...", "7..7..9.7..7..6.|7..7..9.6.4.2.0.")
                        .fill("........x.x.x.xx")
                        .plan("8:k 8:kh 8:khb 16:khcbl 4:hl< 4:l^_ 16:khcbls! 8:khcbr 8:rsl^_ 16:KHcBLsr! 4:k"),

                // 8. Carried by its arpeggio, with a bell that answers a step lower each bar.
                new Song("Flash Pump", 126, E, MINOR, "1 3 7 4")
                        .kick(K4).clap(CL).hat(HO, "x.o.x.o.x.o.x.o.").perc(SHAKER, H16)
                        .bass(subBass(), "0--0--0-0--0--0-", "0--0--0-0--0-70-")
                        .arp(pluck(3), "0.2.4.7.9.7.4.2.")
                        .lead(bell(3),
                                "....4.....4.6.4.|....2.....2.4.2.|....1.....1.2.1.|....0.....a.0...",
                                "7...4.....4.6.7.|6...2.....2.4.6.|8...6.....6.8.6.|7...5.....3.5.7.")
                        .pad(0.9f, 1500)
                        .plan("8:a< 8:kha 16:khcab 8:khcabl 8:apl 8:al^_ 16:khcabpl! 16:KHcBaLr! 8:ka"),

                // 9. A broken beat with a snare, and the raised seventh of the harmonic minor.
                new Song("Beta Break", 134, D, HARMONIC, "1 1 6 5")
                        .kick("x.....x...x.....", "x..x..x...x....x").snare(CL, "....x..x....x...")
                        .hat("x.x.x.x.x.x.x.x.", "x.x-x.x-x.xox.x-")
                        .bass(squareBass(), "0.....0.0.7.....", "0..7..0.0.7..4..")
                        .arp(squarePluck(2), "0.2.4.7.4.2.0.2.")
                        .lead(squareLead(2),
                                "7.....6.4.....6.|7.....9.8.......|5.....4.2.....4.|4.....6.4.......",
                                "7.7...9.7...6.4.|7.7...9.8.......|5.5...7.5...4.2.|4.4...6.8.......")
                        .pad(0.8f, 1500).fill("............x.xx")
                        .plan("8:kh 8:khcb 16:khcba 8:hal< 16:khcbal! 8:pl^_ 16:KHCBaLp! 8:khcb"),

                // 10. Deep and unhurried: short chords and a soft, low melody.
                new Song("Sloper Groove", 123, BB, MINOR, "1 1 4 6")
                        .feel(0.06f, 0.55f)
                        .kick(K4, K4B).clap(CL).hat(HO, "x.-xx.-xx.-xx.-x").perc(CONGA, "...x..x...x..x.x")
                        .bass(subBass(), "0...0..0..0...0.", "0...0..0..0..40.")
                        .stab(1900, 0.2f, "...x..x...x..x..", "..x..x.x..x..x.x")
                        .lead(softLead(3, 0.95f), "4-----2---0-----|........a-0-2---|3-----2---0-----|2-------0-a-b---")
                        .plan("8:khr 8:khrb 16:khcrbs 8:rsl< 16:khcrbsl! 8:hsl^_ 16:KHcrBSl! 8:khrb"),

                // 11. A gated chord rhythm and long notes over it.
                new Song("Deadpoint", 136, FS, MINOR, "1 6 7 5")
                        .kick(K4, K4C).clap(CL).hat(HOFF, H16O)
                        .bass(sawBass(450), "0.0.7.0.0.0.7.0.", "0.0.7.0.0.7.0.7.")
                        .stab(2600, 0.1f, "x.xx.x.xx.xx.x.x")
                        .arp(pluck(3), "0.7.4.7.0.7.4.7.")
                        .lead(superLead(3),
                                "4-------6---4---|5-------4---2---|6-------8---6---|4-------6-4-1---",
                                "7---4---7---9---|7---5---7---9---|8---6---8---6---|8---6---4-------")
                        .plan("8:kh 8:khb 16:khcbs 8:sa< 8:sal^_ 16:khcbsal! 8:khcba 8:al^_ 16:KHcBsaL! 4:ks"),

                // 12. An eastern scale: the riff winds around the tonic.
                new Song("Lock Off", 128, A, HIJAZ, "1 1 2 1")
                        .kick(K4, "x..x..x.x...x...").clap(CL).hat(H16, H16O).perc(CONGA, "..x...x.....x.x.")
                        .bass(sawBass(400), "0..0..0.0..0.10.", "0..0..0.0..0.21.")
                        .lead(squareLead(3),
                                "0.1.2.1.0..a.0..|0.1.2.3.4..3.2..|1.2.3.2.1..0.1..|0.......a.0.2...",
                                "4.5.4.2.4..2.1..|0.1.2.3.4..5.4..|5.4.3.2.3..1.3..|2.1.0.....a.0...")
                        .pad(0.8f, 1300)
                        .plan("8:khr 8:khrb 16:khcrbl 8:rpl< 16:khcrblp! 8:rpl^_ 16:KHcrBLp! 8:khr"),

                // 13. Rave: stabbed chords and a riff of doubled notes, fast.
                new Song("Barn Door", 145, C, MINOR, "1 1 3 7")
                        .kick(K4, K4B).kickSound(54, 0.17f, 2.6f).clap(CL, CLG).hat(HO, H16O).perc(RIM, "..x.....x.x.....")
                        .bass(reese(), OFFBEAT, "..0..0..0..0..0.")
                        .stab(3000, 0.12f, "x..x..x.....x...", "x..x..x..x..x.x.")
                        .lead(squareLead(2), "7.7.....6.6.....|4.4...6.7.......|9.9.....8.8.....|6.6...8.6.4.....")
                        .plan("4:k 8:khb 16:khcbs 8:khcbsl 8:sl< 4:s^_ 16:khcbslr! 8:khcbr 4:l^_ 16:KHCBSlr! 4:kh"),

                // 14. The sunny one, in a major-like scale.
                new Song("Solar Garage", 120, A, MIXO, "1 7 4 1")
                        .feel(0.08f, 0.5f)
                        .kick(K4).clap(CL).hat(HO, H16O).perc(SHAKER, H16)
                        .bass(subBass(), "0.....0.0..0....", "0..0..0.0..0..4.")
                        .arp(pluck(2), "..4.7...4.7.9.7.")
                        .lead(bell(3),
                                "4...2...4.5.4.2.|3...1...3.4.3.1.|5...3...5.7.5.3.|4...2...0.......",
                                "7...4...7.8.7.4.|6...3...6.8.6.3.|7...5...7.9.7.5.|7.......4.2.0...")
                        .pad(1, 1600)
                        .plan("8:hra< 8:khra 16:khcrab 8:pal 16:khcrabpl! 8:rpl^_ 16:KHcrBapL! 8:khra"),

                // 15. Dramatic: minor chords that end on a major one, and a melody that falls.
                new Song("Project", 127, CS, HARMONIC, "1 4 6 5")
                        .kick(K4, K4B).clap(CL).hat(HOFF, H16O).perc(RIM, "...x...x..x...x.")
                        .bass(sawBass(420), "0..0..0...0..0..", "0..0..0...0..07.")
                        .arp(pluck(2), "0.4.2.4.7.4.2.4.")
                        .lead(superLead(2),
                                "7-----6-4-------|7-----5-3-------|5-----4-2-------|4---6---8---6---",
                                "9-----7-4---7---|8-----7-5---3---|7-----5-2---5---|6---8---6---4---")
                        .pad(0.9f, 1500)
                        .plan("8:pa< 8:kha 16:khcab 8:khcabl 8:pl 8:pal^_ 16:khcabplr! 8:khcabr 16:KHcBaLpr! 4:pa"),

                // 16. For the last go of the night: fast, with a tune that hammers one note.
                new Song("Last Go Best Go", 142, A, MINOR, "1 5 6 4")
                        .kick(K4, K4C).kickSound(50, 0.18f, 2.0f).clap(CL, CLG).hat(HO, HOFF)
                        .bass(rumble(), ROLL, ".000.007.000.070")
                        .arp(pluck(3), "0474047404740474")
                        .lead(superLead(3),
                                "4.4.4.2.4...7...|4.4.4.1.4...6...|5.5.5.2.5...7...|5.5.5.3.5...3...",
                                "7.7.7.4.7...9...|8.8.8.6.8...6...|9.9.9.7.9...7...|7.7.7.5.7.5.3...")
                        .pad(0.9f, 1700)
                        .plan("8:kb 8:khb 16:khcba 8:pal< 4:pl^_ 16:khcbapl! 8:khcba 8:pa^_ 16:KHCBaLp! 4:ka"),

                // 17. Minimal: a few notes, toms, and room between them.
                new Song("Tape Up", 125, G, PHRYGIAN, "1 1 1 1")
                        .feel(0.04f, 0.5f)
                        .kick(K4).clap(CL, "....x..-....x.-.").hat(H16, "x.-xx.-xx.-xx.-x").perc(TOM, "..x..x....x..x.x")
                        .bass(subBass(), "0..0.0..0..0.0..", "0..0.0..0..0.01.")
                        .arp(pluck(2), "0..0..1.0..0..a.")
                        .stab(1800, 0.18f, "......x.......x.")
                        .lead(bell(3), "..7.....7..8....|..7.....7..5....", "..7..7..7..8..7.|..7..7..5..4....")
                        .plan("8:kh 8:khrb 16:khcrba 8:rasl< 16:khcrbasl! 8:hral^_ 16:KHCrBasL! 8:khr"),

                // 18. Gentle: a soft melody that steps down with the chords.
                new Song("Skin Left", 131, D, MINOR, "1 3 7 6")
                        .kick(K4, K4B).clap(CL).hat(HO, "x.o-x.o-x.o-x.o-").perc(RIM, "..x..x..x..x..x.")
                        .bass(sawBass(400), "0..0..0.0..0..0.", "0..0..7.0..0..7.")
                        .arp(squarePluck(2), "0.2.4.2.7.4.2.4.")
                        .lead(softLead(2, 0.95f),
                                "4---5-4-2-------|4---6-4-2-------|3---4-3-1-------|2---3-2-0-------",
                                "7---9-7-4---7---|6---8-6-4---6---|8---9-8-6---3---|7---9-7-5-------")
                        .pad(1, 1500)
                        .plan("8:pa< 8:khar 16:khcarb 8:pal 16:khcarbpl! 8:pal^_ 16:KHcarBpL! 8:khar"),

                // 19. The fastest: a siren that slides between two notes.
                new Song("Core Tension", 148, E, MINOR, "1 1 7 6")
                        .kick(K4, "x...x...x.x.x...").kickSound(53, 0.16f, 2.8f).clap(CL).hat(H16O, "x-o-x-o-x-o-xxo-")
                        .perc(TOM, "......x......x.x")
                        .bass(reese(), OFFBEAT, ".00..00..00..00.")
                        .stab(2800, 0.1f, OFFBEAT.replace('0', 'x'), "..x..xx...x..xx.")
                        .lead(siren(3), "7-------8-------|7-------5-------|6-------8-------|5-------4-------")
                        .fill(".......x.....xxx")
                        .plan("4:k 8:kh 8:khb 16:khcbs 8:hsl< 4:l^_ 16:khcbslr! 8:khcbr 4:sl^_ 16:KHcBSlr! 4:k"),

                // 20. Electro: a square bass that hops, a playful tune, a cowbell.
                new Song("Toe Catch", 129, EB, DORIAN, "1 1 7 4")
                        .feel(0.07f, 0.55f)
                        .kick("x.....x.x.......", "x..x..x.x.....x.").snare(CL).hat(H16, "x-x-x-o-x-x-x-o-").perc(BELL, "..x...x...x.x...")
                        .bass(squareBass(), "0.0..0.0..0.7.0.", "0.0..0.0.70.7.4.")
                        .arp(squarePluck(2), "..4...4...4...7.")
                        .lead(squareLead(2),
                                "0.0.2.0.4.0.2.0.|0.0.2.0.4.6.4.2.|a.a.1.a.3.a.1.a.|0.0.3.0.5.3.0...",
                                "7.7.9.7.4.7.9.7.|7.7.9.7.4.6.4.2.|6.6.8.6.3.6.8.6.|7.7.5.7.3.5.7...")
                        .pad(0.8f, 1300)
                        .plan("8:khr 8:khcrb 16:khcrbl 8:rap< 16:khcrblap! 8:hpl^_ 16:KHcrBLap! 8:khcrb"),

                // 21. Acid again, darker and faster.
                new Song("Cut Loose", 135, F, PHRYGIAN, "1 1 2 1")
                        .kick(K4, K4B).kickSound(50, 0.19f, 2.2f).clap(CL).hat(HO, H16O).perc(RIM, "..x..x...x..x..x")
                        .bass(acid(260), "00.1.0.70.01.0a.", "0.07.01.0.07.1a.").accent("x......x...x....")
                        .lead(bell(3), "7.......8.7.....|7.......5.4.....")
                        .pad(0.7f, 1100)
                        .plan("8:kb< 8:khb 8:khcb 16:khcbr 8:bp< 8:hbl^_ 16:KHcBrl! 16:khcBrlp 8:khb"),

                // 22. The happy one, in a major key, for when it goes.
                new Song("Match the Finish", 126, C, MAJOR, "1 5 6 4")
                        .kick(K4, K4B).clap(CL).hat(HO, HOFF).perc(SHAKER, H16)
                        .bass(sawBass(450), "0.0.0.0.0.0.0.7.", "0.0.7.0.0.0.7.0.")
                        .arp(pluck(2), "4.7.9.7.4.7.9.7.")
                        .lead(superLead(2),
                                "4...4.3.2...2.4.|4...4.3.1...1.4.|5...5.4.2...2.0.|5...5.4.3...3...",
                                "7...7.6.4...4.7.|8...8.6.4...4.8.|9...9.7.5...5.7.|7...7.5.3...5.7.")
                        .pad(1, 1800)
                        .plan("8:pa< 8:khab 16:khcabr 8:pal 8:pal^_ 16:khcabplr! 8:khcab 8:pa^_ 16:KHcBaLpr! 4:pa"),

                // 23. Slow and deep, for late.
                new Song("Night Session", 121, B, DORIAN, "1 3 4 1")
                        .feel(0.05f, 0.6f)
                        .kick(K4).clap(CL).hat(HO, "x.o.x.o.x.o.x.ox").perc(CONGA, "....x..x......x.")
                        .bass(subBass(), "0-----0-..0-0---", "0-----0-..0-4-7-")
                        .arp(squarePluck(3), "..7...4...7...4.")
                        .lead(softLead(3, 1.05f).glide(0.08f),
                                "0-----2-----4---|6-----4-----2---|5-----3-----5---|4-----------2-0-",
                                "4-----7-----6---|6-----9-----8---|7-----5-----3---|4-----2-----0---")
                        .pad(1.1f, 1300)
                        .plan("8:pa< 8:khpa 16:khcrab 8:pal 16:khcrabpl! 8:pl^_ 16:KHcrBapL! 8:khra"),

                // 24. The chords go round in fifths and the tune follows them down.
                new Song("Gaston", 133, GS, MINOR, "1 4 7 3")
                        .kick(K4, K4C).clap(CL, CLG).hat(H16, H16O).perc(RIM, "...x..x...x..x..")
                        .bass(sawBass(420), "0.07.0.70.07.0.7", "0.07.0.70.07.4.7")
                        .arp(pluck(3), "7.4.2.4.7.4.2.0.")
                        .lead(squareLead(3),
                                "4..2..0.4..2..0.|5..3..0.5..3..0.|3..1..a.3..1..a.|4..2..a.4..2..6.",
                                "7..4..2.7..4..2.|7..5..3.7..5..3.|8..6..3.8..6..3.|9..6..4.9..6..4.")
                        .pad(0.9f, 1600)
                        .plan("8:ka< 8:khab 16:khcabr 8:pal< 16:khcabplr! 8:pl^_ 16:KHCBaLpr! 8:khab"),
        };
    }

    /**
     * The order the tracks play in: by chance, and afresh every time the music starts. Every track
     * comes once before any comes again, and none comes twice in a row.
     */
    static final class Order {
        private final java.util.Random random;
        private final int[] bag;
        private int at;
        private int last;

        /** last: the track that played last time (-1 for none); the music does not start with that one. */
        Order(long seed, int count, int last) {
            random = new java.util.Random(seed);
            bag = new int[count];
            at = count;         // empty: the first call fills it
            this.last = last;
        }

        int next() {
            if (at >= bag.length) {
                for (int i = 0; i < bag.length; i++) bag[i] = i;
                for (int i = bag.length - 1; i > 0; i--) {
                    int j = random.nextInt(i + 1);
                    int t = bag[i];
                    bag[i] = bag[j];
                    bag[j] = t;
                }
                // Not the one that has just played.
                if (bag.length > 1 && bag[0] == last) {
                    int j = 1 + random.nextInt(bag.length - 1);
                    int t = bag[0];
                    bag[0] = bag[j];
                    bag[j] = t;
                }
                at = 0;
            }
            last = bag[at++];
            return last;
        }

        /** The next track: by chance (as next()), or in order: the one after the track that has just played, round and round. */
        int next(boolean inOrder) {
            if (!inOrder) return next();
            last = last < 0 ? 0 : (last + 1) % bag.length;
            at = bag.length;        // back to chance later: with a new draw
            return last;
        }
    }
}
