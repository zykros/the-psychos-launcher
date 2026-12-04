package zavi.livingworld;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * War between the nations, fought where it can be seen.
 *
 * Two nations whose standing with one another sinks low enough go to
 * war. While it lasts each may raise an army, which marches by road
 * (see Travel) from a place it holds to the nearest place the enemy
 * holds, and lays siege to it. A siege is a count of attackers against
 * the place's garrison: with nobody near it is settled by the dice a
 * few at a time, and with a player near it is fought at the south gate
 * by real soldiers, each death taking one off its side's count. If the
 * garrison is spent the place changes hands: the victor's standard
 * goes up at the gate, its guards replace the old ones, its lord goes
 * into exile and its people take to the road as refugees. A war ends
 * in a truce when one side is spent or both are weary, and what was
 * taken stays taken until somebody takes it back.
 *
 * Nothing here is measured against the player: an army is as strong
 * as its nation made it. A player takes a side by fighting for it.
 */
public final class War {
    /** Two nations at war: since which day, and how many times each has had the better of it. */
    public static final class Conflict {
        public Faction a, b;
        public long since;
        public int aWins, bWins;

        public boolean between(Faction x, Faction y) {
            return a == x && b == y || a == y && b == x;
        }

        void won(Faction who) {
            if (who == a) {
                aWins++;
            } else {
                bWins++;
            }
        }
    }

    /** An army before a place: how many of it are left (the garrison is the place's own). */
    public static final class Siege {
        public int id;
        public long place;
        public Faction attacker;
        public int host;
        public long began;
        public int clock;
        // While somebody is near enough to see it:
        public boolean shown, pinned;
        /** How far before the gate the host forms up (the tests draw it in, to stay on their own ground). */
        public int stand = 22;
        public final List<UUID> attackers = new ArrayList<>(), defenders = new ArrayList<>();
        public final Map<UUID, ServerPlayerEntity> forDefence = new HashMap<>(), forAttack = new HashMap<>();
    }

    private static int clock;

    private War() {}

    // ---- who is at war ----

    public static Conflict conflict(WorldState state, Faction a, Faction b) {
        for (Conflict c : state.wars) {
            if (c.between(a, b)) {
                return c;
            }
        }
        return null;
    }

    public static boolean atWar(WorldState state, Faction a, Faction b) {
        return a != b && conflict(state, a, b) != null;
    }

    public static Siege siege(WorldState state, Roads.Place place) {
        for (Siege s : state.sieges) {
            if (s.place == place.key()) {
                return s;
            }
        }
        return null;
    }

    /** The place a spot lies in (or just outside the walls of); null if none. */
    public static Roads.Place placeOf(WorldState state, BlockPos pos) {
        for (Roads.Place p : state.places.values()) {
            int reach = Worldgen.half(Roads.LINKED[p.kind]) + 12;
            if (Math.abs(pos.getX() - p.x) <= reach && Math.abs(pos.getZ() - p.z) <= reach) {
                return p;
            }
        }
        return null;
    }

    static String name(Roads.Place p) {
        return p.title() + (p.holder != null ? " (held by the " + p.holder.title + ")" : "");
    }

    public static Conflict declare(MinecraftServer server, WorldState state, Faction a, Faction b) {
        Conflict c = conflict(state, a, b);
        if (c != null || a == b || a == Faction.HORDE || b == Faction.HORDE) {
            return c;
        }
        c = new Conflict();
        c.a = a;
        c.b = b;
        c.since = state.day;
        state.wars.add(c);
        int rel = state.relation(a, b);
        if (rel > -75) {
            state.shift(a, b, -75 - rel);
        }
        state.tell(server, "War! The " + a.title + " and the " + b.title + " are at war.");
        // Each side's close friends grow cold towards the other.
        for (Faction f : Faction.NATIONS) {
            if (f != a && f != b) {
                if (state.relation(f, a) >= 60) {
                    state.shift(f, b, -10);
                }
                if (state.relation(f, b) >= 60) {
                    state.shift(f, a, -10);
                }
            }
        }
        sound(server.getOverworld(), null, "war_horn", 0);
        state.markDirty();
        return c;
    }

    /** A truce: the armies go home, and whoever holds a place keeps it. */
    public static void end(MinecraftServer server, WorldState state, Conflict c, String why) {
        ServerWorld world = server.getOverworld();
        state.wars.remove(c);
        for (Siege s : new ArrayList<>(state.sieges)) {
            Roads.Place t = state.places.get(s.place);
            if (t == null || c.between(s.attacker, t.holds())) {
                over(world, state, s);
            }
        }
        for (Travel.Party p : new ArrayList<>(state.parties)) {
            if (p.kind == Travel.Kind.ARMY && c.between(p.nation, p.foe)) {
                Travel.end(world, state, p);
            }
        }
        int rel = state.relation(c.a, c.b);
        if (rel < -40) {
            state.shift(c.a, c.b, -40 - rel);
        }
        Faction victor = c.aWins > c.bWins ? c.a : c.bWins > c.aWins ? c.b : null;
        if (victor != null) {
            Faction loser = victor == c.a ? c.b : c.a;
            state.grow(victor, 0, 5);
            state.grow(loser, 0, -5);
        }
        StringBuilder kept = new StringBuilder();
        for (Roads.Place p : state.places.values()) {
            if (p.holder != null && c.between(p.holder, p.nation())) {
                kept.append(" The ").append(p.holder.title).append(" keeps ").append(p.title()).append(".");
            }
        }
        state.tell(server, "The " + c.a.title + " and the " + c.b.title + " have made a truce" + why + "." + (victor != null ? " The " + victor.title + " had the better of the war." : "") + kept);
        state.markDirty();
    }

    // ---- the turning of the days ----

    /** One day of the world's quarrels: old hatreds fester into war, wars raise armies, and weary nations make truces. */
    public static void day(MinecraftServer server, WorldState state, Random random) {
        Settings settings = LivingWorld.settings();
        if (!settings.wars) {
            return;
        }
        ServerWorld world = server.getOverworld();
        Faction[] all = Faction.NATIONS;
        for (int i = 0; i < all.length; i++) {
            for (int j = i + 1; j < all.length; j++) {
                Faction a = all[i], b = all[j];
                Conflict c = conflict(state, a, b);
                int rel = state.relation(a, b);
                if (c == null) {
                    if (rel <= settings.warBelow) {
                        declare(server, state, a, b);
                    } else if (rel <= -36 && random.nextDouble() < settings.warTension) {
                        state.shift(a, b, -(2 + random.nextInt(4)));
                        if (random.nextInt(3) == 0) {
                            state.tell(server, WorldState.pick(random, "Blood has been shed on the border between the %s and the %s.", "The %s and the %s are both calling up levies.",
                                    "Riders of the %s have burned a farm of the %s.").formatted(a.title, b.title));
                        }
                    }
                    continue;
                }
                long days = state.day - c.since;
                Faction spent = state.strength(a) < 15 ? a : state.strength(b) < 15 ? b : null;
                if (spent != null) {
                    c.won(spent == a ? b : a);
                    end(server, state, c, ": the " + spent.title + " can fight no longer");
                } else if (days >= settings.warDays) {
                    end(server, state, c, " after " + days + " days of war");
                } else if (rel > -45) {
                    end(server, state, c, "");
                } else {
                    muster(world, state, a, b, random);
                    muster(world, state, b, a, random);
                    if (days % 2 == 1) {   // war wears a nation down
                        state.grow(a, -1, -1);
                        state.grow(b, -1, -1);
                    }
                }
            }
        }
    }

    /** A way by road from a place a nation holds to the nearest place its enemy holds. */
    public static final class Route {
        public Roads.Place from, to;
        /** Each road's id times two, plus one if it is walked from its second end to its first. */
        public final List<Integer> legs = new ArrayList<>();
    }

    public static Route route(WorldState state, Faction side, Faction foe) {
        Map<Long, long[]> came = new HashMap<>();   // place -> {the place before it, the leg that led here}
        ArrayDeque<Long> queue = new ArrayDeque<>();
        Map<Long, Integer> depth = new HashMap<>();
        for (Roads.Place p : state.places.values()) {
            if (p.holds() == side) {
                came.put(p.key(), null);
                depth.put(p.key(), 0);
                queue.add(p.key());
            }
        }
        while (!queue.isEmpty()) {
            long here = queue.poll();
            Roads.Place place = state.places.get(here);
            if (place != null && place.holds() == foe) {
                Route route = new Route();
                route.to = place;
                long at = here;
                while (came.get(at) != null) {
                    route.legs.add(0, (int) came.get(at)[1]);
                    at = came.get(at)[0];
                }
                route.from = state.places.get(at);
                return route.legs.isEmpty() ? null : route;
            }
            if (depth.get(here) >= 4) {
                continue;
            }
            for (Roads.Road r : state.roads) {
                long a = ChunkPos.toLong(r.ax >> 4, r.az >> 4), b = ChunkPos.toLong(r.bx >> 4, r.bz >> 4);
                long next = a == here ? b : b == here ? a : Long.MIN_VALUE;
                if (next != Long.MIN_VALUE && !came.containsKey(next) && state.places.containsKey(next)) {
                    came.put(next, new long[]{here, r.id * 2L + (b == here ? 1 : 0)});
                    depth.put(next, depth.get(here) + 1);
                    queue.add(next);
                }
            }
        }
        return null;
    }

    /** A nation at war may raise an army against the nearest place its enemy holds; with no road to one, the armies meet in the field instead. */
    public static Travel.Party muster(ServerWorld world, WorldState state, Faction side, Faction foe, Random random) {
        if (state.strength(side) < 25 || random.nextInt(2) == 0) {
            return null;
        }
        for (Travel.Party p : state.parties) {
            if (p.kind == Travel.Kind.ARMY && p.nation == side && p.foe == foe) {
                return null;
            }
        }
        for (Siege s : state.sieges) {
            Roads.Place t = state.places.get(s.place);
            if (s.attacker == side && t != null && t.holds() == foe) {
                return null;
            }
        }
        Route route = route(state, side, foe);
        if (route == null) {
            if (random.nextInt(3) == 0) {
                field(world.getServer(), state, side, foe, random);
            }
            return null;
        }
        return march(world, state, side, foe, route, 8 + state.strength(side) / 10 + random.nextInt(4));
    }

    /** Sets an army of so many on its way. */
    public static Travel.Party march(ServerWorld world, WorldState state, Faction side, Faction foe, Route route, int host) {
        int first = route.legs.get(0);
        Roads.Road road = state.road(first >> 1);
        if (road == null) {
            return null;
        }
        Travel.Party p = Travel.start(state, road, Travel.Kind.ARMY, (first & 1) == 1, side);
        p.route = new int[route.legs.size() - 1];
        for (int i = 1; i < route.legs.size(); i++) {
            p.route[i - 1] = route.legs.get(i);
        }
        p.target = route.to.key();
        p.host = host;
        p.foe = foe;
        state.grow(side, -2, -3);
        state.tell(world.getServer(), "An army of the " + side.title + " has marched from " + name(route.from) + " against " + name(route.to) + ".");
        return p;
    }

    /** No road joins them: the war is fought somewhere out of sight, and only the news of it arrives. */
    static void field(MinecraftServer server, WorldState state, Faction a, Faction b, Random random) {
        Conflict c = conflict(state, a, b);
        if (c == null) {
            return;
        }
        boolean aWon = state.strength(a) + random.nextInt(40) >= state.strength(b) + random.nextInt(40);
        Faction victor = aWon ? a : b, loser = aWon ? b : a;
        c.won(victor);
        state.grow(victor, -2, 0);
        state.grow(loser, -4, -2);
        state.tell(server, "The armies of the " + a.title + " and the " + b.title + " have met in the field. The " + victor.title + " held it.");
    }

    // ---- an army on the road ----

    /** An army has come to the end of a road. True: it marches on down the next. Otherwise it has reached the place it came for, and lays siege to it. */
    static boolean arrived(ServerWorld world, WorldState state, Roads.Road road, Travel.Party p) {
        while (p.route.length > 0) {
            int next = p.route[0];
            p.route = java.util.Arrays.copyOfRange(p.route, 1, p.route.length);
            Roads.Road onward = state.road(next >> 1);
            if (onward != null) {
                p.road = onward.id;
                p.back = (next & 1) == 1;
                p.turned = false;
                p.at = p.mark = p.back ? onward.length() - 1 : 0;
                state.markDirty();
                return true;
            }
        }
        Roads.Place target = state.places.get(p.target);
        if (target != null && p.foe != null && target.holds() == p.foe && atWar(state, p.nation, p.foe)) {
            besiege(world, state, target, p.nation, p.host);
        } else {
            state.grow(p.nation, 1, 0);   // nothing left to fight for there: the army goes home
        }
        return false;
    }

    /** An army's captain has been cut down before somebody's eyes, or its last soldier: it is an army no longer. */
    static void routed(ServerWorld world, WorldState state, Travel.Party p) {
        Conflict c = p.foe == null ? null : conflict(state, p.nation, p.foe);
        if (c != null) {
            c.won(p.foe);
        }
        state.grow(p.nation, -3, 0);
        state.tell(world.getServer(), "An army of the " + p.nation.title + " has been routed on the road.");
    }

    public static Siege besiege(ServerWorld world, WorldState state, Roads.Place target, Faction attacker, int host) {
        Siege s = siege(state, target);
        if (s != null) {
            if (s.attacker == attacker) {
                s.host += host;   // a second army joins the first
            }
            return s;
        }
        s = new Siege();
        s.id = ++state.lastId;
        s.place = target.key();
        s.attacker = attacker;
        s.host = host;
        s.began = state.day;
        state.sieges.add(s);
        state.tell(world.getServer(), "The army of the " + attacker.title + " has laid siege to " + name(target) + ".");
        state.markDirty();
        return s;
    }

    // ---- the turning of the seconds ----

    private static boolean playerNear(ServerWorld world, double x, double z, double reach) {
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (!player.isSpectator() && Math.hypot(player.getX() - x, player.getZ() - z) < reach) {
                return true;
            }
        }
        return false;
    }

    private static boolean loaded(ServerWorld world, int x, int z) {
        return world.getChunkManager().getWorldChunk(x >> 4, z >> 4) != null;
    }

    static void second(ServerWorld world, WorldState state) {
        clock++;
        for (Siege s : new ArrayList<>(state.sieges)) {
            second(world, state, s);
        }
        if (clock % 5 == 0) {
            for (Roads.Place p : state.places.values()) {
                if (p.visited && loaded(world, p.x, p.gateZ()) && playerNear(world, p.x, p.gateZ(), 96)) {
                    standard(world, p);
                    restore(world, state, p);
                }
            }
        }
    }

    /** One second of a siege. */
    public static void second(ServerWorld world, WorldState state, Siege s) {
        Roads.Place t = state.places.get(s.place);
        if (t == null || !atWar(state, s.attacker, t.holds())) {
            over(world, state, s);
            return;
        }
        s.clock++;
        boolean near = s.pinned || loaded(world, t.x, t.gateZ()) && playerNear(world, t.x, t.gateZ(), s.shown ? 128 : 88);
        if (near && !s.shown) {
            show(world, s, t);
        } else if (!near && s.shown) {
            hide(world, s);
        }
        if (s.shown) {
            fight(world, state, s, t);
        } else {
            if (s.clock % 240 == 0) {
                round(state, s, t, world.getRandom());
            }
            if (state.day - s.began >= LivingWorld.settings().siegeDays && s.host > 0 && t.garrison > 0) {
                Conflict c = conflict(state, s.attacker, t.holds());
                if (c != null) {
                    c.won(t.holds());
                }
                state.tell(world.getServer(), "The army of the " + s.attacker.title + " has given up the siege of " + name(t) + " and gone home.");
                t.posts = 4;
                over(world, state, s);
                return;
            }
        }
        if (s.host <= 0) {
            lifted(world, state, s, t);
        } else if (t.garrison <= 0) {
            fall(world, state, s, t);
        }
    }

    /** Nobody is watching: a few fall on each side, and the stronger nation's soldiers sell themselves a little dearer. */
    public static void round(WorldState state, Siege s, Roads.Place t, Random random) {
        int host = random.nextInt(3), garrison = random.nextInt(3);
        int edge = state.strength(s.attacker) - state.strength(t.holds());
        if (edge > 15 && random.nextBoolean()) {
            garrison++;
        } else if (edge < -15 && random.nextBoolean()) {
            host++;
        }
        s.host = Math.max(0, s.host - host);
        t.garrison = Math.max(0, t.garrison - garrison);
        state.markDirty();
    }

    // ---- a siege in the flesh ----

    private static int groundY(ServerWorld world, double x, double z) {
        return world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
    }

    private static FolkEntity soldier(ServerWorld world, Faction nation, double x, double z, boolean captain) {
        FolkEntity.Look look = nation == Faction.EVERGROVE && !captain && world.getRandom().nextInt(4) == 0 ? FolkEntity.Look.ELF_MAGE : Travel.SWORD[nation.ordinal()];
        FolkEntity f = FolkEntity.make(world, look, captain ? FolkEntity.Job.CAPTAIN : FolkEntity.Job.SOLDIER, nation);
        f.enlist();
        f.addCommandTag(Travel.TAG);
        f.refreshPositionAndAngles(x + 0.5, groundY(world, x, z), z + 0.5, world.getRandom().nextFloat() * 360, 0);
        Travel.LIVE.add(f.getUuid());
        world.spawnEntity(f);
        return f;
    }

    static void show(ServerWorld world, Siege s, Roads.Place t) {
        s.shown = true;
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (Math.hypot(player.getX() - t.x, player.getZ() - t.gateZ()) < 160) {
                player.sendMessage(Text.literal("The army of the " + s.attacker.title + " is at the south gate of " + t.title() + "! ").formatted(Formatting.RED, Formatting.BOLD)
                        .append(Text.literal("Whoever you fight beside will remember it.").setStyle(net.minecraft.text.Style.EMPTY.withColor(Formatting.GRAY).withBold(false))), false);
            }
        }
        sound(world, new BlockPos(t.x, groundY(world, t.x, t.gateZ() + 20), t.gateZ() + 20), "war_horn", 6f);
        reinforce(world, s, t);
    }

    public static void hide(ServerWorld world, Siege s) {
        for (List<UUID> list : List.of(s.attackers, s.defenders)) {
            for (UUID id : list) {
                Entity e = world.getEntity(id);
                if (e != null) {
                    e.discard();
                }
                Travel.LIVE.remove(id);
            }
            list.clear();
        }
        s.shown = false;
    }

    /** Brings each side's line up to what can be seen of it at once: five of the host before the gate, four of the garrison in it. */
    static void reinforce(ServerWorld world, Siege s, Roads.Place t) {
        Random random = world.getRandom();
        for (int n = 0; n < 2 && s.attackers.size() < Math.min(5, s.host); n++) {
            int wide = Math.min(9, s.stand);
            double x = t.x + random.nextInt(wide * 2 + 1) - wide, z = t.gateZ() + s.stand + random.nextInt(Math.max(1, Math.min(10, s.stand)));
            s.attackers.add(soldier(world, s.attacker, x, z, s.attackers.isEmpty() && s.clock < 5).getUuid());
        }
        for (int n = 0; n < 2 && s.defenders.size() < Math.min(4, t.garrison); n++) {
            double x = t.x + random.nextInt(7) - 3, z = t.gateZ() + 1 + random.nextInt(3);
            s.defenders.add(soldier(world, t.holds(), x, z, false).getUuid());
        }
    }

    private static FolkEntity nearest(ServerWorld world, FolkEntity from, List<UUID> among) {
        FolkEntity best = null;
        double bestD = 56 * 56;
        for (UUID id : among) {
            if (world.getEntity(id) instanceof FolkEntity f && f.isAlive()) {
                double d = f.squaredDistanceTo(from);
                if (d < bestD) {
                    bestD = d;
                    best = f;
                }
            }
        }
        return best;
    }

    static void fight(ServerWorld world, WorldState state, Siege s, Roads.Place t) {
        // Whoever is no longer there without having died (their chunk was put away) is simply not seen any more.
        s.attackers.removeIf(id -> world.getEntity(id) == null);
        s.defenders.removeIf(id -> world.getEntity(id) == null);
        if (s.clock % 8 == 0) {
            reinforce(world, s, t);
        }
        int gateY = groundY(world, t.x, t.gateZ() + 2);
        for (UUID id : s.attackers) {
            if (world.getEntity(id) instanceof FolkEntity f && f.isAlive() && (f.getTarget() == null || !f.getTarget().isAlive())) {
                FolkEntity foe = nearest(world, f, s.defenders);
                if (foe != null) {
                    f.setTarget(foe);
                } else if (f.squaredDistanceTo(t.x + 0.5, gateY, t.gateZ() + 2.5) > 36) {
                    f.getNavigation().startMovingTo(t.x + 0.5, gateY, t.gateZ() + 2.5, 0.9);
                }
            }
        }
        for (UUID id : s.defenders) {
            if (world.getEntity(id) instanceof FolkEntity f && f.isAlive() && (f.getTarget() == null || !f.getTarget().isAlive())) {
                FolkEntity foe = nearest(world, f, s.attackers);
                if (foe != null) {
                    f.setTarget(foe);
                } else if (f.squaredDistanceTo(t.x + 0.5, gateY, t.gateZ() + 2.5) > 64) {
                    f.getNavigation().startMovingTo(t.x + 0.5, gateY, t.gateZ() + 2.5, 0.8);
                }
            }
        }
        if (s.clock % 4 == 0) {
            for (ServerPlayerEntity player : world.getPlayers()) {
                if (Math.hypot(player.getX() - t.x, player.getZ() - t.gateZ()) < 128) {
                    player.sendMessage(Text.literal("Siege of " + t.title() + ": " + s.attacker.title + " " + s.host + "  —  garrison " + t.garrison).formatted(Formatting.GOLD), true);
                }
            }
        }
    }

    /** Somebody has died: if it was one of a siege's soldiers, or of an army's, its side is one fewer, and a player who did it has taken a side. */
    public static void onDeath(LivingEntity dead, DamageSource source) {
        MinecraftServer server = dead.getServer();
        if (server == null || !(dead instanceof FolkEntity folk)) {
            return;
        }
        WorldState state = WorldState.of(server);
        if (state.sieges.isEmpty() && state.wars.isEmpty()) {
            return;
        }
        UUID id = dead.getUuid();
        ServerPlayerEntity by = source.getAttacker() instanceof ServerPlayerEntity p && !p.isCreative() ? p : null;
        for (Siege s : state.sieges) {
            Roads.Place t = state.places.get(s.place);
            if (t == null) {
                continue;
            }
            if (s.attackers.remove(id)) {
                Travel.LIVE.remove(id);
                s.host = Math.max(0, s.host - 1);
                if (by != null) {
                    s.forDefence.put(by.getUuid(), by);
                    state.esteem(by, s.attacker, -4, "you fought against its army");
                    state.esteem(by, t.holds(), 2, "you fought beside its garrison");
                }
                state.markDirty();
                return;
            }
            if (s.defenders.remove(id)) {
                Travel.LIVE.remove(id);
                t.garrison = Math.max(0, t.garrison - 1);
                if (by != null) {
                    s.forAttack.put(by.getUuid(), by);
                    state.esteem(by, t.holds(), -5, "you fought against its garrison");
                    state.esteem(by, s.attacker, 2, "you fought beside its army");
                }
                state.markDirty();
                return;
            }
            // One of the place's own guards, cut down while the enemy is at the gate, is one fewer to hold it.
            if (!folk.underArms() && folk.job().fights() && folk.faction() == t.holds() && placeOf(state, folk.getBlockPos()) == t) {
                t.garrison = Math.max(0, t.garrison - 1);
                state.markDirty();
                return;
            }
        }
        for (Travel.Party p : new ArrayList<>(state.parties)) {
            if (p.kind == Travel.Kind.ARMY && p.bodies.contains(id)) {
                p.host--;
                if (by != null) {
                    state.esteem(by, p.nation, -4, "you fought against its army");
                    if (p.foe != null) {
                        state.esteem(by, p.foe, 2, "its enemy's army bloodied");
                    }
                }
                if (p.host <= 0 && !id.equals(p.lead)) {   // (the captain's own death is seen to by Travel)
                    routed(server.getOverworld(), state, p);
                    Travel.end(server.getOverworld(), state, p);
                }
                state.markDirty();
                return;
            }
        }
    }

    private static void over(ServerWorld world, WorldState state, Siege s) {
        hide(world, s);
        state.sieges.remove(s);
        state.markDirty();
    }

    private static void reward(ServerWorld world, WorldState state, ServerPlayerEntity player, Faction nation, int esteem, String why, int coins, boolean guild) {
        if (player.isDisconnected()) {
            return;
        }
        state.esteem(player, nation, esteem, why);
        if (coins > 0) {
            if (!player.giveItemStack(Tensura.coins(coins))) {
                player.dropItem(Tensura.coins(coins), false);
            }
            // The victors' healers see to those who fought beside them: Tensura's potion, and (beside Tensura) magicules and aura made whole.
            ItemStack potion = Tensura.item("full_potion", 2, new ItemStack(net.minecraft.item.Items.GOLDEN_APPLE, 2));
            if (!player.giveItemStack(potion)) {
                player.dropItem(potion, false);
            }
            if (Tensura.restore(player, 1)) {
                player.sendMessage(Text.literal("Their healers lay hands on you: your magicules and aura are made whole.").formatted(Formatting.AQUA), false);
            }
        }
        Guild.Member m = state.members.get(player.getUuid());
        if (guild && m != null && m.joined) {
            m.points += 3;
            player.sendMessage(Text.literal("The guild hears of it: 3 guild points.").formatted(Formatting.GREEN), false);
        }
    }

    /** The attackers are spent: the place has held. */
    static void lifted(ServerWorld world, WorldState state, Siege s, Roads.Place t) {
        Faction holder = t.holds();
        Conflict c = conflict(state, s.attacker, holder);
        if (c != null) {
            c.won(holder);
        }
        state.grow(s.attacker, -5, -2);
        state.grow(holder, 1, 0);
        t.garrison = Math.max(t.garrison, 4);
        t.posts = 4;
        state.tell(world.getServer(), "The siege of " + name(t) + " is broken: the army of the " + s.attacker.title + " is destroyed.");
        sound(world, new BlockPos(t.x, groundY(world, t.x, t.gateZ()), t.gateZ()), "siege_cheer", 5f);
        for (ServerPlayerEntity player : s.forDefence.values()) {
            player.sendMessage(Text.literal("The garrison of " + t.title() + " cheers you from the wall. A purse is thrown down to you.").formatted(Formatting.YELLOW), false);
            reward(world, state, player, holder, 10, "the siege of " + t.title() + " broken", 500, true);
        }
        over(world, state, s);
    }

    /** The garrison is spent: the place changes hands (or, where that is switched off, is plundered and left). */
    static void fall(ServerWorld world, WorldState state, Siege s, Roads.Place t) {
        Faction old = t.holds(), victor = s.attacker;
        Conflict c = conflict(state, victor, old);
        if (c != null) {
            c.won(victor);
        }
        if (LivingWorld.settings().placesChangeHands) {
            boolean freed = victor == t.nation();
            t.holder = freed ? null : victor;
            t.garrison = Math.max(4, s.host);
            t.posts = 4;
            state.grow(victor, 3, 6);
            state.grow(old, -6, -8);
            state.tell(world.getServer(), freed ? "The " + victor.title + " has taken " + t.title() + " back from the " + old.title + "."
                    : Character.toUpperCase(t.title().charAt(0)) + t.title().substring(1) + " has fallen to the " + victor.title + ". Its standard flies over the gate.");
        } else {
            t.garrison = Math.max(4, Roads.GARRISON[t.kind] / 2);
            t.posts = 4;
            state.grow(victor, 1, 8);
            state.grow(old, -3, -10);
            state.tell(world.getServer(), "The army of the " + victor.title + " has plundered " + name(t) + " and marched home.");
        }
        state.shift(victor, old, -5);
        sound(world, new BlockPos(t.x, groundY(world, t.x, t.gateZ()), t.gateZ()), "siege_fall", 6f);
        for (ServerPlayerEntity player : s.forAttack.values()) {
            player.sendMessage(Text.literal("The captain of the " + victor.title + " clasps your arm: your share of the spoils.").formatted(Formatting.YELLOW), false);
            reward(world, state, player, victor, 10, t.title() + " taken", 500, false);
        }
        for (ServerPlayerEntity player : s.forDefence.values()) {
            if (!s.forAttack.containsKey(player.getUuid())) {
                reward(world, state, player, old, 4, "you stood with " + t.title() + " to the end", 0, false);
            }
        }
        over(world, state, s);
        if (LivingWorld.settings().placesChangeHands) {
            refugees(world, state, t, old);
        }
    }

    // ---- those who are driven out ----

    /** The people of a fallen place take the road to wherever will have them: their own nation's nearest place, or else a friend's. */
    public static Travel.Party refugees(ServerWorld world, WorldState state, Roads.Place from, Faction of) {
        Roads.Road best = null;
        int bestScore = Integer.MIN_VALUE;
        for (Roads.Road r : Roads.of(state, from)) {
            int[] end = Roads.farEnd(r, from);
            Faction there = Roads.holder(state, end[0], end[1], end[2]);
            if (there == from.holds() || atWar(state, there, of)) {
                continue;
            }
            int score = there == of ? 1000 : state.relation(of, there);
            if (score > bestScore) {
                bestScore = score;
                best = r;
            }
        }
        if (best == null) {
            state.tell(world.getServer(), "The people of " + from.title() + " have scattered into the wild.");
            return null;
        }
        boolean back = !(ChunkPos.toLong(best.ax >> 4, best.az >> 4) == from.key());
        Travel.Party p = Travel.start(state, best, Travel.Kind.REFUGEES, back, of);
        int[] end = Roads.farEnd(best, from);
        state.tell(world.getServer(), "Refugees from " + from.title() + " are on the road to " + Roads.title(end[0]) + ".");
        return p;
    }

    static void sheltered(ServerWorld world, WorldState state, Roads.Road road, Travel.Party p, Faction host) {
        state.grow(host, 0, -1);
        if (host != p.nation) {
            state.shift(p.nation, host, 2);
        }
        state.tell(world.getServer(), "Refugees of the " + p.nation.title + " have been taken in by the " + host.title + ".");
    }

    /** A player speaks to one of a band of refugees: with food in hand it is given (once a band), and remembered. True if that was what the meeting was. */
    public static boolean fed(FolkEntity who, ServerPlayerEntity player, WorldState state) {
        Travel.Party party = who.journey() == 0 ? null : Travel.party(state, who.journey());
        if (party == null || party.kind != Travel.Kind.REFUGEES) {
            return false;
        }
        ItemStack held = player.getMainHandStack();
        if (!held.contains(DataComponentTypes.FOOD)) {
            who.voice("flee");
            who.say(player, WorldState.pick(who.getRandom(), "They took everything. We are going to " + Travel.bound(state, party) + ", if they will have us. Have you anything to eat?",
                    "The soldiers came in the night... If you can spare any food, the children have had none since yesterday.",
                    "We left with what we could carry. It is a long road to " + Travel.bound(state, party) + "."));
            return true;
        }
        if (!party.fed.add(player.getUuid())) {
            who.say(player, "You have given us enough, friend. Keep the rest for your own road.");
            return true;
        }
        if (!player.isCreative()) {
            held.decrement(1);
        }
        who.say(player, "Bless you. We will not forget who shared their bread when we had none.");
        if (player.getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.HEART, who.getX(), who.getBodyY(1.0), who.getZ(), 5, 0.4, 0.3, 0.4, 0);
        }
        state.esteem(player, party.nation, 3, "refugees fed on the road");
        return true;
    }

    // ---- what a place shows of who holds it ----

    /** A guard, or the lord, of a place that war has given to another nation. True: it has gone (the lord, into exile). */
    public static boolean muster(FolkEntity f, WorldState state) {
        if (state.places.isEmpty()) {
            return false;
        }
        Roads.Place t = placeOf(state, f.post());
        if (t == null || siege(state, t) != null) {
            return false;
        }
        Faction holder = t.holds();
        if (f.getType() == LivingWorld.LEADER) {
            if (f.faction() == t.nation() && holder != t.nation()) {
                t.throne = f.post().asLong();
                t.exiled = f.look().ordinal() + 1;
                state.markDirty();
                if (f.getWorld() instanceof ServerWorld sw) {
                    sw.spawnParticles(ParticleTypes.CLOUD, f.getX(), f.getBodyY(0.5), f.getZ(), 30, 0.4, 0.8, 0.4, 0.05);
                }
                f.discard();
                return true;
            }
            return false;
        }
        if (f.job() == FolkEntity.Job.GUARD && f.faction() != holder && (f.occupier || f.faction() == t.nation())) {
            f.replacedBy(holder);
            f.occupier = holder != t.nation();
        }
        return false;
    }

    /** Somebody is at a place: its lord comes back from exile if it is its own again, and fresh guards are posted at the gate after a siege. */
    public static void restore(ServerWorld world, WorldState state, Roads.Place t) {
        if (siege(state, t) != null) {
            return;
        }
        if (t.exiled != 0 && t.holder == null) {
            BlockPos throne = BlockPos.fromLong(t.throne);
            if (loaded(world, throne.getX(), throne.getZ())) {
                FolkEntity.Look look = FolkEntity.Look.values()[Math.floorMod(t.exiled - 1, FolkEntity.Look.values().length)];
                FolkEntity lord = FolkEntity.make(world, look, FolkEntity.Job.LEADER, t.nation());
                lord.refreshPositionAndAngles(throne.getX() + 0.5, throne.getY(), throne.getZ() + 0.5, 180, 0);
                lord.settle(throne, throne, throne);
                world.spawnEntity(lord);
                t.exiled = 0;
                state.markDirty();
            }
        }
        if (t.posts > 0) {
            Faction holder = t.holds();
            int reach = Worldgen.half(Roads.LINKED[t.kind]) + 12;
            int have = world.getEntitiesByClass(FolkEntity.class, new net.minecraft.util.math.Box(t.x - reach, world.getBottomY(), t.z - reach, t.x + reach, world.getTopY(), t.z + reach),
                    f -> f.isAlive() && f.job() == FolkEntity.Job.GUARD && f.faction() == holder && !f.underArms()).size();
            for (int i = have; i < Math.min(4, have + t.posts); i++) {
                int x = t.x + (i % 2 == 0 ? -2 : 2), z = t.gateZ() + 1 + i / 2;
                FolkEntity guard = FolkEntity.make(world, Travel.SWORD[holder.ordinal()], FolkEntity.Job.GUARD, holder);
                BlockPos post = new BlockPos(x, groundY(world, x, z), z);
                guard.refreshPositionAndAngles(x + 0.5, post.getY(), z + 0.5, 0, 0);
                guard.settle(post, post, post);
                guard.occupier = holder != t.nation();
                world.spawnEntity(guard);
            }
            t.posts = 0;
            state.markDirty();
        }
    }

    /** The holder's standard, planted by the road just outside the south gate (only on open ground, or where a standard already stands). */
    public static boolean standard(ServerWorld world, Roads.Place t) {
        int x = t.x - 4, z = t.gateZ() + 2;
        Block want = LivingWorld.STANDARDS[t.holds().ordinal()];
        if (want == null || !loaded(world, x, z)) {
            return false;
        }
        int[] g = Roads.ground(world, x, z);
        BlockPos.Mutable at = new BlockPos.Mutable(x, g[0], z);
        // (the ground of a column that already has a standard reads as "not ours": look for the standard itself first)
        for (int y = g[2] + 1; y >= g[2] - 3; y--) {
            BlockState here = world.getBlockState(at.setY(y));
            if (here.getBlock() instanceof Blocks2.Standard) {
                if (here.getBlock() != want) {
                    world.setBlockState(at, want.getDefaultState(), 3);
                }
                return true;
            }
        }
        if (g[1] != 0) {
            return false;
        }
        at.setY(g[0] + 1);
        if (!world.getBlockState(at).isReplaceable() || !world.getBlockState(at.up()).isReplaceable()) {
            return false;
        }
        world.setBlockState(at, want.getDefaultState(), 3);
        return true;
    }

    private static void sound(ServerWorld world, BlockPos at, String name, float loud) {
        SoundEvent s = Sounds.effect(name);
        if (s == null) {
            return;
        }
        if (at == null) {   // news that everybody hears
            for (ServerPlayerEntity player : world.getServer().getPlayerManager().getPlayerList()) {
                player.playSoundToPlayer(s, SoundCategory.NEUTRAL, 0.7f, 1f);
            }
        } else {
            world.playSound(null, at, s, SoundCategory.NEUTRAL, loud, 1f);
        }
    }

    // ---- telling of it ----

    /** How the wars stand, for /guild war. */
    public static void report(ServerPlayerEntity player) {
        WorldState state = WorldState.of(player.getServer());
        player.sendMessage(Text.literal("— War —").formatted(Formatting.GOLD, Formatting.BOLD), false);
        if (state.wars.isEmpty()) {
            player.sendMessage(Text.literal("  The nations are at peace, for now.").formatted(Formatting.GRAY), false);
        }
        for (Conflict c : state.wars) {
            player.sendMessage(Text.literal("  The " + c.a.title + " and the " + c.b.title + ": at war " + (state.day - c.since) + " days. Victories: " + c.aWins + " to " + c.bWins + ".")
                    .formatted(Formatting.RED), false);
        }
        for (Travel.Party p : state.parties) {
            Roads.Road road = state.road(p.road);
            Roads.Place target = state.places.get(p.target);
            if (p.kind == Travel.Kind.ARMY && road != null && target != null) {
                double x = road.x(p.at), z = road.z(p.at);
                player.sendMessage(Text.literal("  An army of the " + p.nation.title + ", " + p.host + " strong" + might(p.host) + ", is marching on " + name(target) + ": now "
                        + (int) Math.hypot(x - player.getX(), z - player.getZ()) + " blocks " + Roads.compass(x - player.getX(), z - player.getZ()) + " of you.").setStyle(net.minecraft.text.Style.EMPTY.withColor(p.nation.colour)), false);
            } else if (p.kind == Travel.Kind.REFUGEES && road != null) {
                player.sendMessage(Text.literal("  Refugees of the " + p.nation.title + " are on the road to " + Travel.bound(state, p) + ".").formatted(Formatting.GRAY), false);
            }
        }
        for (Siege s : state.sieges) {
            Roads.Place t = state.places.get(s.place);
            if (t != null) {
                player.sendMessage(Text.literal("  " + name(t) + " is besieged by the " + s.attacker.title + ": " + s.host + " attackers" + might(s.host) + ", " + t.garrison + " defenders" + might(t.garrison) + ". South gate at " + t.x + ", " + t.gateZ() + ".")
                        .formatted(Formatting.YELLOW), false);
            }
        }
        for (Roads.Place p : state.places.values()) {
            if (p.holder != null) {
                player.sendMessage(Text.literal("  " + p.title() + " at " + p.x + ", " + p.z + " is held by the " + p.holder.title + ".").setStyle(net.minecraft.text.Style.EMPTY.withColor(p.holder.colour)), false);
            }
        }
        if (state.wars.isEmpty()) {
            Faction[] all = Faction.NATIONS;
            for (int i = 0; i < all.length; i++) {
                for (int j = i + 1; j < all.length; j++) {
                    int rel = state.relation(all[i], all[j]);
                    if (rel <= -36) {
                        player.sendMessage(Text.literal("  Trouble is brewing between the " + all[i].title + " and the " + all[j].title + " (" + rel + "; war comes at "
                                + LivingWorld.settings().warBelow + ").").formatted(Formatting.GRAY), false);
                    }
                }
            }
        }
    }

    /** How strong so many soldiers are in Tensura's measure (each is what the mod's EP files make a soldier), where Tensura is there to measure. */
    static String might(int soldiers) {
        return Tensura.present() ? " (about " + String.format("%,d", soldiers * 6000L) + " EP)" : "";
    }

    // ---- kept with the world ----

    static NbtCompound write(WorldState state) {
        NbtCompound all = new NbtCompound();
        NbtList wars = new NbtList();
        for (Conflict c : state.wars) {
            NbtCompound n = new NbtCompound();
            n.putString("a", c.a.id);
            n.putString("b", c.b.id);
            n.putLong("since", c.since);
            n.putInt("aWins", c.aWins);
            n.putInt("bWins", c.bWins);
            wars.add(n);
        }
        all.put("wars", wars);
        NbtList sieges = new NbtList();
        for (Siege s : state.sieges) {
            NbtCompound n = new NbtCompound();
            n.putInt("id", s.id);
            n.putLong("place", s.place);
            n.putString("attacker", s.attacker.id);
            n.putInt("host", s.host);
            n.putLong("began", s.began);
            n.putInt("clock", s.clock);
            sieges.add(n);
        }
        all.put("sieges", sieges);
        return all;
    }

    static void read(WorldState state, NbtCompound all) {
        NbtList wars = all.getList("wars", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < wars.size(); i++) {
            NbtCompound n = wars.getCompound(i);
            Conflict c = new Conflict();
            c.a = Faction.byId(n.getString("a"));
            c.b = Faction.byId(n.getString("b"));
            c.since = n.getLong("since");
            c.aWins = n.getInt("aWins");
            c.bWins = n.getInt("bWins");
            if (c.a != null && c.b != null && c.a != c.b) {
                state.wars.add(c);
            }
        }
        NbtList sieges = all.getList("sieges", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < sieges.size(); i++) {
            NbtCompound n = sieges.getCompound(i);
            Siege s = new Siege();
            s.id = n.getInt("id");
            s.place = n.getLong("place");
            s.attacker = Faction.byId(n.getString("attacker"));
            s.host = n.getInt("host");
            s.began = n.getLong("began");
            s.clock = n.getInt("clock");
            if (s.attacker != null && state.places.containsKey(s.place)) {
                state.sieges.add(s);
            }
        }
    }
}
