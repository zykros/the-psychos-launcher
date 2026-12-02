package zavi.psychonether;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.NetherBiomes;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.util.MultiNoiseUtil;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.VerticalBlockSample;
import net.minecraft.world.gen.feature.DefaultFeatureConfig;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.util.FeatureContext;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureType;

import java.util.Optional;

/**
 * The land itself: three Nether biomes, the things that grow in them
 * (aura crystals, spires, the ribs of fallen giants), and two buildings
 * made block by block in code: the Demon Tower and the Abyssal Sanctum.
 * Which biome gets what is in the data files tools/make_assets.py writes.
 */
public final class Worldgen {
    public static final RegistryKey<Biome> ABYSSAL_WASTES = RegistryKey.of(RegistryKeys.BIOME, PsychoNether.id("abyssal_wastes"));
    public static final RegistryKey<Biome> AURA_HOLLOWS = RegistryKey.of(RegistryKeys.BIOME, PsychoNether.id("aura_hollows"));
    public static final RegistryKey<Biome> FALLEN_BONEYARD = RegistryKey.of(RegistryKeys.BIOME, PsychoNether.id("fallen_boneyard"));

    public static StructureType<Coded> STRUCTURE;
    public static StructurePieceType TOWER, SANCTUM, CAPITAL, ROOST, WAYSTATION, CASTLE;

    private Worldgen() {}

    public static void register() {
        Registry.register(Registries.FEATURE, PsychoNether.id("aura_crystals"), new Crystals());
        Registry.register(Registries.FEATURE, PsychoNether.id("abyss_spire"), new Spire());
        Registry.register(Registries.FEATURE, PsychoNether.id("bone_ribs"), new Ribs());
        STRUCTURE = Registry.register(Registries.STRUCTURE_TYPE, PsychoNether.id("coded"), () -> Coded.CODEC);
        TOWER = Registry.register(Registries.STRUCTURE_PIECE, PsychoNether.id("tower"), (StructurePieceType.Simple) Tower::new);
        SANCTUM = Registry.register(Registries.STRUCTURE_PIECE, PsychoNether.id("sanctum"), (StructurePieceType.Simple) Sanctum::new);
        CAPITAL = Registry.register(Registries.STRUCTURE_PIECE, PsychoNether.id("capital"), (StructurePieceType.Simple) Capital::new);
        ROOST = Registry.register(Registries.STRUCTURE_PIECE, PsychoNether.id("roost"), (StructurePieceType.Simple) Roost::new);
        WAYSTATION = Registry.register(Registries.STRUCTURE_PIECE, PsychoNether.id("waystation"), (StructurePieceType.Simple) Waystation::new);
        CASTLE = Registry.register(Registries.STRUCTURE_PIECE, PsychoNether.id("castle"), (StructurePieceType.Simple) Castle::new);
        Registry.register(Registries.FEATURE, PsychoNether.id("floating_island"), new Island());
        Registry.register(Registries.FEATURE, PsychoNether.id("lava_fall"), new LavaFall());
        Registry.register(Registries.FEATURE, PsychoNether.id("ground_cover"), new Cover());

        // Where the three biomes sit among the Nether's own (temperature, humidity; the rest are 0).
        NetherBiomes.addNetherBiome(ABYSSAL_WASTES, MultiNoiseUtil.createNoiseHypercube(0.45f, 0.45f, 0f, 0f, 0f, 0f, 0f));
        NetherBiomes.addNetherBiome(AURA_HOLLOWS, MultiNoiseUtil.createNoiseHypercube(-0.45f, 0.45f, 0f, 0f, 0f, 0f, 0f));
        NetherBiomes.addNetherBiome(FALLEN_BONEYARD, MultiNoiseUtil.createNoiseHypercube(0.45f, -0.45f, 0f, 0f, 0f, 0f, 0f));

        // A few demons, and the odd aura crystal, in every other Nether biome too.
        var elsewhere = BiomeSelectors.foundInTheNether().and(c -> !c.getBiomeKey().getValue().getNamespace().equals(PsychoNether.ID));
        BiomeModifications.addSpawn(elsewhere, SpawnGroup.MONSTER, PsychoNether.type(Rank.IMP), 8, 2, 3);
        BiomeModifications.addSpawn(elsewhere, SpawnGroup.MONSTER, PsychoNether.type(Rank.LESSER), 6, 1, 2);
        BiomeModifications.addSpawn(elsewhere, SpawnGroup.MONSTER, PsychoNether.type(Rank.SHADE), 3, 1, 1);
        BiomeModifications.addSpawn(elsewhere, SpawnGroup.MONSTER, PsychoNether.type(Rank.GREATER), 1, 1, 1);
        BiomeModifications.addFeature(elsewhere, GenerationStep.Feature.UNDERGROUND_DECORATION,
                RegistryKey.of(RegistryKeys.PLACED_FEATURE, PsychoNether.id("aura_crystals_rare")));
        // Floating islands hang in the open caverns of every Nether biome.
        BiomeModifications.addFeature(elsewhere, GenerationStep.Feature.UNDERGROUND_DECORATION,
                RegistryKey.of(RegistryKeys.PLACED_FEATURE, PsychoNether.id("floating_islands")));
        // Demonite ore runs through the rock of the whole Nether.
        BiomeModifications.addFeature(BiomeSelectors.foundInTheNether(), GenerationStep.Feature.UNDERGROUND_ORES,
                RegistryKey.of(RegistryKeys.PLACED_FEATURE, PsychoNether.id("ore_demonite")));
    }

    // ---- small helpers ----

    static int hash(int x, int y, int z) {
        int h = x * 73428767 ^ y * 912931 ^ z * 43859273;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        return (h ^ (h >>> 15)) & 0x7fffffff;
    }

    /** The dark brickwork both buildings are made of, a little different block to block. */
    static BlockState brick(int x, int y, int z) {
        int r = hash(x, y, z) % 100;
        if (r >= 40) {
            return PsychoNether.ABYSS_BRICKS.getDefaultState();
        }
        return r < 3 ? Blocks.CRYING_OBSIDIAN.getDefaultState() : r < 5 ? Blocks.GILDED_BLACKSTONE.getDefaultState()
                : r < 18 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.getDefaultState() : r < 24 ? Blocks.POLISHED_BLACKSTONE.getDefaultState()
                : Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState();
    }

    static boolean solid(StructureWorldAccess world, BlockPos pos) {
        BlockState s = world.getBlockState(pos);
        return !s.isAir() && s.getFluidState().isEmpty() && s.isOpaque();
    }

    /** The floor under a spot in the open: the first air block with ground under it, looking down a little way; null if none. */
    static BlockPos floorBelow(StructureWorldAccess world, BlockPos from, int reach) {
        if (!world.getBlockState(from).isAir()) {
            return null;
        }
        BlockPos.Mutable at = from.mutableCopy();
        for (int i = 0; i < reach && at.getY() > world.getBottomY() + 2; i++) {
            at.move(Direction.DOWN);
            if (solid(world, at)) {
                return at.up();
            }
            if (!world.getBlockState(at).isAir()) {
                return null; // lava
            }
        }
        return null;
    }

    // ---- things that grow ----

    /** A cluster of aura crystals: one tall shard and a few small ones, on ground stained with crying obsidian. */
    public static class Crystals extends Feature<DefaultFeatureConfig> {
        public Crystals() {
            super(DefaultFeatureConfig.CODEC);
        }

        @Override
        public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
            StructureWorldAccess world = ctx.getWorld();
            Random random = ctx.getRandom();
            // Mostly violet aura crystal; one cluster in four is cyan spirit crystal.
            BlockState crystal = (random.nextInt(4) == 0 ? PsychoNether.SPIRIT_CRYSTAL : PsychoNether.AURA_CRYSTAL).getDefaultState();
            // One time in three it hangs from the ceiling instead: a chain, then a shard pointing down.
            if (random.nextInt(3) == 0 && world.getBlockState(ctx.getOrigin()).isAir()) {
                BlockPos.Mutable up = ctx.getOrigin().mutableCopy();
                for (int i = 0; i < 16 && world.getBlockState(up).isAir(); i++) {
                    up.move(Direction.UP);
                }
                if (solid(world, up)) {
                    int chain = random.nextInt(4), shard = 2 + random.nextInt(4);
                    for (int i = 1; i <= chain + shard; i++) {
                        BlockPos p = up.down(i);
                        if (!world.getBlockState(p).isAir()) {
                            break;
                        }
                        world.setBlockState(p, i <= chain ? Blocks.CHAIN.getDefaultState() : crystal, 2);
                    }
                    return true;
                }
            }
            BlockPos floor = floorBelow(world, ctx.getOrigin(), 14);
            if (floor == null) {
                return false;
            }
            for (int n = 0, shards = 3 + random.nextInt(4); n < shards; n++) {
                BlockPos base = n == 0 ? floor : floorBelow(world, floor.add(random.nextInt(7) - 3, 3, random.nextInt(7) - 3), 7);
                if (base == null) {
                    continue;
                }
                int tall = n == 0 ? 3 + random.nextInt(5) : 1 + random.nextInt(3);
                world.setBlockState(base.down(), Blocks.CRYING_OBSIDIAN.getDefaultState(), 2);
                for (int y = 0; y < tall; y++) {
                    world.setBlockState(base.up(y), crystal, 2);
                    if (n == 0 && y < tall / 2) {
                        for (Direction d : Direction.Type.HORIZONTAL) {
                            if (random.nextInt(3) != 0 && world.getBlockState(base.up(y).offset(d)).isAir()) {
                                world.setBlockState(base.up(y).offset(d), crystal, 2);
                            }
                        }
                    }
                }
            }
            return true;
        }
    }

    /** A black spire rising from the floor, burning at the tip. */
    public static class Spire extends Feature<DefaultFeatureConfig> {
        public Spire() {
            super(DefaultFeatureConfig.CODEC);
        }

        @Override
        public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
            StructureWorldAccess world = ctx.getWorld();
            Random random = ctx.getRandom();
            BlockPos floor = floorBelow(world, ctx.getOrigin(), 14);
            if (floor == null) {
                return false;
            }
            int tall = 8 + random.nextInt(14);
            double wide = 1.6 + random.nextDouble() * 1.6;
            for (int y = -2; y < tall; y++) {
                double r = wide * (1 - (double) Math.max(0, y) / tall) + 0.3;
                int reach = (int) Math.ceil(r);
                for (int dx = -reach; dx <= reach; dx++) {
                    for (int dz = -reach; dz <= reach; dz++) {
                        if (dx * dx + dz * dz > r * r) {
                            continue;
                        }
                        BlockPos p = floor.add(dx, y, dz);
                        if (y >= 0 && !world.getBlockState(p).isAir()) {
                            continue;
                        }
                        int h = hash(p.getX(), p.getY(), p.getZ()) % 10;
                        world.setBlockState(p, (h < 5 ? Blocks.BLACKSTONE : h < 8 ? Blocks.BASALT : h < 9 ? Blocks.OBSIDIAN : Blocks.CRYING_OBSIDIAN).getDefaultState(), 2);
                    }
                }
            }
            BlockPos tip = floor.up(tall);
            if (world.getBlockState(tip).isAir() && world.getBlockState(tip.up()).isAir()) {
                world.setBlockState(tip, Blocks.SOUL_SOIL.getDefaultState(), 2);
                world.setBlockState(tip.up(), Blocks.SOUL_FIRE.getDefaultState(), 2);
            }
            return true;
        }
    }

    /** The rib cage of something enormous that died here: a row of bone arches. */
    public static class Ribs extends Feature<DefaultFeatureConfig> {
        public Ribs() {
            super(DefaultFeatureConfig.CODEC);
        }

        @Override
        public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
            StructureWorldAccess world = ctx.getWorld();
            Random random = ctx.getRandom();
            BlockPos floor = floorBelow(world, ctx.getOrigin(), 14);
            if (floor == null) {
                return false;
            }
            boolean alongX = random.nextBoolean();
            int ribs = 3 + random.nextInt(4), half = 3 + random.nextInt(2), tall = 4 + random.nextInt(3);
            BlockState bone = Blocks.BONE_BLOCK.getDefaultState();
            for (int n = 0; n < ribs; n++) {
                int along = (n - ribs / 2) * 3;
                for (int side = -half; side <= half; side++) {
                    // An arch: highest in the middle, down to the ground at both ends.
                    int top = (int) Math.round(tall * Math.sqrt(Math.max(0, 1 - (double) (side * side) / ((half + 0.5) * (half + 0.5)))));
                    int low = Math.abs(side) == half ? -2 : Math.max(0, top - 1);
                    if (n % 2 == 1 && Math.abs(side) <= 1) {
                        continue; // every other rib is broken at the top
                    }
                    for (int y = low; y <= top; y++) {
                        BlockPos p = alongX ? floor.add(along, y, side) : floor.add(side, y, along);
                        if (y < 0 || world.getBlockState(p).isAir()) {
                            world.setBlockState(p, bone, 2);
                        }
                    }
                }
            }
            for (int along = -(ribs / 2) * 3 - 1; along <= (ribs - 1 - ribs / 2) * 3 + 1; along++) {   // the spine, lying on the ground
                BlockPos p = alongX ? floor.add(along, 0, 0) : floor.add(0, 0, along);
                if (world.getBlockState(p).isAir() && solid(world, p.down())) {
                    world.setBlockState(p, bone, 2);
                }
            }
            return true;
        }
    }

    // ---- buildings ----

    /** A building made in code. Which one ("tower" or "sanctum") is in its data file. */
    public static class Coded extends Structure {
        public static final MapCodec<Coded> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(configCodecBuilder(i),
                Codec.STRING.fieldOf("kind").forGetter(s -> s.kind)).apply(i, Coded::new));
        private final String kind;

        public Coded(Config config, String kind) {
            super(config);
            this.kind = kind;
        }

        @Override
        protected Optional<StructurePosition> getStructurePosition(Context ctx) {
            ChunkPos chunk = ctx.chunkPos();
            int x = chunk.getCenterX(), z = chunk.getCenterZ();
            VerticalBlockSample column = ctx.chunkGenerator().getColumnSample(x, z, ctx.world(), ctx.noiseConfig());
            // Every open floor in this column, from just over the lava sea to near the roof of the world, however
            // tall the world is (a mod that makes the Nether taller, such as Amplified Nether, simply gives more of them).
            int bottom = ctx.chunkGenerator().getMinimumY(), top = bottom + ctx.chunkGenerator().getWorldHeight() - 20;
            java.util.List<int[]> floors = new java.util.ArrayList<>();   // {height, clear air above it}
            for (int y = bottom + 34; y < top; y++) {
                if (!column.getState(y).isAir() || column.getState(y - 1).isAir() || !column.getState(y - 1).getFluidState().isEmpty()) {
                    continue;
                }
                int room = 1;
                while (room < 80 && y + room < top + 16 && column.getState(y + room).isAir()) {
                    room++;
                }
                if (room >= 8) {
                    floors.add(new int[]{y, room});
                }
                y += room;
            }
            if (floors.isEmpty()) {
                return Optional.empty();
            }
            // Towers, roosts and the capital want the most open air there is; a sanctum or a waystation may be on any floor.
            int[] chosen = floors.get(ctx.random().nextInt(floors.size()));
            if (!"sanctum".equals(kind) && !"waystation".equals(kind)) {
                for (int[] f : floors) {
                    if (f[1] > chosen[1]) {
                        chosen = f;
                    }
                }
            }
            int castle = Castle.colourOf(kind), room = chosen[1];
            // A castle is tall, and hollows out the room it needs: keep its roof under the roof of the world.
            int floor = castle < 0 ? chosen[0] : Math.max(bottom + 34, Math.min(chosen[0], bottom + ctx.chunkGenerator().getWorldHeight() - Castle.TOP - 6));
            if (castle >= 0) {
                return Optional.of(new StructurePosition(new BlockPos(x, floor, z), collector -> collector.addPiece(new Castle(x, floor, z, castle))));
            }
            return Optional.of(new StructurePosition(new BlockPos(x, floor, z), collector -> collector.addPiece(switch (kind) {
                case "sanctum" -> new Sanctum(x, floor, z);
                case "capital" -> new Capital(x, floor, z);
                case "roost" -> new Roost(x, floor, z, Roost.tallFor(room));
                case "waystation" -> new Waystation(x, floor, z);
                default -> new Tower(x, floor, z, Tower.floorsFor(room));
            })));
        }

        @Override
        public StructureType<?> getType() {
            return STRUCTURE;
        }
    }

    /** Shared by the two buildings: where it stands, and tools for placing things. */
    abstract static class Built extends StructurePiece {
        final int cx, cy, cz;

        Built(StructurePieceType type, int cx, int cy, int cz, BlockBox box) {
            super(type, 0, box);
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
        }

        Built(StructurePieceType type, NbtCompound nbt) {
            super(type, nbt);
            cx = nbt.getInt("cx");
            cy = nbt.getInt("cy");
            cz = nbt.getInt("cz");
        }

        @Override
        protected void writeNbt(StructureContext context, NbtCompound nbt) {
            nbt.putInt("cx", cx);
            nbt.putInt("cy", cy);
            nbt.putInt("cz", cz);
        }

        static void set(StructureWorldAccess world, BlockBox box, int x, int y, int z, BlockState state) {
            BlockPos p = new BlockPos(x, y, z);
            if (box.contains(p)) {
                world.setBlockState(p, state, 2);
            }
        }

        static void spawner(StructureWorldAccess world, BlockBox box, Random random, int x, int y, int z, Rank rank) {
            BlockPos p = new BlockPos(x, y, z);
            if (box.contains(p)) {
                world.setBlockState(p.down(), Blocks.CHISELED_POLISHED_BLACKSTONE.getDefaultState(), 2);
                world.setBlockState(p, Blocks.SPAWNER.getDefaultState(), 2);
                if (world.getBlockEntity(p) instanceof MobSpawnerBlockEntity s) {
                    s.setEntityType(PsychoNether.type(rank), random);
                }
            }
        }

        static void chest(StructureWorldAccess world, BlockBox box, Random random, int x, int y, int z, String table) {
            BlockPos p = new BlockPos(x, y, z);
            if (box.contains(p)) {
                world.setBlockState(p, Blocks.CHEST.getDefaultState(), 2);
                if (world.getBlockEntity(p) instanceof ChestBlockEntity c) {
                    c.setLootTable(RegistryKey.of(RegistryKeys.LOOT_TABLE, PsychoNether.id(table)), random.nextLong());
                }
            }
        }

        static void demon(StructureWorldAccess world, BlockBox box, int x, int y, int z, Rank rank) {
            BlockPos p = new BlockPos(x, y, z);
            if (!box.contains(p)) {
                return;
            }
            DemonEntity d = PsychoNether.type(rank).create(world.toServerWorld());
            if (d != null) {
                d.refreshPositionAndAngles(x + 0.5, y, z + 0.5, 0, 0);
                d.initialize(world, world.getLocalDifficulty(p), SpawnReason.STRUCTURE, null);
                d.setPersistent();
                world.spawnEntityAndPassengers(d);
            }
        }

        static void lantern(StructureWorldAccess world, BlockBox box, int x, int y, int z) {
            set(world, box, x, y, z, Blocks.SOUL_LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
        }

        static void pillar(StructureWorldAccess world, BlockBox box, int x, int y, int z, int tall) {
            for (int i = 0; i < tall; i++) {
                set(world, box, x, y + i, z, PsychoNether.AURA_CRYSTAL.getDefaultState());
            }
        }
    }

    /**
     * The Demon Tower: a round keep of black brick, its floors joined by a
     * winding stair, with spawners and chests on the way up and an Arch
     * Demon waiting on the roof. It carries the Demon Core the altar wants.
     * It has five floors, or more where the cavern it stands in is tall
     * enough: up to ten.
     */
    public static class Tower extends Built {
        public static final int R = 7, FLOOR = 7, TOP = FLOOR * 5;
        private final int floors;

        /** How many floors fit under this much open air: five at the least, ten at the most. */
        public static int floorsFor(int room) {
            return Math.max(5, Math.min(10, (room - 6) / FLOOR));
        }

        Tower(int cx, int cy, int cz, int floors) {
            super(TOWER, cx, cy, cz, new BlockBox(cx - R - 1, cy - 8, cz - R - 1, cx + R + 1, cy + FLOOR * floors + 6, cz + R + 1));
            this.floors = floors;
        }

        public Tower(NbtCompound nbt) {
            super(TOWER, nbt);
            floors = Math.max(5, Math.min(10, nbt.getInt("floors")));
        }

        @Override
        protected void writeNbt(StructureContext context, NbtCompound nbt) {
            super.writeNbt(context, nbt);
            nbt.putInt("floors", floors);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            int base = cy - 1, top = FLOOR * floors; // the ground floor is level with the ground outside
            for (int dx = -R; dx <= R; dx++) {
                for (int dz = -R; dz <= R; dz++) {
                    int x = cx + dx, z = cz + dz, d2 = dx * dx + dz * dz;
                    if (d2 > R * R + 2 || x < box.getMinX() || x > box.getMaxX() || z < box.getMinZ() || z > box.getMaxZ()) {
                        continue;
                    }
                    boolean wall = d2 > (R - 1) * (R - 1) + 1;
                    for (int y = base - 7; y < base; y++) {
                        set(world, box, x, y, z, Blocks.BLACKSTONE.getDefaultState());
                    }
                    for (int h = 0; h <= top + 1; h++) {
                        int y = base + h;
                        BlockState state;
                        if (h == top + 1) {   // battlements round the roof
                            state = wall && ((dx + dz) & 1) == 0 ? brick(x, y, z) : Blocks.AIR.getDefaultState();
                        } else if (wall) {
                            boolean gap = (Math.abs(dx) <= 1 && Math.abs(dz) >= R - 1) || (Math.abs(dz) <= 1 && Math.abs(dx) >= R - 1);
                            int up = h % FLOOR;
                            if (gap && h >= 1 && h <= 3 && Math.abs(dx) <= 1) {
                                state = Blocks.AIR.getDefaultState();   // doors, north and south
                            } else if (gap && h > FLOOR && h < top && (up == 3 || up == 4)) {
                                state = Blocks.PURPLE_STAINED_GLASS.getDefaultState();
                            } else {
                                state = brick(x, y, z);
                            }
                        } else if (h % FLOOR == 0) {
                            state = d2 <= 2 ? PsychoNether.DEMON_LANTERN.getDefaultState() : ((dx + dz) & 1) == 0 ? PsychoNether.ABYSS_TILES.getDefaultState() : Blocks.POLISHED_BLACKSTONE.getDefaultState();
                        } else {
                            state = Blocks.AIR.getDefaultState();
                        }
                        set(world, box, x, y, z, state);
                    }
                }
            }
            // The stair: two steps to every block of height, winding up the inside of the wall.
            for (int pass = 0; pass < 2; pass++) {
                for (int h = 1; h <= top; h++) {
                    for (int k = 0; k < 2; k++) {
                        double a = (2 * h + k) * 0.18;
                        for (double r : new double[]{4.4, 5.4}) {
                            int x = cx + (int) Math.round(Math.cos(a) * r), z = cz + (int) Math.round(Math.sin(a) * r), y = base + h;
                            if (pass == 0) {
                                for (int up = 1; up <= 3; up++) {
                                    set(world, box, x, y + up, z, Blocks.AIR.getDefaultState());
                                }
                            } else {
                                set(world, box, x, y, z, Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState());
                            }
                        }
                    }
                }
            }
            // Every odd floor a nest of demons (worse the higher it is), every even one above the ground a chest.
            Rank[] nests = {Rank.IMP, Rank.LESSER, Rank.SHADE, Rank.LESSER, Rank.GREATER};
            for (int f = 0; f < floors; f++) {
                int y = base + f * FLOOR;
                for (int[] at : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
                    lantern(world, box, cx + at[0], y + FLOOR - 1, cz + at[1]);
                }
                if (f % 2 == 1) {
                    spawner(world, box, random, cx, y + 2, cz, nests[Math.min(nests.length - 1, f / 2)]);
                } else if (f >= 2) {
                    chest(world, box, random, cx, y + 1, cz, "chests/demon_tower");
                    pillar(world, box, cx + 2, y + 1, cz + 2, 2);
                    pillar(world, box, cx - 2, y + 1, cz - 2, 2);
                }
                if (f == floors - 1) {
                    spawner(world, box, random, cx + 2, y + 2, cz - 2, Rank.GREATER);
                }
            }
            set(world, box, cx, base + 1, cz, Blocks.SOUL_CAMPFIRE.getDefaultState());
            int roof = base + top;
            for (int[] at : new int[][]{{4, 4}, {-4, 4}, {4, -4}, {-4, -4}}) {
                pillar(world, box, cx + at[0], roof + 1, cz + at[1], 3);
                set(world, box, cx + at[0], roof + 4, cz + at[1], Blocks.SOUL_LANTERN.getDefaultState());
            }
            demon(world, box, cx, roof + 1, cz, Rank.ARCH);
        }
    }

    /**
     * The Abyssal Sanctum: nine halls buried under the Nether's floor,
     * reached down a ladder shaft from a small gate above. The middle hall
     * holds the Demon Altar, and an Abyss Knight who guards it.
     */
    public static class Sanctum extends Built {
        public static final int CELL = 15, WIDE = CELL * 3, DEPTH = 26;

        Sanctum(int cx, int cy, int cz) {
            super(SANCTUM, cx, cy, cz, new BlockBox(cx - 22, cy - DEPTH - 1, cz - 22, cx + 22, cy + 5, cz + 22));
        }

        public Sanctum(NbtCompound nbt) {
            super(SANCTUM, nbt);
        }

        /** Where the sanctum's floor is (the first block you can stand in). */
        public static int floorY(int surface) {
            return surface - DEPTH + 1;
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            int x0 = cx - 22, z0 = cz - 22, y0 = cy - DEPTH, feet = y0 + 1;
            BlockState air = Blocks.AIR.getDefaultState();
            for (int x = Math.max(x0, box.getMinX()); x <= Math.min(x0 + WIDE - 1, box.getMaxX()); x++) {
                for (int z = Math.max(z0, box.getMinZ()); z <= Math.min(z0 + WIDE - 1, box.getMaxZ()); z++) {
                    int i = (x - x0) / CELL, j = (z - z0) / CELL, lx = (x - x0) % CELL, lz = (z - z0) % CELL;
                    boolean middle = i == 1 && j == 1;
                    boolean inside = lx >= 1 && lx <= 13 && lz >= 1 && lz <= 13;
                    // Doorways through the double walls between halls, three wide and four high.
                    boolean doorX = (lx == 14 && i < 2 || lx == 0 && i > 0) && lz >= 6 && lz <= 8;
                    boolean doorZ = (lz == 14 && j < 2 || lz == 0 && j > 0) && lx >= 6 && lx <= 8;
                    for (int y = y0 - 1; y <= y0 + 12; y++) {
                        int h = y - y0;
                        boolean open = (inside && h >= 1 && h <= (middle ? 10 : 7)) || ((doorX || doorZ) && h >= 1 && h <= 4);
                        world.setBlockState(new BlockPos(x, y, z), open ? air : h == 0 && inside ? (lx % 6 == 1 && lz % 6 == 1 ? PsychoNether.DEMON_LANTERN.getDefaultState() : ((lx + lz) & 1) == 0 ? PsychoNether.ABYSS_TILES.getDefaultState() : Blocks.POLISHED_BLACKSTONE.getDefaultState()) : brick(x, y, z), 2);
                    }
                }
            }
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) {
                    int mx = x0 + i * CELL + 7, mz = z0 + j * CELL + 7;
                    int ceiling = y0 + (i == 1 && j == 1 ? 10 : 7);
                    for (int[] at : new int[][]{{4, 4}, {-4, 4}, {4, -4}, {-4, -4}}) {
                        lantern(world, box, mx + at[0], ceiling, mz + at[1]);
                    }
                    hall(world, box, random, i, j, mx, feet, mz);
                }
            }
            shaft(world, box, x0 + 7, z0 + CELL + 7, y0);
        }

        private void hall(StructureWorldAccess world, BlockBox box, Random random, int i, int j, int mx, int feet, int mz) {
            if (i == 1 && j == 1) {   // the altar hall
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        boolean rim = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                        set(world, box, mx + dx, feet, mz + dz, (rim ? Blocks.CRYING_OBSIDIAN : Blocks.GILDED_BLACKSTONE).getDefaultState());
                    }
                }
                set(world, box, mx, feet + 1, mz, PsychoNether.DEMON_ALTAR.getDefaultState());
                for (int[] at : new int[][]{{5, 5}, {-5, 5}, {5, -5}, {-5, -5}}) {
                    pillar(world, box, mx + at[0], feet, mz + at[1], 5);
                }
                for (int[] at : new int[][]{{4, 0}, {-4, 0}, {0, -4}}) {
                    set(world, box, mx + at[0], feet, mz + at[1], Blocks.SOUL_SOIL.getDefaultState());
                    set(world, box, mx + at[0], feet + 1, mz + at[1], Blocks.SOUL_FIRE.getDefaultState());
                }
                demon(world, box, mx, feet, mz + 4, Rank.KNIGHT);
            } else if (i != 1 && j != 1) {   // the four corner halls: a nest of demons and a chest each
                Rank who = i == 0 ? (j == 0 ? Rank.IMP : Rank.LESSER) : (j == 0 ? Rank.SHADE : Rank.GREATER);
                spawner(world, box, random, mx, feet + 1, mz, who);
                chest(world, box, random, mx + 3, feet, mz, "chests/sanctum");
                pillar(world, box, mx - 5, feet, mz - 5, 3);
                pillar(world, box, mx + 5, feet, mz + 5, 3);
            } else if (i == 1 && j == 0) {   // a hall of lava, crossed by a bridge
                for (int dx = -4; dx <= 4; dx++) {
                    for (int dz = -4; dz <= 4; dz++) {
                        if (Math.abs(dx) > 1) {
                            set(world, box, mx + dx, feet - 1, mz + dz, Blocks.LAVA.getDefaultState());
                        }
                    }
                }
            } else if (i == 1 && j == 2) {   // the library
                for (int d = -6; d <= 6; d++) {
                    if (Math.abs(d) >= 3) {
                        for (int up = 0; up < 3; up++) {
                            set(world, box, mx + d, feet + up, mz + 6, Blocks.BOOKSHELF.getDefaultState());
                            set(world, box, mx - 6, feet + up, mz + d, Blocks.BOOKSHELF.getDefaultState());
                            set(world, box, mx + 6, feet + up, mz + d, Blocks.BOOKSHELF.getDefaultState());
                        }
                    }
                }
                set(world, box, mx, feet, mz, Blocks.ENCHANTING_TABLE.getDefaultState());
                chest(world, box, random, mx + 2, feet, mz + 2, "chests/sanctum");
            } else if (i == 2) {   // the vault, beyond the altar hall
                chest(world, box, random, mx + 4, feet, mz - 1, "chests/sanctum_treasure");
                chest(world, box, random, mx + 4, feet, mz + 1, "chests/sanctum_treasure");
                for (int[] at : new int[][]{{5, -3}, {5, 3}, {3, -4}, {3, 4}}) {
                    set(world, box, mx + at[0], feet, mz + at[1], Blocks.GOLD_BLOCK.getDefaultState());
                }
                pillar(world, box, mx + 5, feet, mz - 5, 4);
                pillar(world, box, mx + 5, feet, mz + 5, 4);
            }
        }

        /** The way in: a ladder in a brick shaft from the entrance hall up to a small gate on the Nether's floor. */
        private void shaft(StructureWorldAccess world, BlockBox box, int sx, int sz, int y0) {
            BlockState ladder = Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.EAST);
            for (int y = y0 + 1; y <= cy; y++) {
                boolean inHall = y <= y0 + 7;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dz == 0) {
                            set(world, box, sx, y, sz, ladder);
                        } else if (dx == -1 && dz == 0) {
                            set(world, box, sx - 1, y, sz, Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState()); // what the ladder hangs on
                        } else if (!inHall && y < cy) {
                            set(world, box, sx + dx, y, sz + dz, brick(sx + dx, y, sz + dz));
                        }
                    }
                }
            }
            // The gate: a ring of brick round the mouth of the shaft, four posts and a lit roof.
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                    if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
                        set(world, box, sx + dx, cy - 1, sz + dz, brick(sx + dx, cy - 1, sz + dz));
                    }
                    for (int up = 0; up <= 3; up++) {
                        if (corner) {
                            set(world, box, sx + dx, cy + up, sz + dz, up == 3 ? PsychoNether.AURA_CRYSTAL.getDefaultState() : Blocks.POLISHED_BLACKSTONE_BRICK_WALL.getDefaultState());
                        } else if (up > 0 || dx != 0 || dz != 0) {
                            if (!(up == 0 && dx == -1 && dz == 0)) {
                                set(world, box, sx + dx, cy + up, sz + dz, Blocks.AIR.getDefaultState());
                            }
                        }
                    }
                    set(world, box, sx + dx, cy + 4, sz + dz, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.getDefaultState());
                }
            }
            lantern(world, box, sx + 1, cy + 3, sz + 1);
        }
    }

    /**
     * The Infernal Capital: a walled town of the monsters who chose trade
     * over war, built in a hall cut out of the Nether. Four streets meet at
     * a fountain of lava; there is a smithy, an alchemist's, a row of shops, houses
     * with pitched roofs and a keep with an empty throne. Its people sell for Demon
     * Horns. No monster spawns inside the walls.
     */
    public static class Capital extends Built {
        public static final int HALF = 30;

        Capital(int cx, int cy, int cz) {
            super(CAPITAL, cx, cy, cz, new BlockBox(cx - HALF, cy - 7, cz - HALF, cx + HALF, cy + 18, cz + HALF));
        }

        public Capital(NbtCompound nbt) {
            super(CAPITAL, nbt);
        }

        /** For the waystation, which is built with the same tools. */
        protected Capital(StructurePieceType type, int cx, int cy, int cz, BlockBox box) {
            super(type, cx, cy, cz, box);
        }

        protected Capital(StructurePieceType type, NbtCompound nbt) {
            super(type, nbt);
        }

        protected void guard(StructureWorldAccess world, BlockBox box, int dx, int dz) {
            BlockPos p = new BlockPos(cx + dx, cy, cz + dz);
            if (box.contains(p)) {
                GuardEntity guard = PsychoNether.GUARD.create(world.toServerWorld());
                if (guard != null) {
                    guard.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
                    guard.initialize(world, world.getLocalDifficulty(p), SpawnReason.STRUCTURE, null);
                    world.spawnEntityAndPassengers(guard);
                }
            }
        }

        protected void fill(StructureWorldAccess world, BlockBox box, int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
            for (int x = Math.max(cx + x0, box.getMinX()); x <= Math.min(cx + x1, box.getMaxX()); x++) {
                for (int z = Math.max(cz + z0, box.getMinZ()); z <= Math.min(cz + z1, box.getMaxZ()); z++) {
                    for (int y = y0; y <= y1; y++) {
                        world.setBlockState(new BlockPos(x, cy + y, z), state == null ? brick(x, cy + y, z) : state, 2);
                    }
                }
            }
        }

        protected void put(StructureWorldAccess world, BlockBox box, int dx, int dy, int dz, BlockState state) {
            set(world, box, cx + dx, cy + dy, cz + dz, state);
        }

        /**
         * A proper house: a brick ground floor between timber corner posts, a real door, windows, a floor lamp, a
         * barrel and a workbench inside, and a pitched roof of nether-wood stairs with an overhang. With two
         * storeys, the upper one is timber, reached by a ladder.
         */
        protected void house(StructureWorldAccess world, BlockBox box, int x0, int z0, int x1, int z1, int storeys, Direction door, boolean crimson) {
            BlockState air = Blocks.AIR.getDefaultState();
            BlockState planks = (crimson ? Blocks.CRIMSON_PLANKS : Blocks.WARPED_PLANKS).getDefaultState();
            BlockState stem = (crimson ? Blocks.STRIPPED_CRIMSON_STEM : Blocks.STRIPPED_WARPED_STEM).getDefaultState();
            BlockState stairs = (crimson ? Blocks.CRIMSON_STAIRS : Blocks.WARPED_STAIRS).getDefaultState();
            BlockState glass = Blocks.PURPLE_STAINED_GLASS.getDefaultState();
            int top = storeys * 4, mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
            // A stone footing, then walls of white plaster in a dark timber frame, as the houses of the story's monster capital have.
            fill(world, box, x0, 0, z0, x1, 0, z1, null);
            fill(world, box, x0, 1, z0, x1, top - 1, z1, PsychoNether.PLASTER.getDefaultState());
            if (storeys > 1) {
                fill(world, box, x0, 4, z0, x1, 4, z1, stem);   // a beam round the house where the storeys meet
            }
            fill(world, box, x0 + 1, 0, z0 + 1, x1 - 1, top - 1, z1 - 1, air);
            for (int[] corner : new int[][]{{x0, z0}, {x0, z1}, {x1, z0}, {x1, z1}}) {
                fill(world, box, corner[0], 0, corner[1], corner[0], top - 1, corner[1], stem);
            }
            put(world, box, mx, -1, mz, PsychoNether.DEMON_LANTERN.getDefaultState());
            for (int storey = 0; storey < storeys; storey++) {
                int y = storey * 4 + 1;
                for (Direction side : Direction.Type.HORIZONTAL) {
                    boolean alongX = side.getAxis() == Direction.Axis.Z;
                    int wx = side == Direction.WEST ? x0 : side == Direction.EAST ? x1 : mx, wz = side == Direction.NORTH ? z0 : side == Direction.SOUTH ? z1 : mz;
                    if (side == door && storey == 0) {
                        BlockState leaf = (crimson ? Blocks.CRIMSON_DOOR : Blocks.WARPED_DOOR).getDefaultState().with(net.minecraft.block.DoorBlock.FACING, side.getOpposite());
                        put(world, box, wx, 0, wz, leaf.with(net.minecraft.block.DoorBlock.HALF, net.minecraft.block.enums.DoubleBlockHalf.LOWER));
                        put(world, box, wx, 1, wz, leaf.with(net.minecraft.block.DoorBlock.HALF, net.minecraft.block.enums.DoubleBlockHalf.UPPER));
                    } else {
                        for (int d = -1; d <= 1; d += 2) {
                            put(world, box, wx + (alongX ? d : 0), y, wz + (alongX ? 0 : d), glass);
                        }
                    }
                }
            }
            if (storeys > 1) {   // the upper floor, and the ladder up to it in a corner
                fill(world, box, x0 + 1, 4, z0 + 1, x1 - 1, 4, z1 - 1, planks);
                for (int y = 0; y <= 4; y++) {
                    put(world, box, x0 + 1, y, z1 - 1, Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.EAST));
                }
                put(world, box, x1 - 1, 5, z0 + 1, Blocks.BOOKSHELF.getDefaultState());
                put(world, box, x1 - 1, 5, z0 + 2, Blocks.BARREL.getDefaultState());
            }
            put(world, box, x1 - 1, 0, z1 - 1, Blocks.BARREL.getDefaultState());
            put(world, box, x0 + 1, 0, z0 + 1, Blocks.CRAFTING_TABLE.getDefaultState());
            // The roof: stairs rising from both long sides to a ridge, the gable ends filled in.
            boolean ridgeAlongZ = (z1 - z0) >= (x1 - x0);
            int lo = ridgeAlongZ ? x0 - 1 : z0 - 1, hi = ridgeAlongZ ? x1 + 1 : z1 + 1;
            for (int i = 0; lo + i <= hi - i; i++) {
                int a = lo + i, b = hi - i, y = top + i;
                for (int along = (ridgeAlongZ ? z0 : x0) - 1; along <= (ridgeAlongZ ? z1 : x1) + 1; along++) {
                    if (a == b) {
                        put(world, box, ridgeAlongZ ? a : along, y, ridgeAlongZ ? along : a, planks);
                    } else {
                        put(world, box, ridgeAlongZ ? a : along, y, ridgeAlongZ ? along : a, stairs.with(net.minecraft.block.StairsBlock.FACING, ridgeAlongZ ? Direction.EAST : Direction.SOUTH));
                        put(world, box, ridgeAlongZ ? b : along, y, ridgeAlongZ ? along : b, stairs.with(net.minecraft.block.StairsBlock.FACING, ridgeAlongZ ? Direction.WEST : Direction.NORTH));
                    }
                }
                for (int across = a + 1; across <= b - 1; across++) {   // the two gable walls
                    put(world, box, ridgeAlongZ ? across : x0, y, ridgeAlongZ ? z0 : across, planks);
                    put(world, box, ridgeAlongZ ? across : x1, y, ridgeAlongZ ? z1 : across, planks);
                }
            }
        }

        /** A shop: a house whose street side has a wide serving hatch over a counter, under an awning. */
        protected void shop(StructureWorldAccess world, BlockBox box, int x0, int z0, int x1, int z1, boolean crimson, BlockState awning) {
            house(world, box, x0, z0, x1, z1, 1, Direction.EAST, crimson);
            int mx = (x0 + x1) / 2;
            for (int x = mx - 1; x <= mx + 1; x++) {
                put(world, box, x, 0, z0, Blocks.POLISHED_BLACKSTONE.getDefaultState());
                put(world, box, x, 1, z0, Blocks.AIR.getDefaultState());
                put(world, box, x, 2, z0, Blocks.AIR.getDefaultState());
                put(world, box, x, 3, z0 - 1, awning);
            }
            put(world, box, x1 - 1, 0, z1 - 1, Blocks.CHEST.getDefaultState());
        }

        /** The keep's shell: brick walls, a flat stone roof with a lantern in it, a doorway and windows. */
        private void hall(StructureWorldAccess world, BlockBox box, int x0, int z0, int x1, int z1, int tall, Direction door, BlockState roof) {
            BlockState air = Blocks.AIR.getDefaultState();
            fill(world, box, x0, 0, z0, x1, tall, z1, null);
            fill(world, box, x0 + 1, 0, z0 + 1, x1 - 1, tall - 1, z1 - 1, air);
            fill(world, box, x0 - 1, tall, z0 - 1, x1 + 1, tall, z1 + 1, roof);
            int mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
            put(world, box, mx, tall, mz, PsychoNether.DEMON_LANTERN.getDefaultState());
            BlockState glass = Blocks.PURPLE_STAINED_GLASS.getDefaultState();
            for (Direction side : Direction.Type.HORIZONTAL) {
                int wx = side == Direction.WEST ? x0 : side == Direction.EAST ? x1 : mx, wz = side == Direction.NORTH ? z0 : side == Direction.SOUTH ? z1 : mz;
                if (side == door) {
                    put(world, box, wx, 0, wz, air);
                    put(world, box, wx, 1, wz, air);
                } else {
                    put(world, box, wx, 1, wz, glass);
                }
            }
        }

        protected void citizen(StructureWorldAccess world, BlockBox box, int dx, int dz, int job) {
            BlockPos p = new BlockPos(cx + dx, cy, cz + dz);
            if (!box.contains(p)) {
                return;
            }
            CitizenEntity c = PsychoNether.CITIZEN.create(world.toServerWorld());
            if (c != null) {
                c.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
                c.setJob(job);
                c.initialize(world, world.getLocalDifficulty(p), SpawnReason.STRUCTURE, null);
                world.spawnEntityAndPassengers(c);
            }
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState air = Blocks.AIR.getDefaultState(), tile = PsychoNether.ABYSS_TILES.getDefaultState(), lamp = PsychoNether.DEMON_LANTERN.getDefaultState();
            BlockState road = Blocks.POLISHED_BLACKSTONE_BRICKS.getDefaultState(), post = Blocks.POLISHED_BLACKSTONE_BRICK_WALL.getDefaultState();
            // The ground, and the hall cut out above it.
            for (int x = Math.max(cx - HALF, box.getMinX()); x <= Math.min(cx + HALF, box.getMaxX()); x++) {
                for (int z = Math.max(cz - HALF, box.getMinZ()); z <= Math.min(cz + HALF, box.getMaxZ()); z++) {
                    int dx = x - cx, dz = z - cz;
                    boolean street = Math.abs(dx) <= 2 || Math.abs(dz) <= 2;
                    for (int y = -7; y <= 17; y++) {
                        BlockState state = y < -1 ? PsychoNether.ABYSS_STONE.getDefaultState()
                                : y == -1 ? (street ? road : hash(x, 0, z) % 5 == 0 ? PsychoNether.ABYSS_STONE.getDefaultState() : tile) : air;
                        world.setBlockState(new BlockPos(x, cy + y, z), state, 2);
                    }
                }
            }
            // The wall, with battlements, three gates (the keep stands where the fourth would be) and a lit tower at each corner.
            for (int d = -HALF; d <= HALF; d++) {
                for (int y = 0; y <= 6; y++) {
                    boolean merlon = y < 6 || (d & 1) == 0;
                    boolean gate = Math.abs(d) <= 2 && y <= 3;
                    if (merlon) {
                        if (!gate) {
                            put(world, box, d, y, HALF, brick(cx + d, cy + y, cz + HALF));
                            put(world, box, -HALF, y, d, brick(cx - HALF, cy + y, cz + d));
                            put(world, box, HALF, y, d, brick(cx + HALF, cy + y, cz + d));
                        }
                        put(world, box, d, y, -HALF, brick(cx + d, cy + y, cz - HALF));
                    }
                }
            }
            for (int sx : new int[]{-1, 1}) {
                for (int sz : new int[]{-1, 1}) {
                    fill(world, box, Math.min(sx * 27, sx * HALF), 0, Math.min(sz * 27, sz * HALF), Math.max(sx * 27, sx * HALF), 9, Math.max(sz * 27, sz * HALF), null);
                    put(world, box, sx * 28, 10, sz * 28, lamp);
                }
            }
            // The fountain where the streets meet: a ring of brick round a pool of lava, and a shard of aura crystal standing in it.
            for (int dx = -5; dx <= 5; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    int d2 = dx * dx + dz * dz;
                    if (d2 <= 20) {
                        put(world, box, dx, -1, dz, road);
                        put(world, box, dx, 0, dz, d2 >= 10 ? brick(cx + dx, cy, cz + dz) : d2 == 0 ? PsychoNether.AURA_CRYSTAL.getDefaultState() : Blocks.LAVA.getDefaultState());
                    }
                }
            }
            pillar(world, box, cx, cy + 1, cz, 6);
            put(world, box, 0, 7, 0, lamp);
            // Lamp posts down the streets.
            for (int d : new int[]{9, 16, 23}) {
                for (int s : new int[]{-1, 1}) {
                    for (int[] at : new int[][]{{3, s * d}, {-3, s * d}, {s * d, 3}, {s * d, -3}}) {
                        if (at[1] < -12 && Math.abs(at[0]) <= 8) {
                            continue; // the keep stands here
                        }
                        put(world, box, at[0], 0, at[1], post);
                        put(world, box, at[0], 1, at[1], post);
                        put(world, box, at[0], 2, at[1], lamp);
                    }
                }
            }
            // The keep, at the head of the north street: a hall with an empty throne.
            hall(world, box, -8, -29, 8, -14, 9, Direction.SOUTH, Blocks.POLISHED_BLACKSTONE.getDefaultState());
            fill(world, box, -1, 0, -14, 1, 3, -14, air);
            fill(world, box, -2, 0, -27, 2, 0, -25, Blocks.GILDED_BLACKSTONE.getDefaultState());
            put(world, box, 0, 1, -27, Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS.getDefaultState().with(net.minecraft.block.StairsBlock.FACING, Direction.SOUTH));
            fill(world, box, -1, 1, -28, 1, 4, -28, Blocks.PURPLE_WOOL.getDefaultState());
            for (int[] at : new int[][]{{-6, -18}, {6, -18}, {-6, -24}, {6, -24}}) {
                pillar(world, box, cx + at[0], cy, cz + at[1], 6);
            }
            fill(world, box, -1, -1, -24, 1, -1, -15, Blocks.PURPLE_CONCRETE.getDefaultState()); // a carpet up the hall, set into the floor
            chest(world, box, random, cx - 6, cy, cz - 27, "chests/demon_tower");
            // East of the keep, the smithy: open to the street.
            house(world, box, 8, -11, 18, -5, 1, Direction.WEST, true);
            fill(world, box, 10, 0, -5, 16, 2, -5, air);   // the forge is open to the street
            put(world, box, 10, 0, -9, Blocks.ANVIL.getDefaultState());
            put(world, box, 12, 0, -10, Blocks.BLAST_FURNACE.getDefaultState());
            put(world, box, 14, 0, -10, Blocks.SMITHING_TABLE.getDefaultState());
            put(world, box, 16, 0, -10, Blocks.LAVA_CAULDRON.getDefaultState());
            // West of the keep, the alchemist's.
            house(world, box, -18, -11, -8, -5, 2, Direction.SOUTH, false);
            put(world, box, -16, 0, -10, Blocks.BREWING_STAND.getDefaultState());
            put(world, box, -14, 0, -10, Blocks.CAULDRON.getDefaultState());
            fill(world, box, -12, 0, -10, -10, 2, -10, Blocks.BOOKSHELF.getDefaultState());
            // South-east, the market row: three shops, each with a serving hatch on the street and an awning over it.
            shop(world, box, 6, 7, 11, 13, true, Blocks.RED_WOOL.getDefaultState());
            shop(world, box, 13, 7, 18, 13, false, Blocks.PURPLE_WOOL.getDefaultState());
            shop(world, box, 20, 7, 25, 13, true, Blocks.RED_WOOL.getDefaultState());
            // South-west and beyond, houses, and a garden of soulbloom.
            house(world, box, -26, 7, -20, 13, 2, Direction.EAST, true);
            house(world, box, -16, 7, -10, 13, 1, Direction.NORTH, false);
            house(world, box, -26, 18, -20, 24, 1, Direction.EAST, false);
            house(world, box, 8, 18, 14, 24, 2, Direction.NORTH, true);
            house(world, box, 19, 18, 25, 24, 1, Direction.NORTH, false);
            house(world, box, 20, -24, 26, -18, 2, Direction.WEST, true);
            house(world, box, -26, -24, -20, -18, 1, Direction.EAST, true);
            fill(world, box, -16, -1, 17, -8, -1, 25, Blocks.SOUL_SOIL.getDefaultState());
            for (int dx = -16; dx <= -8; dx += 2) {
                for (int dz = 17; dz <= 25; dz += 2) {
                    put(world, box, dx, 0, dz, PsychoNether.SOULBLOOM.getDefaultState());
                }
            }
            // The quest board, by the fountain, and the guards: two at each gate and two at the keep's door.
            put(world, box, 5, 0, 6, PsychoNether.QUEST_BOARD.getDefaultState());
            put(world, box, 5, 1, 6, lamp);
            for (int[] at : new int[][]{{-4, 27}, {4, 27}, {-27, -4}, {-27, 4}, {27, -4}, {27, 4}, {-3, -12}, {3, -12}}) {
                BlockPos p = new BlockPos(cx + at[0], cy, cz + at[1]);
                if (box.contains(p)) {
                    GuardEntity guard = PsychoNether.GUARD.create(world.toServerWorld());
                    if (guard != null) {
                        guard.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
                        guard.initialize(world, world.getLocalDifficulty(p), SpawnReason.STRUCTURE, null);
                        world.spawnEntityAndPassengers(guard);
                    }
                }
            }
            // Its people.
            citizen(world, box, 13, -8, 0);
            citizen(world, box, -13, -8, 2);
            citizen(world, box, 8, 10, 1);
            citizen(world, box, 15, 10, 1);
            citizen(world, box, 22, 10, 2);
            citizen(world, box, 0, 8, 1);
            citizen(world, box, -6, 0, 0);
            citizen(world, box, 0, -20, 2);
        }
    }

    /**
     * A Dragon's Roost: a pillar of black rock with a nest of gold on top,
     * and the Abyss Dragon circling over it.
     */
    public static class Roost extends Built {
        public static final int TALL = 16;
        private final int tall;

        /** How tall a spire to raise under this much open air: 16 at the least, 44 at the most, leaving the dragon room to fly. */
        public static int tallFor(int room) {
            return Math.max(TALL, Math.min(44, room - 22));
        }

        Roost(int cx, int cy, int cz, int tall) {
            super(ROOST, cx, cy, cz, new BlockBox(cx - 8, cy - 6, cz - 8, cx + 8, cy + tall + 4, cz + 8));
            this.tall = tall;
        }

        public Roost(NbtCompound nbt) {
            super(ROOST, nbt);
            tall = Math.max(TALL, Math.min(44, nbt.getInt("tall")));
        }

        @Override
        protected void writeNbt(StructureContext context, NbtCompound nbt) {
            super.writeNbt(context, nbt);
            nbt.putInt("tall", tall);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            for (int dx = -7; dx <= 7; dx++) {
                for (int dz = -7; dz <= 7; dz++) {
                    int d2 = dx * dx + dz * dz, x = cx + dx, z = cz + dz;
                    for (int y = -6; y <= tall + 3; y++) {
                        BlockState state = null;
                        if (y < tall) {   // the pillar, wider at the foot
                            double r = 2.5 + Math.max(0, 6 - y) * 0.5 + (tall - y < 3 ? 1.0 : 0);   // wider at the foot, and flaring under the nest
                            if (d2 <= r * r) {
                                int h = hash(x, y, z) % 10;
                                state = (h < 5 ? Blocks.BLACKSTONE : h < 8 ? Blocks.BASALT : PsychoNether.ABYSS_STONE).getDefaultState();
                            } else if (y >= 0 && d2 <= 49) {
                                state = Blocks.AIR.getDefaultState();
                            }
                        } else if (y == tall) {   // the nest's floor
                            state = d2 <= 40 ? (hash(x, y, z) % 6 == 0 ? Blocks.GOLD_BLOCK : Blocks.BLACKSTONE).getDefaultState() : null;
                        } else if (d2 <= 49) {
                            state = y == tall + 1 && d2 > 30 ? Blocks.BONE_BLOCK.getDefaultState() : Blocks.AIR.getDefaultState();   // a rim of bones
                        }
                        if (state != null) {
                            set(world, box, x, cy + y, z, state);
                        }
                    }
                }
            }
            chest(world, box, random, cx + 2, cy + tall + 1, cz, "chests/sanctum_treasure");
            chest(world, box, random, cx - 2, cy + tall + 1, cz, "chests/sanctum_treasure");
            set(world, box, cx, cy + tall + 1, cz, Blocks.DRAGON_EGG.getDefaultState());
            BlockPos above = new BlockPos(cx, cy + tall + 8, cz);
            if (box.contains(above)) {
                DragonEntity dragon = PsychoNether.DRAGON.create(world.toServerWorld());
                if (dragon != null) {
                    dragon.refreshPositionAndAngles(cx + 0.5, cy + tall + 8, cz + 0.5, 0, 0);
                    dragon.initialize(world, world.getLocalDifficulty(above), SpawnReason.STRUCTURE, null);
                    world.spawnEntityAndPassengers(dragon);
                }
            }
        }
    }

    /**
     * An island hanging in the open air of a cavern: flat on top, tapering
     * to a point below, with crystals and soulbloom growing on it. Some
     * carry a chest under a lantern, some a nest of demons, and chains
     * trail from the underside.
     */
    public static class Island extends Feature<DefaultFeatureConfig> {
        public Island() {
            super(DefaultFeatureConfig.CODEC);
        }

        @Override
        public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
            StructureWorldAccess world = ctx.getWorld();
            Random random = ctx.getRandom();
            BlockPos at = ctx.getOrigin();
            int r = 4 + random.nextInt(4), deep = r + 2;
            // Only where it would truly float: open air above, below and to every side.
            for (int[] d : new int[][]{{0, 6, 0}, {0, -deep - 6, 0}, {r + 3, 0, 0}, {-r - 3, 0, 0}, {0, 0, r + 3}, {0, 0, -r - 3}, {0, 0, 0}, {0, -deep, 0}}) {
                if (!world.getBlockState(at.add(d[0], d[1], d[2])).isAir()) {
                    return false;
                }
            }
            for (int dy = 0; dy >= -deep; dy--) {
                double rr = r * Math.pow(1.0 + (double) dy / (deep + 1), 0.8) + 0.4;
                int reach = (int) Math.ceil(rr);
                for (int dx = -reach; dx <= reach; dx++) {
                    for (int dz = -reach; dz <= reach; dz++) {
                        if (dx * dx + dz * dz > rr * rr) {
                            continue;
                        }
                        BlockPos p = at.add(dx, dy, dz);
                        int h = hash(p.getX(), p.getY(), p.getZ()) % 10;
                        BlockState state = dy == 0 ? (h < 5 ? PsychoNether.AURA_MOSS : h < 8 ? PsychoNether.ABYSS_STONE : Blocks.SOUL_SOIL).getDefaultState()
                                : (h < 4 ? PsychoNether.ABYSS_STONE : h < 7 ? Blocks.BLACKSTONE : Blocks.BASALT).getDefaultState();
                        world.setBlockState(p, state, 2);
                    }
                }
            }
            for (int n = 0, things = 3 + random.nextInt(5); n < things; n++) {   // what grows on top
                BlockPos p = at.add(random.nextInt(r * 2 - 1) - r + 1, 1, random.nextInt(r * 2 - 1) - r + 1);
                if (world.getBlockState(p).isAir() && solid(world, p.down())) {
                    if (random.nextInt(3) == 0) {
                        for (int y = 0, tall = 1 + random.nextInt(3); y < tall; y++) {
                            world.setBlockState(p.up(y), PsychoNether.AURA_CRYSTAL.getDefaultState(), 2);
                        }
                    } else if (PsychoNether.SOULBLOOM.getDefaultState().canPlaceAt(world, p)) {
                        world.setBlockState(p, PsychoNether.SOULBLOOM.getDefaultState(), 2);
                    }
                }
            }
            int kind = random.nextInt(4);
            if (kind == 0) {   // a chest under a lantern
                world.setBlockState(at.up(), Blocks.CHEST.getDefaultState(), 2);
                if (world.getBlockEntity(at.up()) instanceof ChestBlockEntity c) {
                    c.setLootTable(RegistryKey.of(RegistryKeys.LOOT_TABLE, PsychoNether.id("chests/demon_tower")), random.nextLong());
                }
                world.setBlockState(at.add(1, 1, 0), Blocks.POLISHED_BLACKSTONE_BRICK_WALL.getDefaultState(), 2);
                world.setBlockState(at.add(1, 2, 0), PsychoNether.DEMON_LANTERN.getDefaultState(), 2);
            } else if (kind == 1) {   // a nest of demons
                world.setBlockState(at.up(), Blocks.SPAWNER.getDefaultState(), 2);
                if (world.getBlockEntity(at.up()) instanceof MobSpawnerBlockEntity nest) {
                    nest.setEntityType(PsychoNether.type(random.nextBoolean() ? Rank.IMP : Rank.LESSER), random);
                }
            }
            for (int n = 0, chains = 1 + random.nextInt(3); n < chains; n++) {   // chains trailing from the underside, a lantern on the end
                BlockPos.Mutable p = at.add(random.nextInt(5) - 2, -1, random.nextInt(5) - 2).mutableCopy();
                while (p.getY() > at.getY() - deep - 2 && !world.getBlockState(p).isAir()) {
                    p.move(Direction.DOWN);
                }
                int length = 2 + random.nextInt(5);
                for (int i = 0; i < length && world.getBlockState(p).isAir(); i++, p.move(Direction.DOWN)) {
                    world.setBlockState(p, i == length - 1 ? Blocks.SOUL_LANTERN.getDefaultState().with(LanternBlock.HANGING, true) : Blocks.CHAIN.getDefaultState(), 2);
                }
            }
            return true;
        }
    }

    /** A fall of lava from high in a cavern's roof: a spring set into the ceiling over a long drop. */
    public static class LavaFall extends Feature<DefaultFeatureConfig> {
        public LavaFall() {
            super(DefaultFeatureConfig.CODEC);
        }

        @Override
        public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
            StructureWorldAccess world = ctx.getWorld();
            BlockPos.Mutable up = ctx.getOrigin().mutableCopy();
            if (!world.getBlockState(up).isAir()) {
                return false;
            }
            for (int i = 0; i < 24 && world.getBlockState(up).isAir(); i++) {
                up.move(Direction.UP);
            }
            // The ceiling block itself becomes the spring, if it is boxed in by rock above and around, with a long drop under it.
            if (!solid(world, up) || !solid(world, up.up())) {
                return false;
            }
            for (Direction side : Direction.Type.HORIZONTAL) {
                if (!solid(world, up.offset(side))) {
                    return false;
                }
            }
            for (int drop = 1; drop <= 14; drop++) {
                if (!world.getBlockState(up.down(drop)).isAir()) {
                    return false;
                }
            }
            world.setBlockState(up, Blocks.LAVA.getDefaultState(), 2);
            world.scheduleFluidTick(up, net.minecraft.fluid.Fluids.LAVA, 0);
            return true;
        }
    }

    /**
     * The ground itself, in the mod's three biomes: every floor of
     * netherrack is turned to that biome's own stone, two blocks deep.
     * (It is done here, after the land is shaped, so that it works
     * whatever shapes the land: the game alone, or a mod such as
     * Amplified Nether.)
     */
    public static class Cover extends Feature<DefaultFeatureConfig> {
        public Cover() {
            super(DefaultFeatureConfig.CODEC);
        }

        /** What a biome's ground is made of at a spot, or null for a biome that is not one of ours. */
        public static BlockState ground(RegistryKey<Biome> biome, int roll, boolean top) {
            if (biome == ABYSSAL_WASTES) {   // black rock with embers glowing in it
                return (roll < 48 ? PsychoNether.ABYSS_STONE : roll < 68 ? PsychoNether.EMBER_STONE : roll < 90 ? Blocks.BLACKSTONE : roll < 97 ? Blocks.BASALT : Blocks.MAGMA_BLOCK).getDefaultState();
            }
            if (biome == AURA_HOLLOWS) {   // glowing moss over crystal-veined rock
                if (top) {
                    return (roll < 55 ? PsychoNether.AURA_MOSS : roll < 80 ? PsychoNether.ABYSS_STONE : roll < 88 ? Blocks.CRYING_OBSIDIAN : roll < 94 ? PsychoNether.AURA_CRYSTAL : PsychoNether.SPIRIT_CRYSTAL).getDefaultState();
                }
                return (roll < 84 ? PsychoNether.ABYSS_STONE : Blocks.OBSIDIAN).getDefaultState();   // (no demonite here since 1.9.1: it is found only by digging for its veins)
            }
            if (biome == FALLEN_BONEYARD) {   // the ash and bone of a graveyard
                return (roll < 45 ? PsychoNether.GRAVE_SOIL : roll < 68 ? Blocks.SOUL_SOIL : roll < 84 ? Blocks.SOUL_SAND : roll < 94 ? Blocks.BONE_BLOCK : Blocks.NETHERRACK).getDefaultState();
            }
            return null;
        }

        @Override
        public boolean generate(FeatureContext<DefaultFeatureConfig> ctx) {
            StructureWorldAccess world = ctx.getWorld();
            int x0 = ctx.getOrigin().getX() & ~15, z0 = ctx.getOrigin().getZ() & ~15;
            int bottom = world.getBottomY() + 1, top = ctx.getGenerator().getMinimumY() + ctx.getGenerator().getWorldHeight() - 1;
            BlockPos.Mutable p = new BlockPos.Mutable();
            boolean any = false;
            for (int x = x0; x < x0 + 16; x++) {
                for (int z = z0; z < z0 + 16; z++) {
                    boolean airAbove = false;
                    for (int y = top; y >= bottom; y--) {
                        p.set(x, y, z);
                        BlockState here = world.getBlockState(p);
                        if (here.isAir()) {
                            airAbove = true;
                            continue;
                        }
                        if (airAbove && here.isOf(Blocks.NETHERRACK)) {
                            var biome = world.getBiome(p).getKey();
                            if (biome.isPresent()) {
                                for (int depth = 0; depth < 2; depth++) {
                                    p.set(x, y - depth, z);
                                    BlockState made = ground(biome.get(), hash(x, y - depth, z) % 100, depth == 0);
                                    if (made == null || !world.getBlockState(p).isOf(Blocks.NETHERRACK)) {
                                        break;
                                    }
                                    world.setBlockState(p, made, 2);
                                    any = true;
                                }
                            }
                        }
                        airAbove = false;
                    }
                }
            }
            return any;
        }
    }

    /**
     * A waystation: a small walled yard on the road, far more common than
     * a capital. A shop with a merchant, an alchemist at a brewing stand,
     * a quest board, a fire, and two guards at the gate. No monster spawns
     * inside it.
     */
    public static class Waystation extends Capital {
        public static final int HALF = 9;

        Waystation(int cx, int cy, int cz) {
            super(WAYSTATION, cx, cy, cz, new BlockBox(cx - HALF, cy - 5, cz - HALF, cx + HALF, cy + 12, cz + HALF));
        }

        public Waystation(NbtCompound nbt) {
            super(WAYSTATION, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState air = Blocks.AIR.getDefaultState(), lamp = PsychoNether.DEMON_LANTERN.getDefaultState();
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    boolean edge = Math.abs(dx) == HALF || Math.abs(dz) == HALF, gate = dz == HALF && Math.abs(dx) <= 1;
                    fill(world, box, dx, -5, dz, dx, -2, dz, PsychoNether.ABYSS_STONE.getDefaultState());
                    put(world, box, dx, -1, dz, (Math.abs(dx) <= 1 ? Blocks.POLISHED_BLACKSTONE_BRICKS : PsychoNether.ABYSS_TILES).getDefaultState());
                    for (int y = 0; y <= 11; y++) {
                        boolean wall = edge && !(gate && y <= 2) && (y <= 3 || (y == 4 && ((dx + dz) & 1) == 0));
                        put(world, box, dx, y, dz, wall ? brick(cx + dx, cy + y, cz + dz) : air);
                    }
                }
            }
            for (int sx : new int[]{-1, 1}) {
                for (int sz : new int[]{-1, 1}) {
                    put(world, box, sx * HALF, 5, sz * HALF, lamp);
                }
            }
            shop(world, box, -7, -7, -2, -1, true, Blocks.RED_WOOL.getDefaultState());
            put(world, box, 5, 0, -6, Blocks.BREWING_STAND.getDefaultState());
            put(world, box, 6, 0, -6, Blocks.BOOKSHELF.getDefaultState());
            put(world, box, 6, 1, -6, lamp);
            put(world, box, 4, 0, 3, PsychoNether.QUEST_BOARD.getDefaultState());
            put(world, box, 4, 1, 3, lamp);
            put(world, box, -4, 0, 4, Blocks.SOUL_CAMPFIRE.getDefaultState());
            citizen(world, box, -5, -4, 1);
            citizen(world, box, 5, -4, 2);
            guard(world, box, -3, 7);
            guard(world, box, 3, 7);
        }
    }

    /**
     * A Primordial's castle: one for each of the seven colours, built of
     * that colour's own stone. A curtain wall with a walk along the top, a
     * tower at each corner, a gatehouse on the south side, a courtyard
     * that is different for every colour, and a keep: the throne hall,
     * where the Primordial waits with two Greater Demons, a treasury over
     * it up a ladder, and a spire on the roof.
     */
    public static class Castle extends Capital {
        public static final int HALF = 22, TOP = 40, HALL = 9, ROOF = 15;
        public final int colour;

        /** What a colour builds with. */
        public record Theme(net.minecraft.block.Block[] stone, net.minecraft.block.Block trim, net.minecraft.block.Block glass, net.minecraft.block.Block cloth,
                            net.minecraft.block.Block floor, net.minecraft.block.Block path, net.minecraft.block.Block light, net.minecraft.block.Block spire,
                            Rank minion, int tower, int keep) {}

        private static Theme[] themes;

        public static Theme theme(int colour) {
            if (themes == null) {
                net.minecraft.block.Block bricks = PsychoNether.ABYSS_BRICKS, tiles = PsychoNether.ABYSS_TILES, black = Blocks.POLISHED_BLACKSTONE_BRICKS;
                themes = new Theme[]{
                        // Violet: the mod's own dark brick, shot through with amethyst.
                        new Theme(new net.minecraft.block.Block[]{bricks, bricks, bricks, bricks, bricks, bricks, black, black, Blocks.AMETHYST_BLOCK, Blocks.CRYING_OBSIDIAN},
                                Blocks.AMETHYST_BLOCK, Blocks.PURPLE_STAINED_GLASS, Blocks.PURPLE_WOOL, tiles, black, PsychoNether.DEMON_LANTERN, Blocks.AMETHYST_BLOCK, Rank.SHADE, 13, 26),
                        // Verdant: old stone gone green.
                        new Theme(new net.minecraft.block.Block[]{Blocks.DEEPSLATE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.MOSSY_STONE_BRICKS,
                                Blocks.MOSSY_STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.MOSSY_COBBLESTONE, Blocks.MOSS_BLOCK, Blocks.CRACKED_DEEPSLATE_BRICKS},
                                Blocks.WARPED_WART_BLOCK, Blocks.GREEN_STAINED_GLASS, Blocks.GREEN_WOOL, Blocks.DEEPSLATE_TILES, Blocks.MOSSY_STONE_BRICKS, Blocks.SHROOMLIGHT,
                                Blocks.OXIDIZED_CUT_COPPER, Rank.LESSER, 12, 24),
                        // Azure: sea-stone and ice that never melts.
                        new Theme(new net.minecraft.block.Block[]{Blocks.DARK_PRISMARINE, Blocks.DARK_PRISMARINE, Blocks.DARK_PRISMARINE, Blocks.DARK_PRISMARINE, Blocks.DARK_PRISMARINE,
                                Blocks.PRISMARINE_BRICKS, Blocks.PRISMARINE_BRICKS, Blocks.PRISMARINE_BRICKS, Blocks.BLUE_ICE, Blocks.PACKED_ICE},
                                Blocks.LAPIS_BLOCK, Blocks.LIGHT_BLUE_STAINED_GLASS, Blocks.BLUE_WOOL, Blocks.PRISMARINE_BRICKS, Blocks.DARK_PRISMARINE, Blocks.SEA_LANTERN,
                                Blocks.BLUE_ICE, Rank.SHADE, 16, 30),
                        // Amber: warm sandstone veined with gold.
                        new Theme(new net.minecraft.block.Block[]{Blocks.CUT_RED_SANDSTONE, Blocks.CUT_RED_SANDSTONE, Blocks.CUT_RED_SANDSTONE, Blocks.CUT_RED_SANDSTONE, Blocks.RED_SANDSTONE,
                                Blocks.RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, Blocks.CUT_RED_SANDSTONE, Blocks.CHISELED_RED_SANDSTONE},
                                Blocks.HONEYCOMB_BLOCK, Blocks.ORANGE_STAINED_GLASS, Blocks.YELLOW_WOOL, Blocks.SMOOTH_RED_SANDSTONE, Blocks.CUT_RED_SANDSTONE, Blocks.SHROOMLIGHT,
                                Blocks.HONEYCOMB_BLOCK, Rank.LESSER, 11, 22),
                        // Pearl: white quartz.
                        new Theme(new net.minecraft.block.Block[]{Blocks.QUARTZ_BRICKS, Blocks.QUARTZ_BRICKS, Blocks.QUARTZ_BRICKS, Blocks.QUARTZ_BRICKS, Blocks.QUARTZ_BRICKS,
                                Blocks.SMOOTH_QUARTZ, Blocks.SMOOTH_QUARTZ, Blocks.CALCITE, Blocks.CALCITE, Blocks.DIORITE},
                                Blocks.CHISELED_QUARTZ_BLOCK, Blocks.WHITE_STAINED_GLASS, Blocks.WHITE_WOOL, Blocks.SMOOTH_QUARTZ, Blocks.QUARTZ_BRICKS, Blocks.PEARLESCENT_FROGLIGHT,
                                Blocks.QUARTZ_BLOCK, Rank.LESSER, 15, 30),
                        // Onyx: obsidian and black slate.
                        new Theme(new net.minecraft.block.Block[]{Blocks.OBSIDIAN, Blocks.OBSIDIAN, Blocks.OBSIDIAN, Blocks.OBSIDIAN, Blocks.DEEPSLATE_TILES, Blocks.DEEPSLATE_TILES,
                                Blocks.DEEPSLATE_TILES, Blocks.POLISHED_BLACKSTONE, Blocks.CRYING_OBSIDIAN, Blocks.CRACKED_DEEPSLATE_TILES},
                                Blocks.POLISHED_DEEPSLATE, Blocks.BLACK_STAINED_GLASS, Blocks.BLACK_WOOL, Blocks.DEEPSLATE_TILES, Blocks.POLISHED_BLACKSTONE, PsychoNether.DEMON_LANTERN,
                                Blocks.OBSIDIAN, Rank.SHADE, 14, 28),
                        // Crimson: red brick the colour of blood.
                        new Theme(new net.minecraft.block.Block[]{Blocks.RED_NETHER_BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.RED_NETHER_BRICKS,
                                Blocks.RED_NETHER_BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.NETHER_WART_BLOCK},
                                Blocks.NETHER_WART_BLOCK, Blocks.RED_STAINED_GLASS, Blocks.RED_WOOL, Blocks.POLISHED_BLACKSTONE, Blocks.RED_NETHER_BRICKS, Blocks.SHROOMLIGHT,
                                Blocks.RED_NETHER_BRICKS, Rank.GREATER, 16, 32)};
            }
            return themes[Math.floorMod(colour, themes.length)];
        }

        /** Which colour a structure's kind ("castle_violet"...) is for, or -1. */
        public static int colourOf(String kind) {
            for (int i = 0; i < Rank.COLOURS.length; i++) {
                if (kind.equals("castle_" + Rank.COLOURS[i].id.substring("primordial_".length()))) {
                    return i;
                }
            }
            return -1;
        }

        Castle(int cx, int cy, int cz, int colour) {
            super(CASTLE, cx, cy, cz, new BlockBox(cx - HALF, cy - 6, cz - HALF, cx + HALF, cy + TOP, cz + HALF));
            this.colour = colour;
        }

        public Castle(NbtCompound nbt) {
            super(CASTLE, nbt);
            colour = Math.floorMod(nbt.getInt("colour"), Rank.COLOURS.length);
        }

        @Override
        protected void writeNbt(StructureContext context, NbtCompound nbt) {
            super.writeNbt(context, nbt);
            nbt.putInt("colour", colour);
        }

        private BlockState stone(Theme t, int dx, int y, int dz) {
            return t.stone[hash(cx + dx, cy + y, cz + dz) % t.stone.length].getDefaultState();
        }

        /** A solid box of the castle's stone. */
        private void wall(StructureWorldAccess world, BlockBox box, Theme t, int x0, int y0, int z0, int x1, int y1, int z1) {
            for (int dx = Math.max(x0, box.getMinX() - cx); dx <= Math.min(x1, box.getMaxX() - cx); dx++) {
                for (int dz = Math.max(z0, box.getMinZ() - cz); dz <= Math.min(z1, box.getMaxZ() - cz); dz++) {
                    for (int y = y0; y <= y1; y++) {
                        world.setBlockState(new BlockPos(cx + dx, cy + y, cz + dz), stone(t, dx, y, dz), 2);
                    }
                }
            }
        }

        /**
         * A square tower standing on (or, with a base above the ground, over) the given footprint: hollow, with
         * trimmed corners, a window in the middle of each side, battlements, and a pointed roof with a light on its tip.
         */
        private void tower(StructureWorldAccess world, BlockBox box, Theme t, int x0, int z0, int x1, int z1, int base, int tall) {
            int mx = (x0 + x1) / 2, mz = (z0 + z1) / 2, top = base + tall;
            for (int dx = x0; dx <= x1; dx++) {
                for (int dz = z0; dz <= z1; dz++) {
                    boolean ex = dx == x0 || dx == x1, ez = dz == z0 || dz == z1, edge = ex || ez;
                    for (int y = base; y <= top + 1; y++) {
                        BlockState state;
                        if (y == top + 1) {
                            state = edge && ((dx + dz) & 1) == 0 ? stone(t, dx, y, dz) : Blocks.AIR.getDefaultState();
                        } else if (y == top) {
                            state = stone(t, dx, y, dz);
                        } else if (ex && ez) {
                            state = t.trim.getDefaultState();
                        } else if (edge) {
                            boolean window = (dx == mx || dz == mz) && (y - base) >= 5 && (y - base) % 5 <= 1 && y < top - 1;
                            state = window ? t.glass.getDefaultState() : stone(t, dx, y, dz);
                        } else {
                            state = Blocks.AIR.getDefaultState();
                        }
                        put(world, box, dx, y, dz, state);
                    }
                }
            }
            int r = (x1 - x0) / 2 - 1;
            for (int k = 0; r - k >= 0; k++) {
                fill(world, box, mx - (r - k), top + 1 + k, mz - (r - k), mx + (r - k), top + 1 + k, mz + (r - k), t.spire.getDefaultState());
            }
            put(world, box, mx, top + r + 2, mz, t.light.getDefaultState());
            put(world, box, mx, top - 1, mz, Blocks.SOUL_LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            Theme t = theme(colour);
            BlockState air = Blocks.AIR.getDefaultState(), trim = t.trim.getDefaultState(), glass = t.glass.getDefaultState(), cloth = t.cloth.getDefaultState(),
                    light = t.light.getDefaultState(), path = t.path.getDefaultState(), floor = t.floor.getDefaultState();
            // The ground it stands on, and the hall of air it stands in.
            for (int x = Math.max(cx - HALF, box.getMinX()); x <= Math.min(cx + HALF, box.getMaxX()); x++) {
                for (int z = Math.max(cz - HALF, box.getMinZ()); z <= Math.min(cz + HALF, box.getMaxZ()); z++) {
                    int dx = x - cx, dz = z - cz;
                    for (int y = -6; y <= TOP; y++) {
                        BlockState state = y < -1 ? PsychoNether.ABYSS_STONE.getDefaultState()
                                : y == -1 ? (Math.abs(dx) <= 1 && dz > -3 ? path : floor) : air;
                        world.setBlockState(new BlockPos(x, cy + y, z), state, 2);
                    }
                }
            }
            // The curtain wall: two blocks thick, the inner one a step lower so that there is a walk along the top behind the battlements.
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    int ring = Math.max(Math.abs(dx), Math.abs(dz));
                    if (ring < HALF - 1) {
                        continue;
                    }
                    boolean outer = ring == HALF, gate = dz >= HALF - 1 && Math.abs(dx) <= 1;
                    for (int y = 0; y <= (outer ? 8 : 6); y++) {
                        if (gate && y <= 3) {
                            continue;
                        }
                        if (y == 8 && ((dx + dz) & 1) != 0) {
                            continue;
                        }
                        // (a lamp set into the wall every sixth block, to light the wall walk and the yard below it)
                        put(world, box, dx, y, dz, y == 7 && outer && Math.floorMod(dx + dz, 6) == 0 ? light : y == 7 || (gate && y == 4) ? trim : stone(t, dx, y, dz));
                    }
                }
            }
            // A tower at each corner. The two by the gate are nests of demons; the two behind the keep hold a chest each.
            for (int sx : new int[]{-1, 1}) {
                for (int sz : new int[]{-1, 1}) {
                    tower(world, box, t, Math.min(sx * HALF, sx * (HALF - 6)), Math.min(sz * HALF, sz * (HALF - 6)), Math.max(sx * HALF, sx * (HALF - 6)), Math.max(sz * HALF, sz * (HALF - 6)), 0, t.tower);
                    fill(world, box, sx * (HALF - 6), 0, sz * (HALF - 3), sx * (HALF - 6), 1, sz * (HALF - 3), air);   // its door, on the side that faces the yard
                    int tx = cx + sx * (HALF - 3), tz = cz + sz * (HALF - 3);
                    if (sz > 0) {
                        spawner(world, box, random, tx, cy + 1, tz, sx > 0 ? t.minion : Rank.IMP);
                    } else {
                        chest(world, box, random, tx, cy, tz, "chests/demon_tower");
                    }
                }
            }
            // The gatehouse: a turret either side of the gate and a roofed passage between them.
            tower(world, box, t, -7, HALF - 4, -3, HALF, 0, 10);
            tower(world, box, t, 3, HALF - 4, 7, HALF, 0, 10);
            wall(world, box, t, -2, 4, HALF - 4, 2, 5, HALF);
            fill(world, box, -2, 0, HALF - 4, 2, 3, HALF - 2, air);
            put(world, box, 0, 3, HALF - 3, Blocks.SOUL_LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
            for (int dx = -2; dx <= 2; dx += 2) {
                put(world, box, dx, 6, HALF, stone(t, dx, 6, HALF));
                put(world, box, dx, 6, HALF - 4, stone(t, dx, 6, HALF - 4));
            }
            // The keep: the throne hall below, the treasury above it, battlements, and a spire.
            int z0 = -HALF + 3, z1 = -2, kx = 9;
            for (int dx = -kx; dx <= kx; dx++) {
                for (int dz = z0; dz <= z1; dz++) {
                    boolean ex = Math.abs(dx) == kx, ez = dz == z0 || dz == z1, edge = ex || ez;
                    for (int y = 0; y <= ROOF + 1; y++) {
                        BlockState state;
                        if (y == ROOF + 1) {
                            state = edge && ((dx + dz) & 1) == 0 ? stone(t, dx, y, dz) : air;
                        } else if (edge && (y == ROOF || y == HALL)) {
                            state = trim;   // a band of the colour's own stone round the keep at each floor
                        } else if (y == ROOF) {
                            state = stone(t, dx, y, dz);
                        } else if (y == HALL) {
                            state = ((dx + dz) & 1) == 0 ? floor : path;
                        } else if (ex && ez) {
                            state = trim;
                        } else if (edge) {
                            boolean window = ((ex && Math.floorMod(dz, 4) == 1) || (dz == z1 && Math.abs(dx) == 6)) && ((y >= 3 && y <= 6) || (y >= 11 && y <= 13));
                            boolean banner = dz == z1 && Math.abs(dx) == 3 && y >= 5 && y <= 8;
                            state = window ? glass : banner ? cloth : stone(t, dx, y, dz);
                        } else {
                            state = air;
                        }
                        put(world, box, dx, y, dz, state);
                    }
                }
            }
            fill(world, box, -1, 0, z1, 1, 3, z1, air);                 // the great door
            fill(world, box, -2, 4, z1, 2, 4, z1, trim);
            put(world, box, -2, 5, z1, light);
            put(world, box, 2, 5, z1, light);
            for (int dz = 4; dz <= 16; dz += 6) {                       // lamp posts up the path from the gate
                for (int sx : new int[]{-1, 1}) {
                    fill(world, box, sx * 3, 0, dz, sx * 3, 1, dz, trim);
                    put(world, box, sx * 3, 2, dz, light);
                }
            }
            fill(world, box, -1, -1, z0 + 5, 1, -1, z1 + 2, cloth);     // a carpet up the hall, set into the floor
            fill(world, box, -3, 0, z0 + 1, 3, 0, z0 + 3, trim);        // the dais, and the throne on it
            fill(world, box, -1, 1, z0 + 1, 1, 5, z0 + 1, cloth);
            put(world, box, 0, 1, z0 + 2, (colour == 4 ? Blocks.QUARTZ_STAIRS : Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS).getDefaultState().with(net.minecraft.block.StairsBlock.FACING, Direction.SOUTH));
            put(world, box, -3, 1, z0 + 1, light);
            put(world, box, 3, 1, z0 + 1, light);
            for (int dz = z0 + 5; dz <= z1 - 3; dz += 4) {              // two rows of pillars down the hall
                for (int sx : new int[]{-1, 1}) {
                    fill(world, box, sx * 5, 0, dz, sx * 5, HALL - 2, dz, trim);
                    put(world, box, sx * 5, HALL - 1, dz, light);
                }
            }
            for (int y = 0; y <= HALL; y++) {                           // the ladder to the treasury, in the corner behind the throne
                put(world, box, kx - 1, y, z0 + 1, Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.WEST));
            }
            for (int dx = -2; dx <= 2; dx += 2) {
                chest(world, box, random, cx + dx, cy + HALL + 1, cz + z0 + 2, "chests/sanctum_treasure");
            }
            for (int[] at : new int[][]{{-7, z0 + 2}, {7, z1 - 2}, {-7, z1 - 2}}) {
                put(world, box, at[0], HALL + 1, at[1], Blocks.GILDED_BLACKSTONE.getDefaultState());
                put(world, box, at[0], HALL + 2, at[1], light);
            }
            spawner(world, box, random, cx, cy + HALL + 2, cz + (z0 + z1) / 2, t.minion);
            tower(world, box, t, -3, (z0 + z1) / 2 - 3, 3, (z0 + z1) / 2 + 3, ROOF, t.keep - ROOF);
            // Its master, in the middle of the hall, and two Greater Demons at the door.
            demon(world, box, cx, cy, cz + (z0 + z1) / 2, Rank.COLOURS[colour]);
            demon(world, box, cx - 3, cy, cz + z1 - 3, Rank.GREATER);
            demon(world, box, cx + 3, cy, cz + z1 - 3, Rank.GREATER);
            // The courtyard, which every colour keeps in its own way.
            yard(world, box, t);
            for (int[] at : new int[][]{{-9, 16}, {9, 16}, {-3, 1}, {3, 1}}) {
                demon(world, box, cx + at[0], cy, cz + at[1], t.minion == Rank.GREATER ? Rank.LESSER : t.minion);
            }
        }

        private void yard(StructureWorldAccess world, BlockBox box, Theme t) {
            BlockState trim = t.trim.getDefaultState(), light = t.light.getDefaultState();
            for (int sx : new int[]{-1, 1}) {
                switch (colour) {
                    case 0 -> {   // Violet: a garden of aura crystals.
                        for (int dz = 4; dz <= 14; dz += 5) {
                            for (int dx : new int[]{6, 11}) {
                                put(world, box, sx * dx, -1, dz, Blocks.CRYING_OBSIDIAN.getDefaultState());
                                pillar(world, box, cx + sx * dx, cy, cz + dz, 2 + hash(sx * dx, 7, dz) % 4);
                            }
                        }
                    }
                    case 1 -> {   // Verdant: an overgrown garden under a great fungus.
                        fill(world, box, Math.min(sx * 5, sx * 13), -1, 3, Math.max(sx * 5, sx * 13), -1, 14, Blocks.WARPED_NYLIUM.getDefaultState());
                        for (int dx = 5; dx <= 13; dx++) {
                            for (int dz = 3; dz <= 14; dz++) {
                                int h = hash(sx * dx, 3, dz) % 7;
                                if (h < 3) {
                                    put(world, box, sx * dx, 0, dz, (h == 0 ? Blocks.WARPED_FUNGUS : h == 1 ? Blocks.WARPED_ROOTS : Blocks.NETHER_SPROUTS).getDefaultState());
                                }
                            }
                        }
                        fill(world, box, sx * 9, 0, 8, sx * 9, 5, 8, Blocks.WARPED_STEM.getDefaultState());
                        fill(world, box, sx * 9 - 2, 6, 6, sx * 9 + 2, 6, 10, trim);
                        fill(world, box, sx * 9 - 1, 7, 7, sx * 9 + 1, 7, 9, trim);
                        put(world, box, sx * 9, 5, 9, light);
                    }
                    case 2 -> {   // Azure: a floor of ice, and pillars of spirit crystal.
                        fill(world, box, Math.min(sx * 5, sx * 13), -1, 3, Math.max(sx * 5, sx * 13), -1, 14, Blocks.BLUE_ICE.getDefaultState());
                        for (int[] at : new int[][]{{6, 4}, {6, 9}, {6, 14}, {11, 6}, {11, 12}}) {
                            for (int y = 0, tall = 3 + hash(sx * at[0], 5, at[1]) % 4; y < tall; y++) {
                                put(world, box, sx * at[0], y, at[1], PsychoNether.SPIRIT_CRYSTAL.getDefaultState());
                            }
                        }
                    }
                    case 3 -> {   // Amber: pools of lava, rimmed with honeycomb.
                        fill(world, box, Math.min(sx * 6, sx * 12), -1, 5, Math.max(sx * 6, sx * 12), -1, 11, trim);
                        fill(world, box, Math.min(sx * 7, sx * 11), -1, 6, Math.max(sx * 7, sx * 11), -1, 10, Blocks.LAVA.getDefaultState());
                        put(world, box, sx * 9, -1, 8, Blocks.MAGMA_BLOCK.getDefaultState());
                    }
                    case 4 -> {   // Pearl: a colonnade of white pillars.
                        for (int dz = 3; dz <= 15; dz += 4) {
                            for (int dx : new int[]{4, 10}) {
                                fill(world, box, sx * dx, 0, dz, sx * dx, 5, dz, Blocks.QUARTZ_PILLAR.getDefaultState());
                                put(world, box, sx * dx, 6, dz, light);
                            }
                        }
                    }
                    case 5 -> {   // Onyx: braziers of soul fire and columns of basalt.
                        for (int dz : new int[]{4, 11}) {
                            for (int dx : new int[]{6, 11}) {
                                fill(world, box, sx * dx, 0, dz, sx * dx, 1, dz, Blocks.OBSIDIAN.getDefaultState());
                                put(world, box, sx * dx, 2, dz, Blocks.SOUL_SOIL.getDefaultState());
                                put(world, box, sx * dx, 3, dz, Blocks.SOUL_FIRE.getDefaultState());
                            }
                        }
                        fill(world, box, sx * 13, 0, 7, sx * 13, 6, 7, Blocks.POLISHED_BASALT.getDefaultState());
                    }
                    default -> {  // Crimson: a moat of lava across the yard, with one bridge.
                        fill(world, box, Math.min(sx * 3, sx * (HALF - 2)), -1, 6, Math.max(sx * 3, sx * (HALF - 2)), -1, 7, Blocks.LAVA.getDefaultState());
                        fill(world, box, Math.min(sx * 5, sx * 12), 0, 11, Math.max(sx * 5, sx * 12), 0, 11, trim);
                        put(world, box, sx * 6, 0, 3, Blocks.NETHERRACK.getDefaultState());
                        put(world, box, sx * 6, 1, 3, Blocks.FIRE.getDefaultState());
                    }
                }
            }
        }
    }
}
