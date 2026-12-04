package zavi.skillextras;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The weight of an Aura Pressure: everything alive within reach of its
 * user, players included, loses part of its speed, up to all of it.
 *
 * It is done with a speed modifier that is renewed every tick the aura is
 * held. One that stops being renewed (the key was let go, the user left,
 * the creature walked out) is taken off again two ticks later, so nothing
 * stays slowed by accident. The modifiers are never saved with the world.
 */
public final class Pressure {
    public static final ResourceLocation MODIFIER = SkillExtras.id("aura_pressure");
    /** Slowing is applied in steps this big, so a growing aura does not send every player a speed change every tick. */
    private static final double STEP = 0.05;
    private static final int LINGER_TICKS = 2;

    private static final List<Holder<Attribute>> SPEEDS = List.of(
            Attributes.MOVEMENT_SPEED,
            Attributes.FLYING_SPEED,
            Attributes.JUMP_STRENGTH);

    private static final class Held {
        final LivingEntity entity;
        double slow;
        int renewed;     // the server tick it was last renewed on

        Held(LivingEntity entity) {
            this.entity = entity;
        }
    }

    private static final Map<UUID, Held> held = new HashMap<>();

    private Pressure() {}

    /**
     * Weighs on everything alive within radius of the user for this tick.
     * slow is how much speed is taken: 0 none, 1 all of it. Returns those it weighed on.
     */
    public static List<LivingEntity> apply(LivingEntity user, double radius, double slow) {
        return apply(user, radius, slow, e -> true);
    }

    /** The same, sparing whoever "whom" turns away. */
    public static List<LivingEntity> apply(LivingEntity user, double radius, double slow, java.util.function.Predicate<LivingEntity> whom) {
        List<LivingEntity> pressed = new ArrayList<>();
        if (!(user.level() instanceof ServerLevel world)) {
            return pressed;
        }
        slow = Math.max(0, Math.min(1, slow));
        double stepped = slow >= 1 ? 1 : Math.floor(slow / STEP) * STEP;
        Vec3 middle = user.position();
        int now = world.getServer().getTickCount();
        for (LivingEntity target : world.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(middle, radius * 2, radius * 2, radius * 2), e -> feels(e, user) && whom.test(e))) {
            if (target.distanceToSqr(middle) > radius * radius) {
                continue;
            }
            pressed.add(target);
            Held h = held.get(target.getUUID());
            if (h == null || h.entity != target) {
                if (h != null) {
                    release(h.entity);
                }
                h = new Held(target);
                held.put(target.getUUID(), h);
                h.slow = -1;
            }
            // Two auras over the same creature: the heavier one counts.
            double wanted = h.renewed == now ? Math.max(h.slow, stepped) : stepped;
            h.renewed = now;
            if (wanted != h.slow) {
                h.slow = wanted;
                set(target, wanted);
            }
            drag(target, slow);
        }
        return pressed;
    }

    /** Who an aura weighs on: anything alive but its user, spectators and armour stands. */
    private static boolean feels(LivingEntity target, LivingEntity user) {
        return target != user && target.isAlive() && !target.isSpectator() && !(target instanceof ArmorStand);
    }

    private static void set(LivingEntity target, double slow) {
        for (Holder<Attribute> speed : SPEEDS) {
            AttributeInstance instance = target.getAttribute(speed);
            if (instance == null) {
                continue;
            }
            instance.removeModifier(MODIFIER);
            if (slow > 0) {
                instance.addTransientModifier(new AttributeModifier(MODIFIER, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
    }

    /**
     * Speed alone does not hold a creature that is already moving, flies, or
     * moves itself in its own way (many modded ones do), so what it is
     * carrying of its own movement is taken away as well. Players move
     * themselves on their own computers and are held by their speed alone.
     */
    private static void drag(LivingEntity target, double slow) {
        if (target instanceof Player || slow <= 0) {
            return;
        }
        double keep = 1 - slow * slow; // gentle at first: its lost speed already slows it
        Vec3 v = target.getDeltaMovement();
        boolean floats = target.isNoGravity() || !target.onGround() && v.y > 0;
        target.setDeltaMovement(v.x * keep, floats ? v.y * keep : v.y, v.z * keep);
        if (slow >= 1 && target instanceof Mob mob) {
            mob.getNavigation().stop();
        }
    }

    private static void release(LivingEntity target) {
        set(target, 0);
    }

    /** How much of its speed this creature has lost to an aura right now. */
    public static double slowOf(Entity entity) {
        Held h = held.get(entity.getUUID());
        return h == null ? 0 : Math.max(0, h.slow);
    }

    /** Lets go of everything an aura has stopped weighing on. */
    static void tick(MinecraftServer server) {
        if (held.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        for (Iterator<Held> it = held.values().iterator(); it.hasNext();) {
            Held h = it.next();
            if (now - h.renewed > LINGER_TICKS || !h.entity.isAlive() || h.entity.isRemoved()) {
                release(h.entity);
                it.remove();
            }
        }
    }

    static void clear(MinecraftServer server) {
        for (Held h : held.values()) {
            release(h.entity);
        }
        held.clear();
    }
}
