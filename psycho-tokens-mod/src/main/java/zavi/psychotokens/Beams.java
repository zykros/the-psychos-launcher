package zavi.psychotokens;

import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.particle.DustColorTransitionParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.random.Random;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.Iterator;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A beam of light over every Psycho Token lying on the ground, so a drop
 * is hard to miss. It is made to look like a rare drop in an arcade game:
 * a bright white column with soft rainbow streaks turning around it, a
 * pool of light at the foot and sparkles drifting about. It is drawn with
 * particles sent by the server, which is why it needs nothing on players'
 * computers.
 */
public final class Beams {
    private static final Set<ItemEntity> tokens = Collections.newSetFromMap(new WeakHashMap<>());
    public static final int HEIGHT = 28;       // blocks
    private static final int EVERY_TICKS = 2;  // how often the beam is redrawn
    private static final int STREAKS = 6;      // rainbow streaks around the column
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

    /** A soft, pale colour of the rainbow, as light looks through a prism. */
    private static Vector3f pastel(float hue) {
        int rgb = java.awt.Color.HSBtoRGB(hue - (float) Math.floor(hue), 0.42f, 1f);
        return new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
    }

    private static final Vector3f WHITE = new Vector3f(1f, 1f, 1f);
    /** Sparkles that shine by themselves, in white, gold, sea green and aqua. */
    private static final ParticleEffect[] SPARKLES = {ParticleTypes.WAX_OFF, ParticleTypes.WAX_ON, ParticleTypes.WAX_OFF, ParticleTypes.SCRAPE, ParticleTypes.WAX_OFF, ParticleTypes.GLOW};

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
                    if (viewer.squaredDistanceTo(item) <= SEEN_FROM * SEEN_FROM) {
                        draw(world, viewer, item, tick);
                    }
                }
            }
        }
    }

    /** Sends one viewer the next moment of a token's beam. ("force" lets particles be seen from far away.) */
    public static void draw(ServerWorld world, ServerPlayerEntity viewer, ItemEntity item, int tick) {
        double x = item.getX(), y = item.getY() + 0.2, z = item.getZ();
        Random random = world.getRandom();

        // The column: glowing white motes, thick at the foot and thinning with height.
        for (int i = 0; i < 8; i++) {
            double r = random.nextDouble();
            world.spawnParticles(viewer, ParticleTypes.END_ROD, true, x, y + HEIGHT * r * r, z, 1, 0.05, 0.25, 0.05, 0);
        }
        // The pool of light at the foot.
        world.spawnParticles(viewer, ParticleTypes.END_ROD, true, x, y, z, 2, 0.22, 0.03, 0.22, 0.01);

        if (tick % 4 == 0) {
            // Rainbow streaks running up the column, slowly turning around it.
            for (int i = 0; i < STREAKS; i++) {
                double angle = i * (Math.PI * 2 / STREAKS) + tick * 0.015;
                double sx = x + Math.cos(angle) * 0.28, sz = z + Math.sin(angle) * 0.28;
                Vector3f colour = pastel(i / (float) STREAKS + tick / 240f);
                world.spawnParticles(viewer, new DustColorTransitionParticleEffect(colour, WHITE, 1.7f), true, sx, y + 5, sz, 6, 0.02, 3.5, 0.02, 0);
                world.spawnParticles(viewer, new DustColorTransitionParticleEffect(colour, WHITE, 1.3f), true, sx, y + 16, sz, 4, 0.02, 5, 0.02, 0);
            }
            // A wide, pale flare where the beam meets the ground.
            world.spawnParticles(viewer, new DustColorTransitionParticleEffect(WHITE, pastel(tick / 60f), 3.5f), true, x, y + 0.1, z, 2, 0.3, 0.05, 0.3, 0);
        } else {
            // Sparkles: a few along the beam, and a twinkle or two around the token.
            ParticleEffect sparkle = SPARKLES[(tick / 2) % SPARKLES.length];
            world.spawnParticles(viewer, sparkle, true, x, y + 5, z, 2, 0.22, 4, 0.22, 0);
            world.spawnParticles(viewer, ParticleTypes.WAX_OFF, true, x, y + 0.7, z, 1, 0.7, 0.5, 0.7, 0);
            if (tick % 20 == 2) {
                world.spawnParticles(viewer, ParticleTypes.FIREWORK, true, x, y + 0.2, z, 6, 0.1, 0.1, 0.1, 0.07);
            }
        }
    }
}
