package zavi.livingworld;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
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
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The villains who hold the Labyrinth's halls (1.7.0): one kind of creature, twelve people (Who), each
 * with three of the moves below, its own colour and its own voice. They are our own: familiar kinds of
 * anime villain, none a character from any story.
 *
 * Every move is drawn on the ground or in the air before it lands (a Mark), so that it can be walked out
 * of, and none of them hurts another villain or a creature of the floor. How hard a villain is comes from
 * how deep its floor is (become), and beside Tensura from the EP it is given for that depth; with
 * villainsMatchChallengers it also rises to meet a challenger whose EP is greater than its own (match).
 */
public class VillainEntity extends HostileEntity {
    public enum Move { SLASH, WEB, RAIN, BOLTS, BEAM, PUSH, PULL, BLINK, DECOYS, FREEZE, DRAIN, NOVA }

    public enum Who {
        MIRROR("mirror", "Seiran", "the Mirror Lord", 0xb48cff, Items.IRON_SWORD, 1.2f, true, new Move[]{Move.DECOYS, Move.BLINK, Move.SLASH}, "thought_acceleration", "magic_sense", "aura_sword"),
        WARLORD("warlord", "Kagemaru", "the Undying Warlord", 0xff4a2a, Items.AIR, 1.3f, false, new Move[]{Move.RAIN, Move.BOLTS, Move.PUSH}, "haki", "self_regeneration", "strengthen_body"),
        TYRANT("tyrant", "Rakshar", "the Calamity King", 0xe02040, Items.AIR, 1.3f, false, new Move[]{Move.WEB, Move.SLASH, Move.BEAM}, "haki", "heavy_slash", "ultraspeed_regeneration"),
        FALCON("falcon", "Aldric", "the White Falcon", 0xdfe8ff, Items.IRON_SWORD, 1.25f, true, new Move[]{Move.BLINK, Move.SLASH, Move.DRAIN}, "aura_sword", "instant_move", "danger_sense"),
        PUPPETEER("puppeteer", "Dorvanne", "the String King", 0xff78c8, Items.AIR, 1.4f, false, new Move[]{Move.WEB, Move.PULL, Move.BOLTS}, "coercion", "thought_acceleration", "danger_sense"),
        CHIMERA("chimera", "Zerumel", "the Chimera King", 0x7dff8a, Items.AIR, 1.2f, false, new Move[]{Move.BLINK, Move.PUSH, Move.BOLTS}, "strengthen_body", "steel_strength", "magic_sense"),
        COUNT("count", "Vessian", "the Golden Count", 0xffd23a, Items.AIR, 1.3f, true, new Move[]{Move.FREEZE, Move.BOLTS, Move.DRAIN}, "ultraspeed_regeneration", "coercion", "strength"),
        MARSHAL("marshal", "Yselle", "the Frost Marshal", 0x8fdcff, Items.IRON_SWORD, 1.15f, false, new Move[]{Move.NOVA, Move.RAIN, Move.SLASH}, "thought_acceleration", "aura_sword", "battlewill"),
        EMPEROR("emperor", "Xal", "the Void Emperor", 0xc850ff, Items.AIR, 1.0f, false, new Move[]{Move.BEAM, Move.BOLTS, Move.RAIN}, "haki", "magic_sense", "mana_manipulation"),
        ADMIRAL("admiral", "Morgath", "the Black Tide", 0x5a3a8a, Items.AIR, 1.55f, false, new Move[]{Move.PULL, Move.PUSH, Move.DRAIN}, "steel_strength", "body_armor", "strength"),
        PROGENITOR("progenitor", "Kieran", "the Night Progenitor", 0xa01848, Items.AIR, 1.2f, true, new Move[]{Move.WEB, Move.BLINK, Move.DRAIN}, "ultraspeed_regeneration", "coercion", "danger_sense"),
        PROPHET("prophet", "Tenrai", "the Rain Prophet", 0xff9a3a, Items.AIR, 1.2f, true, new Move[]{Move.PUSH, Move.PULL, Move.RAIN}, "mana_manipulation", "chant_annulment", "magic_sense");

        public final String id, name, title;
        public final int colour;
        public final Item held;
        public final float scale;
        /** Whether its blows also strike the soul (Tensura's spiritual health), beside Tensura. */
        public final boolean soul;
        public final Move[] moves;
        /** The Tensura skills it knows (all read from Tensura's own list; the legends use the same ones). */
        public final String[] knows;

        Who(String id, String name, String title, int colour, Item held, float scale, boolean soul, Move[] moves, String... knows) {
            this.soul = soul;
            this.id = id;
            this.name = name;
            this.title = title;
            this.colour = colour;
            this.held = held;
            this.scale = scale;
            this.moves = moves;
            this.knows = knows;
        }

        public String voice() {
            return "villain_" + id;
        }

        public static Who of(String id) {
            for (Who w : values()) {
                if (w.id.equals(id)) {
                    return w;
                }
            }
            return MIRROR;
        }
    }

    /** What every villain says: on seeing a challenger, with each of its three moves, with its great skill, at half health, when a challenger falls, and dying. */
    public static final List<String> MOMENTS = List.of("enter", "m1", "m2", "m3", "ult", "half", "win", "death");

    private static final TrackedData<Integer> WHO = DataTracker.registerData(VillainEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> POSE = DataTracker.registerData(VillainEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public static final int NONE = 0, CAST = 1;

    /** Something about to land: a disc or ring on the ground (0), a line along it (1), or a bolt in the air (2). */
    static final class Mark {
        int kind, delay, life;
        double x, y, z, x2, z2, r, inner, vx, vy, vz;
        float damage;
        boolean slow, knock;
    }

    /** Something a great skill does a little later. */
    private record Later(int at, Runnable what) {}

    private final List<Later> later = new ArrayList<>();
    /** No single blow takes more than this share of its health: nobody ends a villain in three hits, however strong. */
    public static final float HIT_CAP = 0.08f;

    private final List<Mark> marks = new ArrayList<>();
    private int depth = 1, cooldown = 60, next, pulling, draining, freezing, lastSpoke = -100, life = -1, great = 400, alone, still, unseen, clock;
    private double pullPower = 0.42;
    private Vec3d stoodAt = Vec3d.ZERO;
    /** For the tests: how many times it has freed itself, and how much it has taken from souls. */
    public int freed;
    public float soulStruck;
    private boolean entered, half, schooled, phantom;
    private double match = 1;
    /** For the tests: what it last said. */
    public String said = "";

    public VillainEntity(EntityType<? extends VillainEntity> type, World world) {
        super(type, world);
        experiencePoints = 60;
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return HostileEntity.createHostileAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 160).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 6)
                .add(EntityAttributes.GENERIC_ARMOR, 6).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.7)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 40);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(WHO, 0);
        builder.add(POSE, NONE);
    }

    public Who who() {
        return Who.values()[MathHelper.clamp(dataTracker.get(WHO), 0, Who.values().length - 1)];
    }

    public int stance() {
        return dataTracker.get(POSE);
    }

    public boolean phantom() {
        return phantom;
    }

    public int depth() {
        return depth;
    }

    public double match() {
        return match;
    }

    /** Makes it somebody, as strong as a floor that deep asks: by the floor and by nothing about who comes. */
    public void become(Who who, int depth) {
        dataTracker.set(WHO, who.ordinal());
        this.depth = depth;
        getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(Math.min(1000, 400 + depth * 6.0));
        getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE).setBaseValue(10 + depth * 0.4);
        getAttributeInstance(EntityAttributes.GENERIC_ARMOR).setBaseValue(10 + depth * 0.15);
        setHealth(getMaxHealth());
        equipStack(EquipmentSlot.MAINHAND, who.held == Items.AIR ? ItemStack.EMPTY : new ItemStack(who.held));
        setEquipmentDropChance(EquipmentSlot.MAINHAND, 0f);
        setPersistent();
    }

    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        return data;   // (nothing random: become says what it is)
    }

    @Override
    protected Text getDefaultName() {
        Who w = who();
        return Text.literal(w.name + ", " + w.title).formatted(Formatting.RED);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1.1, true));
        goalSelector.add(5, new LookAtEntityGoal(this, PlayerEntity.class, 24f));
        targetSelector.add(1, new ActiveTargetGoal<>(this, PlayerEntity.class, false));
    }

    @Override
    public boolean cannotDespawn() {
        return true;
    }

    @Override
    public boolean canImmediatelyDespawn(double distance) {
        return false;
    }

    // ---- speaking ----

    public void say(String moment) {
        said = moment;
        SoundEvent line = Sounds.voice(who().voice(), moment);
        if (line != null && !getWorld().isClient) {
            getWorld().playSound(null, getX(), getY(), getZ(), line, SoundCategory.HOSTILE, 3.5f, 1f);
            lastSpoke = age;
        }
    }

    private void sound(String effect, float pitch) {
        SoundEvent e = Sounds.effect(effect);
        if (e != null) {
            getWorld().playSound(null, getX(), getY(), getZ(), e, SoundCategory.HOSTILE, 1.6f, pitch);
        }
    }

    // ---- who is hurt, and how much ----

    private boolean victim(LivingEntity e) {
        return e.isAlive() && e != this && !(e instanceof VillainEntity) && !e.getCommandTags().contains(Labyrinth.FLOOR)
                && !(e instanceof PlayerEntity p && (p.isCreative() || p.isSpectator()));
    }

    private float blow(double share) {
        return (float) (getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * share * match * (phantom ? 0.4 : 1));
    }

    private void hurt(LivingEntity e, Mark m) {
        if (e.damage(getDamageSources().indirectMagic(this, this), m.damage)) {
            soul(e, m.damage);
            if (m.slow) {
                e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 2));
            }
            if (m.knock) {
                Vec3d away = e.getPos().subtract(getPos()).multiply(1, 0, 1);
                away = away.lengthSquared() < 0.01 ? new Vec3d(1, 0, 0) : away.normalize();
                e.setVelocity(away.x * 1.5, 0.45, away.z * 1.5);
                e.velocityModified = true;
            }
        }
    }

    /** Beside Tensura, some villains' blows go through the body to the soul: a share of what soul is left, and never less than the blow. */
    private void soul(LivingEntity e, float blow) {
        if (!who().soul || phantom) {
            return;
        }
        float amount = (float) Math.max(blow, Tensura.soulHealth(e) * 0.06);
        if (Tensura.soul(e, this, amount)) {
            soulStruck += amount;
            if (getWorld() instanceof ServerWorld world) {
                world.spawnParticles(ParticleTypes.SOUL, e.getX(), e.getY() + e.getHeight() * 0.6, e.getZ(), 8, 0.3, 0.4, 0.3, 0.03);
            }
            if (e instanceof PlayerEntity p) {
                p.sendMessage(Text.literal("Your soul is struck.").formatted(Formatting.DARK_AQUA), true);
            }
        }
    }

    /** How far a villain rises to meet a challenger: not at all for one below it, and more the further above it they are (EP 10 times its own: 4 times; 46 times and beyond: 10 times). Nobody strolls through on EP alone. */
    public static double risen(double own, double best) {
        return own > 0 && best > own ? Math.min(10, Math.pow(best / own, 0.6)) : 1;
    }

    /** How much harder to hurt than its health says: by its floor's depth, and by whoever it has risen to meet. */
    public double tough() {
        return (1 + depth / 25.0) * match;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (phantom) {   // an illusion: one touch and it is gone
            if (source.getAttacker() != null && !getWorld().isClient) {
                puff(getPos().add(0, 1, 0), 24);
                discard();
            }
            return false;
        }
        if (source.getAttacker() instanceof VillainEntity || source.isOf(net.minecraft.entity.damage.DamageTypes.IN_WALL) || source.isOf(net.minecraft.entity.damage.DamageTypes.FALL)
                || source.isOf(net.minecraft.entity.damage.DamageTypes.DROWN) || source.isOf(net.minecraft.entity.damage.DamageTypes.CRAMMING)) {
            return false;   // (nothing a hall can be made to do to it hurts it)
        }
        boolean kill = source.isOf(net.minecraft.entity.damage.DamageTypes.GENERIC_KILL) || source.isOf(net.minecraft.entity.damage.DamageTypes.OUT_OF_WORLD);
        boolean hit = super.damage(source, kill ? amount : (float) Math.min(amount / tough(), getMaxHealth() * HIT_CAP));
        if (hit && !getWorld().isClient) {
            if (!entered) {
                entered = true;
                say("enter");
            }
            if (!half && isAlive() && getHealth() < getMaxHealth() * 0.5f) {
                half = true;
                say("half");
                cooldown = Math.max(cooldown, 60);
                great = 40;   // its great skill follows
                puff(getPos().add(0, 1.2, 0), 40);
            }
        }
        return hit;
    }

    @Override
    public void onDeath(DamageSource source) {
        if (!phantom && !getWorld().isClient) {
            say("death");
        }
        super.onDeath(source);
    }

    // ---- the moves ----

    private Mark disc(double x, double z, double r, double inner, int delay, double share) {
        Mark m = new Mark();
        m.x = x;
        m.y = getY();
        m.z = z;
        m.r = r;
        m.inner = inner;
        m.delay = delay;
        m.damage = blow(share);
        marks.add(m);
        return m;
    }

    private Mark line(double x, double z, double x2, double z2, double width, int delay, double share) {
        Mark m = new Mark();
        m.kind = 1;
        m.x = x;
        m.y = getY();
        m.z = z;
        m.x2 = x2;
        m.z2 = z2;
        m.r = width;
        m.delay = delay;
        m.damage = blow(share);
        marks.add(m);
        return m;
    }

    private void bolt(Vec3d from, Vec3d dir, double speed, double share) {
        Mark m = new Mark();
        m.kind = 2;
        m.x = from.x;
        m.y = from.y;
        m.z = from.z;
        m.vx = dir.x * speed;
        m.vy = dir.y * speed;
        m.vz = dir.z * speed;
        m.life = 50;
        m.damage = blow(share);
        marks.add(m);
    }

    private Vec3d flat(LivingEntity target) {
        Vec3d d = target.getPos().subtract(getPos()).multiply(1, 0, 1);
        return d.lengthSquared() < 0.01 ? Vec3d.fromPolar(0, getYaw()) : d.normalize();
    }

    /** Begins a move at somebody. Everything it does lands later (see the marks), so there is always time to get out of it. */
    public void cast(Move move, LivingEntity target) {
        dataTracker.set(POSE, CAST);
        next = age + 22;
        Tensura.spend(this, 400);   // beside Tensura a move is paid for in the villain's own magicules (it has a great many)
        Vec3d d = flat(target);
        double tx = target.getX(), tz = target.getZ();
        switch (move) {
            case SLASH -> {
                line(getX(), getZ(), getX() + d.x * 16, getZ() + d.z * 16, 1.6, 18, 1.2);
                sound("saint_flash", 0.8f);
            }
            case WEB -> {
                for (int i = 0; i < 5; i++) {
                    double a = i * Math.PI / 5 + random.nextDouble() * 0.3;
                    line(tx - Math.cos(a) * 8, tz - Math.sin(a) * 8, tx + Math.cos(a) * 8, tz + Math.sin(a) * 8, 0.9, 26, 1.0);
                }
                sound("spell_chant", 1.3f);
            }
            case RAIN -> {
                for (int i = 0; i < 7; i++) {
                    double a = random.nextDouble() * Math.PI * 2, far = i == 0 ? 0 : 2 + random.nextDouble() * 6;
                    disc(tx + Math.cos(a) * far, tz + Math.sin(a) * far, 2.6, 0, 22 + i * 5, 1.3);
                }
                sound("spell_chant", 0.7f);
            }
            case BOLTS -> {
                Vec3d from = getPos().add(0, getHeight() * 0.7, 0);
                Vec3d aim = target.getPos().add(0, target.getHeight() * 0.5, 0).subtract(from).normalize();
                for (int i = -2; i <= 2; i++) {
                    bolt(from, aim.rotateY(i * 0.21f), 0.75, 0.8);
                }
                sound("spell_strike", 1.2f);
            }
            case BEAM -> {
                line(getX(), getZ(), getX() + d.x * 26, getZ() + d.z * 26, 1.4, 28, 2.0);
                sound("sovereign_orb", 1.1f);
            }
            case PUSH -> {
                disc(getX(), getZ(), 7, 0, 20, 1.0).knock = true;
                sound("sovereign_orb", 0.8f);
            }
            case PULL -> {
                pulling = 40;
                pullPower = 0.42;
                disc(getX(), getZ(), 5, 0, 46, 1.6);
                sound("sovereign_orb", 0.6f);
            }
            case BLINK -> {
                Vec3d behind = spot(target.getPos().subtract(Vec3d.fromPolar(0, target.getYaw()).multiply(2.6)));
                if (behind != null) {
                    puff(getPos().add(0, 1, 0), 20);
                    requestTeleport(behind.x, behind.y, behind.z);
                    lookAtEntity(target, 360, 360);
                }
                disc(getX(), getZ(), 3.2, 0, 14, 1.2);
                sound("sovereign_blink", 1f);
            }
            case DECOYS -> {
                if (getWorld() instanceof ServerWorld world) {
                    double a0 = random.nextDouble() * Math.PI * 2;
                    for (int i = 0; i < 4; i++) {
                        Vec3d at = spot(new Vec3d(tx + Math.cos(a0 + i * Math.PI / 2) * 6, target.getY(), tz + Math.sin(a0 + i * Math.PI / 2) * 6));
                        if (at == null) {
                            continue;
                        }
                        if (i == 0) {   // the real one is among them
                            requestTeleport(at.x, at.y, at.z);
                            line(at.x, at.z, at.x + (tx - at.x) * 2.4, at.z + (tz - at.z) * 2.4, 1.4, 24, 1.2);
                        } else {
                            VillainEntity ghost = LivingWorld.VILLAIN.create(world);
                            if (ghost != null) {
                                ghost.become(who(), depth);
                                ghost.phantom = true;
                                ghost.life = 44;
                                ghost.match = match;
                                ghost.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
                                world.spawnEntity(ghost);
                                ghost.lookAtEntity(target, 360, 360);
                                ghost.dataTracker.set(POSE, CAST);
                                ghost.line(at.x, at.z, at.x + (tx - at.x) * 2.4, at.z + (tz - at.z) * 2.4, 1.4, 24, 1.2);
                            }
                        }
                    }
                }
                sound("sovereign_blink", 1.4f);
            }
            case FREEZE -> {
                freezing = 24;
                sound("hex_chant", 0.6f);
            }
            case DRAIN -> {
                draining = 70;
                sound("hex_chant", 0.9f);
            }
            case NOVA -> {
                disc(getX(), getZ(), 4, 0, 16, 1.0).slow = true;
                disc(getX(), getZ(), 7.5, 4, 28, 1.0).slow = true;
                disc(getX(), getZ(), 11, 7.5, 40, 1.0).slow = true;
                sound("spell_chant", 1.6f);
            }
        }
    }

    // ---- the great skills: one each, its own ----

    private void after(int ticks, Runnable what) {
        later.add(new Later(clock + ticks, what));
    }

    private void ghost(Vec3d at, LivingEntity target, double tx, double tz, int delay) {
        if (!(getWorld() instanceof ServerWorld world)) {
            return;
        }
        VillainEntity ghost = LivingWorld.VILLAIN.create(world);
        if (ghost != null) {
            ghost.become(who(), depth);
            ghost.phantom = true;
            ghost.life = delay + 20;
            ghost.match = match;
            ghost.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
            world.spawnEntity(ghost);
            ghost.lookAtEntity(target, 360, 360);
            ghost.dataTracker.set(POSE, CAST);
            ghost.line(at.x, at.z, at.x + (tx - at.x) * 2.4, at.z + (tz - at.z) * 2.4, 1.4, delay, 1.2);
        }
    }

    /** Its great skill: the one thing only this villain does. Longer to come than its other moves, bigger, and drawn before it lands like them. */
    public void great(LivingEntity target) {
        dataTracker.set(POSE, CAST);
        next = age + 50;
        Tensura.spend(this, 2000);
        sound("ult_" + who().id, 1f);
        puff(getPos().add(0, 1.4, 0), 60);
        double tx = target.getX(), tz = target.getZ();
        switch (who()) {
            case MIRROR -> {   // Shattered Mirror World: the dark comes down and it strikes from seven sides at once; one of the seven is real
                dim(60);
                double a0 = random.nextDouble() * Math.PI * 2;
                for (int i = 0; i < 7; i++) {
                    Vec3d at = spot(new Vec3d(tx + Math.cos(a0 + i * Math.PI * 2 / 7) * 7, target.getY(), tz + Math.sin(a0 + i * Math.PI * 2 / 7) * 7));
                    if (at == null) {
                        continue;
                    }
                    if (i == 0) {
                        requestTeleport(at.x, at.y, at.z);
                        line(at.x, at.z, at.x + (tx - at.x) * 2.4, at.z + (tz - at.z) * 2.4, 1.4, 30, 1.6);
                    } else {
                        ghost(at, target, tx, tz, 30 + i * 4);
                    }
                }
            }
            case WARLORD -> {   // Twin Falling Stars: one great star where you stand, and a second where you ran to
                disc(tx, tz, 8, 0, 45, 2.4);
                after(35, () -> disc(target.getX(), target.getZ(), 8, 0, 40, 2.4));
            }
            case TYRANT -> {   // Shrine of a Thousand Blades: for five seconds the ground around it is cut and cut again
                for (int t = 0; t < 16; t++) {
                    after(t * 6, () -> {
                        double a = random.nextDouble() * Math.PI, ox = getX() + (random.nextDouble() - 0.5) * 16, oz = getZ() + (random.nextDouble() - 0.5) * 16;
                        line(ox - Math.cos(a) * 13, oz - Math.sin(a) * 13, ox + Math.cos(a) * 13, oz + Math.sin(a) * 13, 1.2, 16, 1.1);
                    });
                }
                after(20, () -> line(getX(), getZ(), target.getX() + (target.getX() - getX()), target.getZ() + (target.getZ() - getZ()), 1.6, 18, 1.6));
            }
            case FALCON -> {   // Total Eclipse: everything dies but the ground at its feet; and then the ground at its feet
                dim(90);
                disc(getX(), getZ(), 15, 4, 50, 2.2);
                disc(getX(), getZ(), 4, 0, 78, 2.2);
            }
            case PUPPETEER -> {   // Prison of Threads: a ring of strings closes on where you stood; stay inside it, then get out before the last
                for (int i = 0; i < 5; i++) {
                    double r = 13 - i * 2.4;
                    disc(tx, tz, r, r - 1.4, 34 + i * 16, 1.5);
                }
                disc(tx, tz, 3.4, 0, 34 + 5 * 16 + 6, 2.0);
            }
            case CHIMERA -> {   // The King's Hunt: four pounces, each on where its prey is now
                for (int i = 0; i < 4; i++) {
                    after(i * 14, () -> {
                        Vec3d at = spot(target.getPos().add((random.nextDouble() - 0.5) * 3, 0, (random.nextDouble() - 0.5) * 3));
                        if (at != null) {
                            puff(getPos().add(0, 1, 0), 12);
                            requestTeleport(at.x, at.y, at.z);
                        }
                        disc(getX(), getZ(), 3, 0, 11, 1.3);
                        sound("sovereign_blink", 1.3f);
                    });
                }
            }
            case COUNT -> {   // The Eternal Instant: the world stops for whoever it can see, knives hang in the air all round, and a weight falls
                freezing = 30;
                after(32, () -> {
                    Vec3d from = getPos().add(0, getHeight() * 0.7, 0);
                    for (int i = 0; i < 18; i++) {
                        bolt(from, Vec3d.fromPolar(0, i * 20f), 0.4, 0.8);
                    }
                    disc(target.getX(), target.getZ(), 4.5, 0, 34, 2.2);
                });
            }
            case MARSHAL -> {   // The Frozen Hour: the whole hall slows, ice falls everywhere, and the cold comes out from her in rings
                for (LivingEntity e : near(getX(), getY(), getZ(), 18)) {
                    e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 110, 2));
                }
                for (int i = 0; i < 12; i++) {
                    double a = random.nextDouble() * Math.PI * 2, far = random.nextDouble() * 12;
                    disc(tx + Math.cos(a) * far, tz + Math.sin(a) * far, 2.8, 0, 26 + i * 6, 1.4).slow = true;
                }
                disc(getX(), getZ(), 5, 0, 40, 1.4).slow = true;
                disc(getX(), getZ(), 9.5, 5, 60, 1.4).slow = true;
                disc(getX(), getZ(), 14, 9.5, 80, 1.4).slow = true;
            }
            case EMPEROR -> {   // Sun of Ruin: one vast slow blast on where you stand, and three rays for where you run
                disc(tx, tz, 10, 0, 60, 3.0).knock = true;
                after(64, () -> {
                    Vec3d d = flat(target);
                    for (int i = -1; i <= 1; i++) {
                        Vec3d r = d.rotateY(i * 0.5f);
                        line(getX(), getZ(), getX() + r.x * 26, getZ() + r.z * 26, 1.4, 22, 1.8);
                    }
                });
            }
            case ADMIRAL -> {   // Maw of the Deep: a long hard pull into the dark, the ground breaking where he stands and then all round him
                pulling = 90;
                pullPower = 0.6;
                disc(getX(), getZ(), 6, 0, 70, 2.4);
                disc(getX(), getZ(), 13, 6, 92, 2.0).knock = true;
            }
            case PROGENITOR -> {   // A Thousand Thorns: whips out from him in every direction, three times, turned a little each time
                for (int wave = 0; wave < 3; wave++) {
                    int w = wave;
                    after(wave * 22, () -> {
                        for (int i = 0; i < 9; i++) {
                            double a = i * Math.PI * 2 / 9 + w * 0.23;
                            line(getX(), getZ(), getX() + Math.cos(a) * 17, getZ() + Math.sin(a) * 17, 1.1, 22, 1.3);
                        }
                    });
                }
            }
            case PROPHET -> {   // Heaven and Earth Undone: everything is thrown from him, then drawn back in, then the sky comes down on the middle
                disc(getX(), getZ(), 12, 0, 34, 1.4).knock = true;
                after(44, () -> {
                    pulling = 45;
                    pullPower = 0.55;
                    disc(getX(), getZ(), 7, 0, 55, 2.6);
                });
            }
        }
    }

    private void dim(int ticks) {
        for (LivingEntity e : near(getX(), getY(), getZ(), 20)) {
            e.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, ticks, 0, false, false));
        }
    }

    // ---- nobody tricks it ----

    /** Comes out of wherever it is and stands beside its enemy. True if it found room there. */
    public boolean free(LivingEntity target) {
        for (int i = 0; i < 8; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            Vec3d at = spot(target.getPos().add(Math.cos(a) * 2.5, 0.5, Math.sin(a) * 2.5));
            if (at != null) {
                puff(getPos().add(0, 1, 0), 20);
                requestTeleport(at.x, at.y, at.z);
                getNavigation().stop();
                lookAtEntity(target, 360, 360);
                puff(getPos().add(0, 1, 0), 20);
                sound("sovereign_blink", 0.9f);
                freed++;
                still = 0;
                unseen = 0;
                return true;
            }
        }
        return false;
    }

    /**
     * Once a second, with an enemy: if it has not moved while its enemy is out of arm's reach, or cannot see them, or they stand
     * where it cannot walk (up a pillar they built, behind a wall they put up, across a gap), it goes to them.
     */
    public void watch(LivingEntity target) {
        double far = Math.sqrt(squaredDistanceTo(target));
        boolean reach = far < 3.2 && Math.abs(target.getY() - getY()) < 2.2;
        still = !reach && getPos().squaredDistanceTo(stoodAt) < 1.0 ? still + 1 : 0;
        unseen = canSee(target) ? 0 : unseen + 1;
        stoodAt = getPos();
        boolean above = Math.abs(target.getY() - getY()) > 2.6 && target.isOnGround();
        if (still >= 4 || unseen >= 5 || above && still >= 2 || isInsideWall() || far > 34) {
            free(target);
        }
    }

    /** A place to stand at or a little under a spot (somebody in mid jump has no floor behind them), or null. */
    private Vec3d spot(Vec3d at) {
        World w = getWorld();
        for (int down = 0; down <= 3; down++) {
            BlockPos p = BlockPos.ofFloored(at.x, at.y - down + 0.01, at.z);
            if (w.getBlockState(p).getCollisionShape(w, p).isEmpty() && w.getBlockState(p.up()).getCollisionShape(w, p.up()).isEmpty()
                    && !w.getBlockState(p.down()).getCollisionShape(w, p.down()).isEmpty()) {
                return new Vec3d(at.x, p.getY(), at.z);
            }
        }
        return null;
    }

    // ---- every tick ----

    private void dust(double x, double y, double z, float size) {
        if (getWorld() instanceof ServerWorld world) {
            int c = who().colour;
            world.spawnParticles(new DustParticleEffect(new Vector3f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f), size), x, y, z, 1, 0, 0, 0, 0);
        }
    }

    private void puff(Vec3d at, int count) {
        if (getWorld() instanceof ServerWorld world) {
            int c = who().colour;
            world.spawnParticles(new DustParticleEffect(new Vector3f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f), 1.6f), at.x, at.y, at.z, count, 0.5, 0.7, 0.5, 0.02);
        }
    }

    private List<LivingEntity> near(double x, double y, double z, double r) {
        return getWorld().getEntitiesByClass(LivingEntity.class, new Box(x - r, y - 2.5, z - r, x + r, y + 3.5, z + r), this::victim);
    }

    private void marks() {
        ServerWorld world = (ServerWorld) getWorld();
        for (Iterator<Mark> it = marks.iterator(); it.hasNext(); ) {
            Mark m = it.next();
            if (m.kind == 2) {   // a bolt: two half steps a tick, so that it does not pass through anybody
                boolean gone = --m.life <= 0;
                for (int half = 0; half < 2 && !gone; half++) {
                    m.x += m.vx / 2;
                    m.y += m.vy / 2;
                    m.z += m.vz / 2;
                    dust(m.x, m.y, m.z, 1.4f);
                    BlockPos p = BlockPos.ofFloored(m.x, m.y, m.z);
                    if (!world.getBlockState(p).getCollisionShape(world, p).isEmpty()) {
                        gone = true;
                    }
                    for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, new Box(m.x - 0.7, m.y - 0.7, m.z - 0.7, m.x + 0.7, m.y + 0.7, m.z + 0.7).expand(0.3), this::victim)) {
                        hurt(e, m);
                        gone = true;
                    }
                }
                if (gone) {
                    it.remove();
                }
                continue;
            }
            m.delay--;
            if (m.kind == 0) {
                if (m.delay % 2 == 0) {   // the edge of the disc, drawn on the ground
                    int n = (int) Math.max(12, m.r * 7);
                    for (int i = 0; i < n; i++) {
                        double a = (i + (age % 4) * 0.25) * Math.PI * 2 / n;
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
                            hurt(e, m);
                        }
                    }
                    world.spawnParticles(ParticleTypes.EXPLOSION, m.x, m.y + 0.6, m.z, m.inner > 0 ? 0 : 2, m.r * 0.3, 0.2, m.r * 0.3, 0);
                    for (int i = 0; i < 16; i++) {
                        double a = random.nextDouble() * Math.PI * 2, far = m.inner + random.nextDouble() * (m.r - m.inner);
                        dust(m.x + Math.cos(a) * far, m.y + 0.3 + random.nextDouble() * 1.5, m.z + Math.sin(a) * far, 1.8f);
                    }
                    it.remove();
                }
            } else {
                double dx = m.x2 - m.x, dz = m.z2 - m.z, len = Math.max(0.01, Math.sqrt(dx * dx + dz * dz));
                if (m.delay % 2 == 0 || m.delay <= 0) {
                    for (double t = (age % 2) * 0.35; t < len; t += 0.7) {
                        dust(m.x + dx / len * t, m.y + (m.delay <= 0 ? 0.9 : 0.15), m.z + dz / len * t, m.delay <= 0 ? 2f : 1f);
                    }
                }
                if (m.delay <= 0) {
                    double mx = (m.x + m.x2) / 2, mz = (m.z + m.z2) / 2;
                    for (LivingEntity e : near(mx, m.y, mz, len / 2 + m.r)) {
                        double t = MathHelper.clamp(((e.getX() - m.x) * dx + (e.getZ() - m.z) * dz) / (len * len), 0, 1);
                        double px = m.x + dx * t - e.getX(), pz = m.z + dz * t - e.getZ();
                        if (Math.sqrt(px * px + pz * pz) <= m.r / 2 + e.getWidth() / 2) {
                            hurt(e, m);
                        }
                    }
                    world.spawnParticles(ParticleTypes.SWEEP_ATTACK, mx, m.y + 1, mz, 6, len * 0.25 * Math.abs(dx / len), 0.2, len * 0.25 * Math.abs(dz / len), 0);
                    it.remove();
                }
            }
        }
    }

    private void lingering() {
        if (pulling > 0 && --pulling % 5 == 0) {   // every fifth tick only: tugged every tick, nobody could run
            for (LivingEntity e : near(getX(), getY(), getZ(), 16)) {
                Vec3d in = getPos().subtract(e.getPos()).multiply(1, 0, 1);
                if (in.lengthSquared() > 4) {
                    e.addVelocity(in.normalize().multiply(pullPower));
                    e.velocityModified = true;
                }
            }
            for (int i = 0; i < 10; i++) {
                double a = random.nextDouble() * Math.PI * 2, far = 4 + random.nextDouble() * 10;
                dust(getX() + Math.cos(a) * far, getY() + 0.4 + random.nextDouble(), getZ() + Math.sin(a) * far, 1f);
            }
        }
        if (draining > 0) {
            draining--;
            if (draining % 4 == 0) {
                for (int i = 0; i < 20; i++) {
                    double a = i * Math.PI / 10 + age * 0.05;
                    dust(getX() + Math.cos(a) * 6, getY() + 0.15, getZ() + Math.sin(a) * 6, 1.2f);
                }
            }
            if (draining % 10 == 0 && draining < 55) {   // (a second to walk out of it before it starts to take)
                for (LivingEntity e : near(getX(), getY(), getZ(), 6)) {
                    if (e.squaredDistanceTo(this) <= 36 && e.damage(getDamageSources().indirectMagic(this, this), blow(0.3))) {
                        heal(getMaxHealth() * 0.01f);
                        double most = Tensura.maxMagicule(e);
                        if (most > 0) {   // beside Tensura it drinks magicules too
                            Tensura.spend(e, most * 0.03);
                        }
                    }
                }
            }
        }
        if (freezing > 0) {
            freezing--;
            for (int i = 0; i < 6; i++) {
                double a = random.nextDouble() * Math.PI * 2, far = freezing * 0.5;
                dust(getX() + Math.cos(a) * far, getY() + 1 + random.nextDouble(), getZ() + Math.sin(a) * far, 1.6f);
            }
            if (freezing == 0) {   // whoever it can see is held; a pillar between you and it saves you
                Vec3d from = getPos().add(0, getHeight() * 0.7, 0);
                for (LivingEntity e : near(getX(), getY(), getZ(), 14)) {
                    if (canSee(e)) {
                        e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 6));
                        e.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 40, 128, false, false));
                        Vec3d aim = e.getPos().add(0, e.getHeight() * 0.5, 0).subtract(from).normalize();
                        for (int i = -1; i <= 1; i++) {
                            bolt(from, aim.rotateY(i * 0.12f), 0.45, 0.7);
                        }
                    }
                }
                sound("saint_parry", 0.6f);
            }
        }
    }

    /** One tick of everything it has in the air or on the ground (the game calls it; so do the tests, for a villain whose mind is off). */
    public void tickForTest() {
        clock++;
        later();
        marks();
        lingering();
    }

    private void later() {
        for (int i = 0; i < later.size(); i++) {   // (by index: what runs may add more)
            Later l = later.get(i);
            if (clock >= l.at()) {
                later.remove(i--);
                if (isAlive()) {
                    l.what().run();
                }
            }
        }
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (life >= 0 && --life <= 0 && marks.isEmpty()) {   // an illusion goes when its blow has landed
            puff(getPos().add(0, 1, 0), 16);
            discard();
            return;
        }
        clock++;
        later();
        marks();
        lingering();
        if (phantom) {
            getNavigation().stop();
            return;
        }
        if (stance() != NONE && age >= next) {
            dataTracker.set(POSE, NONE);
        }
        if (age == 8 && !schooled) {   // beside Tensura: its skills, a moment after Tensura has made it ready
            schooled = true;
            Tensura.school(this, who().knows);
        }
        if (age % 20 == 0) {
            match = 1;
            if (LivingWorld.settings().villainsMatchChallengers) {
                double own = Tensura.ep(this), best = 0;
                for (PlayerEntity p : getWorld().getEntitiesByClass(PlayerEntity.class, getBoundingBox().expand(26), p -> !p.isSpectator() && !p.isCreative())) {
                    best = Math.max(best, Tensura.ep(p));
                }
                match = risen(own, best);
            }
        }
        LivingEntity target = getTarget();
        if (target == null || !target.isAlive()) {
            if (++alone > 200 && getHealth() < getMaxHealth()) {   // everybody ran: it is whole again when they come back, and has its great skill to show them again
                setHealth(getMaxHealth());
                half = false;
                later.clear();
            }
            return;
        }
        alone = 0;
        if (age % 20 == 0) {
            watch(target);
        }
        if (half && --great <= 0 && squaredDistanceTo(target) < 30 * 30) {
            great(target);
            say("ult");
            great = 440 + random.nextInt(120);
            cooldown = Math.max(cooldown, 110);
            return;
        }
        if (!entered) {
            entered = true;
            say("enter");
            cooldown = 50;
        }
        if (--cooldown <= 0 && squaredDistanceTo(target) < 30 * 30) {
            Who w = who();
            int i = random.nextInt(w.moves.length);
            cast(w.moves[i], target);
            if (age - lastSpoke > 60) {
                say("m" + (i + 1));
            }
            cooldown = (half ? 50 : 80) + random.nextInt(20);
        }
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putString("Who", who().id);
        nbt.putInt("Depth", depth);
        nbt.putBoolean("Entered", entered);
        nbt.putBoolean("Half", half);
        nbt.putBoolean("Schooled", schooled);
        nbt.putBoolean("Phantom", phantom);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        dataTracker.set(WHO, Who.of(nbt.getString("Who")).ordinal());
        depth = Math.max(1, nbt.getInt("Depth"));
        entered = nbt.getBoolean("Entered");
        half = nbt.getBoolean("Half");
        schooled = nbt.getBoolean("Schooled");
        phantom = nbt.getBoolean("Phantom");
        if (phantom) {
            life = 1;   // an illusion does not outlive the moment it was made in
        }
    }
}
