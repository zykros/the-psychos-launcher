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
    public static StructurePieceType TOWER, SANCTUM;

    private Worldgen() {}

    public static void register() {
        Registry.register(Registries.FEATURE, PsychoNether.id("aura_crystals"), new Crystals());
        Registry.register(Registries.FEATURE, PsychoNether.id("abyss_spire"), new Spire());
        Registry.register(Registries.FEATURE, PsychoNether.id("bone_ribs"), new Ribs());
        STRUCTURE = Registry.register(Registries.STRUCTURE_TYPE, PsychoNether.id("coded"), () -> Coded.CODEC);
        TOWER = Registry.register(Registries.STRUCTURE_PIECE, PsychoNether.id("tower"), (StructurePieceType.Simple) Tower::new);
        SANCTUM = Registry.register(Registries.STRUCTURE_PIECE, PsychoNether.id("sanctum"), (StructurePieceType.Simple) Sanctum::new);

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
                            collector -> collector.addPiece("sanctum".equals(kind) ? new Sanctum(x, floor, z) : new Tower(x, floor, z))));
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
}
