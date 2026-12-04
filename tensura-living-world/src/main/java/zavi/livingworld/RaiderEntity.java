package zavi.livingworld;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.FleeEntityGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

/**
 * The Orc Horde. Four kinds, each its own creature to the game (so each
 * has its own strength in Tensura's eyes, its own drops and its own line
 * on a guild board), and each fights its own way:
 *
 * the grunt comes straight on, and runs when it is nearly dead and no
 * chief is near to see; the brute raises a shield that turns blows from
 * the front (an axe, or a blow from behind, breaks its guard and leaves
 * it reeling); the shaman keeps back, marks the ground and strikes it a
 * second later, and mends the others; the chief cleaves in a wide arc
 * after a clear wind-up, charges in a straight line (and is left dazed
 * and open if it meets nothing), and at half health roars the camp into a
 * frenzy.
 *
 * None of them grows with the player. A raider that belongs to a camp
 * loses heart when the camp's chief is dead: it runs, and is gone.
 */
public class RaiderEntity extends HostileEntity {
    public enum Kind { GRUNT, BRUTE, SHAMAN, CHIEF }

    private static final TrackedData<Integer> POSE = DataTracker.registerData(RaiderEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public static final int NONE = 0, GUARD = 1, CLEAVE = 2, CHARGE_WIND = 3, CHARGING = 4, DAZED = 5, CAST = 6, ROAR = 7;
    public static final int CLEAVE_WIND = 18, CHARGE_WINDUP = 22, CHARGE_RUN = 16, DAZE = 50;

    private long camp = Long.MIN_VALUE;
    private int move, cooldown = 40, guardFor, routed = -1;
    private boolean frenzied, hitSomething;
    /** The Horde's lord (see Legends): a chief half as big again and several times as strong, of whom there is one in the world. */
    private boolean lord, roared;
    private Vec3d dash = Vec3d.ZERO;
    private final Caster caster = new Caster();
    private ServerBossBar bar;

    public RaiderEntity(EntityType<? extends RaiderEntity> type, World world) {
        super(type, world);
        experiencePoints = kind() == Kind.CHIEF ? 80 : kind() == Kind.GRUNT ? 6 : 12;
    }

    public Kind kind() {
        EntityType<?> t = getType();
        return t == LivingWorld.CHIEF ? Kind.CHIEF : t == LivingWorld.BRUTE ? Kind.BRUTE : t == LivingWorld.SHAMAN ? Kind.SHAMAN : Kind.GRUNT;
    }

    public static DefaultAttributeContainer.Builder attributes(Kind kind) {
        DefaultAttributeContainer.Builder b = HostileEntity.createHostileAttributes().add(EntityAttributes.GENERIC_FOLLOW_RANGE, 28);
        return switch (kind) {
            case GRUNT -> b.add(EntityAttributes.GENERIC_MAX_HEALTH, 30).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 5).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3).add(EntityAttributes.GENERIC_ARMOR, 2);
            case BRUTE -> b.add(EntityAttributes.GENERIC_MAX_HEALTH, 50).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 7).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.27).add(EntityAttributes.GENERIC_ARMOR, 8)
                    .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.5);
            case SHAMAN -> b.add(EntityAttributes.GENERIC_MAX_HEALTH, 26).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 3).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3);
            case CHIEF -> b.add(EntityAttributes.GENERIC_MAX_HEALTH, 220).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 11).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3).add(EntityAttributes.GENERIC_ARMOR, 12)
                    .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.85);
        };
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(POSE, NONE);
    }

    /** What it is doing, for the picture of it (and the tests). */
    public int stance() {
        return dataTracker.get(POSE);
    }

    private void stance(int pose) {
        dataTracker.set(POSE, pose);
        move = 0;
    }

    public boolean lord() {
        return lord;
    }

    /** Makes this chief the lord of the Horde. */
    public void crown(String name) {
        lord = true;
        setCustomName(net.minecraft.text.Text.literal(name));
        Object[][] more = {{EntityAttributes.GENERIC_SCALE, 0.35}, {EntityAttributes.GENERIC_MAX_HEALTH, 440.0}, {EntityAttributes.GENERIC_ATTACK_DAMAGE, 9.0}, {EntityAttributes.GENERIC_ARMOR, 6.0}};
        for (Object[] m : more) {
            @SuppressWarnings("unchecked")
            var a = getAttributeInstance((net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.attribute.EntityAttribute>) m[0]);
            if (a != null) {
                a.removeModifier(LivingWorld.id("lord"));
                a.addPersistentModifier(new net.minecraft.entity.attribute.EntityAttributeModifier(LivingWorld.id("lord"), (Double) m[1], net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADD_VALUE));
            }
        }
        calculateDimensions();
        setHealth(getMaxHealth());
    }

    public long camp() {
        return camp;
    }

    public void setCamp(BlockPos drum) {
        camp = drum.asLong();
        setPositionTarget(drum, 24);
        setPersistent();
    }

    public boolean routed() {
        return routed >= 0;
    }

    private boolean busy() {
        int s = stance();
        return s == CLEAVE || s == CHARGE_WIND || s == CHARGING || s == DAZED || s == ROAR;
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(1, new FleeEntityGoal<>(this, LivingEntity.class, e -> true, 12f, 1.1, 1.35, e -> afraidOf(e)));
        goalSelector.add(2, new MeleeAttackGoal(this, 1.1, true) {
            @Override
            public boolean canStart() {
                return kind() != Kind.SHAMAN && !busy() && !routed() && super.canStart();
            }

            @Override
            public boolean shouldContinue() {
                return !busy() && !routed() && super.shouldContinue();
            }
        });
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 10f));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this).setGroupRevenge());
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
        targetSelector.add(3, new ActiveTargetGoal<>(this, MerchantEntity.class, 10, true, false, e -> true));
        targetSelector.add(3, new ActiveTargetGoal<>(this, IronGolemEntity.class, true));
    }

    /** A grunt nearly dead runs unless its chief is by; anyone runs once the camp is broken. */
    private boolean afraidOf(LivingEntity e) {
        if (!(e instanceof PlayerEntity) && !(e instanceof FolkEntity)) {
            return false;
        }
        if (routed()) {
            return true;
        }
        return kind() == Kind.GRUNT && getHealth() < getMaxHealth() * 0.25f
                && getWorld().getEntitiesByType(LivingWorld.CHIEF, getBoundingBox().expand(24), LivingEntity::isAlive).isEmpty();
    }

    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        if (kind() == Kind.CHIEF) {
            setPersistent();
        }
        return super.initialize(world, difficulty, reason, data);
    }

    private void sound(String name, SoundEvent otherwise, float pitch) {
        SoundEvent s = Sounds.effect(name);
        getWorld().playSound(null, getX(), getY(), getZ(), s != null ? s : otherwise, SoundCategory.HOSTILE, 1.4f, pitch);
    }

    private void voice(String moment) {
        SoundEvent s = Sounds.voice("orc_chief", moment);
        if (s != null) {
            getWorld().playSound(null, getX(), getEyeY(), getZ(), s, SoundCategory.HOSTILE, 2f, 1f);
        }
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world)) {
            return;
        }
        if (lord) {
            if (age == 6) {   // beside Tensura: twenty chiefs' worth of magicules and aura, and the skills of a lord of the starving
                Tensura.empower(this, Legends.Legend.ORC_LORD.times);
                Tensura.school(this, Legends.Legend.ORC_LORD.knows);
            }
            if (!roared && getTarget() != null) {
                roared = true;
                SoundEvent roar = Sounds.voice("orc_lord", "alert");
                if (roar != null) {
                    world.playSound(null, getX(), getY(), getZ(), roar, net.minecraft.sound.SoundCategory.HOSTILE, 3f, 1f);
                }
            }
            if (age % 100 == 50 && !Travel.LIVE.contains(getUuid())) {
                discard();   // (a lord the world no longer knows of: see Legends)
                return;
            }
        }
        // A raider with a camp looks to it: with the chief dead, the heart goes out of them.
        if (camp != Long.MIN_VALUE && kind() != Kind.CHIEF && routed < 0 && age % 40 == 7) {
            WorldState.Camp c = WorldState.of(world.getServer()).campIfKnown(camp);
            if (c != null && c.status != WorldState.Camp.ACTIVE) {
                routed = 0;
                setTarget(null);
                clearPositionTarget();
            }
        }
        if (routed >= 0) {
            setTarget(null);
            if (++routed > 500 || routed > 100 && world.getClosestPlayer(this, 24) == null) {
                world.spawnParticles(ParticleTypes.POOF, getX(), getBodyY(0.5), getZ(), 12, 0.3, 0.5, 0.3, 0.02);
                discard();
            }
            return;
        }
        LivingEntity target = getTarget();
        switch (kind()) {
            case BRUTE -> brute(target);
            case SHAMAN -> shaman(world, target);
            case CHIEF -> chief(world, target);
            default -> {
            }
        }
    }

    // ---- the brute: a shield that must be got round or broken ----

    private void brute(LivingEntity target) {
        if (stance() == DAZED) {
            if (++move > 40) {
                stance(NONE);
            }
            return;
        }
        if (stance() == GUARD) {
            if (--guardFor <= 0) {
                stance(NONE);
                cooldown = 50 + random.nextInt(40);
            }
        } else if (target != null && --cooldown <= 0 && squaredDistanceTo(target) < 36) {
            stance(GUARD);
            guardFor = 40;
            sound("shield_up", SoundEvents.ITEM_SHIELD_BLOCK, 0.8f);
        }
    }

    /** Whether a blow comes from in front of it (within a quarter turn of where its body faces). */
    private boolean fromFront(DamageSource source) {
        Vec3d from = source.getPosition();
        if (from == null) {
            return false;
        }
        Vec3d to = from.subtract(getPos()).multiply(1, 0, 1), facing = Vec3d.fromPolar(0, bodyYaw);
        return to.lengthSquared() > 1e-4 && to.normalize().dotProduct(facing) > 0.3;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (kind() == Kind.BRUTE && stance() == GUARD && !source.isIn(DamageTypeTags.BYPASSES_ARMOR)) {
            boolean axe = source.getAttacker() instanceof LivingEntity a && a.getMainHandStack().getItem() instanceof AxeItem;
            if (fromFront(source) && !axe) {
                sound("shield_block", SoundEvents.ITEM_SHIELD_BLOCK, 1f);
                return false;   // turned aside
            }
            // Got round, or hit with an axe: the guard is broken and it reels.
            stance(DAZED);
            addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 3));
            sound("shield_break", SoundEvents.ITEM_SHIELD_BREAK, 1f);
            amount *= 1.5f;
        }
        if (kind() == Kind.CHIEF && stance() == DAZED) {
            amount *= 1.5f;   // the opening a dodged charge gives
        }
        return super.damage(source, amount);
    }

    // ---- the shaman: keeps back, hexes the ground, mends the others ----

    private void shaman(ServerWorld world, LivingEntity target) {
        caster.tick(this, target, e -> e instanceof RaiderEntity, 6f);
        dataTracker.set(POSE, caster.winding() ? CAST : NONE);
        if (age % 100 == 50) {
            RaiderEntity worst = null;
            for (RaiderEntity r : world.getEntitiesByClass(RaiderEntity.class, getBoundingBox().expand(12), r -> r != this && r.isAlive() && r.getHealth() < r.getMaxHealth() * 0.7f)) {
                if (worst == null || r.getHealth() / r.getMaxHealth() < worst.getHealth() / worst.getMaxHealth()) {
                    worst = r;
                }
            }
            if (worst != null) {
                worst.heal(worst.kind() == Kind.CHIEF ? 12f : 8f);
                world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, worst.getX(), worst.getBodyY(0.8), worst.getZ(), 10, 0.4, 0.5, 0.4, 0);
                sound("hex_mend", SoundEvents.ENTITY_WITCH_DRINK, 0.7f);
            }
        }
    }

    // ---- the chief ----

    private void chief(ServerWorld world, LivingEntity target) {
        if (bar == null) {
            bar = new ServerBossBar(getDisplayName(), BossBar.Color.RED, BossBar.Style.PROGRESS);
        }
        bar.setPercent(getHealth() / getMaxHealth());
        move++;
        switch (stance()) {
            case CLEAVE -> {
                getNavigation().stop();
                Vec3d facing = Vec3d.fromPolar(0, bodyYaw);
                if (move < CLEAVE_WIND) {   // the arc it is about to cut, drawn on the ground while it winds up
                    for (int i = -3; i <= 3; i++) {
                        Vec3d at = getPos().add(facing.rotateY(i * 0.35f).multiply(4.2));
                        world.spawnParticles(ParticleTypes.CRIT, at.x, at.y + 0.2, at.z, 1, 0.1, 0, 0.1, 0);
                    }
                } else {
                    sound("chief_cleave", SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 0.6f);
                    for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(4.6, 1.5, 4.6), e -> e != this && e.isAlive() && !(e instanceof RaiderEntity))) {
                        Vec3d to = e.getPos().subtract(getPos()).multiply(1, 0, 1);
                        if (to.length() <= 4.6 && (to.lengthSquared() < 1 || to.normalize().dotProduct(facing) > 0.35)) {
                            e.damage(world.getDamageSources().mobAttack(this), frenzied ? 17f : 14f);
                            e.takeKnockback(1.2, -facing.x, -facing.z);
                        }
                    }
                    world.spawnParticles(ParticleTypes.SWEEP_ATTACK, getX() + facing.x * 2.5, getBodyY(0.5), getZ() + facing.z * 2.5, 4, 1.2, 0.2, 1.2, 0);
                    stance(NONE);
                    cooldown = frenzied ? 30 : 50;
                }
            }
            case CHARGE_WIND -> {
                getNavigation().stop();
                if (move == 1) {
                    voice("charge");
                }
                for (int i = 2; i <= 12; i += 2) {   // the line it will run, shown the whole wind-up
                    Vec3d at = getPos().add(dash.multiply(i));
                    world.spawnParticles(ParticleTypes.ANGRY_VILLAGER, at.x, at.y + 0.3, at.z, 1, 0, 0, 0, 0);
                }
                if (move >= CHARGE_WINDUP) {
                    stance(CHARGING);
                    hitSomething = false;
                    sound("chief_charge", SoundEvents.ENTITY_RAVAGER_ROAR, 0.8f);
                }
            }
            case CHARGING -> {
                getNavigation().stop();
                setYaw((float) (Math.atan2(-dash.x, dash.z) * 180 / Math.PI));
                bodyYaw = headYaw = getYaw();
                Vec3d before = getPos();
                move(net.minecraft.entity.MovementType.SELF, dash.multiply(0.85).add(0, getVelocity().y, 0));
                world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 0.2, getZ(), 2, 0.3, 0.1, 0.3, 0.01);
                for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(0.6), e -> e != this && e.isAlive() && !(e instanceof RaiderEntity))) {
                    if (e.damage(world.getDamageSources().mobAttack(this), 12f)) {
                        e.takeKnockback(1.6, -dash.x, -dash.z);
                        hitSomething = true;
                    }
                }
                boolean stopped = getPos().subtract(before).horizontalLength() < 0.3;
                if (move >= CHARGE_RUN || stopped) {
                    if (hitSomething) {
                        stance(NONE);
                    } else {   // it ran at nothing, or into a wall: winded, and open
                        stance(DAZED);
                        world.spawnParticles(ParticleTypes.CRIT, getX(), getEyeY() + 0.4, getZ(), 12, 0.4, 0.2, 0.4, 0.1);
                        sound("chief_dazed", SoundEvents.ENTITY_RAVAGER_STUNNED, 1f);
                    }
                    cooldown = 60;
                }
            }
            case DAZED -> {
                getNavigation().stop();
                if (move >= DAZE) {
                    stance(NONE);
                }
            }
            case ROAR -> {
                getNavigation().stop();
                if (move == 20) {   // the whole camp takes heart, and two more come running
                    for (RaiderEntity r : world.getEntitiesByClass(RaiderEntity.class, getBoundingBox().expand(18), LivingEntity::isAlive)) {
                        r.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 240, 0));
                        r.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 240, 0));
                    }
                    for (int i = 0; i < 2; i++) {
                        RaiderEntity g = LivingWorld.GRUNT.create(world);
                        if (g != null) {
                            g.refreshPositionAndAngles(getX() + random.nextInt(9) - 4, getY(), getZ() + random.nextInt(9) - 4, random.nextFloat() * 360, 0);
                            g.initialize(world, world.getLocalDifficulty(getBlockPos()), SpawnReason.EVENT, null);
                            g.camp = camp;
                            world.spawnEntity(g);
                        }
                    }
                    world.spawnParticles(ParticleTypes.ANGRY_VILLAGER, getX(), getBodyY(1.0), getZ(), 30, 4, 1, 4, 0);
                }
                if (move >= 40) {
                    stance(NONE);
                    cooldown = 30;
                }
            }
            default -> {
                if (!frenzied && getHealth() < getMaxHealth() * 0.5f) {
                    frenzied = true;
                    stance(ROAR);
                    voice("frenzy");
                    sound("chief_roar", SoundEvents.ENTITY_RAVAGER_ROAR, 0.6f);
                    return;
                }
                if (target == null || !target.isAlive() || --cooldown > 0) {
                    return;
                }
                double d = squaredDistanceTo(target);
                if (d < 20) {
                    stance(CLEAVE);
                    sound("chief_windup", SoundEvents.ENTITY_RAVAGER_ATTACK, 0.7f);
                } else if (d > 36 && d < 225 && canSee(target)) {
                    Vec3d to = target.getPos().subtract(getPos()).multiply(1, 0, 1);
                    dash = to.normalize();
                    stance(CHARGE_WIND);
                }
            }
        }
    }

    /** For the tests: sets it to one of its moves, aimed where it faces. */
    public void begin(int pose) {
        dash = Vec3d.fromPolar(0, bodyYaw);
        stance(pose);
    }

    @Override
    public void onStartedTrackingBy(ServerPlayerEntity player) {
        super.onStartedTrackingBy(player);
        if (kind() == Kind.CHIEF) {
            if (bar == null) {
                bar = new ServerBossBar(getDisplayName(), BossBar.Color.RED, BossBar.Style.PROGRESS);
            }
            bar.addPlayer(player);
        }
    }

    @Override
    public void onStoppedTrackingBy(ServerPlayerEntity player) {
        super.onStoppedTrackingBy(player);
        if (bar != null) {
            bar.removePlayer(player);
        }
    }

    @Override
    public void onDeath(DamageSource source) {
        super.onDeath(source);
        if (lord && getWorld() instanceof ServerWorld world) {
            Legends.fell(world, this, source.getAttacker() instanceof ServerPlayerEntity p ? p : getPrimeAdversary() instanceof ServerPlayerEntity p ? p : null);
        } else if (kind() == Kind.CHIEF && getWorld() instanceof ServerWorld world) {
            voice("death");
            if (camp != Long.MIN_VALUE) {
                ServerPlayerEntity by = source.getAttacker() instanceof ServerPlayerEntity p ? p : getPrimeAdversary() instanceof ServerPlayerEntity p ? p : null;
                WorldState.of(world.getServer()).chiefSlain(world.getServer(), BlockPos.fromLong(camp), by);
            }
        }
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return camp == Long.MIN_VALUE && kind() != Kind.CHIEF;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return routed() ? null : Sounds.effect("orc_grunt") != null ? Sounds.effect("orc_grunt") : SoundEvents.ENTITY_PIGLIN_BRUTE_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_PIGLIN_BRUTE_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_PIGLIN_BRUTE_DEATH;
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        if (camp != Long.MIN_VALUE) {
            nbt.putLong("Camp", camp);
        }
        nbt.putBoolean("Frenzied", frenzied);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        camp = nbt.contains("Camp") ? nbt.getLong("Camp") : Long.MIN_VALUE;
        frenzied = nbt.getBoolean("Frenzied");
    }
}
