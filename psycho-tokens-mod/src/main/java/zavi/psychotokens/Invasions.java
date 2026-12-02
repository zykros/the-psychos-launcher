package zavi.psychotokens;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Psycho invasions: now and then, for no reason, a big Psycho head opens
 * its mouth near a player, a handful of tiny Psychos hop out, potter about
 * around the player for three to ten seconds, then hop back in, and it
 * closes, leaving a few tokens where it stood. Nothing is hurt, moved or
 * changed.
 *
 * Their voices are the game's witch, played very low for the big one's
 * cackle and very high for the little ones' giggles, so nobody needs any
 * sound files.
 *
 * All of it is display entities, as the portal's head is, so players need
 * nothing installed, and a leftover from a restart is cleared away.
 */
public final class Invasions {
    public static final int MOUTH_OPENS = 10;      // ticks after the head appears
    public static final int FIRST_OUT = 14;        // the first little one hops out
    public static final int EVERY = 2;             // then one every so many ticks
    public static final int SHORTEST = 60, LONGEST = 200; // they stay out 3 to 10 seconds, a different time each visit
    private static final int GIVE_UP = 200;        // a straggler that cannot get back is taken away after this
    private static final float HEAD_SIZE = 3.5f, MINI_SIZE = 0.5f;
    private static final double SPEED = 0.17;      // blocks a tick
    private static final double TOO_FAR = 28;      // the player has left: they hurry home
    private static final int AT_ONCE = 6;          // visits going on across the server
    private static final int[] FACES = {Warp.Kind.DEATH.model, Warp.Kind.HOME.model, Warp.Kind.PORTAL.model, Warp.Kind.SUMMON.model};
    private static final Vector3f PURPLE = new Vector3f(0.75f, 0.35f, 1f);

    private static final class Mini {
        final Entity entity;
        Vec3d pos, target;
        final double phase;
        boolean goingHome;

        Mini(Entity entity, Vec3d pos, Vec3d target, double phase) {
            this.entity = entity;
            this.pos = pos;
            this.target = target;
            this.phase = phase;
        }
    }

    private static final class Visit {
        final ServerPlayerEntity player;
        final ServerWorld world;
        final Vec3d door; // the ground under the big head's mouth
        final int count;
        final int stay; // ticks out and about before they head home
        final int tokens; // what they leave behind
        boolean playerLeft;
        Entity head;
        int headModel;
        final List<Mini> minis = new ArrayList<>();
        int tick, out;
        int homeFrom = -1; // when they started going home

        Visit(ServerPlayerEntity player, Vec3d door, int count, int stay, int tokens) {
            this.stay = stay;
            this.tokens = tokens;
            this.player = player;
            this.world = player.getServerWorld();
            this.door = door;
            this.count = count;
        }
    }

    private static final List<Visit> visits = new ArrayList<>();
    private static final Map<UUID, Integer> nextAt = new HashMap<>(); // server tick of each player's next visit

    private Invasions() {}

    public static boolean isVisiting(ServerPlayerEntity player) {
        return visits.stream().anyMatch(v -> v.player == player);
    }

    /** For the tests. */
    public static int minisOut(ServerPlayerEntity player) {
        return visits.stream().filter(v -> v.player == player).mapToInt(v -> v.minis.size()).findFirst().orElse(0);
    }

    public static Entity headFor(ServerPlayerEntity player) {
        for (Visit v : visits) {
            if (v.player == player) {
                return v.head;
            }
        }
        return null;
    }

    public static List<Entity> entitiesOf(ServerPlayerEntity player) {
        List<Entity> out = new ArrayList<>();
        for (Visit v : visits) {
            if (v.player == player) {
                v.minis.forEach(m -> out.add(m.entity));
                if (v.head != null) {
                    out.add(v.head);
                }
            }
        }
        return out;
    }

    public static List<Vec3d> miniPositions(ServerPlayerEntity player) {
        List<Vec3d> out = new ArrayList<>();
        for (Visit v : visits) {
            if (v.player == player) {
                v.minis.forEach(m -> out.add(m.pos));
            }
        }
        return out;
    }

    /**
     * How long until a player's next visit, in ticks: somewhere between
     * half and one and a half times the usual gap, so they cannot be
     * predicted. None at all (-1) when the gap in the settings is 0.
     */
    public static int nextDelay(double minutes, Random random) {
        if (minutes <= 0) {
            return -1;
        }
        return Math.max(200, (int) (minutes * 1200 * (0.5 + random.nextDouble())));
    }

    /** Starts a visit to a player now, of a random length. False if one cannot start (they are busy with one, or dead, or watching as a spectator). */
    public static boolean start(ServerPlayerEntity player) {
        return start(player, SHORTEST + player.getRandom().nextInt(LONGEST - SHORTEST + 1));
    }

    /** The same, with the little ones staying out a given number of ticks. */
    public static boolean start(ServerPlayerEntity player, int stay) {
        Config c = PsychoTokens.config();
        int least = Math.max(0, c.invasionTokensMin), most = Math.max(least, c.invasionTokensMax);
        return start(player, stay, c.invasionMinis, least + (most > least ? player.getRandom().nextInt(most - least + 1) : 0));
    }

    /** The same, saying how many little ones come and how many tokens they leave. */
    public static boolean start(ServerPlayerEntity player, int stay, int minis, int tokens) {
        if (isVisiting(player) || DeathNote.isHappeningTo(player) || !player.isAlive() || player.isSpectator() || visits.size() >= AT_ONCE) {
            return false;
        }
        ServerWorld world = player.getServerWorld();
        Random random = world.getRandom();
        Vec3d door = null;
        // In front of the player, a little to one side or the other, so they see it arrive; if there
        // is no ground there, further round, and in the end anywhere about them.
        double facing = Math.toRadians(player.getYaw()) + Math.PI / 2;
        for (int i = 0; i < 12 && door == null; i++) {
            double spread = i < 4 ? 0.7 : i < 8 ? 1.8 : Math.PI;
            double angle = facing + (random.nextDouble() * 2 - 1) * spread, far = 5 + random.nextDouble() * 2.5;
            double x = player.getX() + Math.cos(angle) * far, z = player.getZ() + Math.sin(angle) * far;
            Double y = ground(world, x, player.getY(), z);
            if (y != null) {
                door = new Vec3d(x, y, z);
            }
        }
        if (door == null) { // nowhere to stand it (the player is flying, say): in the air in front of them
            Vec3d look = player.getRotationVec(1f).multiply(1, 0, 1);
            look = look.lengthSquared() < 0.01 ? new Vec3d(0, 0, 1) : look.normalize();
            door = player.getPos().add(look.multiply(6));
        }
        int count = Math.max(1, Math.min(24, minis));
        visits.add(new Visit(player, door, count, Math.max(SHORTEST, Math.min(LONGEST, stay)), Math.max(0, Math.min(64, tokens))));
        // The big Psycho's arrival: a deep cackle over the hum of a portal.
        world.playSound(null, door.x, door.y, door.z, SoundEvents.BLOCK_PORTAL_TRIGGER, SoundCategory.NEUTRAL, 0.4f, 1.5f);
        world.playSound(null, door.x, door.y, door.z, SoundEvents.ENTITY_WITCH_CELEBRATE, SoundCategory.NEUTRAL, 1.0f, 0.5f);
        player.sendMessage(Text.literal("✦ The Psychos have come to visit.").formatted(Formatting.LIGHT_PURPLE), true);
        return true;
    }

    public static void tick(MinecraftServer server) {
        if (server.getTicks() % 20 == 0) {
            schedule(server);
        }
        for (Iterator<Visit> it = visits.iterator(); it.hasNext(); ) {
            Visit visit = it.next();
            if (!advance(visit)) {
                clear(visit);
                it.remove();
            }
        }
    }

    /** Once a second: starts the visit of anyone whose time has come, and sets the time of the next. */
    private static void schedule(MinecraftServer server) {
        double minutes = PsychoTokens.config().invasionEveryMinutes;
        int now = server.getTicks();
        List<ServerPlayerEntity> online = server.getPlayerManager().getPlayerList();
        nextAt.keySet().removeIf(id -> online.stream().noneMatch(p -> p.getUuid().equals(id)));
        if (minutes <= 0) {
            nextAt.clear();
            return;
        }
        for (ServerPlayerEntity player : online) {
            Integer at = nextAt.get(player.getUuid());
            if (at == null) {
                nextAt.put(player.getUuid(), now + nextDelay(minutes, player.getRandom()));
            } else if (now >= at) {
                // If it cannot start just now (they are dead, or mid Death Note), try again in a minute.
                nextAt.put(player.getUuid(), now + (start(player) ? nextDelay(minutes, player.getRandom()) : 1200));
            }
        }
    }

    /** One tick of a visit. False when it is over. */
    private static boolean advance(Visit v) {
        ServerPlayerEntity p = v.player;
        int t = v.tick++;
        boolean playerGone = p.isRemoved() || p.getWorld() != v.world || p.getPos().squaredDistanceTo(v.door) > TOO_FAR * TOO_FAR;
        v.playerLeft = v.playerLeft || playerGone;
        Random random = v.world.getRandom();

        // The big head: appears shut, opens, and shuts again when everyone is home.
        boolean allOut = v.out >= v.count;
        boolean everyoneHome = allOut && v.minis.isEmpty();
        if (v.head == null) {
            v.headModel = Warp.Kind.PORTAL.model;
            v.head = Portals.display(v.world, EntityType.ITEM_DISPLAY, v.door.add(0, HEAD_SIZE / 2, 0), nbt -> {
                nbt.put("item", Portals.face(v.world, v.headModel));
                nbt.putString("item_display", "fixed");
                nbt.putString("billboard", "vertical");
                nbt.put("transformation", Portals.scale(HEAD_SIZE));
            });
        }
        int model = t >= MOUTH_OPENS && !everyoneHome ? Portals.OPEN_MOUTH_MODEL : Warp.Kind.PORTAL.model;
        if (model != v.headModel && !v.head.isRemoved()) {
            v.headModel = model;
            NbtCompound nbt = v.head.writeNbt(new NbtCompound());
            nbt.put("item", Portals.face(v.world, model));
            v.head.readNbt(nbt);
            sound(v, v.door, model == Portals.OPEN_MOUTH_MODEL ? SoundEvents.BLOCK_END_PORTAL_FRAME_FILL : SoundEvents.BLOCK_ENDER_CHEST_CLOSE, 0.6f, 0.7f);
            if (everyoneHome) {
                v.homeFrom = t; // reused as "the mouth shut at"
            }
        }
        if (everyoneHome) {
            if (t - v.homeFrom >= 20) { // a second with its mouth shut, then gone
                v.world.spawnParticles(new DustParticleEffect(PURPLE, 1.5f), v.door.x, v.door.y + HEAD_SIZE / 2, v.door.z, 14, 0.8, 0.8, 0.8, 0);
                leaveTokens(v, random);
                return false;
            }
            return true;
        }

        // Out they hop, one at a time.
        if (!playerGone && v.homeFrom < 0 && t >= FIRST_OUT && v.out < v.count && (t - FIRST_OUT) % EVERY == 0) {
            int face = FACES[random.nextInt(FACES.length)];
            Vec3d from = v.door.add(0, 0.4, 0);
            Entity e = Portals.display(v.world, EntityType.ITEM_DISPLAY, from, nbt -> {
                nbt.put("item", Portals.face(v.world, face));
                nbt.putString("item_display", "fixed");
                nbt.putString("billboard", "center");
                nbt.putInt("teleport_duration", 2);
                nbt.put("transformation", Portals.scale(MINI_SIZE));
            });
            v.minis.add(new Mini(e, v.door, around(p, random), random.nextDouble() * 6));
            v.out++;
            sound(v, v.door, SoundEvents.ENTITY_WITCH_AMBIENT, 0.45f, 1.75f + random.nextFloat() * 0.25f); // a tiny giggle
        }

        // Time to go home: when they have pottered long enough, or the player has gone.
        if (v.homeFrom < 0 && (playerGone || t >= FIRST_OUT + v.stay)) {
            v.homeFrom = t;
            v.out = v.count; // nobody else comes out
        }

        for (int i = 0; i < v.minis.size(); i++) {
            Mini m = v.minis.get(i);
            if (v.homeFrom >= 0 && !m.goingHome && t >= v.homeFrom + i * 3) { // in a straggling line, not all at once
                m.goingHome = true;
                m.target = v.door;
            }
            step(v, m, t, random);
        }
        // Home, or lost for too long: gone, with a little pop.
        for (Iterator<Mini> it = v.minis.iterator(); it.hasNext(); ) {
            Mini m = it.next();
            boolean home = m.goingHome && flat(m.pos, v.door) < 0.6;
            if (home || (v.homeFrom >= 0 && t > v.homeFrom + GIVE_UP)) {
                if (home) {
                    sound(v, v.door, SoundEvents.ENTITY_ITEM_PICKUP, 0.35f, 1.4f + random.nextFloat() * 0.4f);
                }
                Portals.remove(m.entity);
                it.remove();
            }
        }
        if (!playerGone && t % 14 == 7 && !v.minis.isEmpty()) { // the little ones chatter as they go
            sound(v, v.minis.get(random.nextInt(v.minis.size())).pos, random.nextBoolean() ? SoundEvents.ENTITY_WITCH_CELEBRATE : SoundEvents.ENTITY_WITCH_AMBIENT,
                    0.4f, 1.8f + random.nextFloat() * 0.2f);
        }
        return true;
    }

    /** Moves a little one a hop nearer where it is going; arrived, it picks somewhere new near the player. */
    private static void step(Visit v, Mini m, int t, Random random) {
        Vec3d to = m.target.subtract(m.pos).multiply(1, 0, 1);
        double left = to.length();
        if (left < 0.4 && !m.goingHome) {
            m.target = around(v.player, random);
        } else if (left > 0.01) {
            Vec3d move = to.multiply(Math.min(1, (m.goingHome ? SPEED * 1.6 : SPEED) / left));
            double x = m.pos.x + move.x, z = m.pos.z + move.z;
            Double y = ground(v.world, x, m.pos.y, z);
            if (y == null) {
                y = m.pos.y; // over a drop or into a wall: carry on level
            }
            m.pos = new Vec3d(x, m.pos.y + Math.max(-0.5, Math.min(0.5, y - m.pos.y)), z); // up and down steps, not through the floor
        }
        double hop = Math.abs(Math.sin((t + m.phase * 10) * 0.42)) * 0.45;
        m.entity.setPosition(m.pos.x, m.pos.y + MINI_SIZE / 2 + hop, m.pos.z);
    }

    /** Somewhere near the player for a little one to potter to. */
    private static Vec3d around(ServerPlayerEntity player, Random random) {
        double angle = random.nextDouble() * Math.PI * 2, far = 1.4 + random.nextDouble() * 3.2;
        return new Vec3d(player.getX() + Math.cos(angle) * far, player.getY(), player.getZ() + Math.sin(angle) * far);
    }

    private static double flat(Vec3d a, Vec3d b) {
        return Math.sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z));
    }

    /** The height of the ground at a spot, looking a few blocks up and down from a height; null if there is none. */
    static Double ground(ServerWorld world, double x, double nearY, double z) {
        BlockPos.Mutable at = new BlockPos.Mutable();
        int base = (int) Math.floor(nearY + 0.01);
        for (int dy = 2; dy >= -4; dy--) {
            at.set(Math.floor(x), base + dy, Math.floor(z));
            BlockState here = world.getBlockState(at);
            BlockState below = world.getBlockState(at.down());
            if (here.getCollisionShape(world, at).isEmpty() && below.isSideSolidFullSquare(world, at.down(), Direction.UP)) {
                return (double) at.getY();
            }
        }
        return null;
    }

    private static void sound(Visit v, Vec3d at, SoundEvent sound, float volume, float pitch) {
        v.world.playSound(null, at.x, at.y, at.z, sound, SoundCategory.NEUTRAL, volume, pitch);
    }

    /** A parting gift where the head stood: a few tokens, unless the player walked off before the end. */
    private static void leaveTokens(Visit v, Random random) {
        int tokens = v.tokens;
        if (tokens <= 0 || v.playerLeft) {
            return;
        }
        net.minecraft.entity.ItemEntity drop = new net.minecraft.entity.ItemEntity(v.world, v.door.x, v.door.y + 0.6, v.door.z, Tokens.create(Math.min(64, tokens)), 0, 0.25, 0);
        v.world.spawnEntity(drop);
        sound(v, v.door, SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 0.8f);
    }

    private static void clear(Visit v) {
        for (Mini m : v.minis) {
            Portals.remove(m.entity);
        }
        v.minis.clear();
        Portals.remove(v.head);
        v.head = null;
    }

    /** Ends every visit at once (the server is stopping, or a test is tidying up). */
    public static void stopAll(MinecraftServer server) {
        for (Visit v : visits) {
            clear(v);
        }
        visits.clear();
        nextAt.clear();
    }
}
