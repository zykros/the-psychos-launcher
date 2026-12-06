package zavi.psychotokens.pets;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import zavi.psychotokens.Invasions;
import zavi.psychotokens.Portals;
import zavi.psychotokens.PsychoTokens;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The pet that is out with each player. It keeps beside and a little
 * behind them, potters about when they stand still, runs to fetch things
 * lying on the ground into the pet storage, calls out when a monster comes
 * near, and dozes off if nothing happens for a while.
 *
 * It is a picture in the world (a display entity) with an unseen "touch"
 * box around it so it can be clicked; nothing in the world can hurt or
 * move it. What it is doing is written on its item, which is how a
 * player's game knows which way to animate it.
 */
public final class PetCompanions {
    private static final double FETCH_REACH = 7, ALERT_REACH = 12, FIGHT_REACH = 9, TOO_FAR = 22;
    private static final int ALERT_GAP = 20 * 20, SLEEPY_AFTER = 20 * 45;

    private static final class Companion {
        final ServerPlayerEntity player;
        final ServerWorld world;
        final Pets.Pet pet;
        final int side; // which side of the player it keeps to
        Entity body, touch;
        Vec3d pos;
        int state = Pets.IDLE, shown = -1, stateUntil;
        Vec3d wander = Vec3d.ZERO;
        int wanderAt, zoomUntil;
        double zoomAngle;
        ItemEntity fetching;
        Vec3d lastPlayerPos;
        int stillFor, alertAfter, calmFor = 3; // starts calm: no monster has been seen yet
        boolean fighting;

        Companion(ServerPlayerEntity player, Pets.Pet pet) {
            this.player = player;
            this.world = player.getServerWorld();
            this.pet = pet;
            this.side = player.getRandom().nextBoolean() ? 1 : -1;
            this.pos = beside(player, side);
            this.lastPlayerPos = player.getPos();
        }
    }

    private static final Map<UUID, Companion> out = new HashMap<>();

    private PetCompanions() {}

    private static Vec3d beside(ServerPlayerEntity player, int side) {
        double angle = Math.toRadians(player.getYaw()) + Math.PI / 2 + side * Math.toRadians(140);
        return player.getPos().add(Math.cos(angle) * 1.25, 0, Math.sin(angle) * 1.25);
    }

    /** The pet a player has out now, or null. */
    public static Pets.Pet petOf(ServerPlayerEntity player) {
        Companion c = out.get(player.getUuid());
        return c == null ? null : c.pet;
    }

    /** For the tests: where it is, what it is doing, its picture and its touch box. */
    public static Vec3d positionOf(ServerPlayerEntity player) {
        Companion c = out.get(player.getUuid());
        return c == null ? null : c.pos;
    }

    public static int stateOf(ServerPlayerEntity player) {
        Companion c = out.get(player.getUuid());
        return c == null ? -1 : c.state;
    }

    public static Entity bodyOf(ServerPlayerEntity player) {
        Companion c = out.get(player.getUuid());
        return c == null ? null : c.body;
    }

    public static Entity touchOf(ServerPlayerEntity player) {
        Companion c = out.get(player.getUuid());
        return c == null ? null : c.touch;
    }

    /** Whose pet a touch box belongs to, or null if it is not one. */
    public static ServerPlayerEntity ownerOfTouch(Entity entity) {
        for (Companion c : out.values()) {
            if (c.touch == entity || c.body == entity) {
                return c.player;
            }
        }
        return null;
    }

    /** Brings out, changes or puts away a player's pet to match what they have chosen. */
    public static void refresh(ServerPlayerEntity player) {
        PetBag.Of bag = PetBag.of(player);
        Pets.Pet wanted = player.isRemoved() || player.isSpectator() || bag.waiting() ? null : Pets.byId(bag.active); // a pet waiting at a grave is not out
        Companion have = out.get(player.getUuid());
        if (have != null && (have.pet != wanted || have.player != player || have.world != player.getServerWorld())) {
            clear(have);
            out.remove(player.getUuid());
            have = null;
        }
        if (have == null && wanted != null) {
            Companion c = new Companion(player, wanted);
            out.put(player.getUuid(), c);
            sound(c.world, c.pos, "pet.summon", 0.7f, 1f);
        }
    }

    public static void tick(MinecraftServer server) {
        PetGraves.tick(server);
        if (server.getTicks() % 20 == 0) { // who is here, and with which pet
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                refresh(player);
            }
        }
        for (Iterator<Companion> it = out.values().iterator(); it.hasNext(); ) {
            Companion c = it.next();
            if (c.player.isRemoved() || c.player.getServerWorld() != c.world) { // gone, or gone elsewhere: it follows at the next look
                clear(c);
                it.remove();
            } else {
                advance(server, c);
            }
        }
    }

    private static void advance(MinecraftServer server, Companion c) {
        ServerPlayerEntity p = c.player;
        int now = server.getTicks();
        Random random = c.world.getRandom();
        PetBag.Of bag = PetBag.of(p);

        // Has the player moved? A pet left standing long enough dozes off, and wakes when they move.
        double moved = p.getPos().squaredDistanceTo(c.lastPlayerPos);
        c.lastPlayerPos = p.getPos();
        c.stillFor = moved > 0.0004 ? 0 : c.stillFor + 1;

        if (now % 20 == 7) {
            lookOut(c, now);
        }
        if (now % 10 == 3 && c.fetching == null && bag.pickup && PsychoTokens.config().petsFetchItems && !c.fighting) {
            c.fetching = somethingToFetch(c, bag);
        }
        if (c.fetching != null && (!c.fetching.isAlive() || c.fetching.getWorld() != c.world || !bag.hasRoomFor(c.fetching.getStack())
                || c.fetching.squaredDistanceTo(p) > (FETCH_REACH + 4) * (FETCH_REACH + 4))) {
            c.fetching = null;
        }

        // Where it wants to be: at the thing it is fetching, or its place beside the player, give or take a wander.
        final boolean asleep = c.fetching == null && c.stillFor > SLEEPY_AFTER && now >= c.stateUntil && !c.fighting;
        if (now >= c.wanderAt) { // a new spot to potter to, often; and now and then a burst of the zoomies
            c.wanderAt = now + 25 + random.nextInt(60);
            double angle = random.nextDouble() * Math.PI * 2, far = random.nextDouble() * (c.stillFor > 40 ? 2.0 : 0.5);
            c.wander = new Vec3d(Math.cos(angle) * far, 0, Math.sin(angle) * far);
            if (c.stillFor > 60 && !asleep && random.nextInt(9) == 0) {
                c.zoomUntil = now + 45 + random.nextInt(40);
                c.zoomAngle = random.nextDouble() * Math.PI * 2;
            }
        }
        Vec3d goal;
        boolean zooming = now < c.zoomUntil && c.fetching == null && !asleep;
        if (c.fetching != null) {
            goal = c.fetching.getPos();
        } else if (zooming) { // tearing round and round the player
            c.zoomAngle += 0.32 * c.side;
            goal = p.getPos().add(Math.cos(c.zoomAngle) * 1.5, 0, Math.sin(c.zoomAngle) * 1.5);
        } else {
            goal = beside(p, c.side).add(c.wander);
        }
        Vec3d to = goal.subtract(c.pos).multiply(1, 0, 1);
        double far = to.length();
        if (c.pos.squaredDistanceTo(p.getPos()) > TOO_FAR * TOO_FAR) { // left behind (a teleport, a fall): it pops up beside them
            c.pos = beside(p, c.side);
            far = 0;
        }
        double step = 0;
        if (!asleep && far > 0.12) {
            double speed = c.fetching != null ? 0.44 : zooming ? 0.4 : far > 6 ? 0.55 : Math.min(0.30, far * 0.3);
            step = Math.min(far, speed);
            c.pos = c.pos.add(to.multiply(step / far));
        }
        // Up and down: floaters hover at chest height; the rest keep to the ground (and where there is none, to the player's height).
        double wantY;
        if (c.pet.floats()) {
            wantY = (c.fetching != null ? c.fetching.getY() + 0.2 : p.getY() + 1.15); // at the player's shoulder
        } else {
            Double ground = Invasions.ground(c.world, c.pos.x, c.pos.y, c.pos.z);
            wantY = ground != null ? ground : p.getY();
        }
        c.pos = new Vec3d(c.pos.x, c.pos.y + Math.max(-0.6, Math.min(0.6, (wantY - c.pos.y) * 0.5)), c.pos.z);

        // Reached what it was fetching: into the storage it goes.
        if (c.fetching != null && c.fetching.getPos().squaredDistanceTo(c.pos.x, c.fetching.getY(), c.pos.z) < 1.0) {
            ItemStack stack = c.fetching.getStack();
            if (bag.store(stack) > 0) {
                PetBag.changed(p);
                sound(c.world, c.pos, "pet.pickup", 0.6f, 0.9f + random.nextFloat() * 0.3f);
                if (stack.isEmpty()) {
                    c.fetching.discard();
                } else {
                    c.fetching.setStack(stack);
                }
                feel(c, Pets.HAPPY, 12, now);
            }
            c.fetching = null;
        }

        // What it is doing, for the player's game to animate.
        if (now >= c.stateUntil) {
            c.state = asleep ? Pets.ASLEEP : step > 0.03 ? Pets.MOVING : Pets.IDLE;
        }
        show(c);
    }

    /** Looks for monsters near the player: calls out about a new one, and keeps out of the way while they are about. */
    private static void lookOut(Companion c, int now) {
        ServerPlayerEntity p = c.player;
        LivingEntity nearest = null;
        double nearestSq = Double.MAX_VALUE;
        for (MobEntity mob : c.world.getEntitiesByClass(MobEntity.class, new Box(p.getBlockPos()).expand(ALERT_REACH), m -> m.isAlive() && (m instanceof Monster || m.getTarget() == p))) {
            double d = mob.squaredDistanceTo(p);
            if (d < nearestSq) {
                nearestSq = d;
                nearest = mob;
            }
        }
        boolean fight = nearest != null && nearestSq < FIGHT_REACH * FIGHT_REACH;
        c.calmFor = fight ? 0 : c.calmFor + 1;
        c.fighting = fight || c.calmFor < 3; // its touch box stays out of the way of sword swings until things have been quiet a few seconds
        if (nearest != null && now >= c.alertAfter && PsychoTokens.config().petsWarnOfMonsters) {
            c.alertAfter = now + ALERT_GAP;
            c.stillFor = 0;
            feel(c, Pets.ALERT, 50, now);
            sound(c.world, c.pos, "pet." + c.pet.voice() + ".alert", 0.9f, 1f);
            p.sendMessage(Text.literal("⚠ " + c.pet.name() + " has spotted ").formatted(Formatting.YELLOW)
                    .append(nearest.getType().getName().copy().formatted(Formatting.RED)).append(Text.literal(" nearby!").formatted(Formatting.YELLOW)), true);
        }
    }

    /** The nearest thing lying about that the storage has room for (not what the player has only just thrown down). */
    private static ItemEntity somethingToFetch(Companion c, PetBag.Of bag) {
        ServerPlayerEntity p = c.player;
        ItemEntity best = null;
        double bestSq = Double.MAX_VALUE;
        for (ItemEntity item : c.world.getEntitiesByClass(ItemEntity.class, new Box(p.getBlockPos()).expand(FETCH_REACH), e -> e.isAlive() && !e.cannotPickup())) {
            if (item.getItemAge() < 30 || (item.getOwner() == p && item.getItemAge() < 200) || !bag.hasRoomFor(item.getStack())) {
                continue;
            }
            double d = item.squaredDistanceTo(c.pos.x, c.pos.y, c.pos.z);
            if (d < bestSq) {
                bestSq = d;
                best = item;
            }
        }
        return best;
    }

    private static void feel(Companion c, int state, int ticks, int now) {
        c.state = state;
        c.stateUntil = now + ticks;
    }

    /** A player clicked a pet: its owner opens the storage (or, sneaking, the pets screen); anyone else just makes it happy. */
    public static boolean touched(ServerPlayerEntity by, Entity entity, boolean attack) {
        if (PetGraves.touched(by, entity)) {
            return true;
        }
        ServerPlayerEntity owner = ownerOfTouch(entity);
        if (owner == null) {
            return false;
        }
        Companion c = out.get(owner.getUuid());
        int now = by.getServer().getTicks();
        if (attack || by != owner) {
            c.stillFor = 0;
            feel(c, Pets.HAPPY, 40, now);
            sound(c.world, c.pos, "pet." + c.pet.voice() + ".happy", 0.8f, 0.95f + c.world.getRandom().nextFloat() * 0.2f);
        } else if (by.isSneaking()) {
            PetNet.open(by);
        } else {
            feel(c, Pets.HAPPY, 20, now);
            PetStorageHandler.open(by, 0);
        }
        return true;
    }

    /** Puts the picture and the touch box where the pet is, making them if need be. */
    private static void show(Companion c) {
        float size = c.pet.rarity().size;
        if (c.body == null || c.body.isRemoved()) {
            c.shown = c.state;
            c.body = picture(c.world, c.pet, c.state, c.pos);
        }
        c.body.setPosition(c.pos.x, c.pos.y, c.pos.z);
        if (c.shown != c.state) {
            c.shown = c.state;
            NbtCompound nbt = c.body.writeNbt(new NbtCompound());
            nbt.put("item", c.pet.icon(c.state).encode(c.world.getRegistryManager()));
            c.body.readNbt(nbt);
        }
        if (c.fighting) {
            Portals.remove(c.touch);
            c.touch = null;
        } else {
            if (c.touch == null || c.touch.isRemoved()) {
                c.touch = touchBox(c.world, c.pet, c.pos);
            }
            c.touch.setPosition(c.pos.x, c.pos.y, c.pos.z);
        }
    }

    /** A pet's picture in the world. */
    static Entity picture(ServerWorld world, Pets.Pet pet, int state, Vec3d at) {
        float size = pet.rarity().size;
        return Portals.display(world, EntityType.ITEM_DISPLAY, at, nbt -> {
            nbt.put("item", pet.icon(state).encode(world.getRegistryManager()));
            nbt.putString("item_display", "fixed");
            nbt.putString("billboard", "center"); // always full face to whoever is looking, even from above
            nbt.putInt("teleport_duration", 3);
            nbt.putFloat("shadow_radius", size * 0.45f); // a soft shadow under it, so so small a thing sits on the ground
            nbt.putFloat("shadow_strength", 0.7f);
            NbtCompound t = Portals.scale(size);
            t.put("translation", floats(0, size / 2, 0)); // its feet, not its middle, are where it stands
            nbt.put("transformation", t);
        });
    }

    /** The unseen box around a pet that takes the clicks. */
    static Entity touchBox(ServerWorld world, Pets.Pet pet, Vec3d at) {
        float size = pet.rarity().size;
        return Portals.display(world, EntityType.INTERACTION, at, nbt -> {
            nbt.putFloat("width", Math.max(0.6f, size * 1.1f));  // bigger than so tiny a pet, or it could hardly be clicked
            nbt.putFloat("height", Math.max(0.6f, size * 1.2f));
            nbt.putBoolean("response", true);
        });
    }

    private static net.minecraft.nbt.NbtList floats(float... values) {
        net.minecraft.nbt.NbtList list = new net.minecraft.nbt.NbtList();
        for (float v : values) {
            list.add(net.minecraft.nbt.NbtFloat.of(v));
        }
        return list;
    }

    /** One of the mod's own sounds (they are in the jar every player has; a game without it stays quiet). */
    public static void sound(ServerWorld world, Vec3d at, String name, float volume, float pitch) {
        world.playSound(null, at.x, at.y, at.z, SoundEvent.of(Identifier.of("psychotokens", name)), SoundCategory.NEUTRAL, volume, pitch);
    }

    public static void sound(ServerPlayerEntity player, String name, float volume, float pitch) {
        sound(player.getServerWorld(), player.getPos(), name, volume, pitch);
    }

    private static void clear(Companion c) {
        Portals.remove(c.body);
        Portals.remove(c.touch);
        c.body = null;
        c.touch = null;
    }

    /** Puts every pet away (the server is stopping, or a test is tidying up). They come back out by themselves. */
    public static void stopAll(MinecraftServer server) {
        PetGraves.stopAll();
        for (Companion c : out.values()) {
            clear(c);
        }
        out.clear();
    }

    /** For the tests: runs one tick of a player's pet (the server's own tick only knows players who are really online). */
    public static void step(ServerPlayerEntity player) {
        Companion c = out.get(player.getUuid());
        if (c != null) {
            advance(player.getServer(), c);
        }
    }
}
