package zavi.livingworld;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SignBlock;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SignText;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.structure.Structure;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The roads between the nations' places.
 *
 * A place becomes known to the world when a player first comes near it.
 * The world then asks the game where the nearest places of the other
 * kinds lie (as /locate does, without building them) and joins the place
 * to the nearest few by road, gate to gate, unless too much sea lies
 * between. A road is a line worked out once from its two ends; it is laid
 * on the ground a chunk at a time, whenever a chunk it crosses is loaded
 * and has not been paved before. Laying follows the ground as it is:
 * the mod's own trodden earth, cobbles and flagstones on land, a plank
 * bridge over water, a lamp now and then, a signpost at each end and milestones between.
 * Only natural ground is ever paved: a column with anything built on it
 * is left alone.
 */
public final class Roads {
    /** The kinds of place roads run between (war camps and wayside camps have none), with their structure, nation and names. */
    public static final String[] LINKED = {"capital", "town", "hold", "citadel", "cathedral", "grove", "den"};
    private static final String[] STRUCTURES = {"stormwood_capital", "brightmoor_town", "ironhold", "valemont_citadel", "solenne_cathedral", "evergrove", "fangmarch_den"};
    private static final Faction[] NATIONS = {Faction.FEDERATION, Faction.BRIGHTMOOR, Faction.IRONHOLD, Faction.VALEMONT, Faction.SOLENNE, Faction.EVERGROVE, Faction.FANGMARCH};
    private static final String[] TITLES = {"the Stormwood capital", "a town of Brightmoor", "Ironhold", "the citadel of Valemont", "the cathedral of Solenne", "the Evergrove",
            "the den of Fangmarch"};
    /** How many soldiers each kind of place keeps when it is at full strength. */
    static final int[] GARRISON = {16, 10, 16, 18, 14, 12, 14};
    private static final String[] SIGNS = {"Stormwood", "Brightmoor", "Ironhold", "Valemont", "Solenne", "Evergrove", "Fangmarch"};
    /** How far a lamp, a milestone and the furthest rail of a bridge stand from the middle of the road. */
    static final double HALF_ROAD = 1.9, HALF_BRIDGE = 2.8;

    private Roads() {}

    public static int kind(String name) {
        for (int i = 0; i < LINKED.length; i++) {
            if (LINKED[i].equals(name)) {
                return i;
            }
        }
        return -1;
    }

    public static Faction nation(int kind) {
        return NATIONS[kind];
    }

    public static String title(int kind) {
        return TITLES[kind];
    }

    /** Who holds the place at one end of a road: the nation that built it, unless war has taken it. */
    public static Faction holder(WorldState state, int kind, int x, int z) {
        Place p = state.places.get(ChunkPos.toLong(x >> 4, z >> 4));
        return p != null ? p.holds() : NATIONS[kind];
    }

    public static Faction holderA(WorldState state, Road r) {
        return holder(state, r.kindA, r.ax, r.az);
    }

    public static Faction holderB(WorldState state, Road r) {
        return holder(state, r.kindB, r.bx, r.bz);
    }

    /** A place the world knows of: what it is and where its middle is. */
    public static final class Place {
        public final int kind, x, z;
        /** A player has been here (a place only heard of from afar is not searched from until then). */
        public boolean visited;
        /** Its neighbours have been looked for and its roads decided. */
        public boolean searched;
        int step;
        /** Who holds it now, if war has taken it from the nation that built it (null: its own). */
        public Faction holder;
        /** How many soldiers stand ready to defend it (the people you see are only some of them). */
        public int garrison;
        /** Where its lord sat, and who that was (look + 1), while the place is in an enemy's hands and the lord in exile. */
        public long throne;
        public int exiled;
        /** Fresh guards to be posted at the gate when somebody is next there to see it. */
        public int posts;

        Place(int kind, int x, int z) {
            this.kind = kind;
            this.x = x;
            this.z = z;
            this.garrison = GARRISON[kind];
        }

        /** The nation that holds it now. */
        public Faction holds() {
            return holder != null ? holder : NATIONS[kind];
        }

        /** The nation that built it. */
        public Faction nation() {
            return NATIONS[kind];
        }

        public String title() {
            return TITLES[kind];
        }

        public long key() {
            return ChunkPos.toLong(x >> 4, z >> 4);
        }

        /** Just outside its south gate, where its roads begin. */
        public int gateZ() {
            return z + Worldgen.half(LINKED[kind]) + 1;
        }
    }

    /** A road: its two ends, which of its chunks have been paved, and (worked out again whenever the world is loaded) the line it follows. */
    public static final class Road {
        public final int id, kindA, ax, az, kindB, bx, bz, slotA, slotB;
        public final LongOpenHashSet paved = new LongOpenHashSet();
        final boolean bare;
        float[] xs, zs;
        final Long2ObjectOpenHashMap<int[]> chunks = new Long2ObjectOpenHashMap<>();

        Road(int id, int kindA, int ax, int az, int slotA, int kindB, int bx, int bz, int slotB) {
            this.id = id;
            this.kindA = kindA;
            this.ax = ax;
            this.az = az;
            this.slotA = slotA;
            this.kindB = kindB;
            this.bx = bx;
            this.bz = bz;
            this.slotB = slotB;
            this.bare = false;
            line();
        }

        /** A straight stretch from one spot to another with nothing laid on it: for the tests, which need a road a few blocks long. */
        public Road(int id, int kindA, double x0, double z0, int kindB, double x1, double z1) {
            this.id = id;
            this.kindA = kindA;
            this.kindB = kindB;
            ax = (int) x0;
            az = (int) z0;
            bx = (int) x1;
            bz = (int) z1;
            slotA = slotB = 0;
            bare = true;
            int n = (int) Math.hypot(x1 - x0, z1 - z0) + 1;
            xs = new float[n];
            zs = new float[n];
            for (int i = 0; i < n; i++) {
                xs[i] = (float) (x0 + (x1 - x0) * i / Math.max(1, n - 1));
                zs[i] = (float) (z0 + (z1 - z0) * i / Math.max(1, n - 1));
            }
        }

        public int length() {
            return xs.length;
        }

        public double x(double at) {
            return xs[clamp(at)];
        }

        public double z(double at) {
            return zs[clamp(at)];
        }

        int clamp(double at) {
            return Math.max(0, Math.min(xs.length - 1, (int) Math.round(at)));
        }

        public boolean touches(long placeKey) {
            return ChunkPos.toLong(ax >> 4, az >> 4) == placeKey || ChunkPos.toLong(bx >> 4, bz >> 4) == placeKey;
        }

        /** The step of the road nearest a spot, looked for between two steps; -1 if none is within reach. */
        public int nearest(double x, double z, int from, int to, double reach) {
            int best = -1;
            double bestD = reach * reach;
            for (int i = Math.max(0, from); i <= Math.min(xs.length - 1, to); i++) {
                double d = (xs[i] - x) * (xs[i] - x) + (zs[i] - z) * (zs[i] - z);
                if (d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
            return best;
        }

        /** The way out of a place towards somewhere: out of the south gate, and round the wall by its corners if the way lies north. */
        private static List<double[]> exit(int kind, int x, int z, int tx, int tz) {
            int half = Worldgen.half(LINKED[kind]), h = half + 8;
            List<double[]> way = new ArrayList<>();
            way.add(new double[]{x, z + half + 1});
            way.add(new double[]{x, z + half + 7});
            if (tz <= z + half + 7) {
                int side = tx >= x ? 1 : -1;
                way.add(new double[]{x + side * h, z + h});
                if (Math.abs(tx - x) < h) {
                    way.add(new double[]{x + side * h, z - h});
                }
            }
            return way;
        }

        /** Works the line out from the two ends alone, so that it comes out the same every time: one step a block, bending a little as a real road does. */
        private void line() {
            List<double[]> way = exit(kindA, ax, az, bx, bz);
            List<double[]> back = exit(kindB, bx, bz, ax, az);
            for (int i = back.size() - 1; i >= 0; i--) {
                way.add(back.get(i));
            }
            int salt = Built.hash(ax, bx, az ^ bz * 31);
            List<float[]> points = new ArrayList<>();
            for (int w = 0; w + 1 < way.size(); w++) {
                double x0 = way.get(w)[0], z0 = way.get(w)[1], x1 = way.get(w + 1)[0], z1 = way.get(w + 1)[1];
                double len = Math.sqrt((x1 - x0) * (x1 - x0) + (z1 - z0) * (z1 - z0));
                if (len < 0.5) {
                    continue;
                }
                double ux = (x1 - x0) / len, uz = (z1 - z0) / len;
                double sway = len > 160 ? Math.min(12, len / 14) * (0.6 + (salt % 40) / 100.0) : 0, wave = 170 + salt / 64 % 90;   // (gentle enough that no step is over 1.4 blocks)
                for (int s = points.isEmpty() ? 0 : 1; s <= (int) len; s++) {
                    double taper = Math.min(1, Math.min(s / 60.0, (len - s) / 60.0));
                    double off = sway * taper * (Math.sin(2 * Math.PI * s / wave) + 0.5 * Math.sin(2 * Math.PI * s / (wave * 2.7) + 1.3));
                    points.add(new float[]{(float) (x0 + ux * s - uz * off), (float) (z0 + uz * s + ux * off)});
                }
                points.add(new float[]{(float) x1, (float) z1});
            }
            xs = new float[points.size()];
            zs = new float[points.size()];
            for (int i = 0; i < xs.length; i++) {
                xs[i] = points.get(i)[0];
                zs[i] = points.get(i)[1];
                for (int ox = -4; ox <= 4; ox += 8) {
                    for (int oz = -4; oz <= 4; oz += 8) {
                        long chunk = ChunkPos.toLong((int) Math.floor(xs[i] + ox) >> 4, (int) Math.floor(zs[i] + oz) >> 4);
                        int[] range = chunks.get(chunk);
                        if (range == null) {
                            chunks.put(chunk, new int[]{i, i});
                        } else {
                            range[1] = i;
                        }
                    }
                }
            }
            // The signposts stand a little way off the line: their chunks are the road's too.
            for (int[] post : new int[][]{signA(), signB()}) {
                chunks.putIfAbsent(ChunkPos.toLong(post[0] >> 4, post[1] >> 4), new int[]{0, -1});
            }
        }

        int[] signA() {
            return new int[]{ax + 3 + slotA, az + Worldgen.half(LINKED[kindA]) + 3};
        }

        int[] signB() {
            return new int[]{bx + 3 + slotB, bz + Worldgen.half(LINKED[kindB]) + 3};
        }
    }

    // ---- knowing places ----

    /** Makes a place known (the tests and the picture run call this directly). */
    public static Place know(WorldState state, int kind, int x, int z, boolean visited) {
        long key = ChunkPos.toLong(x >> 4, z >> 4);
        Place p = state.places.get(key);
        if (p == null) {
            p = new Place(kind, x, z);
            state.places.put(key, p);
            state.markDirty();
        }
        if (visited && !p.visited) {
            p.visited = true;
            state.markDirty();
        }
        return p;
    }

    /** Looks at the chunks round a spot for one of our places, and makes any it finds known as visited. Returns how many were new. */
    public static int look(ServerWorld world, WorldState state, BlockPos from) {
        int found = 0;
        ChunkPos middle = new ChunkPos(from);
        for (int dx = -6; dx <= 6; dx += 3) {
            for (int dz = -6; dz <= 6; dz += 3) {
                if (world.getChunkManager().getWorldChunk(middle.x + dx, middle.z + dz) == null) {
                    continue;
                }
                for (StructureStart start : world.getStructureAccessor().getStructureStarts(new ChunkPos(middle.x + dx, middle.z + dz), s -> s instanceof Worldgen.Coded)) {
                    Structure s = start.getStructure();
                    List<StructurePiece> pieces = start.getChildren();
                    int kind = s instanceof Worldgen.Coded c ? kind(c.kind()) : -1;
                    if (kind >= 0 && !pieces.isEmpty() && pieces.get(0) instanceof Built b) {
                        Place p = state.places.get(ChunkPos.toLong(b.cx >> 4, b.cz >> 4));
                        if (p == null || !p.visited) {
                            know(state, kind, b.cx, b.cz, true);
                            found++;
                        }
                    }
                }
            }
        }
        return found;
    }

    // ---- joining them ----

    public static List<Road> of(WorldState state, Place place) {
        List<Road> out = new ArrayList<>();
        for (Road r : state.roads) {
            if (r.touches(place.key())) {
                out.add(r);
            }
        }
        return out;
    }

    public static Road between(WorldState state, Place a, Place b) {
        for (Road r : state.roads) {
            if (r.touches(a.key()) && r.touches(b.key())) {
                return r;
            }
        }
        return null;
    }

    /** Joins two places by road (or gives back the road there already is). */
    public static Road join(WorldState state, Place a, Place b) {
        Road r = between(state, a, b);
        if (r == null) {
            r = new Road(++state.lastId, a.kind, a.x, a.z, of(state, a).size(), b.kind, b.x, b.z, of(state, b).size());
            state.roads.add(r);
            state.index(r);
            state.markDirty();
        }
        return r;
    }

    /** Whether too much of the straight way between two spots is sea for a road to be worth building. */
    static boolean overSea(ServerWorld world, int ax, int az, int bx, int bz) {
        double len = Math.sqrt((double) (bx - ax) * (bx - ax) + (double) (bz - az) * (bz - az));
        int steps = Math.max(1, (int) (len / 48)), wet = 0, run = 0, longest = 0, deep = 0, deepest = 0;
        var source = world.getChunkManager().getChunkGenerator().getBiomeSource();
        var sampler = world.getChunkManager().getNoiseConfig().getMultiNoiseSampler();
        for (int i = 0; i <= steps; i++) {
            int x = ax + (int) ((bx - ax) * (double) i / steps), z = az + (int) ((bz - az) * (double) i / steps);
            var biome = source.getBiome(x >> 2, 16, z >> 2, sampler);
            if (biome.isIn(BiomeTags.IS_OCEAN)) {
                wet++;
                longest = Math.max(longest, ++run);
                deepest = Math.max(deepest, biome.isIn(BiomeTags.IS_DEEP_OCEAN) ? ++deep : (deep = 0));
            } else {
                run = 0;
                deep = 0;
            }
        }
        // A bay or a strait is bridged. Not the deep sea, nor a crossing of some 400 blocks, nor a way that is a third water.
        return deepest >= 3 || longest >= 8 || wet * 3 > steps;
    }

    private static final ArrayDeque<Long> SEARCHING = new ArrayDeque<>();

    /** One step of looking for a place's neighbours: one kind of place a step (each is a pause of up to a second), then the roads are chosen. */
    private static void search(ServerWorld world, WorldState state, Place place) {
        Settings settings = LivingWorld.settings();
        if (place.step < LINKED.length) {
            int kind = place.step++;
            if (kind == place.kind) {
                return;   // the nearest of its own kind is itself
            }
            var registry = world.getRegistryManager().get(RegistryKeys.STRUCTURE);
            var entry = registry.getEntry(RegistryKey.of(RegistryKeys.STRUCTURE, LivingWorld.id(STRUCTURES[kind])));
            if (entry.isEmpty()) {
                return;
            }
            RegistryEntry<Structure> structure = entry.get();
            var at = world.getChunkManager().getChunkGenerator().locateStructure(world, RegistryEntryList.of(structure), new BlockPos(place.x, 64, place.z),
                    Math.max(1, settings.roadReach / 736), false);
            if (at != null) {
                int x = (at.getFirst().getX() >> 4 << 4) + 8, z = (at.getFirst().getZ() >> 4 << 4) + 8;
                if (Math.hypot(x - place.x, z - place.z) <= settings.roadReach) {
                    know(state, kind, x, z, false);
                }
            }
            return;
        }
        place.searched = true;
        state.markDirty();
        choose(world, state, place);
    }

    /** Joins a place to the nearest few places known within reach. */
    public static List<Road> choose(ServerWorld world, WorldState state, Place place) {
        Settings settings = LivingWorld.settings();
        List<Place> near = new ArrayList<>();
        for (Place other : state.places.values()) {
            if (other != place && Math.hypot(other.x - place.x, other.z - place.z) <= settings.roadReach) {
                near.add(other);
            }
        }
        near.sort(Comparator.comparingDouble(o -> Math.hypot(o.x - place.x, o.z - place.z)));
        List<Road> made = new ArrayList<>();
        int mine = of(state, place).size();
        for (Place other : near) {
            if (mine >= settings.roadsPerPlace) {
                break;
            }
            if (between(state, place, other) != null || of(state, other).size() >= settings.roadsPerPlace + 2) {
                continue;
            }
            if (overSea(world, place.x, place.z, other.x, other.z)) {
                LivingWorld.LOG.info("No road from {} at {}, {} to {} at {}, {}: too much sea lies between", TITLES[place.kind], place.x, place.z, TITLES[other.kind], other.x, other.z);
                continue;
            }
            Road r = join(state, place, other);
            made.add(r);
            mine++;
            synchronized (QUEUE) {
                for (long chunk : r.chunks.keySet()) {   // what is already loaded is paved now; the rest as it is loaded
                    QUEUE.enqueue(chunk);
                }
            }
            LivingWorld.LOG.info("A road now runs from {} at {}, {} to {} at {}, {} ({} blocks)", TITLES[r.kindA], r.ax, r.az, TITLES[r.kindB], r.bx, r.bz, r.length());
        }
        return made;
    }

    // ---- laying them ----

    private static final LongArrayFIFOQueue QUEUE = new LongArrayFIFOQueue();
    private static volatile Long2ObjectOpenHashMap<List<Road>> live;
    private static int clock;

    /** A chunk has been loaded: if a road crosses it, it is looked at on the next tick. */
    public static void loaded(ServerWorld world, ChunkPos pos) {
        Long2ObjectOpenHashMap<List<Road>> index = live;
        if (index != null && world.getRegistryKey() == net.minecraft.world.World.OVERWORLD && index.containsKey(pos.toLong())) {
            synchronized (QUEUE) {
                QUEUE.enqueue(pos.toLong());
            }
        }
    }

    public static void tick(MinecraftServer server) {
        if (!LivingWorld.settings().roads) {
            return;
        }
        ServerWorld world = server.getOverworld();
        WorldState state = WorldState.of(server);
        live = state.roadChunks;
        for (int n = 0; n < 4; n++) {
            long chunk;
            synchronized (QUEUE) {
                if (QUEUE.isEmpty()) {
                    break;
                }
                chunk = QUEUE.dequeueLong();
            }
            pave(world, state, new ChunkPos(chunk));
        }
        clock++;
        if (clock % 100 == 0) {
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                if (player.getWorld() == world && !player.isSpectator()) {
                    look(world, state, player.getBlockPos());
                }
            }
            // Whatever road lies near a player and is not laid yet is laid now (a chunk can be missed when it is first loaded).
            if (!state.roads.isEmpty()) {
                for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                    ChunkPos at = player.getChunkPos();
                    for (int dx = -6; dx <= 6 && player.getWorld() == world; dx++) {
                        for (int dz = -6; dz <= 6; dz++) {
                            List<Road> here = state.roadChunks.get(ChunkPos.toLong(at.x + dx, at.z + dz));
                            if (here != null) {
                                for (Road r : here) {
                                    if (!r.paved.contains(ChunkPos.toLong(at.x + dx, at.z + dz))) {
                                        synchronized (QUEUE) {
                                            QUEUE.enqueue(ChunkPos.toLong(at.x + dx, at.z + dz));
                                        }
                                        break;
                                    }
                                }
                            }
                        }
                    }
                }
            }
            for (Place p : state.places.values()) {
                if (p.visited && !p.searched && !SEARCHING.contains(p.key())) {
                    SEARCHING.add(p.key());
                }
            }
        }
        if (clock % 40 == 0 && !SEARCHING.isEmpty()) {
            Place p = state.places.get(SEARCHING.peek());
            if (p == null || p.searched) {
                SEARCHING.poll();
            } else {
                search(world, state, p);
            }
        }
    }

    /** Lays whatever roads cross a chunk and have not been laid there yet, if the chunk is loaded. */
    static void pave(ServerWorld world, WorldState state, ChunkPos chunk) {
        List<Road> roads = state.roadChunks.get(chunk.toLong());
        if (roads == null || world.getChunkManager().getWorldChunk(chunk.x, chunk.z) == null) {
            return;
        }
        for (Road r : roads) {
            if (r.paved.add(chunk.toLong())) {
                lay(world, r, chunk);
                state.markDirty();
            }
        }
    }

    /** Lays a whole road at once, loading every chunk it crosses (the tests and the picture run). */
    public static void laySoon(ServerWorld world, WorldState state, Road r) {
        for (long chunk : r.chunks.keySet()) {
            world.getChunk(ChunkPos.getPackedX(chunk), ChunkPos.getPackedZ(chunk));
            pave(world, state, new ChunkPos(chunk));
        }
    }

    private static boolean clearable(BlockState s) {
        return s.isAir() || s.isIn(BlockTags.LEAVES) || s.isIn(BlockTags.LOGS) || s.getFluidState().isEmpty() && (s.isReplaceable() || s.isIn(BlockTags.FLOWERS)
                || s.isIn(BlockTags.SAPLINGS) || s.isOf(Blocks.SUGAR_CANE) || s.isOf(Blocks.BAMBOO) || s.isOf(Blocks.CACTUS) || s.isOf(Blocks.PUMPKIN) || s.isOf(Blocks.MELON)
                || s.isOf(Blocks.SWEET_BERRY_BUSH) || s.isOf(Blocks.BROWN_MUSHROOM_BLOCK) || s.isOf(Blocks.RED_MUSHROOM_BLOCK) || s.isOf(Blocks.MUSHROOM_STEM)
                || s.isOf(Blocks.BEE_NEST) || s.isOf(Blocks.MOSS_CARPET) || s.isOf(Blocks.SNOW) || s.isOf(Blocks.VINE) || s.isOf(Blocks.COCOA) || s.isOf(Blocks.MANGROVE_ROOTS)
                || s.isOf(Blocks.BROWN_MUSHROOM) || s.isOf(Blocks.RED_MUSHROOM) || s.isOf(Blocks.AZALEA) || s.isOf(Blocks.FLOWERING_AZALEA) || s.isOf(Blocks.BIG_DRIPLEAF));
    }

    /** Ground as the world made it, or as a road left it. Anything else under a road is somebody's work and is left alone. */
    private static boolean natural(BlockState s) {
        return s.isIn(BlockTags.DIRT) || s.isIn(BlockTags.SAND) || s.isIn(BlockTags.BASE_STONE_OVERWORLD) || s.isIn(BlockTags.TERRACOTTA) || s.isOf(Blocks.GRAVEL)
                || s.isOf(Blocks.SNOW_BLOCK) || s.isOf(Blocks.POWDER_SNOW) || s.isOf(Blocks.SANDSTONE) || s.isOf(Blocks.RED_SANDSTONE) || s.isOf(Blocks.CLAY)
                || s.isOf(Blocks.DIRT_PATH) || s.isOf(Blocks.CALCITE) || s.isOf(Blocks.SMOOTH_SANDSTONE) || s.isOf(Blocks.PACKED_MUD)
                || s.isOf(LivingWorld.TRODDEN_ROAD) || s.isOf(LivingWorld.COBBLED_ROAD) || s.isOf(LivingWorld.FLAGSTONE_ROAD);
    }

    private static boolean water(BlockState s) {
        return s.getFluidState().isIn(FluidTags.WATER) || s.isOf(Blocks.ICE) || s.isOf(Blocks.FROSTED_ICE);
    }

    /**
     * The ground of a column: its height, with what kind it is in the second number (0 land, 1 water, 2 not ours to
     * touch) and how high the growth above it reaches in the third.
     */
    public static int[] ground(ServerWorld world, int x, int z) {
        int top = world.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z) - 1;
        BlockPos.Mutable at = new BlockPos.Mutable(x, top, z);
        for (int y = top; y > top - 48 && y > world.getBottomY(); y--) {
            BlockState s = world.getBlockState(at.setY(y));
            if (water(s)) {
                return new int[]{y, 1, top};
            }
            if (natural(s)) {
                return new int[]{y, 0, top};
            }
            if (!clearable(s)) {
                break;
            }
        }
        return new int[]{top, 2, top};
    }

    /** What the road is made of here: flagstones on sand, cobbles by a gate and on rock, trodden earth elsewhere (with a cobble now and then). */
    private static BlockState surface(BlockState under, int x, int z, boolean town, boolean middle) {
        int h = Built.hash(x, 7, z) % 20;
        if (under.isIn(BlockTags.SAND) || under.isOf(Blocks.SANDSTONE) || under.isOf(Blocks.SMOOTH_SANDSTONE) || under.isOf(Blocks.RED_SANDSTONE) || under.isOf(LivingWorld.FLAGSTONE_ROAD)) {
            return LivingWorld.FLAGSTONE_ROAD.getDefaultState();
        }
        if (town || under.isOf(LivingWorld.COBBLED_ROAD)) {
            return LivingWorld.COBBLED_ROAD.getDefaultState();
        }
        if (under.isIn(BlockTags.DIRT) || under.isOf(Blocks.DIRT_PATH) || under.isOf(Blocks.CLAY) || under.isOf(Blocks.PACKED_MUD) || under.isOf(LivingWorld.TRODDEN_ROAD)) {
            return (h < (middle ? 19 : 17) ? LivingWorld.TRODDEN_ROAD : LivingWorld.COBBLED_ROAD).getDefaultState();
        }
        return (h < 14 ? LivingWorld.COBBLED_ROAD : LivingWorld.TRODDEN_ROAD).getDefaultState();
    }

    static String compass(double dx, double dz) {
        String ns = dz < -Math.abs(dx) / 2 ? "north" : dz > Math.abs(dx) / 2 ? "south" : "", ew = dx > Math.abs(dz) / 2 ? "east" : dx < -Math.abs(dz) / 2 ? "west" : "";
        return ns.isEmpty() || ew.isEmpty() ? ns + ew : ns + "-" + ew;
    }

    private static void sign(ServerWorld world, int x, int z, int turn, boolean stone, String... lines) {
        int[] g = ground(world, x, z);
        if (g[1] != 0) {
            return;
        }
        BlockPos at = new BlockPos(x, g[0] + (stone ? 2 : 1), z);
        for (int y = g[0] + 1; y <= g[2]; y++) {
            world.setBlockState(new BlockPos(x, y, z), Blocks.AIR.getDefaultState(), 3);
        }
        if (stone) {
            world.setBlockState(at.down(), LivingWorld.MILESTONE.getDefaultState(), 3);
        }
        world.setBlockState(at, Blocks.SPRUCE_SIGN.getDefaultState().with(SignBlock.ROTATION, turn & 15), 3);
        if (world.getBlockEntity(at) instanceof SignBlockEntity sign) {
            SignText text = new SignText();
            for (int i = 0; i < lines.length && i < 4; i++) {
                text = text.withMessage(i, Text.literal(lines[i]));
            }
            sign.setText(text, true);
            sign.setText(text, false);
            sign.setWaxed(true);
            sign.markDirty();
        }
    }

    /** Lays one road in one chunk. */
    private static void lay(ServerWorld world, Road r, ChunkPos chunk) {
        int[] range = r.chunks.get(chunk.toLong());
        if (range == null) {
            return;
        }
        int x0 = chunk.getStartX(), z0 = chunk.getStartZ(), n = r.length();
        float[] best = new float[256];
        int[] step = new int[256];
        java.util.Arrays.fill(best, 99f);
        int from = Math.max(0, range[0] - 6), to = Math.min(n - 1, range[1] + 6);
        for (int i = from; i <= to; i++) {
            float px = r.xs[i], pz = r.zs[i];
            for (int x = Math.max(x0, (int) Math.floor(px - 3)); x <= Math.min(x0 + 15, (int) Math.ceil(px + 3)); x++) {
                for (int z = Math.max(z0, (int) Math.floor(pz - 3)); z <= Math.min(z0 + 15, (int) Math.ceil(pz + 3)); z++) {
                    float d = (x + 0.5f - px) * (x + 0.5f - px) + (z + 0.5f - pz) * (z + 0.5f - pz);
                    int c = (x - x0) * 16 + z - z0;
                    if (d < best[c]) {
                        best[c] = d;
                        step[c] = i;
                    }
                }
            }
        }
        BlockPos.Mutable at = new BlockPos.Mutable();
        List<BlockPos> rails = new ArrayList<>();
        for (int c = 0; c < 256; c++) {
            double d = Math.sqrt(best[c]);
            if (d > HALF_BRIDGE) {
                continue;
            }
            int x = x0 + c / 16, z = z0 + c % 16, i = step[c];
            int[] g = ground(world, x, z);
            if (g[1] == 1) {   // water: a deck of planks one above it, railed, on a pier every sixth step
                world.setBlockState(at.set(x, g[0] + 1, z), LivingWorld.BRIDGE_PLANKS.getDefaultState(), 3);
                for (int y = g[0] + 2; y <= g[2]; y++) {
                    world.setBlockState(at.set(x, y, z), Blocks.AIR.getDefaultState(), 3);
                }
                if (d > HALF_ROAD) {
                    rails.add(new BlockPos(x, g[0] + 2, z));
                    if (i % 6 == 0) {
                        for (int y = g[0]; y > g[0] - 24 && (water(world.getBlockState(at.set(x, y, z))) || world.getBlockState(at).isReplaceable()); y--) {
                            world.setBlockState(at, LivingWorld.ROAD_POST.getDefaultState(), 3);
                        }
                    }
                }
            } else if (g[1] == 0 && d > HALF_ROAD) {   // beside the road: boughs that hang over it are cut back
                for (int y = g[0] + 1; y <= Math.min(g[2], g[0] + 4); y++) {
                    if (world.getBlockState(at.set(x, y, z)).isIn(BlockTags.LEAVES)) {
                        world.setBlockState(at, Blocks.AIR.getDefaultState(), 3);
                    }
                }
            } else if (g[1] == 0) {
                boolean town = i < 40 || i > n - 41;
                world.setBlockState(at.set(x, g[0], z), surface(world.getBlockState(at), x, z, town, d < 0.8), 3);
                for (int y = g[0] + 1; y <= g[2]; y++) {
                    world.setBlockState(at.set(x, y, z), Blocks.AIR.getDefaultState(), 3);
                }
            }
        }
        for (BlockPos rail : rails) {   // (set last, and through the block's own placing rule, so that each joins its neighbours)
            world.setBlockState(rail, Block.postProcessState(LivingWorld.BRIDGE_RAIL.getDefaultState(), world, rail), 3);
        }
        // Lamps, milestones and the signposts at the two ends.
        for (int i = from; i <= to; i++) {
            boolean lamp = i % 64 == 32 && LivingWorld.settings().roadLamps, stone = i % 320 == 176;
            if (!lamp && !stone || i < 12 || i > n - 13) {
                continue;
            }
            double ux = r.xs[Math.min(n - 1, i + 2)] - r.xs[Math.max(0, i - 2)], uz = r.zs[Math.min(n - 1, i + 2)] - r.zs[Math.max(0, i - 2)], len = Math.max(0.01, Math.hypot(ux, uz));
            int side = stone ? -1 : (i / 64 & 1) == 0 ? 1 : -1;
            int x = (int) Math.floor(r.xs[i] - uz / len * 3.4 * side), z = (int) Math.floor(r.zs[i] + ux / len * 3.4 * side);
            if (x >> 4 != chunk.x || z >> 4 != chunk.z) {
                continue;
            }
            if (stone) {
                double toA = Math.hypot(r.xs[i] - r.ax, r.zs[i] - r.az), toB = Math.hypot(r.xs[i] - r.bx, r.zs[i] - r.bz);
                sign(world, x, z, (int) Math.round(Math.atan2(-ux, uz) / (Math.PI / 8)) + 4, true, SIGNS[r.kindA], (int) toA + " blocks " + compass(r.ax - r.xs[i], r.az - r.zs[i]),
                        SIGNS[r.kindB], (int) toB + " blocks " + compass(r.bx - r.xs[i], r.bz - r.zs[i]));
            } else {
                int[] g = ground(world, x, z);
                if (g[1] == 0 && g[2] - g[0] < 3) {
                    for (int y = g[0] + 1; y <= g[2]; y++) {
                        world.setBlockState(at.set(x, y, z), Blocks.AIR.getDefaultState(), 3);
                    }
                    world.setBlockState(at.set(x, g[0] + 1, z), LivingWorld.ROAD_POST.getDefaultState(), 3);
                    world.setBlockState(at.set(x, g[0] + 2, z), LivingWorld.ROAD_POST.getDefaultState(), 3);
                    world.setBlockState(at.set(x, g[0] + 3, z), LivingWorld.WAYLAMP.getDefaultState(), 3);
                }
            }
        }
        int[] a = r.signA(), b = r.signB();
        int far = (int) Math.hypot(r.bx - r.ax, r.bz - r.az);
        if (a[0] >> 4 == chunk.x && a[1] >> 4 == chunk.z) {
            sign(world, a[0], a[1], 8, false, "Road to", SIGNS[r.kindB], far + " blocks", compass(r.bx - r.ax, r.bz - r.az));
        }
        if (b[0] >> 4 == chunk.x && b[1] >> 4 == chunk.z) {
            sign(world, b[0], b[1], 8, false, "Road to", SIGNS[r.kindA], far + " blocks", compass(r.ax - r.bx, r.az - r.bz));
        }
    }

    // ---- telling of them ----

    /** The known place nearest a spot, within reach; null if there is none. */
    public static Place nearest(WorldState state, BlockPos from, double reach) {
        Place best = null;
        double bestD = reach;
        for (Place p : state.places.values()) {
            double d = Math.hypot(p.x - from.getX(), p.z - from.getZ());
            if (d < bestD && p.visited) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** The far end of a road, seen from a place: its kind, x and z. */
    public static int[] farEnd(Road r, Place from) {
        return ChunkPos.toLong(r.ax >> 4, r.az >> 4) == from.key() ? new int[]{r.kindB, r.bx, r.bz} : new int[]{r.kindA, r.ax, r.az};
    }

    /** A sentence about one of the roads out of a place, for its people to say; null if it has none. */
    static String word(WorldState state, Place place, net.minecraft.util.math.random.Random random) {
        List<Road> roads = of(state, place);
        if (roads.isEmpty()) {
            return null;
        }
        Road r = roads.get(random.nextInt(roads.size()));
        int[] end = farEnd(r, place);
        BlockPos camp = state.nearestActiveCamp(new BlockPos((int) r.x(r.length() / 2.0), 64, (int) r.z(r.length() / 2.0)), 400);
        return "The road out of the south gate goes " + compass(end[1] - place.x, end[2] - place.z) + " to " + TITLES[end[0]] + ", "
                + (int) Math.hypot(end[1] - place.x, end[2] - place.z) + " blocks." + (camp != null ? " Mind yourself on it: the Horde has a camp near that road." : " Follow the lamps.");
    }

    // ---- kept with the world ----

    static NbtCompound write(WorldState state) {
        NbtCompound all = new NbtCompound();
        NbtList places = new NbtList();
        for (Place p : state.places.values()) {
            NbtCompound n = new NbtCompound();
            n.putInt("kind", p.kind);
            n.putInt("x", p.x);
            n.putInt("z", p.z);
            n.putBoolean("visited", p.visited);
            n.putBoolean("searched", p.searched);
            if (p.holder != null) {
                n.putString("holder", p.holder.id);
            }
            n.putInt("garrison", p.garrison);
            if (p.exiled != 0) {
                n.putInt("exiled", p.exiled);
                n.putLong("throne", p.throne);
            }
            n.putInt("posts", p.posts);
            places.add(n);
        }
        all.put("places", places);
        NbtList roads = new NbtList();
        for (Road r : state.roads) {
            if (r.bare) {
                continue;
            }
            NbtCompound n = new NbtCompound();
            n.putInt("id", r.id);
            n.putIntArray("ends", new int[]{r.kindA, r.ax, r.az, r.slotA, r.kindB, r.bx, r.bz, r.slotB});
            n.putLongArray("paved", r.paved.toLongArray());
            roads.add(n);
        }
        all.put("roads", roads);
        all.putInt("lastId", state.lastId);
        return all;
    }

    static void read(WorldState state, NbtCompound all) {
        NbtList places = all.getList("places", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < places.size(); i++) {
            NbtCompound n = places.getCompound(i);
            int kind = n.getInt("kind");
            if (kind >= 0 && kind < LINKED.length) {
                Place p = new Place(kind, n.getInt("x"), n.getInt("z"));
                p.visited = n.getBoolean("visited");
                p.searched = n.getBoolean("searched");
                p.step = p.searched ? LINKED.length : 0;
                Faction holder = Faction.byId(n.getString("holder"));
                p.holder = holder == null || holder == Faction.HORDE || holder == NATIONS[kind] ? null : holder;
                p.garrison = n.contains("garrison") ? n.getInt("garrison") : GARRISON[kind];   // (a world from before 1.3.0 has full garrisons)
                p.exiled = n.getInt("exiled");
                p.throne = n.getLong("throne");
                p.posts = n.getInt("posts");
                state.places.put(p.key(), p);
            }
        }
        NbtList roads = all.getList("roads", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < roads.size(); i++) {
            NbtCompound n = roads.getCompound(i);
            int[] e = n.getIntArray("ends");
            if (e.length == 8 && e[0] >= 0 && e[0] < LINKED.length && e[4] >= 0 && e[4] < LINKED.length) {
                Road r = new Road(n.getInt("id"), e[0], e[1], e[2], e[3], e[4], e[5], e[6], e[7]);
                for (long chunk : n.getLongArray("paved")) {
                    r.paved.add(chunk);
                }
                state.roads.add(r);
                state.index(r);
            }
        }
        state.lastId = all.getInt("lastId");
    }
}
