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
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * The Moonmask Jester: a lean demon in black spiked armour behind a white
 * smiling mask with a crescent moon on its brow, with six arms more than
 * its own two. It roams the Nether alone, turns up now and then, laughs a
 * great deal, and is a mini boss. It comes in two forms.
 *
 * The Phantom has six ghostly arms and fights from far off: it throws
 * volleys of dark orbs, makes ghostly hands burst from the ground under
 * its prey, fans a storm of orbs, and when anyone gets near it laughs and
 * is suddenly somewhere else.
 *
 * The Armed has six arms in armour holding an axe, a hammer, a sword and
 * a shield, and a spiked tail, and fights close: a sweep of the axe, a
 * blow of the hammer on a place it marks, the sword thrown the length of
 * a cavern, the tail swung all the way round, and the shield raised.
 *
 * Every blow is shown before it lands, and none of it touches a block.
 */
public class JesterEntity extends HostileEntity {
    public enum Form { PHANTOM, ARMED }

    public enum Act { NONE, ORBS, GRASP, STORM, BLINK, CLEAVE, SMASH, THROW, TAIL, GUARD }

    public static final double EP = 800_000;
    private static final TrackedData<Integer> FORM = DataTracker.registerData(JesterEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> ACT = DataTracker.registerData(JesterEntity.class, TrackedDataHandlerRegistry.INTEGER);

    /** Something thrown: an orb, or the sword. */
    private static final class Shot {
        Vec3d at, way;
        int life;
        float damage;
        boolean blade;
    }

    private final ServerBossBar bar = new ServerBossBar(getDisplayName(), BossBar.Color.PURPLE, BossBar.Style.NOTCHED_6);
    private Act act = Act.NONE;
    private int actTicks, wait = 50, alone, laugh = 200;
    private boolean greeted, rooted;
    private double grownHealth = 1, power = 1;
    private Vec3d aim;
    private final Vec3d[] marks = new Vec3d[3];
    private final List<Shot> shots = new ArrayList<>();
    private final Set<Integer> struck = new HashSet<>();
    /** In the player's game only: what is being drawn, and for how many ticks it has been. */
    public Act shown = Act.NONE;
    public int shownFor = 100;

    public JesterEntity(EntityType<? extends JesterEntity> type, World world) {
        super(type, world);
        experiencePoints = 150;
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return HostileEntity.createHostileAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 400).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 14)
                .add(EntityAttributes.GENERIC_ARMOR, 16).add(EntityAttributes.GENERIC_ARMOR_TOUGHNESS, 8).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.8).add(EntityAttributes.GENERIC_STEP_HEIGHT, 1.1);
    }

    public static boolean canSpawn(EntityType<JesterEntity> type, ServerWorldAccess world, SpawnReason reason, BlockPos pos, net.minecraft.util.math.random.Random random) {
        return world.getDifficulty() != Difficulty.PEACEFUL && random.nextInt(3) == 0 && canMobSpawn(type, world, reason, pos, random) && world.isAir(pos.up(3));
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(FORM, 0);
        builder.add(ACT, 0);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1.15, true) {   // only the Armed one closes in
            @Override
            public boolean canStart() {
                return form() == Form.ARMED && super.canStart();
            }

            @Override
            public boolean shouldContinue() {
                return form() == Form.ARMED && super.shouldContinue();
            }
        });
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 32f));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this, DemonEntity.class, JesterEntity.class));
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, false));
    }

    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        setForm(random.nextBoolean() ? Form.PHANTOM : Form.ARMED);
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

    public Form form() {
        return dataTracker.get(FORM) == 1 ? Form.ARMED : Form.PHANTOM;
    }

    public void setForm(Form form) {
        dataTracker.set(FORM, form.ordinal());
        bar.setName(getDisplayName());
    }

    @Override
    protected Text getDefaultName() {
        return Text.translatable("entity.psycho_nether.moon_jester." + form().name().toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("Form", form().ordinal());
        nbt.putBoolean("Rooted", rooted);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        setForm(nbt.getInt("Form") == 1 ? Form.ARMED : Form.PHANTOM);
        rooted = nbt.getBoolean("Rooted");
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
        if (form() == Form.PHANTOM && random.nextInt(2) == 0) {   // wisps trail from its ghostly arms
            getWorld().addParticle(ParticleTypes.DRAGON_BREATH, getX() + (random.nextDouble() - 0.5) * 5, getY() + 1 + random.nextDouble() * 3.5,
                    getZ() + (random.nextDouble() - 0.5) * 5, 0, 0.02, 0);
        }
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource damageSource) {
        return false;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return Sounds.effect("jester_whisper");
    }

    @Override
    public int getMinAmbientSoundDelay() {
        return 260;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_VEX_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return Sounds.person("moon_jester", "death");
    }

    @Override
    protected float getSoundVolume() {
        return 2.5f;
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

    @Override
    public boolean tryAttack(Entity target) {
        if (act != Act.NONE) {
            return false;
        }
        return target.damage(getDamageSources().mobAttack(this), (float) (getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * power));
    }

    /** Sets what it is doing without starting anything: for the picture run. */
    public void show(Act next) {
        act = next;
        actTicks = 0;
        dataTracker.set(ACT, next.ordinal());
    }

    public void tickForTest() {
        age++;
        mobTick();
    }

    /** Begins a move. Public for the tests and the picture run. */
    public void begin(Act next) {
        show(next);
        struck.clear();
        aim = null;
        java.util.Arrays.fill(marks, null);
        LivingEntity target = getTarget();
        switch (next) {
            case NONE -> wait = 35 + random.nextInt(35);
            case GRASP -> say("grasp");
            case STORM -> say("storm");
            case BLINK -> say("laugh");
            case TAIL, CLEAVE -> play(SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 2f, 0.6f);
            default -> { }
        }
        if (next != Act.NONE) {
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
        play(Sounds.person("moon_jester", moment), 4f, 1f);
        laugh = 240 + random.nextInt(200);
    }

    private List<LivingEntity> victims(ServerWorld world, Box box) {
        return world.getEntitiesByClass(LivingEntity.class, box, e -> e.isAlive() && e != this && !Bolts.spared(e) && !e.isSpectator());
    }

    private boolean hurt(LivingEntity e, double amount, boolean magic) {
        return struck.add(e.getId()) && e.damage(magic ? getDamageSources().indirectMagic(this, this) : getDamageSources().mobAttack(this), (float) (amount * power));
    }

    private Vec3d flat(Vec3d v) {
        Vec3d f = new Vec3d(v.x, 0, v.z);
        return f.lengthSquared() < 1.0e-4 ? getRotationVec(1f).multiply(1, 0, 1).normalize() : f.normalize();
    }

    private static void ring(ServerWorld world, Vec3d at, double radius, int points, double turn) {
        for (int i = 0; i < points; i++) {
            double a = i * Math.PI * 2 / points + turn;
            world.spawnParticles(ParticleTypes.DRAGON_BREATH, at.x + Math.cos(a) * radius, at.y + 0.15, at.z + Math.sin(a) * radius, 1, 0, 0, 0, 0);
        }
    }

    /** Throws an orb (or the sword) from its hands towards a place, turned a little aside. */
    private void fire(Vec3d to, double turn, double speed, float damage, boolean blade) {
        Shot s = new Shot();
        s.at = getPos().add(0, getHeight() * 0.7, 0);
        Vec3d way = to.subtract(s.at).normalize();
        s.way = new Vec3d(way.x * Math.cos(turn) - way.z * Math.sin(turn), way.y, way.x * Math.sin(turn) + way.z * Math.cos(turn)).multiply(speed);
        s.life = (int) (56 / speed);
        s.damage = damage;
        s.blade = blade;
        shots.add(s);
    }

    private void fly(ServerWorld world) {
        for (Iterator<Shot> it = shots.iterator(); it.hasNext(); ) {
            Shot s = it.next();
            boolean done = false;
            for (int step = 0; step < 2 && !done; step++) {   // two half steps, so that a fast one cannot pass through its prey
                s.at = s.at.add(s.way.multiply(0.5));
                BlockPos in = BlockPos.ofFloored(s.at);
                done = !world.getBlockState(in).getCollisionShape(world, in).isEmpty();
                for (LivingEntity e : victims(world, Box.of(s.at, 1.1, 1.1, 1.1))) {
                    if (e.damage(getDamageSources().indirectMagic(this, this), (float) (s.damage * power)) && !s.blade) {
                        e.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 100, 0), this);
                    }
                    done = true;
                    break;
                }
            }
            if (s.blade) {
                world.spawnParticles(ParticleTypes.SWEEP_ATTACK, s.at.x, s.at.y, s.at.z, 1, 0, 0, 0, 0);
                world.spawnParticles(ParticleTypes.CRIT, s.at.x, s.at.y, s.at.z, 3, 0.2, 0.2, 0.2, 0.02);
            } else {
                world.spawnParticles(ParticleTypes.DRAGON_BREATH, s.at.x, s.at.y, s.at.z, 4, 0.12, 0.12, 0.12, 0.002);
                world.spawnParticles(ParticleTypes.WITCH, s.at.x, s.at.y, s.at.z, 1, 0.1, 0.1, 0.1, 0);
            }
            if (done || --s.life <= 0) {
                world.spawnParticles(s.blade ? ParticleTypes.CRIT : ParticleTypes.WITCH, s.at.x, s.at.y, s.at.z, 14, 0.3, 0.3, 0.3, 0.05);
                it.remove();
            }
        }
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
        fly(world);
        LivingEntity target = getTarget();
        boolean hunting = target != null && target.isAlive();
        if (hunting && !greeted) {
            greeted = true;
            say("arrive");
        }
        if (hunting && --laugh <= 0 && act == Act.NONE) {
            say(random.nextBoolean() ? "laugh" : "taunt");
        }
        if (act == Act.NONE) {
            if (!hunting) {
                greeted &= alone < 30;
                return;
            }
            double far = distanceTo(target);
            if (form() == Form.PHANTOM) {   // it keeps its distance: nearer if its prey is far off, never close
                if (far > 26) {
                    getNavigation().startMovingTo(target, 1.0);
                } else if (far < 20) {
                    getNavigation().stop();
                }
                getLookControl().lookAt(target, 30f, 30f);
            }
            if (--wait > 0) {
                return;
            }
            boolean sees = getVisibilityCache().canSee(target);
            if (form() == Form.PHANTOM) {
                if (far < 7) {
                    begin(Act.BLINK);
                } else if (far < 44 && sees) {
                    begin(new Act[]{Act.ORBS, Act.ORBS, Act.GRASP, Act.STORM}[random.nextInt(4)]);
                } else if (far < 44) {
                    begin(Act.GRASP);   // hands come up through the ground: it need not see its prey
                } else {
                    wait = 10;
                }
            } else if (far < 5) {
                begin(new Act[]{Act.CLEAVE, Act.CLEAVE, Act.TAIL, Act.SMASH, Act.GUARD}[random.nextInt(5)]);
            } else if (far < 9) {
                begin(random.nextBoolean() ? Act.SMASH : Act.THROW);
            } else if (far < 40 && sees) {
                begin(Act.THROW);
            } else {
                wait = 10;
            }
            return;
        }
        int t = ++actTicks;
        getNavigation().stop();
        switch (act) {
            case ORBS -> {    // five orbs, one after another, each at where its prey is then
                if (target != null) {
                    lookAtEntity(target, 30f, 30f);
                }
                if (t >= 12 && t <= 36 && t % 6 == 0 && target != null) {
                    fire(target.getPos().add(0, target.getHeight() * 0.5, 0), 0, 0.9, 9f, false);
                    play(Sounds.effect("jester_orb"), 2f, 0.9f + random.nextFloat() * 0.3f);
                }
                if (t >= 44) {
                    begin(Act.NONE);
                }
            }
            case STORM -> {   // two fans of nine
                if (t < 14 && target != null) {
                    lookAtEntity(target, 30f, 30f);
                }
                if ((t == 14 || t == 26) && target != null) {
                    Vec3d to = target.getPos().add(0, target.getHeight() * 0.5, 0);
                    for (int i = -4; i <= 4; i++) {
                        fire(to, i * 0.14 + (t == 26 ? 0.07 : 0), 0.7, 8f, false);
                    }
                    play(Sounds.effect("jester_orb"), 3f, 0.7f);
                }
                if (t >= 40) {
                    begin(Act.NONE);
                }
            }
            case GRASP -> {   // three rings under its prey, and hands out of each most of a second later
                for (int i = 0; i < 3; i++) {
                    int marked = 6 + i * 9, rises = marked + 16;
                    if (t == marked && target != null) {
                        marks[i] = target.getPos();
                    }
                    Vec3d m = marks[i];
                    if (m == null) {
                        continue;
                    }
                    if (t >= marked && t < rises && t % 2 == 0) {
                        ring(world, m, 2.0, 14, t * 0.3);
                    }
                    if (t == rises) {
                        for (double h = 0; h < 4; h += 0.4) {
                            world.spawnParticles(ParticleTypes.DRAGON_BREATH, m.x, m.y + h, m.z, 8, 0.7, 0.1, 0.7, 0.01);
                        }
                        world.spawnParticles(ParticleTypes.WITCH, m.x, m.y + 1, m.z, 20, 0.8, 1, 0.8, 0);
                        world.playSound(null, m.x, m.y, m.z, Sounds.effect("jester_grasp"), SoundCategory.HOSTILE, 3f, 1f);
                        struck.clear();
                        for (LivingEntity e : victims(world, new Box(m.x - 2, m.y - 1, m.z - 2, m.x + 2, m.y + 4, m.z + 2))) {
                            if (hurt(e, 12, true)) {
                                e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 50, 3), this);   // held
                            }
                        }
                    }
                }
                if (t >= 46) {
                    begin(Act.NONE);
                }
            }
            case BLINK -> {   // a laugh, and it is somewhere else, a good way off
                if (t == 8) {
                    world.spawnParticles(ParticleTypes.DRAGON_BREATH, getX(), getY() + 1.7, getZ(), 50, 0.5, 1.4, 0.5, 0.03);
                    Vec3d from = target != null ? target.getPos() : getPos();
                    for (int tries = 0; tries < 16; tries++) {
                        double a = random.nextDouble() * Math.PI * 2, r = 14 + random.nextDouble() * 6;
                        BlockPos p = BlockPos.ofFloored(from.x + Math.cos(a) * r, from.y, from.z + Math.sin(a) * r);
                        for (int dy = 3; dy >= -3; dy--) {
                            BlockPos q = p.up(dy);
                            if (world.getBlockState(q.down()).isSolidBlock(world, q.down()) && world.isAir(q) && world.isAir(q.up()) && world.isAir(q.up(2)) && world.isAir(q.up(3))) {
                                requestTeleport(q.getX() + 0.5, q.getY(), q.getZ() + 0.5);
                                tries = 99;
                                break;
                            }
                        }
                    }
                    play(SoundEvents.ENTITY_ENDERMAN_TELEPORT, 2f, 0.6f);
                    world.spawnParticles(ParticleTypes.DRAGON_BREATH, getX(), getY() + 1.7, getZ(), 50, 0.5, 1.4, 0.5, 0.03);
                }
                if (t >= 16) {
                    begin(Act.NONE);
                    wait = 12;
                }
            }
            case CLEAVE -> {  // the axe drawn back for half a second, then swept across everything in front
                if (t < 10 && target != null) {
                    lookAtEntity(target, 30f, 30f);
                }
                if (t == 10) {
                    Vec3d way = flat(getRotationVec(1f));
                    for (int i = -3; i <= 3; i++) {
                        double a = i * 0.3;
                        Vec3d d = new Vec3d(way.x * Math.cos(a) - way.z * Math.sin(a), 0, way.x * Math.sin(a) + way.z * Math.cos(a));
                        world.spawnParticles(ParticleTypes.SWEEP_ATTACK, getX() + d.x * 3.5, getY() + 1.6, getZ() + d.z * 3.5, 1, 0, 0, 0, 0);
                    }
                    for (LivingEntity e : victims(world, getBoundingBox().expand(5, 1, 5))) {
                        Vec3d to = e.getPos().subtract(getPos());
                        if (to.horizontalLength() <= 5 && flat(to).dotProduct(way) > 0.3 && hurt(e, 16, false)) {
                            e.takeKnockback(0.9, -way.x, -way.z);
                            e.velocityModified = true;
                        }
                    }
                }
                if (t >= 22) {
                    begin(Act.NONE);
                }
            }
            case SMASH -> {   // the hammer: a ring on the ground where it will fall, most of a second ahead
                if (t == 2) {
                    Vec3d to = target != null ? target.getPos().subtract(getPos()) : getRotationVec(1f).multiply(4);
                    double far = Math.min(8, to.horizontalLength());
                    Vec3d way = flat(to);
                    aim = new Vec3d(getX() + way.x * far, target != null ? target.getY() : getY(), getZ() + way.z * far);
                }
                if (aim != null && t < 18 && t % 2 == 0) {
                    ring(world, aim, 3.5, 22, t * 0.2);
                }
                if (t == 18 && aim != null) {
                    world.spawnParticles(ParticleTypes.EXPLOSION, aim.x, aim.y + 0.5, aim.z, 3, 1, 0.2, 1, 0);
                    world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, aim.x, aim.y + 0.2, aim.z, 20, 1.5, 0.1, 1.5, 0.02);
                    world.playSound(null, aim.x, aim.y, aim.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.HOSTILE, 2f, 0.6f);
                    for (LivingEntity e : victims(world, Box.of(aim.add(0, 1, 0), 7, 4, 7))) {
                        if (e.getPos().subtract(aim).horizontalLength() <= 3.5 && hurt(e, 20, false)) {
                            e.setVelocity(e.getVelocity().x, 0.7, e.getVelocity().z);
                            e.velocityModified = true;
                        }
                    }
                }
                if (t >= 30) {
                    begin(Act.NONE);
                }
            }
            case THROW -> {   // the sword, thrown straight and fast; another is in its hand a moment later
                if (t < 12 && target != null) {
                    lookAtEntity(target, 30f, 30f);
                }
                if (t == 12) {
                    Vec3d to = target != null ? target.getPos().add(0, target.getHeight() * 0.5, 0) : getEyePos().add(getRotationVec(1f).multiply(10));
                    fire(to, 0, 1.4, 14f, true);
                    play(SoundEvents.ITEM_TRIDENT_THROW.value(), 2f, 0.7f);
                }
                if (t >= 26) {
                    begin(Act.NONE);
                }
            }
            case TAIL -> {    // crouches for half a second, then the tail goes all the way round
                if (t < 10 && t % 3 == 0) {
                    ring(world, getPos(), 4.5, 28, t * 0.2);
                }
                if (t == 10) {
                    for (int i = 0; i < 12; i++) {
                        double a = i * Math.PI / 6;
                        world.spawnParticles(ParticleTypes.SWEEP_ATTACK, getX() + Math.cos(a) * 3.5, getY() + 0.8, getZ() + Math.sin(a) * 3.5, 1, 0, 0, 0, 0);
                    }
                    for (LivingEntity e : victims(world, getBoundingBox().expand(4.5, 0.5, 4.5))) {
                        if (e.squaredDistanceTo(this) <= 4.5 * 4.5 + 1 && hurt(e, 13, false)) {
                            Vec3d away = flat(e.getPos().subtract(getPos()));
                            e.setVelocity(away.x * 1.3, 0.45, away.z * 1.3);
                            e.velocityModified = true;
                        }
                    }
                }
                if (t >= 24) {
                    begin(Act.NONE);
                }
            }
            case GUARD -> {   // two seconds behind its shield
                if (t >= 40) {
                    begin(Act.NONE);
                    wait = 8;
                }
            }
            default -> begin(Act.NONE);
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
            heal(4f);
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

    /** Tanky: it takes less the more it has grown, and a fifth of a blow from the front while its shield is up. */
    @Override
    public boolean damage(DamageSource source, float amount) {
        if (source.isIn(net.minecraft.registry.tag.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.damage(source, amount);
        }
        if (act == Act.GUARD && source.getAttacker() != null) {
            amount *= 0.2f;
            play(SoundEvents.ITEM_SHIELD_BLOCK, 1.5f, 0.8f);
        }
        return super.damage(source, (float) (amount / grownHealth));
    }
}
