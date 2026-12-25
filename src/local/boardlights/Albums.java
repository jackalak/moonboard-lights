package local.boardlights;

import static local.boardlights.Synth.*;

import local.boardlights.Synth.Song;
import local.boardlights.Synth.Tone;

import java.util.HashMap;
import java.util.Map;

/**
 * The albums: the first 24 tracks (Songs.java) and sixteen more of 24 tracks each, one for each of
 * sixteen kinds of electronic music (the last four are the dark ones: low, heavy, more bass). A track of the twelve is written down as its name, tempo, key,
 * scale and chords. Its drums, bass line, broken chords and tunes are then worked out from those
 * and from its name by the rules of its kind of music (below), the same every time. So every track
 * has its own tempo, key, chords and tunes, and the tracks of an album share its sounds and feel.
 * The names of people, makers and products in the track names are their owners'; nothing here is theirs.
 */
final class Albums {
    private Albums() {
    }

    static final class Album {
        final String name, genre, about;
        private final int kind;
        private final String[] specs;
        private Song[] songs;

        Album(String name, String genre, String about, int kind, String... specs) {
            this.name = name;
            this.genre = genre;
            this.about = about;
            this.kind = kind;
            this.specs = specs;
        }

        /** The album's name with its kind of music after it. */
        String title() {
            return name + " \u00B7 " + genre;
        }

        int count() {
            return kind < 0 ? Songs.all().length : specs.length;
        }

        synchronized Song[] songs() {
            if (songs == null) {
                if (kind < 0) {
                    songs = Songs.all();
                } else {
                    Song[] all = new Song[specs.length];
                    for (int i = 0; i < all.length; i++) all[i] = compose(kind, name, specs[i]);
                    songs = all;
                }
            }
            return songs;
        }
    }

    private static final int SYNTHWAVE = 0, CHIPTUNE = 1, PHONK = 2, TRAP = 3, INDUSTRIAL = 4, GLITCH = 5, TRIPHOP = 6, DUB = 7,
            DOWNTEMPO = 8, LOFI = 9, VAPORWAVE = 10, AMBIENT = 11, DARKSYNTH = 12, METAL_ = 13, DARK = 14, EPIC = 15;

    private static Album[] all;

    /** Album 0 is the first one: the music the app starts with. */
    static synchronized Album[] all() {
        if (all == null) all = write();
        return all;
    }

    /** The album with this number, or the first one. */
    static Album album(int number) {
        Album[] a = all();
        return a[number >= 0 && number < a.length ? number : 0];
    }

    private static Album[] write() {
        return new Album[]{
                new Album("Board Lights", "Techno", "The first 24: a board session, from warm-up to the last go", -1),

                new Album("Legends", "Synthwave", "Famous climbers. Neon, big drums, tunes to hum", SYNTHWAVE,
                        "Lynn Hill;104;A;min;1 6 3 7", "Honnold;96;E;min;1 7 6 7", "Caldwell;110;D;dor;1 4 7 1",
                        "Sharma;100;F#;min;1 6 7 5", "Ondra;118;C;min;1 3 7 6", "Garnbret;112;G;maj;1 5 6 4",
                        "G\u00FCllich;92;B;min;6 7 1 1", "Messner;86;D;min;1 4 6 5", "Bonatti;90;F;maj;1 6 4 5",
                        "Bachar;108;E;mix;1 7 4 1", "Croft;102;C#;min;1 5 6 4", "Harding;88;G;dor;1 3 4 1",
                        "Robbins;94;Bb;maj;4 5 3 6", "Destivelle;106;A;dor;1 1 4 4", "Edlinger;98;Eb;maj;1 3 4 5",
                        "Ben Moon;116;F;min;1 6 3 7", "Moffatt;114;D;har;1 4 6 5", "Dawes;109;B;dor;1 7 4 1",
                        "Ashima;117;C;maj;6 4 1 5", "Puccio;103;G#;min;1 7 6 5", "Megos;111;E;dor;1 4 1 5",
                        "Narasaki;115;A;maj;1 4 6 5", "Margo Hayes;99;F#;dor;1 3 7 4", "Tenzing;84;C;lyd;1 2 6 5"),

                new Album("Home Wall", "Chiptune", "Building a wall. Old game-console sounds, fast and bright", CHIPTUNE,
                        "T-Nut;150;C;maj;1 5 6 4", "Plywood;132;G;maj;1 4 5 4", "Two by Six;144;A;min;1 6 3 7",
                        "Kicker;160;E;min;1 7 6 7", "Impact Driver;168;D;min;1 3 7 6", "Forty Degrees;140;F#;min;1 6 7 5",
                        "Stud Finder;126;Bb;maj;1 6 4 5", "Wood Screws;138;D;maj;1 3 4 5", "Setter Bolt;152;B;min;1 4 6 5",
                        "Allen Key;146;F;maj;4 5 3 6", "Spinner;164;C;har;1 4 5 1", "Volume;128;Eb;maj;1 2 4 5",
                        "Grid Lines;136;A;dor;1 4 7 1", "Sawdust;122;G;mix;1 7 4 1", "Hinge Wall;142;E;dor;1 3 4 1",
                        "Garage Door;134;C#;min;6 7 1 1", "Crash Mats;124;F;mix;1 4 7 4", "Hold Wash;130;A;maj;1 5 2 4",
                        "LED Strip;156;D;min;1 5 6 4", "Spirit Level;120;G;lyd;1 2 1 5", "Joist;148;B;dor;1 7 4 1",
                        "Texture Paint;158;E;maj;6 4 1 5", "Stripped Bolt;162;F#;har;1 6 5 5", "First Session;154;C;maj;1 4 6 5"),

                new Album("Training Board", "Phonk", "Training. Cowbell riffs over a hard, low bass", PHONK,
                        "Hangboard;130;E;phr;1 1 2 1", "Max Hangs;124;C;min;1 6 7 1", "Ladder Up;140;F#;phr;1 2 1 7",
                        "Repeaters;134;D;har;1 4 5 1", "Dead Hang;118;A;phr;1 1 1 2", "One Arm;146;G;min;1 7 6 7",
                        "Offset Pulls;128;B;hij;1 2 1 7", "4x4s;150;E;min;1 3 7 6", "Limit Boulder;138;C#;phr;1 7 1 2",
                        "Power Endurance;144;F;min;1 4 6 5", "Front Lever;126;D;phr;1 2 3 2", "Antagonists;132;Bb;min;1 6 3 7",
                        "Deload Week;120;G;dor;1 4 1 4", "Half Crimp;142;A;har;1 6 5 5", "Three Finger Drag;136;Eb;phr;1 6 2 1",
                        "Pinch Block;122;C;phr;1 1 2 1", "No Hangs;148;F#;min;1 1 6 7", "Weighted Pull;129;E;hij;1 1 2 1",
                        "Core Day;139;D;min;1 5 6 4", "ARC;119;B;min;6 7 1 1", "Board Session;145;G;phr;1 2 1 2",
                        "Pyramids;127;C;hij;1 2 1 7", "Recruitment;135;A;min;1 7 6 5", "Rest Between Sets;123;F;phr;1 7 6 7"),

                new Album("Redpoint", "Trap", "Sport climbing. Half-time drums, rolling hats, a long low bass", TRAP,
                        "Quickdraw;140;C;min;1 6 3 7", "Onsight;150;A;min;1 7 6 7", "Redpoint;144;F#;min;1 6 7 5",
                        "Whipper;156;E;phr;1 2 1 7", "Take;132;D;min;1 4 6 5", "Crux;148;G;har;1 4 5 1",
                        "Kneebar;138;B;min;1 3 7 6", "Stick Clip;142;F;min;6 7 1 1", "Chains;130;C#;min;1 5 6 4",
                        "Pinkpoint;146;Eb;dor;1 4 7 1", "Beta Burn;154;A;har;1 6 5 5", "Project Draws;136;E;min;1 1 6 7",
                        "Soft Catch;134;G;dor;1 3 4 1", "Z-Clip;158;D;phr;1 1 2 1", "Back Clip;152;Bb;min;1 7 6 5",
                        "Hang Dog;139;C;phr;1 6 2 1", "Lower Off;131;F;dor;1 7 4 1", "Belay Glasses;143;A;dor;1 4 1 5",
                        "Pumped;160;F#;phr;1 7 1 2", "Shake Out;133;B;min;1 6 3 7", "Clipping Stance;147;D;min;1 3 4 6",
                        "Extended Draw;137;G#;min;1 4 7 3", "Run It Out;155;E;har;1 4 6 5", "Clean Send;141;C#;dor;1 2 4 1"),

                new Album("Dry Tooling", "Industrial", "Mixed climbing, ice and rock. Machines, iron and a driven bass", INDUSTRIAL,
                        "Dry Tool;120;E;phr;1 1 2 1", "Torque;128;D;min;1 1 6 7", "Stein Pull;112;F#;phr;1 2 1 7",
                        "Figure Four;124;C;har;1 4 5 1", "Figure Nine;130;A;phr;1 1 1 2", "M-Grade;108;G;min;1 7 6 7",
                        "Hook;116;B;hij;1 2 1 7", "Turf;104;E;min;1 3 7 6", "Rime;100;C#;phr;1 7 1 2",
                        "Choss;126;F;min;1 6 7 5", "Spurs;132;D;phr;1 2 3 2", "Can Opener;118;Bb;min;1 4 6 5",
                        "Thin Seam;110;A;har;1 6 5 5", "Cold Steel;134;E;hij;1 1 2 1", "Scottish Winter;102;G;dor;1 4 7 1",
                        "Snow Mushroom;106;C;phr;1 6 2 1", "Scratching;122;F#;min;1 1 7 6", "Tool Swap;129;B;phr;1 1 2 1",
                        "Heel Spur;114;Eb;min;6 7 1 1", "Roof Tools;127;D;har;1 4 6 5", "Iced Crack;119;G#;phr;1 7 6 7",
                        "Mixed Line;111;A;min;1 5 6 4", "Fruit Boots;133;C;min;1 7 6 5", "Leashless;123;F;hij;1 2 1 7"),

                new Album("Blue Ice", "Glitch", "Ice climbing. Brittle beats that stutter, glassy bells", GLITCH,
                        "First Swing;120;D;lyd;1 2 1 5", "Ice Screw;132;A;min;1 6 3 7", "Front Point;110;E;dor;1 4 7 1",
                        "Dinner Plate;140;C;min;1 3 7 6", "Screaming Barfies;150;F#;phr;1 2 1 7", "V-Thread;104;G;maj;1 5 6 4",
                        "Pillar;126;B;min;1 7 6 7", "Curtain;98;F;lyd;1 2 6 5", "Chandelier;136;Eb;maj;6 4 1 5",
                        "Hero Ice;118;A;maj;1 4 6 5", "Brittle;144;C#;min;1 5 6 4", "WI6;148;E;har;1 4 6 5",
                        "Abalakov;108;D;dor;1 3 4 1", "Pick;128;G;min;1 6 7 5", "Adze;116;Bb;dor;1 7 4 1",
                        "Crampon;138;F#;min;6 7 1 1", "Monopoint;124;C;dor;1 4 1 5", "Daggers;146;B;phr;1 1 2 1",
                        "Ice Mushroom;100;E;lyd;1 3 2 1", "Fat Ice;112;G#;min;1 4 6 5", "Thin Ice;134;D;min;1 3 4 6",
                        "Spray Ice;122;A;lyd;1 5 2 1", "Frozen Fall;96;F;min;1 6 3 7", "Thaw;106;C;maj;1 3 4 5"),

                new Album("On Gear", "Trip hop", "Trad climbing. Slow, heavy drums, a deep bass, smoke", TRIPHOP,
                        "Rack Up;84;A;min;1 6 3 7", "Nut Tool;78;E;min;1 7 6 7", "Hand Jam;90;D;dor;1 4 1 4",
                        "Offwidth;72;C;phr;1 2 1 7", "Splitter;88;F#;min;1 6 7 5", "Hexes;80;G;min;1 4 6 5",
                        "Tricam;94;B;dor;1 3 4 1", "Stopper;76;F;min;1 3 7 6", "Finger Lock;86;C#;min;1 5 6 4",
                        "Ring Lock;82;Eb;dor;1 7 4 1", "Chimney;74;A;phr;1 1 2 1", "Stemming Corner;92;E;dor;1 4 7 1",
                        "Runout;96;D;har;1 4 5 1", "Gear Anchor;79;G;dor;1 2 4 1", "Zipper;89;C;min;6 7 1 1",
                        "Sandbag;73;Bb;min;1 7 6 5", "Flared Crack;85;F#;phr;1 7 1 2", "Leader Must Not Fall;77;B;har;1 6 5 5",
                        "Second Pitch;91;E;min;1 3 4 6", "Rope Drag;75;D;min;1 1 6 7", "Clean Lead;87;G#;min;1 6 3 7",
                        "Bomber;83;C;dor;1 4 1 5", "Chicken Wing;95;A;har;1 4 6 5", "Walk Off;81;F;dor;1 3 7 4"),

                new Album("Sticky Rubber", "Dub", "Climbing shoes. Off-beat chords, long echoes, a round bass", DUB,
                        "La Sportiva;70;A;min;1 4 1 4", "Scarpa;66;E;min;1 7 1 7", "Evolv;74;D;dor;1 4 1 4",
                        "Five Ten;68;G;min;1 5 1 5", "Tenaya;72;C;min;1 6 7 1", "Unparallel;64;F#;min;1 4 5 1",
                        "Butora;76;B;dor;1 7 4 1", "Mad Rock;78;F;min;1 7 6 7", "Red Chili;69;Eb;dor;1 2 1 2",
                        "Oc\u00FAn;63;A;dor;1 4 7 4", "Boreal;73;C#;min;1 3 7 6", "So iLL;67;G;dor;1 1 4 4",
                        "Solution;75;D;min;1 6 3 7", "Instinct;71;Bb;min;1 4 6 5", "Drago;65;E;phr;1 2 1 2",
                        "Miura;77;C;dor;1 3 4 1", "Katana;62;F;min;6 7 1 1", "Skwama;70;G#;min;1 7 1 4",
                        "Shaman;74;B;min;1 4 7 3", "Anasazi;66;A;mix;1 7 4 1", "TC Pro;68;D;mix;1 4 1 5",
                        "Mythos;72;F#;dor;1 5 4 1", "Resole;64;C;maj;1 4 5 4", "Downturn;76;E;min;1 5 6 4"),

                new Album("Skin Care", "Downtempo", "Looking after your skin. An easy groove, warm and unhurried", DOWNTEMPO,
                        "Split Tip;96;D;dor;1 4 7 1", "Flapper;100;A;min;1 6 3 7", "Salve;88;F;maj;1 6 4 5",
                        "Sandpaper;104;E;dor;1 3 4 1", "Liquid Chalk;92;C;maj;1 3 4 5", "Pink Tips;108;G;mix;1 7 4 1",
                        "Finger Tape;98;B;min;1 7 6 7", "Callus;90;Eb;maj;4 5 3 6", "Rhino Skin;106;F#;min;1 4 6 5",
                        "Antihydral;94;C#;dor;1 2 4 1", "Nail Clippers;102;A;dor;1 4 1 5", "Sweaty Palms;86;G;min;1 3 7 6",
                        "Glassy;99;D;lyd;1 2 6 5", "Dry Fire;107;E;min;1 5 6 4", "Gobies;91;Bb;dor;1 7 4 1",
                        "Brush the Holds;103;C;mix;1 4 7 4", "Chalk Bucket;97;F;lyd;1 2 1 5", "Rest the Skin;87;A;maj;1 4 6 5",
                        "Thin Skin;95;G#;min;6 7 1 1", "Good Conditions;105;D;maj;1 5 6 4", "Humidity;89;B;dor;1 3 7 4",
                        "Super Glue;101;F#;dor;1 4 1 4", "Hand Wash;93;E;maj;6 4 1 5", "New Skin;100;C;lyd;1 3 2 1"),

                new Album("Van Life", "Lo-fi", "Road trips and camping. Dusty keys, lazy drums, a crackling record", LOFI,
                        "Dirt Road;76;D;dor;2 5 1 1", "Camp Coffee;82;F;maj;1 6 2 5", "Tailgate;72;A;min;1 4 7 3",
                        "Rest Day;68;C;maj;2 5 1 6", "Bishop;86;G;maj;1 3 4 5", "Red Rocks;78;E;dor;1 4 1 4",
                        "Hueco;90;Bb;maj;4 3 2 1", "Font;74;D;maj;1 6 4 5", "Indian Creek;80;A;mix;1 7 4 1",
                        "Camp 4;70;Eb;maj;1 4 2 5", "Crash Pad Bed;84;B;min;1 6 3 7", "Gas Station Burrito;88;F#;dor;1 2 4 1",
                        "Guidebook;75;G;lyd;1 2 6 5", "Dirtbag;81;C;dor;1 7 4 1", "Sunset Session;69;E;maj;6 4 1 5",
                        "Headlamp Dinner;77;A;dor;1 3 4 1", "Rain Day;71;F;min;1 7 6 7", "Free Camping;85;D;mix;1 4 5 4",
                        "Trailhead;79;C#;min;1 3 7 6", "Washboard;89;G;dor;1 4 7 1", "Border Crossing;73;B;dor;2 5 1 1",
                        "Tick List;83;Eb;maj;1 5 6 4", "Campfire;87;A;maj;2 5 1 6", "Long Drive Home;74;E;min;1 6 7 5"),

                new Album("Gear Shop", "Vaporwave", "Shopping for gear. Slowed-down shop music from an old tape", VAPORWAVE,
                        "REI Garage Sale;72;F;maj;1 6 2 5", "Black Diamond;66;D;maj;4 3 2 1", "Petzl;78;A;lyd;1 2 1 5",
                        "Metolius;64;C;maj;2 5 1 6", "Mammut;84;G;mix;1 7 4 1", "Edelrid;70;E;maj;1 3 4 5",
                        "Wild Country;76;Bb;maj;1 4 2 5", "DMM;62;F#;dor;1 4 1 4", "Trango;80;B;maj;6 4 1 5",
                        "Organic;68;Eb;lyd;1 2 6 5", "Friction Labs;86;C#;dor;1 7 4 1", "Sterling Rope;74;A;maj;1 6 4 5",
                        "Add to Cart;82;D;mix;1 4 7 4", "Pro Deal;60;G;maj;4 5 3 6", "Member Dividend;71;C;lyd;1 3 2 1",
                        "Free Shipping;88;F;mix;1 5 4 1", "Used Gear Bin;65;E;dor;2 5 1 1", "Rope Spool;77;B;dor;1 3 4 1",
                        "Sizing Chart;69;G#;min;1 6 3 7", "Gift Card;83;D;maj;1 5 6 4", "Checkout Line;73;A;dor;1 2 4 1",
                        "Window Shopping;63;F#;maj;1 4 6 5", "Chalk Aisle;79;C;maj;1 2 4 5", "New Rack Smell;67;Eb;maj;2 5 1 1"),

                new Album("Alpine Start", "Ambient", "Alpine climbing. No drums to speak of: long chords, bells, thin air", AMBIENT,
                        "Alpine Start;60;D;lyd;1 2 1 5", "Headlamp;56;A;dor;1 4 1 4", "Moraine;64;E;min;1 6 3 7",
                        "Bergschrund;54;C;min;1 7 6 7", "Couloir;68;F#;dor;1 3 4 1", "N\u00E9v\u00E9;58;G;maj;1 5 6 4",
                        "Spindrift;70;B;lyd;1 3 2 1", "Serac;55;F;min;1 4 6 5", "Cornice;62;Eb;maj;1 3 4 5",
                        "Col;66;A;mix;1 7 4 1", "Ar\u00EAte;59;C#;min;6 7 1 1", "Thin Air;57;E;lyd;1 2 6 5",
                        "Alpenglow;63;D;maj;4 5 3 6", "False Summit;69;G;dor;1 7 4 1", "Summit Ridge;72;C;maj;1 4 6 5",
                        "Whiteout;61;Bb;dor;1 4 7 1", "Weather Window;65;F#;maj;6 4 1 5", "Bivouac;56;B;min;1 3 7 6",
                        "Verglas;67;E;dor;1 2 4 1", "Glacier;58;A;lyd;1 5 2 1", "Crevasse;60;G#;min;1 6 7 5",
                        "Cairn;71;F;maj;1 6 4 5", "Scree;64;C;dor;1 4 1 5", "Descent;62;D;min;1 5 6 4"),

                new Album("Testpieces", "Darksynth", "Famous hard boulders. Heavy metal on synthesizers: a sawing low riff, two kick drums", DARKSYNTH,
                        "Burden of Dreams;112;E;phr;1 2 1 7", "Return of the Sleepwalker;126;F#;min;1 6 7 1", "Sleepwalker;120;E;min;1 7 6 7",
                        "Alphane;128;G;har;1 4 6 5", "Soudain Seul;108;F;phr;1 1 2 1", "Shaolin;132;A;hij;1 2 1 7",
                        "Hypnotized Minds;104;E;hij;1 1 2 1", "The Process;116;G#;min;1 3 7 6", "Gioia;124;F;min;6 7 1 1",
                        "Lucid Dreaming;110;F#;phr;1 7 6 7", "Box Therapy;130;E;har;1 6 5 5", "Terranova;118;G;phr;1 2 3 2",
                        "Dreamtime;106;A;min;1 6 3 7", "The Story of Two Worlds;122;F;har;1 4 5 1", "Midnight Lightning;127;E;min;1 1 6 7",
                        "The Mandala;102;G;hij;1 2 1 2", "Esperanza;114;B;phr;1 6 7 1", "Black Lung;100;E;phr;1 1 1 2",
                        "The Swarm;131;F#;har;1 6 4 5", "Warpath;125;G#;phr;1 2 1 7", "Evilution;119;F;hij;1 7 1 2",
                        "Spectre;109;A;phr;1 3 2 1", "Nagual;121;G;min;1 4 6 5", "The Nest;129;E;phr;1 7 2 1"),

                new Album("Big Wall", "Synth metal", "Big walls. Epic metal on synthesizers: a galloping low riff, soaring tunes, big drums", METAL_,
                        "The Nose;150;E;min;1 6 7 1", "Dawn Wall;140;F#;min;1 7 6 7", "Salath\u00E9 Wall;158;G;har;1 4 6 5",
                        "Freerider;166;A;min;6 7 1 1", "Zodiac;134;E;phr;1 2 3 2", "Half Dome;146;F;min;1 6 3 7",
                        "The Captain;130;G;dor;1 7 4 1", "Portaledge;138;E;har;1 6 5 5", "Haul Bag;154;B;min;1 3 7 6",
                        "Jumar;162;F#;dor;1 3 4 1", "Pendulum;144;G#;min;1 5 6 4", "King Swing;170;E;min;1 7 6 5",
                        "Great Roof;136;A;har;1 4 5 1", "Changing Corners;152;F;phr;1 7 6 7", "Monster Offwidth;132;E;phr;1 1 2 1",
                        "Hollow Flake;148;G;min;1 4 7 3", "Texas Flake;160;C;min;1 6 7 5", "Boot Flake;142;F#;har;1 6 4 5",
                        "Stovelegs;156;A;dor;1 2 4 1", "Sickle Ledge;135;F;dor;1 4 7 1", "Camp Six;164;G;phr;1 6 7 1",
                        "Pitons;139;E;dor;1 5 7 4", "Aid Ladder;168;G#;har;1 5 6 4", "Summit Tree;145;A;min;1 3 6 7"),

                new Album("Death Zone", "Dark ambient", "Above 8000 metres. Foreboding: deep drones, slow war drums, bells far off", DARK,
                        "Death Zone;54;E;phr;1 2 1 7", "Hypoxia;50;F;min;1 6 1 7", "Icefall;60;E;min;1 7 6 7",
                        "Khumbu Cough;56;G;phr;1 1 2 1", "Fixed Lines;62;F#;min;1 4 1 6", "Summit Fever;66;A;har;1 6 5 5",
                        "Turnaround Time;58;E;hij;1 2 1 2", "Frostbite;52;F;phr;1 7 1 2", "Windslab;64;G#;min;1 3 7 6",
                        "Avalanche;61;E;har;1 4 6 5", "Storm Front;55;F#;phr;1 2 3 2", "Lenticular;59;G;min;6 7 1 1",
                        "Last Light;53;A;min;1 6 3 7", "Long Night;51;E;phr;1 1 1 2", "Oxygen Debt;63;F;hij;1 1 2 1",
                        "Jet Stream;65;B;min;1 7 6 5", "Rockfall;57;G;har;1 4 5 1", "Black Ice;54;F#;hij;1 2 1 7",
                        "The Bottleneck;60;E;min;1 5 6 4", "Hillary Step;62;A;phr;1 6 7 1", "South Col;56;F;min;1 3 4 1",
                        "Brocken Spectre;58;G#;phr;1 3 2 1", "Snow Blind;52;G;min;1 7 1 6", "Wind Chill;64;E;phr;1 7 6 7"),

                new Album("The Great Ranges", "Epic soundtrack", "The great mountains. A fantasy film score: low strings, horns, drums of war", EPIC,
                        "Everest;96;E;min;1 6 3 7", "K2;120;F#;min;1 7 6 7", "Kangchenjunga;88;G;dor;1 7 4 1",
                        "Lhotse;108;A;min;6 7 1 1", "Makalu;126;E;har;1 4 6 5", "Cho Oyu;92;F;lyd;1 2 1 5",
                        "Dhaulagiri;112;G;min;1 4 6 5", "Manaslu;100;B;min;1 3 7 6", "Nanga Parbat;84;E;phr;1 2 3 2",
                        "Annapurna;116;F#;dor;1 3 4 1", "Gasherbrum;130;G#;min;1 6 7 1", "Broad Peak;104;F;min;1 5 6 4",
                        "Cerro Torre;124;A;har;1 6 4 5", "Fitz Roy;94;C;mix;1 7 4 1", "Eiger;118;E;min;1 7 6 5",
                        "Matterhorn;106;G;mix;1 5 4 1", "Grandes Jorasses;90;F#;min;1 4 7 3", "Mont Blanc;98;D;maj;1 5 6 4",
                        "Denali;128;F;dor;1 4 7 1", "Meru;110;E;dor;1 2 4 1", "Trango Tower;132;A;min;1 3 6 7",
                        "Ama Dablam;86;G;lyd;1 3 2 1", "Aconcagua;114;B;dor;1 5 7 4", "The Ogre;122;E;phr;1 6 7 1"),
        };
    }

    // ------------------------------------------------------------------ from a line to a track

    private static final String[] KEYS_ = {"E", "F", "F#", "G", "G#", "A", "Bb", "B", "C", "C#", "D", "Eb"};
    private static final String[] SCALES = {"min", "dor", "phr", "har", "mix", "maj", "hij", "lyd"};
    private static final int[][] SCALE = {MINOR, DORIAN, PHRYGIAN, HARMONIC, MIXO, MAJOR, HIJAZ, LYDIAN};

    /** What is written down of a track, and the chance its name gives it. */
    private static final class Spec {
        String name, chords;
        int bpm, tonic;
        int[] scale, chord;
        Rnd r;
    }

    static Song compose(int kind, String album, String line) {
        String[] f = line.split(";");
        Spec t = new Spec();
        t.name = f[0];
        t.bpm = Integer.parseInt(f[1]);
        t.tonic = -1;
        for (int i = 0; i < 12; i++) if (KEYS_[i].equals(f[2])) t.tonic = 28 + i;
        for (int i = 0; i < SCALES.length; i++) if (SCALES[i].equals(f[3])) t.scale = SCALE[i];
        if (t.tonic < 0 || t.scale == null) throw new IllegalArgumentException(line);
        t.chords = f[4];
        String[] c = f[4].split(" ");
        t.chord = new int[c.length];
        for (int i = 0; i < c.length; i++) t.chord[i] = Integer.parseInt(c[i]) - 1;
        t.r = new Rnd(album + "/" + t.name);
        switch (kind) {
            case SYNTHWAVE: return synthwave(t);
            case CHIPTUNE: return chiptune(t);
            case PHONK: return phonk(t);
            case TRAP: return trap(t);
            case INDUSTRIAL: return industrial(t);
            case GLITCH: return glitch(t);
            case TRIPHOP: return tripHop(t);
            case DUB: return dub(t);
            case DOWNTEMPO: return downtempo(t);
            case LOFI: return loFi(t);
            case VAPORWAVE: return vaporwave(t);
            case DARKSYNTH: return darksynth(t);
            case METAL_: return synthMetal(t);
            case DARK: return darkAmbient(t);
            case EPIC: return epic(t);
            default: return ambient(t);
        }
    }

    /** Chance that is the same every time for the same name. */
    private static final class Rnd {
        private long s;

        Rnd(String seed) {
            long h = 1125899906842597L;
            for (int i = 0; i < seed.length(); i++) h = 31 * h + seed.charAt(i);
            s = h == 0 ? 88172645463325252L : h;
            for (int i = 0; i < 8; i++) next();
        }

        private long next() {
            s ^= s << 13;
            s ^= s >>> 7;
            s ^= s << 17;
            return s;
        }

        int below(int n) {
            return (int) ((next() >>> 1) % n);
        }

        boolean chance(double p) {
            return (next() >>> 11) * (1.0 / (1L << 53)) < p;
        }

        float between(float a, float b) {
            return a + (b - a) * (float) ((next() >>> 11) * (1.0 / (1L << 53)));
        }

        String pick(String... pool) {
            return pool[below(pool.length)];
        }

        /** Two of them, not the same one twice. */
        String[] two(String... pool) {
            int a = below(pool.length), b = (a + 1 + below(pool.length - 1)) % pool.length;
            return new String[]{pool[a], pool[b]};
        }
    }

    private static Song song(Spec t) {
        return new Song(t.name, t.bpm, t.tonic, t.scale, t.chords);
    }

    private static char code(int note) {
        return note >= 0 ? (char) ('0' + note) : (char) ('a' - note - 1);
    }

    /** The note of the chord nearest to the one wanted. */
    private static int chordNote(int chord, int want, int lo, int hi) {
        int best = lo, far = 99;
        for (int v = lo; v <= hi; v++) {
            int m = Math.floorMod(v - chord, 7);
            if ((m == 0 || m == 2 || m == 4) && Math.abs(v - want) < far) {
                far = Math.abs(v - want);
                best = v;
            }
        }
        return best;
    }

    /**
     * A tune over the chords, as steps of the scale from the tonic. form has a letter for each bar:
     * bars with the same letter have the same rhythm and the same shape, fitted to their own chord.
     * A rhythm is a bar of x (a note), - (it holds) and . (nothing). Notes that start a bar, fall
     * on the first or third beat or are held long are notes of the bar's chord; the ones between
     * walk by steps, and now and then leap.
     */
    private static String tune(Rnd r, int[] chords, String[] rhythms, String form, int lo, int hi, double leap) {
        Map<Character, String> rhythm = new HashMap<>();
        Map<Character, int[]> shape = new HashMap<>();
        Map<Character, Integer> start = new HashMap<>();
        final int[] walk = {-2, -1, -1, -1, 0, 1, 1, 1, 2};
        StringBuilder out = new StringBuilder();
        int prev = (lo + hi) / 2;
        for (int b = 0; b < form.length(); b++) {
            Character f = form.charAt(b);
            if (!rhythm.containsKey(f)) {
                String rh = rhythms[r.below(rhythms.length)];
                if (rh.length() != 16) throw new IllegalArgumentException("\"" + rh + "\" is not 16 steps");
                int n = 0;
                for (int i = 0; i < 16; i++) if (rh.charAt(i) == 'x') n++;
                int[] sh = new int[n];
                for (int i = 1; i < n; i++) sh[i] = r.chance(leap) ? (r.chance(0.5) ? 1 : -1) * (3 + r.below(2)) : walk[r.below(walk.length)];
                rhythm.put(f, rh);
                shape.put(f, sh);
                start.put(f, prev + r.below(5) - 2);
            }
            int chord = chords[b % chords.length];
            char[] bar = rhythm.get(f).toCharArray();
            int[] sh = shape.get(f);
            boolean lastBar = b == form.length() - 1;
            int k = 0;
            for (int t = 0; t < 16; t++) {
                if (bar[t] != 'x') continue;
                int held = 0;
                while (t + 1 + held < 16 && bar[t + 1 + held] == '-') held++;
                int want = k == 0 ? start.get(f) : prev + sh[k];
                boolean strong = k == 0 || t % 8 == 0 || held >= 3 || lastBar && k == sh.length - 1;
                if (want > hi) want = Math.max(lo, 2 * hi - want);
                if (want < lo) want = Math.min(hi, 2 * lo - want);
                int note = strong ? chordNote(chord, want, lo, hi) : want;
                bar[t] = code(note);
                prev = note;
                k++;
            }
            if (b > 0) out.append('|');
            out.append(bar);
        }
        return out.toString();
    }

    /** Two tunes: one for the first half of a track and another, a little higher, for its second half. */
    private static String[] tunes(Rnd r, int[] chords, String[] rhythms, int lo, int hi, double leap) {
        String a = r.pick("ABACABAD", "AABAAABC", "ABABABAC", "AABCAABD"), b = r.pick("ABACABAD", "ABCBABCD", "AABAAACA", "ABABCBCD");
        return new String[]{tune(r, chords, rhythms, a, lo, hi, leap), tune(r, chords, rhythms, b, Math.min(lo + 2, hi - 5), hi, leap)};
    }

    /** Now and then another note of the chord in place of its lowest one, so a line is not the same in every track. */
    private static String vary(Rnd r, String bar, String others, double often) {
        char[] c = bar.toCharArray();
        for (int i = 1; i < c.length; i++) if (c[i] == '0' && r.chance(often)) c[i] = others.charAt(r.below(others.length()));
        return new String(c);
    }

    private static final String NO_FILL = "................";

    // ------------------------------------------------------------------ the twelve kinds of music

    /** Synthwave: the 1980s again. A steady kick, a snare in a big room, a bass in eighths, bright tunes. */
    private static Song synthwave(Spec t) {
        Rnd r = t.r;
        String[] bass = r.two("0.0.0.0.0.0.0.0.", "0000000000000000", "0.070.070.070.07", "00.000.000.000.0", "0.0.0.0.0.0.4.7.", "0.0.7.0.0.0.7.0.");
        String[] lead = tunes(r, t.chord, new String[]{"x---x---x-x-x---", "x-----x-x---....", "x-x-x---x-----..", "x---------x-x-x-",
                "x--x--x-x-------", "..x-x-x-x---x---", "x-------x---x-x-", "x-x---x-x---x---"}, 0, 9, 0.15);
        Tone voice;
        switch (r.below(3)) {
            case 0: voice = tone(SUPER, 3, 1900, 2200, 0.15f, 0.3f, 0, 0.9f).detune(0.007f); break;
            case 1: voice = tone(PULSE, 3, 2400, 1200, 0.1f, 0.25f, 0, 0.9f).duty(0.3f).glide(0.03f); break;
            default: voice = tone(SAW, 3, 2000, 1800, 0.2f, 0.25f, 0, 0.9f);
        }
        boolean fast = t.bpm >= 98;
        return song(t)
                .kick(r.two("x...x...x...x...", "x.....x.x.......", "x...x...x...x.x.", "x.......x.x....."))
                .snare(r.two("....x.......x...", "....x.......x..x", "....x......xx...")).kit(0.45f, 185, 0.15f)
                .hat(r.two("x.x.x.x.x.x.x.x.", "x-x-x-x-x-x-x-x-", "..x...x...x...x.", "x.x.x.x.x.x.x-x-"))
                .perc(TOM, r.pick("..............x-", "............x.xx", "......x.......x-"))
                .bass(tone(r.chance(0.5) ? SAW : SQUARE, 0, r.between(440, 600), 1500, 0.25f, 0.1f, 0, 0.55f), bass[0], vary(r, bass[1], "47", 0.12))
                .arp(tone(r.chance(0.5) ? SQUARE : SAW, 2 + r.below(2), 800, 2800, 0.25f, 0.08f, 0.18f, 0.5f).echo(0.45f).room(0.3f),
                        r.two("0247024702470247", "0.4.7.4.2.4.7.4.", "7420742074207420", "0479047904790479", "0.2.4.7.9.7.4.2."))
                .lead(voice.echo(0.38f).vibrato(0.005f).room(0.4f), lead)
                .pad(0.9f, r.between(1500, 1900))
                .room(0.24f, 1.8f, 0.35f, 1).sends(0.6f, 0.3f)
                .feel(0, 0.35f).echo(3, 0.3f, 0.4f).levels(1, 1, 0.8f, 0.8f, 1)
                .plan(fast
                        ? r.pick("4:kh 8:khb 8:kchbp 16:kchbpal! 8:pa< 8:kchbpa 16:KCHBpaL! 8:kchbrpl 4:p",
                                "8:a< 8:kba 8:kchba 16:kchbalp! 8:pl 8:kchbrpa 16:KCHBrpL! 8:kchbp 4:pa")
                        : r.pick("4:p 8:kbp 8:kchbpa 16:kchbpal! 8:pal< 16:KCHBpaL! 8:kchbpa 4:p",
                                "8:a< 8:kchba 16:kchbalp! 8:pl 16:KCHBrpL! 8:kchbpa 4:pa"));
    }

    /** Chiptune: an old game console. Pulse waves, a triangle for the bass, noise for the drums, chords as fast runs. */
    private static Song chiptune(Spec t) {
        Rnd r = t.r;
        String[] bass = r.two("0.7.0.7.0.7.0.7.", "0.0.7.0.0.0.7.0.", "0...7...0...7...", "0.070.070.070.07", "0.0.0.0.7.7.4.4.", "00.700.700.700.7");
        String[] lead = tunes(r, t.chord, new String[]{"x-x-x-x-x---x-x-", "x-xxx-x-x-xxx---", "x---x-x-x-x-x---", "xxx-x-x-x---x---",
                "x-x-x---x-x-x-x-", "x--x--x-x--x--x-", "x-x-xxx-x-x-x---", "x-------x-x-x-x-"}, 0, 9, 0.22);
        boolean runs = r.chance(0.6);
        Tone arp = runs
                ? tone(PULSE, 2, 9000, 0, 0, 0.1f, 0, 0.95f).duty(0.125f).chip(2).gain(0.5f)
                : tone(PULSE, 2 + r.below(2), 9000, 0, 0, 0.1f, 0.2f, 0.6f).duty(0.125f).gain(0.55f).echo(0.2f);
        String[] arps = runs ? r.two("0-------0-------", "0---0---0---0---", "0-----0-----0---", "0-------2-------")
                : r.two("0247024702470247", "0.4.7.4.2.4.7.4.", "7420742074207420", "0472047204720472");
        Song s = song(t)
                .kick(r.two("x...x...x...x...", "x..x..x.x..x..x.", "x.....x.x.....x.", "x.x...x.x.x...x.")).kickSound(62, 0.09f, 1.2f)
                .snare(r.two("....x.......x...", "....x..x....x...", "....x.......x.xx")).kit(0.7f, 240, 0.045f)
                .hat(r.two("x.x.x.x.x.x.x.x.", "x-x-x-x-x-x-x-x-", "xxx.xxx.xxx.xxx.", "x.xxx.xxx.xxx.xx"))
                .perc(BLIP, r.pick("......x.......x.", "..x...x...x...x.", "...x......x..x.."))
                .bass(tone(TRI, 1, 9000, 0, 0, 0.1f, 0, 0.8f).gain(1.5f), bass[0], vary(r, bass[1], "47", 0.1))
                .arp(arp, arps)
                .lead(tone(PULSE, 3, 9000, 0, 0, 0.1f, 0, 0.85f).duty(r.chance(0.5) ? 0.25f : 0.5f).vibrato(0.006f).echo(0.2f).gain(0.72f), lead)
                .feel(0, 0).echo(3, 0.18f, 0.3f).hold(2 + r.below(2)).levels(1, 0.9f, 0.7f, 0.7f, 1).fill("............x.xx");
        String plan = r.pick("4:a 8:kha 8:khab 16:kchabl 8:kchabrL 8:ab< 16:KCHabrl 16:kchabL 8:khab 4:a",
                "4:kh 8:khb 16:kchbal 8:kchbaL 8:al 16:KCHBarl 16:kchbarL 8:kchba 4:a");
        if (t.bpm >= 150) plan = plan.replace(" 8:khab 4:a", " 16:KCHBarL 8:khab 4:a").replace(" 8:kchba 4:a", " 16:KCHBarL 8:kchba 4:a");
        return s.plan(plan);
    }

    /** Phonk: a riff on a cowbell, a kick pushed hard, a low bass that growls, a clap on two and four. */
    private static Song phonk(Spec t) {
        Rnd r = t.r;
        String[] rh = {"x.x.x.x.x.xxx.x.", "x.xx.x.xx.x.x.x.", "x..x..x.x..x..x.", "xx.x.xx.x.x.xx.x", "x.x.xx.x.x.xx.x.", "x.x.x.xx.x.x.x.x"};
        String[] lead = {tune(r, t.chord, rh, r.pick("ABABABAC", "AAABAAAC", "ABACABAC"), 0, 8, 0.12),
                tune(r, t.chord, rh, r.pick("ABABABAC", "AABBAABC"), 2, 9, 0.12)};
        String[] bass = r.two("0..0..0...0..7..", "0-----0--0--0---", "0...0..0..a...0.", "0..0....0..7..4.");
        return song(t)
                .kick(r.two("x..x..x...x..x..", "x.....x..x..x...", "x...x..x..x...x.", "x..x....x..x..x.")).kickSound(52, 0.3f, 3.4f)
                .clap(r.two("....x.......x...", "....x.......x..x", "....x..x....x...")).kit(0.5f, 175, 0.07f)
                .hat(r.two("x.x.x.x.x.x.x.x.", "x.x.x.x.x.x.3.x.", "x-x-x-x-x-x-x-o-", "x.x.x.3.x.x.x.o."))
                .bass(tone(SINE, 0, 2000, 0, 0, 0.1f, 0.45f, 0.95f).drive(3.0f).glide(0.05f).gain(0.7f), bass)
                .arp(tone(PULSE, 2, 1200, 1800, 0.3f, 0.08f, 0.18f, 0.5f).duty(0.3f).echo(0.3f).gain(0.6f),
                        r.two("0.7.0.7.0.7.0.7.", "0..7..0..7..0.7.", "0.....0.....0...", "0..0..0..0..0..."))
                .lead(tone(COWBELL, 3, r.between(2800, 3600), 0, 0.35f, 0.1f, 0.16f, 0.6f).drive(1.6f).echo(0.2f).room(0.25f).gain(1.5f), lead)
                .pad(0.8f, r.between(520, 700))
                .room(0.2f, 1.4f, 0.5f, 0.9f).sends(0.3f, 0.5f)
                .feel(0, 0.5f).echo(3, 0.22f, 0.35f).levels(0.9f, 1, 0.8f, 1, 1).gain(0.95f)
                .plan(r.pick("4:l 8:lp 16:kchbl 8:kchbla 8:pl< 16:KCHBLa 8:kchbl 8:pa 16:KCHBLap 4:l",
                        "4:lp 8:khl 16:kchbl 16:KCHBla 8:pl 16:kchbLa 16:KCHBLap 4:l"));
    }

    /** Trap: drums at half speed with the snare on three, hats that roll, a long low bass that slides, bells on top. */
    private static Song trap(Spec t) {
        Rnd r = t.r;
        String[] lead = tunes(r, t.chord, new String[]{"x..x..x...x.x...", "x.x...x.x...x...", "x...x.x...x.x.x.", "..x.x...x.x.....",
                "x.x.x...x.x.x...", "x..x..x..x..x.x."}, 0, 9, 0.2);
        Tone voice;
        switch (r.below(3)) {
            case 0: voice = tone(FM, 3, 6000, 0, 0, 0.3f, 0.45f, 0.8f).fm(r.chance(0.5) ? 3.0 : 4.0, 0.3); break;
            case 1: voice = tone(EPIANO, 3, 5000, 0, 0, 0.3f, 0.4f, 0.8f); break;
            default: voice = tone(TRI, 3, 6000, 0, 0, 0.1f, 0.3f, 0.8f).gain(1.2f);
        }
        Song s = song(t)
                .kick(r.two("x.........x.....", "x......x..x.....", "x..x......x..x..", "x.....x......x..")).kickSound(50, 0.24f, 2.4f)
                .hat(r.two("x.x.x.x.x.x.x.x.", "x.x.x.3.x.x.x.4.", "x.x.2.x.x.x.x.6.", "x.xxx.x.x.3.x.x.", "x.x.x.x.3.x.o..."))
                .perc(r.chance(0.5) ? RIM : SNAP, r.pick("..x.......x.....", "......x.......x.", "...x.....x......"))
                .bass(tone(SINE, 0, 2000, 0, 0, 0.1f, 0.9f, 1.0f).drive(2.6f).glide(0.07f).gain(0.95f),
                        r.two("0-------..0-4---", "0-----0---------", "0---------0-7-..", "0--0------a---0-", "0-------7---4---"))
                .arp(tone(TRI, 3, 5000, 0, 0, 0.1f, 0.2f, 0.5f).echo(0.45f).room(0.3f).gain(0.55f),
                        r.two("0.4.7.4.0.4.7.4.", "0..4..7..4..0.4.", "7.4.2.4.7.4.2.4.", "0.....7.....4..."))
                .lead(voice.echo(0.4f).room(0.5f), lead)
                .pad(0.7f, r.between(700, 950))
                .room(0.24f, 2.2f, 0.45f, 1.1f).sends(0.5f, 0.5f)
                .feel(0, 0.2f).echo(3, 0.3f, 0.4f).levels(1, 1, 0.7f, 0.6f, 1).fill(NO_FILL).gain(0.95f)
                .plan(r.pick("8:al 8:alp 16:kchbal 8:kchbl 8:pa< 16:KCHBaL 16:kchbalp 8:kchb 8:al",
                        "4:ap 8:khal 16:kchbal 16:KCHBaL 8:pl 16:kchbrl 16:KCHBraLp 8:kchba 4:a"));
        String[] hit = r.two("........x.......", "........x.....x.", "........x......3", "....-...x.......");
        if (r.chance(0.5)) s.snare(hit).kit(0.4f, 215, 0.085f);
        else s.clap(hit).kit(0.4f, 175, 0.07f);
        return s;
    }

    /** Industrial: a factory. A driven kick and bass in sixteenths, struck iron, short harsh tunes. */
    private static Song industrial(Spec t) {
        Rnd r = t.r;
        String[] lead = tunes(r, t.chord, new String[]{"x-x-..x---..x-x-", "x---....x-x-x---", "x-..x-..x-..x---", "..x-x-x-....x---",
                "x-------x-..x-x-"}, -3, 6, 0.18);
        String[] bass = r.two("00.000.000.000.0", "0.00.0.00.0.00.0", "0000000000000000", "0.0.00.00.0.00.0", "00.00.00.00.00.0", "0.00.0.00.0.01.0");
        boolean slow = t.bpm < 112;
        return song(t)
                .kick(r.two("x...x...x...x...", "x..x..x.x..x..x.", "x.x...x.x.x...x.", "x...x..xx...x.x.")).kickSound(54, 0.2f, 3.8f)
                .snare(r.two("....x.......x...", "....x.......x.xx", "....x..x....x...")).kit(0.6f, 150, 0.1f)
                .hat(r.two("x-x-x-x-x-x-x-x-", "xxxxxxxxxxxxxxxx", "x.x.x.x.x.x.x.x.", "x-x-x-x-x-x-x-2-"))
                .perc(METAL, r.two("..x...x...x...x.", "x.....x....x....", "...x..x....x..x.", "......x.......x."))
                .bass(tone(r.chance(0.5) ? SAW : SQUARE, 0, r.between(600, 800), 1600, 0.35f, 0.08f, 0, 0.5f).drive(3.5f), bass)
                .accent(r.pick("x..x..x...x..x..", "x...x...x...x...", "x.....x...x....."))
                .arp(tone(PULSE, 2, 1800, 1500, 0.4f, 0.06f, 0.12f, 0.45f).duty(0.2f).drive(2.5f).gain(0.6f).echo(0.2f),
                        r.two("0.0.1.0.0.0.1.0.", "0..0..1.0..0..2.", "7.0.7.0.7.0.7.0.", "0.0.0.0.2.0.1.0."))
                .lead((r.chance(0.5) ? tone(REESE, 3, 1500, 1500, 0.3f, 0.3f, 0, 0.9f).detune(0.012f) : tone(SQUARE, 3, 1400, 1600, 0.3f, 0.2f, 0, 0.9f))
                        .drive(2.5f).glide(0.06f).echo(0.3f).room(0.3f), lead)
                .stab(2000, 0.12f, r.two("x..x..x.........", "x.......x.......", "..x...x...x...x.", "x.x..x.........."))
                .room(0.15f, 1.0f, 0.6f, 0.7f).sends(0.5f, 0.2f)
                .feel(0, 0.4f).echo(3, 0.2f, 0.35f).levels(0.95f, 1, 0.6f, 0.9f, 0.75f).fill("............x.xx").gain(0.85f)
                .plan(slow
                        ? r.pick("4:kb 8:khb 16:kchbr 8:kchbra 8:rs< 16:KCHBrl 8:bl^_ 8:KCHBRls! 4:kb",
                                "4:r 8:kbr 16:kchbra 16:KCHBrl 8:rsa 8:kchbrLs 8:bl^_ 8:KCHBRLs! 4:kb")
                        : r.pick("4:kb 8:khb 16:kchbr 8:kchbra 8:rs< 16:KCHBrl 8:kchbras 8:bl^_ 16:KCHBRls! 4:kb",
                                "4:r 8:kbr 16:kchbra 16:KCHBrl 8:rsa 16:kchbrLs 8:bl^_ 16:KCHBRLs! 4:kb"));
    }

    /** Glitch: a beat that trips over itself. Broken drums, quick rolls, steps that repeat, glassy bells. */
    private static Song glitch(Spec t) {
        Rnd r = t.r;
        String[] lead = tunes(r, t.chord, new String[]{"x-..x-x-..x-x---", "x---..x-x-..x-..", "..x-x-..x---x-x-", "x-x-x-..x-..x---",
                "x--x--x-..x-x-..", "x-......x-x-x---"}, 0, 9, 0.3);
        double bell = new double[]{7.0, 3.5, 5.0}[r.below(3)];
        String plan = r.pick("4:a 8:kha 8:kchabg 16:kchabrlg 8:asl 16:KCHabRLg 8:kchabg 8:kchabrlg 4:a",
                "8:ar 8:khab 16:kchabrg 8:kchablg 8:sl 16:KCHabRLg 8:kchabsg 4:a");
        if (t.bpm >= 130) plan = plan.replace(" 4:a", " 16:kchabrLg 4:a");
        return song(t)
                .kick(r.two("x.....x..x......", "x..x.....x..x...", "x.......x.x..x..", "x.x......x....x.")).kickSound(56, 0.12f, 1.8f)
                .snare(r.two("....x.......x...", "....x......x..3.", "....x..x.....x..", "......x.....x.2.")).kit(0.6f, 235, 0.045f)
                .hat(r.two("x.x.3.x.x.x.x.4.", "x-x-x-3-x-x-2-x-", "x..x.2x..x.x.3..", "2.x.x.x.3.x.x.x."))
                .perc(r.chance(0.5) ? BLIP : METAL, r.two("..x....x....x...", ".x....x...x....x", "......x..x......", "x....x....x....x"))
                .stutter(r.pick("..............2.", "......2.......4.", "..............33", ".......4......2."))
                .bass(r.chance(0.5) ? tone(FM, 0, 3000, 0, 0, 0.12f, 0.25f, 0.6f).fm(1.0, 0.5).gain(1.3f) : tone(SUB, 0, 500, 900, 0.3f, 0.07f, 0.2f, 0.5f),
                        r.two("0..0.....0..0.7.", "0.0...0..0....4.", "0.....0.0..a..0.", "00....0...0.7..."))
                .arp(tone(FM, 3, 7000, 0, 0, 0.15f, 0.25f, 0.6f).fm(bell, 0.4).echo(0.5f).room(0.3f).gain(0.7f),
                        r.two("0.4.7.9.7.4.2.4.", "07.4.07.4.07.4.0", "0..4..7..9..7..4", "9.7.4.2.0.2.4.7."))
                .lead((r.chance(0.5) ? tone(PULSE, 3, 5000, 0, 0, 0.1f, 0.3f, 0.7f).duty(0.2f) : tone(FM, 3, 8000, 0, 0, 0.3f, 0.5f, 0.8f).fm(2.0, 0.5))
                        .echo(0.4f).room(0.3f), lead)
                .chords(KEYS, true, 1, 1).stab(3000, 0.25f, r.two("x.....x.........", "...x......x.....", "x..x..x.........", "......x.....x..."))
                .room(0.16f, 0.9f, 0.4f, 0.6f).sends(0.3f, 0.3f)
                .feel(0, 0.1f).echo(3, 0.3f, 0.45f).hold(r.chance(0.4) ? 2 : 1).levels(1, 0.9f, 0.7f, 0.7f, 1).fill(NO_FILL).gain(1.25f)
                .plan(plan);
    }

    /** Trip hop: a slow, heavy break with ghost notes, a deep bass that slides, dark keys, a lonely tune far off. */
    private static Song tripHop(Spec t) {
        Rnd r = t.r;
        String[] lead = tunes(r, t.chord, new String[]{"x-----..x---x---", "....x---x-x-----", "x---------..x-x-", "x-x---x---------",
                "..x-----x---....", "x---x---x-------"}, -2, 7, 0.15);
        Tone voice;
        switch (r.below(3)) {
            case 0: voice = tone(SINE, 3, 5000, 0, 0, 0.2f, 0, 1.0f).glide(0.08f).vibrato(0.007f).attack(0.05f); break;
            case 1: voice = tone(FM, 3, 5000, 0, 0, 0.4f, 0.7f, 0.9f).fm(2.0, 0.35); break;
            default: voice = tone(EPIANO, 3, 4000, 0, 0, 0.35f, 0.6f, 0.9f);
        }
        return song(t)
                .kick(r.two("x.......-.x.....", "x..x......x.....", "x.....x...x..x..", "x.........x.x...")).kickSound(47, 0.26f, 2.2f)
                .snare(r.two("....x.......x...", "....x..-.-..x...", "....x.......x..-", "....x....-..x.-.")).kit(0.3f, 160, 0.12f)
                .hat(r.two("x.x.x.x.x.x.x.x.", "x-x-x-x-x-x-x-o-", "x.x-x.x.x.x-x.o.", "..x...x...x...o."))
                .perc(r.chance(0.5) ? RIM : CONGA, r.pick("......x........x", "..x......x......", ".........x....x."))
                .bass(tone(SUB, 0, 340, 300, 0.15f, 0.12f, 0, 0.95f).glide(0.05f),
                        r.two("0-----..0-..a-0-", "0---------..0-4-", "0-..0-..0---c---", "0-------a---0---", "0---..0-----2-4-"))
                .arp(tone(FM, 3, 5000, 0, 0, 0.4f, 0.6f, 0.9f).room(0.6f).echo(0.5f).gain(0.6f),
                        r.two("0.....4.....7...", "....7...4.......", "0...2...4...2...", "........7.....9."))
                .lead(voice.room(0.6f).echo(0.45f), lead)
                .chords(KEYS, true, 0, 1).pad(0.9f, r.between(800, 1100))
                .stab(1800, 0.7f, r.two("x.......x..x....", "x...............", "..x.......x.....", "x.....x........."))
                .room(0.22f, 2.0f, 0.5f, 1.1f).sends(0.35f, 0.4f)
                .tape(0.0012f, 0.5f, 7500)
                .feel(r.between(0.08f, 0.16f), 0.2f).echo(3, 0.3f, 0.45f).levels(1, 1, 0.6f, 0.6f, 0.9f).fill("............-.x.").gain(0.92f)
                .plan(t.bpm < 84 ? "4:p 8:khp 8:kchbp 16:kchbpl 8:bsl 16:KCHbpL 4:p" : "4:p 8:khp 8:kchb 16:kchbpl 8:bsla 16:KCHbpL 8:kchbsr 4:p");
    }

    /** Dub: the drums drop on two and four, short chords off the beat that echo on and on, a round bass that sings. */
    private static Song dub(Spec t) {
        Rnd r = t.r;
        String[] rh = {"x---x-x-........", "........x-x-x---", "x-----..x---....", "..x-x---........", "x-x-x---....x---", "................"};
        String[] lead = {tune(r, t.chord, rh, r.pick("ABACABAD", "AABAAABC"), -2, 7, 0.15), tune(r, t.chord, rh, r.pick("ABCBABCD", "ABABCBCD"), 0, 8, 0.15)};
        String plan = r.pick("4:s 8:khsb 8:kchsb 8:kchsbl 4:bs 8:KCHsbL 8:kchsbr 4:s", "4:sb 8:kchsb 8:kchsbl 8:kchsbra 4:hbs 8:KCHsbrL 8:kchsbl 4:s");
        if (t.bpm >= 70) plan = plan.replace(" 4:s", " 8:KCHsbra 4:s");
        return song(t)
                .kick(r.two("....x.......x...", "x...x...x...x...", "....x.....x.x...", "x.......x.......")).kickSound(48, 0.24f, 1.8f)
                .snare(r.two("....x.......x...", "....x.......x.-.", "....x..-....x...")).kit(0.25f, 250, 0.05f)
                .hat(r.two("x.x.x.x.x.x.x.x.", "x-x-x-x-x-x-x-x-", "..x...x...x...x.", "x.x.x-x.x.x.x-x."))
                .perc(r.chance(0.5) ? TOM : RIM, r.pick("..............x-", "......x.........", "..........x..x..", "x..............."))
                .bass(tone(SUB, 0, 300, 150, 0.1f, 0.15f, 0, 0.9f).gain(1.2f),
                        r.two("0..0..2.4...0...", "0-..0-..a-..0-4-", "0...4..0....2.4.", "0-0-..4-..2-0-..", "0.....0.2.4.0...", "0..0....7..4..2."))
                .arp(tone(SOFT, 2, 4000, 0, 0, 0.1f, 0.15f, 0.5f).gain(0.6f).echo(0.2f),
                        r.two("..0.4...0.4.....", ".4.0.4.0.4.0.4.0", "....7.......4...", "0.......7......."))
                .lead((r.chance(0.5) ? tone(SQUARE, 3, 1300, 600, 0.2f, 0.2f, 0, 0.9f) : tone(SOFT, 3, 4500, 0, 0, 0.2f, 0, 0.9f).gain(1.2f))
                        .vibrato(0.005f).echo(0.6f).room(0.4f).gain(1.0f), lead)
                .chords(r.chance(0.5) ? ORGAN : SAWS, false, 0, 1)
                .stab(1500, 0.11f, r.two("..x...x...x...x.", "..x...x...x..xx.", "..x..xx...x...x."))
                .room(0.3f, 2.4f, 0.5f, 1.0f).sends(0.6f, 0.4f)
                .feel(r.between(0.06f, 0.12f), 0).echo(3, 0.5f, 0.62f).echoTone(0.22f).levels(1.1f, 0.8f, 0.5f, 0.7f, 1).fill(NO_FILL).stabGain(2.6f).gain(1.3f)
                .plan(plan);
    }

    /** Downtempo: an easy groove. A soft kick, hand drums, a warm bass, plucked notes that echo, a tune like a flute. */
    private static Song downtempo(Spec t) {
        Rnd r = t.r;
        String[] lead = tunes(r, t.chord, new String[]{"x-------x---x---", "x---x-x---------", "....x---x-x-x---", "x-----x-----x---",
                "x-x-x-----......", "x---------x-x---"}, 0, 9, 0.15);
        Tone voice;
        switch (r.below(3)) {
            case 0: voice = tone(SOFT, 3, 5000, 0, 0, 0.2f, 0, 0.95f).attack(0.04f).gain(1.2f); break;
            case 1: voice = tone(TRI, 3, 5000, 0, 0, 0.2f, 0, 0.95f).attack(0.03f); break;
            default: voice = tone(SINE, 3, 5000, 0, 0, 0.2f, 0, 0.95f).glide(0.05f);
        }
        return song(t)
                .kick(r.two("x.....x...x.....", "x.........x..x..", "x...x.....x.....", "x.....x.x.......")).kickSound(50, 0.2f, 1.7f)
                .clap(r.two("....x.......x...", "....x.......x.-.", "............x...")).kit(0.3f, 175, 0.07f)
                .hat(r.two("x-x-x-x-x-x-x-x-", "x-o-x-x-x-o-x-x-", "..x...x...x...o.", "x.x-x.x-x.x-x.o-"))
                .perc(r.chance(0.5) ? CONGA : SHAKER, r.two("..x..x....x..x..", "x..x..x...x..x..", ".x...x.x.x...x..", "..x.x...x.x...x."))
                .bass(tone(SUB, 0, 400, 500, 0.2f, 0.1f, 0, 0.8f),
                        r.two("0..0..0...0.4.7.", "0-----0-..0-4-..", "0...0.a.0.....4.", "0-..0-..7-..4-..", "0.0...0.0..4..7."))
                .arp(tone(SAW, 2 + r.below(2), 650, 2600, 0.3f, 0.08f, 0.2f, 0.5f).echo(0.55f).room(0.3f),
                        r.two("0..4..7.0..4..7.", "0.4.7.4.9.7.4.2.", "..0...4...7...4.", "0.7.4.7.2.7.4.7."))
                .lead(voice.vibrato(0.005f).echo(0.4f).room(0.5f), lead)
                .chords(SAWS, true, 0, 1).pad(0.85f, r.between(1200, 1500))
                .room(0.25f, 2.0f, 0.4f, 1.1f).sends(0.4f, 0.4f)
                .feel(r.between(0.03f, 0.08f), 0.3f).echo(3, 0.32f, 0.45f).levels(1, 0.7f, 0.6f, 0.8f, 1).fill(NO_FILL)
                .plan(r.pick("4:pa 8:khpab 16:kchrpab 8:pal 16:kchrpabl 8:pa< 16:KCHRpabL 4:p",
                        "8:pa< 8:khrpa 16:kchrpabl 8:rpal 16:KCHRpabL 8:kchrpab 8:khpal 4:p"));
    }

    /** Lo-fi: a tape of someone's beats. Dusty electric-piano chords, lazy swung drums, a record that crackles. */
    private static Song loFi(Spec t) {
        Rnd r = t.r;
        String[] lead = tunes(r, t.chord, new String[]{"x---..x-x---....", "..x-x---..x-----", "x-x-..x---......", "....x-x-x---x---",
                "x-----..x-x-....", "x---x---........", "..x---x-..x-x---"}, 0, 9, 0.15);
        Tone voice;
        switch (r.below(3)) {
            case 0: voice = tone(EPIANO, 3, 3500, 0, 0, 0.35f, 0.6f, 0.9f); break;
            case 1: voice = tone(SOFT, 3, 4000, 0, 0, 0.2f, 0, 0.9f).vibrato(0.005f).gain(1.2f); break;
            default: voice = tone(TRI, 3, 4000, 0, 0, 0.2f, 0.8f, 0.9f);
        }
        return song(t)
                .kick(r.two("x.........x.....", "x......x..x.....", "x.....x...x.....", "x..x......x.....")).kickSound(50, 0.17f, 1.3f)
                .snare(r.two("....x.......x...", "....x.......x.-.", "....x..-....x...")).kit(0.12f, 190, 0.05f)
                .hat(r.two("x.x.x.x.x.x.x.x.", "x.x-x.x.x-x.x.x-", "..x...x...x...x.", "x.x.x.x.x.x.x.o."))
                .perc(r.chance(0.5) ? SNAP : SHAKER, r.pick("..........x.....", "......x.......x.", "..x.......x....."))
                .bass(tone(TRI, 0, 900, 0, 0, 0.1f, 0, 0.95f).gain(1.5f).drive(1.4f),
                        r.two("0---..0---4---..", "0-----..0-2-4-..", "0-------..0-4---", "0---a---0-----..", "0-..0-....7-4-.."))
                .arp(tone(EPIANO, 2 + r.below(2), 3000, 0, 0, 0.3f, 0.5f, 0.9f).gain(0.7f).room(0.4f).echo(0.3f),
                        r.two("0...4...7...4...", "....7.....4.....", "0.....4.....7...", "..4...7...9...7."))
                .lead(voice.room(0.4f).echo(0.25f), lead)
                .chords(KEYS, true, 0, 1).stab(2200, 0.9f, r.two("x.........x.....", "x.....x.........", "x..x......x.....", "x.......x......."))
                .room(0.18f, 1.2f, 0.5f, 0.8f).sends(0.3f, 0.4f)
                .tape(0.0022f, 0.9f, 5200)
                .feel(r.between(0.14f, 0.22f), 0.3f).echo(3, 0.2f, 0.3f).levels(0.9f, 0.55f, 0.45f, 0.6f, 1).fill(NO_FILL)
                .plan(t.bpm >= 80
                        ? r.pick("4:s 8:khsb 8:kchsbl 8:kchsbra 4:sl 8:KCHsbL 8:kchsbrla 8:KCHsbrL 4:s",
                                "4:sa 8:khsba 8:kchsbl 4:sb 8:kchsbrL 8:KCHsbl 8:kchsbra 8:KCHsbraL 4:s")
                        : r.pick("4:s 8:khsb 8:kchsbl 8:kchsbra 4:sl 8:KCHsbL 8:kchsbrla 4:s",
                                "4:sa 8:khsba 8:kchsbl 4:sb 8:kchsbrL 8:KCHsbl 8:kchsba 4:s"));
    }

    /** Vaporwave: shop music slowed down on a worn tape. Lush chords, a big slow snare, a tune that slides. */
    private static Song vaporwave(Spec t) {
        Rnd r = t.r;
        String[] lead = tunes(r, t.chord, new String[]{"x-----x-x-------", "x---x---x-x-x---", "..x-x-----x-----", "x-------..x-x-x-",
                "x-x-x-------....", "x---------x---x-"}, 0, 9, 0.12);
        Tone voice;
        switch (r.below(3)) {
            case 0: voice = tone(SAW, 3, 1500, 900, 0.15f, 0.3f, 0, 0.95f).glide(0.07f).gain(0.8f); break;
            case 1: voice = tone(EPIANO, 3, 4000, 0, 0, 0.35f, 0.7f, 0.95f); break;
            default: voice = tone(SOFT, 3, 4500, 0, 0, 0.2f, 0, 0.95f).glide(0.06f).gain(1.2f);
        }
        String plan = r.pick("4:p 8:kchpb 8:kchpba 8:kchpbl 4:pa 8:KCHpbL 8:kchpbal 4:p", "4:pa 8:kpb 8:kchpbl 8:kchpba 4:pl 8:KCHpbaL 8:kchpbl 4:p");
        if (t.bpm >= 76) plan = plan.replace(" 4:p", " 8:KCHpbal 4:p");
        return song(t)
                .kick(r.two("x.........x.....", "x.....x...x.....", "x.......x.......", "x..x......x.....")).kickSound(48, 0.22f, 1.6f)
                .snare(r.two("....x.......x...", "........x.......", "....x.......x..x")).kit(0.25f, 165, 0.15f)
                .hat(r.two("x.x.x.x.x.x.x.x.", "..x...x...x...x.", "x...x...x...x..."))
                .bass(r.chance(0.5) ? tone(SQUARE, 0, 420, 500, 0.15f, 0.12f, 0, 0.8f) : tone(SUB, 0, 380, 300, 0.15f, 0.12f, 0, 0.8f),
                        r.two("0..0....0.4...7.", "0-----..0---4---", "0...0..0..4.7...", "0-..0-....a-0-.."))
                .arp(tone(FM, 3, 6000, 0, 0, 0.4f, 0.8f, 0.9f).fm(3.5, 0.25).echo(0.5f).room(0.6f).gain(0.6f),
                        r.two("0...4...7...4...", "..7...4...2...4.", "0.4.7.9.7.4.2.4.", "9...7...4...2..."))
                .lead(voice.vibrato(0.007f).echo(0.35f).room(0.6f), lead)
                .chords(r.chance(0.5) ? KEYS : SAWS, true, 0, 0.5f).pad(1.0f, r.between(1150, 1450))
                .room(0.4f, 3.2f, 0.5f, 1.4f).sends(0.8f, 0.6f)
                .tape(0.0045f, 0.35f, 4800)
                .feel(0.04f, 0.25f).echo(3, 0.3f, 0.45f).levels(0.9f, 0.9f, 0.5f, 0.6f, 1).fill(NO_FILL)
                .plan(plan);
    }

    /** Ambient: hardly a beat. Chords that come and go slowly in a huge room, a low note under them, bells and a long tune. */
    private static Song ambient(Spec t) {
        Rnd r = t.r;
        String[] rh = {"x---------------", "x-------x-------", "x-----------x---", "....x-----------", "x-------....x---", "x---x-----------"};
        String[] lead = {tune(r, t.chord, rh, r.pick("ABACABAD", "AABAAABC"), 0, 7, 0.1), tune(r, t.chord, rh, r.pick("ABCBABCD", "ABABCBCD"), 2, 9, 0.1)};
        Tone voice;
        switch (r.below(3)) {
            case 0: voice = tone(SOFT, 3, 4500, 0, 0, 0.3f, 0, 1.0f).gain(1.2f); break;
            case 1: voice = tone(SINE, 3, 4500, 0, 0, 0.3f, 0, 1.0f); break;
            default: voice = tone(TRI, 3, 3000, 0, 0, 0.3f, 0, 1.0f).gain(0.9f);
        }
        boolean pulse = r.chance(0.4);
        String plan;
        if (pulse) plan = t.bpm >= 64 ? "4:p 8:pa 8:pabh 8:kpabhl 8:pal 8:kpabhL 4:pa 4:p" : "4:p 8:pa 8:pabh 8:kpabhl 4:pa 8:kpabhL 4:p";
        else plan = t.bpm >= 64 ? r.pick("4:p 8:pa 8:pab 8:pabl 8:pal 8:pabL 4:pa 4:p", "8:p< 8:pab 8:pabl 8:pa 8:pabL 8:pal 4:p")
                : r.pick("4:p 8:pa 8:pab 8:pabl 4:pa 8:pabL 4:p", "8:p< 8:pab 8:pabl 8:pabL 8:pal 4:p");
        return song(t)
                .kick("x.......x.......", "x...............").kickSound(46, 0.3f, 1.0f).kit(0.04f, 175, 0.07f)
                .hat("..x...x...x...x.", "..x.......x.....")
                .bass(tone(SUB, 0, 260, 0, 0.1f, 0.2f, 0, 1.0f).attack(0.3f).release(1.2f), "0---------------", r.pick("0-------4-------", "0-----------a---"))
                .arp(tone(FM, 3, 6000, 0, 0, 0.5f, 1.2f, 1.0f).fm(new double[]{3.5, 2.0, 7.0}[r.below(3)], 0.3).release(1.5f).room(0.9f).echo(0.5f).gain(0.8f),
                        r.two("0.......4.......", "....7.......2...", "0.....4.....7...", "........9.......", "4...........0...", "0...2...4...7..."))
                .lead(voice.attack(0.35f).release(0.9f).vibrato(0.004f).room(0.8f).echo(0.4f), lead)
                .chords(r.chance(0.5) ? ORGAN : SAWS, true, 0, 0.06f).pad(1.0f, r.between(950, 1250))
                .room(0.5f, 5.5f, 0.45f, 1.7f).sends(0.6f, 0.7f)
                .feel(0, 0).echo(6, 0.35f, 0.5f).levels(0.55f, 1, 0.25f, 1, 1).fill(NO_FILL).gain(0.66f)
                .plan(plan);
    }

    // ------------------------------------------------------------------ the four dark kinds: low and heavy

    /**
     * Darksynth: heavy metal played on synthesizers. A sawing riff in sixteenths an octave above the
     * bass, like a muted guitar, a sub bass under it, two kick drums, a snare like a slammed door,
     * and a lead that screams. Everything sits low; little is left of the highs.
     */
    private static Song darksynth(Spec t) {
        Rnd r = t.r;
        String[] lead = tunes(r, t.chord, new String[]{"x-x-x---x-x-x---", "x---x-x-....x-x-", "x-------x-x-x-x-", "x-x---x-x---x---",
                "..x-x-x-x-------", "x--x--x-x--x--x-"}, -3, 6, 0.22);
        String[] riff = r.two("0000000000000000", "000.000.000.0010", "0.000.000.000.00", "0000001000000070", "00.00.0000.00.01", "0000000400000001");
        String[] sub = r.two("0---0---0---0---", "0-----0-0-------", "0---------0-0---", "0-0---0-0-0---0-");
        boolean fast = t.bpm >= 118;
        return song(t)
                .kick(r.two("x...x...x...x...", "x.xxx.xxx.xxx.xx", "xx..xx..xx..xx..", "x..xx..xx..xx.xx", "xxxxxxxxxxxxxxxx")).kickSound(46, 0.24f, 4.2f)
                .snare(r.two("....x.......x...", "........x.......", "....x.......x.xx", "....x..x....x...")).kit(0.7f, 160, 0.17f)
                .hat(r.two("x.x.x.x.x.x.x.x.", "x-x-x-x-x-x-x-x-", "x...x...x...x...", "..x...x...x...x."))
                .perc(TOM, r.two("............x.xx", "..........x.x.x.", "......x.......xx", "x.....x.....x..."))
                .bass(tone(SUB, 0, 480, 0, 0.1f, 0.15f, 0, 0.95f).drive(2.4f).gain(1.2f), sub)
                .accent(r.pick("x...x...x...x...", "x..x..x...x..x..", "x.....x.x.....x."))
                .arp(tone(r.chance(0.5) ? SAW : REESE, 1, r.between(850, 1200), 1700, 0.3f, 0.05f, 0.1f, 0.42f).drive(4.5f).detune(0.01f).gain(0.95f), riff)
                .lead((r.chance(0.5) ? tone(SUPER, 2, 2400, 1700, 0.25f, 0.3f, 0, 0.92f).detune(0.009f) : tone(SAW, 2, 2200, 2000, 0.3f, 0.25f, 0, 0.92f))
                        .drive(3f).glide(0.05f).vibrato(0.007f).echo(0.32f).room(0.35f), lead)
                .chords(SAWS, false, -1, 1).pad(0.8f, r.between(650, 900))
                .stab(1400, 0.16f, r.two("x.......x.......", "x..x..x.........", "x.....x...x.....", "x...........x.x."))
                .room(0.2f, 1.6f, 0.55f, 1.1f).sends(0.55f, 0.3f).tape(0, 0, 8000)
                .feel(0, 0.45f).echo(3, 0.25f, 0.38f).levels(1, 1, 0.45f, 0.9f, 1.1f).fill("........x.x.xxxx").gain(0.64f)
                .plan(fast
                        ? r.pick("4:pa 8:kba 16:kchbar 16:KCHBarl 8:pas< 16:kchbals 8:bl^_ 16:KCHBARLs! 4:pa",
                                "4:a 8:kbap 16:kchbar 16:KCHBarl 8:pl< 16:kchbaLs 8:kbr^ 16:KCHBARLs! 4:pb")
                        : r.pick("4:pa 8:kba 16:kchbar 16:KCHBarl 8:pas< 8:bl^_ 16:KCHBARLs! 4:pa",
                                "4:a 8:kbap 16:kchbar 16:KCHBarl 8:pl< 8:kbr^ 16:KCHBARLs! 4:pb"));
    }

    /**
     * Synth metal: epic metal on synthesizers. The riff gallops (one long, two short), the kick drum
     * gallops with it, the snare lands on two and four, toms roll into every turn, and over it
     * a tune that soars, with an organ of chords behind.
     */
    private static Song synthMetal(Spec t) {
        Rnd r = t.r;
        String[] lead = tunes(r, t.chord, new String[]{"x---x---x-x-x-x-", "x-------x---x---", "x-x-x-x-x-------", "x---x-x-x---x-x-",
                "x-----x-x---x---", "x-x-x---x-x-x---"}, 0, 9, 0.24);
        String[] riff = r.two("0.000.000.000.00", "0.000.004.000.07", "0.000.000.004.07", "0000.000.000.000", "0.000.070.000.04", "0.0.00.0.00.0.00");
        boolean fast = t.bpm >= 140;
        return song(t)
                .kick(r.two("x.xxx.xxx.xxx.xx", "xxxxxxxxxxxxxxxx", "x.x.x.x.x.x.x.x.", "x.xxx.x.x.xxx.x.")).kickSound(48, 0.18f, 3.8f)
                .snare(r.two("....x.......x...", "....x.......x.xx", "........x.......", "....x..x....x...")).kit(0.65f, 185, 0.14f)
                .hat(r.two("x.x.x.x.x.x.x.x.", "x...x...x...x...", "x-x-x-x-x-x-x-x-"))
                .perc(TOM, r.two("............xxxx", "........x.x.xxxx", "......xx......xx", "..........xxx.xx"))
                .bass(tone(SAW, 0, r.between(520, 700), 900, 0.2f, 0.08f, 0, 0.6f).drive(3f).gain(1.15f), riff[0], vary(r, riff[1], "47", 0.08))
                .accent("x...x...x...x...")
                .arp(tone(SAW, 1, r.between(1000, 1400), 1600, 0.25f, 0.05f, 0.12f, 0.45f).drive(4f).detune(0.012f).gain(0.85f), riff[0],
                        r.pick("0247024702470247", "0.4.7.4.0.4.7.4.", "7420742074207420"))
                .lead((r.chance(0.6) ? tone(SUPER, 3, 2600, 1800, 0.2f, 0.3f, 0, 0.94f).detune(0.008f) : tone(PULSE, 3, 2600, 1400, 0.15f, 0.25f, 0, 0.94f).duty(0.35f))
                        .drive(2.2f).glide(0.04f).vibrato(0.008f).echo(0.4f).room(0.45f).gain(0.9f), lead)
                .chords(ORGAN, false, -1, 1).pad(0.85f, r.between(900, 1200))
                .stab(1700, 0.2f, r.two("x.......x.......", "x.....x.....x...", "x...x.......x...", "x..............."))
                .room(0.26f, 2.2f, 0.45f, 1.2f).sends(0.6f, 0.35f).tape(0, 0, 9500)
                .feel(0, 0.4f).echo(3, 0.28f, 0.4f).levels(0.95f, 1, 0.5f, 0.95f, 1.1f).fill("........x.x.xxxx").gain(0.66f)
                .plan(fast
                        ? r.pick("8:pa 8:kba 16:kchbar 16:KCHBarl 8:pl< 16:kchbals 8:kbr^ 16:KCHBARLs! 8:kchbal 8:pa",
                                "8:pl 8:kbar 16:kchbar 16:KCHBaRl 8:pa< 16:kchbaLs 8:kbr^ 16:KCHBARLs! 8:kchbaL 8:pb")
                        : r.pick("4:pa 8:kba 16:kchbar 16:KCHBarl 8:pl< 16:kchbals 8:kbr^ 16:KCHBARLs! 4:pa",
                                "4:pl 8:kbar 16:kchbar 16:KCHBaRl 8:pa< 16:kchbaLs 8:kbr^ 16:KCHBARLs! 4:pb"));
    }

    /**
     * Dark ambient: foreboding. A drone on the lowest note that never lets go, a second one growling
     * an octave up, chords an octave under their usual place, a war drum now and then in a huge
     * room, a low horn with a few slow notes, and a bell far off.
     */
    private static Song darkAmbient(Spec t) {
        Rnd r = t.r;
        String[] rh = {"x---------------", "x-------x-------", "x-----------x---", "....x-----------", "x-------....x---"};
        String[] lead = {tune(r, t.chord, rh, r.pick("ABACABAD", "AABAAABC"), -5, 2, 0.08), tune(r, t.chord, rh, r.pick("ABCBABCD", "ABABCBCD"), -3, 4, 0.08)};
        Tone horn = r.chance(0.5) ? tone(SAW, 2, 1100, 700, 0.1f, 0.6f, 0, 1.0f).gain(1.15f) : tone(SOFT, 2, 2200, 0, 0, 0.3f, 0, 1.0f).gain(1.4f);
        boolean slow = t.bpm < 58;
        return song(t)
                .kick(r.two("x...............", "x.........x.....", "x.....x.........", "x.............x.")).kickSound(41, 0.55f, 2.6f).kit(0.2f, 150, 0.2f)
                .hat("................", "................")
                .perc(r.chance(0.5) ? TOM : METAL, r.two("........x.......", "......x.......x.", "..........x.....", "....x.......x..."))
                .bass(tone(SUB, 0, 420, 0, 0.1f, 0.2f, 0, 1.0f).attack(0.4f).release(1.5f).drive(3.2f).gain(1.1f), "0---------------", r.pick("0-------a-------", "0-----------1---"))
                .arp(tone(REESE, 1, r.between(650, 850), 400, 0.2f, 1.2f, 0, 1.0f).attack(0.6f).release(1.2f).detune(0.014f).drive(2.2f).room(0.5f).gain(1.1f),
                        r.two("0---------------", "0-------4-------", "0-----------1---", "0-------0---a---"))
                .lead(horn.attack(0.3f).release(1.0f).vibrato(0.003f).room(0.85f).echo(0.4f), lead)
                .chords(r.chance(0.5) ? ORGAN : SAWS, false, -1, 0.05f).pad(1.1f, r.between(700, 900))
                .stab(900, 0.5f, "x...............", "........x.......")
                .room(0.55f, 6.5f, 0.6f, 1.9f).sends(0.9f, 0.7f).tape(0.0015f, 0, 5200)
                .feel(0, 0).echo(6, 0.3f, 0.5f).levels(1, 1, 0, 0.8f, 1.15f).fill(NO_FILL).gain(0.46f)
                .plan(slow
                        ? r.pick("4:pb 8:pba 8:kpbar 8:kpbal 4:pb< 8:kpbarLs", "4:p 8:pba 8:kpba 8:kpbarl 4:pa< 8:kpbarLs")
                        : r.pick("4:pb 8:pba 8:kpbar 8:kpbal 4:pa< 8:kpbarLs 4:kpbl 4:pb", "4:p 8:pba 8:kpba 8:kpbarl 4:pb< 8:kpbarLs 4:kpbal 4:pb"));
    }

    /**
     * Epic soundtrack: a fantasy film score on synthesizers. Low strings saw out a short figure
     * over and over, a bass holds the chord under them, war drums and toms march, a horn carries
     * a slow, wide tune, and a choir of chords fills the hall.
     */
    private static Song epic(Spec t) {
        Rnd r = t.r;
        String[] lead = tunes(r, t.chord, new String[]{"x-------x---x---", "x---x---x-------", "x-----x-x-------", "x---------x-x---",
                "x-x-x---x-------", "x-------x-x-x---"}, -2, 7, 0.28);
        String[] strings = r.two("0.0.0.0.0.0.0.0.", "0.020.020.020.02", "0.4.7.4.0.4.7.4.", "00.000.000.000.0", "0.0.2.0.4.0.2.0.", "0.070.070.040.07");
        Tone horn = r.chance(0.6) ? tone(SAW, 2, 1250, 900, 0.1f, 0.5f, 0, 0.97f) : tone(PULSE, 2, 1500, 700, 0.1f, 0.4f, 0, 0.97f).duty(0.4f);
        int size = t.bpm < 100 ? 0 : t.bpm < 118 ? 1 : 2;
        String[][] plans = {
                {"4:p 8:pa 8:kpab 16:kchpabrl 4:pl< 8:kpabr^ 16:KCHPABRLs!", "4:pb 8:pab 8:kpabr 16:kchpabrl 4:pa< 8:kpabr^ 16:KCHPABRLs!"},
                {"4:p 8:pa 8:kpab 16:kchpabrl 8:pal< 8:kpabr^ 16:KCHPABRLs! 8:pabl", "4:pb 8:pab 8:kpabr 16:kchpabrl 8:pl< 8:kpabr^ 16:KCHPABRLs! 8:pabL"},
                {"4:p 8:pa 8:kpab 16:kchpabrl 8:pal< 16:kchpabrLs 8:kpabr^ 16:KCHPABRLs! 8:pabl",
                        "4:pb 8:pab 8:kpabr 16:kchpabrl 8:pl< 16:kchpabrLs 8:kpabr^ 16:KCHPABRLs! 8:pabL"}};
        return song(t)
                .kick(r.two("x.....x...x.....", "x..x..x...x.x...", "x.......x.x.....", "x...x.....x.x...")).kickSound(50, 0.36f, 2.2f)
                .snare(r.two("....x.......x.33", "....x..x....x...", "..x.x.....x.x.44", "....x.......3.x.")).kit(0.5f, 200, 0.1f)
                .hat(r.two("x...x...x...x...", "..x...x...x...x.", "x.......x......."))
                .perc(TOM, r.two("..x...x.x.....xx", "x..x..x..x..x.xx", "......x.x.....x.", "..xx..x...xx..x."))
                .bass(tone(SAW, 0, r.between(380, 520), 300, 0.1f, 0.3f, 0, 1.0f).attack(0.05f).release(0.3f).drive(1.8f).gain(1.2f),
                        r.two("0-------0-------", "0---------------", "0-------0---4---", "0---0---0---0---"))
                .arp(tone(SAW, 1, r.between(1100, 1500), 700, 0.15f, 0.08f, 0.2f, 0.5f).detune(0.012f).room(0.45f).gain(0.9f), strings)
                .lead(horn.attack(0.07f).release(0.35f).vibrato(0.004f).room(0.6f).echo(0.25f).gain(1.1f), lead)
                .chords(SAWS, false, 0, 0.5f).pad(1.0f, r.between(1000, 1400))
                .stab(1500, 0.3f, r.two("x.......x.......", "x...............", "x.....x...x.....", "x.......x...x..."))
                .room(0.4f, 3.6f, 0.45f, 1.5f).sends(0.8f, 0.6f).tape(0, 0, 9000)
                .feel(0, 0.2f).echo(3, 0.2f, 0.35f).levels(1, 0.8f, 0.3f, 1, 1.1f).fill("........x.x.xxxx").gain(0.68f)
                .plan(plans[size][r.below(2)]);
    }
}
