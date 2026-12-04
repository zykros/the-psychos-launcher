package zavi.livingworld;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AbstractDonkeyEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who is on the roads. Caravans, patrols, pilgrims and parties of
 * adventurers set out from one end of a road for the other, and get
 * there in their own time whether or not anybody is watching: a party
 * nobody is near is only a place along its road, moving a few blocks a
 * second. When a player comes near, it becomes real people walking the
 * road (and stops being them again when the player has gone).
 *
 * What happens to them matters to the world. A caravan that arrives
 * makes both nations a little richer and, now and then, a little
 * friendlier. A road that passes a war camp of the Horde is dangerous:
 * caravans on it are waylaid, and one nobody was near to help may be
 * lost. A player who is there when raiders or beasts fall on a party,
 * and kills some of them, is thanked for it by the nation and paid.
 */
public final class Travel {
    public enum Kind {
        CARAVAN("A caravan", 3.2), PATROL("A patrol", 3.6), PILGRIMS("A band of pilgrims", 2.6), ADVENTURERS("A party of adventurers", 3.4),
        /** An army on the march against a place of the enemy's, and people driven from a place that has fallen (see War). New kinds go at the end: a save keeps them by number. */
        ARMY("An army", 2.8), REFUGEES("A band of refugees", 2.2),
        /** One of the legends, walking from one place to the next (see Legends). */
        LEGEND("A lone traveller", 3.0);

        public final String title;
        final double pace;   // blocks a second, when nobody is watching

        Kind(String title, double pace) {
            this.title = title;
            this.pace = pace;
        }
    }

    /** The mark every traveller and every waylayer carries. One that is loaded from disk with no party to its name is removed. */
    public static final String TAG = "living_world_traveller";
    /** Everybody who is out on a road in the flesh just now. */
    static final Set<UUID> LIVE = ConcurrentHashMap.newKeySet();
    private static final List<Entity> SUSPECT = new ArrayList<>();
    private static int clock;

    private Travel() {}

    public static boolean live(UUID id) {
        return LIVE.contains(id);
    }

    public static final class Party {
        public int id, road;
        public Kind kind;
        public Faction nation;
        /** Going from the road's second end to its first. */
        public boolean back;
        /** A patrol that has reached the middle of its road and is on its way home. */
        public boolean turned;
        /** How far along the road it is, in steps from the road's first end. */
        public double at;
        /** Seconds until the dice are next thrown for what befalls it. */
        public int quiet = 45;
        // While somebody is near enough to see it:
        public boolean shown, pinned, done;
        public UUID lead;
        public final List<UUID> bodies = new ArrayList<>(), foes = new ArrayList<>();
        public final java.util.Map<UUID, ServerPlayerEntity> helpers = new java.util.HashMap<>();
        int stuck;
        double mark;
        // An army: the roads still ahead of it after this one (each road's id times two, plus one if it is walked backwards),
        // the place it marches against, how many it is, and whom it marches against.
        public int[] route = {};
        public long target;
        public int host;
        public Faction foe;
        /** Refugees: who has already given them something to eat. */
        public final java.util.Set<UUID> fed = new java.util.HashSet<>();
        /** A legend on the road: which one (its place among the legends). */
        public int legend;

        public int dir() {
            return back != turned ? -1 : 1;
        }
    }

    public static Party party(WorldState state, int id) {
        for (Party p : state.parties) {
            if (p.id == id) {
                return p;
            }
        }
        return null;
    }

    /** Sets a party out from one end of a road. */
    public static Party start(WorldState state, Roads.Road road, Kind kind, boolean back) {
        return start(state, road, kind, back, null);
    }

    /** Sets a party of a nation out (null: whoever holds the place it leaves, or the nation its kind always belongs to). */
    public static Party start(WorldState state, Roads.Road road, Kind kind, boolean back, Faction nation) {
        Party p = new Party();
        p.id = ++state.lastId;
        p.road = road.id;
        p.kind = kind;
        p.back = back;
        p.at = back ? road.length() - 1 : 0;
        p.mark = p.at;
        p.nation = nation != null ? nation : kind == Kind.PILGRIMS ? Faction.SOLENNE : kind == Kind.ADVENTURERS ? Faction.BRIGHTMOOR
                : back ? Roads.holderB(state, road) : Roads.holderA(state, road);
        state.parties.add(p);
        state.markDirty();
        return p;
    }

    private static int destination(Roads.Road road, Party p) {
        return p.back ? road.kindA : road.kindB;
    }

    private static int origin(Roads.Road road, Party p) {
        return p.back ? road.kindB : road.kindA;
    }

    /** Where it is bound, for its people to say. */
    public static String bound(WorldState state, Party p) {
        Roads.Road road = state.road(p.road);
        if (road == null) {
            return "";
        }
        boolean toA = p.kind == Kind.PATROL ? !p.back : p.back;   // a patrol is always bound for home
        int to = toA ? road.kindA : road.kindB;
        double tx = toA ? road.ax : road.bx, tz = toA ? road.az : road.bz;
        double x = road.x(p.at), z = road.z(p.at);
        return Roads.title(to) + ", " + (int) Math.hypot(tx - x, tz - z) + " blocks " + Roads.compass(tx - x, tz - z);
    }

    // ---- the turning of the seconds ----

    public static void tick(MinecraftServer server) {
        if (!SUSPECT.isEmpty()) {   // loaded from disk wearing a traveller's mark, and nobody's: left over from before a restart
            for (Entity e : SUSPECT) {
                if (!LIVE.contains(e.getUuid()) && !e.isRemoved()) {
                    e.discard();
                }
            }
            SUSPECT.clear();
        }
        if (++clock % 20 != 0 || !LivingWorld.settings().roads) {
            return;
        }
        WorldState state = WorldState.of(server);
        ServerWorld world = server.getOverworld();
        for (Party p : new ArrayList<>(state.parties)) {
            second(world, state, p);
        }
        War.second(world, state);
        Legends.second(world, state);
        if (clock % 1200 == 0) {
            setOut(world, state, world.getRandom());
        }
    }

    public static void loaded(Entity entity) {
        if (entity.getCommandTags().contains(TAG) && !LIVE.contains(entity.getUuid())) {
            SUSPECT.add(entity);
        }
    }

    /** Once a minute: on a road with nobody on it, somebody may set out. */
    static void setOut(ServerWorld world, WorldState state, Random random) {
        Settings settings = LivingWorld.settings();
        for (Roads.Road road : state.roads) {
            boolean busy = false;
            int ordinary = 0;
            for (Party p : state.parties) {
                busy |= p.road == road.id;
                ordinary += p.kind == Kind.ARMY || p.kind == Kind.REFUGEES || p.kind == Kind.LEGEND ? 0 : 1;   // war puts its own people on the roads, over and above the usual traffic
            }
            if (ordinary >= settings.mostTravellers) {
                return;
            }
            if (!busy && random.nextInt(4) == 0) {
                boolean back = random.nextBoolean();
                start(state, road, choose(state, road, back, random), back);
            }
        }
    }

    /** Who sets out depends on how the two nations stand: caravans do not run between enemies, but patrols do ride out. */
    public static Kind choose(WorldState state, Roads.Road road, boolean back, Random random) {
        Faction from = back ? Roads.holderB(state, road) : Roads.holderA(state, road), to = back ? Roads.holderA(state, road) : Roads.holderB(state, road);
        if (from != to && state.relation(from, to) < -10) {
            return Kind.PATROL;
        }
        int roll = random.nextInt(20);
        if (roll < 10) {
            return Kind.CARAVAN;
        }
        if (roll < 13 && to == Faction.SOLENNE && from != Faction.FEDERATION) {
            return Kind.PILGRIMS;
        }
        if (roll < 16 && (from == Faction.BRIGHTMOOR || to == Faction.BRIGHTMOOR)) {
            return Kind.ADVENTURERS;
        }
        return Kind.PATROL;
    }

    private static boolean playerNear(ServerWorld world, double x, double z, double reach) {
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (!player.isSpectator() && Math.hypot(player.getX() - x, player.getZ() - z) < reach) {
                return true;
            }
        }
        return false;
    }

    /** One second in the life of a party. */
    public static void second(ServerWorld world, WorldState state, Party p) {
        Roads.Road road = state.road(p.road);
        if (road == null || p.done) {
            end(world, state, p);
            return;
        }
        double x = road.x(p.at), z = road.z(p.at);
        boolean near = p.pinned || playerNear(world, x, z, p.shown ? 112 : 72) && world.getChunkManager().getWorldChunk((int) x >> 4, (int) z >> 4) != null;
        if (near && !p.shown) {
            show(world, state, p);
        } else if (!near && p.shown) {
            hide(world, p);
        }
        int last = road.length() - 1, dir = p.dir();
        if (p.shown) {
            Entity lead = world.getEntity(p.lead);
            if (lead == null) {
                hide(world, p);
                return;
            }
            if (!lead.isAlive()) {
                fallen(world, state, road, p);
                return;
            }
            boolean fought = !p.foes.isEmpty();
            p.foes.removeIf(id -> world.getEntity(id) == null || !world.getEntity(id).isAlive());
            if (fought && p.foes.isEmpty()) {
                saved(world, state, p, (LivingEntity) lead);
            }
            if (!p.foes.isEmpty() || lead instanceof MobEntity m && m.getTarget() != null) {
                p.stuck = 0;
                return;
            }
            int now = road.nearest(lead.getX(), lead.getZ(), (int) p.at - 30, (int) p.at + 30, 24);
            if (now >= 0 && (now - p.at) * dir > 0) {
                p.at = now;
            }
            if (Math.abs(p.at - p.mark) < 2) {
                if (++p.stuck >= 15) {   // the way is blocked (a cliff, a hole, something built across the road): go round it
                    p.stuck = 0;
                    p.at = Math.max(0, Math.min(last, p.at + dir * 12));
                    for (UUID id : p.bodies) {
                        Entity e = world.getEntity(id);
                        if (e != null) {
                            double ex = road.x(p.at), ez = road.z(p.at);
                            e.refreshPositionAndAngles(ex + 0.5, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(ex), (int) Math.floor(ez)), ez + 0.5, e.getYaw(), 0);
                            if (e instanceof MobEntity m) {
                                m.getNavigation().stop();
                            }
                        }
                    }
                }
            } else {
                p.stuck = 0;
                p.mark = p.at;
            }
        } else {
            p.at = Math.max(0, Math.min(last, p.at + dir * p.kind.pace));
        }
        if (p.kind == Kind.PATROL && !p.turned && (p.at - last / 2.0) * dir >= 0) {
            p.turned = true;
            dir = p.dir();
        }
        if (dir > 0 ? p.at >= last - 3 : p.at <= 3) {
            arrive(world, state, road, p);
            return;
        }
        if (--p.quiet <= 0) {
            p.quiet = 60;
            danger(world, state, road, p, world.getRandom());
        }
        state.markDirty();
    }

    // ---- what befalls them ----

    /** Once a minute a caravan or a band of pilgrims may be waylaid: seldom on a quiet road, often on one that passes a war camp. */
    static void danger(ServerWorld world, WorldState state, Roads.Road road, Party p, Random random) {
        if (p.kind != Kind.CARAVAN && p.kind != Kind.PILGRIMS && p.kind != Kind.REFUGEES || !p.foes.isEmpty()) {
            return;
        }
        BlockPos here = new BlockPos((int) road.x(p.at), 64, (int) road.z(p.at));
        BlockPos camp = state.nearestActiveCamp(here, 300);
        double chance = camp != null ? LivingWorld.settings().ambushChance : LivingWorld.settings().ambushChance / 10;
        for (Party other : state.parties) {
            if (other.road == p.road && other.kind == Kind.PATROL) {
                chance /= 2;   // a patrolled road is a safer one
            }
        }
        if (random.nextDouble() >= chance) {
            return;
        }
        if (p.shown) {
            waylay(world, state, road, p, camp != null || random.nextBoolean());
        } else if (random.nextBoolean()) {
            lost(world, state, road, p, camp);
        }
    }

    /** Nobody was near: the party never arrives. */
    public static void lost(ServerWorld world, WorldState state, Roads.Road road, Party p, BlockPos camp) {
        state.grow(p.nation, 0, -2);
        if (camp != null) {
            WorldState.Camp c = state.campIfKnown(camp.asLong());
            if (c != null) {
                c.strength = Math.min(LivingWorld.settings().campMostRaiders, c.strength + 1);
            }
            state.grow(Faction.HORDE, 0, 1);
        }
        state.tell(world.getServer(), p.kind.title + " of the " + p.nation.title + " has been lost on the road to " + Roads.title(destination(road, p)) + "."
                + (camp != null ? " The war camp near " + camp.getX() + ", " + camp.getZ() + " is blamed." : ""));
        end(world, state, p);
    }

    /** Somebody is near: raiders of the Horde, or beasts (Tensura's, where it is installed), come at the party from the roadside. */
    public static void waylay(ServerWorld world, WorldState state, Roads.Road road, Party p, boolean horde) {
        Entity lead = world.getEntity(p.lead);
        if (!(lead instanceof LivingEntity victim)) {
            return;
        }
        Random random = world.getRandom();
        int i = road.clamp(p.at), n = 3 + random.nextInt(3), side = random.nextBoolean() ? 1 : -1;
        double ux = road.xs[Math.min(road.length() - 1, i + 2)] - road.xs[Math.max(0, i - 2)], uz = road.zs[Math.min(road.length() - 1, i + 2)] - road.zs[Math.max(0, i - 2)];
        double len = Math.max(0.01, Math.hypot(ux, uz));
        String beast = new String[]{"giant_ant", "black_spider", "knight_spider"}[random.nextInt(3)];
        for (int k = 0; k < n; k++) {
            Entity e = horde ? (k == 4 ? LivingWorld.BRUTE : LivingWorld.GRUNT).create(world) : Tensura.creature(world, beast);
            if (e == null) {
                e = EntityType.SPIDER.create(world);
            }
            if (!(e instanceof MobEntity mob)) {
                continue;
            }
            double away = 11 + random.nextInt(5), along = (k - n / 2.0) * 2.2;
            double x = lead.getX() - uz / len * away * side + ux / len * along, z = lead.getZ() + ux / len * away * side + uz / len * along;
            mob.refreshPositionAndAngles(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z, random.nextFloat() * 360, 0);
            mob.initialize(world, world.getLocalDifficulty(mob.getBlockPos()), SpawnReason.EVENT, null);
            mob.addCommandTag(TAG);
            mob.setTarget(victim);
            LIVE.add(mob.getUuid());
            p.foes.add(mob.getUuid());
            world.spawnEntity(mob);
        }
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (player.squaredDistanceTo(lead) < 64 * 64) {
                player.sendMessage(Text.literal(horde ? "Raiders of the Horde fall on the travellers!" : "Beasts come out of the wild at the travellers!").formatted(Formatting.RED), false);
            }
        }
    }

    /** A waylayer has died: whoever killed it is remembered as having stood by the party. */
    public static void onDeath(LivingEntity dead, DamageSource source) {
        if (dead.getCommandTags().contains(TAG) && source.getAttacker() instanceof ServerPlayerEntity player && dead.getServer() != null) {
            for (Party p : WorldState.of(dead.getServer()).parties) {
                if (p.foes.contains(dead.getUuid())) {
                    p.helpers.put(player.getUuid(), player);
                }
            }
        }
    }

    /** The last waylayer is dead and the party's leader still stands: those who helped are thanked. */
    private static void saved(ServerWorld world, WorldState state, Party p, LivingEntity lead) {
        for (ServerPlayerEntity player : p.helpers.values()) {
            UUID id = player.getUuid();
            if (player.isDisconnected()) {
                continue;
            }
            state.esteem(player, p.nation, 5, "travellers defended on the road");
            player.sendMessage(Text.literal("<" + lead.getName().getString() + "> We would be dead in a ditch but for you. Take this, and our thanks.").formatted(Formatting.YELLOW), false);
            if (!player.giveItemStack(Tensura.coins(200 + world.getRandom().nextInt(3) * 100))) {
                player.dropItem(Tensura.coins(200), false);
            }
            Guild.Member m = state.members.get(id);
            if (m != null && m.joined) {
                m.points += 2;
                player.sendMessage(Text.literal("The guild hears of it: 2 guild points.").formatted(Formatting.GREEN), false);
            }
        }
        p.helpers.clear();
        p.quiet = 180;
    }

    /** Its leader is dead before somebody's eyes: the party is no more. */
    private static void fallen(ServerWorld world, WorldState state, Roads.Road road, Party p) {
        if (p.kind == Kind.CARAVAN || p.kind == Kind.PILGRIMS || p.kind == Kind.REFUGEES) {
            state.grow(p.nation, 0, -2);
            state.tell(world.getServer(), p.kind.title + " of the " + p.nation.title + " has been cut down on the road to " + Roads.title(destination(road, p)) + ".");
        } else if (p.kind == Kind.ARMY) {
            War.routed(world, state, p);
        }
        end(world, state, p);
    }

    /** It has got where it was going. */
    static void arrive(ServerWorld world, WorldState state, Roads.Road road, Party p) {
        Faction from = p.back ? Roads.holderB(state, road) : Roads.holderA(state, road), to = p.back ? Roads.holderA(state, road) : Roads.holderB(state, road);
        Random random = world.getRandom();
        if (p.kind == Kind.ARMY) {
            if (War.arrived(world, state, road, p)) {
                return;   // it marches on down the next road
            }
        } else if (p.kind == Kind.REFUGEES) {
            War.sheltered(world, state, road, p, to);
        } else if (p.kind == Kind.LEGEND) {
            Legends.arrived(world, state, road, p);
        }
        if (p.kind == Kind.CARAVAN) {
            state.grow(from, 0, 1);
            state.grow(to, 0, 1);
            if (from != to && random.nextInt(4) == 0) {
                state.shift(from, to, 1);
            }
            if (random.nextInt(6) == 0) {
                state.tell(world.getServer(), "A caravan of the " + from.title + " has come in to " + Roads.title(destination(road, p)) + ".");
            }
        } else if (p.kind == Kind.PILGRIMS) {
            state.grow(Faction.SOLENNE, 0, 1);
        } else if (p.kind == Kind.PATROL) {
            state.grow(from, random.nextInt(3) == 0 ? 1 : 0, 0);
        }
        end(world, state, p);
    }

    public static void end(ServerWorld world, WorldState state, Party p) {
        hide(world, p);
        p.done = true;
        state.parties.remove(p);
        state.markDirty();
    }

    // ---- in the flesh ----

    static final FolkEntity.Look[] SELLER = {FolkEntity.Look.GOBLIN, FolkEntity.Look.DWARF_SMITH, FolkEntity.Look.HUMAN_MERCHANT, FolkEntity.Look.VALE_NOBLE, null,
            FolkEntity.Look.PRIESTESS, FolkEntity.Look.ELF_LADY, FolkEntity.Look.BEAST_TRADER};
    static final FolkEntity.Look[] SWORD = {FolkEntity.Look.HOBGOBLIN_GUARD, FolkEntity.Look.DWARF_GUARD, FolkEntity.Look.HUMAN_GUARD, FolkEntity.Look.VALE_KNIGHT, null,
            FolkEntity.Look.PALADIN, FolkEntity.Look.ELF_WARDEN, FolkEntity.Look.BEAST_WARRIOR};

    /** Who a party is made of: its leader first. */
    static List<FolkEntity> members(ServerWorld world, Party p) {
        Faction f = p.nation;
        FolkEntity.Look seller = SELLER[f.ordinal()], sword = SWORD[f.ordinal()];
        List<FolkEntity> out = new ArrayList<>();
        if (p.kind == Kind.LEGEND) {
            out.add(Legends.body(world, WorldState.of(world.getServer()), Legends.Legend.values()[Math.floorMod(p.legend, Legends.Legend.values().length)]));
            return out;
        }
        switch (p.kind) {
            case CARAVAN -> {
                out.add(FolkEntity.make(world, seller, FolkEntity.Job.MERCHANT, f));
                out.add(FolkEntity.make(world, sword, FolkEntity.Job.GUARD, f));
                out.add(FolkEntity.make(world, sword, FolkEntity.Job.GUARD, f));
            }
            case PATROL -> {
                for (int i = 0; i < 3; i++) {
                    out.add(FolkEntity.make(world, sword, FolkEntity.Job.GUARD, f));
                }
            }
            case PILGRIMS -> {
                out.add(FolkEntity.make(world, FolkEntity.Look.PRIESTESS, FolkEntity.Job.HEALER, f));
                out.add(FolkEntity.make(world, FolkEntity.Look.HUMAN_FARMER, FolkEntity.Job.VILLAGER, f));
                out.add(FolkEntity.make(world, FolkEntity.Look.HUMAN_FARMER, FolkEntity.Job.VILLAGER, f));
                out.add(FolkEntity.make(world, FolkEntity.Look.PALADIN, FolkEntity.Job.GUARD, f));
            }
            case ARMY -> {
                // What can be seen of a host on the march: its captain and a column behind (the elves bring a sorcerer).
                for (int i = 0; i < Math.max(2, Math.min(7, p.host)); i++) {
                    FolkEntity one = FolkEntity.make(world, i == 3 && f == Faction.EVERGROVE ? FolkEntity.Look.ELF_MAGE : sword, i == 0 ? FolkEntity.Job.CAPTAIN : FolkEntity.Job.SOLDIER, f);
                    one.enlist();
                    out.add(one);
                }
            }
            case REFUGEES -> {
                for (int i = 0; i < 4; i++) {
                    out.add(FolkEntity.make(world, i == 1 && f == Faction.BRIGHTMOOR ? FolkEntity.Look.HUMAN_FARMER : i == 2 && f == Faction.FEDERATION ? FolkEntity.Look.ORC_WORKER : seller, FolkEntity.Job.VILLAGER, f));
                }
            }
            default -> {
                out.add(FolkEntity.make(world, FolkEntity.Look.HUMAN_SWORDSMAN, FolkEntity.Job.ADVENTURER, f));
                out.add(FolkEntity.make(world, FolkEntity.Look.HUMAN_MAGE, FolkEntity.Job.ADVENTURER, f));
                out.add(FolkEntity.make(world, FolkEntity.Look.LIZARDFOLK, FolkEntity.Job.ADVENTURER, f));
            }
        }
        return out;
    }

    /** Puts a party on its road as real people (and, for a caravan, a beast to carry its goods). */
    public static void show(ServerWorld world, WorldState state, Party p) {
        Roads.Road road = state.road(p.road);
        if (road == null || p.shown) {
            return;
        }
        p.shown = true;
        p.stuck = 0;
        p.mark = p.at;
        List<FolkEntity> members = members(world, p);
        for (int j = 0; j < members.size(); j++) {
            FolkEntity f = members.get(j);
            place(world, road, f, p.at - p.dir() * 2.0 * j);
            f.journey(p.id, j == 0);
            f.addCommandTag(TAG);
            LIVE.add(f.getUuid());
            p.bodies.add(f.getUuid());
            if (j == 0) {
                p.lead = f.getUuid();
            }
            world.spawnEntity(f);
        }
        if (p.kind == Kind.CARAVAN || p.kind == Kind.REFUGEES) {
            // Fangmarch drives Tensura's cattledeer; everybody else loads a donkey (the dwarves, a mule).
            Entity beast = p.nation == Faction.FANGMARCH ? Tensura.creature(world, "cattledeer") : null;
            if (!(beast instanceof MobEntity)) {
                beast = (p.nation == Faction.IRONHOLD ? EntityType.MULE : EntityType.DONKEY).create(world);
            }
            if (beast instanceof MobEntity mob) {
                place(world, road, mob, p.at - p.dir() * 2.0 * members.size());
                if (mob instanceof AbstractDonkeyEntity donkey) {
                    donkey.setTame(true);
                    donkey.setHasChest(true);
                }
                mob.setPersistent();
                mob.addCommandTag(TAG);
                LIVE.add(mob.getUuid());
                p.bodies.add(mob.getUuid());
                world.spawnEntity(mob);
                mob.attachLeash(members.get(0), true);
            }
        }
    }

    private static void place(ServerWorld world, Roads.Road road, Entity e, double at) {
        double x = road.x(at), z = road.z(at);
        e.refreshPositionAndAngles(x + 0.5, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z + 0.5, 0, 0);
    }

    /** Nobody is near any more: the people are taken off the road, and the party goes on as a place along it. */
    public static void hide(ServerWorld world, Party p) {
        for (List<UUID> list : List.of(p.bodies, p.foes)) {
            for (UUID id : list) {
                Entity e = world.getEntity(id);
                if (e != null) {
                    if (e instanceof MobEntity mob) {
                        mob.detachLeash(true, false);
                    }
                    e.discard();
                }
                LIVE.remove(id);
            }
            list.clear();
        }
        p.helpers.clear();
        p.shown = false;
        p.lead = null;
    }

    /** Where one of a party should walk to next: x, y, z and how fast; null to stand. The leader follows the road, the rest follow the leader. */
    static double[] next(FolkEntity who, Party p, boolean leads, WorldState state) {
        ServerWorld world = (ServerWorld) who.getWorld();
        Roads.Road road = state.road(p.road);
        if (road == null || !p.foes.isEmpty()) {
            return null;
        }
        if (leads) {
            double to = p.at + p.dir() * 9;
            double x = road.x(to), z = road.z(to);
            return new double[]{x + 0.5, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), z + 0.5, 0.75};
        }
        Entity lead = world.getEntity(p.lead);
        if (lead == null) {
            return null;
        }
        double d = who.squaredDistanceTo(lead);
        if (d > 32 * 32) {
            who.refreshPositionAndAngles(lead.getX(), lead.getY(), lead.getZ(), who.getYaw(), 0);
            return null;
        }
        return d < 9 ? null : new double[]{lead.getX(), lead.getY(), lead.getZ(), d > 100 ? 1.0 : 0.8};
    }

    // ---- kept with the world ----

    static NbtList write(WorldState state) {
        NbtList list = new NbtList();
        for (Party p : state.parties) {
            NbtCompound n = new NbtCompound();
            n.putInt("id", p.id);
            n.putInt("road", p.road);
            n.putInt("kind", p.kind.ordinal());
            n.putString("nation", p.nation.id);
            n.putBoolean("back", p.back);
            n.putBoolean("turned", p.turned);
            n.putDouble("at", p.at);
            n.putInt("legend", p.legend);
            if (p.kind == Kind.ARMY) {
                n.putIntArray("route", p.route);
                n.putLong("target", p.target);
                n.putInt("host", p.host);
                n.putString("foe", p.foe == null ? "" : p.foe.id);
            }
            list.add(n);
        }
        return list;
    }

    static void read(WorldState state, NbtList list) {
        for (int i = 0; i < list.size(); i++) {
            NbtCompound n = list.getCompound(i);
            Party p = new Party();
            p.id = n.getInt("id");
            p.road = n.getInt("road");
            p.kind = Kind.values()[Math.floorMod(n.getInt("kind"), Kind.values().length)];
            Faction f = Faction.byId(n.getString("nation"));
            p.nation = f != null && f != Faction.HORDE ? f : Faction.BRIGHTMOOR;
            p.back = n.getBoolean("back");
            p.turned = n.getBoolean("turned");
            p.at = p.mark = n.getDouble("at");
            p.route = n.getIntArray("route");
            p.target = n.getLong("target");
            p.host = n.getInt("host");
            p.foe = Faction.byId(n.getString("foe"));
            p.legend = n.getInt("legend");
            if (p.kind == Kind.ARMY && (p.foe == null || p.host <= 0)) {
                continue;
            }
            state.parties.add(p);
        }
    }

    static int listType() {
        return NbtElement.COMPOUND_TYPE;
    }
}
