package local.boardlights;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What the problem setter (Maker) needs that isn't setting: how far apart holds are, where the
 * mixed wall's holds really are, and made-up names for the problems.
 *
 * Plain Java (no Android), so it can be tested on a computer.
 */
public final class ProblemSetter {
    private ProblemSetter() {
    }

    /**
     * The biggest move of a problem, in holes: going up the wall, the furthest any hold is
     * from the nearest hold below it. Each point is {x, y} in holes.
     */
    public static float crux(List<float[]> pts) {
        List<float[]> p = new ArrayList<>(pts);
        java.util.Collections.sort(p, (a, b) -> a[1] != b[1] ? Float.compare(a[1], b[1]) : Float.compare(a[0], b[0]));
        float worst = 0;
        for (int i = 1; i < p.size(); i++) {
            float best = Float.MAX_VALUE;
            for (int j = 0; j < i; j++) {
                float dx = p.get(i)[0] - p.get(j)[0], dy = p.get(i)[1] - p.get(j)[1];
                best = Math.min(best, dx * dx + dy * dy);
            }
            worst = Math.max(worst, best);
        }
        return (float) Math.sqrt(worst);
    }

    // ------------------------------------------------------------- the mixed wall
    //
    // Positions in holes across the whole wall. Board A's column A is x = 0. The two boards
    // touch and the grid carries on across them, so board B's column A is one hole right of
    // board A's column K. The second hold set on each board sits half a hole down, and half a
    // hole left (2016) or right (2019).

    public static final float BOARD_B_X = 11f;

    /** Where each layer of holds is on the wall. The app sets this from the wall's layout (Board); this one is our wall. */
    public interface Wall {
        boolean sideB(String set);

        float x(String set, int col);

        float y(String set, int row);
    }

    public static volatile Wall wall = new Wall() {
        public boolean sideB(String set) {
            return "2017".equals(set) || "2019".equals(set);
        }

        public float x(String set, int col) {
            return (sideB(set) ? BOARD_B_X : 0) + col + ("2016".equals(set) ? -0.5f : "2019".equals(set) ? 0.5f : 0f);
        }

        public float y(String set, int row) {
            return row - ("2016".equals(set) || "2019".equals(set) ? 0.5f : 0f);
        }
    };

    public static boolean sideB(String set) {
        return wall.sideB(set);
    }

    public static float wallX(String set, int col) {
        return wall.x(set, col);
    }

    public static float wallY(String set, int row) {
        return wall.y(set, row);
    }

    // ------------------------------------------------------------------ names

    private static final String[] FIRST = {
        "Robot", "Silicon", "Electric", "Midnight", "Lucky", "Crimpy", "Burly", "Sneaky", "Spicy", "Wobbly",
        "Golden", "Tiny", "Angry", "Lazy", "Turbo", "Frozen", "Cosmic", "Dusty", "Salty", "Feral", "Mellow", "Rowdy",
        "Chalky", "Greasy", "Sketchy", "Sendy", "Pumpy", "Juggy", "Slopey", "Thuggy", "Dainty", "Savage", "Gentle",
        "Grumpy", "Sleepy", "Hungry", "Thirsty", "Jolly", "Moody", "Bashful", "Reckless", "Fearless", "Nervous",
        "Mighty", "Humble", "Noble", "Rusty", "Shiny", "Velvet", "Granite", "Sandstone", "Plywood", "Yellow",
        "Crimson", "Indigo", "Neon", "Pastel", "Chrome", "Copper", "Iron", "Paper", "Rubber", "Wooden",
        "Atomic", "Lunar", "Solar", "Stellar", "Orbital", "Galactic", "Quantum", "Analog", "Digital", "Static",
        "Thunder", "Lightning", "Monsoon", "Blizzard", "Desert", "Alpine", "Mile High", "Front Range", "Basement",
        "Garage", "Backyard", "Weekend", "Monday", "Sunday", "After Work", "Late Night", "Early Bird", "Rest Day",
        "Last Go", "One More", "Flash", "Project", "Warm Up", "Cool Down", "Double", "Triple", "Half", "Extra",
        "Secret", "Forbidden", "Haunted", "Enchanted", "Cursed", "Blessed", "Ancient", "Future", "Retro", "Vintage",
        "Funky", "Groovy", "Jazzy", "Disco", "Punk", "Heavy Metal", "Bluegrass", "Lo-Fi", "Honky Tonk",
        "Banana", "Pickle", "Pancake", "Waffle", "Burrito", "Noodle", "Dumpling", "Biscuit", "Pretzel", "Nacho",
        "Espresso", "Green Chile", "Hot Sauce", "Maple", "Honey", "Peanut Butter", "Sourdough", "Ramen",
        "Sloth", "Badger", "Marmot", "Pika", "Raccoon", "Possum", "Magpie", "Otter", "Walrus", "Narwhal"
    };
    private static final String[] SECOND = {
        "Gecko", "Pinch", "Dyno", "Moon", "Sloper", "Heel Hook", "Monkey", "Crimp", "Jug Haul", "Lunge", "Yeti",
        "Send", "Deadpoint", "Flapper", "Pocket", "Campus", "Mantel", "Barn Door", "Toe Hook", "Whipper", "Beta", "Tendon",
        "Gaston", "Undercling", "Sidepull", "Drop Knee", "Knee Bar", "Bat Hang", "Flag", "Match", "Cross", "Bump",
        "Lock Off", "Rose Move", "Figure Four", "Cut Loose", "Foot Swap", "Smear", "High Step", "Rock Over",
        "Pogo", "Paddle", "Double Clutch", "Skate", "Run and Jump", "Top Out", "Down Climb", "Traverse",
        "Chalk Bag", "Brush", "Tape Job", "Skin Split", "Callus", "Pulley", "Forearm", "Knuckle", "Elbow", "Lat",
        "Pump", "Redpoint", "Onsight", "Session", "Warm Up", "Burn", "Attempt", "Whiff", "Punt", "Dab",
        "Ladder", "Staircase", "Elevator", "Escalator", "Trampoline", "Catapult", "Rocket", "Zipline", "Slingshot",
        "Goat", "Squirrel", "Lizard", "Spider", "Octopus", "Koala", "Gibbon", "Lemur", "Ibex", "Chameleon",
        "Wizard", "Goblin", "Gremlin", "Ninja", "Pirate", "Cowboy", "Astronaut", "Librarian", "Plumber", "Accountant",
        "Machine", "Engine", "Circuit", "Algorithm", "Neuron", "Glitch", "Reboot", "Firmware", "Pixel", "LED",
        "Sunrise", "Sunset", "Eclipse", "Comet", "Crater", "Orbit", "Gravity", "Tide", "Avalanche", "Landslide",
        "Sandwich", "Taco", "Milkshake", "Casserole", "Smoothie", "Omelette", "Stew", "Souffle", "Crumble",
        "Boogie", "Shuffle", "Tango", "Waltz", "Polka", "Mosh", "Encore", "Remix", "Solo", "Riff",
        "Dream", "Nightmare", "Daydream", "Rumour", "Mystery", "Riddle", "Paradox", "Shortcut", "Detour", "Plan B"
    };
    private static final String[] PLACE = {
        "the Garage", "the Basement", "the Moon", "the Front Range", "Denver", "the Dark Side", "the Top Row",
        "the Kick Board", "Column K", "the Left Board", "the Right Board", "Both Boards", "the Seam", "the Middle",
        "Row Eighteen", "the Wooden Holds", "the Yellow Holds", "the Blue Holds", "Last Winter", "Next Summer"
    };

    /** A made-up name. Tens of thousands of them, in a few shapes. */
    public static String name(Random rnd) {
        String a = FIRST[rnd.nextInt(FIRST.length)], b = SECOND[rnd.nextInt(SECOND.length)];
        switch (rnd.nextInt(10)) {
            case 0: return "The " + a + " " + b;
            case 1: return b + " of " + PLACE[rnd.nextInt(PLACE.length)];
            case 2: return a + " " + b + " " + (2 + rnd.nextInt(8));
            case 3: {
                String c = SECOND[rnd.nextInt(SECOND.length)];
                return c.equals(b) ? a + " " + b : b + " and " + c;
            }
            default: return a + " " + b;
        }
    }
}
