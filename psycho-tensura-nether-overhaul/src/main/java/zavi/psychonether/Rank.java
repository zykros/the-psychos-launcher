package zavi.psychonether;

/**
 * The demon ranks, weakest to strongest. Everything that differs between
 * one kind of demon and the next is here: its size, its strength, its
 * Tensura existence points (EP) and which skills it has.
 *
 * The EP here must match the files in data/psycho_nether/entity_existence,
 * which is where Tensura itself reads it from.
 */
public enum Rank {
    //   id, name, width, height, model scale, health, damage, armor, speed, EP, xp, kind
    IMP("imp", "Imp", 0.5f, 1.0f, 0.5f, 10, 3, 0, 0.36, 1_500, 5, Kind.MOB),
    SHADE("shade", "Shade", 0.6f, 1.9f, 0.95f, 24, 5, 0, 0.31, 4_000, 8, Kind.MOB),
    LESSER("lesser_demon", "Lesser Demon", 0.7f, 2.0f, 1.0f, 40, 7, 2, 0.29, 9_000, 12, Kind.MOB),
    GREATER("greater_demon", "Greater Demon", 0.9f, 2.7f, 1.35f, 90, 11, 6, 0.3, 60_000, 30, Kind.MOB),
    KNIGHT("abyss_knight", "Abyss Knight", 1.0f, 3.0f, 1.5f, 220, 16, 14, 0.27, 150_000, 120, Kind.MINI_BOSS),
    ARCH("arch_demon", "Arch Demon", 1.0f, 3.1f, 1.55f, 300, 14, 8, 0.31, 250_000, 200, Kind.MINI_BOSS),
    PRIMORDIAL("abyssal_primordial", "Abyssal Primordial", 1.2f, 3.7f, 1.85f, 800, 22, 12, 0.32, 1_500_000, 1500, Kind.BOSS);

    public enum Kind { MOB, MINI_BOSS, BOSS }

    public final String id, title;
    public final float width, height, scale;
    public final double health, damage, armor, speed, ep;
    public final int xp;
    public final Kind kind;

    Rank(String id, String title, float width, float height, float scale, double health, double damage, double armor, double speed, double ep, int xp, Kind kind) {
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
    }

    public boolean bar() {
        return kind != Kind.MOB;
    }

    // Which skills a rank has.
    public boolean blackFlame() {
        return this == IMP || this == LESSER || this == GREATER || this == ARCH || this == PRIMORDIAL;
    }

    public boolean blackLightning() {
        return this == GREATER || this == ARCH || this == PRIMORDIAL;
    }

    public boolean shadowMotion() {
        return this == SHADE || this == GREATER || this == ARCH || this == PRIMORDIAL;
    }

    public boolean haki() {
        return kind != Kind.MOB;
    }

    public boolean gravity() {
        return this == KNIGHT || this == PRIMORDIAL;
    }

    public boolean summons() {
        return this == ARCH || this == PRIMORDIAL;
    }

    public boolean regenerates() {
        return this == ARCH || this == PRIMORDIAL;
    }
}
