package zavi.livingworld;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureType;

import java.util.Optional;

import static zavi.livingworld.FolkEntity.Job;
import static zavi.livingworld.FolkEntity.Look;

/**
 * The places of the world, each built block by block in code (so there
 * are no structure files to edit): the Stormwood Federation's capital,
 * the town of Brightmoor with its guild hall, the gate and great hall of
 * Ironhold under the mountain, the Horde's war camps, and travellers'
 * camps by the wayside. Where each may stand is in its data file; here a
 * spot is only taken if it is dry land and level enough to build on.
 */
public final class Worldgen {
    public static StructureType<Coded> STRUCTURE;
    public static StructurePieceType CAPITAL, TOWN, HOLD, CAMP, WAYSIDE, CITADEL, CATHEDRAL, GROVE, DEN, GATE, DUNGEON;
    /** Every kind of place, as its data file names it. */
    public static final String[] KINDS = {"capital", "town", "hold", "camp", "wayside", "citadel", "cathedral", "grove", "den", "gate", "dungeon"};

    private Worldgen() {}

    public static void register() {
        STRUCTURE = Registry.register(Registries.STRUCTURE_TYPE, LivingWorld.id("coded"), () -> Coded.CODEC);
        CAPITAL = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("capital"), (StructurePieceType.Simple) Capital::new);
        TOWN = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("town"), (StructurePieceType.Simple) Town::new);
        HOLD = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("hold"), (StructurePieceType.Simple) Hold::new);
        CAMP = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("camp"), (StructurePieceType.Simple) Camp::new);
        WAYSIDE = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("wayside"), (StructurePieceType.Simple) Wayside::new);
        CITADEL = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("citadel"), (StructurePieceType.Simple) Places.Citadel::new);
        CATHEDRAL = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("cathedral"), (StructurePieceType.Simple) Places.Cathedral::new);
        GROVE = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("grove"), (StructurePieceType.Simple) Places.Grove::new);
        DEN = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("den"), (StructurePieceType.Simple) Places.Den::new);
        GATE = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("gate"), (StructurePieceType.Simple) Gate::new);
        DUNGEON = Registry.register(Registries.STRUCTURE_PIECE, LivingWorld.id("dungeon"), (StructurePieceType.Simple) Ruin::new);
    }

    /** How far a place reaches from its middle, and how uneven the ground under it may be. */
    public static int half(String kind) {
        return switch (kind) {
            case "capital" -> Capital.HALF;
            case "town" -> Town.HALF;
            case "hold" -> 8;
            case "camp" -> Camp.HALF;
            case "citadel" -> Places.Citadel.HALF;
            case "cathedral" -> Places.Cathedral.HALF;
            case "grove" -> Places.Grove.HALF;
            case "den" -> Places.Den.HALF;
            default -> Wayside.HALF;
        };
    }

    public static int unevenness(String kind) {
        return switch (kind) {
            case "capital", "town", "citadel", "cathedral", "grove", "den" -> 12;
            case "hold" -> 60;
            case "camp" -> 8;
            default -> 5;
        };
    }

    /**
     * Builds a place outright, with its middle at a given spot, whatever the ground is like there. The tests and the
     * picture run use it (the test server's world is flat and too shallow for Ironhold to be dug by the game itself).
     */
    public static Built raise(net.minecraft.server.world.ServerWorld world, String kind, int x, int y, int z) {
        long seed = world.getRandom().nextLong();
        Built piece = piece(kind, x, y, z, seed);
        BlockBox box = piece.getBoundingBox();
        for (int cx = box.getMinX() >> 4; cx <= box.getMaxX() >> 4; cx++) {
            for (int cz = box.getMinZ() >> 4; cz <= box.getMaxZ() >> 4; cz++) {
                world.getChunk(cx, cz);
            }
        }
        piece.generate(world, world.getStructureAccessor(), world.getChunkManager().getChunkGenerator(), world.getRandom(), box, new ChunkPos(x >> 4, z >> 4), new BlockPos(x, y, z));
        return piece;
    }

    static Built piece(String kind, int x, int y, int z, long seed) {
        return switch (kind) {
            case "capital" -> new Capital(x, y, z, seed);
            case "town" -> new Town(x, y, z, seed);
            case "hold" -> new Hold(x, y, z, seed);
            case "camp" -> new Camp(x, y, z, seed);
            case "citadel" -> new Places.Citadel(x, y, z, seed);
            case "cathedral" -> new Places.Cathedral(x, y, z, seed);
            case "grove" -> new Places.Grove(x, y, z, seed);
            case "den" -> new Places.Den(x, y, z, seed);
            case "gate" -> new Gate(x, y, z, seed);
            case "dungeon" -> new Ruin(x, y, z, seed);
            default -> new Wayside(x, y, z, seed);
        };
    }

    /** A place made in code. Which one is in its data file. */
    public static class Coded extends Structure {
        public static final MapCodec<Coded> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(configCodecBuilder(i),
                Codec.STRING.fieldOf("kind").forGetter(s -> s.kind)).apply(i, Coded::new));
        private final String kind;
        /** Why spots were refused or taken, counted since the game started: water, too uneven, too shallow, taken. (For the picture run's log.) */
        public static final java.util.concurrent.atomic.AtomicIntegerArray TALLY = new java.util.concurrent.atomic.AtomicIntegerArray(4);

        /** Set by the picture run only: which biome each good spot lay in. */
        public static java.util.Map<String, Integer> SEEN;

        public String kind() {
            return kind;
        }

        public Coded(Config config, String kind) {
            super(config);
            this.kind = kind;
        }

        @Override
        protected Optional<StructurePosition> getStructurePosition(Context ctx) {
            ChunkPos chunk = ctx.chunkPos();
            int x = chunk.getCenterX(), z = chunk.getCenterZ(), half = half(kind);
            // No war camp where a new world's players first set foot (the middle of the world, give or take).
            if ("camp".equals(kind) && (long) x * x + (long) z * z < 400L * 400L) {
                return Optional.empty();
            }
            int sea = ctx.chunkGenerator().getSeaLevel();
            int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE, sum = 0, n = 0, wet = 0;
            for (int sx = -1; sx <= 1; sx++) {
                for (int sz = -1; sz <= 1; sz++) {
                    int h = ctx.chunkGenerator().getHeight(x + sx * half, z + sz * half, Heightmap.Type.WORLD_SURFACE_WG, ctx.world(), ctx.noiseConfig());
                    if (h <= sea) {
                        wet++;   // water here (a river's bend, a pond, the shore)
                        continue;
                    }
                    lowest = Math.min(lowest, h);
                    highest = Math.max(highest, h);
                    sum += h;
                    n++;
                }
            }
            int centre = ctx.chunkGenerator().getHeight(x, z, Heightmap.Type.WORLD_SURFACE_WG, ctx.world(), ctx.noiseConfig());
            // Never in the water: the middle must be dry land, and at most two of the eight points round it may touch a bank (its walls are then
            // footed down to the bed). A camp or a hold's gate is small enough to ask for dry land everywhere.
            if (centre <= sea || wet > (half >= 20 ? 2 : 0)) {
                TALLY.incrementAndGet(0);
                return Optional.empty();
            }
            // And never on ground too broken to build on.
            if (highest - lowest > unevenness(kind)) {
                TALLY.incrementAndGet(1);
                return Optional.empty();
            }
            int y = "hold".equals(kind) ? centre : Math.max(sea + 1, Math.round(sum / (float) n));
            // Ironhold is dug under high ground: hills and mountains, wherever they are.
            if ("hold".equals(kind) && (y < sea + 27 || y - Hold.DEPTH - 6 < ctx.chunkGenerator().getMinimumY() + 8)) {
                TALLY.incrementAndGet(2);
                return Optional.empty();
            }
            TALLY.incrementAndGet(3);
            if (SEEN != null) {
                String biome = ctx.biomeSource().getBiome(x >> 2, y >> 2, z >> 2, ctx.noiseConfig().getMultiNoiseSampler()).getKey().map(k -> k.getValue().getPath()).orElse("?");
                SEEN.merge(kind + " " + biome + (ctx.biomePredicate().test(ctx.biomeSource().getBiome(x >> 2, y >> 2, z >> 2, ctx.noiseConfig().getMultiNoiseSampler())) ? " (allowed)" : ""), 1, Integer::sum);
            }
            long seed = ctx.random().nextLong();
            return Optional.of(new StructurePosition(new BlockPos(x, y, z), collector -> collector.addPiece(piece(kind, x, y, z, seed))));
        }

        @Override
        public StructureType<?> getType() {
            return STRUCTURE;
        }
    }

    private static BlockState stairs(BlockState s, Direction facing) {
        return s.with(StairsBlock.FACING, facing);
    }

    private static BlockState hanging(BlockState lantern) {
        return lantern.with(LanternBlock.HANGING, true);
    }

    // =====================================================================================================
    /**
     * The capital of the Stormwood Federation: a walled town of white plaster and dark tile under blossom
     * trees, built by monsters of every kind. Four gates under red beams, a watchtower at each corner, a
     * square with a statue of a slime, and round it: the council hall, the warriors' hall and its training
     * yard, a smithy, a house of study, a row of shops, an eating house, an inn, a guest house for envoys,
     * a public bath, the goblins' houses and the orcs' fields.
     */
    public static class Capital extends Built {
        public static final int HALF = 34;
        static final Palette HOUSE = new Palette(Blocks.STONE_BRICKS.getDefaultState(), Blocks.WHITE_CONCRETE.getDefaultState(), Blocks.STRIPPED_DARK_OAK_LOG.getDefaultState(),
                Blocks.DEEPSLATE_TILE_STAIRS.getDefaultState(), Blocks.DEEPSLATE_TILES.getDefaultState(), Blocks.SPRUCE_PLANKS.getDefaultState(),
                Blocks.SPRUCE_DOOR.getDefaultState(), Blocks.WHITE_STAINED_GLASS.getDefaultState(), Blocks.LANTERN.getDefaultState());

        Capital(int cx, int cy, int cz, long seed) {
            super(CAPITAL, cx, cy, cz, seed, new BlockBox(cx - HALF, cy, cz - HALF, cx + HALF, cy + 22, cz + HALF));
        }

        public Capital(NbtCompound nbt) {
            super(CAPITAL, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState grass = Blocks.GRASS_BLOCK.getDefaultState(), dirt = Blocks.DIRT.getDefaultState(), stone = Blocks.STONE_BRICKS.getDefaultState();
            BlockState log = Blocks.CHERRY_LOG.getDefaultState(), leaves = Blocks.CHERRY_LEAVES.getDefaultState(), red = Blocks.MANGROVE_PLANKS.getDefaultState();
            BlockState post = Blocks.SPRUCE_FENCE.getDefaultState(), lantern = Blocks.LANTERN.getDefaultState(), tile = Blocks.DEEPSLATE_TILES.getDefaultState();
            BlockPos meet = at(0, 0, 5);
            Faction fed = Faction.FEDERATION;
            // The ground: lawns, two paved avenues that cross at the square, and a lane round the inside of the wall.
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    int ax = Math.abs(dx), az = Math.abs(dz), ring = Math.max(ax, az);
                    boolean avenue = ax <= 2 || az <= 2, square = dx * dx + dz * dz <= 64;
                    BlockState floor = square ? (hash(cx + dx, 0, cz + dz) % 4 == 0 ? Blocks.POLISHED_ANDESITE.getDefaultState() : Blocks.SMOOTH_STONE.getDefaultState())
                            : avenue ? (hash(cx + dx, 0, cz + dz) % 5 == 0 ? Blocks.ANDESITE.getDefaultState() : Blocks.POLISHED_ANDESITE.getDefaultState())
                            : ring == 30 || ring == 31 ? Blocks.DIRT_PATH.getDefaultState() : grass;
                    column(world, box, dx, dz, 21, floor, dirt);
                }
            }
            // The wall: stone below, white plaster above, capped with tile; a gate in the middle of each side under two red beams.
            for (int d = -HALF; d <= HALF; d++) {
                boolean gate = Math.abs(d) <= 2;
                for (int[] at : new int[][]{{d, -HALF}, {d, HALF}, {-HALF, d}, {HALF, d}}) {
                    if (gate) {
                        continue;
                    }
                    put(world, box, at[0], 0, at[1], stone);
                    fill(world, box, at[0], 1, at[1], at[0], 3, at[1], Blocks.WHITE_CONCRETE.getDefaultState());
                    put(world, box, at[0], 4, at[1], Blocks.DEEPSLATE_TILE_SLAB.getDefaultState());
                }
            }
            for (int side = 0; side < 4; side++) {
                for (int d = -5; d <= 5; d++) {
                    int gx = side == 0 ? d : side == 1 ? d : side == 2 ? -HALF : HALF, gz = side == 0 ? -HALF : side == 1 ? HALF : d;
                    if (Math.abs(d) == 3) {
                        fill(world, box, gx, 0, gz, gx, 6, gz, Blocks.MANGROVE_LOG.getDefaultState());
                    }
                    if (Math.abs(d) <= 4) {
                        put(world, box, gx, 5, gz, red);
                    }
                    put(world, box, gx, 7, gz, Math.abs(d) == 5 ? Blocks.DEEPSLATE_TILE_SLAB.getDefaultState() : tile);
                }
            }
            // A watchtower at each corner: four posts, a floor to stand on, a tiled cap and a lantern.
            for (int sx : new int[]{-1, 1}) {
                for (int sz : new int[]{-1, 1}) {
                    int tx = sx * (HALF - 2), tz = sz * (HALF - 2);
                    for (int[] c : new int[][]{{-2, -2}, {-2, 2}, {2, -2}, {2, 2}}) {
                        fill(world, box, tx + c[0], 0, tz + c[1], tx + c[0], 9, tz + c[1], Blocks.STRIPPED_DARK_OAK_LOG.getDefaultState());
                    }
                    fill(world, box, tx - 2, 6, tz - 2, tx + 2, 6, tz + 2, Blocks.SPRUCE_PLANKS.getDefaultState());
                    fill(world, box, tx - 3, 10, tz - 3, tx + 3, 10, tz + 3, Blocks.DEEPSLATE_TILE_SLAB.getDefaultState());
                    fill(world, box, tx - 1, 10, tz - 1, tx + 1, 10, tz + 1, tile);
                    put(world, box, tx, 11, tz, Blocks.DEEPSLATE_TILE_SLAB.getDefaultState());
                    put(world, box, tx, 9, tz, hanging(lantern));
                    for (int y = 0; y <= 6; y++) {
                        put(world, box, tx - sx, y, tz - sz, Blocks.LADDER.getDefaultState().with(net.minecraft.block.LadderBlock.FACING, sz > 0 ? Direction.NORTH : Direction.SOUTH));
                        put(world, box, tx - sx, y, tz, Blocks.STRIPPED_DARK_OAK_LOG.getDefaultState());
                    }
                }
            }
            // The square: a slime in blue glass on a plinth, with a light in its heart, and blossom trees round it.
            fill(world, box, -1, 0, -1, 1, 0, 1, stone);
            fill(world, box, -1, 1, -1, 1, 2, 1, Blocks.LIGHT_BLUE_STAINED_GLASS.getDefaultState());
            put(world, box, 0, 1, 0, Blocks.SEA_LANTERN.getDefaultState());
            put(world, box, 0, 3, 0, Blocks.LIGHT_BLUE_STAINED_GLASS.getDefaultState());
            for (int[] t : new int[][]{{-7, -7}, {7, -7}, {-7, 7}, {7, 7}, {-4, 20}, {4, 28}, {-20, 4}, {20, -4}, {-28, -4}, {28, 4}, {4, -14}, {-4, -14}}) {
                tree(world, box, t[0], t[1], log, leaves);
            }
            for (int d : new int[]{10, 16, 22, 28}) {
                for (int s : new int[]{-1, 1}) {
                    for (int[] at : new int[][]{{3, s * d}, {-3, s * d}, {s * d, 3}, {s * d, -3}}) {
                        if (at[1] < -16 && Math.abs(at[0]) <= 10) {
                            continue;   // the council hall stands here
                        }
                        lamp(world, box, at[0], at[1], post, lantern);
                    }
                }
            }
            put(world, box, 5, 0, 6, LivingWorld.GUILD_BOARD.getDefaultState());   // the guild keeps a board here too

            // North, at the head of the avenue: the council hall, two storeys, with a dais for whoever speaks for the federation.
            house(world, box, -9, -30, 9, -18, 2, Direction.SOUTH, HOUSE);
            fill(world, box, -1, 0, -18, 1, 2, -18, AIR);
            fill(world, box, -8, 4, -29, 8, 4, -23, AIR);   // open to the roof over the dais
            fill(world, box, -3, 0, -28, 3, 0, -26, Blocks.DARK_OAK_PLANKS.getDefaultState());
            fill(world, box, -1, -1, -25, 1, -1, -19, Blocks.RED_WOOL.getDefaultState());
            fill(world, box, -1, 1, -29, 1, 4, -29, Blocks.LIGHT_BLUE_WOOL.getDefaultState());
            put(world, box, 0, 1, -28, stairs(Blocks.DARK_OAK_STAIRS.getDefaultState(), Direction.SOUTH));
            for (int[] c : new int[][]{{-6, -21}, {6, -21}, {-6, -27}, {6, -27}}) {
                fill(world, box, c[0], 0, c[1], c[0], 6, c[1], Blocks.STRIPPED_DARK_OAK_LOG.getDefaultState());
                put(world, box, c[0], 7, c[1], lantern);
            }
            folk(world, box, 0, 1, -27, Look.ONI_GENERAL, Job.LEADER, fed, null, meet);
            folk(world, box, -3, 0, -20, Look.ONI_MAIDEN, Job.HEALER, fed, at(-6, 5, -20), meet);
            folk(world, box, 3, 0, -20, Look.LIZARDFOLK, Job.GUARD, fed, null, meet);

            // North-east: the warriors' hall, and its training yard of sand with targets and straw.
            house(world, box, 14, -29, 26, -21, 1, Direction.SOUTH, HOUSE);
            fill(world, box, 15, 0, -28, 17, 0, -28, Blocks.TARGET.getDefaultState());
            put(world, box, 24, 0, -28, Blocks.GRINDSTONE.getDefaultState());
            fill(world, box, 12, -1, -18, 28, -1, -8, Blocks.SAND.getDefaultState());
            for (int d = 12; d <= 28; d++) {
                if (d != 20) {
                    put(world, box, d, 0, -8, post);
                }
                put(world, box, d, 0, -18, d >= 19 && d <= 21 ? AIR : post);
            }
            for (int d = -18; d <= -8; d++) {
                put(world, box, 12, 0, d, post);
                put(world, box, 28, 0, d, post);
            }
            for (int[] t : new int[][]{{14, -16}, {26, -16}, {14, -10}, {26, -10}}) {
                put(world, box, t[0], 0, t[1], Blocks.HAY_BLOCK.getDefaultState());
                put(world, box, t[0], 1, t[1], Blocks.TARGET.getDefaultState());
            }
            folk(world, box, 20, 0, -13, Look.ONI_WARRIOR, Job.GUARD, fed, at(20, 0, -25), meet);
            folk(world, box, 17, 0, -12, Look.ONI_WARRIOR, Job.ADVENTURER, fed, at(22, 0, -25), meet);
            folk(world, box, 23, 0, -14, Look.HOBGOBLIN_GUARD, Job.ADVENTURER, fed, at(18, 0, -25), meet);

            // North-west: the smithy, its forge open to the lane, and the house of study.
            house(world, box, -27, -29, -15, -21, 1, Direction.EAST, HOUSE);
            fill(world, box, -25, 0, -21, -17, 2, -21, AIR);
            put(world, box, -26, 0, -28, Blocks.BLAST_FURNACE.getDefaultState());
            put(world, box, -24, 0, -28, Blocks.FURNACE.getDefaultState());
            put(world, box, -22, 0, -28, Blocks.SMITHING_TABLE.getDefaultState());
            put(world, box, -20, 0, -26, Blocks.ANVIL.getDefaultState());
            put(world, box, -18, 0, -28, Blocks.LAVA_CAULDRON.getDefaultState());
            put(world, box, -16, 0, -28, Blocks.BARREL.getDefaultState());
            folk(world, box, -21, 0, -24, Look.DWARF_SMITH, Job.SMITH, fed, at(-26, 0, -23), meet);
            house(world, box, -28, -17, -18, -8, 2, Direction.EAST, HOUSE);
            fill(world, box, -27, 0, -16, -27, 2, -9, Blocks.BOOKSHELF.getDefaultState());
            put(world, box, -23, 0, -13, Blocks.ENCHANTING_TABLE.getDefaultState());
            put(world, box, -24, 0, -16, Blocks.BREWING_STAND.getDefaultState());
            put(world, box, -22, 0, -16, Blocks.WATER_CAULDRON.getDefaultState().with(net.minecraft.block.LeveledCauldronBlock.LEVEL, 3));
            put(world, box, -20, 0, -9, Blocks.LECTERN.getDefaultState());
            folk(world, box, -22, 0, -11, Look.GOBLIN, Job.VILLAGER, fed, at(-24, 5, -12), meet);

            // South-east: a row of three shops with open fronts, an eating house, and the guest house where envoys are put up.
            for (int i = 0; i < 3; i++) {
                int x0 = 8 + i * 8;
                house(world, box, x0, 7, x0 + 6, 13, 1, Direction.EAST, HOUSE);
                fill(world, box, x0 + 2, 1, 7, x0 + 4, 2, 7, AIR);
                fill(world, box, x0 + 2, 0, 7, x0 + 4, 0, 7, Blocks.SPRUCE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
                for (int x = x0 + 1; x <= x0 + 5; x++) {
                    put(world, box, x, 3, 6, (i == 1 ? Blocks.LIGHT_BLUE_WOOL : Blocks.RED_WOOL).getDefaultState());
                }
                put(world, box, x0 + 1, 0, 12, Blocks.BARREL.getDefaultState());
                put(world, box, x0 + 5, 0, 12, Blocks.CHEST.getDefaultState());
            }
            folk(world, box, 11, 0, 9, Look.GOBLIN, Job.MERCHANT, fed, at(-27, 0, 23), meet);
            folk(world, box, 19, 0, 9, Look.ORC_WORKER, Job.FARMER, fed, at(26, 5, 20), meet);
            folk(world, box, 27, 0, 9, Look.HUMAN_MERCHANT, Job.MERCHANT, Faction.BRIGHTMOOR, at(24, 0, 20), meet);
            house(world, box, 8, 17, 18, 25, 1, Direction.NORTH, HOUSE);
            for (int x = 10; x <= 16; x += 3) {
                put(world, box, x, 0, 20, Blocks.SPRUCE_FENCE.getDefaultState());
                put(world, box, x, 1, 20, Blocks.SPRUCE_PRESSURE_PLATE.getDefaultState());
                put(world, box, x, 0, 22, stairs(Blocks.SPRUCE_STAIRS.getDefaultState(), Direction.NORTH));
            }
            put(world, box, 9, 0, 24, Blocks.SMOKER.getDefaultState());
            put(world, box, 11, 0, 24, Blocks.CAMPFIRE.getDefaultState());
            put(world, box, 13, 0, 24, Blocks.BARREL.getDefaultState());
            folk(world, box, 15, 0, 23, Look.HUMAN_INNKEEPER, Job.INNKEEPER, fed, null, meet);
            house(world, box, 21, 17, 29, 25, 2, Direction.NORTH, HOUSE);
            bed(world, box, 22, 0, 23, Direction.SOUTH, Blocks.RED_BED.getDefaultState());
            bed(world, box, 28, 0, 23, Direction.SOUTH, Blocks.RED_BED.getDefaultState());
            bed(world, box, 24, 5, 23, Direction.SOUTH, Blocks.BLUE_BED.getDefaultState());
            bed(world, box, 27, 5, 23, Direction.SOUTH, Blocks.BLUE_BED.getDefaultState());

            // South-west: the inn, the public bath (a pool of warm water under an open roof), and the goblins' houses.
            house(world, box, -18, 7, -8, 15, 2, Direction.EAST, HOUSE);
            for (int z = 9; z <= 13; z += 2) {
                bed(world, box, -16, 5, z, Direction.WEST, Blocks.WHITE_BED.getDefaultState());
            }
            put(world, box, -10, 0, 14, Blocks.BARREL.getDefaultState());
            put(world, box, -12, 0, 14, Blocks.CRAFTING_TABLE.getDefaultState());
            fill(world, box, -30, 0, 7, -21, 0, 17, stone);
            fill(world, box, -29, 0, 8, -22, 0, 16, AIR);
            fill(world, box, -29, -1, 8, -22, -1, 16, Blocks.SPRUCE_PLANKS.getDefaultState());
            fill(world, box, -28, -2, 10, -23, -2, 15, Blocks.MAGMA_BLOCK.getDefaultState());
            fill(world, box, -28, -1, 10, -23, -1, 15, Blocks.WATER.getDefaultState());
            put(world, box, -21, 0, 12, AIR);
            for (int[] c : new int[][]{{-30, 7}, {-21, 7}, {-30, 17}, {-21, 17}}) {
                fill(world, box, c[0], 0, c[1], c[0], 4, c[1], Blocks.STRIPPED_DARK_OAK_LOG.getDefaultState());
            }
            fill(world, box, -31, 5, 6, -20, 5, 8, Blocks.DEEPSLATE_TILE_SLAB.getDefaultState());
            fill(world, box, -31, 5, 16, -20, 5, 18, Blocks.DEEPSLATE_TILE_SLAB.getDefaultState());
            for (int i = 0; i < 3; i++) {
                int x0 = -30 + i * 8;
                house(world, box, x0, 21, x0 + 5, 26, 1, Direction.NORTH, HOUSE);
                bed(world, box, x0 + 1, 0, 24, Direction.SOUTH, Blocks.LIME_BED.getDefaultState());
                put(world, box, x0 + 4, 0, 25, Blocks.CHEST.getDefaultState());
                folk(world, box, x0 + 3, 0, 19, Look.GOBLIN, i == 0 ? Job.FARMER : Job.VILLAGER, fed, at(x0 + 3, 0, 23), meet);
                native_(world, box, x0 + 2, 0, 18, "goblin");
            }
            // Along the south wall: the orcs' fields.
            field(world, box, -29, 28, -6, 32, Blocks.WHEAT.getDefaultState(), Blocks.CARROTS.getDefaultState());
            field(world, box, 6, 28, 29, 32, Blocks.POTATOES.getDefaultState(), Blocks.WHEAT.getDefaultState(), Blocks.BEETROOTS.getDefaultState());
            folk(world, box, -18, 0, 27, Look.ORC_WORKER, Job.FARMER, fed, at(-13, 5, 11), meet);
            folk(world, box, 16, 0, 27, Look.ORC_WORKER, Job.VILLAGER, fed, at(-13, 5, 13), meet);
            // The watch: two hobgoblins at each gate.
            for (int[] g : new int[][]{{-4, HALF - 2}, {4, HALF - 2}, {-4, 2 - HALF}, {4, 2 - HALF}, {HALF - 2, -4}, {HALF - 2, 4}, {2 - HALF, -4}, {2 - HALF, 4}}) {
                folk(world, box, g[0], 0, g[1], Look.HOBGOBLIN_GUARD, Job.GUARD, fed, null, meet);
            }
        }
    }

    // =====================================================================================================
    /**
     * A town of the Kingdom of Brightmoor: stone walls, timbered houses with red roofs, a market square with
     * a well and stalls, a small keep, an inn, a smithy, fields, and the hall of the Adventurers' Guild,
     * where the boards are and where the adventurers gather.
     */
    public static class Town extends Built {
        public static final int HALF = 28;
        static final Palette HOUSE = new Palette(Blocks.COBBLESTONE.getDefaultState(), Blocks.WHITE_TERRACOTTA.getDefaultState(), Blocks.OAK_LOG.getDefaultState(),
                Blocks.BRICK_STAIRS.getDefaultState(), Blocks.BRICKS.getDefaultState(), Blocks.OAK_PLANKS.getDefaultState(),
                Blocks.OAK_DOOR.getDefaultState(), Blocks.GLASS.getDefaultState(), Blocks.LANTERN.getDefaultState());
        static final Palette STONE = new Palette(Blocks.STONE_BRICKS.getDefaultState(), Blocks.STONE_BRICKS.getDefaultState(), Blocks.STONE_BRICKS.getDefaultState(),
                Blocks.STONE_BRICK_STAIRS.getDefaultState(), Blocks.STONE_BRICKS.getDefaultState(), Blocks.OAK_PLANKS.getDefaultState(),
                Blocks.OAK_DOOR.getDefaultState(), Blocks.GLASS.getDefaultState(), Blocks.LANTERN.getDefaultState());

        Town(int cx, int cy, int cz, long seed) {
            super(TOWN, cx, cy, cz, seed, new BlockBox(cx - HALF, cy, cz - HALF, cx + HALF, cy + 22, cz + HALF));
        }

        public Town(NbtCompound nbt) {
            super(TOWN, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState grass = Blocks.GRASS_BLOCK.getDefaultState(), dirt = Blocks.DIRT.getDefaultState(), cobble = Blocks.COBBLESTONE.getDefaultState();
            BlockState brick = Blocks.STONE_BRICKS.getDefaultState(), post = Blocks.OAK_FENCE.getDefaultState(), lantern = Blocks.LANTERN.getDefaultState();
            BlockPos meet = at(3, 0, 3);
            Faction bm = Faction.BRIGHTMOOR;
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    boolean street = Math.abs(dx) <= 1 || Math.abs(dz) <= 1, square = Math.abs(dx) <= 7 && Math.abs(dz) <= 7;
                    int h = hash(cx + dx, 0, cz + dz) % 6;
                    BlockState floor = square || street ? (h == 0 ? Blocks.MOSSY_COBBLESTONE.getDefaultState() : h == 1 ? Blocks.GRAVEL.getDefaultState() : cobble) : grass;
                    column(world, box, dx, dz, 21, floor, dirt);
                }
            }
            // The wall, with battlements; gates south, east and west (the keep stands against the north wall).
            for (int d = -HALF; d <= HALF; d++) {
                for (int y = 0; y <= 5; y++) {
                    if (y == 5 && (d & 1) != 0) {
                        continue;
                    }
                    boolean gate = Math.abs(d) <= 2 && y <= 3;
                    BlockState s = hash(cx + d, y, cz) % 4 == 0 ? Blocks.CRACKED_STONE_BRICKS.getDefaultState() : hash(cx + d, y, cz) % 7 == 0 ? Blocks.MOSSY_STONE_BRICKS.getDefaultState() : brick;
                    put(world, box, d, y, -HALF, s);
                    if (!gate) {
                        put(world, box, d, y, HALF, s);
                        put(world, box, -HALF, y, d, s);
                        put(world, box, HALF, y, d, s);
                    }
                }
            }
            for (int sx : new int[]{-1, 1}) {
                for (int sz : new int[]{-1, 1}) {
                    fill(world, box, Math.min(sx * (HALF - 3), sx * HALF), 0, Math.min(sz * (HALF - 3), sz * HALF), Math.max(sx * (HALF - 3), sx * HALF), 7, Math.max(sz * (HALF - 3), sz * HALF), brick);
                    put(world, box, sx * (HALF - 1), 8, sz * (HALF - 1), Blocks.CAMPFIRE.getDefaultState());
                }
            }
            // The square: a roofed well, three stalls, lamps, and the guild's board where everyone passes.
            fill(world, box, -1, 0, -1, 1, 0, 1, cobble);
            put(world, box, 0, 0, 0, Blocks.WATER.getDefaultState());
            put(world, box, 0, -1, 0, Blocks.WATER.getDefaultState());
            for (int[] c : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
                fill(world, box, c[0], 1, c[1], c[0], 2, c[1], post);
            }
            fill(world, box, -1, 3, -1, 1, 3, 1, Blocks.SPRUCE_SLAB.getDefaultState());
            BlockState[] cloth = {Blocks.RED_WOOL.getDefaultState(), Blocks.YELLOW_WOOL.getDefaultState(), Blocks.BLUE_WOOL.getDefaultState()};
            int[][] stalls = {{-6, 4}, {4, -6}, {4, 4}};
            for (int i = 0; i < stalls.length; i++) {
                int sx = stalls[i][0], sz = stalls[i][1];
                for (int[] c : new int[][]{{0, 0}, {2, 0}, {0, 2}, {2, 2}}) {
                    fill(world, box, sx + c[0], 0, sz + c[1], sx + c[0], 2, sz + c[1], post);
                }
                fill(world, box, sx, 3, sz, sx + 2, 3, sz + 2, cloth[i]);
                put(world, box, sx + 1, 0, sz + 2, Blocks.BARREL.getDefaultState());
                put(world, box, sx + 1, 0, sz, Blocks.SPRUCE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
                folk(world, box, sx + 1, 0, sz + 1, Look.HUMAN_MERCHANT, Job.MERCHANT, bm, at(-21 + (i % 2) * 9, 0, 9 + (i / 2) * 10), meet);
            }
            for (int d : new int[]{10, 18, 25}) {
                for (int s : new int[]{-1, 1}) {
                    lamp(world, box, 2, s * d, post, lantern);
                    lamp(world, box, s * d, 2, post, lantern);
                }
            }
            put(world, box, -3, 0, -6, LivingWorld.GUILD_BOARD.getDefaultState());
            put(world, box, -3, 1, -6, lantern);

            // North: the keep. Three floors of stone with battlements, and the kingdom's colours over the door.
            fill(world, box, -6, 0, -27, 6, 12, -15, brick);
            fill(world, box, -5, 0, -26, 5, 11, -16, AIR);
            fill(world, box, -5, 4, -26, 5, 4, -16, Blocks.OAK_PLANKS.getDefaultState());
            fill(world, box, -5, 8, -26, 5, 8, -16, Blocks.OAK_PLANKS.getDefaultState());
            for (int d = -6; d <= 6; d += 2) {
                for (int[] at : new int[][]{{d, -27}, {d, -15}, {-6, -21 + d}, {6, -21 + d}}) {
                    put(world, box, at[0], 13, at[1], brick);
                }
            }
            fill(world, box, -1, 0, -15, 1, 2, -15, AIR);
            fill(world, box, -1, 4, -14, 1, 6, -14, Blocks.LIGHT_BLUE_WOOL.getDefaultState());
            for (int y = 0; y <= 12; y++) {
                put(world, box, 5, y, -26, Blocks.LADDER.getDefaultState().with(net.minecraft.block.LadderBlock.FACING, Direction.SOUTH));
                if (y == 4 || y == 8 || y == 12) {
                    put(world, box, 5, y, -26, Blocks.LADDER.getDefaultState().with(net.minecraft.block.LadderBlock.FACING, Direction.SOUTH));
                }
            }
            for (int y : new int[]{2, 6, 10}) {
                put(world, box, -3, y, -15, Blocks.GLASS.getDefaultState());
                put(world, box, 3, y, -15, Blocks.GLASS.getDefaultState());
                put(world, box, 0, y, -21, hanging(lantern).with(LanternBlock.HANGING, false));
            }
            fill(world, box, -4, 0, -25, -2, 0, -25, Blocks.BOOKSHELF.getDefaultState());
            chest(world, box, random, 4, 9, -25, "chests/keep");
            folk(world, box, -3, 0, -13, Look.HUMAN_GUARD, Job.GUARD, bm, null, meet);
            folk(world, box, 3, 0, -13, Look.HUMAN_GUARD, Job.GUARD, bm, null, meet);

            // North-west: the hall of the Adventurers' Guild. A counter, boards along the wall, tables, and rooms above.
            house(world, box, -24, -23, -10, -11, 2, Direction.EAST, HOUSE);
            fill(world, box, -10, 0, -18, -10, 1, -16, AIR);
            fill(world, box, -23, 0, -20, -19, 0, -20, Blocks.SPRUCE_PLANKS.getDefaultState());
            fill(world, box, -19, 0, -22, -19, 0, -21, Blocks.SPRUCE_PLANKS.getDefaultState());
            fill(world, box, -16, 1, -22, -13, 1, -22, LivingWorld.GUILD_BOARD.getDefaultState());
            fill(world, box, -16, 0, -22, -13, 0, -22, Blocks.SPRUCE_PLANKS.getDefaultState());
            for (int[] t : new int[][]{{-20, -14}, {-15, -14}}) {
                put(world, box, t[0], 0, t[1], post);
                put(world, box, t[0], 1, t[1], Blocks.OAK_PRESSURE_PLATE.getDefaultState());
                put(world, box, t[0] - 1, 0, t[1], stairs(Blocks.OAK_STAIRS.getDefaultState(), Direction.EAST));
                put(world, box, t[0] + 1, 0, t[1], stairs(Blocks.OAK_STAIRS.getDefaultState(), Direction.WEST));
            }
            bed(world, box, -22, 5, -21, Direction.NORTH, Blocks.BROWN_BED.getDefaultState());
            bed(world, box, -12, 5, -21, Direction.NORTH, Blocks.BROWN_BED.getDefaultState());
            folk(world, box, -21, 0, -21, Look.HUMAN_CLERK, Job.CLERK, bm, at(-21, 5, -15), meet);
            folk(world, box, -22, 0, -17, Look.GUILDMASTER, Job.LEADER, bm, null, meet);

            // North-east: the inn. A fire and tables below, six beds above; the adventurers sleep here.
            house(world, box, 10, -23, 24, -12, 2, Direction.WEST, HOUSE);
            put(world, box, 23, 0, -18, Blocks.CAMPFIRE.getDefaultState());
            fill(world, box, 12, 0, -22, 16, 0, -22, Blocks.BARREL.getDefaultState());
            for (int x = 13; x <= 21; x += 4) {
                put(world, box, x, 0, -15, post);
                put(world, box, x, 1, -15, Blocks.OAK_PRESSURE_PLATE.getDefaultState());
                bed(world, box, x, 5, -21, Direction.NORTH, Blocks.RED_BED.getDefaultState());
                bed(world, box, x, 5, -15, Direction.SOUTH, Blocks.RED_BED.getDefaultState());
            }
            folk(world, box, 14, 0, -20, Look.HUMAN_INNKEEPER, Job.INNKEEPER, bm, at(20, 5, -18), meet);
            // The adventurers: at the guild by day, in the square of an evening, at the inn by night.
            folk(world, box, -17, 0, -16, Look.HUMAN_SWORDSMAN, Job.ADVENTURER, bm, at(13, 5, -18), meet);
            folk(world, box, -14, 0, -18, Look.HUMAN_MAGE, Job.ADVENTURER, bm, at(17, 5, -18), meet);
            folk(world, box, -8, 0, -9, Look.HUMAN_SWORDSMAN, Job.ADVENTURER, bm, at(21, 5, -18), meet);
            folk(world, box, -6, 0, -11, Look.HUMAN_MAGE, Job.ADVENTURER, bm, at(15, 0, -17), meet);
            folk(world, box, 8, 0, -9, Look.HUMAN_SWORDSMAN, Job.ADVENTURER, bm, at(19, 0, -17), meet);

            // South-east: the smithy (a dwarf who came down from the mountain), a house, and the fields.
            house(world, box, 10, 6, 18, 13, 1, Direction.NORTH, STONE);
            fill(world, box, 12, 0, 6, 16, 2, 6, AIR);
            put(world, box, 11, 0, 12, Blocks.BLAST_FURNACE.getDefaultState());
            put(world, box, 13, 0, 12, Blocks.ANVIL.getDefaultState());
            put(world, box, 15, 0, 12, Blocks.SMITHING_TABLE.getDefaultState());
            put(world, box, 17, 0, 12, Blocks.GRINDSTONE.getDefaultState());
            folk(world, box, 14, 0, 9, Look.DWARF_SMITH, Job.SMITH, bm, at(16, 0, 10), meet);
            house(world, box, 21, 6, 26, 12, 1, Direction.WEST, HOUSE);
            bed(world, box, 25, 0, 8, Direction.SOUTH, Blocks.YELLOW_BED.getDefaultState());
            field(world, box, 9, 17, 25, 21, Blocks.WHEAT.getDefaultState(), Blocks.WHEAT.getDefaultState(), Blocks.CARROTS.getDefaultState());
            field(world, box, 9, 23, 25, 26, Blocks.POTATOES.getDefaultState(), Blocks.BEETROOTS.getDefaultState());
            folk(world, box, 16, 0, 22, Look.HUMAN_FARMER, Job.FARMER, bm, at(23, 0, 9), meet);
            // South-west: four houses.
            int n = 0;
            for (int[] h : new int[][]{{-24, 6}, {-15, 6}, {-24, 16}, {-15, 16}}) {
                house(world, box, h[0], h[1], h[0] + 6, h[1] + 6, n == 1 ? 2 : 1, n < 2 ? Direction.NORTH : Direction.EAST, HOUSE);
                bed(world, box, h[0] + 1, 0, h[1] + 3, Direction.SOUTH, Blocks.GREEN_BED.getDefaultState());
                put(world, box, h[0] + 5, 0, h[1] + 5, Blocks.CHEST.getDefaultState());
                put(world, box, h[0] + 5, 0, h[1] + 1, Blocks.CRAFTING_TABLE.getDefaultState());
                if (n >= 2) {
                    folk(world, box, h[0] + 8, 0, h[1] + 3, Look.HUMAN_FARMER, n == 2 ? Job.FARMER : Job.VILLAGER, bm, at(h[0] + 3, 0, h[1] + 3), meet);
                }
                n++;
            }
            // The watch: two at each gate.
            for (int[] g : new int[][]{{-4, HALF - 2}, {4, HALF - 2}, {HALF - 2, -4}, {HALF - 2, 4}, {2 - HALF, -4}, {2 - HALF, 4}}) {
                folk(world, box, g[0], 0, g[1], Look.HUMAN_GUARD, Job.GUARD, bm, null, meet);
            }
        }
    }

    // =====================================================================================================
    /**
     * Ironhold. On the mountain there is only a gatehouse of dark stone; a broad stair inside it goes down
     * to the great hall, sealed in stone: pillars and lamps, a river of molten light under glass down each
     * side, the forges, the market, homes cut into the walls, a mine, and at the far end the king's dais.
     */
    public static class Hold extends Built {
        public static final int DEPTH = 24, WIDE = 22, LONG = 44, TALL = 10;

        Hold(int cx, int cy, int cz, long seed) {
            super(HOLD, cx, cy, cz, seed, new BlockBox(cx - WIDE - 8, cy - DEPTH - 4, cz - DEPTH - LONG - 4, cx + WIDE + 16, cy + 14, cz + 9));
        }

        public Hold(NbtCompound nbt) {
            super(HOLD, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState brick = Blocks.DEEPSLATE_BRICKS.getDefaultState(), tile = Blocks.DEEPSLATE_TILES.getDefaultState(), smooth = Blocks.POLISHED_DEEPSLATE.getDefaultState();
            BlockState lantern = Blocks.LANTERN.getDefaultState(), copper = Blocks.CUT_COPPER.getDefaultState();
            Faction iron = Faction.IRONHOLD;
            // The gatehouse: a square tower with a great arch facing south, and fires burning on its corners.
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    column(world, box, dx, dz, -1, smooth, brick);   // a footing down to the rock, whatever the slope
                }
            }
            fill(world, box, -7, 0, -7, 7, 10, 7, brick);
            fill(world, box, -6, 0, -6, 6, 9, 6, AIR);
            fill(world, box, -2, 0, 7, 2, 4, 7, AIR);
            fill(world, box, -1, 5, 7, 1, 5, 7, AIR);
            fill(world, box, -3, 6, 8, 3, 6, 8, copper);
            for (int d = -7; d <= 7; d += 2) {
                for (int[] at : new int[][]{{d, -7}, {d, 7}, {-7, d}, {7, d}}) {
                    put(world, box, at[0], 11, at[1], brick);
                }
            }
            for (int[] c : new int[][]{{-7, -7}, {7, -7}, {-7, 7}, {7, 7}}) {
                put(world, box, c[0], 12, c[1], Blocks.CAMPFIRE.getDefaultState());
            }
            for (int[] c : new int[][]{{-5, 5}, {5, 5}, {-5, -5}, {5, -5}}) {
                put(world, box, c[0], 0, c[1], Blocks.CHISELED_DEEPSLATE.getDefaultState());
                put(world, box, c[0], 1, c[1], lantern);
            }
            folk(world, box, -3, 0, 5, Look.DWARF_GUARD, Job.GUARD, iron, null, null);
            folk(world, box, 3, 0, 5, Look.DWARF_GUARD, Job.GUARD, iron, null, null);
            // The stair: five wide, going down and north, a lamp every few steps.
            for (int i = 0; i <= DEPTH; i++) {
                int z = 3 - i, y = -i;
                fill(world, box, -4, y - 2, z, 4, y + 6, z, brick);
                fill(world, box, -2, y, z, 2, y + 4, z, AIR);
                for (int x = -2; x <= 2; x++) {
                    put(world, box, x, y - 1, z, i == 0 ? smooth : stairs(Blocks.DEEPSLATE_BRICK_STAIRS.getDefaultState(), Direction.SOUTH));
                }
                if (i % 5 == 2) {
                    put(world, box, -2, y + 4, z, hanging(lantern));
                    put(world, box, 2, y + 4, z, hanging(lantern));
                }
            }
            // The great hall. f is its floor; it runs north from the foot of the stair.
            int f = -DEPTH - 1, z1 = 3 - DEPTH - 1, z0 = z1 - LONG;
            BlockPos meet = at(0, f, z1 - 8);
            fill(world, box, -WIDE - 2, f - 2, z0 - 2, WIDE + 2, f + TALL + 2, z1 + 1, brick);
            fill(world, box, -WIDE, f, z0, WIDE, f + TALL, z1, AIR);
            fill(world, box, -2, f, z1, 2, f + 4, z1 + 1, AIR);   // the stair comes in here
            for (int x = -2; x <= 2; x++) {                       // (its last step, which the hall's wall has just swallowed)
                put(world, box, x, f, z1 + 1, stairs(Blocks.DEEPSLATE_BRICK_STAIRS.getDefaultState(), Direction.SOUTH));
                put(world, box, x, f + 5, z1 + 1, AIR);
            }
            for (int dx = -WIDE; dx <= WIDE; dx++) {
                for (int dz = z0; dz <= z1; dz++) {
                    boolean carpet = Math.abs(dx) <= 1, glow = Math.abs(dx) == WIDE - 2;
                    put(world, box, dx, f - 1, dz, carpet ? Blocks.RED_TERRACOTTA.getDefaultState() : glow ? Blocks.ORANGE_STAINED_GLASS.getDefaultState()
                            : (dx + dz & 1) == 0 ? tile : smooth);
                    if (glow) {
                        put(world, box, dx, f - 2, dz, Blocks.LAVA.getDefaultState());
                        put(world, box, dx, f - 3, dz, brick);
                    }
                }
            }
            for (int dz = z1 - 6; dz > z0 + 6; dz -= 8) {
                for (int sx : new int[]{-8, 8}) {
                    fill(world, box, sx, f, dz, sx + 1, f + TALL, dz + 1, Blocks.CHISELED_DEEPSLATE.getDefaultState());
                    fill(world, box, sx, f + 1, dz, sx + 1, f + TALL - 1, dz + 1, Blocks.POLISHED_DEEPSLATE.getDefaultState());
                    put(world, box, sx + (sx < 0 ? 2 : -1), f + 4, dz, lantern.with(LanternBlock.HANGING, false));
                    put(world, box, sx + (sx < 0 ? 2 : -1), f + 3, dz, Blocks.DEEPSLATE_BRICK_WALL.getDefaultState());
                }
                put(world, box, 0, f + TALL, dz, Blocks.GLOWSTONE.getDefaultState());
            }
            // West: the forges.
            for (int i = 0; i < 3; i++) {
                int dz = z1 - 12 - i * 8;
                put(world, box, -WIDE + 3, f, dz, Blocks.BLAST_FURNACE.getDefaultState().with(net.minecraft.block.BlastFurnaceBlock.FACING, Direction.EAST));
                put(world, box, -WIDE + 3, f, dz - 1, Blocks.LAVA_CAULDRON.getDefaultState());
                put(world, box, -WIDE + 3, f, dz + 1, Blocks.SMITHING_TABLE.getDefaultState());
                put(world, box, -WIDE + 6, f, dz, Blocks.ANVIL.getDefaultState());
                put(world, box, -WIDE + 3, f, dz + 2, Blocks.BARREL.getDefaultState());
                fill(world, box, -WIDE + 3, f + 1, dz - 1, -WIDE + 3, f + 3, dz - 1, Blocks.CHAIN.getDefaultState());
                folk(world, box, -WIDE + 5, f, dz + 1, Look.DWARF_SMITH, Job.SMITH, iron, at(-WIDE - 3, f, z1 - 14 - i * 8), meet);
            }
            // East: the market, under copper awnings.
            for (int i = 0; i < 2; i++) {
                int dz = z1 - 12 - i * 9;
                fill(world, box, WIDE - 7, f + 3, dz - 2, WIDE - 3, f + 3, dz + 2, copper);
                for (int[] c : new int[][]{{WIDE - 7, dz - 2}, {WIDE - 7, dz + 2}}) {
                    fill(world, box, c[0], f, c[1], c[0], f + 2, c[1], Blocks.DEEPSLATE_BRICK_WALL.getDefaultState());
                }
                fill(world, box, WIDE - 6, f, dz - 1, WIDE - 6, f, dz + 1, Blocks.POLISHED_DEEPSLATE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
                put(world, box, WIDE - 3, f, dz - 1, Blocks.BARREL.getDefaultState());
                put(world, box, WIDE - 3, f, dz + 1, Blocks.CHEST.getDefaultState());
                folk(world, box, WIDE - 4, f, dz, Look.DWARF_SMITH, i == 0 ? Job.MERCHANT : Job.INNKEEPER, iron, at(WIDE + 3, f, z1 - 14 - i * 8), meet);
            }
            // Homes cut into both walls: a door, a bed, a chest and a lamp each.
            for (int i = 0; i < 4; i++) {
                int dz = z1 - 14 - i * 8;
                for (int s : new int[]{-1, 1}) {
                    int x0 = s < 0 ? -WIDE - 6 : WIDE + 2, x1 = x0 + 4;
                    fill(world, box, x0 - 1, f - 1, dz - 3, x1 + 1, f + 4, dz + 3, brick);
                    fill(world, box, x0, f, dz - 2, x1, f + 3, dz + 2, AIR);
                    fill(world, box, x0, f - 1, dz - 2, x1, f - 1, dz + 2, Blocks.SPRUCE_PLANKS.getDefaultState());
                    int wall = s < 0 ? -WIDE - 1 : WIDE + 1;
                    put(world, box, wall, f + 2, dz, brick);
                    door(world, box, wall, f, dz, s < 0 ? Direction.EAST : Direction.WEST, Blocks.SPRUCE_DOOR.getDefaultState());
                    bed(world, box, s < 0 ? x0 : x1, f, dz - 2, Direction.SOUTH, Blocks.ORANGE_BED.getDefaultState());
                    put(world, box, s < 0 ? x0 : x1, f, dz + 2, Blocks.CHEST.getDefaultState());
                    put(world, box, s < 0 ? x0 + 2 : x1 - 2, f + 3, dz, hanging(lantern));
                }
            }
            // A working of the mine, off the east wall near the dais: rails, props, and ore still in the rock.
            int mz = z0 + 6;
            fill(world, box, WIDE + 1, f - 1, mz - 2, WIDE + 15, f + 4, mz + 2, Blocks.DEEPSLATE.getDefaultState());
            fill(world, box, WIDE + 1, f, mz - 1, WIDE + 14, f + 2, mz + 1, AIR);
            for (int dx = WIDE + 1; dx <= WIDE + 14; dx++) {
                put(world, box, dx, f, mz, Blocks.RAIL.getDefaultState().with(net.minecraft.block.RailBlock.SHAPE, net.minecraft.block.enums.RailShape.EAST_WEST));
                int h = hash(cx + dx, f, cz + mz) % 9;
                BlockState ore = h == 0 ? Blocks.DEEPSLATE_DIAMOND_ORE.getDefaultState() : h < 3 ? Blocks.DEEPSLATE_GOLD_ORE.getDefaultState() : h < 6 ? Blocks.DEEPSLATE_IRON_ORE.getDefaultState() : null;
                if (ore != null && dx > WIDE + 3) {
                    put(world, box, dx, f + 1, h % 2 == 0 ? mz - 2 : mz + 2, ore);
                }
                if (dx % 4 == 0) {
                    put(world, box, dx, f + 2, mz - 1, Blocks.SPRUCE_FENCE.getDefaultState());
                    put(world, box, dx, f + 2, mz + 1, Blocks.SPRUCE_FENCE.getDefaultState());
                    put(world, box, dx, f + 2, mz, hanging(lantern));
                }
            }
            chest(world, box, random, WIDE + 14, f, mz - 1, "chests/mine");
            // The dais, and the king.
            fill(world, box, -6, f, z0, 6, f, z0 + 4, Blocks.POLISHED_DEEPSLATE.getDefaultState());
            fill(world, box, -3, f + 1, z0, 3, f + 1, z0 + 2, Blocks.GOLD_BLOCK.getDefaultState());
            fill(world, box, -1, f + 2, z0, 1, f + 5, z0, Blocks.RED_WOOL.getDefaultState());
            put(world, box, 0, f + 2, z0 + 1, stairs(Blocks.POLISHED_DEEPSLATE_STAIRS.getDefaultState(), Direction.SOUTH));
            for (int s : new int[]{-5, 5}) {
                put(world, box, s, f + 1, z0 + 3, Blocks.CHISELED_DEEPSLATE.getDefaultState());
                put(world, box, s, f + 2, z0 + 3, lantern);
            }
            for (int x = -2; x <= 2; x++) {
                put(world, box, x, f, z0 + 5, stairs(Blocks.POLISHED_DEEPSLATE_STAIRS.getDefaultState(), Direction.NORTH));
            }
            folk(world, box, 0, f + 2, z0 + 2, Look.DWARF_KING, Job.LEADER, iron, null, meet);
            for (int[] g : new int[][]{{-4, z0 + 6}, {4, z0 + 6}, {-3, z1 - 2}, {3, z1 - 2}, {-12, z1 - 20}, {12, z1 - 24}}) {
                folk(world, box, g[0], f, g[1], Look.DWARF_GUARD, Job.GUARD, iron, null, meet);
            }
            for (int[] d : new int[][]{{-5, z1 - 10}, {6, z1 - 18}, {-4, z1 - 28}}) {
                native_(world, box, d[0], f, d[1], "dwarf");
            }
        }
    }

    // =====================================================================================================
    /**
     * A war camp of the Orc Horde: a ring of sharpened logs with one way in, hide tents, fires, the chief's
     * great tent with what the camp has stolen, and in the middle the war drum the raiders gather to.
     */
    public static class Camp extends Built {
        public static final int HALF = 14;

        Camp(int cx, int cy, int cz, long seed) {
            super(CAMP, cx, cy, cz, seed, new BlockBox(cx - HALF, cy, cz - HALF, cx + HALF, cy + 10, cz + HALF));
        }

        public Camp(NbtCompound nbt) {
            super(CAMP, nbt);
        }

        private void tent(StructureWorldAccess world, BlockBox box, int tx, int tz, int r, BlockState hide, Direction open) {
            for (int y = 0; y <= r; y++) {
                int w = r - y;
                for (int x = -w; x <= w; x++) {
                    for (int z = -w; z <= w; z++) {
                        if (Math.max(Math.abs(x), Math.abs(z)) == w) {
                            put(world, box, tx + x, y, tz + z, hide);
                        }
                    }
                }
            }
            for (int y = 0; y <= 1; y++) {
                put(world, box, tx + open.getOffsetX() * r, y, tz + open.getOffsetZ() * r, AIR);
                put(world, box, tx + open.getOffsetX() * (r - 1), y, tz + open.getOffsetZ() * (r - 1), AIR);
            }
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState log = Blocks.SPRUCE_LOG.getDefaultState();
            BlockPos drum = at(0, 0, 0);
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    double r = Math.sqrt(dx * dx + dz * dz);
                    if (r > HALF) {
                        continue;
                    }
                    int h = hash(cx + dx, 0, cz + dz) % 5;
                    column(world, box, dx, dz, 9, h == 0 ? Blocks.PODZOL.getDefaultState() : h == 1 ? Blocks.GRAVEL.getDefaultState() : Blocks.COARSE_DIRT.getDefaultState(), Blocks.DIRT.getDefaultState());
                    if (r >= 12.4 && r < 13.4 && !(dz > 0 && Math.abs(dx) <= 2)) {   // the palisade, with a gap to the south
                        int tall = 3 + hash(cx + dx, 5, cz + dz) % 2;
                        fill(world, box, dx, 0, dz, dx, tall - 1, dz, log);
                    }
                }
            }
            tent(world, box, -6, -4, 2, Blocks.BROWN_WOOL.getDefaultState(), Direction.EAST);
            tent(world, box, 6, -4, 2, Blocks.BROWN_WOOL.getDefaultState(), Direction.WEST);
            tent(world, box, -6, 5, 2, Blocks.BROWN_TERRACOTTA.getDefaultState(), Direction.EAST);
            tent(world, box, 0, -8, 3, Blocks.RED_WOOL.getDefaultState(), Direction.SOUTH);   // the chief's
            chest(world, box, random, 0, 0, -9, "chests/war_camp");
            put(world, box, 1, 0, -9, Blocks.BONE_BLOCK.getDefaultState());
            put(world, box, 0, 0, 0, LivingWorld.WAR_DRUM.getDefaultState());
            put(world, box, 3, 0, 2, Blocks.CAMPFIRE.getDefaultState());
            put(world, box, -3, 0, 2, Blocks.CAMPFIRE.getDefaultState());
            for (int[] p : new int[][]{{-3, 11}, {3, 11}, {6, 4}, {-9, 0}}) {   // trophies on poles
                put(world, box, p[0], 0, p[1], Blocks.SPRUCE_FENCE.getDefaultState());
                put(world, box, p[0], 1, p[1], Blocks.SPRUCE_FENCE.getDefaultState());
                put(world, box, p[0], 2, p[1], Blocks.SKELETON_SKULL.getDefaultState());
            }
            put(world, box, 6, 0, 6, Blocks.HAY_BLOCK.getDefaultState());
            put(world, box, 7, 0, 6, Blocks.BARREL.getDefaultState());
            raider(world, box, 0, -4, LivingWorld.CHIEF, drum);
            raider(world, box, -2, 9, LivingWorld.BRUTE, drum);
            raider(world, box, 2, 9, LivingWorld.BRUTE, drum);
            raider(world, box, -4, -6, LivingWorld.SHAMAN, drum);
            for (int[] g : new int[][]{{4, 3}, {-4, 3}, {8, -1}, {-8, 2}}) {
                raider(world, box, g[0], g[1], LivingWorld.GRUNT, drum);
            }
        }
    }

    // =====================================================================================================
    /**
     * A camp by the wayside: a fire, a couple of small tents, a lamp. Who is there differs: a merchant and
     * his guard, a party of adventurers, or farmers and a goblin who have left somewhere in a hurry.
     */
    public static class Wayside extends Built {
        public static final int HALF = 6;

        Wayside(int cx, int cy, int cz, long seed) {
            super(WAYSIDE, cx, cy, cz, seed, new BlockBox(cx - HALF, cy, cz - HALF, cx + HALF, cy + 6, cz + HALF));
        }

        public Wayside(NbtCompound nbt) {
            super(WAYSIDE, nbt);
        }

        /** Who is camped here: 0 a merchant, 1 adventurers, 2 people on the road with nowhere to go. */
        public int who() {
            return (int) Math.floorMod(seed, 3);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    if (dx * dx + dz * dz <= HALF * HALF) {
                        boolean worn = dx * dx + dz * dz <= 9 || hash(cx + dx, 0, cz + dz) % 4 == 0;
                        column(world, box, dx, dz, 5, worn ? Blocks.COARSE_DIRT.getDefaultState() : Blocks.GRASS_BLOCK.getDefaultState(), Blocks.DIRT.getDefaultState());
                    }
                }
            }
            put(world, box, 0, 0, 0, Blocks.CAMPFIRE.getDefaultState());
            put(world, box, 0, 0, 2, stairs(Blocks.SPRUCE_STAIRS.getDefaultState(), Direction.SOUTH));
            put(world, box, 2, 0, 0, stairs(Blocks.SPRUCE_STAIRS.getDefaultState(), Direction.EAST));
            for (int tx : new int[]{-4, 3}) {   // two low tents
                for (int z = -4; z <= -2; z++) {
                    put(world, box, tx, 0, z, Blocks.WHITE_WOOL.getDefaultState());
                    put(world, box, tx + 2, 0, z, Blocks.WHITE_WOOL.getDefaultState());
                    put(world, box, tx + 1, 1, z, Blocks.WHITE_WOOL.getDefaultState());
                    put(world, box, tx + 1, -1, z, Blocks.RED_WOOL.getDefaultState());
                }
            }
            lamp(world, box, -3, 3, Blocks.SPRUCE_FENCE.getDefaultState(), Blocks.LANTERN.getDefaultState());
            put(world, box, 3, 0, 3, Blocks.BARREL.getDefaultState());
            chest(world, box, random, 4, 0, 3, "chests/wayside");
            BlockPos here = at(1, 0, 1);
            Faction bm = Faction.BRIGHTMOOR;
            switch (who()) {
                case 0 -> {
                    folk(world, box, 1, 0, 1, Look.HUMAN_MERCHANT, Job.MERCHANT, bm, here, here);
                    folk(world, box, -2, 0, 1, Look.HUMAN_GUARD, Job.GUARD, bm, here, here);
                }
                case 1 -> {
                    folk(world, box, 1, 0, 1, Look.HUMAN_SWORDSMAN, Job.ADVENTURER, bm, here, here);
                    folk(world, box, -2, 0, 1, Look.HUMAN_MAGE, Job.ADVENTURER, bm, here, here);
                    folk(world, box, 1, 0, -2, Look.HUMAN_SWORDSMAN, Job.ADVENTURER, bm, here, here);
                }
                default -> {
                    folk(world, box, 1, 0, 1, Look.HUMAN_FARMER, Job.FARMER, bm, here, here);
                    folk(world, box, -2, 0, 1, Look.HUMAN_FARMER, Job.VILLAGER, bm, here, here);
                    folk(world, box, 1, 0, -2, Look.GOBLIN, Job.VILLAGER, Faction.FEDERATION, here, here);
                }
            }
        }
    }

    /** A Labyrinth Gate: a small round shrine of pale stone with the gate stone in the middle, lit, so it is seen from far off at night. */
    public static class Gate extends Built {
        public static final int HALF = 5;

        Gate(int cx, int cy, int cz, long seed) {
            super(GATE, cx, cy, cz, seed, new BlockBox(cx - HALF, cy, cz - HALF, cx + HALF, cy + 8, cz + HALF));
        }

        public Gate(NbtCompound nbt) {
            super(GATE, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState stone = Blocks.POLISHED_DIORITE.getDefaultState(), dark = Blocks.POLISHED_DEEPSLATE.getDefaultState(), brick = Blocks.STONE_BRICKS.getDefaultState();
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    int d = dx * dx + dz * dz;
                    if (d <= HALF * HALF + 2) {
                        column(world, box, dx, dz, 7, d <= 5 ? dark : (Math.abs(dx) + Math.abs(dz)) % 2 == 0 ? stone : brick, Blocks.COBBLESTONE.getDefaultState());
                    }
                }
            }
            for (int[] p : new int[][]{{-4, -2}, {-4, 2}, {4, -2}, {4, 2}, {-2, -4}, {2, -4}, {-2, 4}, {2, 4}}) {   // a ring of eight pillars, every other one a lamp
                boolean lamp = (p[0] + p[1] + 12) % 4 == 2;
                for (int y = 0; y < (lamp ? 3 : 5); y++) {
                    put(world, box, p[0], y, p[1], y == 0 ? Blocks.CHISELED_STONE_BRICKS.getDefaultState() : Blocks.QUARTZ_PILLAR.getDefaultState());
                }
                put(world, box, p[0], lamp ? 3 : 5, p[1], lamp ? Blocks.SEA_LANTERN.getDefaultState() : Blocks.SMOOTH_QUARTZ_SLAB.getDefaultState());
            }
            put(world, box, 0, 0, 0, Blocks.CHISELED_DEEPSLATE.getDefaultState());
            put(world, box, 0, 1, 0, LivingWorld.LABYRINTH_GATE.getDefaultState());
            put(world, box, 0, 2, 0, Blocks.SEA_LANTERN.getDefaultState());
            put(world, box, 0, 3, 0, Blocks.LIGHTNING_ROD.getDefaultState());
        }
    }

    /** A dungeon's mouth: the broken ring of an old building, mossy, with the vault's door under what is left of its arch. */
    public static class Ruin extends Built {
        public static final int HALF = 5;

        Ruin(int cx, int cy, int cz, long seed) {
            super(DUNGEON, cx, cy, cz, seed, new BlockBox(cx - HALF, cy, cz - HALF, cx + HALF, cy + 6, cz + HALF));
        }

        public Ruin(NbtCompound nbt) {
            super(DUNGEON, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState[] old = {Blocks.MOSSY_STONE_BRICKS.getDefaultState(), Blocks.CRACKED_STONE_BRICKS.getDefaultState(), Blocks.STONE_BRICKS.getDefaultState(), Blocks.MOSSY_COBBLESTONE.getDefaultState()};
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    int h = hash(cx + dx, 1, cz + dz);
                    boolean wall = Math.max(Math.abs(dx), Math.abs(dz)) == HALF - 1, inside = Math.max(Math.abs(dx), Math.abs(dz)) < HALF - 1;
                    if (wall || inside) {
                        column(world, box, dx, dz, 5, inside && h % 3 != 0 ? old[h % 4] : Blocks.COARSE_DIRT.getDefaultState(), Blocks.COBBLESTONE.getDefaultState());
                    }
                    if (wall && !(dz == HALF - 1 && Math.abs(dx) <= 1)) {   // the south side is the way in
                        int tall = h % 5;   // 0 to 4: what the years have left of the wall
                        for (int y = 0; y < tall; y++) {
                            put(world, box, dx, y, dz, old[hash(cx + dx, y + 3, cz + dz) % 4]);
                        }
                    }
                }
            }
            for (int y = 0; y < 3; y++) {   // the arch over the door
                put(world, box, -1, y, -2, old[2]);
                put(world, box, 1, y, -2, old[0]);
            }
            put(world, box, -1, 3, -2, old[1]);
            put(world, box, 0, 3, -2, Blocks.CHISELED_STONE_BRICKS.getDefaultState());
            put(world, box, 1, 3, -2, old[2]);
            put(world, box, 0, 0, -2, LivingWorld.DUNGEON_DOOR.getDefaultState());
            put(world, box, 0, 1, -2, LivingWorld.DUNGEON_DOOR.getDefaultState());
            put(world, box, 0, 2, -2, old[3]);
            put(world, box, -2, 0, 0, Blocks.SOUL_LANTERN.getDefaultState());
            put(world, box, 2, 0, 0, Blocks.SOUL_LANTERN.getDefaultState());
        }
    }
}
