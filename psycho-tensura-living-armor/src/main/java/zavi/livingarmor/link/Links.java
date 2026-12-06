package zavi.livingarmor.link;

import net.minecraft.server.MinecraftServer;
import zavi.livingarmor.legion.Construct;

/** Who is worn by whom. */
public final class Links {
    private Links() {}

    /** Why a wearing ended. */
    public enum End { LEFT, WEARER_LEFT, ORDERED, DIED, WEARER_DIED, GONE, NO_MAGICULES, BROKEN, DIMENSION, DISPELLED }

    /** A construct is offered to someone as armor. Null if the offer was made, else why not. */
    public static String offer(net.minecraft.world.entity.LivingEntity owner, Construct c, net.minecraft.world.entity.Entity target) {
        return "nothing";
    }

    public static void endFor(MinecraftServer server, Construct c, End end) {
    }
}
