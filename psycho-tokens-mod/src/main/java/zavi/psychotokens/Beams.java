package zavi.psychotokens;

import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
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
 * A rainbow beam of light over every Psycho Token lying on the ground, so
 * a drop is hard to miss. It is drawn with coloured particles sent by the
 * server, which is why it needs nothing on players' computers.
 */
public final class Beams {
    private static final Set<ItemEntity> tokens = Collections.newSetFromMap(new WeakHashMap<>());
    public static final int HEIGHT = 28;       // blocks
    private static final int EVERY_TICKS = 3;  // how often the beam is redrawn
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

    public static void tick(MinecraftServer server) {
        synchronized (tokens) { // forget tokens that were picked up or are gone
            tokens.removeIf(item -> item.isRemoved() || !Tokens.isToken(item.getStack()));
        }
        if (server.getTicks() % EVERY_TICKS != 0) {
            return;
        }
        float shift = server.getTicks() / 40f; // the colours climb the beam over time
        synchronized (tokens) {
            for (Iterator<ItemEntity> it = tokens.iterator(); it.hasNext(); ) {
                ItemEntity item = it.next();
                if (!(item.getWorld() instanceof ServerWorld world)) {
                    continue;
                }
                for (ServerPlayerEntity viewer : world.getPlayers()) {
                    if (viewer.squaredDistanceTo(item) > SEEN_FROM * SEEN_FROM) {
                        continue;
                    }
                    for (int i = 0; i < HEIGHT * 2; i++) {
                        double y = item.getY() + 0.3 + i * 0.5;
                        DustParticleEffect dust = new DustParticleEffect(rainbow(i / 24f - shift), 2.2f);
                        // "force" lets the particles be seen from far away
                        world.spawnParticles(viewer, dust, true, item.getX(), y, item.getZ(), 2, 0.08, 0.2, 0.08, 0);
                    }
                }
            }
        }
    }
}
