package zavi.livingworld;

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
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Difficulty;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The wild creatures of the Overworld (1.8.0): seventeen kinds in one
 * class, from a grave wisp the size of a lantern to a weeping giant.
 * Each kind is an entity type of its own (so Tensura can give each its
 * own EP, and the game its own size and spawn rules); what differs is in
 * {@link Kind}. They are our own creatures in the familiar kinds of
 * anime monster (the walking dead of a tomb kingdom, curses born of ill
 * feeling, great beasts), none a creature or character from any story.
 *
 * Every skill is drawn on the ground or in the air before it lands (a
 * {@link Mark}), so that it can be dodged. Nothing here scales with the
 * player: a kind's strength is fixed, and beside Tensura it is what
 * Tensura makes of the kind's EP. Beside Tensura a skill is paid for in
 * the creature's own magicules; one that has run dry only bites.
 */
public class WildEntity extends HostileEntity {
    /** What a creature can do besides bite. */
    public enum Skill {
        BOLT, SPIT, POUNCE, HOWL, SNARE, CURSE, TONGUE, SLAM, BASH, RAISE, FIREBALL, NOVA, BEAM, GAZE, CHARGE, DRAIN, RAIN, BREATH, TAIL, BURROW, GUST, DIVE, LIGHTNING, BLINK, LURE
    }

    // What a blow does besides hurt.
    static final int SLOW = 1, KNOCK = 2, PULL = 4, POISON = 8, ROOT = 16, BURN = 32, FREEZE = 64, BURST = 128, SHOCK = 256, WITHER = 512, UP = 1024;

    public enum Kind {
        //                                    tier   w     h    health attack armour speed  fly  hover keep  colour   xp  voice soul  night  raised
        WISP("wisp", "Grave Wisp", 0, 0.5f, 0.5f, 10, 2, 0, 0.30, true, 1.6, 6, 0x66ccff, 4, false, false, true, null,
                new Skill[]{Skill.BOLT, Skill.BLINK}, new String[]{"magic_sense"}, "magic_stone", 0.25f),
        BONE_HOUND("bone_hound", "Bone Hound", 0, 0.7f, 0.9f, 18, 4, 2, 0.36, false, 0, 0, 0x9fd8ff, 5, false, false, true, null,
                new Skill[]{Skill.POUNCE, Skill.HOWL}, new String[]{"sense_heat_source"}, "monster_leather_d", 0.3f),
        THORNLING("thornling", "Thornling", 0, 0.6f, 0.8f, 14, 3, 2, 0.25, false, 0, 0, 0x6fbf3a, 4, false, false, false, null,
                new Skill[]{Skill.SPIT, Skill.SNARE}, new String[]{"poison"}, "hipokute_seeds", 0.4f),
        HEX_CROW("hex_crow", "Hex Crow", 0, 0.6f, 0.6f, 12, 3, 0, 0.42, true, 3.0, 1, 0x8a4fd8, 4, false, false, false, null,
                new Skill[]{Skill.DIVE, Skill.CURSE}, new String[]{"sense_soundwave"}, "magic_stone", 0.2f),
        GLOOM_MAW("gloom_maw", "Gloom Maw", 0, 0.9f, 0.9f, 24, 4, 2, 0.27, false, 0, 0, 0xa050d0, 6, true, false, true, null,
                new Skill[]{Skill.TONGUE, Skill.SPIT}, new String[]{"corrosion"}, "low_quality_magic_crystal", 0.2f),
        CRAWLER("crawler", "Thousand-Leg Crawler", 1, 1.2f, 0.8f, 50, 7, 8, 0.34, false, 0, 0, 0xd8742a, 12, false, false, false, null,
                new Skill[]{Skill.BURROW, Skill.SPIT}, new String[]{"poison", "paralysis"}, "monster_leather_c", 0.5f),
        MASK_WIDOW("mask_widow", "Mask Widow", 1, 1.4f, 1.0f, 60, 8, 6, 0.33, false, 0, 0, 0xf0f0f0, 14, true, false, true, null,
                new Skill[]{Skill.SNARE, Skill.POUNCE, Skill.GAZE}, new String[]{"sticky_steel_thread", "paralysis"}, "sticky_thread", 0.6f),
        GAZER("gazer", "Gazer", 1, 1.2f, 1.2f, 45, 6, 4, 0.30, true, 2.5, 9, 0xffb020, 14, false, false, true, null,
                new Skill[]{Skill.BEAM, Skill.GAZE, Skill.BOLT}, new String[]{"magic_sense", "paralysis"}, "medium_quality_magic_crystal", 0.3f),
        MIRE_LANTERN("mire_lantern", "Mire Lantern", 1, 1.5f, 1.2f, 70, 9, 6, 0.24, false, 0, 0, 0xffd060, 14, false, false, false, null,
                new Skill[]{Skill.LURE, Skill.TAIL}, new String[]{"sense_heat_source", "self_regeneration"}, "water_elemental_shard", 0.3f),
        STITCHED_BRUTE("stitched_brute", "Stitched Brute", 1, 1.4f, 2.8f, 90, 11, 6, 0.25, false, 0, 0, 0xc86a8a, 16, true, false, true, null,
                new Skill[]{Skill.SLAM, Skill.CHARGE}, new String[]{"strength", "self_regeneration"}, "monster_leather_b", 0.4f),
        DEATHGUARD("deathguard", "Deathguard", 1, 0.9f, 2.9f, 110, 12, 14, 0.26, false, 0, 0, 0xd02a2a, 20, true, false, true, "bone_hound",
                new Skill[]{Skill.BASH, Skill.RAISE, Skill.SLAM}, new String[]{"body_armor", "strengthen_body", "coercion"}, "low_magisteel_ingot", 0.5f),
        HOLLOW_MAGUS("hollow_magus", "Hollow Magus", 2, 0.7f, 2.2f, 80, 6, 4, 0.25, false, 0, 0, 0x7a5cff, 30, true, true, true, "wisp",
                new Skill[]{Skill.FIREBALL, Skill.RAISE, Skill.NOVA, Skill.BLINK}, new String[]{"magic_sense", "chant_annulment", "mana_manipulation"}, "medium_quality_magic_crystal", 0.8f),
        SOUL_STAG("soul_stag", "Soulreaver Stag", 2, 1.3f, 2.3f, 140, 12, 8, 0.38, false, 0, 0, 0x40e0ff, 30, false, true, true, null,
                new Skill[]{Skill.CHARGE, Skill.DRAIN, Skill.NOVA}, new String[]{"drain", "shadow_motion", "magic_sense"}, "high_quality_magic_crystal", 0.35f),
        STORM_ROC("storm_roc", "Storm Roc", 2, 2.4f, 2.0f, 160, 12, 6, 0.55, true, 7.0, 2, 0xffe060, 35, false, false, false, null,
                new Skill[]{Skill.DIVE, Skill.LIGHTNING, Skill.GUST}, new String[]{"lightning_manipulation", "wind_manipulation"}, "wind_elemental_shard", 0.8f),
        RIME_DRAKE("rime_drake", "Rime Drake", 2, 2.6f, 2.4f, 220, 14, 12, 0.30, false, 0, 0, 0xa0e8ff, 40, false, false, false, null,
                new Skill[]{Skill.BREATH, Skill.TAIL, Skill.POUNCE}, new String[]{"ice_breath", "scale_armor", "sense_heat_source"}, "water_elemental_shard", 1f),
        DUNE_DEVOURER("dune_devourer", "Dune Devourer", 2, 2.4f, 2.4f, 260, 16, 10, 0.28, false, 0, 0, 0xe0b860, 45, false, false, false, null,
                new Skill[]{Skill.BURROW, Skill.LURE, Skill.SLAM}, new String[]{"earth_manipulation", "sense_soundwave", "self_regeneration"}, "earth_elemental_shard", 1f),
        SORROW_COLOSSUS("sorrow_colossus", "Sorrow Colossus", 2, 2.4f, 6.4f, 320, 18, 12, 0.22, false, 0, 0, 0x8f96a8, 60, true, true, true, null,
                new Skill[]{Skill.SLAM, Skill.RAIN, Skill.NOVA}, new String[]{"mortal_fear", "strengthen_body", "self_regeneration"}, "high_quality_magic_crystal", 0.7f);

        public final String id, title, raises, drop;
        public final int tier, colour, xp;
        public final float width, height, dropChance;
        public final double health, attack, armour, speed, hover, keep;
        public final boolean fly, voice, soul, night;
        public final Skill[] skills;
        public final String[] knows;

        Kind(String id, String title, int tier, float width, float height, double health, double attack, double armour, double speed, boolean fly, double hover, double keep,
             int colour, int xp, boolean voice, boolean soul, boolean night, String raises, Skill[] skills, String[] knows, String drop, float dropChance) {
            this.id = id;
            this.title = title;
            this.tier = tier;
            this.width = width;
            this.height = height;
            this.health = health;
            this.attack = attack;
            this.armour = armour;
            this.speed = speed;
            this.fly = fly;
            this.hover = hover;
            this.keep = keep;
            this.colour = colour;
            this.xp = xp;
            this.voice = voice;
            this.soul = soul;
            this.night = night;
            this.raises = raises;
            this.skills = skills;
            this.knows = knows;
            this.drop = drop;
            this.dropChance = dropChance;
        }

        public static Kind of(String id) {
            for (Kind k : values()) {
                if (k.id.equals(id)) {
                    return k;
                }
            }
            return WISP;
        }

        /** What a skill costs it in magicules, beside Tensura. */
        public double cost() {
            return tier == 0 ? 20 : tier == 1 ? 150 : 800;
        }

        public DefaultAttributeContainer.Builder attributes() {
            return HostileEntity.createHostileAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, health).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, attack)
                    .add(EntityAttributes.GENERIC_ARMOR, armour).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, speed)
                    .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, tier == 0 ? 0 : tier == 1 ? 0.4 : 0.9).add(EntityAttributes.GENERIC_FOLLOW_RANGE, tier == 2 ? 40 : 28)
                    .add(EntityAttributes.GENERIC_STEP_HEIGHT, width > 1.3f ? 1.1 : 0.6);
        }
    }

    /** Each kind's entity type (filled in as LivingWorld registers them). */
    public static final Map<Kind, EntityType<WildEntity>> TYPES = new java.util.EnumMap<>(Kind.class);
    private static final Map<EntityType<?>, Kind> KINDS = new HashMap<>();

    public static void bind(Kind kind, EntityType<WildEntity> type) {
        TYPES.put(kind, type);
        KINDS.put(type, kind);
    }

    public static final int NONE = 0, CAST = 1, BURROWED = 2, RUSH = 3;
    private static final TrackedData<Integer> POSE = DataTracker.registerData(WildEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public static final String RAISED = "lw_raised";

    /** Something drawn before it lands: a disc or ring on the ground (0), a line (1), or a bolt in the air (2). */
    static final class Mark {
        int kind, delay, life, fx;
        double x, y, z, x2, z2, r, inner, vx, vy, vz;
        float damage;
    }

    private record Later(int at, Runnable what) {}

    private final List<Mark> marks = new ArrayList<>();
    private final List<Later> later = new ArrayList<>();
    private int cooldown = 60, clock, pulling, draining, pouncing, life = -1, lastSpoke = -200, wander;
    private boolean schooled, alerted;
    private Vec3d roam;
    /** For the tests: what it last did and said, and what it took from souls. */
    public Skill lastCast;
    public String said = "";
    public float soulStruck;

    public WildEntity(EntityType<? extends WildEntity> type, World world) {
        super(type, world);
        Kind k = kind();
        experiencePoints = k.xp;
        if (k.fly) {
            setNoGravity(true);
        }
    }

    public Kind kind() {
        Kind k = KINDS.get(getType());
        return k == null ? Kind.WISP : k;
    }

    public int stance() {
        return dataTracker.get(POSE);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(POSE, NONE);
    }

    @Override
    protected void initGoals() {
        Kind k = kind();
        goalSelector.add(0, new SwimGoal(this));
        if (!k.fly) {
            goalSelector.add(2, new MeleeAttackGoal(this, 1.15, true) {
                @Override
                public boolean canStart() {
                    return stance() != BURROWED && super.canStart();
                }
            });
            goalSelector.add(6, new WanderAroundFarGoal(this, 0.8));
        }
        goalSelector.add(7, new LookAtEntityGoal(this, PlayerEntity.class, 12f));
        goalSelector.add(8, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this, WildEntity.class));
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    /** Where one may appear by itself: never on Peaceful, the night's creatures only in the dark, the strong ones only far from where the world began, and nowhere near a town. */
    public static boolean canSpawn(EntityType<WildEntity> type, ServerWorldAccess world, SpawnReason reason, BlockPos pos, Random random) {
        Kind k = KINDS.get(type);
        if (k == null || world.getDifficulty() == Difficulty.PEACEFUL) {
            return false;
        }
        if (reason != SpawnReason.NATURAL && reason != SpawnReason.CHUNK_GENERATION) {
            return true;
        }
        Settings s = LivingWorld.settings();
        if (s.wildCreatures <= 0 || random.nextDouble() > s.wildCreatures) {
            return false;
        }
        if (k.night ? !HostileEntity.isSpawnDark(world, pos, random) : random.nextInt(4) != 0) {   // (a day creature would otherwise fill the world: nothing ever stops it appearing)
            return false;
        }
        if (!k.fly && !world.getBlockState(pos.down()).isOpaque()) {
            return false;
        }
        BlockPos start = world.toServerWorld().getSpawnPos();
        double far = Math.sqrt(pos.getSquaredDistance(start.getX(), pos.getY(), start.getZ()));
        if (far < (k.tier == 0 ? 0 : k.tier == 1 ? s.wildMidFrom : s.wildStrongFrom)) {
            return false;
        }
        if (k.tier == 2 && random.nextInt(3) != 0) {
            return false;
        }
        if (pos.getY() < world.getSeaLevel() - 12 && k.width > 1f) {   // the big ones live under the sky, not in caves
            return false;
        }
        try {
            return Roads.nearest(WorldState.of(world.toServerWorld().getServer()), pos, 96) == null;
        } catch (RuntimeException e) {
            return true;
        }
    }

    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        if (kind().fly) {
            setNoGravity(true);
        }
        return super.initialize(world, difficulty, reason, data);
    }

    @Override
    public boolean handleFallDamage(float distance, float multiplier, DamageSource source) {
        return !kind().fly && kind().tier < 2 && super.handleFallDamage(distance, multiplier, source);
    }

    @Override
    public int getLimitPerChunk() {
        return kind().tier == 2 ? 1 : 4;
    }

    // ---- sounds ----

    @Override
    protected SoundEvent getAmbientSound() {
        return Sounds.effect("wild_" + kind().id + "_idle");
    }

    @Override
    public int getMinAmbientSoundDelay() {
        return 240;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return Sounds.effect("wild_" + kind().id + "_hurt");
    }

    @Override
    protected SoundEvent getDeathSound() {
        return Sounds.effect("wild_" + kind().id + "_death");
    }

    @Override
    protected float getSoundVolume() {
        return 0.8f + kind().tier * 0.5f;
    }

    public void say(String moment) {
        said = moment;
        if (!kind().voice || getWorld().isClient) {
            return;
        }
        SoundEvent line = Sounds.voice("wild_" + kind().id, moment);
        if (line != null) {
            getWorld().playSound(null, getX(), getY(), getZ(), line, SoundCategory.HOSTILE, 2.5f, 1f);
            lastSpoke = age;
        }
    }

    private void sound(String moment, float pitch) {
        SoundEvent e = Sounds.effect("wild_" + kind().id + "_" + moment);
        if (e != null) {
            getWorld().playSound(null, getX(), getY(), getZ(), e, SoundCategory.HOSTILE, 1.2f + kind().tier * 0.5f, pitch);
        }
    }

    // ---- who is hurt, and how ----

    private boolean victim(LivingEntity e) {
        return e.isAlive() && e != this && !(e instanceof WildEntity) && !(e instanceof PlayerEntity p && (p.isCreative() || p.isSpectator()));
    }

    private float blow(double share) {
        return (float) (getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * share);
    }

    private void hurt(LivingEntity e, float damage, int fx) {
        if (!e.damage(getDamageSources().indirectMagic(this, this), damage)) {
            return;
        }
        soul(e, damage);
        if ((fx & SLOW) != 0) {
            e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1));
        }
        if ((fx & ROOT) != 0) {
            e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 50, 5));
        }
        if ((fx & POISON) != 0) {
            e.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON, 80 + kind().tier * 40, 0));
        }
        if ((fx & WITHER) != 0) {
            e.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, 60, 0));
        }
        if ((fx & BURN) != 0) {
            e.setOnFireFor(3);
        }
        if ((fx & FREEZE) != 0) {
            e.setFrozenTicks(Math.max(e.getFrozenTicks(), 200));
            e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 80, 2));
        }
        if ((fx & (KNOCK | PULL | UP)) != 0) {
            Vec3d away = e.getPos().subtract(getPos()).multiply(1, 0, 1);
            away = away.lengthSquared() < 0.01 ? new Vec3d(1, 0, 0) : away.normalize();
            if ((fx & PULL) != 0) {
                double far = Math.sqrt(e.squaredDistanceTo(this));
                e.setVelocity(away.x * -0.22 * far, 0.35, away.z * -0.22 * far);
            } else if ((fx & UP) != 0) {
                e.setVelocity(away.x * 0.4, 1.0, away.z * 0.4);
            } else {
                e.setVelocity(away.x * 1.3, 0.42, away.z * 1.3);
            }
            e.velocityModified = true;
        }
    }

    /** Beside Tensura, the blows of the creatures that feed on souls go through the body to the soul as well. */
    private void soul(LivingEntity e, float blow) {
        if (!kind().soul) {
            return;
        }
        float amount = (float) Math.max(blow, Tensura.soulHealth(e) * 0.03);
        if (Tensura.soul(e, this, amount)) {
            soulStruck += amount;
            if (getWorld() instanceof ServerWorld world) {
                world.spawnParticles(ParticleTypes.SOUL, e.getX(), e.getY() + e.getHeight() * 0.6, e.getZ(), 6, 0.3, 0.4, 0.3, 0.03);
            }
        }
    }

    @Override
    public boolean tryAttack(net.minecraft.entity.Entity target) {
        boolean hit = super.tryAttack(target);
        if (hit && target instanceof LivingEntity e) {
            soul(e, blow(0.5));
            switch (kind()) {
                case CRAWLER, THORNLING -> e.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON, 80, 0));
                case RIME_DRAKE -> e.setFrozenTicks(Math.max(e.getFrozenTicks(), 140));
                case MASK_WIDOW -> e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 1));
                case WISP, HOLLOW_MAGUS -> e.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, 40, 0));
                default -> { }
            }
        }
        return hit;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return stance() == BURROWED && !source.isOf(DamageTypes.OUT_OF_WORLD) && !source.isOf(DamageTypes.GENERIC_KILL) || super.isInvulnerableTo(source);
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (kind().tier == 2 && (source.isOf(DamageTypes.IN_WALL) || source.isOf(DamageTypes.CRAMMING))) {
            return false;
        }
        boolean hit = super.damage(source, amount);
        if (hit && isDead() && age - lastSpoke > 10) {
            say("death");
        }
        return hit;
    }

    @Override
    protected void dropLoot(DamageSource source, boolean causedByPlayer) {
        if (getCommandTags().contains(RAISED)) {
            return;   // what a sorcerer called up leaves nothing behind
        }
        super.dropLoot(source, causedByPlayer);
        Kind k = kind();
        if (causedByPlayer && random.nextFloat() < k.dropChance) {   // Tensura's own goods beside it, a plain one where it is not there
            ItemStack plain = new ItemStack(k.tier == 0 ? Items.BONE : k.tier == 1 ? Items.EMERALD : Items.DIAMOND);
            dropStack(Tensura.item(k.drop, 1 + (k.tier == 2 ? random.nextInt(2) : 0), plain));
        }
    }

    @Override
    public boolean shouldDropXp() {
        return !getCommandTags().contains(RAISED);
    }

    // ---- the skills ----

    private void disc(double x, double y, double z, double r, double inner, int delay, float damage, int fx) {
        Mark m = new Mark();
        m.kind = 0;
        m.x = x;
        m.y = y;
        m.z = z;
        m.r = r;
        m.inner = inner;
        m.delay = delay;
        m.damage = damage;
        m.fx = fx;
        marks.add(m);
    }

    private void line(Vec3d from, Vec3d to, double width, int delay, float damage, int fx) {
        Mark m = new Mark();
        m.kind = 1;
        m.x = from.x;
        m.y = from.y;
        m.z = from.z;
        m.x2 = to.x;
        m.z2 = to.z;
        m.r = width;
        m.delay = delay;
        m.damage = damage;
        m.fx = fx;
        marks.add(m);
    }

    private void bolt(Vec3d from, Vec3d at, double speed, float damage, int fx) {
        Vec3d v = at.subtract(from);
        v = v.lengthSquared() < 0.01 ? getRotationVector() : v.normalize();
        Mark m = new Mark();
        m.kind = 2;
        m.x = from.x;
        m.y = from.y;
        m.z = from.z;
        m.vx = v.x * speed;
        m.vy = v.y * speed;
        m.vz = v.z * speed;
        m.life = 50;
        m.damage = damage;
        m.fx = fx;
        marks.add(m);
    }

    private void after(int ticks, Runnable what) {
        later.add(new Later(clock + ticks, what));
    }

    private Vec3d flat(Vec3d v) {
        Vec3d f = v.multiply(1, 0, 1);
        return f.lengthSquared() < 0.01 ? Vec3d.fromPolar(0, getYaw()) : f.normalize();
    }

    /** The floor at or a little below a spot, or null if there is none to stand on. */
    private Vec3d spot(Vec3d at) {
        BlockPos p = BlockPos.ofFloored(at.x, at.y + 0.5, at.z);
        for (int i = 0; i < 5; i++, p = p.down()) {
            World w = getWorld();
            if (w.getBlockState(p).getCollisionShape(w, p).isEmpty() && !w.getBlockState(p.down()).getCollisionShape(w, p.down()).isEmpty()) {
                return new Vec3d(at.x, p.getY(), at.z);
            }
        }
        return null;
    }

    private void pose(int stance, int ticks) {
        dataTracker.set(POSE, stance);
        after(ticks, () -> {
            if (stance() == stance) {
                dataTracker.set(POSE, NONE);
            }
        });
    }

    /** Whether a skill is worth using from here. */
    private boolean fits(Skill skill, LivingEntity target) {
        double far = Math.sqrt(squaredDistanceTo(target));
        return switch (skill) {
            case SLAM, TAIL -> far < 5 + getWidth();
            case BASH -> far < 6;
            case POUNCE -> far > 3 && far < 12 && isOnGround();
            case TONGUE -> far < 9;
            case DRAIN, GAZE, CURSE -> far < 12;
            case RAISE -> getWorld().getEntitiesByClass(WildEntity.class, getBoundingBox().expand(16), e -> e.getCommandTags().contains(RAISED)).size() < 3;
            case HOWL -> getWorld().getEntitiesByClass(WildEntity.class, getBoundingBox().expand(12), e -> e != this && e.kind() == kind()).size() > 0;
            case BURROW -> isOnGround() && far > 3;
            case CHARGE, DIVE -> far > 3 && far < 16;
            default -> far < 22;
        };
    }

    /** Does one thing. Everything that hurts is drawn first. */
    public void cast(Skill skill, LivingEntity target) {
        lastCast = skill;
        Vec3d me = getPos(), eye = getEyePos(), to = target.getPos(), aim = target.getPos().add(0, target.getHeight() * 0.5, 0);
        Vec3d dir = flat(to.subtract(me));
        double reach = getWidth() / 2;
        sound("skill", 0.9f + random.nextFloat() * 0.2f);
        if (kind().voice && age - lastSpoke > 160 && random.nextInt(2) == 0) {
            say("skill");
        }
        pose(CAST, 24);
        switch (skill) {
            case BOLT -> after(8, () -> bolt(getEyePos(), target.getPos().add(0, target.getHeight() * 0.5, 0), 0.9, blow(0.9), 0));
            case SPIT -> after(8, () -> bolt(getEyePos(), target.getPos().add(0, target.getHeight() * 0.5, 0), 0.7, blow(0.6), POISON));
            case FIREBALL -> after(12, () -> bolt(getEyePos(), target.getPos().add(0, target.getHeight() * 0.5, 0), 0.75, blow(1.0), BURST | BURN));
            case POUNCE -> {
                double far = Math.min(12, Math.sqrt(squaredDistanceTo(target)));
                after(8, () -> {
                    setVelocity(dir.x * far * 0.16, 0.5, dir.z * far * 0.16);
                    velocityModified = true;
                    pouncing = 24;
                });
            }
            case HOWL -> {
                for (WildEntity kin : getWorld().getEntitiesByClass(WildEntity.class, getBoundingBox().expand(12), e -> e.kind() == kind())) {
                    kin.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 160, 0));
                    kin.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 160, 0));
                    kin.puff(kin.getPos().add(0, kin.getHeight(), 0), 6);
                }
            }
            case SNARE -> disc(to.x, to.y, to.z, 2.2, 0, 20, blow(0.5), ROOT);
            case CURSE -> {
                line(eye, aim, 0.2, 12, 0, 0);
                after(12, () -> {
                    if (target.isAlive() && squaredDistanceTo(target) < 16 * 16 && canSee(target) && victim(target)) {
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 160, 1));
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 160, 1));
                        puff(target.getPos().add(0, target.getHeight(), 0), 10);
                    }
                });
            }
            case TONGUE -> line(me, me.add(dir.multiply(9 + reach)), 1.3, 12, blow(0.6), PULL);
            case SLAM -> disc(me.x, me.y, me.z, 3.5 + reach, 0, 18, blow(1.4), KNOCK);
            case TAIL -> disc(me.x, me.y, me.z, 4.5 + reach, 0, 12, blow(1.0), KNOCK);
            case BASH -> line(me, me.add(dir.multiply(5.5 + reach)), 2.4, 12, blow(1.1), KNOCK | SLOW);
            case RAISE -> after(16, this::raise);
            case NOVA -> {
                for (int i = 0; i < 3; i++) {
                    disc(me.x, me.y, me.z, 3 + i * 3 + reach, i == 0 ? 0 : i * 3 + reach, 16 + i * 10, blow(1.0), kind() == Kind.HOLLOW_MAGUS ? WITHER : SLOW);
                }
            }
            case BEAM -> line(eye.add(0, -eye.y + me.y, 0), me.add(dir.multiply(18)), 1.4, 22, blow(1.5), 0);
            case GAZE -> {
                for (int i = 0; i < 20; i += 4) {
                    after(i, () -> ring(getEyePos(), 1.2 + getWidth() / 2));
                }
                after(20, () -> {
                    if (target.isAlive() && victim(target) && squaredDistanceTo(target) < 14 * 14 && canSee(target)
                            && target.getRotationVec(1f).dotProduct(getEyePos().subtract(target.getEyePos()).normalize()) > 0.6) {   // only one who is looking at it
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 4));
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 60, 0));
                        hurt(target, blow(0.3), 0);
                    }
                });
            }
            case CHARGE, DIVE -> {
                double far = Math.min(16, Math.sqrt(squaredDistanceTo(target)) + 4);
                Vec3d end = me.add(dir.multiply(far));
                line(me, end, Math.max(1.6, getWidth()), 16, blow(1.5), KNOCK);
                after(16, () -> rush(dir, far, skill == Skill.DIVE ? target.getY() + 0.3 - getY() : 0));
            }
            case DRAIN -> draining = 60;
            case RAIN -> {
                for (int i = 0; i < 5; i++) {
                    double a = random.nextDouble() * Math.PI * 2, far = i == 0 ? 0 : 1.5 + random.nextDouble() * 4;
                    disc(to.x + Math.cos(a) * far, to.y, to.z + Math.sin(a) * far, 2.2, 0, 16 + i * 6, blow(0.9), KNOCK);
                }
            }
            case BREATH -> {
                double yaw = Math.atan2(dir.z, dir.x);
                for (int i = -1; i <= 1; i++) {
                    Vec3d d = new Vec3d(Math.cos(yaw + i * 0.32), 0, Math.sin(yaw + i * 0.32));
                    line(me.add(d.multiply(reach)), me.add(d.multiply(10 + reach)), 2.2, 18, blow(1.0), FREEZE);
                }
            }
            case BURROW -> {
                dataTracker.set(POSE, BURROWED);
                getNavigation().stop();
                after(16, () -> {
                    Vec3d under = target.isAlive() ? spot(target.getPos()) : null;
                    Vec3d at = under == null ? getPos() : under;
                    disc(at.x, at.y, at.z, 2.2 + getWidth() / 2, 0, 20, blow(1.5), UP);
                    after(20, () -> {
                        requestTeleport(at.x, at.y, at.z);
                        dataTracker.set(POSE, NONE);
                        sound("skill", 0.8f);
                    });
                });
            }
            case GUST -> {
                double yaw = Math.atan2(dir.z, dir.x);
                for (int i = -1; i <= 1; i++) {
                    Vec3d d = new Vec3d(Math.cos(yaw + i * 0.4), 0, Math.sin(yaw + i * 0.4));
                    line(me, me.add(d.multiply(11)), 2.6, 14, blow(0.4), KNOCK);
                }
            }
            case LIGHTNING -> {
                for (int i = 0; i < 3; i++) {
                    after(i * 12, () -> {
                        Vec3d p = target.getPos();
                        disc(p.x, p.y, p.z, 2.5, 0, 20, blow(1.3), SHOCK);
                    });
                }
            }
            case BLINK -> {
                // Somewhere near with a clear line to its enemy: a blink behind a wall would waste the shot.
                Vec3d there = null;
                Vec3d mid = target.getPos().add(0, target.getHeight() * 0.5, 0);
                for (int i = 0; i < 10 && there == null; i++) {
                    double a = random.nextDouble() * Math.PI * 2;
                    Vec3d s = spot(to.add(Math.cos(a) * 5, 1, Math.sin(a) * 5));
                    if (s == null) {
                        continue;
                    }
                    Vec3d sight = s.add(0, (kind().fly ? kind().hover : 0) + getStandingEyeHeight(), 0);
                    if (getWorld().raycast(new net.minecraft.world.RaycastContext(sight, mid, net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
                            net.minecraft.world.RaycastContext.FluidHandling.NONE, this)).getType() == net.minecraft.util.hit.HitResult.Type.MISS) {
                        there = s;
                    }
                }
                if (there != null) {
                    puff(getPos().add(0, getHeight() / 2, 0), 12);
                    requestTeleport(there.x, there.y + (kind().fly ? kind().hover : 0), there.z);
                    puff(there.add(0, getHeight() / 2, 0), 12);
                }
                after(10, () -> bolt(getEyePos(), target.getPos().add(0, target.getHeight() * 0.5, 0), 0.9, blow(0.9), 0));
            }
            case LURE -> pulling = 60;
        }
    }

    /** A rush along a line it has already drawn: by moving, so that walls stop it. */
    private void rush(Vec3d dir, double far, double rise) {
        dataTracker.set(POSE, RUSH);
        int steps = 6;
        for (int i = 0; i < steps; i++) {
            after(i, () -> move(net.minecraft.entity.MovementType.SELF, new Vec3d(dir.x * far / steps, rise / steps + (kind().fly ? 0 : 0.05), dir.z * far / steps)));
        }
        after(steps + 2, () -> dataTracker.set(POSE, NONE));
    }

    private void raise() {
        if (!(getWorld() instanceof ServerWorld world) || kind().raises == null) {
            return;
        }
        Kind what = Kind.of(kind().raises);
        for (int i = 0; i < 2; i++) {
            WildEntity e = TYPES.get(what).create(world);
            if (e == null) {
                return;
            }
            double a = random.nextDouble() * Math.PI * 2;
            Vec3d at = spot(getPos().add(Math.cos(a) * 2.5, 1, Math.sin(a) * 2.5));
            at = at == null ? getPos() : at;
            e.refreshPositionAndAngles(at.x, at.y + (what.fly ? 1 : 0), at.z, getYaw(), 0);
            e.addCommandTag(RAISED);
            e.life = 800;
            e.setTarget(getTarget());
            world.spawnEntity(e);
            puff(at.add(0, 0.5, 0), 14);
        }
    }

    // ---- every tick ----

    private void dust(double x, double y, double z, float size) {
        if (getWorld() instanceof ServerWorld world) {
            int c = kind().colour;
            world.spawnParticles(new DustParticleEffect(new Vector3f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f), size), x, y, z, 1, 0, 0, 0, 0);
        }
    }

    void puff(Vec3d at, int count) {
        if (getWorld() instanceof ServerWorld world) {
            int c = kind().colour;
            world.spawnParticles(new DustParticleEffect(new Vector3f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f), 1.5f), at.x, at.y, at.z, count, 0.4, 0.5, 0.4, 0.02);
        }
    }

    private void ring(Vec3d at, double r) {
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + age * 0.2;
            dust(at.x + Math.cos(a) * r, at.y + Math.sin(a * 2) * 0.2, at.z + Math.sin(a) * r, 1f);
        }
    }

    private List<LivingEntity> near(double x, double y, double z, double r) {
        return getWorld().getEntitiesByClass(LivingEntity.class, new Box(x - r, y - 2.5, z - r, x + r, y + 3.5, z + r), this::victim);
    }

    private void marks() {
        ServerWorld world = (ServerWorld) getWorld();
        for (int n = marks.size() - 1; n >= 0; n--) {   // (by index, newest first: a bolt that bursts adds a disc)
            Mark m = marks.get(n);
            if (m.kind == 2) {
                boolean gone = --m.life <= 0;
                for (int half = 0; half < 2 && !gone; half++) {
                    m.x += m.vx / 2;
                    m.y += m.vy / 2;
                    m.z += m.vz / 2;
                    dust(m.x, m.y, m.z, (m.fx & BURST) != 0 ? 2f : 1.3f);
                    if ((m.fx & BURN) != 0) {
                        world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, m.x, m.y, m.z, 1, 0.05, 0.05, 0.05, 0);
                    }
                    BlockPos p = BlockPos.ofFloored(m.x, m.y, m.z);
                    if (!world.getBlockState(p).getCollisionShape(world, p).isEmpty()) {
                        gone = true;
                    }
                    for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, new Box(m.x - 0.7, m.y - 0.7, m.z - 0.7, m.x + 0.7, m.y + 0.7, m.z + 0.7).expand(0.3), this::victim)) {
                        hurt(e, m.damage, m.fx);
                        gone = true;
                    }
                }
                if (gone) {
                    if ((m.fx & BURST) != 0) {   // a ball of fire bursts where it lands (it burns people, never blocks)
                        disc(m.x, m.y - 0.5, m.z, 3, 0, 1, m.damage * 0.7f, BURN);
                    }
                    marks.remove(n);
                }
                continue;
            }
            m.delay--;
            if (m.kind == 0) {
                if (m.delay % 2 == 0) {
                    int count = (int) Math.max(12, m.r * 7);
                    for (int i = 0; i < count; i++) {
                        double a = (i + (age % 4) * 0.25) * Math.PI * 2 / count;
                        dust(m.x + Math.cos(a) * m.r, m.y + 0.15, m.z + Math.sin(a) * m.r, 1.1f);
                        if (m.inner > 0 && i % 2 == 0) {
                            dust(m.x + Math.cos(a) * m.inner, m.y + 0.15, m.z + Math.sin(a) * m.inner, 0.8f);
                        }
                    }
                }
                if (m.delay <= 0) {
                    for (LivingEntity e : near(m.x, m.y, m.z, m.r)) {
                        double far = Math.sqrt((e.getX() - m.x) * (e.getX() - m.x) + (e.getZ() - m.z) * (e.getZ() - m.z));
                        if (far <= m.r + e.getWidth() / 2 && far >= m.inner - e.getWidth() / 2) {
                            hurt(e, m.damage, m.fx);
                        }
                    }
                    if ((m.fx & SHOCK) != 0) {   // a bolt from the sky, for show: the hurt is the disc's
                        LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(world);
                        if (bolt != null) {
                            bolt.refreshPositionAfterTeleport(m.x, m.y, m.z);
                            bolt.setCosmetic(true);
                            world.spawnEntity(bolt);
                        }
                    }
                    world.spawnParticles((m.fx & FREEZE) != 0 ? ParticleTypes.SNOWFLAKE : ParticleTypes.EXPLOSION, m.x, m.y + 0.6, m.z, m.inner > 0 ? 0 : 2, m.r * 0.3, 0.2, m.r * 0.3, 0);
                    for (int i = 0; i < 12; i++) {
                        double a = random.nextDouble() * Math.PI * 2, far = m.inner + random.nextDouble() * (m.r - m.inner);
                        dust(m.x + Math.cos(a) * far, m.y + 0.3 + random.nextDouble() * 1.5, m.z + Math.sin(a) * far, 1.8f);
                    }
                    marks.remove(n);
                }
            } else {
                double dx = m.x2 - m.x, dz = m.z2 - m.z, len = Math.max(0.01, Math.sqrt(dx * dx + dz * dz));
                if (m.delay % 2 == 0 || m.delay <= 0) {
                    for (double t = (age % 2) * 0.35; t < len; t += 0.7) {
                        dust(m.x + dx / len * t, m.y + (m.delay <= 0 ? 0.9 : 0.15), m.z + dz / len * t, m.delay <= 0 ? 2f : 1f);
                        if (m.delay <= 0 && (m.fx & FREEZE) != 0) {
                            world.spawnParticles(ParticleTypes.SNOWFLAKE, m.x + dx / len * t, m.y + 1, m.z + dz / len * t, 2, 0.5, 0.5, 0.5, 0.02);
                        }
                    }
                }
                if (m.delay <= 0) {
                    if (m.damage > 0) {
                        double mx = (m.x + m.x2) / 2, mz = (m.z + m.z2) / 2;
                        for (LivingEntity e : near(mx, m.y, mz, len / 2 + m.r)) {
                            double t = MathHelper.clamp(((e.getX() - m.x) * dx + (e.getZ() - m.z) * dz) / (len * len), 0, 1);
                            double px = m.x + dx * t - e.getX(), pz = m.z + dz * t - e.getZ();
                            if (Math.sqrt(px * px + pz * pz) <= m.r / 2 + e.getWidth() / 2) {
                                hurt(e, m.damage, m.fx);
                            }
                        }
                    }
                    marks.remove(n);
                }
            }
        }
    }

    private void lingering() {
        if (pulling > 0 && --pulling % 5 == 0) {   // every fifth tick only: tugged every tick, nobody could run
            for (LivingEntity e : near(getX(), getY(), getZ(), 12)) {
                Vec3d in = getPos().subtract(e.getPos()).multiply(1, 0, 1);
                if (in.lengthSquared() > 4) {
                    e.addVelocity(in.normalize().multiply(0.38));
                    e.velocityModified = true;
                }
            }
            ring(getPos().add(0, getHeight(), 0), 1.5 + (pulling % 20) * 0.3);
        }
        if (draining > 0 && --draining % 10 == 0) {   // a tether: it breaks if its prey gets ten blocks away
            LivingEntity target = getTarget();
            if (target == null || !target.isAlive() || squaredDistanceTo(target) > 100 || !victim(target)) {
                draining = 0;
            } else {
                Vec3d a = getEyePos(), b = target.getPos().add(0, target.getHeight() * 0.6, 0);
                for (double t = 0; t < 1; t += 0.08) {
                    dust(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t, 0.9f);
                }
                if (draining < 50) {   // (the first half second is the warning)
                    hurt(target, blow(0.3), 0);
                    heal(blow(0.6));
                }
            }
        }
        if (pouncing > 0) {
            pouncing--;
            LivingEntity target = getTarget();
            if (target != null && victim(target) && getBoundingBox().expand(0.4).intersects(target.getBoundingBox())) {
                hurt(target, blow(1.3), kind() == Kind.MASK_WIDOW ? ROOT : 0);
                pouncing = 0;
            }
        }
    }

    /** One tick of everything it has in the air or on the ground (the game calls it; so do the tests, for one whose mind is off). */
    public void tickForTest() {
        clock++;
        for (int i = 0; i < later.size(); i++) {
            Later l = later.get(i);
            if (clock >= l.at()) {
                later.remove(i--);
                if (isAlive()) {
                    l.what().run();
                }
            }
        }
        marks();
        lingering();
    }

    /** A flier is moved by hand: towards a place near its prey, or about where it lives. */
    private void fly(LivingEntity target) {
        Kind k = kind();
        Vec3d want;
        if (target != null) {
            Vec3d off = flat(getPos().subtract(target.getPos())).multiply(k.keep);
            want = target.getPos().add(off.x, (stance() == RUSH ? 0.3 : k.keep > 4 ? k.hover : target.getHeight() * 0.6), off.z);
            if (k.keep <= 4 && cooldown > 30 && squaredDistanceTo(target) > 9 && age % 100 > 60) {   // between passes it climbs away
                want = want.add(0, k.hover, 0);
            }
        } else {
            if (roam == null || --wander <= 0 || squaredDistanceTo(roam) < 2) {
                wander = 120 + random.nextInt(120);
                double x = getX() + (random.nextDouble() - 0.5) * 24, z = getZ() + (random.nextDouble() - 0.5) * 24;
                int ground = getWorld().getTopY(Heightmap.Type.MOTION_BLOCKING, MathHelper.floor(x), MathHelper.floor(z));
                roam = new Vec3d(x, Math.max(ground, getWorld().getBottomY()) + k.hover + random.nextDouble() * 2, z);
            }
            want = roam;
        }
        Vec3d d = want.subtract(getPos());
        double far = d.length();
        double pace = k.speed * (target == null ? 0.35 : 0.9);
        Vec3d v = far < 0.3 ? Vec3d.ZERO : d.multiply(Math.min(pace, far * 0.2) / far);
        setVelocity(getVelocity().multiply(0.8).add(v.multiply(0.25)));
        Vec3d face = target != null ? target.getPos().subtract(getPos()) : getVelocity();
        if (face.horizontalLengthSquared() > 0.0004) {
            float yaw = (float) (MathHelper.atan2(face.z, face.x) * 180 / Math.PI) - 90;
            setYaw(yaw);
            bodyYaw = yaw;
            headYaw = yaw;
        }
        if (target != null && k.keep <= 4 && age % 20 == 0 && getBoundingBox().expand(0.6).intersects(target.getBoundingBox())) {
            tryAttack(target);
        }
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (life >= 0 && --life <= 0) {   // what was called up does not outlast its hour
            puff(getPos().add(0, getHeight() / 2, 0), 12);
            discard();
            return;
        }
        Kind k = kind();
        tickForTest();
        if (age == 8 && !schooled) {   // beside Tensura: its skills, a moment after Tensura has made it ready
            schooled = true;
            Tensura.school(this, k.knows);
        }
        if (age % 100 == 0) {
            Tensura.restore(this, 0.02);
        }
        if (stance() == BURROWED) {
            getNavigation().stop();
            if (getWorld() instanceof ServerWorld world && age % 2 == 0) {
                world.spawnParticles(ParticleTypes.CLOUD, getX(), getY() + 0.1, getZ(), 2, getWidth() / 3, 0.05, getWidth() / 3, 0.01);
            }
        }
        if (k == Kind.WISP || k == Kind.SOUL_STAG || k == Kind.HOLLOW_MAGUS) {
            if (age % 6 == 0 && getWorld() instanceof ServerWorld world) {
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + getHeight() * 0.8, getZ(), 1, getWidth() / 3, 0.15, getWidth() / 3, 0.005);
            }
        }
        LivingEntity target = getTarget();
        if (target != null && !target.isAlive()) {
            target = null;
        }
        if (k.fly) {
            fly(target);
        }
        if (target == null) {
            alerted = false;
            return;
        }
        if (!alerted) {
            alerted = true;
            if (age - lastSpoke > 100) {
                say("alert");
            }
            cooldown = Math.max(cooldown, 30);
        }
        if (--cooldown <= 0 && stance() == NONE && squaredDistanceTo(target) < 24 * 24 && canSee(target)) {
            List<Skill> can = new ArrayList<>();
            for (Skill s : k.skills) {
                if (fits(s, target)) {
                    can.add(s);
                }
            }
            if (!can.isEmpty() && Tensura.spend(this, k.cost())) {
                cast(can.get(random.nextInt(can.size())), target);
                cooldown = (k.tier == 0 ? 120 : k.tier == 1 ? 90 : 70) + random.nextInt(50);
            } else {
                cooldown = 40;
            }
        }
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putBoolean("Schooled", schooled);
        nbt.putInt("Life", life);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        schooled = nbt.getBoolean("Schooled");
        life = nbt.contains("Life") ? nbt.getInt("Life") : -1;
        if (kind().fly) {
            setNoGravity(true);
        }
    }

    /** For the tests: how many marks are waiting to land. */
    public int marked() {
        return marks.size();
    }

    public static String key(Kind k) {
        return k.id.toLowerCase(Locale.ROOT);
    }
}
