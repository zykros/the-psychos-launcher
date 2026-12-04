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
    HORDE("horde", "the Orc Horde", "starving raiders who serve no king", 0xa8442c),
    SOLENNE("solenne", "Holy Empire of Solenne", "a church empire of men that holds monsters to be unclean", 0xf2efe0),
    EVERGROVE("evergrove", "Evergrove Dynasty", "the elves' ancient realm of sorcerers in the deep woods", 0x5fd0a8),
    FANGMARCH("fangmarch", "Beast Kingdom of Fangmarch", "the beastfolk's kingdom, where strength is the only rank", 0xe08a3a);

    public final String id, title, what;
    public final int colour;

    Faction(String id, String title, String what, int colour) {
        this.id = id;
        this.title = title;
        this.what = what;
        this.colour = colour;
    }

    /** Every nation but the Horde, which deals with nobody. (New nations are added at the end: their place in this list is kept with the world.) */
    public static final Faction[] NATIONS = {FEDERATION, IRONHOLD, BRIGHTMOOR, VALEMONT, SOLENNE, EVERGROVE, FANGMARCH};

    /** How each pair that is not simply indifferent stands when a world is new (-100 to 100). */
    private static final Object[][] START = {
            {FEDERATION, IRONHOLD, 40},     // the federation and the dwarves trade
            {FEDERATION, BRIGHTMOOR, 20},   // the federation and Brightmoor are on speaking terms
            {FEDERATION, VALEMONT, -45},    // Valemont wants the monsters gone
            {IRONHOLD, BRIGHTMOOR, 35},     // Brightmoor buys dwarven steel
            {IRONHOLD, VALEMONT, 10}, {BRIGHTMOOR, VALEMONT, 15},
            {SOLENNE, FEDERATION, -55},     // to the church a nation of monsters is an abomination
            {SOLENNE, VALEMONT, 45},        // throne and altar
            {SOLENNE, BRIGHTMOOR, 20}, {SOLENNE, IRONHOLD, 5}, {SOLENNE, EVERGROVE, -5},
            {SOLENNE, FANGMARCH, -40},      // nor does it think much better of beastfolk
            {EVERGROVE, FEDERATION, 15}, {EVERGROVE, IRONHOLD, 20},
            {EVERGROVE, BRIGHTMOOR, 25},    // the elves' magic goods go out through Brightmoor's markets
            {EVERGROVE, VALEMONT, -5},
            {FANGMARCH, FEDERATION, 30},    // monsters and beastfolk understand one another
            {FANGMARCH, IRONHOLD, 5},
            {FANGMARCH, VALEMONT, -30}};    // Valemont's slavers have been seen on Fangmarch's borders

    /** How the nations stand with one another when a world is new (-100 to 100; the table is symmetrical). */
    public static int startingRelation(Faction a, Faction b) {
        if (a == b) {
            return 100;
        }
        if (a == HORDE || b == HORDE) {
            return -90;
        }
        for (Object[] row : START) {
            if (row[0] == a && row[1] == b || row[0] == b && row[1] == a) {
                return (Integer) row[2];
            }
        }
        return 0;
    }

    /**
     * Where a newcomer of a Tensura race starts with this nation: nobody knows them, but everybody can see what they
     * are. Humans, dwarves and elves are people to the kingdoms of men; beastfolk are half-people; everything else is
     * a monster; and the undead and daemon-kind are what the church exists to destroy. "" is no race (no Tensura).
     */
    public int welcome(String race) {
        if (this == HORDE) {
            return -100;
        }
        if (race.isEmpty()) {
            return this == BRIGHTMOOR || this == VALEMONT || this == SOLENNE ? 5 : 0;
        }
        boolean dwarf = race.contains("dwarf"), elf = race.contains("elf"), human = race.contains("human");
        boolean beast = race.equals("beastfolk") || race.equals("beast_lord") || race.endsWith("_beast");
        boolean unholy = Tensura.UNHOLY.contains(race);
        if (human || dwarf || elf) {
            return switch (this) {
                case IRONHOLD -> dwarf ? 15 : 0;
                case EVERGROVE -> elf ? 15 : 0;
                case BRIGHTMOOR, VALEMONT -> 5;
                case SOLENNE -> human ? 10 : 0;
                default -> 0;
            };
        }
        if (beast) {
            return switch (this) {
                case FANGMARCH -> 15;
                case FEDERATION -> 10;
                case VALEMONT -> -15;
                case SOLENNE -> -20;
                default -> 0;
            };
        }
        return switch (this) {
            case FEDERATION -> 15;
            case FANGMARCH -> 5;
            case BRIGHTMOOR, EVERGROVE -> -5;
            case VALEMONT -> -30;
            case SOLENNE -> unholy && LivingWorld.settings().churchHuntsUnholy ? -45 : -35;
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
