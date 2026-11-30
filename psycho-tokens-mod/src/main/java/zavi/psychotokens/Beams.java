package zavi.psychotokens;

import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.Iterator;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A rainbow beam over every Psycho Token lying on the ground, so a drop is
 * hard to miss. A player whose game has this mod draws it there, smoothly
 * (client/BeamRenderer). Anyone without the mod is sent a thin line of
 * coloured dust by the server instead, so the beam needs nothing installed.
 * Either way it starts above the token, never over it.
 */
public final class Beams {
    private static final Set<ItemEntity> tokens = Collections.newSetFromMap(new WeakHashMap<>());
    public static final int HEIGHT = 28;       // blocks
    private static final int EVERY_TICKS = 4;  // how often the beam is redrawn
    public static final double START = 0.9;    // the beam begins this far above the token, leaving it in view
    private static final double SEEN_FROM = 96; // blocks

    private Beams() {}

    /** Notes an item on the ground if it is a token. */
    public static void track(Entity entity) {
        if (entity instanceof ItemEntity item && Tokens.isToken(item.getStack())) {
            item.setGlowing(true); // an outline, visible through walls
            synchronized (tokens) {
                tokens.add(item);
            }
        }
    }

    public static boolean isTracked(ItemEntity item) {
        synchronized (tokens) {
            return tokens.contains(item);
        }
    }

    private static Vector3f rainbow(float hue) {
        int rgb = java.awt.Color.HSBtoRGB(hue - (float) Math.floor(hue), 1f, 1f);
        return new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
    }

    /** Whether this player's game draws the beam by itself. */
    public static boolean drawsItsOwn(ServerPlayerEntity viewer) {
        return ServerPlayNetworking.canSend(viewer, BeamPayload.ID);
    }

    public static void tick(MinecraftServer server) {
        synchronized (tokens) { // forget tokens that were picked up or are gone
            tokens.removeIf(item -> item.isRemoved() || !Tokens.isToken(item.getStack()));
        }
        int tick = server.getTicks();
        if (tick % EVERY_TICKS != 0) {
            return;
        }
        synchronized (tokens) {
            for (Iterator<ItemEntity> it = tokens.iterator(); it.hasNext(); ) {
                ItemEntity item = it.next();
                if (!(item.getWorld() instanceof ServerWorld world)) {
                    continue;
                }
                for (ServerPlayerEntity viewer : world.getPlayers()) {
                    if (viewer.squaredDistanceTo(item) <= SEEN_FROM * SEEN_FROM && !drawsItsOwn(viewer)) {
                        draw(world, viewer, item, tick);
                    }
                }
            }
        }
    }

    /**
     * Sends one viewer the next moment of a token's beam: small dots of
     * dust in a single thin line, the rainbow climbing it. Only dust is
     * used: other particles are drawn very large by some resource packs.
     * ("force" lets the particles be seen from far away.)
     */
    public static void draw(ServerWorld world, ServerPlayerEntity viewer, ItemEntity item, int tick) {
        double x = item.getX(), y = item.getY() + START, z = item.getZ();
        float shift = tick / 30f;
        for (int i = 0; i < HEIGHT * 2; i++) {
            float h = i * 0.5f;
            float size = 0.9f - 0.45f * h / HEIGHT; // thinner towards the top
            world.spawnParticles(viewer, new DustParticleEffect(rainbow(h / 9f - shift), size), true, x, y + h, z, 1, 0.01, 0.15, 0.01, 0);
        }
    }
}
