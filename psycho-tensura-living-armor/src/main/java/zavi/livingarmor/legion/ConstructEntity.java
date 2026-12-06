package zavi.livingarmor.legion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Config;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The body of an animated armor: an empty suit that walks. It is never
 * saved with its chunk. What it is, is kept in its record (Construct);
 * the body is made from the record when there is someone to see it and
 * written back whenever it leaves the world. Its armor and weapon are
 * real items in its own equipment slots, so the game's own rules for
 * armor, enchantments and wear all apply to it as they would to a
 * player.
 */
public class ConstructEntity extends PathfinderMob implements OwnableEntity {
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(ConstructEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    /** Bits: 0-3 move, 4-7 stance, 8-11 role, 12-15 the owner's stage, 16 reserve empty, 17 selected by its owner. */
    private static final EntityDataAccessor<Integer> ORDERS = SynchedEntityData.defineId(ConstructEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> RESERVE = SynchedEntityData.defineId(ConstructEntity.class, EntityDataSerializers.FLOAT);
    private static final net.minecraft.resources.ResourceLocation WEAK = LivingArmor.id("reserve_empty");

    /** Server only: what this is the body of. */
    public Construct record;
    /** The stage of its owner when it was last looked at. */
    public Stage stage = Stage.LIVING;
    private boolean gearChanged;
    private int stuck;
    private UUID avoid;
    private long avoidUntil;
    /** A spot given by a formation, in place of trailing behind; null for none. */
    public Vec3 formed;
    /** How far from that spot its formation lets it chase; 0 for as far as ever. */
    public double formedLeash;
    /** A formation spot it could not get to: it takes none until this game time. */
    public long noFormationUntil;
    private int unreached;
    long nextShot, nextSpell, nextTaunt, nextAlert;
    /** While set, it is not struck or pushed and is drawn fading: it is leaving the world as a spirit. */
    private boolean fading;

    public ConstructEntity(EntityType<? extends ConstructEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 0;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            setDropChance(slot, 0f);
        }
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.ATTACK_DAMAGE, 2).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 32).add(Attributes.STEP_HEIGHT, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, Optional.empty());
        builder.define(ORDERS, 0);
        builder.define(RESERVE, 1f);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Ranged());
        goalSelector.addGoal(2, new Strike());
        goalSelector.addGoal(3, new Station());
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    // ---- what it is ----

    /** Takes up a record: its equipment, its numbers, its health, its name. */
    public void adopt(Construct c, Stage ownerStage) {
        record = c;
        stage = ownerStage == null ? Stage.LIVING : ownerStage;
        for (int i = 0; i < Construct.SLOTS.length; i++) {
            setItemSlot(Construct.SLOTS[i], c.gear[i].copy());
        }
        entityData.set(OWNER, Optional.of(c.owner));
        restat();
        setHealth(c.health < 0 ? getMaxHealth() : (float) Math.max(1, Math.min(c.health, getMaxHealth())));
        setCustomName(c.name.isEmpty() ? null : Component.literal(c.name));
        TensuraSide.bind(this, c.owner, stats());
        sync();
    }

    public Stats stats() {
        ItemStack[] gear = new ItemStack[6];
        for (int i = 0; i < 6; i++) {
            gear[i] = getItemBySlot(Construct.SLOTS[i]);
        }
        return Stats.of(gear, stage, record == null ? Construct.Role.NONE : record.role, record == null ? 0 : record.rank());
    }

    /** Sets its numbers from what it now wears. */
    public void restat() {
        Stats s = stats();
        base(Attributes.MAX_HEALTH, s.health());
        base(Attributes.ATTACK_DAMAGE, s.damage());
        base(Attributes.MOVEMENT_SPEED, s.speed());
        if (getHealth() > getMaxHealth()) {
            setHealth(getMaxHealth());
        }
        gearChanged = false;
    }

    private void base(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
        AttributeInstance instance = getAttribute(attribute);
        if (instance != null && instance.getBaseValue() != value) {
            instance.setBaseValue(value);
        }
    }

    /** Writes what the body knows back to the record. */
    public void store() {
        if (record == null || level().isClientSide) {
            return;
        }
        for (int i = 0; i < Construct.SLOTS.length; i++) {
            record.gear[i] = getItemBySlot(Construct.SLOTS[i]).copy();
        }
        record.health = getHealth();
        record.dimension = level().dimension();
        record.x = getX();
        record.y = getY();
        record.z = getZ();
    }

    /** Tells the players' games how it stands. */
    public void sync() {
        if (record == null) {
            return;
        }
        Stats s = stats();
        int bits = record.move.ordinal() | record.stance.ordinal() << 4 | record.role.ordinal() << 8 | stage.ordinal() << 12 | (record.reserve <= 0 ? 1 << 16 : 0);
        entityData.set(ORDERS, bits);
        entityData.set(RESERVE, (float) Math.max(0, Math.min(1, s.reserve() <= 0 ? 0 : record.reserve / s.reserve())));
    }

    public Construct.Move move() {
        return Construct.Move.values()[Math.min(entityData.get(ORDERS) & 15, Construct.Move.values().length - 1)];
    }

    public Construct.Stance stance() {
        return Construct.Stance.values()[Math.min(entityData.get(ORDERS) >> 4 & 15, Construct.Stance.values().length - 1)];
    }

    public Construct.Role role() {
        return Construct.Role.values()[Math.min(entityData.get(ORDERS) >> 8 & 15, Construct.Role.values().length - 1)];
    }

    public Stage ownerStage() {
        return Stage.ALL.get(Math.min(entityData.get(ORDERS) >> 12 & 15, Stage.ALL.size() - 1));
    }

    public boolean reserveEmpty() {
        return (entityData.get(ORDERS) >> 16 & 1) != 0;
    }

    /** Its reserve of magicules, from 0 (empty) to 1. */
    public float reserve() {
        return entityData.get(RESERVE);
    }

    @Override
    public UUID getOwnerUUID() {
        return entityData.get(OWNER).orElse(null);
    }

    @Override
    public LivingEntity getOwner() {
        UUID owner = getOwnerUUID();
        if (owner == null) {
            return null;
        }
        if (level() instanceof ServerLevel level) {
            return level.getEntity(owner) instanceof LivingEntity living ? living : null;
        }
        return level().getPlayerByUUID(owner);
    }

    /** Whom it follows and defends in place of its owner, if anyone. */
    public LivingEntity ward() {
        if (record == null || record.ward == null || !(level() instanceof ServerLevel level)) {
            return null;
        }
        return level.getEntity(record.ward) instanceof LivingEntity living && living.isAlive() ? living : null;
    }

    public boolean sameSide(Entity other) {
        UUID owner = getOwnerUUID();
        if (owner == null || other == null) {
            return false;
        }
        return owner.equals(other.getUUID()) || other instanceof ConstructEntity fellow && owner.equals(fellow.getOwnerUUID());
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        return sameSide(other) || super.isAlliedTo(other);
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        return !sameSide(target) && super.canAttack(target);
    }

    // ---- where it should be ----

    /** How far from its post it will chase a foe. */
    public double leash() {
        double leash = Config.get().legion.leash;
        if (record != null && record.role == Construct.Role.DUELIST) {
            leash *= Config.get().roles.duelistLeashTimes;
        }
        if (record != null && (record.move == Construct.Move.HOLD || record.move == Construct.Move.GUARD)) {
            return Math.min(leash, record.radius + (record.role == Construct.Role.SENTINEL ? 4 : 8));
        }
        if (formed != null && formedLeash > 0) {
            return Math.min(leash, formedLeash);
        }
        return leash;
    }

    /** The middle of where it belongs: its owner, whoever it assists, or the spot it holds. Null when there is nowhere it knows of. */
    public Vec3 post() {
        if (record == null) {
            return null;
        }
        return switch (record.move) {
            case HOLD, GUARD -> record.anchor == null ? position() : Vec3.atBottomCenterOf(record.anchor);
            case ASSIST -> {
                LivingEntity ward = ward();
                yield ward != null ? ward.position() : owner();
            }
            default -> owner();
        };
    }

    private Vec3 owner() {
        LivingEntity owner = getOwner();
        return owner == null || !owner.isAlive() ? null : owner.position();
    }

    // ---- its mind ----

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (record == null) {
            return;
        }
        // a veteran is quicker on the uptake
        if ((tickCount + getId()) % Math.max(5, 10 - record.rank()) == 0) {
            think();
        }
        if ((tickCount + getId()) % 20 == 0) {
            second();
            RoleMind.second(this);
        }
    }

    /** Twice a second: is the foe it has still one to fight, and is there one it should take up? */
    private void think() {
        long now = level().getGameTime();
        if (avoid != null && now > avoidUntil) {
            avoid = null;
        }
        Vec3 post = post();
        LivingEntity target = getTarget();
        if (record.stance == Construct.Stance.PASSIVE || record.move == Construct.Move.RETREAT || record.held) {
            if (target != null) {
                setTarget(null);
            }
            return;
        }
        LivingEntity named = null;
        if (record.focus != null) {
            Entity found = ((ServerLevel) level()).getEntity(record.focus);
            if (found instanceof LivingEntity living && Targeting.may(this, living, true)) {
                named = living;
            } else if (found == null || !found.isAlive()) {
                record.focus = null;
            }
        }
        if (named != null) {
            if (target != named) {
                setTarget(named);
            }
            return;
        }
        if (target != null) {
            double leash = leash();
            boolean gone = !Targeting.may(this, target, false) || post != null && target.position().distanceToSqr(post) > leash * leash;
            if (!gone && getNavigation().isDone() && distanceToSqr(target) > 9 || !gone && getNavigation().isStuck()) {
                // it cannot get to this one: after three seconds of trying, leave it be for a while
                if (++stuck > 6) {
                    avoid = target.getUUID();
                    avoidUntil = now + 200;
                    gone = true;
                }
            } else {
                stuck = 0;
            }
            if (gone) {
                setTarget(null);
                target = null;
                stuck = 0;
            }
        }
        if (target == null || !Targeting.threat(this, target)) {
            LivingEntity better = Targeting.pick(this, post, avoid);
            if (better != null && (target == null || Targeting.threat(this, better))) {
                setTarget(better);
                RoleMind.tookUp(this, better);
            }
        }
    }

    /** Once a second: remember how it stands, and fall apart if its armor has. */
    private void second() {
        if (gearChanged) {
            restat();
        }
        int pieces = 0;
        for (int i = 0; i < 4; i++) {
            if (!getItemBySlot(Construct.SLOTS[i]).isEmpty()) {
                pieces++;
            }
        }
        if (pieces == 0) {
            // nothing left to inhabit
            hurt(damageSources().magic(), Float.MAX_VALUE);
            return;
        }
        AttributeInstance damage = getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) {
            boolean weak = record.reserve <= 0;
            if (weak && damage.getModifier(WEAK) == null) {
                damage.addTransientModifier(new AttributeModifier(WEAK, Config.get().legion.emptyReserveDamage - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            } else if (!weak && damage.getModifier(WEAK) != null) {
                damage.removeModifier(WEAK);
            }
        }
        store();
        sync();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (fading || source.getEntity() != null && sameSide(source.getEntity())) {
            return false;
        }
        if (!level().isClientSide && record != null) {
            if (RoleMind.turned(this, source, amount)) {
                return false;
            }
            amount = RoleMind.eased(this, amount);
            if (record.imbuedUntil > level().getGameTime()) {
                amount *= (float) Config.get().armorer.imbueDamageTimes;
            }
            amount *= (float) Bonus.ward(getOwner(), this);
        }
        boolean hurt = super.hurt(source, amount);
        if (hurt && record != null && !level().isClientSide) {
            record.lastFight = level().getGameTime();
        }
        return hurt;
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        float before = target instanceof LivingEntity living ? living.getHealth() : 0;
        boolean hit = super.doHurtTarget(target);
        if (hit && record != null && !level().isClientSide) {
            record.lastFight = level().getGameTime();
            ItemStack weapon = getMainHandItem();
            if (!weapon.isEmpty() && weapon.isDamageableItem()) {
                weapon.hurtAndBreak(1, this, EquipmentSlot.MAINHAND);
            }
            if (target instanceof LivingEntity living) {
                Legion.struck(this, living, Math.max(0, before - Math.max(0, living.getHealth())));
            }
        }
        return hit;
    }

    /** Its armor wears as a player's does. */
    @Override
    public void hurtArmor(DamageSource source, float amount) {
        doHurtEquipment(source, amount, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD);
    }

    @Override
    public void hurtHelmet(DamageSource source, float amount) {
        doHurtEquipment(source, amount, EquipmentSlot.HEAD);
    }

    @Override
    public void onEquippedItemBroken(Item item, EquipmentSlot slot) {
        super.onEquippedItemBroken(item, slot);
        gearChanged = true;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
        super.setItemSlot(slot, stack);
        gearChanged = true;
    }

    // ---- its end ----

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide && record != null) {
            Legion.fell(this, source);
        }
    }

    /** No lying about red: a fallen construct comes apart at once, and its spirit goes up. */
    @Override
    protected void tickDeath() {
        if (!level().isClientSide && !isRemoved()) {
            ((ServerLevel) level()).sendParticles(ParticleTypes.SOUL, getX(), getY() + 1, getZ(), 24, 0.3, 0.6, 0.3, 0.04);
            ((ServerLevel) level()).sendParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 12, 0.3, 0.6, 0.3, 0.02);
            zavi.livingarmor.Sounds.at(this, "dissolve", 1f, 0.9f + random.nextFloat() * 0.2f);
            remove(RemovalReason.KILLED);
        }
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        // nothing: its equipment is destroyed with it
    }

    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    @Override
    public boolean shouldDropExperience() {
        return false;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && record != null) {
            if (reason != RemovalReason.KILLED) {
                store();
            }
            Legion.gone(this);
        }
        super.remove(reason);
    }

    /** Leaves the world as a spirit (dormancy, being worn): the record keeps everything. */
    public void withdraw() {
        if (level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1, getZ(), 16, 0.3, 0.6, 0.3, 0.02);
        }
        discard();
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    @Override
    public boolean canPickUpLoot() {
        return false;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ARMOR_EQUIP_IRON.value();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ITEM_BREAK;
    }

    @Override
    protected void playStepSound(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        playSound(SoundEvents.ARMOR_EQUIP_CHAIN.value(), 0.12f, 0.8f + random.nextFloat() * 0.2f);
    }

    // ---- goals ----

    /** Fights what it has taken up, with whatever is in its hand. */
    private final class Strike extends MeleeAttackGoal {
        Strike() {
            super(ConstructEntity.this, 1.15, true);
        }

        private boolean allowed() {
            return record != null && record.stance != Construct.Stance.PASSIVE && record.move != Construct.Move.RETREAT && !record.held && !RoleMind.ranged(ConstructEntity.this);
        }

        @Override
        public boolean canUse() {
            return allowed() && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return allowed() && super.canContinueToUse();
        }
    }

    /** Fights from a distance: with a bow or crossbow in its hand, or a Spellbound with its bolt. */
    private final class Ranged extends Goal {
        private int again;

        Ranged() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = getTarget();
            return record != null && target != null && target.isAlive() && record.stance != Construct.Stance.PASSIVE && record.move != Construct.Move.RETREAT && !record.held
                    && RoleMind.ranged(ConstructEntity.this);
        }

        @Override
        public void stop() {
            getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity target = getTarget();
            if (target == null) {
                return;
            }
            getLookControl().setLookAt(target, 30f, 30f);
            double far = distanceTo(target), reach = RoleMind.reach(ConstructEntity.this);
            boolean sees = getSensing().hasLineOfSight(target);
            if (--again <= 0) {
                again = 10;
                double keep = Config.get().roles.bowKeepFrom;
                if (far < keep) {
                    // too near: back away, never off a cliff or out of its leash
                    Vec3 away = position().subtract(target.position()).multiply(1, 0, 1);
                    Vec3 to = away.lengthSqr() < 1.0e-4 ? null : Formations.ground(level(), position().add(away.normalize().scale(6)), getY());
                    Vec3 post = post();
                    if (to != null && (post == null || to.distanceToSqr(post) < leash() * leash())) {
                        getNavigation().moveTo(to.x, to.y, to.z, 1.2);
                    }
                } else if (far > reach * 0.85 || !sees) {
                    getNavigation().moveTo(target, 1.1);
                } else {
                    getNavigation().stop();
                }
            }
            if (sees && far <= reach) {
                RoleMind.loose(ConstructEntity.this, target);
            }
        }
    }

    /** Goes to where it belongs when it has nobody to fight: behind its owner, to its place in the formation, back to its post, or about its beat. */
    private final class Station extends Goal {
        private Vec3 goal;
        private int again;
        private long wanderAt;

        Station() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private Vec3 want() {
            if (record == null) {
                return null;
            }
            if (formed != null) {
                return formed;
            }
            Vec3 post = post();
            if (post == null) {
                return null;
            }
            if (record.move == Construct.Move.GUARD && !record.held) {
                long now = level().getGameTime();
                if (goal == null || now >= wanderAt) {
                    wanderAt = now + 80 + random.nextInt(120);
                    double angle = random.nextDouble() * Math.PI * 2, far = random.nextDouble() * record.radius;
                    return post.add(Math.cos(angle) * far, 0, Math.sin(angle) * far);
                }
                return goal;
            }
            return post;
        }

        private double from() {
            if (record == null) {
                return 4;
            }
            if (formed != null) {
                return 1.5;
            }
            return switch (record.move) {
                case HOLD, GUARD -> 1.5;
                default -> Config.get().legion.followFrom;
            };
        }

        private double to() {
            if (record == null || formed != null) {
                return 1;
            }
            return switch (record.move) {
                case HOLD, GUARD -> 1;
                default -> Config.get().legion.followTo;
            };
        }

        @Override
        public boolean canUse() {
            if (record == null || getTarget() != null && record.stance != Construct.Stance.PASSIVE && record.move != Construct.Move.RETREAT && !record.held) {
                return false;
            }
            Vec3 want = want();
            if (want == null || position().distanceToSqr(want) < from() * from()) {
                return false;
            }
            goal = want;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            if (record == null || goal == null || getTarget() != null && record.stance != Construct.Stance.PASSIVE && record.move != Construct.Move.RETREAT && !record.held) {
                return false;
            }
            return position().distanceToSqr(goal) > to() * to();
        }

        @Override
        public void start() {
            again = 0;
        }

        @Override
        public void stop() {
            getNavigation().stop();
        }

        @Override
        public void tick() {
            if (--again > 0) {
                return;
            }
            again = adjustedTickDelay(10);
            Vec3 want = want();
            if (want != null) {
                goal = want;
            }
            if (goal != null) {
                double far = position().distanceToSqr(goal);
                boolean going = getNavigation().moveTo(goal.x, goal.y, goal.z, far > 144 ? 1.35 : 1.0);
                if (formed != null && goal == formed) {
                    // a place in the formation that cannot be got to is given up for a while, never stood staring at
                    unreached = going ? 0 : unreached + 1;
                    if (unreached >= 3) {
                        unreached = 0;
                        formed = null;
                        noFormationUntil = level().getGameTime() + 200;
                    }
                }
            }
        }
    }

    @Override
    public boolean isPushable() {
        return !fading && super.isPushable();
    }

    public boolean sameOwner(ConstructEntity other) {
        return Objects.equals(getOwnerUUID(), other.getOwnerUUID());
    }
}
