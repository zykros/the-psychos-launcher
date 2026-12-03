package zavi.psychonether;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityData;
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
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * An Abyss Ooze: a hunched figure of dark running sludge that stands out
 * of its own puddle and slides about the Nether. There are three kinds.
 * A Darting Ooze is small and quick: it lunges, and it sinks into its
 * puddle to come up beside its prey. An Abyss Ooze is the ordinary one:
 * it spits clinging sludge from a distance, and can sink too. A Hulking
 * Ooze is huge and slow: it spits, it hauls its arms up and slams the
 * ground, and when it is killed it falls apart into two Darting Oozes.
 *
 * Everything is shown before it lands, and none of it touches a block.
 */
public class OozeEntity extends HostileEntity {
    public enum Kind {
        DARTING(0.6, 24, 5, 0.40, 2, 8_000),
        COMMON(1.0, 50, 8, 0.25, 6, 20_000),
        HULKING(1.7, 140, 14, 0.17, 12, 60_000);

        public final double size, health, damage, speed, armour, ep;

        Kind(double size, double health, double damage, double speed, double armour, double ep) {
            this.size = size;
            this.health = health;
            this.damage = damage;
            this.speed = speed;
            this.armour = armour;
            this.ep = ep;
        }
    }

    public enum Act { NONE, LUNGE, SINK, SPIT, SLAM }

    private static final TrackedData<Integer> KIND = DataTracker.registerData(OozeEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> ACT = DataTracker.registerData(OozeEntity.class, TrackedDataHandlerRegistry.INTEGER);

    /** A glob of sludge in the air. */
    private static final class Glob {
        Vec3d at, way;
        int life;
    }

    private Act act = Act.NONE;
    private int actTicks, wait = 40, alone;
    private double grownHealth = 1, power = 1;
    private Vec3d aim;
    private boolean hit;
    private final List<Glob> globs = new ArrayList<>();
    /** In the player's game only: what is being drawn, and for how many ticks it has been. */
    public Act shown = Act.NONE;
    public int shownFor = 100;

    public OozeEntity(EntityType<? extends OozeEntity> type, World world) {
        super(type, world);
        experiencePoints = 8;
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return HostileEntity.createHostileAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 50).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 8)
                .add(EntityAttributes.GENERIC_ARMOR, 6).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.25).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 32);
    }

    public static boolean canSpawn(EntityType<OozeEntity> type, ServerWorldAccess world, SpawnReason reason, BlockPos pos, net.minecraft.util.math.random.Random random) {
        return world.getDifficulty() != Difficulty.PEACEFUL && canMobSpawn(type, world, reason, pos, random);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(KIND, Kind.COMMON.ordinal());
        builder.add(ACT, 0);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1.0, false));
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 10f));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this, OozeEntity.class, DemonEntity.class));
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    /** Most are small and quick, many ordinary, a few huge. */
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        int roll = random.nextInt(20);
        setKind(roll < 9 ? Kind.DARTING : roll < 17 ? Kind.COMMON : Kind.HULKING);
        return super.initialize(world, difficulty, reason, data);
    }

    public Kind kind() {
        int i = dataTracker.get(KIND);
        return i >= 0 && i < Kind.values().length ? Kind.values()[i] : Kind.COMMON;
    }

    /** Makes it one of the three kinds: its size and its numbers. */
    public void setKind(Kind kind) {
        dataTracker.set(KIND, kind.ordinal());
        getAttributeInstance(EntityAttributes.GENERIC_SCALE).setBaseValue(kind.size);
        getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(kind.health);
        getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE).setBaseValue(kind.damage);
        getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED).setBaseValue(kind.speed);
        getAttributeInstance(EntityAttributes.GENERIC_ARMOR).setBaseValue(kind.armour);
        getAttributeInstance(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE).setBaseValue(kind == Kind.HULKING ? 0.8 : 0);
        calculateDimensions();
        setHealth(getMaxHealth());
        experiencePoints = kind == Kind.HULKING ? 25 : kind == Kind.COMMON ? 10 : 5;
    }

    @Override
    protected Text getDefaultName() {
        return Text.translatable("entity.psycho_nether.abyss_ooze." + kind().name().toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("Kind", kind().ordinal());
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("Kind")) {
            dataTracker.set(KIND, nbt.getInt("Kind"));   // its numbers were saved with it
        }
    }

    public Act act() {
        return act;
    }

    public double grownHealth() {
        return grownHealth;
    }

    public Act shownAct() {
        int i = dataTracker.get(ACT);
        return i >= 0 && i < Act.values().length ? Act.values()[i] : Act.NONE;
    }

    @Override
    public void tick() {
        super.tick();
        if (!getWorld().isClient) {
            return;
        }
        Act now = shownAct();
        if (now != shown) {
            shown = now;
            shownFor = 0;
        } else {
            shownFor++;
        }
        if (random.nextInt(6) == 0) {   // it drips
            double r = getWidth() * 0.5;
            getWorld().addParticle(ParticleTypes.SQUID_INK, getX() + (random.nextDouble() - 0.5) * r * 2, getY() + getHeight() * (0.3 + random.nextDouble() * 0.5),
                    getZ() + (random.nextDouble() - 0.5) * r * 2, 0, -0.04, 0);
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return Sounds.effect("ooze_gurgle");
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_SLIME_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_SLIME_DEATH;
    }

    @Override
    public float getSoundPitch() {
        return (float) (1.25 - kind().size * 0.35) + (random.nextFloat() - 0.5f) * 0.15f;
    }

    @Override
    public boolean canTarget(LivingEntity target) {
        return !Bolts.spared(target) && super.canTarget(target);
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource damageSource) {
        return false;
    }

    /** Its touch clings. */
    @Override
    public boolean tryAttack(Entity target) {
        if (act == Act.SINK) {
            return false;
        }
        boolean struck = target.damage(getDamageSources().mobAttack(this), (float) (getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * power));
        if (struck && target instanceof LivingEntity victim) {
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, kind() == Kind.HULKING ? 1 : 0), this);
        }
        return struck;
    }

    /** A Hulking Ooze falls apart into two small ones. */
    @Override
    public void onDeath(DamageSource source) {
        super.onDeath(source);
        if (kind() == Kind.HULKING && getWorld() instanceof ServerWorld world && !source.isOf(net.minecraft.entity.damage.DamageTypes.GENERIC_KILL)) {
            for (int i = -1; i <= 1; i += 2) {
                OozeEntity small = PsychoNether.OOZE.create(world);
                if (small == null) {
                    continue;
                }
                small.refreshPositionAndAngles(getX() + i * 0.8, getY() + 0.2, getZ(), getYaw(), 0);
                small.setKind(Kind.DARTING);
                small.setVelocity(i * 0.3, 0.35, (random.nextDouble() - 0.5) * 0.4);
                world.spawnEntity(small);
            }
            world.spawnParticles(ParticleTypes.SQUID_INK, getX(), getY() + 1.5, getZ(), 40, 1, 1, 1, 0.05);
        }
    }

    public void tickForTest() {
        age++;
        mobTick();
    }

    /** Begins a move. Public for the tests and the picture run. */
    public void begin(Act next) {
        act = next;
        actTicks = 0;
        hit = false;
        aim = null;
        dataTracker.set(ACT, next.ordinal());
        if (next == Act.NONE) {
            wait = switch (kind()) {
                case DARTING -> 35 + random.nextInt(30);
                case COMMON -> 60 + random.nextInt(40);
                case HULKING -> 70 + random.nextInt(50);
            };
        } else {
            getNavigation().stop();
            LivingEntity target = getTarget();
            if (target != null) {
                lookAtEntity(target, 180f, 90f);
            }
        }
    }

    private void play(SoundEvent sound, float volume) {
        if (sound != null) {
            getWorld().playSound(null, getX(), getY(), getZ(), sound, SoundCategory.HOSTILE, volume, getSoundPitch());
        }
    }

    private List<LivingEntity> victims(ServerWorld world, Box box) {
        return world.getEntitiesByClass(LivingEntity.class, box, e -> e.isAlive() && e != this && !Bolts.spared(e) && !e.isSpectator());
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world)) {
            return;
        }
        if (age % 20 == 0) {
            everySecond(world);
        }
        fly(world);
        LivingEntity target = getTarget();
        if (act == Act.NONE) {
            if (target == null || !target.isAlive() || --wait > 0) {
                return;
            }
            double far = distanceTo(target);
            Kind kind = kind();
            boolean sees = getVisibilityCache().canSee(target);
            if (kind == Kind.DARTING) {
                if (far > 3 && far < 9 && sees && isOnGround()) {
                    begin(Act.LUNGE);
                } else if (far >= 6 && far < 24) {
                    begin(Act.SINK);
                } else {
                    wait = 10;
                }
            } else if (kind == Kind.COMMON) {
                if (far > 4 && far < 18 && sees) {
                    begin(Act.SPIT);
                } else if (far >= 10 && far < 24 && random.nextInt(3) == 0) {
                    begin(Act.SINK);
                } else {
                    wait = 10;
                }
            } else {
                if (far < 6) {
                    begin(Act.SLAM);
                } else if (far < 22 && sees) {
                    begin(Act.SPIT);
                } else {
                    wait = 10;
                }
            }
            return;
        }
        int t = ++actTicks;
        getNavigation().stop();
        switch (act) {
            case LUNGE -> {   // gathers for under half a second, then throws itself where its prey stood
                if (t < 8 && target != null) {
                    lookAtEntity(target, 30f, 30f);
                    aim = target.getPos();
                }
                if (t == 8 && aim != null) {
                    Vec3d to = aim.subtract(getPos());
                    double flat = Math.max(0.5, Math.sqrt(to.x * to.x + to.z * to.z));
                    double go = Math.min(1.5, 0.35 + flat * 0.14);
                    setVelocity(to.x / flat * go, 0.42, to.z / flat * go);
                    velocityDirty = true;
                    play(SoundEvents.ENTITY_SLIME_JUMP, 1f);
                }
                if (t > 8 && !hit) {
                    for (LivingEntity e : victims(world, getBoundingBox().expand(0.35))) {
                        hit = e.damage(getDamageSources().mobAttack(this), (float) (getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * 1.3 * power)) || hit;
                        e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 0), this);
                    }
                }
                if (t >= 26 || t > 12 && isOnGround()) {
                    begin(Act.NONE);
                }
            }
            case SINK -> {    // melts away, and a dark ring shows where it will come up before it does
                if (t == 6 && target != null) {
                    Vec3d back = target.getRotationVec(1f).multiply(-1, 0, -1);
                    back = back.lengthSquared() < 1.0e-4 ? new Vec3d(1, 0, 0) : back.normalize();
                    aim = stand(world, target.getPos().add(back.multiply(2.5)), target.getPos());
                }
                if (aim != null && t >= 6 && t < 16) {
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4 + t * 0.3;
                        world.spawnParticles(ParticleTypes.SQUID_INK, aim.x + Math.cos(a) * 0.9, aim.y + 0.1, aim.z + Math.sin(a) * 0.9, 1, 0, 0, 0, 0);
                    }
                }
                if (t == 16) {
                    if (aim != null) {
                        requestTeleport(aim.x, aim.y, aim.z);
                        play(SoundEvents.ENTITY_SLIME_SQUISH, 1.2f);
                    }
                }
                if (t >= 26) {
                    begin(Act.NONE);
                    wait = Math.min(wait, 15);
                }
            }
            case SPIT -> {    // rears back for half a second first
                if (t < 12 && target != null) {
                    lookAtEntity(target, 30f, 30f);
                }
                if (t == 12) {
                    Vec3d from = getPos().add(0, getHeight() * 0.75, 0);
                    Vec3d to = target != null ? target.getPos().add(0, target.getHeight() * 0.5, 0) : from.add(getRotationVec(1f).multiply(8));
                    int count = kind() == Kind.HULKING ? 3 : 1;
                    for (int i = 0; i < count; i++) {
                        Glob g = new Glob();
                        g.at = from;
                        Vec3d way = to.subtract(from).normalize();
                        double turn = (i - (count - 1) / 2.0) * 0.22;
                        g.way = new Vec3d(way.x * Math.cos(turn) - way.z * Math.sin(turn), way.y, way.x * Math.sin(turn) + way.z * Math.cos(turn)).multiply(0.65);
                        g.life = 40;
                        globs.add(g);
                    }
                    play(Sounds.effect("ooze_spit"), 1.5f);
                }
                if (t >= 22) {
                    begin(Act.NONE);
                }
            }
            case SLAM -> {    // a full second with its arms up and a ring on the ground, then down
                double reach = 5.5;
                if (t < 22 && t % 3 == 0) {
                    for (int i = 0; i < 36; i++) {
                        double a = i * Math.PI / 18;
                        world.spawnParticles(ParticleTypes.SQUID_INK, getX() + Math.cos(a) * reach, getY() + 0.15, getZ() + Math.sin(a) * reach, 1, 0, 0, 0, 0);
                    }
                }
                if (t == 22) {
                    play(Sounds.effect("ooze_slam"), 2.5f);
                    world.spawnParticles(ParticleTypes.SQUID_INK, getX(), getY() + 0.3, getZ(), 120, reach * 0.5, 0.2, reach * 0.5, 0.12);
                    world.spawnParticles(ParticleTypes.ITEM_SLIME, getX(), getY() + 0.3, getZ(), 60, reach * 0.5, 0.3, reach * 0.5, 0.1);
                    for (LivingEntity e : victims(world, getBoundingBox().expand(reach, 1, reach))) {
                        if (e.squaredDistanceTo(this) <= reach * reach && e.isOnGround()
                                && e.damage(getDamageSources().mobAttack(this), (float) (getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * 1.4 * power))) {
                            e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 100, 2), this);
                            e.setVelocity(e.getVelocity().x, 0.6, e.getVelocity().z);
                            e.velocityModified = true;
                        }
                    }
                }
                if (t >= 36) {
                    begin(Act.NONE);
                }
            }
            default -> begin(Act.NONE);
        }
    }

    /** A place to come up: the spot wanted if it has floor and room, else beside the prey itself. */
    private Vec3d stand(ServerWorld world, Vec3d wanted, Vec3d fallback) {
        BlockPos pos = BlockPos.ofFloored(wanted);
        for (int dy = 1; dy >= -2; dy--) {
            BlockPos p = pos.up(dy);
            if (world.getBlockState(p.down()).isSolidBlock(world, p.down()) && world.isAir(p) && world.isAir(p.up())
                    && (kind().size <= 1 || world.isAir(p.up(2)))) {
                return new Vec3d(wanted.x, p.getY(), wanted.z);
            }
        }
        return fallback;
    }

    /** Moves the sludge that is in the air. */
    private void fly(ServerWorld world) {
        for (Iterator<Glob> it = globs.iterator(); it.hasNext(); ) {
            Glob g = it.next();
            g.at = g.at.add(g.way);
            world.spawnParticles(ParticleTypes.SQUID_INK, g.at.x, g.at.y, g.at.z, 3, 0.12, 0.12, 0.12, 0.005);
            world.spawnParticles(ParticleTypes.ITEM_SLIME, g.at.x, g.at.y, g.at.z, 1, 0.1, 0.1, 0.1, 0);
            boolean done = --g.life <= 0 || !world.getBlockState(BlockPos.ofFloored(g.at)).getCollisionShape(world, BlockPos.ofFloored(g.at)).isEmpty();
            for (LivingEntity e : victims(world, Box.of(g.at, 0.9, 0.9, 0.9))) {
                if (e.damage(getDamageSources().indirectMagic(this, this), (float) ((4 + kind().damage * 0.5) * power))) {
                    e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 80, 1), this);
                }
                done = true;
                break;
            }
            if (done) {
                world.spawnParticles(ParticleTypes.SQUID_INK, g.at.x, g.at.y, g.at.z, 12, 0.3, 0.3, 0.3, 0.04);
                it.remove();
            }
        }
    }

    private void everySecond(ServerWorld world) {
        Settings s = PsychoNether.settings();
        if (!s.growWithPower) {
            return;
        }
        double strongest = 0;
        boolean anyone = false;
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && p.squaredDistanceTo(this) < 48 * 48) {
                anyone = true;
                strongest = Math.max(strongest, Tensura.ep(p));
            }
        }
        see(anyone, Settings.factors(strongest, kind().ep, s.healthPerDoubling, s.damagePerDoubling, s.most));
    }

    /** One second of growing with the players near (as the demons do). Public for the tests. */
    public boolean see(boolean anyone, Settings.Factors want) {
        if (!anyone) {
            if (++alone == 30) {
                grownHealth = 1;
                power = 1;
            }
            return false;
        }
        alone = 0;
        if (want.health() >= grownHealth + 0.05 || want.damage() >= power + 0.05) {
            grownHealth = Math.max(want.health(), grownHealth);
            power = Math.max(want.damage(), power);
            return true;
        }
        return false;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        return super.damage(source, source.isIn(net.minecraft.registry.tag.DamageTypeTags.BYPASSES_INVULNERABILITY) ? amount : (float) (amount / grownHealth));
    }
}
