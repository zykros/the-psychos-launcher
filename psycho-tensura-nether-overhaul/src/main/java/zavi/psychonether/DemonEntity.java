package zavi.psychonether;

import net.minecraft.entity.Entity;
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
 * Primordial alone the Abyss Cannon and Hellfire. Each of the seven
 * colours also has a skill of its own, and borrows another's once it is
 * hurt (see Rank.from).
 */
public class DemonEntity extends HostileEntity {
    private static final TrackedData<Boolean> CASTING = DataTracker.registerData(DemonEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    /** Which of the seven colours it serves: 0 for none, else its place in Rank.COLOURS plus one. The player's game is told, to colour it. */
    private static final TrackedData<Integer> FACTION = DataTracker.registerData(DemonEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public static final Identifier SWORN_DAMAGE = Identifier.of(PsychoNether.ID, "faction_damage"), SWORN_ARMOUR = Identifier.of(PsychoNether.ID, "faction_armour"),
            SWORN_SPEED = Identifier.of(PsychoNether.ID, "faction_speed");
    /** The seven factions' names in the names file, and the colour each one's demons are washed in (red, green, blue). */
    public static final String[] FACTIONS = {"violet", "verdant", "azure", "amber", "pearl", "onyx", "crimson"};
    public static final int[] TINTS = {0xB98CFF, 0x8CE07A, 0x8CC8FF, 0xFFC864, 0xFFE6F2, 0x6E6E82, 0xFF7A7A};
    public static final Identifier GROWN = Identifier.of(PsychoNether.ID, "grown");
    /** How near a player must be to count as fighting a demon. */
    public static final int RANGE = 48;

    public enum Cast { NONE, LIGHTNING, SLAM, SUMMON, CANNON, HELLFIRE, SIPHON, MIASMA, FROST, METEOR, WHEEL, VOID, RUSH }

    public final Rank rank;
    private final ServerBossBar bar;
    private Cast cast = Cast.NONE;
    private int castTicks, wait = 40, barrage, lastHurt, alone, rising, phase = 1, voiceWait;
    private boolean greeted;
    /** Placed here on purpose (a building's guardian, something summoned): it stays for ever. One that merely wandered in may wander off. */
    private boolean rooted;
    private final List<Vec3d> marks = new ArrayList<>();
    private Vec3d aim, from;
    /** Whom a Soul Siphon holds; how many times a Crimson Flash has struck; which way the Wheel started. */
    private LivingEntity held;
    private int dashes;
    private double wheel;
    /** Meteors on their way down: where, and at which tick of the cast each lands. */
    private final List<double[]> falls = new ArrayList<>();
    /** Clouds of miasma left on the ground: where, and until when (by this demon's age). */
    private final List<double[]> clouds = new ArrayList<>();
    private final Set<UUID> burned = new HashSet<>();
    /** How many times its ordinary health and damage this demon has grown to. */
    private double grownHealth = 1, power = 1;

    public DemonEntity(EntityType<? extends DemonEntity> type, World world, Rank rank) {
        super(type, world);
        this.rank = rank;
        this.experiencePoints = rank.xp;
        for (int i = 0; i < Rank.COLOURS.length; i++) {
            if (Rank.COLOURS[i] == rank) {
                dataTracker.set(FACTION, i + 1);   // a colour is the head of its own faction
            }
        }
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
        builder.add(FACTION, 0);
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

    // ---- whom it serves ----

    /** Which colour it serves: 0 for none, else that colour's place in Rank.COLOURS plus one. */
    public int faction() {
        return dataTracker.get(FACTION);
    }

    /** Whether it is a follower of one of the colours (the colours themselves are not: they are who is followed). */
    public boolean sworn() {
        return faction() > 0 && !rank.colour() && !rank.lord();
    }

    /**
     * Swears it to a colour (1 to 7), or to none (0). A follower carries its colour's name and wash, hits with its
     * colour's touch (see tryAttack) and has its colour's build: Azure and Pearl are armoured, Amber and Crimson
     * hit harder, Onyx and Crimson are quick. The colours themselves and the lord cannot be sworn to anyone.
     */
    public void setFaction(int faction) {
        if (rank.colour() || rank.lord()) {
            return;
        }
        int f = Math.max(0, Math.min(Rank.COLOURS.length, faction));
        dataTracker.set(FACTION, f);
        build(EntityAttributes.GENERIC_ATTACK_DAMAGE, SWORN_DAMAGE, f == 4 ? 0.25 : f == 7 ? 0.1 : 0, EntityAttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        build(EntityAttributes.GENERIC_ARMOR, SWORN_ARMOUR, f == 3 ? 4 : f == 5 ? 8 : 0, EntityAttributeModifier.Operation.ADD_VALUE);
        build(EntityAttributes.GENERIC_MOVEMENT_SPEED, SWORN_SPEED, f == 6 ? 0.2 : f == 7 ? 0.15 : 0, EntityAttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        if (bar != null && !hasCustomName()) {
            bar.setName(getDisplayName());
        }
    }

    private void build(RegistryEntry<EntityAttribute> attribute, Identifier id, double value, EntityAttributeModifier.Operation how) {
        EntityAttributeInstance has = getAttributeInstance(attribute);
        if (has != null) {
            has.removeModifier(id);
            if (value != 0) {
                has.addTemporaryModifier(new EntityAttributeModifier(id, value, how));
            }
        }
    }

    /** A follower is called by its colour: a "Crimson Shade". */
    @Override
    protected Text getDefaultName() {
        return sworn() ? Text.translatable("faction.psycho_nether.follower", Text.translatable("faction.psycho_nether." + FACTIONS[faction() - 1]), super.getDefaultName())
                : super.getDefaultName();
    }

    /**
     * A follower's blow carries its colour's touch: Violet withers and drinks, Verdant poisons, Azure chills,
     * Amber throws, Pearl weakens, Onyx blinds, Crimson burns. Only what it struck is touched.
     */
    @Override
    public boolean tryAttack(Entity target) {
        boolean hit = super.tryAttack(target);
        if (hit && sworn() && target instanceof LivingEntity victim && !(victim instanceof DemonEntity)) {
            switch (faction()) {
                case 1 -> {
                    victim.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, 80, 0), this);
                    heal(2);
                }
                case 2 -> victim.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON, 100, 0), this);
                case 3 -> {
                    victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1), this);
                    victim.setFrozenTicks(Math.max(victim.getFrozenTicks(), 160));
                }
                case 4 -> {
                    victim.takeKnockback(0.9, getX() - victim.getX(), getZ() - victim.getZ());
                    victim.velocityModified = true;
                }
                case 5 -> victim.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 100, 0), this);
                case 6 -> victim.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 70, 0), this);
                case 7 -> victim.setOnFireFor(4);
                default -> { }
            }
        }
        return hit;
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
        nbt.putInt("Faction", faction());
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        phase = Math.max(1, Math.min(3, nbt.getInt("Phase")));
        greeted = nbt.getBoolean("Greeted");
        rooted = nbt.getBoolean("Rooted");
        setFaction(nbt.getInt("Faction"));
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
        if (!clouds.isEmpty()) {
            clouds(world);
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
                case SIPHON -> siphon(world);
                case MIASMA -> miasma(world);
                case FROST -> frost(world);
                case METEOR -> meteor(world);
                case WHEEL -> wheel(world);
                case VOID -> collapse(world);
                case RUSH -> rush(world);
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
        world.spawnParticles(sworn() ? Bolts.FACTION[faction() - 1] : rank == Rank.IMP || rank == Rank.LESSER ? Bolts.CRIMSON : rank == Rank.KNIGHT ? Bolts.DARK : Bolts.VIOLET,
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
        // The seven colours' own skills.
        if (knows('D') && sees && far < 11) {
            can.add(() -> begin(Cast.SIPHON));
        }
        if (knows('P') && far < 20) {
            can.add(() -> begin(Cast.MIASMA));
        }
        if (knows('I') && far < 12) {
            can.add(() -> begin(Cast.FROST));
        }
        if (knows('T') && far < 24) {
            can.add(() -> begin(Cast.METEOR));
        }
        if (knows('W') && far < 12) {
            can.add(() -> begin(Cast.WHEEL));
        }
        if (knows('V') && far < 18) {
            can.add(() -> begin(Cast.VOID));
        }
        if (knows('U') && sees && far > 3 && far < 18) {
            can.add(() -> begin(Cast.RUSH));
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
        falls.clear();
        aim = null;
        from = null;
        held = null;
        dashes = 0;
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
            case SIPHON -> {
                held = target;
                effect("siphon", 2f);
                speak("siphon", false);
            }
            case MIASMA -> {
                if (target != null) {
                    marks.add(target.getPos());
                    for (int i = 0; i < 2; i++) {
                        marks.add(target.getPos().add((random.nextDouble() - 0.5) * 12, 0, (random.nextDouble() - 0.5) * 12));
                    }
                }
                effect("miasma", 2f);
                speak("miasma", false);
            }
            case FROST -> {
                effect("frost", 2.5f);
                speak("frost", false);
            }
            case METEOR -> {
                effect("meteor", 2.5f);
                speak("meteor", false);
            }
            case WHEEL -> {
                wheel = random.nextDouble() * Math.PI * 2;
                effect("wheel", 2.5f);
                speak("wheel", false);
            }
            case VOID -> {
                if (target != null) {
                    aim = target.getPos().add(0, 1, 0);
                }
                effect("void", 2.5f);
                speak("void", false);
            }
            case RUSH -> speak("rush", false);
            default -> { }
        }
    }

    /** Whether it has one of the seven colours' own skills just now (some only come out once it sheds its restraint). */
    private boolean knows(char skill) {
        int from = rank.from(skill);
        return from == 1 || (from == 2 && phase >= 2);
    }

    /** Everything alive in a box that a skill may hurt: never another demon. */
    private List<LivingEntity> victims(ServerWorld world, Box box) {
        return world.getEntitiesByClass(LivingEntity.class, box, e -> e.isAlive() && !(e instanceof DemonEntity) && !e.isSpectator());
    }

    private static double flat(LivingEntity e, double x, double z) {
        return Math.sqrt((e.getX() - x) * (e.getX() - x) + (e.getZ() - z) * (e.getZ() - z));
    }

    private void ring(ServerWorld world, net.minecraft.particle.ParticleEffect what, double x, double y, double z, double r, int points) {
        for (int i = 0; i < points; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            world.spawnParticles(what, x + Math.cos(a) * r, y, z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    /**
     * Soul Siphon: a thread of light ties it to its target. After a second the thread turns red and drinks:
     * the target is hurt and the demon healed, again and again, for three seconds. Get more than twelve
     * blocks away, or put a wall between you, and the thread snaps.
     */
    private void siphon(ServerWorld world) {
        getNavigation().stop();
        LivingEntity t = held;
        if (t == null || !t.isAlive() || t.getWorld() != world || castTicks > 80) {
            end();
            return;
        }
        boolean drinking = castTicks >= 20;
        if (drinking && (squaredDistanceTo(t) > 12 * 12 || !canSee(t))) {
            world.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.BLOCK_GLASS_BREAK, SoundCategory.HOSTILE, 1.2f, 0.6f);
            end();
            return;
        }
        lookAtEntity(t, 30f, 30f);
        Vec3d a = getEyePos(), way = t.getPos().add(0, t.getHeight() * 0.6, 0).subtract(a);
        double len = way.length();
        if (castTicks % 2 == 0 && len > 0.5) {
            for (double d = 0.6; d < len; d += 0.6) {
                Vec3d at = a.add(way.multiply(d / len));
                world.spawnParticles(drinking ? Bolts.CRIMSON : Bolts.VIOLET, at.x, at.y, at.z, 1, 0.03, 0.03, 0.03, 0);
            }
        }
        if (drinking && castTicks % 10 == 0) {
            float took = hit(0.3);
            if (t.damage(getDamageSources().indirectMagic(this, this), took)) {
                heal(took * 2);
                world.spawnParticles(ParticleTypes.HEART, getX(), getY() + getHeight() + 0.3, getZ(), 1, 0.3, 0.1, 0.3, 0);
            }
        }
    }

    /**
     * Miasma Bloom: three rings are drawn on the ground, and a second later each bursts into a cloud of
     * poison that hangs there for six seconds. Stay out of the green.
     */
    private void miasma(ServerWorld world) {
        for (Vec3d mark : marks) {
            ring(world, Bolts.GREEN, mark.x, mark.y + 0.15, mark.z, 3.2, 5);
        }
        if (castTicks < 25) {
            return;
        }
        for (Vec3d mark : marks) {
            clouds.add(new double[]{mark.x, mark.y, mark.z, age + 120});
            world.spawnParticles(Bolts.GREEN, mark.x, mark.y + 1, mark.z, 80, 1.8, 0.8, 1.8, 0);
            for (LivingEntity e : victims(world, Box.of(mark, 6.4, 5, 6.4))) {
                if (flat(e, mark.x, mark.z) <= 3.2) {
                    e.damage(getDamageSources().indirectMagic(this, this), hit(0.5));
                }
            }
        }
        end();
    }

    private void clouds(ServerWorld world) {
        clouds.removeIf(c -> c[3] <= age);
        for (double[] c : clouds) {
            world.spawnParticles(Bolts.GREEN, c[0], c[1] + 0.8, c[2], 5, 1.6, 0.6, 1.6, 0);
            if (age % 10 != 0) {
                continue;
            }
            for (LivingEntity e : victims(world, new Box(c[0] - 3.2, c[1] - 1.5, c[2] - 3.2, c[0] + 3.2, c[1] + 3.5, c[2] + 3.2))) {
                if (flat(e, c[0], c[2]) <= 3.2) {
                    e.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON, 80, 1), this);
                    e.damage(getDamageSources().indirectMagic(this, this), hit(0.2));
                }
            }
        }
    }

    /**
     * Ice Prison: a ring of frost appears thirteen blocks out and closes in on the demon. Whoever it passes
     * is hurt, slowed and frozen. Jump it as it comes, or be outside it from the start.
     */
    private void frost(ServerWorld world) {
        getNavigation().stop();
        double r = castTicks < 15 ? 13 : 13 - (castTicks - 15) * 0.26;
        if (r <= 0.6) {
            end();
            return;
        }
        ring(world, Bolts.ICE, getX(), getY() + 0.25, getZ(), r, (int) (r * 4) + 6);
        ring(world, ParticleTypes.SNOWFLAKE, getX(), getY() + 0.4, getZ(), r, (int) r + 2);
        if (castTicks < 15) {
            return;
        }
        for (LivingEntity e : victims(world, getBoundingBox().expand(r + 1, 2, r + 1))) {
            if (Math.abs(flat(e, getX(), getZ()) - r) < 0.8 && Math.abs(e.getY() - getY()) < 1.1 && burned.add(e.getUuid())
                    && e.damage(getDamageSources().indirectMagic(this, this), hit(1.0))) {
                e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 80, 3), this);
                e.setFrozenTicks(e.getMinFreezeDamageTicks() + 100);
            }
        }
    }

    /**
     * Meteor Shower: six stars fall, one every half second, each on a ring of gold that shows where for a
     * second and a bit before it lands. The first is on its target; the rest are scattered round it.
     */
    private void meteor(ServerWorld world) {
        LivingEntity target = getTarget();
        if (castTicks <= 51 && castTicks % 10 == 1 && target != null) {
            Vec3d at = castTicks == 1 ? target.getPos() : target.getPos().add((random.nextDouble() - 0.5) * 11, 0, (random.nextDouble() - 0.5) * 11);
            falls.add(new double[]{at.x, at.y, at.z, castTicks + 24});
        }
        for (java.util.Iterator<double[]> it = falls.iterator(); it.hasNext(); ) {
            double[] f = it.next();
            double left = f[3] - castTicks;
            ring(world, Bolts.GOLD, f[0], f[1] + 0.15, f[2], 3, 6);
            world.spawnParticles(ParticleTypes.FLAME, f[0], f[1] + 0.5 + left * 0.9, f[2], 4, 0.25, 0.25, 0.25, 0.01);
            world.spawnParticles(ParticleTypes.LARGE_SMOKE, f[0], f[1] + 1.2 + left * 0.9, f[2], 1, 0.2, 0.2, 0.2, 0);
            if (left > 0) {
                continue;
            }
            it.remove();
            world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, f[0], f[1] + 0.5, f[2], 1, 0, 0, 0, 0);
            world.spawnParticles(ParticleTypes.LAVA, f[0], f[1] + 0.5, f[2], 12, 1.2, 0.3, 1.2, 0);
            world.playSound(null, f[0], f[1], f[2], SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.HOSTILE, 2f, 0.7f);
            for (LivingEntity e : victims(world, new Box(f[0] - 3, f[1] - 2, f[2] - 3, f[0] + 3, f[1] + 4, f[2] + 3))) {
                if (flat(e, f[0], f[2]) <= 3 && e.damage(getDamageSources().indirectMagic(this, this), hit(1.3))) {
                    e.setOnFireFor(4);
                }
            }
        }
        if (castTicks > 51 && falls.isEmpty()) {
            end();
        }
    }

    /**
     * Wheel of Judgment: four beams of light lie along the ground from the demon like the spokes of a
     * wheel, twelve blocks long. After a second they begin to turn, a quarter turn in four seconds. Walk
     * round ahead of a spoke, jump it, or be further out than it reaches.
     */
    private void wheel(ServerWorld world) {
        getNavigation().stop();
        boolean turning = castTicks >= 20;
        double turn = wheel + Math.max(0, castTicks - 20) * (Math.PI / 2 / 80);
        for (int arm = 0; arm < 4; arm++) {
            double a = turn + arm * Math.PI / 2, cos = Math.cos(a), sin = Math.sin(a);
            for (double d = 1.5; d <= 12; d += turning ? 0.75 : 1.5) {
                world.spawnParticles(Bolts.WHITE, getX() + cos * d, getY() + 0.4, getZ() + sin * d, 1, 0, 0.05, 0, 0);
            }
            if (!turning) {
                continue;
            }
            for (LivingEntity e : victims(world, getBoundingBox().expand(12.5, 1.5, 12.5))) {
                double dx = e.getX() - getX(), dz = e.getZ() - getZ(), along = dx * cos + dz * sin;
                if (along > 1 && along < 12.5 && Math.abs(dx * sin - dz * cos) < 0.8 && Math.abs(e.getY() - getY()) < 1.2 && burned.add(e.getUuid())) {
                    e.damage(getDamageSources().indirectMagic(this, this), hit(0.8));
                }
            }
        }
        if (castTicks % 15 == 0) {
            burned.clear();   // (a spoke can catch the same one again, but not every tick it stands in it)
        }
        if (castTicks >= 100) {
            end();
        }
    }

    /**
     * Void Collapse: a black star opens where its target stood and draws everything within eleven blocks
     * towards it for three seconds, then collapses, and whatever is within four blocks of it is crushed.
     * Run outwards.
     */
    private void collapse(ServerWorld world) {
        if (aim == null) {
            end();
            return;
        }
        if (castTicks < 60) {
            double r = 11 * (1 - (castTicks % 20) / 20.0);
            ring(world, Bolts.DARK, aim.x, aim.y - 0.6, aim.z, Math.max(0.5, r), 14);
            ring(world, Bolts.VIOLET, aim.x, aim.y - 0.8, aim.z, 4, 5);   // (the ring you must be outside of)
            world.spawnParticles(Bolts.DARK, aim.x, aim.y, aim.z, 6, 0.3, 0.3, 0.3, 0);
            // A tug every quarter second rather than every tick: a player's own game moves them, and telling it
            // their speed every tick would leave them no way to run.
            if (castTicks >= 10 && castTicks % 5 == 0) {
                for (LivingEntity e : victims(world, Box.of(aim, 22, 8, 22))) {
                    Vec3d pull = aim.subtract(e.getPos()).multiply(1, 0, 1);
                    if (pull.lengthSquared() > 0.25 && pull.lengthSquared() <= 121 && !(e instanceof PlayerEntity p && p.isCreative())) {
                        pull = pull.normalize().multiply(0.18);
                        e.addVelocity(pull.x, 0, pull.z);
                        e.velocityModified = true;
                    }
                }
            }
            return;
        }
        world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, aim.x, aim.y, aim.z, 1, 0, 0, 0, 0);
        world.spawnParticles(Bolts.DARK, aim.x, aim.y, aim.z, 150, 2.2, 1.2, 2.2, 0);
        world.playSound(null, aim.x, aim.y, aim.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.HOSTILE, 2.5f, 0.5f);
        for (LivingEntity e : victims(world, Box.of(aim, 8, 6, 8))) {
            if (flat(e, aim.x, aim.z) <= 4) {
                e.damage(getDamageSources().indirectMagic(this, this), hit(1.8));
            }
        }
        end();
    }

    /**
     * Crimson Flash: a red line shows where it will go; half a second later it is at the other end, and
     * everything on the line is cut. Three times. Step off the line.
     */
    private void rush(ServerWorld world) {
        int step = (castTicks - 1) % 22;
        if (step == 0) {
            LivingEntity target = getTarget();
            Vec3d way = target == null ? Vec3d.ZERO : target.getPos().subtract(getPos()).multiply(1, 0, 1);
            if (dashes >= 3 || way.lengthSquared() < 1) {
                end();
                return;
            }
            double want = Math.min(14, way.length() + 4);
            way = way.normalize();
            from = getPos();
            Vec3d eye = from.add(0, 1, 0);
            HitResult wall = world.raycast(new RaycastContext(eye, eye.add(way.multiply(want)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this));
            double reach = wall.getType() == HitResult.Type.MISS ? want : Math.max(0, wall.getPos().distanceTo(eye) - 1);
            aim = from.add(way.multiply(reach));
            lookAtEntity(target, 180f, 30f);
            getNavigation().stop();
        }
        if (aim == null || from == null) {
            end();
            return;
        }
        Vec3d line = aim.subtract(from);
        double len = line.length();
        if (step < 12) {
            for (double d = 0; d < len; d += 0.5) {
                Vec3d at = from.add(line.multiply(d / Math.max(0.01, len)));
                world.spawnParticles(Bolts.CRIMSON, at.x, at.y + 0.3, at.z, 1, 0.05, 0.05, 0.05, 0);
            }
            return;
        }
        if (step == 12) {
            dashes++;
            effect("rush", 2f);
            for (double d = 0; d < len; d += 0.5) {
                Vec3d at = from.add(line.multiply(d / Math.max(0.01, len)));
                world.spawnParticles(ParticleTypes.FLAME, at.x, at.y + 0.8, at.z, 2, 0.15, 0.5, 0.15, 0.01);
            }
            Box along = new Box(from, aim).expand(2, 2.5, 2);
            for (LivingEntity e : victims(world, along)) {
                Vec3d rel = e.getPos().subtract(from).multiply(1, 0, 1);
                double t = len < 0.01 ? 0 : Math.max(0, Math.min(1, rel.dotProduct(line.multiply(1, 0, 1)) / (len * len)));
                if (rel.subtract(line.multiply(t).multiply(1, 0, 1)).length() <= 1.7 && e.damage(getDamageSources().mobAttack(this), hit(1.1))) {
                    e.setOnFireFor(3);
                }
            }
            if (len > 1) {
                teleport(aim.x, aim.y, aim.z, false);
            }
            swingHand(net.minecraft.util.Hand.MAIN_HAND);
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
            d.setFaction(faction());   // those it calls serve whom it serves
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
