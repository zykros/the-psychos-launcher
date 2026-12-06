package zavi.livingarmor.legion;

import io.github.manasmods.manascore.network.api.util.Changeable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Config;
import zavi.livingarmor.T;
import zavi.livingarmor.link.Links;
import zavi.livingarmor.race.Deeds;

import java.util.Objects;
import java.util.UUID;

/**
 * What a construct's role makes it do beyond walking up and striking:
 * the Guardian's standing in the way, a shield's turning of blows, the
 * Vanguard's drawing of foes, the Duelist's slipping of blows, shooting
 * (anyone with a bow; a Marksman well), the Spellbound's three spells and
 * the Sentinel's watch. A veteran's ranks sharpen the chances a little.
 */
public final class RoleMind {
    private RoleMind() {}

    private static boolean shielding;

    private static double chance(ConstructEntity body, double percent) {
        return (percent + body.record.rank() * Config.get().roles.rankChancePercent) / 100.0;
    }

    // ---- the Guardian ----

    /** A blow is about to land on somebody: a Guardian that stands by them, and is theirs to be guarded by, takes a share of it first. */
    public static void shield(LivingEntity struck, DamageSource source, Changeable<Float> amount) {
        if (shielding || Legion.BODIES.isEmpty() || amount.get() == null || amount.get() <= 0 || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || source.is(DamageTypeTags.BYPASSES_EFFECTS)) {
            return;
        }
        Config.RoleNumbers n = Config.get().roles;
        UUID side = struck instanceof ConstructEntity fellow ? fellow.getOwnerUUID() : struck.getUUID();
        ConstructEntity best = null;
        double near = n.guardianRange * n.guardianRange;
        for (ConstructEntity body : Legion.BODIES.values()) {
            Construct c = body.record;
            if (c == null || c.role != Construct.Role.GUARDIAN || body == struck || !body.isAlive() || body.level() != struck.level() || c.held
                    || c.stance == Construct.Stance.PASSIVE) {
                continue;
            }
            boolean charge = c.owner.equals(side) || struck.getUUID().equals(c.ward) || Links.wears(c.owner, struck);
            if (!charge || source.getEntity() != null && body.sameSide(source.getEntity())) {
                continue;
            }
            double far = body.distanceToSqr(struck);
            if (far <= near) {
                near = far;
                best = body;
            }
        }
        if (best == null) {
            return;
        }
        float taken = (float) (amount.get() * Math.min(0.9, chance(best, n.guardianTakesPercent)));
        shielding = true;
        try {
            best.hurt(source, taken);
        } finally {
            shielding = false;
        }
        amount.set(amount.get() - taken);
        Construct c = best.record;
        if (c != null) {
            c.defended++;
            c.intercepted += taken;
            c.proficiency += taken * 0.25;
            LivingEntity owner = best.getOwner();
            if (owner != null && struck != owner && struck.getHealth() < struck.getMaxHealth() * 0.5f) {
                Deeds.add(owner, Deeds.PROTECTED, taken);
            }
        }
        if (best.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ENCHANTED_HIT, best.getX(), best.getY() + 1.2, best.getZ(), 6, 0.3, 0.4, 0.3, 0.05);
        }
    }

    // ---- blows on the construct itself ----

    /** Whether a blow on a construct came to nothing: turned on its shield, or slipped by a Duelist. */
    static boolean turned(ConstructEntity body, DamageSource source, float amount) {
        Construct c = body.record;
        Config.RoleNumbers n = Config.get().roles;
        if (amount <= 0 || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        Vec3 from = source.getSourcePosition();
        ItemStack off = body.getOffhandItem();
        if (from != null && off.getItem() instanceof ShieldItem && !source.is(DamageTypeTags.BYPASSES_SHIELD)) {
            Vec3 towards = from.subtract(body.position()).multiply(1, 0, 1), facing = Vec3.directionFromRotation(0, body.yBodyRot);
            if (towards.lengthSqr() > 1.0e-4 && towards.normalize().dot(facing) > 0
                    && body.getRandom().nextDouble() < chance(body, c.role == Construct.Role.GUARDIAN ? n.guardianShieldBlockPercent : n.shieldBlockPercent)) {
                off.hurtAndBreak(1 + (int) (amount / 4), body, EquipmentSlot.OFFHAND);
                body.playSound(SoundEvents.SHIELD_BLOCK, 1f, 0.9f + body.getRandom().nextFloat() * 0.2f);
                c.defended++;
                c.proficiency += 0.5;
                c.lastFight = body.level().getGameTime();
                return true;
            }
        }
        if (c.role == Construct.Role.DUELIST && source.getDirectEntity() instanceof LivingEntity && source.getDirectEntity() == source.getEntity()
                && body.getRandom().nextDouble() < chance(body, n.duelistEvadePercent)) {
            if (body.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.CLOUD, body.getX(), body.getY() + 0.8, body.getZ(), 5, 0.2, 0.3, 0.2, 0.02);
            }
            Vec3 side = Vec3.directionFromRotation(0, body.yBodyRot + (body.getRandom().nextBoolean() ? 90 : -90)).scale(0.5);
            body.push(side.x, 0.1, side.z);
            body.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.6f, 1.6f);
            c.lastFight = body.level().getGameTime();
            return true;
        }
        return false;
    }

    /** A Sentinel at its post stands firmer. */
    static float eased(ConstructEntity body, float amount) {
        Construct c = body.record;
        if (c.role == Construct.Role.SENTINEL && c.anchor != null && (c.move == Construct.Move.HOLD || c.move == Construct.Move.GUARD)
                && body.position().distanceToSqr(Vec3.atBottomCenterOf(c.anchor)) < (c.radius + 1.5) * (c.radius + 1.5)) {
            return (float) (amount * Config.get().roles.sentinelPostDamage);
        }
        return amount;
    }

    // ---- once a second ----

    static void second(ConstructEntity body) {
        Construct c = body.record;
        if (c == null || !body.isAlive()) {
            return;
        }
        long now = body.level().getGameTime();
        if (c.role == Construct.Role.VANGUARD && now >= body.nextTaunt && c.stance != Construct.Stance.PASSIVE && !c.held) {
            body.nextTaunt = now + (long) (Config.get().roles.vanguardTauntSeconds * 20);
            taunt(body);
        }
        if (c.role == Construct.Role.SPELLBOUND && now >= body.nextSpell && !c.held && c.stance != Construct.Stance.PASSIVE && !"bolt".equals(spell(c))) {
            if (cast(body)) {
                body.nextSpell = now + (long) (Config.get().roles.spellSeconds * 20 * 2);
            }
        }
    }

    /** A Vanguard calls onto itself whatever nearby is after its owner, its charge or a fellow that is no Vanguard. Says how many turned. */
    public static int taunt(ConstructEntity body) {
        double range = Config.get().roles.vanguardTauntRange;
        LivingEntity owner = body.getOwner(), ward = body.ward();
        int turned = 0;
        for (Mob mob : body.level().getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(range, range / 2, range), m -> m.isAlive() && !(m instanceof ConstructEntity))) {
            LivingEntity after = mob.getTarget();
            if (after == null || after == body || !Targeting.may(body, mob, false)) {
                continue;
            }
            boolean ours = after == owner || after == ward || after instanceof ConstructEntity fellow && body.sameOwner(fellow) && fellow.record != null
                    && fellow.record.role != Construct.Role.VANGUARD || owner != null && Links.wears(owner.getUUID(), after);
            if (ours) {
                mob.setTarget(body);
                turned++;
            }
        }
        if (turned > 0) {
            body.playSound(SoundEvents.ANVIL_LAND, 0.4f, 1.6f);
            body.record.defended += turned;
            body.record.proficiency += turned;
        }
        return turned;
    }

    /** A Sentinel that takes up a foe tells its owner, now and then. */
    static void tookUp(ConstructEntity body, LivingEntity foe) {
        Construct c = body.record;
        long now = body.level().getGameTime();
        if (c.role != Construct.Role.SENTINEL || now < body.nextAlert) {
            return;
        }
        body.nextAlert = now + (long) (Config.get().roles.sentinelAlertSeconds * 20);
        if (body.getOwner() instanceof ServerPlayer owner) {
            owner.sendSystemMessage(Component.translatable("psycho_living_armor.sentinel", Legion.name(c), foe.getDisplayName(), body.getBlockX(), body.getBlockY(), body.getBlockZ())
                    .withStyle(ChatFormatting.GOLD));
        }
    }

    // ---- fighting from afar ----

    private static String spell(Construct c) {
        return c.spell.isEmpty() ? Workshop.SPELLS[0] : c.spell;
    }

    private static boolean bow(ConstructEntity body) {
        return body.getMainHandItem().getItem() instanceof ProjectileWeaponItem;
    }

    /** Whether it fights from a distance: a bow or crossbow in hand, or a Spellbound whose spell is the bolt and who can pay for it. */
    public static boolean ranged(ConstructEntity body) {
        Construct c = body.record;
        if (c == null) {
            return false;
        }
        return bow(body) || c.role == Construct.Role.SPELLBOUND && "bolt".equals(spell(c)) && c.reserve >= Config.get().roles.boltReserve;
    }

    static double reach(ConstructEntity body) {
        Config.RoleNumbers n = Config.get().roles;
        if (!bow(body)) {
            return n.spellRange;
        }
        return body.record.role == Construct.Role.MARKSMAN ? n.marksmanRange : n.bowRange;
    }

    /** Whether nothing of its own side stands between it and its foe. */
    public static boolean clearShot(ConstructEntity body, LivingEntity target) {
        Vec3 from = body.getEyePosition(), to = target.getEyePosition();
        UUID owner = body.getOwnerUUID();
        for (LivingEntity one : body.level().getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1), e -> e != body && e != target && e.isAlive())) {
            boolean ours = body.sameSide(one) || Objects.equals(one.getUUID(), body.record.ward) || owner != null && Links.wears(owner, one);
            if (ours && one.getBoundingBox().inflate(0.4).clip(from, to).isPresent()) {
                return false;
            }
        }
        return true;
    }

    /** Looses an arrow or a bolt at its foe if it is time and the way is clear. Says whether it did. */
    public static boolean loose(ConstructEntity body, LivingEntity target) {
        Construct c = body.record;
        Config.RoleNumbers n = Config.get().roles;
        long now = body.level().getGameTime();
        if (bow(body)) {
            if (now < body.nextShot || !clearShot(body, target)) {
                return false;
            }
            boolean marksman = c.role == Construct.Role.MARKSMAN;
            body.nextShot = now + (long) ((marksman ? n.marksmanSeconds : n.bowSeconds) * 20 * (1 - 0.04 * c.rank()));
            ItemStack weapon = body.getMainHandItem();
            AbstractArrow arrow = ProjectileUtil.getMobArrow(body, new ItemStack(Items.ARROW), 1f, weapon);
            double dx = target.getX() - body.getX(), dy = target.getY(0.3333) - arrow.getY(), dz = target.getZ() - body.getZ(), flat = Math.sqrt(dx * dx + dz * dz);
            arrow.shoot(dx, dy + flat * 0.2, dz, 1.6f, (float) Math.max(0, (marksman ? n.marksmanSpread : n.bowSpread) - c.rank()));
            arrow.setBaseDamage(2 + body.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * 0.5 * (marksman ? n.marksmanDamageTimes : 1));
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
            body.level().addFreshEntity(arrow);
            body.playSound(SoundEvents.ARROW_SHOOT, 1f, 1f / (body.getRandom().nextFloat() * 0.4f + 0.8f));
            body.swing(InteractionHand.MAIN_HAND);
            if (weapon.isDamageableItem()) {
                weapon.hurtAndBreak(1, body, EquipmentSlot.MAINHAND);
            }
            c.lastFight = now;
            return true;
        }
        if (now < body.nextSpell || c.reserve < n.boltReserve || !clearShot(body, target)) {
            return false;
        }
        body.nextSpell = now + (long) (n.spellSeconds * 20);
        c.reserve -= n.boltReserve;
        c.lastFight = now;
        float before = target.getHealth();
        Vec3 from = body.getEyePosition(), to = target.getEyePosition();
        if (body.level() instanceof ServerLevel level) {
            for (double f = 0.1; f < 1; f += 0.1) {
                Vec3 at = from.lerp(to, f);
                level.sendParticles(ParticleTypes.WITCH, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0);
            }
            level.sendParticles(ParticleTypes.ENCHANTED_HIT, to.x, to.y, to.z, 8, 0.2, 0.2, 0.2, 0.1);
        }
        body.playSound(SoundEvents.EVOKER_CAST_SPELL, 0.7f, 1.4f);
        body.swing(InteractionHand.MAIN_HAND);
        target.hurt(body.damageSources().indirectMagic(body, body), (float) (n.boltDamage * (1 + 0.25 * body.stage.tier())));
        Legion.struck(body, target, Math.max(0, before - Math.max(0, target.getHealth())));
        return true;
    }

    /** A Spellbound's ward or mending, if there is call for it and it can pay. Says whether it cast. */
    public static boolean cast(ConstructEntity body) {
        Construct c = body.record;
        Config.RoleNumbers n = Config.get().roles;
        if (c == null || c.role != Construct.Role.SPELLBOUND) {
            return false;
        }
        long now = body.level().getGameTime();
        ServerLevel level = (ServerLevel) body.level();
        if ("ward".equals(spell(c))) {
            LivingEntity owner = body.getOwner();
            boolean fighting = body.getTarget() != null || now - c.lastFight < 100 || owner != null && owner.getLastHurtByMob() != null && owner.tickCount - owner.getLastHurtByMobTimestamp() < 100;
            if (!fighting || c.reserve < n.wardReserve) {
                return false;
            }
            c.reserve -= n.wardReserve;
            int ticks = (int) (n.wardSeconds * 20);
            for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, body.getBoundingBox().inflate(8), e -> e.isAlive())) {
                UUID mine = body.getOwnerUUID();
                if (one == body || body.sameSide(one) || Objects.equals(one.getUUID(), c.ward) || mine != null && Links.wears(mine, one)) {
                    one.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, ticks, 0, true, true, true));
                    level.sendParticles(ParticleTypes.END_ROD, one.getX(), one.getY() + 1, one.getZ(), 4, 0.3, 0.5, 0.3, 0.01);
                }
            }
            body.playSound(SoundEvents.EVOKER_PREPARE_SUMMON, 0.6f, 1.6f);
            return true;
        }
        if ("mend".equals(spell(c))) {
            if (c.reserve < n.mendReserve) {
                return false;
            }
            ConstructEntity worst = null;
            double least = 0.8;
            for (ConstructEntity fellow : level.getEntitiesOfClass(ConstructEntity.class, body.getBoundingBox().inflate(10), e -> e.isAlive() && body.sameOwner(e))) {
                double part = fellow.getHealth() / fellow.getMaxHealth();
                if (part < least) {
                    least = part;
                    worst = fellow;
                }
            }
            if (worst == null) {
                return false;
            }
            c.reserve -= n.mendReserve;
            worst.heal((float) (worst.getMaxHealth() * n.mendPercent / 100.0));
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, worst.getX(), worst.getY() + 1, worst.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
            body.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.9f, 1.2f);
            c.proficiency += 0.5;
            return true;
        }
        return false;
    }
}
