package zavi.psychonether;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.FlyingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

/**
 * The Abyss Dragon: the strongest thing in the Nether, stronger than its
 * lord. It circles over its roost, dives on whoever comes near, and hangs
 * in the air to breathe a stream of Black Flame. Like the demons, it
 * grows with the Tensura power of whoever fights it.
 */
public class DragonEntity extends FlyingEntity implements Monster {
    public static final double EP = 3_000_000, DAMAGE = 24;
    public enum Mood { CIRCLE, DIVE, BREATHE }

    private final ServerBossBar bar = new ServerBossBar(getDisplayName(), BossBar.Color.RED, BossBar.Style.NOTCHED_10);
    private Vec3d home;
    private Mood mood = Mood.CIRCLE;
    private int moodTicks, alone;
    private double angle, grownHealth = 1, power = 1;
    private boolean greeted;

    public DragonEntity(EntityType<? extends DragonEntity> type, World world) {
        super(type, world);
        experiencePoints = 3000;
        setNoGravity(true);
        bar.setDarkenSky(true);
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return MobEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 1000).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, DAMAGE)
                .add(EntityAttributes.GENERIC_ARMOR, 14).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 1.0);
    }

    public Mood mood() {
        return mood;
    }

    public double grownHealth() {
        return grownHealth;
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
        return 4f;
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
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("HomeX")) {
            home = new Vec3d(nbt.getDouble("HomeX"), nbt.getDouble("HomeY"), nbt.getDouble("HomeZ"));
        }
    }

    private ServerPlayerEntity prey(ServerWorld world) {
        ServerPlayerEntity nearest = null;
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && p.squaredDistanceTo(home) < 56 * 56
                    && (nearest == null || p.squaredDistanceTo(this) < nearest.squaredDistanceTo(this))) {
                nearest = p;
            }
        }
        return nearest;
    }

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
            world.spawnParticles(Bolts.DARK, getX(), getY() + 1, getZ(), 6, 2.2, 1.0, 2.2, 0);
            world.spawnParticles(ParticleTypes.FLAME, getX(), getY() + 1, getZ(), 1, 2.0, 0.8, 2.0, 0.01);
        }
        ServerPlayerEntity prey = prey(world);
        setTarget(prey);
        if (age % 20 == 0) {
            everySecond(world, prey);
        }
        moodTicks++;
        Vec3d to;
        switch (mood) {
            case DIVE -> {
                if (prey == null || moodTicks > 120) {
                    become(Mood.CIRCLE);
                    return;
                }
                to = prey.getPos().add(0, 1, 0);
                if (squaredDistanceTo(prey) < 16) {
                    if (prey.damage(getDamageSources().mobAttack(this), (float) (DAMAGE * power))) {
                        Vec3d away = prey.getPos().subtract(getPos());
                        prey.takeKnockback(2.0, -away.x, -away.z);
                        prey.velocityModified = true;
                    }
                    become(Mood.CIRCLE);
                }
            }
            case BREATHE -> {
                if (prey == null || moodTicks > 70) {
                    become(Mood.CIRCLE);
                    return;
                }
                to = getPos(); // hang where it is
                lookAtEntity(prey, 30f, 30f);
                if (moodTicks > 15 && moodTicks % 4 == 0) {
                    Vec3d mouth = getPos().add(getRotationVec(1f).multiply(3)).add(0, 1.2, 0);
                    Bolts.fire(this, mouth, prey.getPos().add((random.nextDouble() - 0.5) * 3, prey.getHeight() * 0.5, (random.nextDouble() - 0.5) * 3), (float) (DAMAGE * 0.5 * power));
                }
            }
            default -> {
                angle += 0.035;
                to = home.add(Math.cos(angle) * 14, 10 + Math.sin(angle * 0.7) * 3, Math.sin(angle) * 14);
                if (prey != null && moodTicks > 100 + random.nextInt(80)) {
                    if (!greeted) {
                        greeted = true;
                        speak("arrive");
                    }
                    become(random.nextBoolean() ? Mood.DIVE : Mood.BREATHE);
                }
            }
        }
        Vec3d way = to.subtract(getPos());
        double far = way.length();
        if (far > 0.5) {
            double push = mood == Mood.DIVE ? 0.11 : 0.06;
            setVelocity(getVelocity().multiply(0.92).add(way.multiply(push / far)));
            if (mood != Mood.BREATHE) {
                setYaw((float) (MathHelper.atan2(getVelocity().z, getVelocity().x) * 180 / Math.PI) - 90f);
                bodyYaw = getYaw();
                headYaw = getYaw();
            }
        } else {
            setVelocity(getVelocity().multiply(0.8));
        }
    }

    private void become(Mood next) {
        mood = next;
        setAttacking(next == Mood.BREATHE); // the player's game opens its jaws
        moodTicks = 0;
        if (next == Mood.BREATHE) {
            speak("breath");
            play(Sounds.effect("dragon_roar"), 5f);
        } else if (next == Mood.DIVE) {
            play(Sounds.effect("dragon_roar"), 5f);
        }
    }

    private void play(SoundEvent sound, float volume) {
        if (sound != null) {
            getWorld().playSound(null, getX(), getY(), getZ(), sound, SoundCategory.HOSTILE, volume, 1f);
        }
    }

    private void speak(String moment) {
        SoundEvent line = Sounds.dragon(moment);
        if (line == null || !(getWorld() instanceof ServerWorld world)) {
            return;
        }
        world.playSound(null, getX(), getY(), getZ(), line, SoundCategory.VOICE, 5f, 1f);
        Text said = Text.literal("Abyss Dragon: ").formatted(Formatting.DARK_RED)
                .append(Text.translatable("subtitles." + PsychoNether.ID + ".voice.abyss_dragon." + moment + ".said").formatted(Formatting.RED));
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.squaredDistanceTo(this) <= 64 * 64) {
                p.sendMessage(said, true);
            }
        }
    }

    private void everySecond(ServerWorld world, ServerPlayerEntity prey) {
        Settings s = PsychoNether.settings();
        double strongest = 0;
        boolean anyone = false;
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && p.squaredDistanceTo(this) < 64 * 64) {
                anyone = true;
                double ep = Tensura.ep(p);
                strongest = Math.max(strongest, ep);
                if (s.fearAura && p.squaredDistanceTo(this) < 24 * 24 && (!Tensura.present() || ep < EP * 0.5)) {
                    p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 0, true, false), this);
                }
            }
        }
        if (s.growWithPower) {
            see(anyone, Settings.factors(strongest, EP, s.healthPerDoubling, s.damagePerDoubling, s.most));
        }
        if (prey == null && getHealth() < getMaxHealth()) {
            heal(10f); // left alone, it mends
        }
    }

    /** One second of growing with the players near (as the demons do). Public for the tests. */
    public boolean see(boolean anyone, Settings.Factors want) {
        if (!anyone) {
            if (++alone == 30) {
                grow(1, 1);
            }
            return false;
        }
        alone = 0;
        if (want.health() >= grownHealth + 0.05 || want.damage() >= power + 0.05) {
            grow(Math.max(want.health(), grownHealth), Math.max(want.damage(), power));
            return true;
        }
        return false;
    }

    private void grow(double health, double damage) {
        grownHealth = health;   // felt as that many times less damage taken (see damage()); the game caps health itself at 1024
        power = damage;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        return super.damage(source, source.isIn(net.minecraft.registry.tag.DamageTypeTags.BYPASSES_INVULNERABILITY) ? amount : (float) (amount / grownHealth));
    }

    @Override
    public boolean canTarget(LivingEntity target) {
        return !(target instanceof DemonEntity) && super.canTarget(target);
    }
}
