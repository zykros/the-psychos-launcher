package zavi.psychotokens;

import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Psycho Summon: everyone else online is asked to come to where the
 * summoner stood. Each answers yes or no, by clicking in chat or with
 * /psychotokens yes and /psychotokens no, within a minute. Nobody is moved
 * without saying yes.
 */
public final class Summons {
    public static final int ANSWER_TICKS = 60 * 20;

    record Request(UUID from, String fromName, RegistryKey<World> dimension, Vec3d pos, float yaw, int expires) {}

    /** The summon each player has yet to answer (a newer one replaces an older). */
    private static final Map<UUID, Request> waiting = new HashMap<>();

    private Summons() {}

    /** Everyone a summon from this player would go to. */
    public static java.util.List<ServerPlayerEntity> others(ServerPlayerEntity player) {
        java.util.List<ServerPlayerEntity> out = new java.util.ArrayList<>();
        if (player.getServer() != null) {
            for (ServerPlayerEntity other : player.getServer().getPlayerManager().getPlayerList()) {
                if (other != player && !other.isSpectator()) {
                    out.add(other);
                }
            }
        }
        return out;
    }

    /** Uses one Psycho Summon to ask these players to come. Returns how many were asked. */
    public static int cast(ServerPlayerEntity player, Collection<ServerPlayerEntity> others) {
        if (others.isEmpty()) {
            player.sendMessage(Text.literal("Nobody else is online to summon.").formatted(Formatting.RED), false);
            return 0;
        }
        if (!Warp.takeOne(player, Warp.Kind.SUMMON)) {
            player.sendMessage(Text.literal("You need a Psycho Summon to do that.").formatted(Formatting.RED), false);
            return 0;
        }
        String name = player.getGameProfile().getName();
        Request request = new Request(player.getUuid(), name, player.getWorld().getRegistryKey(), player.getPos(), player.getYaw(),
                player.getServer().getTicks() + ANSWER_TICKS);
        for (ServerPlayerEntity other : others) {
            waiting.put(other.getUuid(), request);
            other.sendMessage(Text.literal("✦ " + name + " is summoning you! ").formatted(Formatting.GOLD)
                    .append(button("[YES]", Formatting.GREEN, "/psychotokens yes", "Go to " + name))
                    .append(Text.literal(" "))
                    .append(button("[NO]", Formatting.RED, "/psychotokens no", "Stay where you are"))
                    .append(Text.literal(" (click one within 60 seconds)").formatted(Formatting.GRAY)), false);
            other.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal("Open chat and click YES or NO").formatted(Formatting.YELLOW)));
            other.networkHandler.sendPacket(new TitleS2CPacket(Text.literal(name + " summons you").formatted(Formatting.GOLD)));
            other.getServerWorld().playSound(null, other.getX(), other.getY(), other.getZ(), SoundEvents.BLOCK_BELL_USE, SoundCategory.PLAYERS, 1.0f, 1.0f);
        }
        int n = others.size();
        player.sendMessage(Text.literal("Summon sent to " + n + (n == 1 ? " player" : " players") + ". They have 60 seconds to answer.").formatted(Formatting.GOLD), false);
        return n;
    }

    private static MutableText button(String label, Formatting colour, String command, String hint) {
        return Text.literal(label).styled(s -> s.withColor(colour).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal(hint))));
    }

    public static boolean isWaiting(ServerPlayerEntity player) {
        return waiting.containsKey(player.getUuid());
    }

    /** A player's yes or no. False if there was nothing to answer. */
    public static boolean answer(ServerPlayerEntity player, boolean yes) {
        Request request = waiting.remove(player.getUuid());
        MinecraftServer server = player.getServer();
        if (request == null || server == null || server.getTicks() >= request.expires()) {
            player.sendMessage(Text.literal("There is no summon for you to answer.").formatted(Formatting.RED), false);
            return false;
        }
        ServerPlayerEntity from = server.getPlayerManager().getPlayer(request.from());
        if (!yes) {
            player.sendMessage(Text.literal("You stayed where you are.").formatted(Formatting.GRAY), false);
            tell(from, player, " said no to your summon.", Formatting.GRAY);
            return true;
        }
        ServerWorld world = server.getWorld(request.dimension());
        if (world == null) {
            player.sendMessage(Text.literal("That summon cannot be reached any more.").formatted(Formatting.RED), false);
            return false;
        }
        Warp.move(player, world, request.pos().x, request.pos().y, request.pos().z, request.yaw(), 0);
        Warp.protect(player);
        player.sendMessage(Text.literal("You joined " + request.fromName() + "'s summon. You cannot be hurt for 5 seconds.").formatted(Formatting.GOLD), false);
        tell(from, player, " joined your summon.", Formatting.GOLD);
        return true;
    }

    private static void tell(ServerPlayerEntity summoner, ServerPlayerEntity who, String what, Formatting colour) {
        if (summoner != null) {
            summoner.sendMessage(Text.literal("✦ ").formatted(colour).append(who.getDisplayName()).append(Text.literal(what).formatted(colour)), false);
        }
    }

    /** Summons nobody answered in time are forgotten. */
    public static void tick(MinecraftServer server) {
        if (waiting.isEmpty() || server.getTicks() % 20 != 0) {
            return;
        }
        for (Iterator<Map.Entry<UUID, Request>> it = waiting.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Request> e = it.next();
            if (server.getTicks() >= e.getValue().expires()) {
                ServerPlayerEntity player = server.getPlayerManager().getPlayer(e.getKey());
                if (player != null) {
                    player.sendMessage(Text.literal("The summon from " + e.getValue().fromName() + " ran out.").formatted(Formatting.GRAY), false);
                }
                it.remove();
            }
        }
    }

    /** For the tests. */
    public static void forget(ServerPlayerEntity player) {
        waiting.remove(player.getUuid());
    }
}
