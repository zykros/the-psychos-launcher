package zavi.livingarmor.legion;

import net.minecraft.server.level.ServerPlayer;
import zavi.livingarmor.link.Links;

/** Whether a player is, right now, being worn as someone's armor (and so is a spectator in name only). */
public final class Attached {
    private Attached() {}

    public static boolean is(ServerPlayer player) {
        return Links.ofArmor(player.getUUID()) != null;
    }
}
