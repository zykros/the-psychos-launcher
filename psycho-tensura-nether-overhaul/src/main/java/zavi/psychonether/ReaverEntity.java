package zavi.psychonether;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.FlyingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

/**
 * The Sky Reaver: a winged beast as big as a Wither, with a shark's jaws
 * and white burning eyes, that glides through the Nether's caverns. It
 * wheels over its prey and spits blue flame in threes, swoops through it
 * with a roll, and screams a ring of force at whoever comes close.
 */
public class ReaverEntity extends FlyingEntity implements Monster {
    public enum Act { GLIDE, VOLLEY, SWOOP, SCREECH }

    private static final TrackedData<Integer> ACT = DataTracker.registerData(ReaverEntity.class, TrackedDataHandlerRegistry.INTEGER);

    private Act act = Act.GLIDE;
    private int actTicks, wait = 60, turnWay = 1;
    private double angle;
    private Vec3d roam, through;
    private boolean struck;
    private LivingEntity quarry;

    /** For the player's game only: what it is doing and for how long (the roll of a swoop is drawn from this). */
    public Act shown = Act.GLIDE;
    public int shownFor = 100;

    public ReaverEntity(EntityType<? extends ReaverEntity> type, World world) {
        super(type, world);
        experiencePoints = 40;
        setNoGravity(true);
        angle = random.nextDouble() * Math.PI * 2;
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return MobEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 120).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 12)
                .add(EntityAttributes.GENERIC_ARMOR, 4).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.8);
    }

    /** It comes into being wherever there is open air to fly in. */
    public static boolean canSpawn(EntityType<ReaverEntity> type, ServerWorldAccess world, SpawnReason reason, BlockPos pos, net.minecraft.util.math.random.Random random) {
        if (world.getDifficulty() == Difficulty.PEACEFUL || !canMobSpawn(type, world, reason, pos, random)) {
            return false;
        }
        for (int up = 0; up < 6; up++) {
            if (!world.getBlockState(pos.up(up)).isAir()) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(ACT, 0);
    }

    public Act act() {
        return act;
    }

    public Act shownAct() {
        int i = dataTracker.get(ACT);
        return i >= 0 && i < Act.values().length ? Act.values()[i] : Act.GLIDE;
    }

    /** Sets it on something (for the tests and the picture run). */
    public void hunt(LivingEntity what) {
        quarry = what;
    }

    @Override
    public int getLimitPerChunk() {
        return 1;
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
    protected SoundEvent getAmbientSound() {
        return Sounds.effect("reaver_call");
    }

    @Override
    public int getMinAmbientSoundDelay() {
        return 240;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_PHANTOM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_PHANTOM_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 2.5f;
    }

    @Override
    public float getSoundPitch() {
        return 0.55f;
    }

    @Override
    public Box getVisibilityBoundingBox() {
        return getBoundingBox().expand(5);
    }

    @Override
    public boolean canTarget(LivingEntity target) {
        return !Bolts.spared(target) && super.canTarget(target);
    }

    @Override
    public void tick() {
        super.tick();
        setNoGravity(true);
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

    public void tickForTest() {
        age++;
        mobTick();
        move(MovementType.SELF, getVelocity());
    }

    private LivingEntity prey(ServerWorld world) {
        if (quarry != null) {
            if (quarry.isAlive() && quarry.getWorld() == world) {
                return quarry;
            }
            quarry = null;
        }
        PlayerEntity p = world.getClosestPlayer(getX(), getY(), getZ(), 40, e -> e instanceof PlayerEntity q && !q.isCreative() && !q.isSpectator() && q.isAlive());
        return p != null && (getTarget() == p || canSee(p)) ? p : null;
    }

    private void glide(Vec3d to, double speed) {
        Vec3d way = to.subtract(getPos());
        double far = way.length();
        if (far > 0.3) {
            setVelocity(getVelocity().multiply(0.85).add(way.multiply(Math.min(speed, far) * 0.22 / far)));
        }
        if (getVelocity().horizontalLengthSquared() > 0.0004) {
            turn((float) (MathHelper.atan2(getVelocity().z, getVelocity().x) * 180 / Math.PI) - 90f);
        }
    }

    private void turn(float yaw) {
        setYaw(yaw);
        bodyYaw = yaw;
        headYaw = yaw;
    }

    private void face(Vec3d at) {
        turn((float) (MathHelper.atan2(at.z - getZ(), at.x - getX()) * 180 / Math.PI) - 90f);
    }

    public Vec3d mouth() {
        float r = getYaw() * (float) Math.PI / 180;
        return getPos().add(-MathHelper.sin(r) * 2.4, 1.0, MathHelper.cos(r) * 2.4);
    }

    private void play(String effect, float volume, float pitch) {
        SoundEvent sound = Sounds.effect(effect);
        if (sound != null) {
            getWorld().playSound(null, getX(), getY(), getZ(), sound, SoundCategory.HOSTILE, volume, pitch);
        }
    }

    /** Begins a move. Public for the tests and the picture run. */
    public void begin(Act next) {
        act = next;
        actTicks = 0;
        struck = false;
        dataTracker.set(ACT, next.ordinal());
        switch (next) {
            case GLIDE -> wait = 50 + random.nextInt(50);
            case SWOOP, SCREECH -> play("reaver_screech", 4f, next == Act.SWOOP ? 1.15f : 0.9f);
            default -> { }
        }
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world)) {
            return;
        }
        LivingEntity prey = prey(world);
        setTarget(prey);
        actTicks++;
        if (horizontalCollision && age % 10 == 0) {
            turnWay = -turnWay;   // against a wall: go round the other way, and up
            setVelocity(getVelocity().add(0, 0.2, 0));
        }
        switch (act) {
            case GLIDE -> {
                if (prey == null) {
                    if (roam == null || getPos().distanceTo(roam) < 3 || actTicks % 200 == 0 || horizontalCollision) {
                        roam = getPos().add((random.nextDouble() - 0.5) * 40, (random.nextDouble() - 0.5) * 10, (random.nextDouble() - 0.5) * 40);
                        BlockPos at = BlockPos.ofFloored(roam);
                        if (!world.isChunkLoaded(at) || !world.getBlockState(at).isAir()) {
                            roam = getPos().add(0, 1, 0);
                        }
                    }
                    glide(roam, 0.25);
                    return;
                }
                angle += 0.045 * turnWay;
                glide(prey.getPos().add(Math.cos(angle) * 11, 6, Math.sin(angle) * 11), 0.55);
                if (--wait <= 0) {
                    double far = distanceTo(prey);
                    boolean sees = canSee(prey);
                    if (far < 10 && random.nextInt(3) == 0) {
                        begin(Act.SCREECH);
                    } else if (sees) {
                        begin(random.nextInt(5) < 3 ? Act.VOLLEY : Act.SWOOP);
                    } else {
                        wait = 20;
                    }
                }
            }
            case VOLLEY -> {   // three bolts of blue flame, one after another
                if (prey == null) {
                    begin(Act.GLIDE);
                    return;
                }
                setVelocity(getVelocity().multiply(0.7));
                face(prey.getPos());
                if (actTicks == 12 || actTicks == 20 || actTicks == 28) {
                    Bolts.blue(this, mouth(), prey.getPos().add(0, prey.getHeight() * 0.5, 0), 7f);
                    play("reaver_spit", 2.5f, 0.9f + random.nextFloat() * 0.2f);
                }
                if (actTicks >= 40) {
                    begin(Act.GLIDE);
                }
            }
            case SWOOP -> {   // it draws back with a scream, then goes straight through where its prey stood
                if (actTicks < 16) {
                    if (prey == null) {
                        begin(Act.GLIDE);
                        return;
                    }
                    face(prey.getPos());
                    setVelocity(getVelocity().multiply(0.7).add(0, 0.03, 0));
                    Vec3d way = prey.getPos().add(0, 1, 0).subtract(getPos());
                    through = prey.getPos().add(0, 1, 0).add(way.normalize().multiply(7));
                    return;
                }
                Vec3d way = through.subtract(getPos());
                if (way.length() < 2 || actTicks > 50 || (actTicks > 20 && horizontalCollision)) {
                    begin(Act.GLIDE);
                    return;
                }
                setVelocity(way.normalize().multiply(1.1));
                face(through);
                if (!struck) {
                    for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(0.9), e -> e.isAlive() && e != this && !Bolts.spared(e))) {
                        if (e.damage(getDamageSources().mobAttack(this), (float) getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE))) {
                            e.takeKnockback(1.4, getX() - e.getX(), getZ() - e.getZ());
                            e.velocityModified = true;
                            struck = true;
                        }
                    }
                }
            }
            case SCREECH -> {   // a ring of force: whoever is close is hurt, slowed and thrown back
                setVelocity(getVelocity().multiply(0.7));
                if (prey != null) {
                    face(prey.getPos());
                }
                if (actTicks >= 8 && actTicks < 22 && actTicks % 2 == 0) {
                    double r = (actTicks - 7) * 0.7;
                    for (int i = 0; i < 28; i++) {
                        double a = i * Math.PI / 14;
                        world.spawnParticles(Bolts.BLUE_THIN, getX() + Math.cos(a) * r, getY() + 1, getZ() + Math.sin(a) * r, 1, 0, 0.2, 0, 0);
                    }
                }
                if (actTicks == 14) {
                    for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(9), e -> e.isAlive() && e != this && !Bolts.spared(e))) {
                        if (e.squaredDistanceTo(this) < 100 && e.damage(getDamageSources().indirectMagic(this, this), 5f)) {
                            e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1), this);
                            e.takeKnockback(1.2, getX() - e.getX(), getZ() - e.getZ());
                            e.velocityModified = true;
                        }
                    }
                }
                if (actTicks >= 30) {
                    begin(Act.GLIDE);
                }
            }
            default -> { }
        }
    }
}
