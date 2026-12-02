package zavi.psychonether;

/**
 * The demon ranks, weakest to strongest. Everything that differs between
 * one kind of demon and the next is here: its size, its strength, its
 * Tensura existence points (EP) and which skills it has.
 *
 * The seven Primordials are the oldest demons, one for each colour; the
 * Abyssal Primordial is the demon lord of the Nether, over them all.
 *
 * The EP here must match the files in data/psycho_nether/entity_existence,
 * which is where Tensura itself reads it from.
 */
public enum Rank {
    //   id, name, width, height, model scale, health, damage, armor, speed, EP, xp, kind, skills
    IMP("imp", "Imp", 0.5f, 1.0f, 0.5f, 10, 3, 0, 0.36, 1_500, 5, Kind.MOB, "F"),
    SHADE("shade", "Shade", 0.6f, 1.9f, 0.95f, 24, 5, 0, 0.31, 4_000, 8, Kind.MOB, "S"),
    LESSER("lesser_demon", "Lesser Demon", 0.7f, 2.0f, 1.0f, 40, 7, 2, 0.29, 9_000, 12, Kind.MOB, "F"),
    GREATER("greater_demon", "Greater Demon", 0.9f, 2.7f, 1.35f, 90, 11, 6, 0.3, 60_000, 30, Kind.MOB, "FLS"),
    KNIGHT("abyss_knight", "Abyss Knight", 1.0f, 3.0f, 1.5f, 220, 16, 14, 0.27, 150_000, 120, Kind.MINI_BOSS, "G"),
    ARCH("arch_demon", "Arch Demon", 1.0f, 3.1f, 1.55f, 300, 14, 8, 0.31, 250_000, 200, Kind.MINI_BOSS, "FLSMR"),
    VIOLET("primordial_violet", "Violet Primordial", 0.9f, 2.9f, 1.45f, 480, 16, 8, 0.33, 600_000, 600, Kind.BOSS, "SMHRDv"),
    VERDANT("primordial_verdant", "Verdant Primordial", 0.9f, 3.0f, 1.5f, 520, 16, 10, 0.3, 650_000, 600, Kind.BOSS, "FMRPd"),
    AZURE("primordial_azure", "Azure Primordial", 0.9f, 3.0f, 1.5f, 520, 17, 10, 0.31, 700_000, 600, Kind.BOSS, "LSMRIw"),
    AMBER("primordial_amber", "Amber Primordial", 0.9f, 3.0f, 1.5f, 560, 19, 10, 0.32, 800_000, 700, Kind.BOSS, "FGCRTu"),
    PEARL("primordial_pearl", "Pearl Primordial", 0.9f, 3.1f, 1.55f, 580, 18, 10, 0.3, 900_000, 700, Kind.BOSS, "FLHRWi"),
    ONYX("primordial_onyx", "Onyx Primordial", 1.0f, 3.2f, 1.6f, 600, 19, 12, 0.32, 1_000_000, 800, Kind.BOSS, "FSCRVt"),
    CRIMSON("primordial_crimson", "Crimson Primordial", 1.0f, 3.3f, 1.65f, 680, 20, 12, 0.32, 1_200_000, 900, Kind.BOSS, "FLSGCRUt"),
    PRIMORDIAL("abyssal_primordial", "Abyssal Primordial", 1.2f, 3.7f, 1.85f, 800, 22, 12, 0.32, 1_500_000, 1500, Kind.BOSS, "FLSGMCHR");

    public enum Kind { MOB, MINI_BOSS, BOSS }

    /** The seven colours, weakest first. */
    public static final Rank[] COLOURS = {VIOLET, VERDANT, AZURE, AMBER, PEARL, ONYX, CRIMSON};

    public final String id, title, skills;
    public final float width, height, scale;
    public final double health, damage, armor, speed, ep;
    public final int xp;
    public final Kind kind;

    Rank(String id, String title, float width, float height, float scale, double health, double damage, double armor, double speed, double ep, int xp, Kind kind, String skills) {
        this.id = id;
        this.title = title;
        this.width = width;
        this.height = height;
        this.scale = scale;
        this.health = health;
        this.damage = damage;
        this.armor = armor;
        this.speed = speed;
        this.ep = ep;
        this.xp = xp;
        this.kind = kind;
        this.skills = skills;
    }

    public boolean bar() {
        return kind != Kind.MOB;
    }

    /** The demon lord of the Nether itself. */
    public boolean lord() {
        return this == PRIMORDIAL;
    }

    /** One of the seven colours. */
    public boolean colour() {
        return kind == Kind.BOSS && this != PRIMORDIAL;
    }

    // Which skills a rank has: F Black Flame, L Black Lightning, S Shadow Motion, G gravity, M summon, C Abyss Cannon, H Hellfire, R heals.
    public boolean blackFlame() {
        return skills.contains("F");
    }

    public boolean blackLightning() {
        return skills.contains("L");
    }

    public boolean shadowMotion() {
        return skills.contains("S");
    }

    public boolean haki() {
        return kind != Kind.MOB;
    }

    public boolean gravity() {
        return skills.contains("G");
    }

    public boolean summons() {
        return skills.contains("M");
    }

    public boolean cannon() {
        return skills.contains("C");
    }

    public boolean hellfire() {
        return skills.contains("H");
    }

    /**
     * The seven colours' own skills (1.12.0): D Soul Siphon, P Miasma Bloom, I Ice Prison, T Meteor Shower,
     * W Wheel of Judgment, V Void Collapse, U Crimson Flash. A capital letter is a skill the rank always has;
     * a small one is a skill it only uses once it has shed its restraint (under two thirds of its health).
     * Returns 0 for a skill it does not have, 1 for one it always has, 2 for one it has from then on.
     */
    public int from(char skill) {
        return skills.indexOf(Character.toUpperCase(skill)) >= 0 ? 1 : skills.indexOf(Character.toLowerCase(skill)) >= 0 ? 2 : 0;
    }

    public boolean regenerates() {
        return skills.contains("R");
    }
}
