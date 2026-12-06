package zavi.livingarmor.skill;

import io.github.manasmods.tensura.registry.attribute.TensuraAttributes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Config;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Stats;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Sovereign's Domain: for a while, a ring of ground on which a Sovereign
 * Armor's legion fights as one.
 *
 * Inside it the owner's constructs share the foes they see, move faster
 * (so they take up a formation sooner), have their reserves filled from
 * the domain, and the Guardians and Sentinels among them stand firmer;
 * the owner is shown every foe inside. It adds nothing to anybody's
 * blows.
 *
 * It costs a good part of the owner's magicules to raise and more every
 * second, lasts a set time at most, cannot be raised again for a while,
 * and is marked by a ring anyone can see. It breaks at once when its
 * owner steps out of it, falls, runs dry, or is struck hard at the soul:
 * that, and waiting it out, is how it is answered.
 */
public final class Domain {
    private static final ResourceLocation SPEED = LivingArmor.id("domain_speed");

    public static final class Field {
        public final ServerLevel level;
        public final Vec3 middle;
        public final long until;
        final Stage stage;
        double soul;

        Field(ServerLevel level, Vec3 middle, long until, Stage stage, double soul) {
            this.level = level;
            this.middle = middle;
            this.until = until;
            this.stage = stage;
            this.soul = soul;
        }
    }

    private static final Map<UUID, Field> FIELDS = new HashMap<>();

    private Domain() {}

    public static Field of(UUID owner) {
        return FIELDS.get(owner);
    }

    /** Is this thing inside this owner's domain? */
    public static boolean covers(UUID owner, Entity entity) {
        Field field = FIELDS.get(owner);
        double radius = Config.get().domain.radius;
        return field != null && entity.level() == field.level && entity.position().distanceToSqr(field.middle) <= radius * radius;
    }

    /** Raises the domain where its owner stands. Null if raised, else why not. */
    public static String raise(LivingEntity owner) {
        Stage stage = T.stage(owner);
        if (stage == null || !stage.atLeast(Stage.SOVEREIGN)) {
            return "not_sovereign";
        }
        if (!(owner.level() instanceof ServerLevel level)) {
            return "nothing";
        }
        if (FIELDS.containsKey(owner.getUUID())) {
            return "standing";
        }
        Config.Domain n = Config.get().domain;
        if (!T.pay(owner, T.share(owner, n.costPercent))) {
            return "no_magicules";
        }
        FIELDS.put(owner.getUUID(), new Field(level, owner.position(), level.getGameTime() + (long) (n.seconds * 20), stage, T.existence(owner).getSpiritualHealth()));
        level.playSound(null, owner.blockPosition(), zavi.livingarmor.Sounds.of("domain"), SoundSource.PLAYERS, 1.5f, 1f);
        Ultimates.ring(level, owner.position(), n.radius, stage != Stage.ABYSSAL);
        return null;
    }

    /** Ends an owner's domain, telling them why. */
    public static void end(MinecraftServer server, UUID owner, String why) {
        Field field = FIELDS.remove(owner);
        if (field == null) {
            return;
        }
        for (ConstructEntity body : Legion.BODIES.values()) {
            if (owner.equals(body.getOwnerUUID())) {
                pace(body, 0);
            }
        }
        field.level.playSound(null, BlockPos.containing(field.middle), zavi.livingarmor.Sounds.of("domain_fall"), SoundSource.PLAYERS, 1.5f, 1f);
        if (Legion.owner(server, owner) instanceof Player player) {
            player.displayClientMessage(Component.translatable("psycho_living_armor.domain.ended." + why).withStyle(ChatFormatting.LIGHT_PURPLE), false);
        }
    }

    /** Once a second: every standing domain is paid for, does its work, or ends. */
    public static void second(MinecraftServer server) {
        if (FIELDS.isEmpty()) {
            return;
        }
        Config.Domain n = Config.get().domain;
        for (Iterator<Map.Entry<UUID, Field>> all = new HashMap<>(FIELDS).entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<UUID, Field> entry = all.next();
            UUID id = entry.getKey();
            Field field = entry.getValue();
            LivingEntity owner = Legion.owner(server, id);
            if (owner == null || !owner.isAlive() || T.stage(owner) == null) {
                end(server, id, "gone");
                continue;
            }
            if (field.level.getGameTime() >= field.until) {
                end(server, id, "over");
                continue;
            }
            LivingEntity stands = zavi.livingarmor.link.Links.wearerOf(id) != null ? zavi.livingarmor.link.Links.wearerOf(id) : owner;
            if (!covers(id, stands)) {
                end(server, id, "left");
                continue;
            }
            double soul = T.existence(owner).getSpiritualHealth();
            double most = owner.getAttributeValue(TensuraAttributes.MAX_SPIRITUAL_HEALTH);
            if (n.breaksOnSoulLossPercent > 0 && field.soul - soul >= most * n.breaksOnSoulLossPercent / 100.0) {
                end(server, id, "broken");
                continue;
            }
            field.soul = soul;
            if (!T.pay(owner, T.share(owner, n.costPercentPerSecond))) {
                end(server, id, "dry");
                continue;
            }
            Ultimates.ring(field.level, field.middle, n.radius, field.stage != Stage.ABYSSAL);
            // the legion inside it
            Stage stage = T.stage(owner);
            for (ConstructEntity body : Legion.BODIES.values()) {
                if (!id.equals(body.getOwnerUUID()) || body.record == null) {
                    continue;
                }
                boolean inside = covers(id, body);
                pace(body, inside ? n.speedPercent / 100.0 : 0);
                if (inside && n.reservePercentPerSecond > 0) {
                    double full = Stats.of(body.record, stage).reserve();
                    body.record.reserve = Math.min(full, body.record.reserve + full * n.reservePercentPerSecond / 100.0);
                }
            }
            // what the owner is shown, and what each path's domain does besides
            AABB box = new AABB(field.middle, field.middle).inflate(n.radius);
            for (LivingEntity inside : field.level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
                if (inside.position().distanceToSqr(field.middle) > n.radius * n.radius) {
                    continue;
                }
                if (Ultimates.friend(id, owner, inside)) {
                    if (field.stage == Stage.CELESTIAL && n.celestialHealPerSecond > 0 && inside.getHealth() < inside.getMaxHealth()) {
                        inside.heal((float) n.celestialHealPerSecond);
                    }
                    continue;
                }
                if (inside instanceof Mob mob && (mob instanceof Monster || mob.getTarget() != null && Ultimates.friend(id, owner, mob.getTarget()))) {
                    mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 40, 0, true, false, false));
                    if (field.stage == Stage.ABYSSAL && n.abyssalSlowness > 0) {
                        mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, n.abyssalSlowness - 1, true, false, false));
                    }
                }
            }
        }
    }

    private static void pace(ConstructEntity body, double more) {
        AttributeInstance speed = body.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        AttributeModifier has = speed.getModifier(SPEED);
        if (more <= 0) {
            if (has != null) {
                speed.removeModifier(SPEED);
            }
        } else if (has == null || Math.abs(has.amount() - more) > 1.0e-6) {
            speed.removeModifier(SPEED);
            speed.addTransientModifier(new AttributeModifier(SPEED, more, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** For tests and a stopping server. */
    public static void forget() {
        FIELDS.clear();
    }
}
