package zavi.livingworld;

/**
 * The nations of the world. Each has a standing with every other (kept
 * with the world, and it moves), and every player has a standing with
 * each. The names are our own.
 */
public enum Faction {
    FEDERATION("federation", "Stormwood Federation", "a nation of monsters in the great forest", 0x4fc3f7),
    IRONHOLD("ironhold", "Kingdom of Ironhold", "the dwarves' kingdom under the mountain", 0xd08a3c),
    BRIGHTMOOR("brightmoor", "Kingdom of Brightmoor", "a small kingdom of merchants and adventurers", 0x7fbf5a),
    VALEMONT("valemont", "Kingdom of Valemont", "a rich and warlike kingdom of men, no friend to monsters", 0xd8c66a),
    HORDE("horde", "the Orc Horde", "starving raiders who serve no king", 0xa8442c);

    public final String id, title, what;
    public final int colour;

    Faction(String id, String title, String what, int colour) {
        this.id = id;
        this.title = title;
        this.what = what;
        this.colour = colour;
    }

    /** How the nations stand with one another when a world is new (-100 to 100; the table is symmetrical). */
    public static int startingRelation(Faction a, Faction b) {
        if (a == b) {
            return 100;
        }
        if (a == HORDE || b == HORDE) {
            return -90;
        }
        int key = (1 << a.ordinal()) | (1 << b.ordinal());
        return switch (key) {
            case 0b00011 -> 40;    // the federation and the dwarves trade
            case 0b00101 -> 20;    // the federation and Brightmoor are on speaking terms
            case 0b01001 -> -45;   // Valemont wants the monsters gone
            case 0b00110 -> 35;    // Brightmoor buys dwarven steel
            case 0b01010 -> 10;
            case 0b01100 -> 15;
            default -> 0;
        };
    }

    public static String word(int relation) {
        return relation >= 60 ? "Allied" : relation >= 25 ? "Friendly" : relation >= -10 ? "Neutral" : relation >= -35 ? "Suspicious" : relation >= -70 ? "Hostile" : "At war";
    }

    /** How a nation's people speak of a player of this standing. */
    public static String standing(int rep) {
        return rep >= 75 ? "Honoured" : rep >= 40 ? "Trusted" : rep >= 15 ? "Welcome" : rep >= -14 ? "A stranger" : rep >= -39 ? "Unwelcome" : "Outlaw";
    }

    public static Faction byId(String id) {
        for (Faction f : values()) {
            if (f.id.equals(id)) {
                return f;
            }
        }
        return null;
    }
}
