package zavi.livingarmor.link;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import zavi.livingarmor.legion.Construct;

import java.util.UUID;

/**
 * One wearing: somebody (the wearer) with an armor on them that is
 * either a Living Armor player or one of a Living Armor's constructs.
 * Kept in memory only: no wearing outlasts the server.
 */
public final class Link {
    public final LivingEntity wearer;
    /** The Living Armor player that is worn; null when it is a construct. */
    public final ServerPlayer armor;
    /** The construct that is worn; null when it is a player. */
    public final Construct construct;
    /** The world it began in: a wearer who leaves it leaves the armor behind. */
    final Level level;
    /** The game mode the armor player was in, to be given back. */
    GameType before = GameType.SURVIVAL;
    /** Where the wearer last stood, which is where the armor steps out. */
    double x, y, z;
    final long since;
    /** What is left of a barrier, and until when it stands. */
    public double barrier;
    public long barrierUntil, guardUntil;
    /** When each of the four arts may be used again (game time). */
    public final long[] ready = new long[4];
    /** The last blow on the wearer, before anything was taken off it; what the armor took of it; and when. */
    public float lastBlow, lastTaken;
    public long lastBlowAt;
    /** Set inside a blow, acted on at the next tick: the wearing must end. */
    Links.End ending;

    Link(LivingEntity wearer, ServerPlayer armor, Construct construct) {
        this.wearer = wearer;
        this.armor = armor;
        this.construct = construct;
        this.level = wearer.level();
        this.since = wearer.level().getGameTime();
        x = wearer.getX();
        y = wearer.getY();
        z = wearer.getZ();
    }

    /** The armor player's id, or the construct's. */
    public UUID id() {
        return armor != null ? armor.getUUID() : construct.id;
    }

    /** Who answers for the armor: the armor player, or the construct's owner. */
    public UUID owner() {
        return armor != null ? armor.getUUID() : construct.owner;
    }
}
