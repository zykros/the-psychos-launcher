package zavi.psychonether;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

/**
 * The Hellfang: a great horned wolf of the Nether, white-maned, that
 * hunts in packs. It pounces from a crouch, steps through shadow to come
 * out behind its prey, calls lightning down from its horn onto where its
 * prey stands, and howls its pack into a frenzy. Every one of those has
 * its warning first.
 */
public class HellfangEntity extends HostileEntity {
    public enum Act { NONE, CROUCH, LEAP, HOWL, STEP, HORN }

    private static final TrackedData<Integer> ACT = DataTracker.registerData(HellfangEntity.class, TrackedDataHandlerRegistry.INTEGER);

    private Act act = Act.NONE;
    private int actTicks, wait = 40, howlWait;
    private Vec3d mark;
    private boolean bitten;
    /** In the player's game only: what is being drawn, and for how many ticks it has been. */
    public Act shown = Act.NONE;
    public int shownFor = 100;

    public HellfangEntity(EntityType<? extends HellfangEntity> type, World world) {
        super(type, world);
        experiencePoints = 20;
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return HostileEntity.createHostileAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 60).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 9)
                .add(EntityAttributes.GENERIC_ARMOR, 6).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.36).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 40)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.3);
    }

    public static boolean canSpawn(EntityType<HellfangEntity> type, ServerWorldAccess world, SpawnReason reason, BlockPos pos, net.minecraft.util.math.random.Random random) {
        return world.getDifficulty() != Difficulty.PEACEFUL && canMobSpawn(type, world, reason, pos, random);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(ACT, 0);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1.25, false));
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 12f));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this, HellfangEntity.class, DemonEntity.class));
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    public Act act() {
        return act;
    }

    @Override
    public void tick() {
        super.tick();
        if (getWorld().isClient) {
            Act now = shownAct();
            if (now != shown) {
                shown = now;
                shownFor = 0;
            } else {
                shownFor++;
            }
        }
    }

    /** What the player's game should draw it doing. */
    public Act shownAct() {
        int i = dataTracker.get(ACT);
        return i >= 0 && i < Act.values().length ? Act.values()[i] : Act.NONE;
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource damageSource) {
        return false;   // it leaps
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return Sounds.effect("hellfang_growl");
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_WOLF_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_WOLF_DEATH;
    }

    @Override
    public float getSoundPitch() {
        return 0.65f;
    }

    @Override
    public boolean canTarget(LivingEntity target) {
        return !Bolts.spared(target) && super.canTarget(target);
    }

    /** Its bite hamstrings: whoever is bitten is slowed for two seconds. */
    @Override
    public boolean tryAttack(Entity target) {
        boolean hit = super.tryAttack(target);
        if (hit && target instanceof LivingEntity victim) {
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 1), this);
        }
        return hit;
    }

    /** One tick of its mind, for the tests. */
    public void tickForTest() {
        age++;
        mobTick();
    }

    /** Begins a move. Public for the tests and the picture run. */
    public void begin(Act next) {
        act = next;
        actTicks = 0;
        bitten = false;
        dataTracker.set(ACT, next.ordinal());
        LivingEntity target = getTarget();
        switch (next) {
            case HOWL -> play(Sounds.effect("hellfang_howl"), 3f, 1f);
            case STEP -> getWorld().playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.HOSTILE, 1.2f, 0.6f);
            case HORN -> mark = null;
            case NONE -> wait = 50 + random.nextInt(50);
            default -> { }
        }
        if (next != Act.NONE && next != Act.LEAP) {
            getNavigation().stop();
        }
        if (target != null && next != Act.NONE) {
            lookAtEntity(target, 90f, 90f);
        }
    }

    private void play(SoundEvent sound, float volume, float pitch) {
        if (sound != null) {
            getWorld().playSound(null, getX(), getY(), getZ(), sound, SoundCategory.HOSTILE, volume, pitch);
        }
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world)) {
            return;
        }
        LivingEntity target = getTarget();
        if (howlWait > 0) {
            howlWait--;
        }
        if (act == Act.NONE) {
            if (target == null || !target.isAlive() || --wait > 0) {
                return;
            }
            double far = distanceTo(target);
            boolean sees = getVisibilityCache().canSee(target);
            if (howlWait == 0 && far < 24 && !world.getEntitiesByClass(HellfangEntity.class, getBoundingBox().expand(24), w -> w != this && w.isAlive()).isEmpty()) {
                begin(Act.HOWL);
            } else if (far >= 5 && far <= 14 && sees) {
                begin(random.nextInt(3) == 0 && far > 7 ? Act.STEP : Act.CROUCH);
            } else if (far > 8 && far <= 22 && sees) {
                begin(Act.HORN);
            } else {
                wait = 10;
            }
            return;
        }
        actTicks++;
        if (target == null || !target.isAlive()) {
            begin(Act.NONE);
            return;
        }
        switch (act) {
            case CROUCH -> {   // down on its forelegs: the warning before a pounce
                getNavigation().stop();
                lookAtEntity(target, 30f, 30f);
                if (actTicks >= 14) {
                    Vec3d way = target.getPos().subtract(getPos());
                    double flat = Math.max(0.1, Math.sqrt(way.x * way.x + way.z * way.z));
                    double speed = Math.min(1.7, 0.45 + flat * 0.11);
                    setVelocity(way.x / flat * speed, 0.42 + Math.max(0, way.y) * 0.08, way.z / flat * speed);
                    velocityDirty = true;
                    play(Sounds.effect("hellfang_growl"), 2f, 1.2f);
                    begin(Act.LEAP);
                }
            }
            case LEAP -> {
                if (!bitten) {
                    for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(0.7), e -> e.isAlive() && e != this && !Bolts.spared(e))) {
                        if (e.damage(getDamageSources().mobAttack(this), (float) (getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * 1.5))) {
                            e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 2), this);
                            e.takeKnockback(0.8, getX() - e.getX(), getZ() - e.getZ());
                            e.velocityModified = true;
                            bitten = true;
                        }
                    }
                }
                if ((actTicks > 5 && isOnGround()) || actTicks > 30) {
                    begin(Act.NONE);
                }
            }
            case HOWL -> {   // the pack is set on its prey, faster and stronger for ten seconds
                getNavigation().stop();
                if (actTicks == 15) {
                    for (HellfangEntity w : world.getEntitiesByClass(HellfangEntity.class, getBoundingBox().expand(24), HellfangEntity::isAlive)) {
                        w.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 200, 0));
                        w.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 200, 0));
                        w.howlWait = 600;
                        if (w.getTarget() == null) {
                            w.setTarget(target);
                        }
                    }
                }
                if (actTicks >= 34) {
                    begin(Act.NONE);
                }
            }
            case STEP -> {   // into shadow, and out behind its prey
                getNavigation().stop();
                world.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.8, getZ(), 4, 0.5, 0.5, 0.5, 0.01);
                if (actTicks == 10) {
                    Vec3d back = target.getRotationVec(1f).multiply(-1, 0, -1);
                    back = back.lengthSquared() < 0.01 ? new Vec3d(1, 0, 0) : back.normalize().multiply(2.6);
                    Vec3d to = target.getPos().add(back), was = getPos();
                    setPosition(to.x, to.y, to.z);
                    if (!world.isSpaceEmpty(this)) {
                        setPosition(was);
                    } else {
                        world.spawnParticles(ParticleTypes.LARGE_SMOKE, to.x, to.y + 0.8, to.z, 20, 0.5, 0.5, 0.5, 0.02);
                        world.spawnParticles(Bolts.DARK, to.x, to.y + 0.8, to.z, 20, 0.5, 0.5, 0.5, 0);
                    }
                    lookAtEntity(target, 180f, 90f);
                }
                if (actTicks == 18 && distanceTo(target) < 3.6) {
                    tryAttack(target);
                }
                if (actTicks >= 22) {
                    begin(Act.NONE);
                }
            }
            case HORN -> {   // its horn crackles; lightning falls where its prey stood half a second before
                getNavigation().stop();
                lookAtEntity(target, 30f, 30f);
                world.spawnParticles(Bolts.BLUE_THIN, getX() + getRotationVec(1f).x * 1.4, getY() + 2.3, getZ() + getRotationVec(1f).z * 1.4, 3, 0.15, 0.2, 0.15, 0);
                if (actTicks == 12) {
                    mark = target.getPos();
                }
                if (mark != null && actTicks < 24 && actTicks % 2 == 0) {
                    for (int i = 0; i < 10; i++) {
                        double a = i * Math.PI / 5 + actTicks * 0.2;
                        world.spawnParticles(Bolts.BLUE_THIN, mark.x + Math.cos(a) * 1.8, mark.y + 0.15, mark.z + Math.sin(a) * 1.8, 1, 0, 0, 0, 0);
                    }
                }
                if (mark != null && actTicks == 24) {
                    for (double h = 0; h < 12; h += 0.4) {
                        world.spawnParticles(Bolts.BLUE, mark.x + (random.nextDouble() - 0.5) * 0.5, mark.y + h, mark.z + (random.nextDouble() - 0.5) * 0.5, 1, 0, 0, 0, 0);
                    }
                    world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, mark.x, mark.y + 0.6, mark.z, 30, 0.8, 0.6, 0.8, 0.2);
                    world.playSound(null, mark.x, mark.y, mark.z, SoundEvents.ITEM_TRIDENT_THUNDER.value(), SoundCategory.HOSTILE, 1.5f, 1.7f);
                    for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, Box.of(mark.add(0, 1, 0), 3.6, 4, 3.6), e -> e.isAlive() && e != this && !Bolts.spared(e))) {
                        e.damage(getDamageSources().indirectMagic(this, this), 10f);
                    }
                }
                if (actTicks >= 30) {
                    begin(Act.NONE);
                }
            }
            default -> { }
        }
    }
}
