package zavi.psychonether;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Black Flame: the bolts of dark fire demons throw. A bolt is not an
 * entity, only a point that moves each tick and is drawn with particles,
 * so nothing new has to be drawn by the player's game. It burns and
 * withers the first living thing it meets that is not a demon.
 */
public final class Bolts {
    static final DustParticleEffect DARK = new DustParticleEffect(new Vector3f(0.08f, 0.0f, 0.12f), 1.6f);
    static final DustParticleEffect VIOLET = new DustParticleEffect(new Vector3f(0.55f, 0.1f, 0.85f), 1.1f);
    static final DustParticleEffect GREEN = new DustParticleEffect(new Vector3f(0.2f, 0.75f, 0.15f), 1.5f);
    static final DustParticleEffect ICE = new DustParticleEffect(new Vector3f(0.55f, 0.85f, 1.0f), 1.3f);
    static final DustParticleEffect WHITE = new DustParticleEffect(new Vector3f(1.0f, 0.97f, 0.85f), 1.4f);
    static final DustParticleEffect GOLD = new DustParticleEffect(new Vector3f(1.0f, 0.6f, 0.1f), 1.4f);
    static final DustParticleEffect CRIMSON = new DustParticleEffect(new Vector3f(0.75f, 0.04f, 0.08f), 1.1f);
    /** Blue flame: the Calamity Dragon's, and the Sky Reavers'. */
    static final DustParticleEffect BLUE = new DustParticleEffect(new Vector3f(0.2f, 0.5f, 1.0f), 1.8f);
    static final DustParticleEffect BLUE_THIN = new DustParticleEffect(new Vector3f(0.45f, 0.75f, 1.0f), 0.7f);
    /** The dust that comes off a follower of each colour, in Rank.COLOURS' order. */
    static final DustParticleEffect[] FACTION = {VIOLET, GREEN, ICE, GOLD, WHITE, DARK, CRIMSON};

    private static final class Bolt {
        ServerWorld world;
        LivingEntity owner;
        Vec3d pos, step;
        int life = 70;
        float damage;
        /** Blue flame: it burns longer, does not wither, and leaves the ground burning where it lands. */
        boolean blue;
    }

    /** Ground left burning blue: it is only light and heat (no blocks are set alight), and it goes out by itself. */
    private static final class Patch {
        ServerWorld world;
        LivingEntity owner;
        Vec3d pos;
        int life;
        float damage;
        /** The Inferno Tyrant's: ordinary red fire, not blue. */
        boolean red;
    }

    private static final List<Patch> burning = new ArrayList<>();

    /** Whom no flame of ours ever touches: demons, the dragons and beasts of the Nether, and the people of the capital. */
    public static boolean spared(LivingEntity e) {
        return e instanceof DemonEntity || e instanceof DragonEntity || e instanceof CalamityEntity || e instanceof CitizenEntity
                || e instanceof HellfangEntity || e instanceof ReaverEntity || e instanceof TyrantEntity || e instanceof OozeEntity || e instanceof JesterEntity;
    }

    /** A bolt of blue flame. No sound of its own: whoever breathes it makes the noise. */
    public static void blue(LivingEntity owner, Vec3d from, Vec3d at, float damage) {
        if (!(owner.getWorld() instanceof ServerWorld world) || at.subtract(from).lengthSquared() < 0.01) {
            return;
        }
        Bolt b = new Bolt();
        b.world = world;
        b.owner = owner;
        b.pos = from;
        b.step = at.subtract(from).normalize().multiply(0.5);
        b.damage = damage;
        b.blue = true;
        b.life = 80;
        flying.add(b);
    }

    public static void patch(ServerWorld world, Vec3d at, LivingEntity owner, float damage, int ticks) {
        if (burning.size() > 200) {
            return;
        }
        Patch p = new Patch();
        p.world = world;
        p.owner = owner;
        p.pos = at;
        p.damage = damage;
        p.life = ticks;
        burning.add(p);
    }

    /** Ground left burning red. */
    public static void ember(ServerWorld world, Vec3d at, LivingEntity owner, float damage, int ticks) {
        int before = burning.size();
        patch(world, at, owner, damage, ticks);
        if (burning.size() > before) {
            burning.get(burning.size() - 1).red = true;
        }
    }

    public static int burning() {
        return burning.size();
    }

    private static final List<Bolt> flying = new ArrayList<>();

    private Bolts() {}

    public static void fire(LivingEntity owner, Vec3d from, Vec3d at, float damage) {
        if (!(owner.getWorld() instanceof ServerWorld world)) {
            return;
        }
        Vec3d way = at.subtract(from);
        if (way.lengthSquared() < 0.01) {
            return;
        }
        Bolt b = new Bolt();
        b.world = world;
        b.owner = owner;
        b.pos = from;
        b.step = way.normalize().multiply(0.45); // two steps a tick
        b.damage = damage;
        flying.add(b);
        world.playSound(null, from.x, from.y, from.z, Sounds.effect("flame_cast"), SoundCategory.HOSTILE, 1.2f, 0.9f + world.random.nextFloat() * 0.2f);
    }

    public static int flying() {
        return flying.size();
    }

    public static void tick(MinecraftServer server) {
        for (Iterator<Bolt> it = flying.iterator(); it.hasNext(); ) {
            Bolt b = it.next();
            if (--b.life <= 0 || step(b) || step(b)) {
                it.remove();
            }
        }
        for (Iterator<Patch> it = burning.iterator(); it.hasNext(); ) {
            Patch p = it.next();
            if (--p.life <= 0 || !p.world.isChunkLoaded(BlockPos.ofFloored(p.pos))) {
                it.remove();
                continue;
            }
            if (p.life % 2 == 0) {
                p.world.spawnParticles(p.red ? ParticleTypes.FLAME : ParticleTypes.SOUL_FIRE_FLAME, p.pos.x, p.pos.y + 0.2, p.pos.z, 3, 0.7, 0.15, 0.7, 0.01);
                p.world.spawnParticles(p.red ? GOLD : BLUE, p.pos.x, p.pos.y + 0.4, p.pos.z, 1, 0.7, 0.3, 0.7, 0);
            }
            if (p.life % 10 == 0) {
                for (LivingEntity e : p.world.getEntitiesByClass(LivingEntity.class, Box.of(p.pos.add(0, 0.8, 0), 3, 2.4, 3), e -> e.isAlive() && !spared(e) && !e.isSpectator())) {
                    if (e.damage(p.world.getDamageSources().indirectMagic(p.owner, p.owner), p.damage)) {
                        e.setOnFireFor(3);
                    }
                }
            }
        }
    }

    /** Moves a bolt one step; true when it is spent. */
    private static boolean step(Bolt b) {
        b.pos = b.pos.add(b.step);
        ServerWorld w = b.world;
        w.spawnParticles(b.blue ? BLUE : DARK, b.pos.x, b.pos.y, b.pos.z, 2, 0.08, 0.08, 0.08, 0);
        w.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, b.pos.x, b.pos.y, b.pos.z, 1, 0.05, 0.05, 0.05, 0.005);
        BlockPos at = BlockPos.ofFloored(b.pos);
        if (!w.isChunkLoaded(at) || !w.getBlockState(at).getCollisionShape(w, at).isEmpty()) {
            burst(b);
            return true;
        }
        List<LivingEntity> met = w.getEntitiesByClass(LivingEntity.class, Box.of(b.pos, 1.1, 1.1, 1.1),
                e -> e.isAlive() && e != b.owner && !spared(e) && !e.isSpectator());   // (guards can be burned: they are in the fight)
        if (met.isEmpty()) {
            return false;
        }
        LivingEntity hit = met.get(0);
        if (hit.damage(w.getDamageSources().indirectMagic(b.owner, b.owner), b.damage)) {
            hit.setOnFireFor(b.blue ? 6 : 4);
            if (!b.blue) {
                hit.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, 80, 1), b.owner);
            }
        }
        burst(b);
        return true;
    }

    private static void burst(Bolt b) {
        if (b.blue) {
            b.world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, b.pos.x, b.pos.y, b.pos.z, 8, 0.3, 0.2, 0.3, 0.03);
            if (b.world.random.nextInt(4) == 0) {
                patch(b.world, b.pos.subtract(b.step), b.owner, b.damage * 0.4f, 50);
            }
            return;
        }
        b.world.spawnParticles(ParticleTypes.LARGE_SMOKE, b.pos.x, b.pos.y, b.pos.z, 8, 0.2, 0.2, 0.2, 0.02);
        b.world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, b.pos.x, b.pos.y, b.pos.z, 10, 0.2, 0.2, 0.2, 0.04);
        b.world.playSound(null, b.pos.x, b.pos.y, b.pos.z, Sounds.effect("flame_hit"), SoundCategory.HOSTILE, 1.0f, 0.9f + b.world.random.nextFloat() * 0.2f);
    }

    public static void clear(MinecraftServer server) {
        flying.clear();
        burning.clear();
    }
}
