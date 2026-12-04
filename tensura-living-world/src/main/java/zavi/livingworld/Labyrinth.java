package zavi.livingworld;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * The Labyrinth of a hundred floors, and the small dungeons of the Overworld.
 *
 * Tensura has a labyrinth of its own: one entrance hall in its own dimension, with a gatekeeper, and a set of
 * labyrinth bricks. It has no floors. This is the floors: a dimension of the mod's own in which each floor is a maze
 * built in code the first time somebody sets foot on it, out of Tensura's labyrinth bricks where Tensura is installed,
 * and peopled with Tensura's own monsters.
 *
 * A floor lies at (index x 1024, lane x 1024). Lane 0 is the Labyrinth; every dungeon door in the Overworld gets a
 * lane of its own, three floors deep. Every tenth floor of the Labyrinth, and a dungeon's last, is a warden's hall: the
 * way on stays shut while a warden lives. A floor nobody has walked for some days is built afresh, with a new plan.
 *
 * How hard a floor is depends on how deep it is and on nothing else.
 */
public final class Labyrinth {
    private Labyrinth() {
    }

    public static final RegistryKey<World> HOME = RegistryKey.of(RegistryKeys.WORLD, Identifier.of(LivingWorld.ID, "labyrinth"));
    /** Where the floors are: the labyrinth's own dimension, except in the tests (the test server has only the plain game's three). */
    public static RegistryKey<World> WORLD = HOME;

    public static void pretend(RegistryKey<World> key) {
        WORLD = key == null ? HOME : key;
    }
    public static final int FLOORS = 100, PITCH = 1024, Y = 64, HALL = 33;
    static final String FLOOR = "lw_floor", RAW = "lw_raw", WARDEN = "lw_warden";
    static final Identifier MODIFIER = Identifier.of(LivingWorld.ID, "depth");

    /** One floor: where it is and what it is. */
    public record Spec(int lane, int index, int depth, boolean boss, boolean last) {
        public int ox() {
            return index * PITCH;
        }

        public int oz() {
            return lane * PITCH;
        }

        public long key() {
            return ((long) lane << 32) | index;
        }

        /** How many cells across its maze is. */
        public int cells() {
            return depth <= 20 ? 7 : depth <= 50 ? 9 : depth <= 80 ? 11 : 13;
        }

        public int size() {
            return boss ? HALL : cells() * 4 + 1;
        }

        public int height() {
            return boss ? 9 : 5;
        }

        public Box box() {
            return new Box(ox() - 1, Y - 2, oz() - 1, ox() + size() + 1, Y + height() + 2, oz() + size() + 1);
        }

        public BlockPos arrival() {
            return boss ? new BlockPos(ox() + 16, Y, oz() + 29) : new BlockPos(ox() + 2, Y, oz() + 2);
        }
    }

    /** What the world remembers of a floor. */
    public static final class FloorState {
        public int epoch;
        public long lastVisit;
        public boolean built, cleared;
    }

    /** What the world remembers of a player and the Labyrinth. */
    public static final class Run {
        /** The deepest floor of the Labyrinth ever stood on, and the deepest warden's floor seen cleared. */
        public int deepest, checkpoint;
        /** Where they came in from: to be put back there. */
        public long back;
        public String backWorld = "";
        public boolean inside;
    }

    /** A dungeon door in the Overworld: its lane, how deep its floors count as, and what it is called. */
    public static final class Door {
        public int lane, level;
        public String name = "";
    }

    /** Everything kept with the world. */
    public static final class Data {
        public final Map<UUID, Run> runs = new HashMap<>();
        public final Map<Long, FloorState> floors = new HashMap<>();
        public final Map<Long, Door> doors = new HashMap<>();
        public int nextLane = 1, record;
    }

    public static Spec floor(int index) {
        return new Spec(0, index, index, index % 10 == 0, index >= FLOORS);
    }

    public static Spec dungeon(Door door, int index) {
        return new Spec(door.lane, index, door.level + index * 2, index >= 3, index >= 3);
    }

    /** Which floor a spot in the labyrinth's dimension belongs to, or null. */
    public static Spec at(Data data, BlockPos pos) {
        int index = Math.floorDiv(pos.getX() + 128, PITCH), lane = Math.floorDiv(pos.getZ() + 128, PITCH);
        if (index < 1) {
            return null;
        }
        if (lane == 0) {
            return index <= FLOORS ? floor(index) : null;
        }
        for (Door d : data.doors.values()) {
            if (d.lane == lane) {
                return index <= 3 ? dungeon(d, index) : null;
            }
        }
        return null;
    }

    public static ServerWorld world(MinecraftServer server) {
        return server.getWorld(WORLD);
    }

    public static boolean inside(Entity e) {
        return e.getWorld().getRegistryKey() == WORLD;
    }

    // ---- what a floor is made of, and who lives on it ----

    private static BlockState block(String tensura, Block plain) {
        return Registries.BLOCK.getOrEmpty(Identifier.of("tensura", tensura)).orElse(plain).getDefaultState();
    }

    /** The stone of a floor: {wall, floor, ceiling light}. Three looks, turn and turn about every ten floors, in Tensura's labyrinth bricks. */
    public static BlockState[] stone(int depth) {
        return switch (((depth - 1) / 10) % 3) {
            case 0 -> new BlockState[]{block("labyrinth_bricks", Blocks.STONE_BRICKS), block("labyrinth_stone", Blocks.POLISHED_ANDESITE), Blocks.SEA_LANTERN.getDefaultState()};
            case 1 -> new BlockState[]{block("dark_labyrinth_bricks", Blocks.DEEPSLATE_BRICKS), block("dark_labyrinth_stone", Blocks.POLISHED_DEEPSLATE), Blocks.SHROOMLIGHT.getDefaultState()};
            default -> new BlockState[]{block("cream_labyrinth_bricks", Blocks.CUT_SANDSTONE), block("cream_labyrinth_stone", Blocks.SMOOTH_SANDSTONE), Blocks.GLOWSTONE.getDefaultState()};
        };
    }

    /** Who walks each ten floors: Tensura's creature, then the plain game's for a server without Tensura. */
    static final String[][] FOLK = {
            {"giant_ant", "minecraft:zombie", "giant_bat", "minecraft:skeleton", "black_spider", "minecraft:spider"},
            {"black_spider", "minecraft:spider", "direwolf", "minecraft:husk", "giant_ant", "minecraft:skeleton"},
            {"direwolf", "minecraft:husk", "evil_centipede", "minecraft:cave_spider", "black_spider", "minecraft:stray"},
            {"knight_spider", "minecraft:cave_spider", "evil_centipede", "minecraft:stray", "armorsaurus", "minecraft:vindicator"},
            {"armorsaurus", "minecraft:vindicator", "blade_tiger", "minecraft:wither_skeleton", "knight_spider", "minecraft:stray"},
            {"blade_tiger", "minecraft:wither_skeleton", "tempest_serpent", "minecraft:vindicator", "knight_spider", "minecraft:blaze"},
            {"tempest_serpent", "minecraft:wither_skeleton", "lesser_daemon", "minecraft:blaze", "blade_tiger", "minecraft:vindicator"},
            {"lesser_daemon", "minecraft:wither_skeleton", "tempest_serpent", "minecraft:blaze", "knight_spider", "minecraft:vindicator"},
            {"lesser_daemon", "minecraft:wither_skeleton", "tempest_serpent", "minecraft:blaze", "blade_tiger", "minecraft:vindicator"},
            {"greater_daemon", "minecraft:wither_skeleton", "lesser_daemon", "minecraft:blaze", "blade_tiger", "minecraft:vindicator"}};
    /** The wardens of the ten halls (the last hall has three). */
    static final String[][] WARDENS = {{"knight_spider"}, {"armorsaurus"}, {"blade_tiger"}, {"tempest_serpent"}, {"orc_lord"}, {"lesser_daemon"}, {"greater_daemon"}, {"orc_disaster"},
            {"greater_daemon", "lesser_daemon", "lesser_daemon"}, {"orc_disaster", "greater_daemon", "tempest_serpent"}};
    static final String[] HALLS = {"Tenth", "Twentieth", "Thirtieth", "Fortieth", "Fiftieth", "Sixtieth", "Seventieth", "Eightieth", "Ninetieth", "Hundredth"};

    private static int band(int depth) {
        return Math.max(0, Math.min(9, (depth - 1) / 10));
    }

    private static MobEntity creature(ServerWorld world, String tensura, String plain) {
        Entity e = Tensura.creature(world, tensura);
        if (!(e instanceof MobEntity)) {
            e = Registries.ENTITY_TYPE.get(Identifier.of(plain)).create(world);
        }
        return e instanceof MobEntity m ? m : null;
    }

    private static void add(MobEntity m, RegistryEntry<EntityAttribute> attribute, double value, EntityAttributeModifier.Operation how) {
        EntityAttributeInstance on = m.getAttributeInstance(attribute);
        if (on != null) {
            on.removeModifier(MODIFIER);
            on.addPersistentModifier(new EntityAttributeModifier(MODIFIER, value, how));
        }
    }

    /** Stands one of a floor's creatures on it, as strong as the floor is deep. */
    static MobEntity stand(ServerWorld world, Spec spec, int epoch, MobEntity m, double x, double z, boolean warden) {
        m.refreshPositionAndAngles(x, Y, z, world.getRandom().nextFloat() * 360, 0);
        try {
            m.initialize(world, world.getLocalDifficulty(m.getBlockPos()), SpawnReason.STRUCTURE, null);
        } catch (RuntimeException e) {
            LivingWorld.LOG.warn("A {} would not be made ready: {}", Registries.ENTITY_TYPE.getId(m.getType()), e.toString());
        }
        m.setPersistent();
        m.addCommandTag(FLOOR);
        m.addCommandTag("lw_e" + epoch);
        m.addCommandTag("lw_d" + spec.depth);
        m.addCommandTag(RAW);
        double d = spec.depth;
        if (m instanceof VillainEntity) {   // (a villain has made itself what its floor asks: see VillainEntity.become)
            m.addCommandTag(WARDEN);
        } else if (warden) {
            m.addCommandTag(WARDEN);
            add(m, EntityAttributes.GENERIC_SCALE, 0.5, EntityAttributeModifier.Operation.ADD_VALUE);
            add(m, EntityAttributes.GENERIC_MAX_HEALTH, 2 + d * 0.06, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            add(m, EntityAttributes.GENERIC_ATTACK_DAMAGE, 4 + d * 0.2, EntityAttributeModifier.Operation.ADD_VALUE);
            add(m, EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.6, EntityAttributeModifier.Operation.ADD_VALUE);
        } else {
            add(m, EntityAttributes.GENERIC_MAX_HEALTH, d * 0.04, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            add(m, EntityAttributes.GENERIC_ATTACK_DAMAGE, d * 0.15, EntityAttributeModifier.Operation.ADD_VALUE);
        }
        m.setHealth(m.getMaxHealth());
        world.spawnEntity(m);
        return m;
    }

    /** How many times its kind's magicules and aura a creature of a depth has, beside Tensura. */
    public static double times(int depth, boolean warden) {
        return warden ? 4 + depth / 8.0 : 1 + depth / 12.0;
    }

    /** Beside Tensura a floor's creatures get their magicules and aura a moment after they appear (Tensura has given them none before that). */
    static void temper(ServerWorld world, Box box) {
        for (MobEntity m : world.getEntitiesByClass(MobEntity.class, box, e -> e.getCommandTags().contains(RAW) && e.age >= 6)) {
            m.removeCommandTag(RAW);
            int depth = 1;
            for (String tag : m.getCommandTags()) {
                if (tag.startsWith("lw_d")) {
                    depth = Integer.parseInt(tag.substring(4));
                }
            }
            if (Tensura.empower(m, times(depth, m.getCommandTags().contains(WARDEN)))) {
                m.setHealth(m.getMaxHealth());
            }
        }
    }

    // ---- loot ----

    private static final Object[][][] LOOT = {
            {{"low_potion", 2, Items.BREAD, 6}, {"magic_stone", 2, Items.AMETHYST_SHARD, 4}, {"low_quality_magic_crystal", 2, Items.LAPIS_LAZULI, 6}, {"low_magisteel_ingot", 2, Items.IRON_INGOT, 4}},
            {{"high_potion", 1, Items.GOLDEN_CARROT, 6}, {"low_magisteel_ingot", 4, Items.IRON_INGOT, 8}, {"medium_quality_magic_crystal", 1, Items.EMERALD, 3}, {"magic_stone", 4, Items.AMETHYST_SHARD, 8}},
            {{"high_potion", 2, Items.GOLDEN_APPLE, 1}, {"high_magisteel_ingot", 2, Items.GOLD_INGOT, 6}, {"medium_quality_magic_crystal", 2, Items.EMERALD, 6}, {"mithril_ingot", 1, Items.DIAMOND, 1}},
            {{"full_potion", 1, Items.GOLDEN_APPLE, 2}, {"mithril_ingot", 2, Items.DIAMOND, 3}, {"pure_magisteel_ingot", 1, Items.DIAMOND, 2}, {"medium_quality_magic_crystal", 4, Items.EMERALD, 10}},
            {{"full_potion", 2, Items.ENCHANTED_GOLDEN_APPLE, 1}, {"pure_magisteel_ingot", 2, Items.NETHERITE_SCRAP, 1}, {"adamantite_ingot", 1, Items.NETHERITE_SCRAP, 2}, {"revival_elixir", 1, Items.TOTEM_OF_UNDYING, 1}}};

    private static ItemStack pick(Random random, int tier) {
        Object[] o = LOOT[Math.max(0, Math.min(4, tier))][random.nextInt(4)];
        return Tensura.item((String) o[0], (Integer) o[1], new ItemStack((net.minecraft.item.Item) o[2], (Integer) o[3]));
    }

    /** Fills a chest: coins by the depth, and a few things of the depth's worth. A warden's chest is a tier better and fuller. */
    static void fill(ServerWorld world, BlockPos at, Random random, Spec spec, boolean warden) {
        world.setBlockState(at, Blocks.CHEST.getDefaultState(), 18);
        if (!(world.getBlockEntity(at) instanceof ChestBlockEntity chest)) {
            return;
        }
        int tier = (spec.depth - 1) / 20 + (warden ? 1 : 0), slot = 10;
        chest.setStack(slot++, Tensura.coins((40 + spec.depth * 12) * (warden ? 5 : 1)));
        for (int i = 0; i < (warden ? 4 : 1 + random.nextInt(2)); i++) {
            chest.setStack(slot++, pick(random, tier));
        }
        if (warden && spec.lane == 0 && spec.index >= FLOORS) {   // the hundredth floor
            chest.setStack(slot++, Tensura.item("hihiirokane_ingot", 4, new ItemStack(Items.NETHERITE_INGOT, 4)));
            chest.setStack(slot, Tensura.item("adamantite_ingot", 6, new ItemStack(Items.NETHER_STAR, 1)));
        }
    }

    // ---- building a floor ----

    /** What the last floor built was peopled with (for tests). */
    public static final List<MobEntity> SPAWNED = new ArrayList<>();
    public static int chests;

    /** Builds a floor outright, emptying it first of whoever was left from before. */
    public static void build(ServerWorld world, Data data, Spec spec) {
        FloorState fs = data.floors.computeIfAbsent(spec.key(), k -> new FloorState());
        for (Entity e : world.getEntitiesByClass(Entity.class, spec.box(), e -> !(e instanceof PlayerEntity))) {
            e.discard();
        }
        SPAWNED.clear();
        chests = 0;
        Random random = new Random(world.getSeed() * 31 + spec.key() * 1000003L + fs.epoch);
        BlockState[] stone = stone(spec.depth);
        BlockState air = Blocks.AIR.getDefaultState();
        int ox = spec.ox(), oz = spec.oz(), s = spec.size(), h = spec.height();
        BlockPos.Mutable at = new BlockPos.Mutable();
        for (int x = 0; x < s; x++) {
            for (int z = 0; z < s; z++) {
                boolean edge = x == 0 || z == 0 || x == s - 1 || z == s - 1;
                world.setBlockState(at.set(ox + x, Y - 1, oz + z), stone[1], 18);
                for (int y = 0; y < h; y++) {
                    world.setBlockState(at.set(ox + x, Y + y, oz + z), spec.boss && !edge ? air : stone[0], 18);
                }
                world.setBlockState(at.set(ox + x, Y + h, oz + z), spec.boss && x % 6 == 4 && z % 6 == 4 ? stone[2] : stone[0], 18);
            }
        }
        if (spec.boss) {
            hall(world, spec, fs, random, stone);
        } else {
            maze(world, spec, fs, random, stone);
        }
        fs.built = true;
        fs.cleared = false;
    }

    private static void hall(ServerWorld world, Spec spec, FloorState fs, Random random, BlockState[] stone) {
        int ox = spec.ox(), oz = spec.oz();
        BlockPos.Mutable at = new BlockPos.Mutable();
        for (int px : new int[]{8, 23}) {   // four pillars to fight round
            for (int pz : new int[]{8, 23}) {
                for (int y = 0; y < 9; y++) {
                    for (int d = 0; d < 4; d++) {
                        world.setBlockState(at.set(ox + px + d % 2, Y + y, oz + pz + d / 2), y == 3 ? stone[2] : stone[0], 18);
                    }
                }
            }
        }
        world.setBlockState(new BlockPos(ox + 16, Y, oz + 31), LivingWorld.LABYRINTH_RETURN.getDefaultState(), 18);
        world.setBlockState(new BlockPos(ox + 16, Y, oz + 1), LivingWorld.LABYRINTH_DESCENT.getDefaultState(), 18);
        // Who holds this hall is drawn afresh every time it is built: one villain, and three in the hundredth floor's.
        List<VillainEntity.Who> who = villains(world.getSeed(), spec, fs.epoch);
        for (int i = 0; i < who.size(); i++) {
            VillainEntity v = LivingWorld.VILLAIN.create(world);
            if (v != null) {
                v.become(who.get(i), spec.depth);
                stand(world, spec, fs.epoch, v, ox + 16.5 + (i == 0 ? 0 : i == 1 ? -6 : 6), oz + 12.5, true);
                v.setYaw(0);
                SPAWNED.add(v);
            }
        }
    }

    /** The villains of a hall: which of the twelve depends on the world, the floor and how many times the floor has been built. */
    public static List<VillainEntity.Who> villains(long seed, Spec spec, int epoch) {
        List<VillainEntity.Who> all = new ArrayList<>(List.of(VillainEntity.Who.values()));
        java.util.Collections.shuffle(all, new Random(seed * 31 + spec.key() * 1000003L + epoch * 7919L));
        return new ArrayList<>(all.subList(0, spec.lane == 0 && spec.index >= FLOORS ? 3 : 1));
    }

    private static void maze(ServerWorld world, Spec spec, FloorState fs, Random random, BlockState[] stone) {
        int g = spec.cells(), ox = spec.ox(), oz = spec.oz(), h = spec.height();
        // The plan: a winding way through every cell, with a few walls knocked out so that it has more than one way round.
        boolean[][] east = new boolean[g][g], south = new boolean[g][g], seen = new boolean[g][g];
        ArrayDeque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[]{0, 0});
        seen[0][0] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!stack.isEmpty()) {
            int[] c = stack.peek();
            List<int[]> ways = new ArrayList<>();
            for (int[] d : dirs) {
                int nx = c[0] + d[0], nz = c[1] + d[1];
                if (nx >= 0 && nz >= 0 && nx < g && nz < g && !seen[nx][nz]) {
                    ways.add(d);
                }
            }
            if (ways.isEmpty()) {
                stack.pop();
                continue;
            }
            int[] d = ways.get(random.nextInt(ways.size()));
            open(east, south, c[0], c[1], d);
            seen[c[0] + d[0]][c[1] + d[1]] = true;
            stack.push(new int[]{c[0] + d[0], c[1] + d[1]});
        }
        for (int i = 0; i < g; i++) {
            int x = random.nextInt(g - 1), z = random.nextInt(g - 1);
            if (random.nextBoolean()) {
                east[x][z] = true;
            } else {
                south[x][z] = true;
            }
        }
        // How far each cell is from the way in: the way on is in the farthest.
        int[][] far = new int[g][g];
        for (int[] row : far) {
            java.util.Arrays.fill(row, -1);
        }
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{0, 0});
        far[0][0] = 0;
        int[] exit = {0, 0};
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            if (far[c[0]][c[1]] > far[exit[0]][exit[1]]) {
                exit = c;
            }
            for (int[] d : dirs) {
                int nx = c[0] + d[0], nz = c[1] + d[1];
                if (nx >= 0 && nz >= 0 && nx < g && nz < g && far[nx][nz] < 0 && passable(east, south, c[0], c[1], d)) {
                    far[nx][nz] = far[c[0]][c[1]] + 1;
                    queue.add(new int[]{nx, nz});
                }
            }
        }
        BlockState air = Blocks.AIR.getDefaultState();
        BlockPos.Mutable at = new BlockPos.Mutable();
        for (int i = 0; i < g; i++) {
            for (int j = 0; j < g; j++) {
                int x0 = ox + 1 + i * 4, z0 = oz + 1 + j * 4;
                for (int y = 0; y < h; y++) {
                    for (int a = 0; a < 3; a++) {
                        for (int b = 0; b < 3; b++) {
                            world.setBlockState(at.set(x0 + a, Y + y, z0 + b), air, 18);
                        }
                        if (east[i][j]) {
                            world.setBlockState(at.set(x0 + 3, Y + y, z0 + a), air, 18);
                        }
                        if (south[i][j]) {
                            world.setBlockState(at.set(x0 + a, Y + y, z0 + 3), air, 18);
                        }
                    }
                }
                if ((i + j) % 2 == 0) {
                    world.setBlockState(at.set(x0 + 1, Y + h, z0 + 1), stone[2], 18);
                }
                boolean start = i == 0 && j == 0, end = i == exit[0] && j == exit[1];
                int doors = 0;
                for (int[] d : dirs) {
                    int nx = i + d[0], nz = j + d[1];
                    if (nx >= 0 && nz >= 0 && nx < g && nz < g && passable(east, south, i, j, d)) {
                        doors++;
                    }
                }
                if (start) {
                    world.setBlockState(new BlockPos(x0, Y, z0), LivingWorld.LABYRINTH_RETURN.getDefaultState(), 18);
                } else if (end) {
                    world.setBlockState(new BlockPos(x0 + 1, Y, z0 + 1), LivingWorld.LABYRINTH_DESCENT.getDefaultState(), 18);
                } else if (doors == 1 && random.nextInt(10) < 7) {
                    fill(world, new BlockPos(x0 + 1, Y, z0 + 1), random, spec, false);
                    chests++;
                } else if (far[i][j] >= 2 && random.nextInt(100) < 42) {
                    String[] folk = FOLK[band(spec.depth)];
                    int n = 1 + (random.nextInt(60) < spec.depth ? 1 : 0) + (spec.depth > 60 && random.nextInt(10) < 3 ? 1 : 0);
                    for (int k = 0; k < n; k++) {
                        int which = random.nextInt(3);
                        MobEntity m = creature(world, folk[which * 2], folk[which * 2 + 1]);
                        if (m != null) {
                            SPAWNED.add(stand(world, spec, fs.epoch, m, x0 + 0.8 + random.nextDouble() * 1.4, z0 + 0.8 + random.nextDouble() * 1.4, false));
                        }
                    }
                }
            }
        }
    }

    private static void open(boolean[][] east, boolean[][] south, int x, int z, int[] d) {
        if (d[0] == 1) {
            east[x][z] = true;
        } else if (d[0] == -1) {
            east[x - 1][z] = true;
        } else if (d[1] == 1) {
            south[x][z] = true;
        } else {
            south[x][z - 1] = true;
        }
    }

    private static boolean passable(boolean[][] east, boolean[][] south, int x, int z, int[] d) {
        return d[0] == 1 ? east[x][z] : d[0] == -1 ? east[x - 1][z] : d[1] == 1 ? south[x][z] : south[x][z - 1];
    }

    // ---- coming, going on, and leaving ----

    public static Run run(Data data, ServerPlayerEntity player) {
        return data.runs.computeIfAbsent(player.getUuid(), id -> new Run());
    }

    /** Whether a player may start at a floor of the Labyrinth: the first, or the one after a warden's hall they have seen cleared. */
    public static boolean mayStart(Run run, int index) {
        return index == 1 || index >= 1 && index <= FLOORS && index % 10 == 1 && run.checkpoint >= index - 1;
    }

    /** Puts a player on a floor, building it if it is new or has stood empty long enough to be made afresh. */
    public static boolean enter(ServerPlayerEntity player, Spec spec) {
        MinecraftServer server = player.getServer();
        ServerWorld world = world(server);
        if (world == null) {
            player.sendMessage(Text.literal("The Labyrinth is not in this world (its dimension did not load).").formatted(Formatting.RED), false);
            return false;
        }
        WorldState state = WorldState.of(server);
        Data data = state.labyrinth;
        Run run = run(data, player);
        if (!inside(player)) {
            run.back = player.getBlockPos().asLong();
            run.backWorld = player.getWorld().getRegistryKey().getValue().toString();
        }
        FloorState fs = data.floors.computeIfAbsent(spec.key(), k -> new FloorState());
        boolean empty = world.getEntitiesByClass(ServerPlayerEntity.class, spec.box(), p -> p != player).isEmpty();
        int reset = LivingWorld.settings().labyrinthResetDays;
        if (!fs.built || empty && reset > 0 && state.day - fs.lastVisit >= reset) {
            if (fs.built) {
                fs.epoch++;
            }
            build(world, data, spec);
        }
        fs.lastVisit = state.day;
        run.inside = true;
        BlockPos at = spec.arrival();
        player.teleport(world, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, spec.boss ? 180f : -45f, 0f);
        player.setFireTicks(0);
        if (spec.lane == 0) {
            if (spec.index > run.deepest) {
                run.deepest = spec.index;
            }
            if (spec.index > data.record) {
                data.record = spec.index;
                if (spec.index % 5 == 0) {
                    state.tell(server, player.getName().getString() + " has gone deeper into the Labyrinth than anyone before: floor " + spec.index + ".");
                }
            }
        }
        player.sendMessage(Text.literal(spec.lane == 0 ? "Floor " + spec.index + " of the Labyrinth" + (spec.boss ? ": a warden's hall." : ".")
                : spec.boss ? "The vault's last hall. Its keeper is here." : "The vault, level " + spec.index + " of 3.").formatted(spec.boss ? Formatting.RED : Formatting.AQUA), true);
        sound(world, at, "labyrinth_descend");
        state.markDirty();
        return true;
    }

    /** Puts a player back where they came in. */
    public static void leave(ServerPlayerEntity player, String why) {
        MinecraftServer server = player.getServer();
        WorldState state = WorldState.of(server);
        Run run = run(state.labyrinth, player);
        ServerWorld to = null;
        Identifier id = Identifier.tryParse(run.backWorld);
        if (id != null) {
            to = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, id));
        }
        BlockPos at = BlockPos.fromLong(run.back);
        if (to == null || to.getRegistryKey() == WORLD) {
            // Nothing remembered (a lost save, or they logged in down here): the world's start, on its surface.
            to = server.getOverworld();
            at = to.getSpawnPos();
            to.getChunk(at);
            at = new BlockPos(at.getX(), to.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()), at.getZ());
        }
        run.inside = false;
        player.teleport(to, at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, player.getYaw(), 0f);
        player.setFireTicks(0);
        player.fallDistance = 0;
        if (!why.isEmpty()) {
            player.sendMessage(Text.literal(why).formatted(Formatting.GOLD), false);
        }
        sound(to, at, "labyrinth_return");
        state.markDirty();
    }

    /** Whether any warden of a floor still lives. */
    public static boolean guarded(ServerWorld world, Spec spec) {
        return !world.getEntitiesByClass(MobEntity.class, spec.box(), m -> m.isAlive() && m.getCommandTags().contains(WARDEN)).isEmpty();
    }

    /** A player uses a floor's way on. */
    public static void descend(ServerPlayerEntity player, BlockPos block) {
        WorldState state = WorldState.of(player.getServer());
        Data data = state.labyrinth;
        Spec spec = inside(player) ? at(data, block) : null;
        if (spec == null) {
            return;
        }
        if (spec.boss && guarded(player.getServerWorld(), spec)) {
            player.sendMessage(Text.literal("The way is sealed while the hall's master lives.").formatted(Formatting.RED), true);
            return;
        }
        if (spec.last) {
            leave(player, spec.lane == 0 ? "You have walked all hundred floors of the Labyrinth. There is nothing deeper." : "The vault is cleared. You climb back into the daylight.");
        } else {
            enter(player, spec.lane == 0 ? floor(spec.index + 1) : dungeon(doorOf(data, spec.lane), spec.index + 1));
        }
    }

    private static Door doorOf(Data data, int lane) {
        for (Door d : data.doors.values()) {
            if (d.lane == lane) {
                return d;
            }
        }
        Door d = new Door();
        d.lane = lane;
        d.level = 10;
        return d;
    }

    private static MutableText button(String label, String command, String hint) {
        return Text.literal("[" + label + "] ").setStyle(Style.EMPTY.withColor(Formatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal(hint))));
    }

    /** A player touches a Labyrinth Gate in the Overworld: where they may start from. */
    public static void gate(ServerPlayerEntity player) {
        Data data = WorldState.of(player.getServer()).labyrinth;
        Run run = run(data, player);
        player.sendMessage(Text.literal("— The Labyrinth — ").formatted(Formatting.AQUA, Formatting.BOLD)
                .append(Text.literal(run.deepest == 0 ? "A hundred floors lie below. Nobody you know has seen the last."
                        : "Your deepest floor: " + run.deepest + ". The deepest anyone has gone: " + data.record + ".").setStyle(Style.EMPTY.withColor(Formatting.GRAY).withBold(false))), false);
        MutableText line = Text.literal("  Go down to: ").formatted(Formatting.YELLOW);
        for (int f = 1; f <= FLOORS; f += 10) {
            if (mayStart(run, f)) {
                line.append(button("Floor " + f, "/labyrinth enter " + f, f == 1 ? "Start from the top" : "Start below the warden's hall you have seen cleared"));
            }
        }
        player.sendMessage(line, false);
        player.sendMessage(Text.literal("  Every tenth floor has a warden. See one fall and you may start below it next time. The golden stone where you arrive on a floor takes you out."
                + (LivingWorld.settings().labyrinthSparesLives ? " Die down there and the Labyrinth throws you out alive." : "")).formatted(Formatting.GRAY), false);
    }

    private static final String[] VAULT = {"Ashen", "Drowned", "Silent", "Broken", "Hollow", "Gilded", "Thorned", "Forgotten", "Weeping", "Sunless"};

    /** A player touches a dungeon door in the Overworld: down they go. The door is given a lane of its own the first time. */
    public static void door(ServerPlayerEntity player, BlockPos pos) {
        WorldState state = WorldState.of(player.getServer());
        Data data = state.labyrinth;
        Door door = data.doors.get(pos.asLong());
        if (door == null) {
            door = new Door();
            door.lane = data.nextLane++;
            long h = pos.asLong() * 0x9E3779B97F4A7C15L;
            door.level = 4 + (int) Math.floorMod(h >>> 20, 9) * 6;   // 4 to 52: how deep in the Labyrinth its floors would lie
            door.name = "The " + VAULT[(int) Math.floorMod(h >>> 40, VAULT.length)] + " Vault";
            data.doors.put(pos.asLong(), door);
        }
        player.sendMessage(Text.literal(door.name + ": three levels, as hard as floor " + (door.level + 2) + " of the Labyrinth.").formatted(Formatting.AQUA), false);
        enter(player, dungeon(door, 1));
    }

    // ---- the turning of the seconds, and deaths ----

    private static int clock;

    public static void tick(MinecraftServer server) {
        if (++clock % 20 != 0) {
            return;
        }
        ServerWorld world = world(server);
        if (world == null || world.getPlayers().isEmpty()) {
            return;
        }
        WorldState state = WorldState.of(server);
        for (ServerPlayerEntity p : world.getPlayers()) {
            Spec spec = at(state.labyrinth, p.getBlockPos());
            if (spec != null) {
                FloorState fs = state.labyrinth.floors.get(spec.key());
                if (fs != null) {
                    fs.lastVisit = state.day;
                }
                temper(world, spec.box());
            }
        }
    }

    /** A creature from a floor that has since been built afresh is not let back in. */
    public static void loaded(Entity entity, ServerWorld world) {
        if (world.getRegistryKey() != WORLD || !entity.getCommandTags().contains(FLOOR)) {
            return;
        }
        Data data = WorldState.of(world.getServer()).labyrinth;
        Spec spec = at(data, entity.getBlockPos());
        FloorState fs = spec == null ? null : data.floors.get(spec.key());
        if (fs == null || !entity.getCommandTags().contains("lw_e" + fs.epoch)) {
            entity.discard();
        }
    }

    /** A warden has died. If it was the floor's last, the way on opens and those who were there are paid. */
    public static void onDeath(LivingEntity dead, DamageSource source) {
        if (!(dead.getWorld() instanceof ServerWorld world) || world.getRegistryKey() != WORLD || !dead.getCommandTags().contains(WARDEN)) {
            return;
        }
        WorldState state = WorldState.of(world.getServer());
        Data data = state.labyrinth;
        Spec spec = at(data, dead.getBlockPos());
        if (spec == null || !world.getEntitiesByClass(MobEntity.class, spec.box(), m -> m != dead && m.isAlive() && m.getCommandTags().contains(WARDEN)).isEmpty()) {
            return;
        }
        FloorState fs = data.floors.computeIfAbsent(spec.key(), k -> new FloorState());
        fs.cleared = true;
        fill(world, new BlockPos(spec.ox() + 16, Y, spec.oz() + 16), new Random(world.getSeed() ^ spec.key() ^ fs.epoch), spec, true);
        sound(world, new BlockPos(spec.ox() + 16, Y, spec.oz() + 16), "labyrinth_cleared");
        List<ServerPlayerEntity> there = world.getEntitiesByClass(ServerPlayerEntity.class, spec.box(), p -> p.isAlive() && !p.isSpectator());
        StringBuilder names = new StringBuilder();
        boolean first = false;
        for (ServerPlayerEntity p : there) {
            Run run = run(data, p);
            names.append(names.length() == 0 ? "" : ", ").append(p.getName().getString());
            if (spec.lane == 0 && run.checkpoint < spec.index) {
                run.checkpoint = spec.index;
                first = true;
                p.sendMessage(Text.literal("✦ " + dead.getName().getString() + " is dead. You may start from floor " + Math.min(FLOORS, spec.index + 1) + " at any Labyrinth Gate from now on.").formatted(Formatting.GREEN, Formatting.BOLD), false);
            } else {
                p.sendMessage(Text.literal("✦ " + dead.getName().getString() + " is dead. The hoard is in the middle of the hall, and the way on is open.").formatted(Formatting.GREEN), false);
            }
            Guild.Member m = state.members.get(p.getUuid());
            if (m != null && m.joined) {
                int points = spec.lane == 0 ? 4 + spec.index / 5 : 3 + spec.depth / 12;
                m.points += points;
                p.sendMessage(Text.literal("  The guild hears of it: " + points + " guild points.").formatted(Formatting.GREEN), false);
            }
            state.esteem(p, Faction.BRIGHTMOOR, 2, "a warden slain");
        }
        if (first && names.length() > 0) {
            state.tell(world.getServer(), names + (there.size() > 1 ? " have" : " has") + " slain " + dead.getName().getString() + ", who held the " + HALLS[band(spec.depth)] + " Floor of the Labyrinth.");
        }
        state.markDirty();
    }

    /** A player would die in the labyrinth: instead they are thrown out alive, where they came in. */
    public static boolean allowDeath(LivingEntity entity) {
        if (!(entity instanceof ServerPlayerEntity player) || !inside(player) || !LivingWorld.settings().labyrinthSparesLives) {
            return true;
        }
        player.setHealth(Math.max(2f, player.getMaxHealth() / 4));
        player.extinguish();
        for (VillainEntity v : player.getWorld().getEntitiesByClass(VillainEntity.class, player.getBoundingBox().expand(40), v -> v.isAlive() && !v.phantom())) {
            v.say("win");   // whoever beat them has the last word
            break;
        }
        leave(player, "You fall, and wake outside. The Labyrinth keeps nothing of yours but your pride.");
        return false;
    }

    public static void status(ServerPlayerEntity player) {
        Data data = WorldState.of(player.getServer()).labyrinth;
        Run run = run(data, player);
        player.sendMessage(Text.literal("The Labyrinth: your deepest floor " + run.deepest + ", wardens' halls cleared up to floor " + run.checkpoint + ". The deepest anyone has gone: " + data.record + ". "
                + data.doors.size() + " vault" + (data.doors.size() == 1 ? "" : "s") + " opened in the Overworld.").formatted(Formatting.AQUA), false);
    }

    private static void sound(ServerWorld world, BlockPos at, String name) {
        net.minecraft.sound.SoundEvent s = Sounds.effect(name);
        if (s != null) {
            world.playSound(null, at, s, net.minecraft.sound.SoundCategory.BLOCKS, 1f, 1f);
        }
    }

    // ---- kept with the world ----

    static NbtCompound write(WorldState state) {
        Data data = state.labyrinth;
        NbtCompound all = new NbtCompound();
        NbtCompound runs = new NbtCompound();
        data.runs.forEach((id, r) -> {
            NbtCompound n = new NbtCompound();
            n.putInt("deepest", r.deepest);
            n.putInt("checkpoint", r.checkpoint);
            n.putLong("back", r.back);
            n.putString("backWorld", r.backWorld);
            n.putBoolean("inside", r.inside);
            runs.put(id.toString(), n);
        });
        all.put("runs", runs);
        NbtList floors = new NbtList();
        data.floors.forEach((key, f) -> {
            NbtCompound n = new NbtCompound();
            n.putLong("key", key);
            n.putInt("epoch", f.epoch);
            n.putLong("lastVisit", f.lastVisit);
            n.putBoolean("built", f.built);
            n.putBoolean("cleared", f.cleared);
            floors.add(n);
        });
        all.put("floors", floors);
        NbtList doors = new NbtList();
        data.doors.forEach((at, d) -> {
            NbtCompound n = new NbtCompound();
            n.putLong("at", at);
            n.putInt("lane", d.lane);
            n.putInt("level", d.level);
            n.putString("name", d.name);
            doors.add(n);
        });
        all.put("doors", doors);
        all.putInt("nextLane", data.nextLane);
        all.putInt("record", data.record);
        return all;
    }

    static void read(WorldState state, NbtCompound all) {
        Data data = state.labyrinth;
        NbtCompound runs = all.getCompound("runs");
        for (String key : runs.getKeys()) {
            try {
                NbtCompound n = runs.getCompound(key);
                Run r = new Run();
                r.deepest = n.getInt("deepest");
                r.checkpoint = n.getInt("checkpoint");
                r.back = n.getLong("back");
                r.backWorld = n.getString("backWorld");
                r.inside = n.getBoolean("inside");
                data.runs.put(UUID.fromString(key), r);
            } catch (IllegalArgumentException ignored) {
                // not a player's entry
            }
        }
        NbtList floors = all.getList("floors", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < floors.size(); i++) {
            NbtCompound n = floors.getCompound(i);
            FloorState f = new FloorState();
            f.epoch = n.getInt("epoch");
            f.lastVisit = n.getLong("lastVisit");
            f.built = n.getBoolean("built");
            f.cleared = n.getBoolean("cleared");
            data.floors.put(n.getLong("key"), f);
        }
        NbtList doors = all.getList("doors", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < doors.size(); i++) {
            NbtCompound n = doors.getCompound(i);
            Door d = new Door();
            d.lane = n.getInt("lane");
            d.level = n.getInt("level");
            d.name = n.getString("name");
            data.doors.put(n.getLong("at"), d);
        }
        data.nextLane = Math.max(1, all.getInt("nextLane"));
        data.record = all.getInt("record");
    }
}
