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
    public static StructurePieceType TOWER, SANCTUM, CAPITAL, ROOST;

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
            BlockPos floor = floorBelow(world, ctx.getOrigin(), 14);
            if (floor == null) {
                return false;
            }
            BlockState crystal = PsychoNether.AURA_CRYSTAL.getDefaultState();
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
            int top = Math.min(110, ctx.world().getTopY() - 20);
            // The lowest open floor above the lava sea with headroom over it.
            for (int y = 34; y < top; y++) {
                if (!column.getState(y).isAir() || column.getState(y - 1).isAir() || !column.getState(y - 1).getFluidState().isEmpty()) {
                    continue;
                }
                boolean room = true;
                for (int up = 1; up <= 7 && room; up++) {
                    room = column.getState(y + up).isAir();
                }
                if (room) {
                    int floor = y;
                    return Optional.of(new StructurePosition(new BlockPos(x, floor, z),
                            collector -> collector.addPiece(switch (kind) {
                                case "sanctum" -> new Sanctum(x, floor, z);
                                case "capital" -> new Capital(x, floor, z);
                                case "roost" -> new Roost(x, floor, z);
                                default -> new Tower(x, floor, z);
                            })));
                }
            }
            return Optional.empty();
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
     * The Demon Tower: a round keep of black brick, five floors joined by a
     * winding stair, with spawners and chests on the way up and an Arch
     * Demon waiting on the roof. It carries the Demon Core the altar wants.
     */
    public static class Tower extends Built {
        public static final int R = 7, FLOOR = 7, FLOORS = 5, TOP = FLOOR * FLOORS;

        Tower(int cx, int cy, int cz) {
            super(TOWER, cx, cy, cz, new BlockBox(cx - R - 1, cy - 8, cz - R - 1, cx + R + 1, cy + TOP + 6, cz + R + 1));
        }

        public Tower(NbtCompound nbt) {
            super(TOWER, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            int base = cy - 1; // the ground floor is level with the ground outside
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
                    for (int h = 0; h <= TOP + 1; h++) {
                        int y = base + h;
                        BlockState state;
                        if (h == TOP + 1) {   // battlements round the roof
                            state = wall && ((dx + dz) & 1) == 0 ? brick(x, y, z) : Blocks.AIR.getDefaultState();
                        } else if (wall) {
                            boolean gap = (Math.abs(dx) <= 1 && Math.abs(dz) >= R - 1) || (Math.abs(dz) <= 1 && Math.abs(dx) >= R - 1);
                            int up = h % FLOOR;
                            if (gap && h >= 1 && h <= 3 && Math.abs(dx) <= 1) {
                                state = Blocks.AIR.getDefaultState();   // doors, north and south
                            } else if (gap && h > FLOOR && h < TOP && (up == 3 || up == 4)) {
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
                for (int h = 1; h <= TOP; h++) {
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
            for (int f = 0; f < FLOORS; f++) {
                int y = base + f * FLOOR;
                for (int[] at : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
                    lantern(world, box, cx + at[0], y + FLOOR - 1, cz + at[1]);
                }
                if (f == 1 || f == 3) {
                    spawner(world, box, random, cx, y + 2, cz, f == 1 ? Rank.IMP : Rank.LESSER);
                }
                if (f == 2 || f == 4) {
                    chest(world, box, random, cx, y + 1, cz, "chests/demon_tower");
                    pillar(world, box, cx + 2, y + 1, cz + 2, 2);
                    pillar(world, box, cx - 2, y + 1, cz - 2, 2);
                }
                if (f == 4) {
                    spawner(world, box, random, cx + 2, y + 2, cz - 2, Rank.GREATER);
                }
            }
            set(world, box, cx, base + 1, cz, Blocks.SOUL_CAMPFIRE.getDefaultState());
            int roof = base + TOP;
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

        private void fill(StructureWorldAccess world, BlockBox box, int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
            for (int x = Math.max(cx + x0, box.getMinX()); x <= Math.min(cx + x1, box.getMaxX()); x++) {
                for (int z = Math.max(cz + z0, box.getMinZ()); z <= Math.min(cz + z1, box.getMaxZ()); z++) {
                    for (int y = y0; y <= y1; y++) {
                        world.setBlockState(new BlockPos(x, cy + y, z), state == null ? brick(x, cy + y, z) : state, 2);
                    }
                }
            }
        }

        private void put(StructureWorldAccess world, BlockBox box, int dx, int dy, int dz, BlockState state) {
            set(world, box, cx + dx, cy + dy, cz + dz, state);
        }

        /**
         * A proper house: a brick ground floor between timber corner posts, a real door, windows, a floor lamp, a
         * barrel and a workbench inside, and a pitched roof of nether-wood stairs with an overhang. With two
         * storeys, the upper one is timber, reached by a ladder.
         */
        private void house(StructureWorldAccess world, BlockBox box, int x0, int z0, int x1, int z1, int storeys, Direction door, boolean crimson) {
            BlockState air = Blocks.AIR.getDefaultState();
            BlockState planks = (crimson ? Blocks.CRIMSON_PLANKS : Blocks.WARPED_PLANKS).getDefaultState();
            BlockState stem = (crimson ? Blocks.STRIPPED_CRIMSON_STEM : Blocks.STRIPPED_WARPED_STEM).getDefaultState();
            BlockState stairs = (crimson ? Blocks.CRIMSON_STAIRS : Blocks.WARPED_STAIRS).getDefaultState();
            BlockState glass = Blocks.PURPLE_STAINED_GLASS.getDefaultState();
            int top = storeys * 4, mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
            fill(world, box, x0, 0, z0, x1, 3, z1, null);
            if (storeys > 1) {
                fill(world, box, x0, 4, z0, x1, top - 1, z1, planks);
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
        private void shop(StructureWorldAccess world, BlockBox box, int x0, int z0, int x1, int z1, boolean crimson, BlockState awning) {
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

        private void citizen(StructureWorldAccess world, BlockBox box, int dx, int dz, int job) {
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

        Roost(int cx, int cy, int cz) {
            super(ROOST, cx, cy, cz, new BlockBox(cx - 8, cy - 6, cz - 8, cx + 8, cy + TALL + 4, cz + 8));
        }

        public Roost(NbtCompound nbt) {
            super(ROOST, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            for (int dx = -7; dx <= 7; dx++) {
                for (int dz = -7; dz <= 7; dz++) {
                    int d2 = dx * dx + dz * dz, x = cx + dx, z = cz + dz;
                    for (int y = -6; y <= TALL + 3; y++) {
                        BlockState state = null;
                        if (y < TALL) {   // the pillar, wider at the foot
                            double r = 2.5 + Math.max(0, 4 - y) * 0.5;
                            if (d2 <= r * r) {
                                int h = hash(x, y, z) % 10;
                                state = (h < 5 ? Blocks.BLACKSTONE : h < 8 ? Blocks.BASALT : PsychoNether.ABYSS_STONE).getDefaultState();
                            } else if (y >= 0 && d2 <= 49) {
                                state = Blocks.AIR.getDefaultState();
                            }
                        } else if (y == TALL) {   // the nest's floor
                            state = d2 <= 40 ? (hash(x, y, z) % 6 == 0 ? Blocks.GOLD_BLOCK : Blocks.BLACKSTONE).getDefaultState() : null;
                        } else if (d2 <= 49) {
                            state = y == TALL + 1 && d2 > 30 ? Blocks.BONE_BLOCK.getDefaultState() : Blocks.AIR.getDefaultState();   // a rim of bones
                        }
                        if (state != null) {
                            set(world, box, x, cy + y, z, state);
                        }
                    }
                }
            }
            chest(world, box, random, cx + 2, cy + TALL + 1, cz, "chests/sanctum_treasure");
            chest(world, box, random, cx - 2, cy + TALL + 1, cz, "chests/sanctum_treasure");
            set(world, box, cx, cy + TALL + 1, cz, Blocks.DRAGON_EGG.getDefaultState());
            BlockPos above = new BlockPos(cx, cy + TALL + 8, cz);
            if (box.contains(above)) {
                DragonEntity dragon = PsychoNether.DRAGON.create(world.toServerWorld());
                if (dragon != null) {
                    dragon.refreshPositionAndAngles(cx + 0.5, cy + TALL + 8, cz + 0.5, 0, 0);
                    dragon.initialize(world, world.getLocalDifficulty(above), SpawnReason.STRUCTURE, null);
                    world.spawnEntityAndPassengers(dragon);
                }
            }
        }
    }
}
