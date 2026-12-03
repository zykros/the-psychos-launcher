package zavi.psychonether;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.FlyingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The Calamity Dragon: a black dragon the size of a house, veined with
 * blue light, that sleeps in its lair until somebody comes. Far stronger
 * than the Abyss Dragon, and many times the End's dragon.
 *
 * It fights on the ground and in the air by turns. On the ground it
 * walks its prey down, bites, sweeps its tail all the way round (jump
 * it), and beats its wings into a gale that pushes everyone back before
 * it breathes. In the air it breathes blue flame, drops out of the sky
 * onto a marked circle, calls blue fire down like falling stars, and,
 * once it is hurt, fires a beam that follows its prey slowly. Each has
 * its warning first, so each can be dodged; none of it harms a demon.
 *
 * It passes through rock as it flies (the Nether is too cramped for a
 * thing this size to do otherwise) and breaks nothing.
 */
public class CalamityEntity extends FlyingEntity implements Monster {
    public static final double EP = 12_000_000, DAMAGE = 40;
    /** No single blow takes more than this share of its health, whatever struck it. */
    public static final float HIT_CAP = 0.06f;

    public enum Move { REST, CIRCLE, ROAR, BREATH, CRASH, LAND, GROUND, BITE, TAIL, GALE, STARFALL, BEAM, RISE }

    private static final TrackedData<Integer> MOVE = DataTracker.registerData(CalamityEntity.class, TrackedDataHandlerRegistry.INTEGER);

    private final ServerBossBar bar = new ServerBossBar(getDisplayName(), BossBar.Color.BLUE, BossBar.Style.NOTCHED_6);
    private Vec3d home, mark, aim;
    private Move move = Move.REST, last = Move.REST;
    private int ticks, alone, phase = 1, cooldown, blows, idle;
    private double angle, grownHealth = 1, power = 1;
    private boolean landed = true;
    /** Something it has been set on, whoever is near (the tests and the picture run use this). */
    private LivingEntity quarry;
    /** Blue fire on its way down: where, and at which age of the dragon each lands. */
    private final List<double[]> falls = new ArrayList<>();

    /** For the player's game only: what it is doing, what it was doing before, and for how many ticks (so poses can run into one another). */
    public Move shown = Move.REST, shownBefore = Move.REST;
    public int shownFor = 100;

    public CalamityEntity(EntityType<? extends CalamityEntity> type, World world) {
        super(type, world);
        experiencePoints = 12000;
        setNoGravity(true);
        noClip = true;
        bar.setDarkenSky(true);
        bar.setThickenFog(true);
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return MobEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 1024).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, DAMAGE)
                .add(EntityAttributes.GENERIC_ARMOR, 10).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 96).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 1.0);
    }

    /** How many times over its health counts: more beside Tensura, whose weapons and skills hit far harder than the plain game's. */
    public static float tough() {
        return Tensura.present() ? 4f : 2f;
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(MOVE, 0);
    }

    public Move move() {
        return move;
    }

    /** What the player's game should draw it doing. */
    public Move shownMove() {
        int i = dataTracker.get(MOVE);
        return i >= 0 && i < Move.values().length ? Move.values()[i] : Move.REST;
    }

    public int phase() {
        return phase;
    }

    public double grownHealth() {
        return grownHealth;
    }

    public boolean landed() {
        return landed;
    }

    /** Sets it on something, whoever else is near. */
    public void hunt(LivingEntity what) {
        quarry = what;
    }

    /** Strikes a pose without doing anything (for pictures). */
    public void show(Move pose) {
        dataTracker.set(MOVE, pose.ordinal());
    }

    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        home = getPos();
        setPersistent();
        return super.initialize(world, difficulty, reason, data);
    }

    @Override
    public boolean cannotDespawn() {
        return true;
    }

    @Override
    protected boolean isDisallowedInPeaceful() {
        return true;
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource damageSource) {
        return false;
    }

    @Override
    public boolean canHaveStatusEffect(StatusEffectInstance effect) {
        return effect.getEffectType().value().isBeneficial() && super.canHaveStatusEffect(effect);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.ENTITY_ENDER_DRAGON_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_ENDER_DRAGON_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_ENDER_DRAGON_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 6f;
    }

    @Override
    public float getSoundPitch() {
        return 0.6f;
    }

    /** It is far bigger than the box it is hit by: the player's game must not stop drawing it when that box is off the screen. */
    @Override
    public Box getVisibilityBoundingBox() {
        return getBoundingBox().expand(20);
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

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        if (home != null) {
            nbt.putDouble("HomeX", home.x);
            nbt.putDouble("HomeY", home.y);
            nbt.putDouble("HomeZ", home.z);
        }
        nbt.putInt("Phase", phase);
        nbt.putBoolean("Landed", landed);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("HomeX")) {
            home = new Vec3d(nbt.getDouble("HomeX"), nbt.getDouble("HomeY"), nbt.getDouble("HomeZ"));
        }
        phase = Math.max(1, Math.min(3, nbt.getInt("Phase")));
        landed = !nbt.contains("Landed") || nbt.getBoolean("Landed");
        if (!landed) {
            move = Move.CIRCLE;
            dataTracker.set(MOVE, Move.CIRCLE.ordinal());
        }
    }

    @Override
    public void tick() {
        noClip = true;
        super.tick();
        setNoGravity(true);
        if (getWorld().isClient) {
            Move now = shownMove();
            if (now != shown) {
                shownBefore = shown;
                shown = now;
                shownFor = 0;
            } else {
                shownFor++;
            }
        }
    }

    /** One tick of its mind and its flight, for the tests (which cannot wait for the server to tick it). */
    public void tickForTest() {
        age++;
        mobTick();
        move(MovementType.SELF, getVelocity());
    }

    // ---- whom it fights ----

    private LivingEntity prey(ServerWorld world) {
        if (quarry != null) {
            if (quarry.isAlive() && quarry.getWorld() == world) {
                return quarry;
            }
            quarry = null;
        }
        Vec3d from = home == null ? getPos() : home;
        ServerPlayerEntity nearest = null;
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && p.squaredDistanceTo(from) < 80 * 80
                    && (nearest == null || p.squaredDistanceTo(this) < nearest.squaredDistanceTo(this))) {
                nearest = p;
            }
        }
        return nearest;
    }

    /** Everything alive in a box that it may hurt: never a demon, a dragon or a citizen. */
    private List<LivingEntity> victims(ServerWorld world, Box box) {
        return world.getEntitiesByClass(LivingEntity.class, box, e -> e.isAlive() && e != this && !Bolts.spared(e)
                && !(e instanceof PlayerEntity p && (p.isCreative() || p.isSpectator())));
    }

    private double might() {
        return power * (phase == 3 ? 1.25 : 1);
    }

    private double rage() {
        return phase == 3 ? 1.3 : 1;
    }

    private boolean hurt(LivingEntity e, double amount) {
        return e.damage(getDamageSources().mobAttack(this), (float) (amount * might()));
    }

    @Override
    public boolean canTarget(LivingEntity target) {
        return !Bolts.spared(target) && super.canTarget(target);
    }

    // ---- moving ----

    private void glide(Vec3d to, double speed) {
        Vec3d way = to.subtract(getPos());
        double far = way.length();
        if (far > 0.3) {
            setVelocity(getVelocity().multiply(0.85).add(way.multiply(Math.min(speed, far) * 0.22 / far)));
        } else {
            hold();
        }
    }

    private void hold() {
        setVelocity(getVelocity().multiply(0.6));
    }

    private void turn(float yaw) {
        setYaw(yaw);
        bodyYaw = yaw;
        headYaw = yaw;
    }

    private void face(Vec3d at, float most) {
        float want = (float) (MathHelper.atan2(at.z - getZ(), at.x - getX()) * 180 / Math.PI) - 90f;
        turn(getYaw() + MathHelper.clamp(MathHelper.wrapDegrees(want - getYaw()), -most, most));
    }

    private Vec3d forward() {
        float r = getYaw() * (float) Math.PI / 180;
        return new Vec3d(-MathHelper.sin(r), 0, MathHelper.cos(r));
    }

    /** Where its jaws are. */
    public Vec3d mouth() {
        return getPos().add(forward().multiply(landed ? 9.5 : 10.5)).add(0, landed ? 5 : 4.5, 0);
    }

    /** The top of the ground under a spot (looking from a little above it), or NaN if there is none near. */
    private double ground(ServerWorld world, double x, double y, double z) {
        BlockPos.Mutable p = new BlockPos.Mutable();
        int bx = MathHelper.floor(x), by = MathHelper.floor(y), bz = MathHelper.floor(z);
        for (int dy = 6; dy > -40; dy--) {
            p.set(bx, by + dy, bz);
            if (!world.getBlockState(p).getCollisionShape(world, p).isEmpty()) {
                p.set(bx, by + dy + 1, bz);
                if (world.getBlockState(p).getCollisionShape(world, p).isEmpty()) {
                    return by + dy + 1;
                }
            }
        }
        return Double.NaN;
    }

    /** How high over a spot it may fly: as much as 13, less under a low roof. */
    private double headroom(ServerWorld world, Vec3d at) {
        BlockPos.Mutable p = new BlockPos.Mutable();
        int room = 2;
        while (room < 18) {
            p.set(MathHelper.floor(at.x), MathHelper.floor(at.y) + room, MathHelper.floor(at.z));
            if (!world.getBlockState(p).getCollisionShape(world, p).isEmpty()) {
                break;
            }
            room++;
        }
        return MathHelper.clamp(room - 5, 5, 13);
    }

    private boolean sees(ServerWorld world, LivingEntity prey) {
        Vec3d from = mouth(), to = prey.getPos().add(0, prey.getHeight() * 0.5, 0);
        return world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this)).getType() == HitResult.Type.MISS;
    }

    private double flat(Vec3d a, Vec3d b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private void ring(ServerWorld world, double x, double y, double z, double r, int points) {
        double turn = age * 0.05;
        for (int i = 0; i < points; i++) {
            double a = turn + i * Math.PI * 2 / points;
            world.spawnParticles(Bolts.BLUE, x + Math.cos(a) * r, y, z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    private void play(String effect, float volume, float pitch) {
        SoundEvent sound = Sounds.effect(effect);
        if (sound != null) {
            getWorld().playSound(null, getX(), getY(), getZ(), sound, SoundCategory.HOSTILE, volume, pitch);
        }
    }

    // ---- its mind ----

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world)) {
            return;
        }
        if (home == null) {
            home = getPos();
        }
        bar.setPercent(Math.max(0f, Math.min(1f, getHealth() / getMaxHealth())));
        if (age % 3 == 0) {
            world.spawnParticles(Bolts.BLUE, getX(), getY() + 4, getZ(), 6, 3.5, 2.0, 3.5, 0);
            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 4, getZ(), phase, 3.0, 1.5, 3.0, 0.01);
        }
        LivingEntity prey = prey(world);
        setTarget(prey);
        if (age % 20 == 0) {
            everySecond(world, prey);
        }
        stars(world);
        int now = getHealth() < getMaxHealth() / 3 ? 3 : getHealth() < getMaxHealth() * 2 / 3 ? 2 : 1;
        if (now > phase) {
            phase = now;
            begin(Move.ROAR);   // hurt, it roars and comes on harder
        }
        ticks++;
        switch (move) {
            case REST -> {
                landed = true;
                if (prey != null) {
                    begin(Move.ROAR);
                } else if (getPos().distanceTo(home) > 1) {
                    glide(home, 0.3);
                } else {
                    setVelocity(Vec3d.ZERO);
                }
            }
            case ROAR -> roar(world);
            case RISE -> {
                glide(mark, 0.8);
                if (getPos().distanceTo(mark) < 3 || ticks > 50) {
                    begin(Move.CIRCLE);
                }
            }
            case CIRCLE -> circle(world, prey);
            case LAND -> {
                glide(mark, 0.8);
                face(mark, 8f);
                if (getPos().distanceTo(mark) < 2.5 || ticks > 120) {
                    begin(prey != null ? Move.GROUND : Move.REST);
                }
            }
            case GROUND -> onGround(world, prey);
            case BITE -> bite(world, prey);
            case TAIL -> tail(world);
            case GALE -> gale(world, prey);
            case BREATH -> breathe(world, prey);
            case CRASH -> crash(world);
            case STARFALL -> starfall(world, prey);
            case BEAM -> beam(world, prey);
            default -> { }
        }
    }

    /** Begins a move. Public so that the tests and the picture run can call for one. */
    public void begin(Move next) {
        if (move != Move.ROAR) {
            last = move;
        }
        move = next;
        ticks = 0;
        dataTracker.set(MOVE, next.ordinal());
        if (!(getWorld() instanceof ServerWorld world)) {
            return;
        }
        if (home == null) {
            home = getPos();
        }
        LivingEntity prey = prey(world);
        switch (next) {
            case REST, GROUND -> {
                landed = true;
                cooldown = (int) (30 / rage());
            }
            case ROAR -> play("calamity_roar", 7f, 1f);
            case RISE -> {
                landed = false;
                mark = getPos().add(0, headroom(world, getPos()), 0);
            }
            case CIRCLE -> {
                landed = false;
                idle = 0;
                cooldown = (int) ((50 + random.nextInt(50)) / rage());
            }
            case LAND -> {
                landed = false;
                if (prey != null) {
                    Vec3d off = getPos().subtract(prey.getPos()).multiply(1, 0, 1);
                    off = off.lengthSquared() < 0.01 ? new Vec3d(10, 0, 0) : off.normalize().multiply(10);
                    Vec3d at = prey.getPos().add(off);
                    double g = ground(world, at.x, prey.getY(), at.z);
                    mark = new Vec3d(at.x, Double.isNaN(g) ? prey.getY() : g, at.z);
                } else {
                    mark = home;
                }
            }
            case CRASH -> {
                landed = false;
                if (prey != null) {
                    double g = ground(world, prey.getX(), prey.getY(), prey.getZ());
                    mark = new Vec3d(prey.getX(), Double.isNaN(g) ? prey.getY() : g, prey.getZ());
                } else {
                    mark = null;
                }
                play("calamity_roar", 6f, 1.25f);
            }
            case BREATH -> play("calamity_breath", 6f, 1f);
            case TAIL -> getWorld().playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.HOSTILE, 5f, 0.5f);
            case GALE -> play("calamity_gale", 6f, 1f);
            case STARFALL -> {
                landed = false;
                play("meteor", 5f, 0.8f);
            }
            case BEAM -> {
                landed = false;
                aim = prey == null ? forward() : prey.getPos().add(0, prey.getHeight() * 0.5, 0).subtract(mouth()).normalize();
                play("calamity_charge", 6f, 1f);
            }
            default -> { }
        }
    }

    /** A roar that shakes whoever hears it: slowed and weakened for a few seconds, and thrown back if they stand close. */
    private void roar(ServerWorld world) {
        if (landed) {
            setVelocity(Vec3d.ZERO);
        } else {
            hold();
        }
        if (ticks >= 15 && ticks < 40 && ticks % 4 == 0) {
            ring(world, getX(), getY() + 0.3, getZ(), (ticks - 14) * 0.9, 48);
        }
        if (ticks == 20) {
            for (LivingEntity e : victims(world, getBoundingBox().expand(40))) {
                e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 100, 1), this);
                e.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 100, 0), this);
                if (e.squaredDistanceTo(this) < 14 * 14) {
                    Vec3d away = e.getPos().subtract(getPos()).multiply(1, 0, 1);
                    away = away.lengthSquared() < 0.01 ? forward() : away.normalize();
                    e.addVelocity(away.x * 1.3, 0.45, away.z * 1.3);
                    e.velocityModified = true;
                }
            }
        }
        if (ticks >= 50) {
            begin(landed ? Move.GROUND : Move.CIRCLE);
        }
    }

    /** Wheeling over its prey, choosing what to do next. */
    private void circle(ServerWorld world, LivingEntity prey) {
        if (prey == null) {
            if (++idle > 60) {
                begin(Move.LAND);   // nobody left: home
                return;
            }
        } else {
            idle = 0;
        }
        Vec3d centre = prey != null ? prey.getPos() : home;
        angle += 0.03 * rage();
        glide(centre.add(Math.cos(angle) * 20, headroom(world, centre), Math.sin(angle) * 20), 0.9 * rage());
        if (getVelocity().horizontalLengthSquared() > 0.001) {
            turn((float) (MathHelper.atan2(getVelocity().z, getVelocity().x) * 180 / Math.PI) - 90f);
        }
        if (prey != null && ticks > cooldown) {
            List<Move> can = new ArrayList<>(List.of(Move.CRASH, Move.STARFALL, Move.LAND));
            if (sees(world, prey)) {
                can.add(Move.BREATH);
                if (phase >= 2) {
                    can.add(Move.BEAM);
                    can.add(Move.BEAM);
                }
            }
            can.removeIf(m -> m == last);
            begin(can.get(random.nextInt(can.size())));
        }
    }

    /** On its feet: it walks its prey down, and strikes when its breath is back. */
    private void onGround(ServerWorld world, LivingEntity prey) {
        if (prey == null) {
            begin(flat(getPos(), home) < 6 ? Move.REST : Move.RISE);
            return;
        }
        double g = ground(world, getX(), getY(), getZ());
        if (Double.isNaN(g)) {
            begin(Move.RISE);
            return;
        }
        double far = flat(getPos(), prey.getPos());
        face(prey.getPos(), 5f);   // slow to turn: it can be got behind
        Vec3d f = forward();
        double walk = far > 7 ? 0.32 * rage() : 0;
        setVelocity(f.x * walk, (g - getY()) * 0.4, f.z * walk);
        if (--cooldown > 0) {
            return;
        }
        if (blows >= 3 + phase || far > 40 || prey.getY() - getY() > 12) {
            blows = 0;
            begin(Move.RISE);
        } else if (far < 9) {
            blows++;
            Vec3d to = prey.getPos().subtract(getPos()).multiply(1, 0, 1);
            boolean behind = to.lengthSquared() > 0.01 && to.normalize().dotProduct(f) < -0.2;
            begin(behind || random.nextInt(5) < 2 ? Move.TAIL : Move.BITE);
        } else if (far < 26 && sees(world, prey)) {
            blows++;
            begin(random.nextBoolean() ? Move.GALE : Move.BREATH);
        } else {
            cooldown = 20;
        }
    }

    private void stand(ServerWorld world) {
        double g = ground(world, getX(), getY(), getZ());
        setVelocity(0, Double.isNaN(g) ? 0 : (g - getY()) * 0.4, 0);
    }

    /** A lunge and a bite at whatever is in front of its jaws. */
    private void bite(ServerWorld world, LivingEntity prey) {
        stand(world);
        if (ticks < 10 && prey != null) {
            face(prey.getPos(), 8f);
        }
        if (ticks == 12) {
            setVelocity(forward().multiply(0.9));
            getWorld().playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.HOSTILE, 5f, 0.7f);
        }
        if (ticks == 14) {
            Vec3d m = mouth(), f = forward();
            for (LivingEntity e : victims(world, new Box(m.x - 5, getY() - 1, m.z - 5, m.x + 5, getY() + 9, m.z + 5))) {
                if (e.getPos().subtract(getPos()).dotProduct(f) > 0 && hurt(e, DAMAGE)) {
                    e.takeKnockback(1.5, -f.x, -f.z);
                    e.velocityModified = true;
                }
            }
            world.spawnParticles(ParticleTypes.CRIT, m.x, getY() + 1.5, m.z, 40, 2, 1, 2, 0.3);
        }
        if (ticks >= 26) {
            begin(Move.GROUND);
        }
    }

    /** Its tail goes all the way round, low: whoever stands on the ground within its reach is thrown. A jump clears it. */
    private void tail(ServerWorld world) {
        setVelocity(Vec3d.ZERO);
        if (ticks < 12 && ticks % 2 == 0) {
            ring(world, getX(), getY() + 0.3, getZ(), 11, 56);   // the warning: how far it reaches
        }
        if (ticks >= 12 && ticks < 28) {
            turn(getYaw() + 22.5f);
        }
        if (ticks == 14) {
            for (LivingEntity e : victims(world, new Box(getX() - 11, getY() - 1.5, getZ() - 11, getX() + 11, getY() + 3, getZ() + 11))) {
                if (flat(e.getPos(), getPos()) <= 11 && e.getY() - getY() < 1.0 && hurt(e, DAMAGE * 0.8)) {
                    Vec3d away = e.getPos().subtract(getPos()).multiply(1, 0, 1);
                    away = away.lengthSquared() < 0.01 ? forward() : away.normalize();
                    e.addVelocity(away.x * 1.6, 0.6, away.z * 1.6);
                    e.velocityModified = true;
                }
            }
            play("slam", 4f, 1.2f);
        }
        if (ticks >= 32) {
            begin(Move.GROUND);
        }
    }

    /** It beats its wings: everything in front of it is driven back, and then it breathes after them. */
    private void gale(ServerWorld world, LivingEntity prey) {
        stand(world);
        if (prey != null) {
            face(prey.getPos(), 3f);
        }
        Vec3d f = forward();
        if (ticks >= 10) {
            for (LivingEntity e : victims(world, getBoundingBox().expand(28, 6, 28))) {
                Vec3d to = e.getPos().subtract(getPos()).multiply(1, 0, 1);
                if (to.lengthSquared() > 0.01 && to.lengthSquared() < 28 * 28 && to.normalize().dotProduct(f) > 0.5) {
                    e.addVelocity(f.x * 0.16, 0.02, f.z * 0.16);
                    e.velocityModified = true;
                    if (ticks % 10 == 0) {
                        hurt(e, DAMAGE * 0.2);
                    }
                }
            }
            for (int i = 0; i < 6; i++) {
                double far = 4 + random.nextDouble() * 22, side = (random.nextDouble() - 0.5) * far * 0.9;
                world.spawnParticles(ParticleTypes.CLOUD, getX() + f.x * far - f.z * side, getY() + 0.5 + random.nextDouble() * 4, getZ() + f.z * far + f.x * side, 0, f.x, 0.02, f.z, 0.9);
            }
        }
        if (ticks >= 55) {
            begin(prey != null && sees(world, prey) ? Move.BREATH : Move.GROUND);
        }
    }

    /** A stream of blue flame, from the air or from the ground. Where it lands, the ground burns blue for a while. */
    private void breathe(ServerWorld world, LivingEntity prey) {
        if (prey == null || ticks > 100) {
            begin(landed ? Move.GROUND : Move.CIRCLE);
            return;
        }
        if (landed) {
            stand(world);
        } else {
            hold();
        }
        face(prey.getPos(), 6f);
        if (ticks > 20 && ticks % 2 == 0) {
            Bolts.blue(this, mouth(), prey.getPos().add((random.nextDouble() - 0.5) * 5, prey.getHeight() * 0.5, (random.nextDouble() - 0.5) * 5), (float) (DAMAGE * 0.3 * might()));
        }
    }

    /** It marks a circle on the ground, then drops out of the air onto it. Whatever is inside is hurt and thrown; it lands there and fights on foot. */
    private void crash(ServerWorld world) {
        if (mark == null) {
            begin(Move.CIRCLE);
            return;
        }
        face(mark, 10f);
        if (ticks < 36) {
            glide(getPos().add(0, 3, 0), 0.4);
            if (ticks % 3 == 0) {
                ring(world, mark.x, mark.y + 0.25, mark.z, 10, 60);
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, mark.x, mark.y + 0.3, mark.z, 6, 3.5, 0.1, 3.5, 0.01);
            }
            return;
        }
        Vec3d way = mark.subtract(getPos());
        if (way.length() > 3 && ticks < 90) {
            setVelocity(way.normalize().multiply(1.5));
            return;
        }
        setPosition(mark);
        setVelocity(Vec3d.ZERO);
        for (LivingEntity e : victims(world, Box.of(mark, 20, 12, 20))) {
            double d = e.getPos().distanceTo(mark);
            if (d <= 10 && hurt(e, DAMAGE * 1.6 * Math.max(0.35, 1 - d / 12))) {
                Vec3d away = e.getPos().subtract(mark).multiply(1, 0, 1);
                away = away.lengthSquared() < 0.01 ? forward() : away.normalize();
                e.addVelocity(away.x * 1.2, 0.9, away.z * 1.2);
                e.velocityModified = true;
            }
        }
        world.spawnParticles(ParticleTypes.EXPLOSION, mark.x, mark.y + 1, mark.z, 14, 4, 1, 4, 0);
        world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, mark.x, mark.y + 0.5, mark.z, 220, 5, 0.6, 5, 0.08);
        world.spawnParticles(Bolts.BLUE, mark.x, mark.y + 0.5, mark.z, 160, 5, 1, 5, 0);
        play("slam", 7f, 0.7f);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4, r = 4 + random.nextDouble() * 4;
            Bolts.patch(world, new Vec3d(mark.x + Math.cos(a) * r, mark.y + 0.2, mark.z + Math.sin(a) * r), this, (float) (DAMAGE * 0.15 * might()), 80);
        }
        blows = 0;
        begin(Move.GROUND);
    }

    /** Blue fire called down like falling stars: each marks where it will land a second and a half before it does. */
    private void starfall(ServerWorld world, LivingEntity prey) {
        if (prey == null || ticks > 110) {
            begin(Move.CIRCLE);
            return;
        }
        hold();
        face(prey.getPos(), 4f);
        if (ticks > 10 && ticks % (phase == 3 ? 4 : 7) == 0) {
            boolean straight = random.nextInt(3) == 0;
            double x = prey.getX() + (straight ? 0 : (random.nextDouble() - 0.5) * 18), z = prey.getZ() + (straight ? 0 : (random.nextDouble() - 0.5) * 18);
            double g = ground(world, x, prey.getY(), z);
            falls.add(new double[]{x, Double.isNaN(g) ? prey.getY() : g, z, age + 32});
        }
    }

    private void stars(ServerWorld world) {
        for (Iterator<double[]> it = falls.iterator(); it.hasNext(); ) {
            double[] f = it.next();
            int left = (int) f[3] - age;
            if (left > 0) {
                if (age % 2 == 0) {
                    ring(world, f[0], f[1] + 0.2, f[2], 3.2, 12);
                }
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, f[0], f[1] + left * 0.7, f[2], 4, 0.3, 0.5, 0.3, 0.01);
                world.spawnParticles(Bolts.BLUE, f[0], f[1] + left * 0.7, f[2], 3, 0.3, 0.5, 0.3, 0);
                continue;
            }
            it.remove();
            Vec3d at = new Vec3d(f[0], f[1], f[2]);
            for (LivingEntity e : victims(world, Box.of(at.add(0, 1.5, 0), 6.4, 6, 6.4))) {
                if (flat(e.getPos(), at) <= 3.2 && hurt(e, DAMAGE * 0.9)) {
                    e.setOnFireFor(5);
                }
            }
            world.spawnParticles(ParticleTypes.EXPLOSION, at.x, at.y + 1, at.z, 2, 0.8, 0.5, 0.8, 0);
            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y + 0.5, at.z, 50, 1.4, 0.8, 1.4, 0.06);
            SoundEvent burst = Sounds.effect("flame_hit");
            if (burst != null) {
                world.playSound(null, at.x, at.y, at.z, burst, SoundCategory.HOSTILE, 3f, 0.7f);
            }
            Bolts.patch(world, at.add(0, 0.2, 0), this, (float) (DAMAGE * 0.15 * might()), 60);
        }
    }

    /**
     * The beam, once it is hurt: a thin line shows where it will go while it gathers; then the line holds still for
     * half a second, and then it fires and swings slowly after its prey. It cannot turn as fast as a player can run.
     */
    private void beam(ServerWorld world, LivingEntity prey) {
        if ((prey == null && ticks < 50) || ticks > 100) {
            begin(Move.CIRCLE);
            return;
        }
        hold();
        Vec3d m = mouth();
        if (prey != null) {
            Vec3d want = prey.getPos().add(0, prey.getHeight() * 0.5, 0).subtract(m).normalize();
            aim = swing(aim, want, ticks < 40 ? 0.07 : ticks < 50 ? 0 : 0.012);
        }
        face(getPos().add(aim.multiply(10)), 10f);
        Vec3d far = m.add(aim.multiply(56));
        var met = world.raycast(new RaycastContext(m, far, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this));
        Vec3d end = met.getType() == HitResult.Type.MISS ? far : met.getPos();
        double length = end.distanceTo(m);
        if (ticks < 50) {
            world.spawnParticles(Bolts.BLUE, m.x, m.y, m.z, 2 + ticks / 6, 0.4, 0.4, 0.4, 0);
            if (ticks % 2 == 0) {
                for (double s = 2; s < length; s += 2) {
                    world.spawnParticles(Bolts.BLUE_THIN, m.x + aim.x * s, m.y + aim.y * s, m.z + aim.z * s, 1, 0, 0, 0, 0);
                }
            }
            return;
        }
        if (ticks == 50) {
            play("calamity_beam", 7f, 1f);
        }
        for (double s = 0; s < length; s += 1) {
            world.spawnParticles(Bolts.BLUE, m.x + aim.x * s, m.y + aim.y * s, m.z + aim.z * s, 2, 0.35, 0.35, 0.35, 0);
            if ((int) s % 3 == 0) {
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, m.x + aim.x * s, m.y + aim.y * s, m.z + aim.z * s, 1, 0.3, 0.3, 0.3, 0.02);
            }
        }
        if (ticks % 2 == 0) {
            for (LivingEntity e : victims(world, new Box(m, end).expand(3))) {
                Vec3d to = e.getPos().add(0, e.getHeight() * 0.5, 0).subtract(m);
                double along = MathHelper.clamp(to.dotProduct(aim), 0, length);
                if (to.subtract(aim.multiply(along)).length() <= 2.0 + e.getWidth() * 0.5 && hurt(e, DAMAGE * 0.45)) {
                    e.setOnFireFor(4);
                }
            }
        }
        if (ticks % 10 == 0 && met.getType() != HitResult.Type.MISS) {
            Bolts.patch(world, end, this, (float) (DAMAGE * 0.15 * might()), 60);
        }
    }

    /** Turns one direction towards another, by so many radians at the most. */
    private static Vec3d swing(Vec3d from, Vec3d want, double most) {
        double between = Math.acos(MathHelper.clamp(from.dotProduct(want), -1, 1));
        if (between <= most) {
            return want;
        }
        if (most <= 0) {
            return from;
        }
        return from.add(want.subtract(from).multiply(most / between)).normalize();
    }

    // ---- its strength ----

    private void everySecond(ServerWorld world, LivingEntity prey) {
        Settings s = PsychoNether.settings();
        double strongest = 0;
        boolean anyone = false;
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && p.squaredDistanceTo(this) < 80 * 80) {
                anyone = true;
                double ep = Tensura.ep(p);
                strongest = Math.max(strongest, ep);
                if (s.fearAura && move != Move.REST && p.squaredDistanceTo(this) < 28 * 28 && (!Tensura.present() || ep < EP * 0.5)) {
                    p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 0, true, false), this);
                }
            }
        }
        if (s.growWithPower) {
            see(anyone, Settings.factors(strongest, EP, s.healthPerDoubling, s.damagePerDoubling, s.most));
        }
        if (prey == null && getHealth() < getMaxHealth()) {
            heal(20f);   // left alone, it mends
            if (getHealth() >= getMaxHealth()) {
                phase = 1;
            }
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
            grownHealth = Math.max(want.health(), grownHealth);
            power = Math.max(want.damage(), power);
            return true;
        }
        return false;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.damage(source, amount);
        }
        if (source.isOf(DamageTypes.IN_WALL) || source.isOf(DamageTypes.CRAMMING) || source.isOf(DamageTypes.DROWN) || source.isOf(DamageTypes.FLY_INTO_WALL)) {
            return false;
        }
        return super.damage(source, Math.min((float) (amount / (tough() * grownHealth)), getMaxHealth() * HIT_CAP));
    }
}
