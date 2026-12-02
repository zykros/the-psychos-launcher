package zavi.psychonether;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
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
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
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
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Every demon in the mod, from the imp to the Abyssal Primordial. What
 * kind it is comes from its Rank; the skills below are switched on by
 * rank.
 *
 * The skills are this mod's own take on ideas from the story the pack is
 * built around: Black Flame, Black Lightning, Shadow Motion, a demon
 * lord's crushing aura, gravity, summoning lesser demons, and for the
 * Primordial alone the Abyss Cannon and Hellfire.
 */
public class DemonEntity extends HostileEntity {
    private static final TrackedData<Boolean> CASTING = DataTracker.registerData(DemonEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    public static final Identifier GROWN = Identifier.of(PsychoNether.ID, "grown");
    /** How near a player must be to count as fighting a demon. */
    public static final int RANGE = 48;

    public enum Cast { NONE, LIGHTNING, SLAM, SUMMON, CANNON, HELLFIRE }

    public final Rank rank;
    private final ServerBossBar bar;
    private Cast cast = Cast.NONE;
    private int castTicks, wait = 40, barrage, lastHurt, alone, rising, phase = 1, voiceWait;
    private boolean greeted;
    /** Placed here on purpose (a building's guardian, something summoned): it stays for ever. One that merely wandered in may wander off. */
    private boolean rooted;
    private final List<Vec3d> marks = new ArrayList<>();
    private Vec3d aim;
    private final Set<UUID> burned = new HashSet<>();
    /** How many times its ordinary health and damage this demon has grown to. */
    private double grownHealth = 1, power = 1;

    public DemonEntity(EntityType<? extends DemonEntity> type, World world, Rank rank) {
        super(type, world);
        this.rank = rank;
        this.experiencePoints = rank.xp;
        this.bar = rank.bar() ? new ServerBossBar(getDisplayName(), rank.kind == Rank.Kind.BOSS ? BossBar.Color.PURPLE : BossBar.Color.RED,
                rank.kind == Rank.Kind.BOSS ? BossBar.Style.NOTCHED_6 : BossBar.Style.PROGRESS) : null;
        if (bar != null && rank.kind == Rank.Kind.BOSS) {
            bar.setDarkenSky(true);
            bar.setThickenFog(true);
        }
    }

    public static DefaultAttributeContainer.Builder attributes(Rank rank) {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, rank.health)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, rank.damage)
                .add(EntityAttributes.GENERIC_ARMOR, rank.armor)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, rank.speed)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, rank.bar() ? 48 : 32)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, rank.kind == Rank.Kind.BOSS ? 1.0 : rank.kind == Rank.Kind.MINI_BOSS ? 0.7 : 0.0);
    }

    /** Demons spawn in the dark and in the light alike (the Nether is never dark enough for ordinary monsters' rule). */
    public static boolean canSpawn(EntityType<DemonEntity> type, ServerWorldAccess world, SpawnReason reason, BlockPos pos, net.minecraft.util.math.random.Random random) {
        return world.getDifficulty() != Difficulty.PEACEFUL && canMobSpawn(type, world, reason, pos, random);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(CASTING, false);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1.0, false));
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 12f));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this, DemonEntity.class));
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    /** Whether its arms are raised for a spell (the player's game draws that). */
    public boolean isCasting() {
        return dataTracker.get(CASTING);
    }

    public Cast casting() {
        return cast;
    }

    public int phase() {
        return phase;
    }

    public double power() {
        return power;
    }

    public double grownHealth() {
        return grownHealth;
    }

    // ---- what it is ----

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return !rooted && super.canImmediatelyDespawn(distanceSquared);
    }

    @Override
    public boolean cannotDespawn() {
        return rooted || super.cannotDespawn();
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource damageSource) {
        return false; // they have wings
    }

    @Override
    public boolean canHaveStatusEffect(StatusEffectInstance effect) {
        RegistryEntry<net.minecraft.entity.effect.StatusEffect> type = effect.getEffectType();
        return type != StatusEffects.WITHER && (rank.kind == Rank.Kind.MOB || (type != StatusEffects.SLOWNESS && type != StatusEffects.POISON)) && super.canHaveStatusEffect(effect);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return rank == Rank.IMP ? SoundEvents.ENTITY_VEX_AMBIENT : rank.kind == Rank.Kind.BOSS ? SoundEvents.ENTITY_WITHER_AMBIENT : SoundEvents.ENTITY_WITHER_SKELETON_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return rank == Rank.IMP ? SoundEvents.ENTITY_VEX_HURT : rank.kind == Rank.Kind.BOSS ? SoundEvents.ENTITY_WITHER_HURT : SoundEvents.ENTITY_WITHER_SKELETON_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return rank == Rank.IMP ? SoundEvents.ENTITY_VEX_DEATH : rank.kind == Rank.Kind.BOSS ? SoundEvents.ENTITY_WITHER_DEATH : SoundEvents.ENTITY_WITHER_SKELETON_DEATH;
    }

    @Override
    public float getSoundPitch() {
        return rank == Rank.IMP ? 1.5f : rank == Rank.SHADE ? 0.6f : rank.kind == Rank.Kind.MOB ? 0.8f : 0.55f;
    }

    @Override
    public void onStartedTrackingBy(ServerPlayerEntity player) {
        super.onStartedTrackingBy(player);
        if (bar != null) {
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
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("Phase", phase);
        nbt.putBoolean("Greeted", greeted);
        nbt.putBoolean("Rooted", rooted);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        phase = Math.max(1, Math.min(3, nbt.getInt("Phase")));
        greeted = nbt.getBoolean("Greeted");
        rooted = nbt.getBoolean("Rooted");
        if (bar != null && hasCustomName()) {
            bar.setName(getDisplayName());
        }
    }

    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        if (rank.bar() && reason != SpawnReason.NATURAL && reason != SpawnReason.CHUNK_GENERATION) {
            rooted = true;
            setPersistent();
        }
        return super.initialize(world, difficulty, reason, data);
    }

    /** Called when the altar brings the Primordial up: it cannot be hurt while it rises. */
    public void rise(int ticks) {
        rising = ticks;
        greeted = true;
        speak("arrive", true);
    }

    /**
     * Says its line for a moment, in Japanese, if it has one. The great
     * demons always speak (and what they said is shown, translated, to
     * the players near); the lesser ones only now and then, or a pack of
     * imps would never be quiet. Returns whether it spoke.
     */
    public boolean speak(String moment, boolean always) {
        SoundEvent line = Sounds.voice(rank, moment);
        if (line == null || (voiceWait > 0 && !always) || (!always && !rank.bar() && random.nextInt(5) >= 2)) {
            return false;
        }
        voiceWait = rank.bar() ? 50 : 160;
        getWorld().playSound(null, getX(), getEyeY(), getZ(), line, SoundCategory.VOICE, rank.bar() ? 2.5f : 1.2f, 1f);
        if (rank.bar() && getWorld() instanceof ServerWorld world) {
            Text said = Text.literal(rank.title + ": ").formatted(Formatting.DARK_PURPLE)
                    .append(Text.translatable("subtitles." + PsychoNether.ID + ".voice." + rank.id + "." + moment + ".said").formatted(Formatting.LIGHT_PURPLE));
            for (ServerPlayerEntity p : world.getPlayers()) {
                if (p.squaredDistanceTo(this) <= 40 * 40) {
                    p.sendMessage(said, true);
                }
            }
        }
        return true;
    }

    private void effect(String name, float volume) {
        SoundEvent sound = Sounds.effect(name);
        if (sound != null) {
            getWorld().playSound(null, getX(), getY(), getZ(), sound, SoundCategory.HOSTILE, volume, 1f);
        }
    }

    @Override
    public void onDeath(DamageSource source) {
        if (!getWorld().isClient) {
            speak("death", true);
        }
        super.onDeath(source);
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (rising > 0 && !source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        boolean hurt = super.damage(source, source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY) ? amount : (float) (amount / grownHealth));
        if (hurt) {
            lastHurt = age;
        }
        return hurt;
    }

    // ---- every tick ----

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world)) {
            return;
        }
        if (bar != null) {
            bar.setPercent(Math.max(0f, Math.min(1f, getHealth() / getMaxHealth())));
        }
        if (rising > 0) {
            rising--;
            world.spawnParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY() + getHeight() / 2, getZ(), 12, 0.5, 1.0, 0.5, 0.05);
        }
        if (voiceWait > 0) {
            voiceWait--;
        }
        if (!greeted && getTarget() instanceof PlayerEntity && rising <= 0) {
            greeted = true;
            speak("arrive", rank.bar());
        }
        if (age % 4 == 0) {
            aura(world);
        }
        if (age % 20 == 0) {
            everySecond(world);
        }
        if (rank.kind == Rank.Kind.BOSS) {
            int now = getHealth() < getMaxHealth() / 3 ? 3 : getHealth() < getMaxHealth() * 2 / 3 ? 2 : 1;
            if (now > phase) {
                nextPhase(world, now);
            }
        }
        if (barrage > 0 && age % 6 == 0 && getTarget() != null) {
            barrage--;
            flame(getTarget(), 0.6);
        }
        if (cast != Cast.NONE) {
            castTicks++;
            switch (cast) {
                case LIGHTNING -> lightning(world);
                case SLAM -> slam(world);
                case SUMMON -> summon(world);
                case CANNON -> cannon(world);
                case HELLFIRE -> hellfire(world);
                default -> { }
            }
            return;
        }
        LivingEntity target = getTarget();
        if (wait > 0) {
            wait--;
        } else if (target != null && target.isAlive() && rising <= 0) {
            choose(world, target);
        }
    }

    /** For the tests: a tick of the skills alone, for a demon whose own mind is switched off. */
    public void tickSkillsForTest() {
        age++;
        mobTick();
    }

    /** The demonic aura that pours off it: more of it the higher the rank. */
    private void aura(ServerWorld world) {
        int much = rank.kind == Rank.Kind.BOSS ? 7 : rank.kind == Rank.Kind.MINI_BOSS ? 4 : rank == Rank.GREATER ? 2 : 1;
        double w = getWidth() * 0.6, h = getHeight();
        world.spawnParticles(rank == Rank.IMP || rank == Rank.LESSER ? Bolts.CRIMSON : rank == Rank.KNIGHT ? Bolts.DARK : Bolts.VIOLET,
                getX(), getY() + h * 0.5, getZ(), much, w, h * 0.35, w, 0);
        if (rank.kind != Rank.Kind.MOB) {
            world.spawnParticles(Bolts.DARK, getX(), getY() + 0.2, getZ(), much, w * 1.6, 0.1, w * 1.6, 0);
            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + h, getZ(), 1, w, 0.2, w, 0.01);
        }
        if (rank == Rank.SHADE) {
            world.spawnParticles(ParticleTypes.SMOKE, getX(), getY() + h * 0.5, getZ(), 2, w, h * 0.3, w, 0.005);
        }
    }

    private void everySecond(ServerWorld world) {
        Settings s = PsychoNether.settings();
        double strongest = 0;
        boolean anyone = false;
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (!p.isAlive() || p.isSpectator() || p.isCreative() || p.squaredDistanceTo(this) > RANGE * RANGE) {
                continue;
            }
            anyone = true;
            double ep = Tensura.ep(p);
            strongest = Math.max(strongest, ep);
            if (rank.haki() && s.fearAura && p.squaredDistanceTo(this) <= 18 * 18) {
                weighOn(p, ep);
            }
        }
        if (s.growWithPower) {
            see(anyone, Settings.factors(strongest, rank.ep, s.healthPerDoubling, s.damagePerDoubling, s.most));
        }
        if (rank.regenerates() && age - lastHurt > 100 && getHealth() < getMaxHealth()) {
            heal(rank.lord() ? 4f : rank.colour() ? 3f : 2f);
        }
    }

    /**
     * The aura of something far stronger than you. With Tensura, how hard
     * it weighs depends on the player's EP against the demon's: under a
     * tenth of it and they can barely move or see; under half and they are
     * slowed; anyone stronger shrugs it off. Without Tensura it only slows.
     */
    private void weighOn(ServerPlayerEntity p, double ep) {
        boolean tensura = Tensura.present();
        if (tensura && ep >= rank.ep * 0.5) {
            return;
        }
        if (tensura && ep < rank.ep * 0.1) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 80, 0, true, false), this);
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1, true, false), this);
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 60, 1, true, false), this);
            p.sendMessage(Text.literal("The " + rank.title + "'s aura crushes you.").formatted(Formatting.DARK_PURPLE), true);
        } else {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 0, true, false), this);
            if (tensura) {
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 60, 0, true, false), this);
            }
        }
    }

    /**
     * One second of growing with the players near: only upwards while
     * anybody is there, and back to its ordinary self after half a minute
     * alone. Returns whether it grew. (Public for the tests.)
     */
    public boolean see(boolean anyone, Settings.Factors want) {
        if (!anyone) {
            if (++alone == 30) {
                grow(new Settings.Factors(1, 1));
            }
            return false;
        }
        alone = 0;
        if (want.health() >= grownHealth + 0.05 || want.damage() >= power + 0.05) {
            grow(new Settings.Factors(Math.max(want.health(), grownHealth), Math.max(want.damage(), power)));
            if (rank.bar()) {
                tell(Text.literal("☠ The " + rank.title + " rises to meet your power: health ×" + Math.round(grownHealth * 10) / 10.0
                        + ", damage ×" + Math.round(power * 10) / 10.0 + ".").formatted(Formatting.DARK_PURPLE));
            }
            return true;
        }
        return false;
    }

    private void grow(Settings.Factors f) {
        // "More health" is done by taking that many times less damage (see damage()), not by raising the health
        // itself: the game will not let anything have more than 1024, which a grown boss would pass at once.
        modifier(EntityAttributes.GENERIC_MAX_HEALTH, 1);   // (clears what versions before 1.3.0 left on a saved demon)
        modifier(EntityAttributes.GENERIC_ATTACK_DAMAGE, f.damage());
        grownHealth = f.health();
        power = f.damage();
    }

    private void modifier(RegistryEntry<EntityAttribute> attribute, double times) {
        EntityAttributeInstance instance = getAttributeInstance(attribute);
        if (instance != null) {
            instance.removeModifier(GROWN);
            if (times > 1) {
                instance.addPersistentModifier(new EntityAttributeModifier(GROWN, times - 1, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
    }

    private void tell(Text text) {
        if (getWorld() instanceof ServerWorld world) {
            for (ServerPlayerEntity p : world.getPlayers()) {
                if (p.squaredDistanceTo(this) <= RANGE * RANGE) {
                    p.sendMessage(text, false);
                }
            }
        }
    }

    private float hit(double times) {
        return (float) (rank.damage * times * power);
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        getWorld().playSound(null, getX(), getY(), getZ(), sound, SoundCategory.HOSTILE, volume, pitch);
    }

    // ---- skills ----

    /** Picks what to do next against a target. */
    private void choose(ServerWorld world, LivingEntity target) {
        double far = Math.sqrt(squaredDistanceTo(target));
        boolean sees = canSee(target);
        List<Runnable> can = new ArrayList<>();
        if (rank.blackFlame() && sees && far > 3) {
            can.add(() -> {
                barrage = rank.lord() ? 4 : rank.colour() ? 3 : rank == Rank.ARCH ? 2 : 0;
                speak("flame", false);
                flame(target, 0.8);
            });
        }
        if (rank.blackLightning() && far < 28) {
            can.add(() -> begin(Cast.LIGHTNING));
        }
        if (rank.shadowMotion() && far > 5 && far < 40) {
            can.add(() -> shadowMotion(world, target));
        }
        if (rank.gravity() && far < 7) {
            can.add(() -> begin(Cast.SLAM));
            can.add(() -> begin(Cast.SLAM)); // twice as likely when somebody is close
        }
        if (rank.summons() && demonsNear(world) < 8 && random.nextInt(3) == 0) {
            can.add(() -> begin(Cast.SUMMON));
        }
        if (rank.cannon() && sees && far > 4) {
            can.add(() -> begin(Cast.CANNON));
        }
        if (rank.hellfire() && phase >= (rank.lord() ? 3 : 2) && far < 14) {
            can.add(() -> begin(Cast.HELLFIRE));
            can.add(() -> begin(Cast.HELLFIRE));
        }
        if (can.isEmpty()) {
            wait = 20;
            return;
        }
        can.get(random.nextInt(can.size())).run();
        int rest = switch (rank) {
            case IMP -> 70;
            case SHADE -> 60;
            case LESSER -> 60;
            case GREATER -> 50;
            case KNIGHT -> 60;
            case ARCH -> 40;
            case PRIMORDIAL -> phase >= 3 ? 20 : phase == 2 ? 30 : 40;
            default -> phase >= 2 ? 30 : 40;   // the seven colours
        };
        wait = rest + random.nextInt(rest / 2 + 1);
    }

    /** Starts a skill that takes time (for the tests too). */
    public void begin(Cast what) {
        if (what == Cast.NONE) {
            end();
            return;
        }
        cast = what;
        castTicks = 0;
        marks.clear();
        burned.clear();
        aim = null;
        dataTracker.set(CASTING, what != Cast.SLAM);
        LivingEntity target = getTarget();
        switch (what) {
            case LIGHTNING -> {
                if (target != null) {
                    marks.add(target.getPos());
                    for (int i = rank.lord() ? 3 : rank.colour() ? 2 : rank == Rank.ARCH ? 1 : 0; i > 0; i--) {
                        marks.add(target.getPos().add((random.nextDouble() - 0.5) * 9, 0, (random.nextDouble() - 0.5) * 9));
                    }
                }
                sound(SoundEvents.BLOCK_BEACON_POWER_SELECT, 1.2f, 0.5f);
                speak("lightning", false);
            }
            case SLAM -> {
                setVelocity(getVelocity().x, 0.85, getVelocity().z);
                velocityDirty = true;
                if (!speak("slam", false)) {
                    sound(SoundEvents.ENTITY_RAVAGER_ROAR, 1.2f, 0.6f);
                }
            }
            case SUMMON -> {
                effect("summon", 1.5f);
                speak("summon", false);
            }
            case CANNON -> {
                effect("cannon_charge", 2.5f);
                speak("cannon", false);
            }
            case HELLFIRE -> {
                effect("hellfire", 2.5f);
                speak("hellfire", false);
            }
            default -> { }
        }
    }

    private void end() {
        cast = Cast.NONE;
        castTicks = 0;
        dataTracker.set(CASTING, false);
    }

    /** Black Flame: a bolt of dark fire that burns and withers. */
    private void flame(LivingEntity target, double times) {
        Vec3d from = getEyePos();
        Vec3d at = target.getPos().add(0, target.getHeight() * 0.5, 0).add(target.getVelocity().multiply(4))
                .add((random.nextDouble() - 0.5) * 0.6, (random.nextDouble() - 0.5) * 0.4, (random.nextDouble() - 0.5) * 0.6);
        Bolts.fire(this, from, at, hit(times));
        swingHand(net.minecraft.util.Hand.MAIN_HAND);
    }

    /** Black Lightning: the ground is marked for a second, then struck. Step off the mark. */
    private void lightning(ServerWorld world) {
        for (Vec3d mark : marks) {
            for (int i = 0; i < 6; i++) {
                double a = random.nextDouble() * Math.PI * 2;
                world.spawnParticles(Bolts.DARK, mark.x + Math.cos(a) * 2.6, mark.y + 0.15, mark.z + Math.sin(a) * 2.6, 1, 0, 0, 0, 0);
            }
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, mark.x, mark.y + 0.3, mark.z, 2, 1.2, 0.1, 1.2, 0.02);
        }
        if (castTicks < 22) {
            return;
        }
        for (Vec3d mark : marks) {
            LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(world);
            if (bolt != null) {
                bolt.refreshPositionAfterTeleport(mark);
                bolt.setCosmetic(true);
                world.spawnEntity(bolt);
            }
            world.spawnParticles(Bolts.DARK, mark.x, mark.y + 3, mark.z, 60, 0.3, 3, 0.3, 0);
            world.playSound(null, mark.x, mark.y, mark.z, Sounds.effect("lightning"), SoundCategory.HOSTILE, 2f, 1f);
            for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, Box.of(mark, 5.4, 6, 5.4), e -> e.isAlive() && !(e instanceof DemonEntity) && !e.isSpectator())) {
                if (e.squaredDistanceTo(mark.x, e.getY(), mark.z) <= 2.7 * 2.7) {
                    e.damage(getDamageSources().indirectMagic(this, this), hit(1.2));
                }
            }
        }
        end();
    }

    /** Shadow Motion: gone, and behind you. */
    private void shadowMotion(ServerWorld world, LivingEntity target) {
        Vec3d behind = target.getPos().subtract(target.getRotationVec(1f).multiply(1, 0, 1).normalize().multiply(2.2));
        Vec3d was = getPos();
        world.spawnParticles(ParticleTypes.LARGE_SMOKE, was.x, was.y + getHeight() / 2, was.z, 20, 0.3, 0.8, 0.3, 0.01);
        if (teleport(behind.x, target.getY(), behind.z, false)) {
            speak("shadow", false);
            world.playSound(null, was.x, was.y, was.z, SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.HOSTILE, 1f, 0.5f);
            sound(SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1f, 0.5f);
            world.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + getHeight() / 2, getZ(), 20, 0.3, 0.8, 0.3, 0.01);
            lookAtEntity(target, 180f, 90f);
        }
    }

    /** Gravity: it leaps, and where it lands everything near is thrown into the air. */
    private void slam(ServerWorld world) {
        for (int i = 0; i < 10; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            world.spawnParticles(Bolts.CRIMSON, getX() + Math.cos(a) * 6, getY() + 0.2, getZ() + Math.sin(a) * 6, 1, 0, 0, 0, 0);
        }
        if (castTicks < 12 || (!isOnGround() && castTicks < 40)) {
            return;
        }
        world.spawnParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.5, getZ(), 12, 3, 0.2, 3, 0);
        world.spawnParticles(Bolts.DARK, getX(), getY() + 0.3, getZ(), 120, 3.5, 0.2, 3.5, 0);
        effect("slam", 2f);
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(6, 3, 6), e -> e.isAlive() && !(e instanceof DemonEntity) && !e.isSpectator())) {
            if (e.squaredDistanceTo(this) <= 36 && e.damage(getDamageSources().mobAttack(this), hit(1.4))) {
                e.addVelocity(0, 1.0, 0);
                e.velocityModified = true;
                e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1), this);
            }
        }
        end();
    }

    private int demonsNear(ServerWorld world) {
        return world.getEntitiesByClass(DemonEntity.class, getBoundingBox().expand(24), e -> e.isAlive() && e != this).size();
    }

    /** Summon: lesser demons answer their master. */
    private void summon(ServerWorld world) {
        getNavigation().stop();
        world.spawnParticles(ParticleTypes.REVERSE_PORTAL, getX(), getY() + 0.3, getZ(), 10, 2, 0.2, 2, 0.02);
        if (castTicks < 30) {
            return;
        }
        Rank[] who = rank.lord() ? (phase >= 2 ? new Rank[]{Rank.LESSER, Rank.LESSER, Rank.GREATER} : new Rank[]{Rank.LESSER, Rank.IMP, Rank.IMP})
                : rank.colour() ? new Rank[]{Rank.LESSER, Rank.IMP, Rank.IMP} : new Rank[]{Rank.IMP, Rank.IMP, Rank.IMP};
        for (Rank r : who) {
            DemonEntity d = PsychoNether.type(r).create(world);
            if (d == null) {
                continue;
            }
            double a = random.nextDouble() * Math.PI * 2, far = 2 + random.nextDouble() * 2;
            d.refreshPositionAndAngles(getX() + Math.cos(a) * far, getY() + 0.2, getZ() + Math.sin(a) * far, random.nextFloat() * 360, 0);
            if (!world.isSpaceEmpty(d)) {
                d.refreshPositionAndAngles(getX(), getY() + 0.2, getZ(), 0, 0);
            }
            d.initialize(world, world.getLocalDifficulty(d.getBlockPos()), SpawnReason.MOB_SUMMONED, null);
            d.setTarget(getTarget());
            world.spawnEntity(d);
            world.spawnParticles(ParticleTypes.LARGE_SMOKE, d.getX(), d.getY() + 0.5, d.getZ(), 15, 0.3, 0.5, 0.3, 0.01);
        }
        end();
    }

    /**
     * Abyss Cannon: it takes aim for a second and a half, a line of light
     * showing where, then fires straight down it. Get out of the line.
     */
    private void cannon(ServerWorld world) {
        getNavigation().stop();
        LivingEntity target = getTarget();
        if (castTicks <= 26 && target != null) {
            aim = target.getPos().add(0, target.getHeight() * 0.5, 0);
            lookAtEntity(target, 30f, 30f);
        }
        if (aim == null) {
            end();
            return;
        }
        Vec3d from = getEyePos(), way = aim.subtract(from).normalize();
        HitResult wall = world.raycast(new RaycastContext(from, from.add(way.multiply(36)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this));
        double reach = wall.getType() == HitResult.Type.MISS ? 36 : wall.getPos().distanceTo(from);
        if (castTicks < 38) {
            for (double d = 1; d < reach; d += 0.5) {
                Vec3d at = from.add(way.multiply(d));
                world.spawnParticles(Bolts.VIOLET, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0);
            }
            world.spawnParticles(ParticleTypes.REVERSE_PORTAL, from.x, from.y, from.z, 6, 0.3, 0.3, 0.3, 0.1);
            return;
        }
        effect("cannon_fire", 3f);
        Set<LivingEntity> struck = new HashSet<>();
        for (double d = 1; d < reach; d += 1.0) {
            Vec3d at = from.add(way.multiply(d));
            if (((int) d) % 2 == 0) {
                world.spawnParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
            world.spawnParticles(Bolts.DARK, at.x, at.y, at.z, 4, 0.3, 0.3, 0.3, 0);
            struck.addAll(world.getEntitiesByClass(LivingEntity.class, Box.of(at, 3.2, 3.2, 3.2), e -> e.isAlive() && !(e instanceof DemonEntity) && !e.isSpectator()));
        }
        for (LivingEntity e : struck) {
            if (e.damage(getDamageSources().indirectMagic(this, this), hit(2.2))) {
                e.takeKnockback(1.5, -way.x, -way.z);
                e.velocityModified = true;
            }
        }
        end();
    }

    /** Hellfire: a ring of fire runs out along the ground from it. Jump it. */
    private void hellfire(ServerWorld world) {
        getNavigation().stop();
        double r = castTicks * 0.28;
        int points = (int) (r * 5) + 8;
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            double x = getX() + Math.cos(a) * r, z = getZ() + Math.sin(a) * r;
            world.spawnParticles(i % 2 == 0 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME, x, getY() + 0.25, z, 1, 0.05, 0.15, 0.05, 0.005);
        }
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(r + 1, 2, r + 1), e -> e.isAlive() && !(e instanceof DemonEntity) && !e.isSpectator())) {
            double far = Math.sqrt(e.squaredDistanceTo(getX(), e.getY(), getZ()));
            if (Math.abs(far - r) < 0.8 && Math.abs(e.getY() - getY()) < 1.1 && burned.add(e.getUuid())
                    && e.damage(getDamageSources().indirectMagic(this, this), hit(1.0))) {
                e.setOnFireFor(5);
            }
        }
        if (castTicks >= 50) {
            end();
        }
    }

    /** The Primordial at two thirds and one third of its health: it stops holding back. */
    private void nextPhase(ServerWorld world, int now) {
        phase = now;
        rising = 40;
        sound(SoundEvents.ENTITY_WARDEN_ROAR, 2f, 0.6f);
        speak(now == 2 ? "phase2" : "phase3", true);
        world.spawnParticles(Bolts.VIOLET, getX(), getY() + getHeight() / 2, getZ(), 200, 4, 2, 4, 0);
        tell(Text.literal(now == 2 ? "☠ The " + rank.title + " sheds its restraint." : rank.lord() ? "☠ The Abyss answers its master. Hellfire!" : "☠ The " + rank.title + " holds nothing back.").formatted(Formatting.DARK_PURPLE, Formatting.BOLD));
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, getBoundingBox().expand(8), e -> e.isAlive() && !(e instanceof DemonEntity) && !e.isSpectator())) {
            Vec3d away = e.getPos().subtract(getPos());
            e.takeKnockback(2.0, -away.x, -away.z);
            e.velocityModified = true;
        }
        if (rank.summons() && demonsNear(world) < 10) {
            begin(Cast.SUMMON);
        } else {
            begin(now >= 3 && rank.hellfire() ? Cast.HELLFIRE : rank.blackLightning() ? Cast.LIGHTNING : Cast.NONE);
        }
    }

    @Override
    public boolean isPersistent() {
        return rooted || super.isPersistent();
    }

    /** Whether the world it stands in lets it be (used by spawn eggs and structures alike). */
    @Override
    public boolean canSpawn(WorldAccess world, SpawnReason reason) {
        return true;
    }
}
