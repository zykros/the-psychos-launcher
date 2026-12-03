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
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * The Inferno Tyrant: a lord of flame seven blocks tall, horned and
 * masked, with a mane of living fire. It walks its prey down and strikes
 * with burning fists, and between blows it calls pillars of flame up
 * under its prey, sends a wall of fire along the ground, rains burning
 * stones, charges in a line of fire, and bursts in a ring of flame that
 * must be jumped. Every one of those shows where it will fall first. At
 * half its health it flies into a rage and does all of it faster.
 *
 * Its fire is light and heat only: it sets no block alight. It grows with
 * the strongest player near, as the demons do.
 */
public class TyrantEntity extends HostileEntity {
    public enum Act { NONE, PUNCH, PILLAR, WAVE, METEOR, NOVA, DASH, RAGE }

    public static final double EP = 1_500_000;
    private static final TrackedData<Integer> ACT = DataTracker.registerData(TyrantEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> ENRAGED = DataTracker.registerData(TyrantEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    /** A burning stone on its way down. */
    private static final class Fall {
        Vec3d at;
        int lands;
    }

    private final ServerBossBar bar = new ServerBossBar(getDisplayName(), BossBar.Color.RED, BossBar.Style.NOTCHED_6);
    private Act act = Act.NONE;
    private int actTicks, wait = 60, alone;
    private boolean greeted, rooted;
    private double grownHealth = 1, power = 1;
    private Vec3d aim, from;
    private final Vec3d[] marks = new Vec3d[3];
    private final List<Fall> falling = new ArrayList<>();
    private final Set<Integer> struck = new HashSet<>();
    /** In the player's game only: what is being drawn, and for how many ticks it has been. */
    public Act shown = Act.NONE;
    public int shownFor = 100;

    public TyrantEntity(EntityType<? extends TyrantEntity> type, World world) {
        super(type, world);
        experiencePoints = 250;
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return HostileEntity.createHostileAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 600).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 18)
                .add(EntityAttributes.GENERIC_ARMOR, 12).add(EntityAttributes.GENERIC_ARMOR_TOUGHNESS, 6).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 1.0).add(EntityAttributes.GENERIC_STEP_HEIGHT, 1.6);
    }

    public static boolean canSpawn(EntityType<TyrantEntity> type, ServerWorldAccess world, SpawnReason reason, BlockPos pos, net.minecraft.util.math.random.Random random) {
        // Seldom, and only where there is room for it to stand.
        return world.getDifficulty() != Difficulty.PEACEFUL && random.nextInt(4) == 0 && canMobSpawn(type, world, reason, pos, random)
                && world.isAir(pos.up(3)) && world.isAir(pos.up(6));
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(ACT, 0);
        builder.add(ENRAGED, false);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1.0, true));
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.7));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 24f));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this, DemonEntity.class, TyrantEntity.class));
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    /** One that was put somewhere on purpose (an egg, a command) stays; one the Nether threw up may wander off. */
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        rooted = reason != SpawnReason.NATURAL;
        if (rooted) {
            setPersistent();
        }
        return super.initialize(world, difficulty, reason, data);
    }

    @Override
    public boolean cannotDespawn() {
        return rooted || super.cannotDespawn();
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putBoolean("Rooted", rooted);
        nbt.putBoolean("Enraged", enraged());
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        rooted = nbt.getBoolean("Rooted");
        dataTracker.set(ENRAGED, nbt.getBoolean("Enraged"));
    }

    public Act act() {
        return act;
    }

    public boolean enraged() {
        return dataTracker.get(ENRAGED);
    }

    public double grownHealth() {
        return grownHealth;
    }

    /** What the player's game should draw it doing. */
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
        // Its mane burns: sparks rise from behind its head, more of them when it is in a rage.
        for (int i = enraged() ? 3 : 1; i > 0; i--) {
            double a = Math.toRadians(bodyYaw) + Math.PI / 2, back = 0.6 + random.nextDouble() * 0.8, side = (random.nextDouble() - 0.5) * 2.6;
            getWorld().addParticle(random.nextInt(4) == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME,
                    getX() - Math.cos(a) * back + Math.sin(a) * side, getY() + getHeight() * (0.82 + random.nextDouble() * 0.3), getZ() - Math.sin(a) * back - Math.cos(a) * side,
                    0, 0.04 + random.nextDouble() * 0.05, 0);
        }
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource damageSource) {
        return false;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.ENTITY_BLAZE_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_RAVAGER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return Sounds.person("inferno_tyrant", "death");
    }

    @Override
    protected float getSoundVolume() {
        return 3f;
    }

    @Override
    public float getSoundPitch() {
        return 0.7f;
    }

    @Override
    public boolean canTarget(LivingEntity target) {
        return !Bolts.spared(target) && super.canTarget(target);
    }

    @Override
    public void onStartedTrackingBy(ServerPlayerEntity player) {
        super.onStartedTrackingBy(player);
        bar.addPlayer(player);
    }

    @Override
    public void onStoppedTrackingBy(ServerPlayerEntity player) {
        super.onStoppedTrackingBy(player);
        bar.removePlayer(player);
    }

    /** Its fists burn what they strike. */
    @Override
    public boolean tryAttack(Entity target) {
        if (act != Act.NONE && act != Act.PUNCH) {
            return false;   // its hands are busy
        }
        boolean hit = target.damage(getDamageSources().mobAttack(this), (float) (getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * power));
        if (hit) {
            target.setOnFireFor(5);
            if (target instanceof LivingEntity victim) {
                victim.takeKnockback(1.2, getX() - victim.getX(), getZ() - victim.getZ());
                victim.velocityModified = true;
            }
            if (getWorld() instanceof ServerWorld world) {
                world.spawnParticles(ParticleTypes.FLAME, target.getX(), target.getBodyY(0.5), target.getZ(), 24, 0.5, 0.6, 0.5, 0.08);
            }
        }
        if (act == Act.NONE) {
            show(Act.PUNCH);
        }
        return hit;
    }

    /** Sets what it is doing without starting anything: for a blow, and for the picture run. */
    public void show(Act next) {
        act = next;
        actTicks = 0;
        dataTracker.set(ACT, next.ordinal());
    }

    /** One tick of its mind, for the tests. */
    public void tickForTest() {
        age++;
        mobTick();
    }

    /** Begins a move. Public for the tests and the picture run. */
    public void begin(Act next) {
        show(next);
        struck.clear();
        aim = null;
        from = null;
        java.util.Arrays.fill(marks, null);
        LivingEntity target = getTarget();
        switch (next) {
            case NONE -> wait = enraged() ? 30 + random.nextInt(25) : 55 + random.nextInt(45);
            case PILLAR -> say("pillar");
            case NOVA -> say("nova");
            case WAVE, DASH -> play(SoundEvents.ENTITY_BLAZE_SHOOT, 3f, 0.5f);
            case METEOR -> play(SoundEvents.ENTITY_BLAZE_AMBIENT, 3f, 0.5f);
            case RAGE -> {
                dataTracker.set(ENRAGED, true);
                say("rage");
                play(Sounds.effect("tyrant_roar"), 6f, 1f);
            }
            default -> { }
        }
        if (next != Act.NONE && next != Act.PUNCH) {
            getNavigation().stop();
            if (target != null) {
                lookAtEntity(target, 180f, 90f);
            }
        }
    }

    private void play(SoundEvent sound, float volume, float pitch) {
        if (sound != null) {
            getWorld().playSound(null, getX(), getY(), getZ(), sound, SoundCategory.HOSTILE, volume, pitch);
        }
    }

    private void say(String moment) {
        play(Sounds.person("inferno_tyrant", moment), 5f, 1f);
    }

    private List<LivingEntity> victims(ServerWorld world, Box box) {
        return world.getEntitiesByClass(LivingEntity.class, box, e -> e.isAlive() && e != this && !Bolts.spared(e) && !e.isSpectator());
    }

    /** Burns one thing, once in a move. */
    private boolean burn(LivingEntity e, double amount, int seconds) {
        if (!struck.add(e.getId())) {
            return false;
        }
        if (e.damage(getDamageSources().indirectMagic(this, this), (float) (amount * power))) {
            e.setOnFireFor(seconds);
            return true;
        }
        return false;
    }

    private static void ring(ServerWorld world, Vec3d at, double radius, int points, double turn) {
        for (int i = 0; i < points; i++) {
            double a = i * Math.PI * 2 / points + turn;
            world.spawnParticles(ParticleTypes.FLAME, at.x + Math.cos(a) * radius, at.y + 0.15, at.z + Math.sin(a) * radius, 1, 0, 0, 0, 0);
        }
    }

    private Vec3d flat(Vec3d v) {
        Vec3d f = new Vec3d(v.x, 0, v.z);
        return f.lengthSquared() < 1.0e-4 ? getRotationVec(1f).multiply(1, 0, 1).normalize() : f.normalize();
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world)) {
            return;
        }
        bar.setPercent(getHealth() / getMaxHealth());
        if (age % 20 == 0) {
            everySecond(world);
        }
        stones(world);
        LivingEntity target = getTarget();
        if (target != null && target.isAlive() && !greeted) {
            greeted = true;
            say("arrive");
            play(Sounds.effect("tyrant_roar"), 6f, 1f);
        }
        if (act == Act.NONE) {
            if (target == null || !target.isAlive()) {
                greeted &= target != null || alone < 30;
                return;
            }
            if (!enraged() && getHealth() <= getMaxHealth() / 2) {
                begin(Act.RAGE);
                return;
            }
            if (--wait > 0) {
                return;
            }
            double far = distanceTo(target);
            if (far < 7) {
                begin(random.nextInt(3) == 0 ? Act.WAVE : Act.NOVA);
            } else if (far < 20) {
                begin(new Act[]{Act.WAVE, Act.PILLAR, Act.DASH, Act.METEOR}[random.nextInt(4)]);
            } else if (far < 40) {
                begin(random.nextBoolean() ? Act.PILLAR : Act.METEOR);
            } else {
                wait = 10;
            }
            return;
        }
        actTicks++;
        int t = actTicks;
        switch (act) {
            case PUNCH -> {
                if (t >= 12) {
                    show(Act.NONE);
                }
            }
            case RAGE -> {   // a roar that throws back whatever stands near, and hurts nothing
                getNavigation().stop();
                if (t % 4 == 0 && t < 30) {
                    ring(world, getPos(), 2 + t * 0.3, 40, t * 0.1);
                }
                if (t == 12) {
                    for (LivingEntity e : victims(world, getBoundingBox().expand(9, 2, 9))) {
                        Vec3d away = flat(e.getPos().subtract(getPos()));
                        e.setVelocity(away.x * 1.4, 0.5, away.z * 1.4);
                        e.velocityModified = true;
                    }
                }
                if (t >= 40) {
                    begin(Act.NONE);
                }
            }
            case PILLAR -> pillar(world, target, t);
            case WAVE -> wave(world, target, t);
            case METEOR -> meteor(world, target, t);
            case NOVA -> nova(world, t);
            case DASH -> dash(world, target, t);
            default -> { }
        }
    }

    /** Three pillars, one after another: each is marked where its prey stands, and rises seven tenths of a second later. */
    private void pillar(ServerWorld world, LivingEntity target, int t) {
        getNavigation().stop();
        for (int i = 0; i < 3; i++) {
            int marked = 6 + i * 8, rises = marked + 14;
            if (t == marked && target != null) {
                marks[i] = target.getPos();
            }
            Vec3d m = marks[i];
            if (m == null) {
                continue;
            }
            if (t >= marked && t < rises && t % 2 == 0) {
                ring(world, m, 2.2, 14, t * 0.3);
                world.spawnParticles(ParticleTypes.SMALL_FLAME, m.x, m.y + 0.2, m.z, 3, 0.8, 0.1, 0.8, 0.01);
            }
            if (t == rises) {
                for (double h = 0; h < 9; h += 0.5) {
                    world.spawnParticles(ParticleTypes.FLAME, m.x, m.y + h, m.z, 10, 0.8, 0.2, 0.8, 0.03);
                }
                world.spawnParticles(ParticleTypes.LAVA, m.x, m.y + 0.5, m.z, 14, 0.9, 0.3, 0.9, 0);
                world.playSound(null, m.x, m.y, m.z, Sounds.effect("tyrant_flame"), SoundCategory.HOSTILE, 3f, 0.9f + random.nextFloat() * 0.2f);
                struck.clear();
                for (LivingEntity e : victims(world, new Box(m.x - 2.2, m.y - 1, m.z - 2.2, m.x + 2.2, m.y + 9, m.z + 2.2))) {
                    if (burn(e, 14, 6)) {
                        e.setVelocity(e.getVelocity().x, 0.9, e.getVelocity().z);
                        e.velocityModified = true;
                    }
                }
                Bolts.ember(world, m, this, (float) (4 * power), 60);
            }
        }
        if (t >= 44) {
            begin(Act.NONE);
        }
    }

    /** A wall of fire five blocks wide that runs along the ground the way it was facing when it struck: step aside. */
    private void wave(ServerWorld world, LivingEntity target, int t) {
        getNavigation().stop();
        if (t < 12) {
            if (target != null) {
                lookAtEntity(target, 20f, 20f);
            }
            Vec3d way = flat(getRotationVec(1f));
            for (int i = 2; i < 20; i += 2) {   // the warning: a line of sparks where it will run
                world.spawnParticles(ParticleTypes.SMALL_FLAME, getX() + way.x * i, getY() + 0.2, getZ() + way.z * i, 1, 0.1, 0, 0.1, 0);
            }
            return;
        }
        if (t == 12) {
            aim = flat(target != null ? target.getPos().subtract(getPos()) : getRotationVec(1f));
            from = getPos();
            play(Sounds.effect("tyrant_flame"), 4f, 0.8f);
        }
        if (aim != null && t <= 34) {
            double far = 2 + (t - 12) * 0.95;
            Vec3d front = from.add(aim.multiply(far)), across = new Vec3d(-aim.z, 0, aim.x);
            for (double s = -2.5; s <= 2.5; s += 0.5) {
                Vec3d p = front.add(across.multiply(s));
                world.spawnParticles(ParticleTypes.FLAME, p.x, p.y + 0.3, p.z, 3, 0.15, 1.2, 0.15, 0.02);
            }
            for (LivingEntity e : victims(world, Box.of(front.add(0, 1.5, 0), 7, 4.5, 7))) {
                Vec3d rel = e.getPos().subtract(front);
                if (Math.abs(rel.dotProduct(aim)) < 1.2 && Math.abs(rel.dotProduct(across)) < 3.0 && burn(e, 12, 5)) {
                    e.takeKnockback(1.0, -aim.x, -aim.z);
                    e.velocityModified = true;
                }
            }
        }
        if (t >= 38) {
            begin(Act.NONE);
        }
    }

    /** Burning stones called down: each shows a ring where it will land almost a second before it does. */
    private void meteor(ServerWorld world, LivingEntity target, int t) {
        getNavigation().stop();
        world.spawnParticles(ParticleTypes.FLAME, getX(), getY() + getHeight() + 1.5, getZ(), 4, 0.8, 0.4, 0.8, 0.02);
        if (t >= 10 && t <= (enraged() ? 46 : 40) && t % 6 == 4 && target != null) {
            Fall f = new Fall();
            boolean first = t == 10;
            f.at = target.getPos().add(first ? 0 : (random.nextDouble() - 0.5) * 9, 0, first ? 0 : (random.nextDouble() - 0.5) * 9);
            f.lands = age + 18;
            falling.add(f);
        }
        if (t >= 58) {
            begin(Act.NONE);
        }
    }

    /** Moves the stones that are falling, whatever else it is doing. */
    private void stones(ServerWorld world) {
        for (Iterator<Fall> it = falling.iterator(); it.hasNext(); ) {
            Fall f = it.next();
            int left = f.lands - age;
            if (left > 0) {
                if (left % 2 == 0) {
                    ring(world, f.at, 2.5, 12, left * 0.3);
                }
                world.spawnParticles(ParticleTypes.FLAME, f.at.x, f.at.y + left * 0.8, f.at.z, 6, 0.3, 0.3, 0.3, 0.01);
                world.spawnParticles(ParticleTypes.LARGE_SMOKE, f.at.x, f.at.y + left * 0.8 + 0.6, f.at.z, 1, 0.2, 0.2, 0.2, 0);
                continue;
            }
            it.remove();
            world.spawnParticles(ParticleTypes.EXPLOSION, f.at.x, f.at.y + 0.5, f.at.z, 2, 0.5, 0.2, 0.5, 0);
            world.spawnParticles(ParticleTypes.FLAME, f.at.x, f.at.y + 0.4, f.at.z, 40, 1.2, 0.4, 1.2, 0.08);
            world.spawnParticles(ParticleTypes.LAVA, f.at.x, f.at.y + 0.4, f.at.z, 8, 1.0, 0.2, 1.0, 0);
            world.playSound(null, f.at.x, f.at.y, f.at.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.HOSTILE, 2f, 0.8f + random.nextFloat() * 0.3f);
            struck.clear();
            for (LivingEntity e : victims(world, Box.of(f.at.add(0, 1, 0), 5, 4, 5))) {
                if (e.getPos().subtract(f.at).horizontalLengthSquared() <= 2.5 * 2.5) {
                    burn(e, 12, 5);
                }
            }
            Bolts.ember(world, f.at, this, (float) (3 * power), 50);
        }
    }

    /** It gathers fire for more than a second, then bursts: a ring of flame runs out along the ground, and is jumped or outrun. */
    private void nova(ServerWorld world, int t) {
        getNavigation().stop();
        if (t < 26) {
            double r = 5 - t * 0.17;
            ring(world, getPos().add(0, 1 + t * 0.1, 0), r, 16, t * 0.4);   // fire drawn in towards it
            if (t % 4 == 0) {
                ring(world, getPos(), 13, 60, t * 0.05);                     // and how far the burst will reach
            }
            return;
        }
        if (t == 26) {
            from = getPos();
            play(Sounds.effect("tyrant_nova"), 6f, 1f);
            world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 2, getZ(), 1, 0, 0, 0, 0);
        }
        if (from != null && t <= 48) {
            double r = 1.5 + (t - 26) * 0.55;
            int points = (int) (r * 9);
            for (int i = 0; i < points; i++) {
                double a = i * Math.PI * 2 / points;
                world.spawnParticles(ParticleTypes.FLAME, from.x + Math.cos(a) * r, from.y + 0.3, from.z + Math.sin(a) * r, 1, 0.05, 0.35, 0.05, 0.01);
            }
            for (LivingEntity e : victims(world, new Box(from.x - r - 1, from.y - 1.5, from.z - r - 1, from.x + r + 1, from.y + 1.6, from.z + r + 1))) {
                double d = Math.sqrt(e.getPos().subtract(from).horizontalLengthSquared());
                if (Math.abs(d - r) < 1.0 && e.getY() - from.y < 0.7 && e.getY() - from.y > -1.5 && burn(e, 16, 6)) {
                    Vec3d away = flat(e.getPos().subtract(from));
                    e.setVelocity(away.x * 1.1, 0.45, away.z * 1.1);
                    e.velocityModified = true;
                }
            }
        }
        if (t >= 54) {
            begin(Act.NONE);
        }
    }

    /** A charge wreathed in fire along a line it shows first, leaving the ground burning behind it. */
    private void dash(ServerWorld world, LivingEntity target, int t) {
        getNavigation().stop();
        if (t < 14) {
            if (t < 10 && target != null) {
                lookAtEntity(target, 30f, 30f);
                aim = flat(target.getPos().subtract(getPos()));
            }
            if (aim != null && t % 2 == 0) {
                for (int i = 1; i <= 16; i++) {
                    world.spawnParticles(ParticleTypes.FLAME, getX() + aim.x * i, getY() + 0.2, getZ() + aim.z * i, 1, 0.5, 0, 0.5, 0);
                }
            }
            return;
        }
        if (aim == null) {
            begin(Act.NONE);
            return;
        }
        if (t == 14) {
            play(Sounds.effect("tyrant_flame"), 4f, 1.1f);
        }
        if (t <= 28) {
            move(net.minecraft.entity.MovementType.SELF, new Vec3d(aim.x * 1.15, 0, aim.z * 1.15));   // carried, not thrown: it stops dead at a wall
            setYaw((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            bodyYaw = headYaw = getYaw();
            world.spawnParticles(ParticleTypes.FLAME, getX(), getY() + 3, getZ(), 30, 1.2, 2.5, 1.2, 0.05);
            if (t % 2 == 0) {
                Bolts.ember(world, getPos(), this, (float) (3 * power), 60);
            }
            for (LivingEntity e : victims(world, getBoundingBox().expand(0.9, 0, 0.9))) {
                if (burn(e, 15, 5)) {
                    e.setVelocity(aim.x * 0.9, 0.7, aim.z * 0.9);
                    e.velocityModified = true;
                }
            }
        }
        if (t >= 40) {
            begin(Act.NONE);
        }
    }

    private void everySecond(ServerWorld world) {
        Settings s = PsychoNether.settings();
        double strongest = 0;
        boolean anyone = false;
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && p.squaredDistanceTo(this) < 64 * 64) {
                anyone = true;
                strongest = Math.max(strongest, Tensura.ep(p));
            }
        }
        if (s.growWithPower) {
            see(anyone, Settings.factors(strongest, EP, s.healthPerDoubling, s.damagePerDoubling, s.most));
        }
        if (getTarget() == null && getHealth() < getMaxHealth()) {
            heal(6f);   // left alone, it mends
        }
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
            grownHealth = Math.max(want.health(), grownHealth);   // felt as that many times less damage taken: the game caps health itself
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
