package zavi.psychotokens;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bosses that grow with the players fighting them. The bosses named in
 * the settings (scaledBosses; Bosses of Mass Destruction's to start with)
 * were made for plain Minecraft, where a player is only ever so strong.
 * In Tensura a player's power (EP) climbs without end, so such a boss
 * would be over in one hit.
 *
 * Once a second each of those bosses looks at the players near it, takes
 * the strongest one's EP, and for every doubling of it past
 * bossScalingStartEP gains a share more health and hits a share harder
 * (bossScalingHealth, bossScalingDamage), up to bossScalingMost times. It
 * only ever grows during a fight; when everybody has been gone for half a
 * minute it goes back to its ordinary self.
 */
public final class BossScaling {
    /** How near a player must be to count as fighting the boss. */
    public static final int RANGE = 48;
    /** Seconds with nobody near before a boss goes back to normal. */
    static final int FORGET_SECONDS = 30;
    static final Identifier MODIFIER = Identifier.of("psychotokens", "boss_scaling");

    private static final class Tracked {
        final MobEntity mob;
        double health = 1, damage = 1;
        int quiet;

        Tracked(MobEntity mob) {
            this.mob = mob;
        }
    }

    private static final Map<UUID, Tracked> bosses = new ConcurrentHashMap<>();

    private BossScaling() {}

    /** How many times its ordinary health and damage a boss gets for a player of this EP. */
    public record Factors(double health, double damage) {}

    public static Factors factorsFor(double ep, double startEP, double healthPerDoubling, double damagePerDoubling, double most) {
        if (ep <= 0 || startEP <= 0 || ep <= startEP) {
            return new Factors(1, 1);
        }
        double doublings = Math.log(ep / startEP) / Math.log(2);
        double cap = Math.max(1, most);
        return new Factors(Math.min(cap, 1 + Math.max(0, healthPerDoubling) * doublings), Math.min(cap, 1 + Math.max(0, damagePerDoubling) * doublings));
    }

    /** Something came into the world: a boss named in the settings is watched from now on. */
    public static void track(Entity entity) {
        Config c = PsychoTokens.config();
        if (c.scaledBosses.isEmpty() || !(entity instanceof MobEntity mob) || entity.getWorld().isClient()) {
            return;
        }
        if (PsychoTokens.listed(c.scaledBosses, mob) && !PsychoTokens.isTamed(mob)) {
            bosses.putIfAbsent(mob.getUuid(), new Tracked(mob));
        }
    }

    public static void tick(MinecraftServer server) {
        if (bosses.isEmpty() || server.getTicks() % 20 != 0) {
            return;
        }
        Config c = PsychoTokens.config();
        for (Iterator<Tracked> it = bosses.values().iterator(); it.hasNext(); ) {
            Tracked t = it.next();
            if (t.mob.isRemoved() || !t.mob.isAlive()) {
                it.remove();
                continue;
            }
            double ep = 0;
            boolean anyone = false;
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                if (p.getWorld() == t.mob.getWorld() && p.isAlive() && !p.isSpectator() && !p.isCreative() && p.squaredDistanceTo(t.mob) <= RANGE * RANGE) {
                    anyone = true;
                    ep = Math.max(ep, Tensura.ep(p));
                }
            }
            if (see(t, anyone, factorsFor(ep, c.bossScalingStartEP, c.bossScalingHealth, c.bossScalingDamage, c.bossScalingMost))) {
                Text told = Text.literal("☠ " + t.mob.getType().getName().getString() + " rises to meet your power: health ×"
                        + round(t.health) + ", damage ×" + round(t.damage) + ".").formatted(Formatting.DARK_PURPLE);
                for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                    if (p.getWorld() == t.mob.getWorld() && p.squaredDistanceTo(t.mob) <= RANGE * RANGE) {
                        p.sendMessage(told, false);
                    }
                }
            }
        }
    }

    /**
     * One second in a watched boss's life: whether anybody is near, and
     * what the strongest of them calls for. Returns whether it grew.
     */
    private static boolean see(Tracked t, boolean anyone, Factors want) {
        if (!anyone) {
            // After half a minute alone it is its ordinary self again (this also clears what a boss kept from before a restart).
            if (++t.quiet == FORGET_SECONDS) {
                set(t, new Factors(1, 1));
            }
            return false;
        }
        t.quiet = 0;
        // Only upwards while the fight lasts, and not for every crumb of EP a player picks up.
        if (want.health() >= t.health + 0.05 || want.damage() >= t.damage + 0.05) {
            set(t, new Factors(Math.max(want.health(), t.health), Math.max(want.damage(), t.damage)));
            return true;
        }
        return false;
    }

    /** For the tests: a second passes for a mob watched as a boss. */
    public static boolean seeForTest(MobEntity mob, boolean anyone, Factors want) {
        return see(bosses.computeIfAbsent(mob.getUuid(), id -> new Tracked(mob)), anyone, want);
    }

    private static double round(double x) {
        return Math.round(x * 10) / 10.0;
    }

    /** Makes a mob this many times its ordinary self, from now on (the tests call this directly). */
    public static void apply(MobEntity mob, double health, double damage) {
        set(bosses.computeIfAbsent(mob.getUuid(), id -> new Tracked(mob)), new Factors(health, damage));
    }

    /**
     * Health is changed by a modifier on the mob's top health, and what it
     * has left is kept in proportion: a boss at half health stays at half.
     * The modifier is saved with the mob, so a restart mid-fight does not
     * cut its health back.
     */
    private static void set(Tracked t, Factors f) {
        EntityAttributeInstance max = t.mob.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        if (max != null) {
            float before = t.mob.getMaxHealth();
            float share = before > 0 ? Math.min(1f, t.mob.getHealth() / before) : 1f;
            max.removeModifier(MODIFIER);
            if (f.health() > 1) {
                max.addPersistentModifier(new EntityAttributeModifier(MODIFIER, f.health() - 1, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
            if (t.mob.getMaxHealth() != before) {
                t.mob.setHealth(Math.max(1f, share * t.mob.getMaxHealth()));
            }
        }
        t.health = f.health();
        t.damage = f.damage();
    }

    /** The damage something really does: more, when it comes from a boss that has grown. */
    public static float scale(DamageSource source, float amount) {
        if (bosses.isEmpty() || source == null) {
            return amount;
        }
        Tracked t = of(source.getAttacker());
        if (t == null) {
            t = of(source.getSource());
        }
        return t == null || t.damage <= 1 ? amount : (float) (amount * t.damage);
    }

    private static Tracked of(Entity entity) {
        return entity == null ? null : bosses.get(entity.getUuid());
    }

    /** How many times its ordinary health a mob has just now (1 for a mob that is not a grown boss). */
    public static double healthFactor(LivingEntity entity) {
        Tracked t = of(entity);
        return t == null ? 1 : t.health;
    }

    public static void stopAll(MinecraftServer server) {
        bosses.clear();
    }
}
