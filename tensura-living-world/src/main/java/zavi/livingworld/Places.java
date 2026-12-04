package zavi.livingworld;

import net.minecraft.block.BellBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.Attachment;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;

import static zavi.livingworld.FolkEntity.Job;
import static zavi.livingworld.FolkEntity.Look;

/**
 * The seats of the four nations added in 1.1.0, each in its own style: Valemont's citadel (a fortress of
 * white stone and teal roofs round a king's keep), Solenne's cathedral close (all white and gold, two bell
 * towers), the Evergrove (a ring of elven houses under one enormous tree, with the emperor's flet up in it),
 * and the great den of Fangmarch (a palisade of acacia round a fighting ring and the king's long hall).
 * Like the older places they are built block by block here, on the helpers in Built.
 */
public final class Places {
    private Places() {}

    private static BlockState stairs(BlockState s, Direction high) {
        return s.with(StairsBlock.FACING, high);
    }

    private static BlockState hanging(BlockState lantern) {
        return lantern.with(LanternBlock.HANGING, true);
    }

    private static BlockState top(BlockState slab) {
        return slab.with(SlabBlock.TYPE, SlabType.TOP);
    }

    /** What the four have in common. */
    abstract static class Place extends Built {
        Place(StructurePieceType type, int cx, int cy, int cz, long seed, BlockBox box) {
            super(type, cx, cy, cz, seed, box);
        }

        Place(StructurePieceType type, NbtCompound nbt) {
            super(type, nbt);
        }

        /** One of the plain game's animals, kept here (a horse in a stable). */
        void animal(StructureWorldAccess world, BlockBox box, EntityType<? extends MobEntity> type, int dx, int dy, int dz) {
            BlockPos p = at(dx, dy, dz);
            if (!box.contains(p)) {
                return;
            }
            MobEntity m = type.create(world.toServerWorld());
            if (m != null) {
                m.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, hash(p.getX(), 2, p.getZ()) % 360, 0);
                m.initialize(world, world.getLocalDifficulty(p), SpawnReason.STRUCTURE, null);
                m.setPersistent();
                world.spawnEntityAndPassengers(m);
            }
        }

        /** A pointed tent of cloth, open on one side. */
        void tent(StructureWorldAccess world, BlockBox box, int tx, int tz, int r, BlockState cloth, Direction open) {
            for (int y = 0; y <= r; y++) {
                int w = r - y;
                for (int x = -w; x <= w; x++) {
                    for (int z = -w; z <= w; z++) {
                        if (Math.max(Math.abs(x), Math.abs(z)) == w) {
                            put(world, box, tx + x, y, tz + z, cloth);
                        }
                    }
                }
            }
            for (int y = 0; y <= 1; y++) {
                put(world, box, tx + open.getOffsetX() * r, y, tz + open.getOffsetZ() * r, AIR);
                put(world, box, tx + open.getOffsetX() * (r - 1), y, tz + open.getOffsetZ() * (r - 1), AIR);
            }
        }

        /** A fenced pen with one gate, for whatever is kept in it. */
        void pen(StructureWorldAccess world, BlockBox box, int x0, int z0, int x1, int z1, BlockState fence, BlockState gate) {
            for (int x = x0; x <= x1; x++) {
                put(world, box, x, 0, z0, fence);
                put(world, box, x, 0, z1, fence);
            }
            for (int z = z0; z <= z1; z++) {
                put(world, box, x0, 0, z, fence);
                put(world, box, x1, 0, z, fence);
            }
            put(world, box, (x0 + x1) / 2, 0, z0, gate);
        }
    }

    // =====================================================================================================
    /**
     * The citadel of Valemont. A high curtain wall with a tower at each corner and one gate under a raised
     * portcullis; inside, a paved way up to the king's keep, the barracks and its drill yard, the stables,
     * two nobles' houses, a smithy that arms the levy, and a tavern.
     */
    public static class Citadel extends Place {
        public static final int HALF = 30, PEOPLE = 17;
        static final Palette HOUSE = new Palette(Blocks.STONE_BRICKS.getDefaultState(), Blocks.CALCITE.getDefaultState(), Blocks.DARK_OAK_LOG.getDefaultState(),
                Blocks.DARK_PRISMARINE_STAIRS.getDefaultState(), Blocks.DARK_PRISMARINE.getDefaultState(), Blocks.DARK_OAK_PLANKS.getDefaultState(),
                Blocks.DARK_OAK_DOOR.getDefaultState(), Blocks.YELLOW_STAINED_GLASS.getDefaultState(), Blocks.LANTERN.getDefaultState());

        Citadel(int cx, int cy, int cz, long seed) {
            super(Worldgen.CITADEL, cx, cy, cz, seed, new BlockBox(cx - HALF, cy, cz - HALF, cx + HALF, cy + 24, cz + HALF));
        }

        public Citadel(NbtCompound nbt) {
            super(Worldgen.CITADEL, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState brick = Blocks.STONE_BRICKS.getDefaultState(), white = Blocks.POLISHED_DIORITE.getDefaultState(), lantern = Blocks.LANTERN.getDefaultState();
            BlockState post = Blocks.DARK_OAK_FENCE.getDefaultState(), red = Blocks.RED_WOOL.getDefaultState(), plank = Blocks.DARK_OAK_PLANKS.getDefaultState();
            Faction v = Faction.VALEMONT;
            BlockPos meet = at(4, 0, 4);
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    boolean way = Math.abs(dx) <= 2 && dz >= -11, square = Math.abs(dx) <= 8 && Math.abs(dz) <= 8;
                    int h = hash(cx + dx, 0, cz + dz) % 6;
                    BlockState floor = square ? ((dx + dz & 1) == 0 ? white : Blocks.POLISHED_ANDESITE.getDefaultState())
                            : way ? (h == 0 ? Blocks.CRACKED_STONE_BRICKS.getDefaultState() : brick) : h == 0 ? Blocks.COARSE_DIRT.getDefaultState() : Blocks.GRASS_BLOCK.getDefaultState();
                    column(world, box, dx, dz, 23, floor, Blocks.DIRT.getDefaultState());
                }
            }
            // The curtain wall: eight high, battlements, and a single gate to the south with its portcullis drawn up.
            for (int d = -HALF; d <= HALF; d++) {
                for (int y = 0; y <= 8; y++) {
                    if (y == 8 && (d & 1) != 0) {
                        continue;
                    }
                    int hh = hash(cx + d, y, cz + 1) % 9;
                    BlockState s = hh == 0 ? Blocks.CRACKED_STONE_BRICKS.getDefaultState() : hh == 1 ? Blocks.MOSSY_STONE_BRICKS.getDefaultState() : brick;
                    put(world, box, d, y, -HALF, s);
                    put(world, box, -HALF, y, d, s);
                    put(world, box, HALF, y, d, s);
                    if (Math.abs(d) > 2 || y > 4) {
                        put(world, box, d, y, HALF, y >= 6 && y <= 7 && Math.abs(d) <= 1 ? red : s);
                    } else if (y == 4) {
                        put(world, box, d, y, HALF, Blocks.IRON_BARS.getDefaultState());
                    }
                }
            }
            for (int sx : new int[]{-1, 1}) {
                for (int sz : new int[]{-1, 1}) {
                    int x0 = Math.min(sx * 24, sx * HALF), x1 = Math.max(sx * 24, sx * HALF), z0 = Math.min(sz * 24, sz * HALF), z1 = Math.max(sz * 24, sz * HALF);
                    fill(world, box, x0, 0, z0, x1, 12, z1, brick);
                    for (int x = x0; x <= x1; x += 2) {
                        for (int z = z0; z <= z1; z += 2) {
                            if (x == x0 || x == x1 || z == z0 || z == z1) {
                                put(world, box, x, 13, z, brick);
                            }
                        }
                    }
                    int mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
                    fill(world, box, mx, 13, mz, mx, 16, mz, post);
                    fill(world, box, mx + 1, 15, mz, mx + 2, 16, mz, red);
                    put(world, box, mx, 17, mz, lantern);
                }
            }
            // The square: a gilded pillar to the kings of Valemont, lamps, and the guild's board.
            fill(world, box, -1, 0, -1, 1, 0, 1, Blocks.CHISELED_STONE_BRICKS.getDefaultState());
            fill(world, box, 0, 1, 0, 0, 3, 0, white);
            put(world, box, 0, 4, 0, Blocks.GOLD_BLOCK.getDefaultState());
            put(world, box, 0, 5, 0, Blocks.LIGHTNING_ROD.getDefaultState());
            for (int d : new int[]{12, 18, 24}) {
                lamp(world, box, 3, d, post, lantern);
                lamp(world, box, -3, d, post, lantern);
            }
            for (int[] c : new int[][]{{-8, -8}, {8, -8}, {-8, 8}, {8, 8}}) {
                lamp(world, box, c[0], c[1], post, lantern);
            }
            put(world, box, 5, 0, 6, LivingWorld.GUILD_BOARD.getDefaultState());
            put(world, box, 5, 1, 6, lantern);

            // North: the keep. A throne hall below, the king's rooms above, a turret at each corner.
            fill(world, box, -10, 0, -28, 10, 13, -12, brick);
            fill(world, box, -9, 0, -27, 9, 12, -13, AIR);
            fill(world, box, -9, 6, -27, 9, 6, -13, plank);
            fill(world, box, -10, 13, -28, 10, 13, -12, brick);
            for (int d = -10; d <= 10; d += 2) {
                for (int[] at : new int[][]{{d, -28}, {d, -12}}) {
                    put(world, box, at[0], 14, at[1], brick);
                }
            }
            for (int d = -28; d <= -12; d += 2) {
                put(world, box, -10, 14, d, brick);
                put(world, box, 10, 14, d, brick);
            }
            for (int[] c : new int[][]{{-10, -28}, {10, -28}, {-10, -12}, {10, -12}}) {
                fill(world, box, c[0] - 1, 0, c[1] - 1, c[0] + 1, 17, c[1] + 1, white);
                put(world, box, c[0], 18, c[1], Blocks.DARK_PRISMARINE.getDefaultState());
                put(world, box, c[0], 19, c[1], Blocks.DARK_PRISMARINE_SLAB.getDefaultState());
            }
            fill(world, box, -1, 0, -12, 1, 3, -12, AIR);
            fill(world, box, -2, 5, -11, 2, 5, -11, red);   // the king's colours over the door
            for (int x : new int[]{-7, -4, 4, 7}) {
                fill(world, box, x, 2, -12, x, 3, -12, Blocks.YELLOW_STAINED_GLASS.getDefaultState());
                fill(world, box, x, 9, -12, x, 10, -12, Blocks.YELLOW_STAINED_GLASS.getDefaultState());
            }
            for (int z : new int[]{-24, -20, -16}) {
                for (int s : new int[]{-10, 10}) {
                    fill(world, box, s, 2, z, s, 3, z, Blocks.YELLOW_STAINED_GLASS.getDefaultState());
                    fill(world, box, s, 9, z, s, 10, z, Blocks.YELLOW_STAINED_GLASS.getDefaultState());
                }
                for (int s : new int[]{-5, 5}) {
                    fill(world, box, s, 0, z, s, 5, z, Blocks.QUARTZ_PILLAR.getDefaultState());
                    put(world, box, s + (s < 0 ? 1 : -1), 4, z, lantern);
                    put(world, box, s + (s < 0 ? 1 : -1), 3, z, Blocks.STONE_BRICK_WALL.getDefaultState());
                }
            }
            for (int z = -24; z <= -13; z++) {
                put(world, box, 0, 0, z, Blocks.RED_CARPET.getDefaultState());
            }
            fill(world, box, -3, 0, -27, 3, 0, -25, Blocks.GOLD_BLOCK.getDefaultState());
            put(world, box, 0, 1, -27, stairs(Blocks.QUARTZ_STAIRS.getDefaultState(), Direction.NORTH));
            fill(world, box, -1, 2, -28, 1, 5, -28, red);
            put(world, box, 0, 4, -28, Blocks.GOLD_BLOCK.getDefaultState());
            for (int y = 0; y <= 7; y++) {
                put(world, box, 9, y, -27, Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.WEST));
            }
            bed(world, box, -8, 7, -26, Direction.NORTH, Blocks.RED_BED.getDefaultState());
            fill(world, box, -4, 7, -27, -2, 8, -27, Blocks.BOOKSHELF.getDefaultState());
            chest(world, box, random, 2, 7, -27, "chests/keep");
            put(world, box, 0, 12, -20, hanging(lantern));
            folk(world, box, 0, 1, -25, Look.VALE_KING, Job.LEADER, v, null, meet);
            folk(world, box, -3, 0, -22, Look.VALE_KNIGHT, Job.GUARD, v, null, meet);
            folk(world, box, 3, 0, -22, Look.VALE_KNIGHT, Job.GUARD, v, null, meet);

            // West: the barracks and its drill yard; south of them the stables.
            house(world, box, -26, -8, -14, 2, 1, Direction.EAST, HOUSE);
            for (int z = -6; z <= 0; z += 2) {
                bed(world, box, -24, 0, z, Direction.WEST, Blocks.RED_BED.getDefaultState());
            }
            put(world, box, -16, 0, -7, Blocks.CHEST.getDefaultState());
            fill(world, box, -26, -1, 5, -14, -1, 15, Blocks.SAND.getDefaultState());
            for (int d = -26; d <= -14; d++) {
                put(world, box, d, 0, 5, post);
                put(world, box, d, 0, 15, post);
            }
            for (int d = 5; d <= 15; d++) {
                put(world, box, -26, 0, d, post);
                put(world, box, -14, 0, d, d >= 9 && d <= 11 ? AIR : post);
            }
            for (int[] t : new int[][]{{-24, 7}, {-24, 13}, {-20, 7}, {-20, 13}}) {
                put(world, box, t[0], 0, t[1], Blocks.HAY_BLOCK.getDefaultState());
                put(world, box, t[0], 1, t[1], Blocks.TARGET.getDefaultState());
            }
            folk(world, box, -18, 0, 10, Look.VALE_KNIGHT, Job.GUARD, v, at(-22, 0, -4), meet);
            folk(world, box, -21, 0, 10, Look.VALE_KNIGHT, Job.GUARD, v, at(-22, 0, -2), meet);
            for (int[] c : new int[][]{{-26, 18}, {-14, 18}, {-26, 26}, {-14, 26}, {-20, 18}, {-20, 26}}) {
                fill(world, box, c[0], 0, c[1], c[0], 3, c[1], Blocks.DARK_OAK_LOG.getDefaultState());
            }
            fill(world, box, -27, 4, 17, -13, 4, 27, Blocks.DARK_PRISMARINE_SLAB.getDefaultState());
            for (int x = -25; x <= -15; x++) {
                if (x != -20) {
                    put(world, box, x, 0, 26, post);
                }
                put(world, box, x, 0, 22, x % 3 == 0 ? AIR : post);
            }
            for (int z = 19; z <= 25; z++) {
                put(world, box, -26, 0, z, post);
            }
            put(world, box, -25, 0, 25, Blocks.HAY_BLOCK.getDefaultState());
            put(world, box, -15, 0, 25, Blocks.HAY_BLOCK.getDefaultState());
            put(world, box, -22, 0, 25, Blocks.WATER_CAULDRON.getDefaultState().with(net.minecraft.block.LeveledCauldronBlock.LEVEL, 3));
            animal(world, box, EntityType.HORSE, -23, 0, 24);
            animal(world, box, EntityType.HORSE, -17, 0, 24);
            folk(world, box, -18, 0, 20, Look.HUMAN_FARMER, Job.FARMER, v, at(-7, 0, 22), meet);

            // East: two nobles' houses, and south of them the smithy.
            house(world, box, 13, -9, 25, 0, 2, Direction.WEST, HOUSE);
            put(world, box, 23, 0, -8, Blocks.CHEST.getDefaultState());
            fill(world, box, 16, 0, -1, 18, 0, -1, Blocks.BOOKSHELF.getDefaultState());
            bed(world, box, 23, 5, -6, Direction.NORTH, Blocks.PURPLE_BED.getDefaultState());
            folk(world, box, 16, 0, -5, Look.VALE_NOBLE, Job.MERCHANT, v, at(21, 5, -4), meet);
            house(world, box, 13, 4, 25, 13, 2, Direction.WEST, HOUSE);
            bed(world, box, 23, 5, 7, Direction.NORTH, Blocks.PURPLE_BED.getDefaultState());
            put(world, box, 23, 0, 12, Blocks.JUKEBOX.getDefaultState());
            folk(world, box, 16, 0, 8, Look.VALE_NOBLE, Job.VILLAGER, v, at(21, 5, 9), meet);
            house(world, box, 13, 17, 21, 25, 1, Direction.NORTH, Worldgen.Town.STONE);
            fill(world, box, 13, 0, 19, 13, 2, 23, AIR);
            put(world, box, 20, 0, 24, Blocks.BLAST_FURNACE.getDefaultState());
            put(world, box, 18, 0, 24, Blocks.ANVIL.getDefaultState());
            put(world, box, 16, 0, 24, Blocks.SMITHING_TABLE.getDefaultState());
            put(world, box, 20, 0, 18, Blocks.GRINDSTONE.getDefaultState());
            folk(world, box, 17, 0, 21, Look.HUMAN_INNKEEPER, Job.SMITH, v, at(19, 0, 20), meet);

            // By the gate: the tavern, and a servants' house.
            house(world, box, 5, 18, 11, 26, 2, Direction.WEST, HOUSE);
            fill(world, box, 7, 0, 25, 10, 0, 25, Blocks.BARREL.getDefaultState());
            put(world, box, 10, 0, 20, post);
            put(world, box, 10, 1, 20, Blocks.DARK_OAK_PRESSURE_PLATE.getDefaultState());
            bed(world, box, 9, 5, 24, Direction.SOUTH, Blocks.BROWN_BED.getDefaultState());
            folk(world, box, 8, 0, 22, Look.HUMAN_MERCHANT, Job.INNKEEPER, v, at(8, 5, 21), meet);
            house(world, box, -11, 18, -5, 26, 1, Direction.EAST, HOUSE);
            bed(world, box, -10, 0, 24, Direction.SOUTH, Blocks.GRAY_BED.getDefaultState());
            bed(world, box, -8, 0, 24, Direction.SOUTH, Blocks.GRAY_BED.getDefaultState());
            folk(world, box, -7, 0, 13, Look.HUMAN_FARMER, Job.VILLAGER, v, at(-8, 0, 21), meet);
            // Sellswords, come for the king's coin.
            folk(world, box, 7, 0, 8, Look.HUMAN_SWORDSMAN, Job.ADVENTURER, v, at(8, 5, 19), meet);
            folk(world, box, 7, 0, 3, Look.HUMAN_SWORDSMAN, Job.ADVENTURER, v, at(9, 5, 19), meet);
            // The watch.
            for (int[] g : new int[][]{{-4, 27}, {4, 27}, {-21, -21}, {21, -21}}) {
                folk(world, box, g[0], 0, g[1], Look.VALE_KNIGHT, Job.GUARD, v, null, meet);
            }
        }
    }

    // =====================================================================================================
    /**
     * The cathedral close of Solenne: a low white wall round lawns and flower beds, and in the middle the
     * cathedral, white and gold with two bell towers, a round window over the altar, and the pontiff before
     * it. Beside it the hospice where the priestesses heal, the paladins' house and yard, a pilgrims' hostel
     * and a silversmith.
     */
    public static class Cathedral extends Place {
        public static final int HALF = 26, PEOPLE = 17;
        static final Palette HOUSE = new Palette(Blocks.QUARTZ_BRICKS.getDefaultState(), Blocks.SMOOTH_QUARTZ.getDefaultState(), Blocks.QUARTZ_PILLAR.getDefaultState(),
                Blocks.PRISMARINE_BRICK_STAIRS.getDefaultState(), Blocks.PRISMARINE_BRICKS.getDefaultState(), Blocks.BIRCH_PLANKS.getDefaultState(),
                Blocks.BIRCH_DOOR.getDefaultState(), Blocks.LIGHT_BLUE_STAINED_GLASS.getDefaultState(), Blocks.LANTERN.getDefaultState());

        Cathedral(int cx, int cy, int cz, long seed) {
            super(Worldgen.CATHEDRAL, cx, cy, cz, seed, new BlockBox(cx - HALF, cy, cz - HALF, cx + HALF, cy + 30, cz + HALF));
        }

        public Cathedral(NbtCompound nbt) {
            super(Worldgen.CATHEDRAL, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState quartz = Blocks.SMOOTH_QUARTZ.getDefaultState(), qbrick = Blocks.QUARTZ_BRICKS.getDefaultState(), pillar = Blocks.QUARTZ_PILLAR.getDefaultState();
            BlockState gold = Blocks.GOLD_BLOCK.getDefaultState(), lantern = Blocks.LANTERN.getDefaultState(), blue = Blocks.LIGHT_BLUE_STAINED_GLASS.getDefaultState();
            BlockState yellow = Blocks.YELLOW_STAINED_GLASS.getDefaultState();
            Faction so = Faction.SOLENNE;
            BlockPos meet = at(0, 0, 9);
            BlockState[] flowers = {Blocks.WHITE_TULIP.getDefaultState(), Blocks.LILY_OF_THE_VALLEY.getDefaultState(), Blocks.AZURE_BLUET.getDefaultState(), Blocks.OXEYE_DAISY.getDefaultState()};
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    boolean way = Math.abs(dx) <= 2 && dz >= 2 || Math.abs(dz - 9) <= 1 && Math.abs(dx) <= 20;
                    column(world, box, dx, dz, 29, way ? ((dx + dz & 1) == 0 ? quartz : Blocks.DIORITE.getDefaultState()) : Blocks.GRASS_BLOCK.getDefaultState(), Blocks.DIRT.getDefaultState());
                    boolean bed = (Math.abs(dx) == 4 || Math.abs(dx) == 5) && dz >= 12 && dz <= 22 || (Math.abs(dx) >= 10 && Math.abs(dx) <= 11) && dz >= 3 && dz <= 6;
                    if (bed) {
                        put(world, box, dx, 0, dz, flowers[hash(cx + dx, 4, cz + dz) % flowers.length]);
                    }
                }
            }
            // The close's wall: low and white, a lamp on every sixth pier, and an arch at the gate.
            for (int d = -HALF; d <= HALF; d++) {
                for (int[] at : new int[][]{{d, -HALF}, {d, HALF}, {-HALF, d}, {HALF, d}}) {
                    if (at[1] == HALF && Math.abs(d) <= 2) {
                        continue;
                    }
                    boolean pier = Math.floorMod(d, 6) == 2;
                    fill(world, box, at[0], 0, at[1], at[0], pier ? 3 : 2, at[1], pier ? pillar : quartz);
                    put(world, box, at[0], pier ? 4 : 3, at[1], pier ? lantern : Blocks.QUARTZ_SLAB.getDefaultState());
                }
            }
            for (int s : new int[]{-3, 3}) {
                fill(world, box, s, 0, HALF, s, 5, HALF, pillar);
            }
            fill(world, box, -3, 6, HALF, 3, 6, HALF, quartz);
            put(world, box, 0, 7, HALF, gold);

            // The cathedral. Nave x -8..8, z -24..2; walls twelve high under a steep white roof.
            fill(world, box, -8, 0, -24, 8, 11, 2, qbrick);
            fill(world, box, -7, 0, -23, 7, 11, 1, AIR);
            for (int dx = -7; dx <= 7; dx++) {
                for (int dz = -23; dz <= 1; dz++) {
                    put(world, box, dx, -1, dz, (dx + dz & 1) == 0 ? quartz : Blocks.LIGHT_BLUE_TERRACOTTA.getDefaultState());
                }
            }
            for (int i = 0; i <= 9; i++) {   // the roof, and the gables under it at each end
                int a = -9 + i, b = 9 - i, y = 12 + i;
                for (int z = -25; z <= 3; z++) {
                    if (a == b) {
                        put(world, box, a, y, z, quartz);
                    } else {
                        put(world, box, a, y, z, stairs(Blocks.QUARTZ_STAIRS.getDefaultState(), Direction.EAST));
                        put(world, box, b, y, z, stairs(Blocks.QUARTZ_STAIRS.getDefaultState(), Direction.WEST));
                    }
                }
                for (int x = a + 1; x <= b - 1; x++) {
                    put(world, box, x, y, -24, qbrick);
                    put(world, box, x, y, 2, qbrick);
                }
            }
            for (int z = -22; z <= 0; z += 2) {   // tall windows, blue and gold by turns, between piers
                boolean window = Math.floorMod(z, 4) == 2;
                for (int s : new int[]{-8, 8}) {
                    if (window) {
                        fill(world, box, s, 3, z, s, 8, z, Math.floorMod(z, 8) == 2 ? blue : yellow);
                    } else {
                        fill(world, box, s, 0, z, s, 11, z, pillar);
                    }
                }
            }
            for (int dx = -3; dx <= 3; dx++) {   // the round window over the altar, and its twin over the door
                for (int dy = -3; dy <= 3; dy++) {
                    int d = dx * dx + dy * dy;
                    if (d <= 10) {
                        BlockState g = d <= 1 ? yellow : d <= 5 ? blue : yellow;
                        put(world, box, dx, 9 + dy, -24, g);
                        put(world, box, dx, 12 + dy, 2, g);
                    }
                }
            }
            fill(world, box, -1, 0, 2, 1, 4, 2, AIR);
            put(world, box, -1, 4, 2, stairs(Blocks.QUARTZ_STAIRS.getDefaultState(), Direction.WEST).with(StairsBlock.HALF, net.minecraft.block.enums.BlockHalf.TOP));
            put(world, box, 1, 4, 2, stairs(Blocks.QUARTZ_STAIRS.getDefaultState(), Direction.EAST).with(StairsBlock.HALF, net.minecraft.block.enums.BlockHalf.TOP));
            for (int z = -17; z <= 1; z++) {
                put(world, box, 0, 0, z, Blocks.LIGHT_BLUE_CARPET.getDefaultState());
            }
            for (int z = -15; z <= -3; z += 2) {   // the pews
                for (int x = 2; x <= 6; x++) {
                    put(world, box, x, 0, z, stairs(Blocks.BIRCH_STAIRS.getDefaultState(), Direction.SOUTH));
                    put(world, box, -x, 0, z, stairs(Blocks.BIRCH_STAIRS.getDefaultState(), Direction.SOUTH));
                }
            }
            for (int z : new int[]{-6, -12, -18}) {
                fill(world, box, 0, 16, z, 0, 20, z, Blocks.CHAIN.getDefaultState());
                put(world, box, 0, 15, z, hanging(lantern));
                for (int s : new int[]{-5, 5}) {
                    fill(world, box, s, 9, z, s, 13, z, Blocks.CHAIN.getDefaultState());
                    put(world, box, s, 8, z, hanging(lantern));
                    put(world, box, s, 14, z, quartz);
                }
            }
            fill(world, box, -5, 0, -23, 5, 0, -19, quartz);   // the dais and the altar
            fill(world, box, -1, 1, -22, 1, 1, -22, pillar);
            put(world, box, 0, 2, -22, Blocks.SEA_LANTERN.getDefaultState());
            for (int s : new int[]{-4, 4}) {
                fill(world, box, s, 1, -23, s, 3, -23, gold);
                put(world, box, s, 4, -23, lantern);
            }
            folk(world, box, 0, 1, -20, Look.PONTIFF, Job.LEADER, so, null, meet);
            folk(world, box, -4, 1, -20, Look.PALADIN, Job.GUARD, so, null, meet);
            folk(world, box, 4, 1, -20, Look.PALADIN, Job.GUARD, so, null, meet);
            // The two bell towers, either side of the door.
            for (int s : new int[]{-1, 1}) {
                int tx = s * 11;
                fill(world, box, tx - 2, 0, -2, tx + 2, 21, 2, qbrick);
                for (int[] c : new int[][]{{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) {
                    fill(world, box, tx + c[0], 0, c[1], tx + c[0], 21, c[1], pillar);
                }
                fill(world, box, tx - 1, 16, -1, tx + 1, 19, 1, AIR);
                fill(world, box, tx - 1, 17, -2, tx + 1, 19, -2, AIR);
                fill(world, box, tx - 1, 17, 2, tx + 1, 19, 2, AIR);
                fill(world, box, tx - 2, 17, -1, tx - 2, 19, 1, AIR);
                fill(world, box, tx + 2, 17, -1, tx + 2, 19, 1, AIR);
                put(world, box, tx, 19, 0, Blocks.BELL.getDefaultState().with(BellBlock.ATTACHMENT, Attachment.CEILING));
                fill(world, box, tx - 2, 20, -2, tx + 2, 20, 2, quartz);
                fill(world, box, tx - 1, 22, -1, tx + 1, 22, 1, gold);
                put(world, box, tx, 23, 0, gold);
                put(world, box, tx, 24, 0, Blocks.LIGHTNING_ROD.getDefaultState());
                fill(world, box, tx, 6, 3, tx, 9, 3, AIR);
                fill(world, box, tx, 6, 2, tx, 9, 2, blue);
            }
            folk(world, box, -3, 0, 4, Look.PALADIN, Job.GUARD, so, null, meet);
            folk(world, box, 3, 0, 4, Look.PALADIN, Job.GUARD, so, null, meet);

            // West: the hospice. East: the paladins' house, and their yard.
            house(world, box, -24, -15, -13, -5, 1, Direction.EAST, HOUSE);
            for (int z = -13; z <= -7; z += 2) {
                bed(world, box, -22, 0, z, Direction.WEST, Blocks.WHITE_BED.getDefaultState());
            }
            put(world, box, -15, 0, -14, Blocks.BREWING_STAND.getDefaultState());
            put(world, box, -17, 0, -14, Blocks.WATER_CAULDRON.getDefaultState().with(net.minecraft.block.LeveledCauldronBlock.LEVEL, 3));
            folk(world, box, -17, 0, -10, Look.PRIESTESS, Job.HEALER, so, at(-20, 0, -6), meet);
            folk(world, box, -11, 0, -8, Look.PRIESTESS, Job.HEALER, so, at(-19, 0, -6), meet);
            house(world, box, 13, -15, 24, -5, 1, Direction.WEST, HOUSE);
            for (int z = -13; z <= -7; z += 2) {
                bed(world, box, 22, 0, z, Direction.EAST, Blocks.LIGHT_BLUE_BED.getDefaultState());
            }
            put(world, box, 15, 0, -14, Blocks.GRINDSTONE.getDefaultState());
            fill(world, box, 13, -1, -2, 23, -1, 6, Blocks.SMOOTH_SANDSTONE.getDefaultState());
            for (int[] t : new int[][]{{22, -1}, {22, 5}, {18, -1}}) {
                put(world, box, t[0], 0, t[1], Blocks.HAY_BLOCK.getDefaultState());
                put(world, box, t[0], 1, t[1], Blocks.TARGET.getDefaultState());
            }
            folk(world, box, 16, 0, 2, Look.PALADIN, Job.GUARD, so, at(20, 0, -10), meet);
            folk(world, box, 19, 0, 3, Look.PALADIN, Job.GUARD, so, at(20, 0, -8), meet);

            // South-west: the pilgrims' hostel and a fountain. South-east: the silversmith, and a stall of candles and books.
            house(world, box, -24, 12, -14, 22, 2, Direction.EAST, HOUSE);
            for (int z = 14; z <= 20; z += 3) {
                bed(world, box, -22, 5, z, Direction.WEST, Blocks.WHITE_BED.getDefaultState());
            }
            fill(world, box, -23, 0, 21, -20, 0, 21, Blocks.BARREL.getDefaultState());
            put(world, box, -17, 0, 14, Blocks.SMOKER.getDefaultState());
            folk(world, box, -18, 0, 17, Look.HUMAN_INNKEEPER, Job.INNKEEPER, so, at(-17, 5, 17), meet);
            fill(world, box, -10, 0, 14, -8, 0, 16, quartz);
            put(world, box, -9, 0, 15, Blocks.WATER.getDefaultState());
            fill(world, box, -9, -1, 15, -9, -1, 15, quartz);
            house(world, box, 14, 13, 24, 21, 1, Direction.WEST, HOUSE);
            put(world, box, 23, 0, 20, Blocks.BLAST_FURNACE.getDefaultState());
            put(world, box, 21, 0, 20, Blocks.ANVIL.getDefaultState());
            put(world, box, 19, 0, 20, Blocks.SMITHING_TABLE.getDefaultState());
            put(world, box, 23, 0, 14, Blocks.CHEST.getDefaultState());
            folk(world, box, 18, 0, 17, Look.HUMAN_MERCHANT, Job.SMITH, so, at(22, 0, 17), meet);
            for (int[] c : new int[][]{{7, 13}, {9, 13}, {7, 15}, {9, 15}}) {
                fill(world, box, c[0], 0, c[1], c[0], 2, c[1], Blocks.BIRCH_FENCE.getDefaultState());
            }
            fill(world, box, 7, 3, 13, 9, 3, 15, Blocks.LIGHT_BLUE_WOOL.getDefaultState());
            put(world, box, 8, 0, 15, Blocks.BARREL.getDefaultState());
            folk(world, box, 8, 0, 14, Look.HUMAN_MERCHANT, Job.MERCHANT, so, at(-17, 5, 19), meet);
            put(world, box, 4, 0, 23, LivingWorld.GUILD_BOARD.getDefaultState());
            put(world, box, 4, 1, 23, lantern);
            // Pilgrims, and a sister in the garden.
            folk(world, box, -3, 0, 7, Look.HUMAN_FARMER, Job.VILLAGER, so, at(-17, 5, 15), meet);
            folk(world, box, 5, 0, 9, Look.HUMAN_FARMER, Job.VILLAGER, so, at(-17, 5, 16), meet);
            folk(world, box, -8, 0, 19, Look.PRIESTESS, Job.VILLAGER, so, at(-18, 0, -6), meet);
            folk(world, box, -4, 0, 23, Look.PALADIN, Job.GUARD, so, null, meet);
            folk(world, box, 6, 0, 24, Look.PALADIN, Job.GUARD, so, null, meet);
        }
    }

    // =====================================================================================================
    /**
     * The Evergrove: no wall but a hedge. One enormous tree stands in the middle, a stair winding up its
     * trunk to the emperor's flet among the branches; round it, under soul-blue lamps, the school of
     * sorcery, the bowyer's, a lodge, the elves' houses, a moon pool, and a paddock of Tensura's unicorns.
     */
    public static class Grove extends Place {
        public static final int HALF = 26, PEOPLE = 16, FLET = 10;
        static final Palette HOUSE = new Palette(Blocks.MOSSY_STONE_BRICKS.getDefaultState(), Blocks.BIRCH_PLANKS.getDefaultState(), Blocks.OAK_LOG.getDefaultState(),
                Blocks.WARPED_STAIRS.getDefaultState(), Blocks.WARPED_PLANKS.getDefaultState(), Blocks.BIRCH_PLANKS.getDefaultState(),
                Blocks.BIRCH_DOOR.getDefaultState(), Blocks.GLASS.getDefaultState(), Blocks.SOUL_LANTERN.getDefaultState());
        /** The cells the stair climbs: a square ring three out from the trunk's middle, starting on its south side and going round by the east. */
        public static final int[][] RING = new int[24][];

        static {
            int i = 0;
            for (int x = 0; x <= 3; x++) {
                RING[i++] = new int[]{x, 3};
            }
            for (int z = 2; z >= -3; z--) {
                RING[i++] = new int[]{3, z};
            }
            for (int x = 2; x >= -3; x--) {
                RING[i++] = new int[]{x, -3};
            }
            for (int z = -2; z <= 3; z++) {
                RING[i++] = new int[]{-3, z};
            }
            for (int x = -2; x <= -1; x++) {
                RING[i++] = new int[]{x, 3};
            }
        }

        Grove(int cx, int cy, int cz, long seed) {
            super(Worldgen.GROVE, cx, cy, cz, seed, new BlockBox(cx - HALF, cy, cz - HALF, cx + HALF, cy + 34, cz + HALF));
        }

        public Grove(NbtCompound nbt) {
            super(Worldgen.GROVE, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState soul = Blocks.SOUL_LANTERN.getDefaultState(), post = Blocks.BIRCH_FENCE.getDefaultState(), plank = Blocks.BIRCH_PLANKS.getDefaultState();
            BlockState bark = Blocks.DARK_OAK_LOG.getDefaultState(), hedge = Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
            BlockState leaf = Blocks.AZALEA_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true), bloom = Blocks.FLOWERING_AZALEA_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
            BlockState[] flowers = {Blocks.ALLIUM.getDefaultState(), Blocks.BLUE_ORCHID.getDefaultState(), Blocks.LILY_OF_THE_VALLEY.getDefaultState(), Blocks.CORNFLOWER.getDefaultState()};
            Faction e = Faction.EVERGROVE;
            BlockPos meet = at(3, 0, 9);
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    double r = Math.sqrt(dx * dx + dz * dz);
                    if (r > HALF + 0.5) {
                        continue;
                    }
                    boolean spoke = Math.abs(dx) <= 1 || Math.abs(dz) <= 1, ringway = r >= 7.5 && r < 9.5;
                    int h = hash(cx + dx, 0, cz + dz) % 12;
                    BlockState floor = spoke || ringway ? (h < 3 ? Blocks.MOSS_BLOCK.getDefaultState() : Blocks.DIRT_PATH.getDefaultState())
                            : h < 3 ? Blocks.MOSS_BLOCK.getDefaultState() : h == 3 ? Blocks.PODZOL.getDefaultState() : Blocks.GRASS_BLOCK.getDefaultState();
                    column(world, box, dx, dz, 33, floor, Blocks.DIRT.getDefaultState());
                    boolean gate = Math.abs(dx) <= 2 || Math.abs(dz) <= 2;
                    if (r >= 24.5 && !gate) {
                        fill(world, box, dx, 0, dz, dx, 1 + hash(cx + dx, 9, cz + dz) % 2, dz, hedge);
                    } else if (!spoke && !ringway && r > 10 && r < 24 && h == 5 && dx < -2 && dz > 2) {
                        put(world, box, dx, 0, dz, flowers[hash(cx + dx, 4, cz + dz) % flowers.length]);   // the garden, in the south-west
                    }
                }
            }
            for (int[] g : new int[][]{{3, 25}, {-3, 25}, {3, -25}, {-3, -25}, {25, 3}, {25, -3}, {-25, 3}, {-25, -3}}) {
                fill(world, box, g[0], 0, g[1], g[0], 3, g[1], Blocks.OAK_LOG.getDefaultState());
                put(world, box, g[0], 4, g[1], soul);
            }
            for (int d : new int[]{13, 19}) {
                for (int s : new int[]{-1, 1}) {
                    lamp(world, box, 2, s * d, post, soul);
                    lamp(world, box, s * d, -2, post, soul);
                }
            }
            // The great tree: a trunk five across and twenty-two high, and a crown that roofs half the grove.
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) < 4) {
                        fill(world, box, dx, 0, dz, dx, 22, dz, bark);
                    }
                }
            }
            for (int dx = -12; dx <= 12; dx++) {
                for (int dz = -12; dz <= 12; dz++) {
                    for (int dy = -5; dy <= 7; dy++) {
                        double d = dx * dx + dz * dz + dy * dy * 3.2;
                        if (d <= 132 && (d < 110 || hash(cx + dx, dy, cz + dz) % 3 != 0) && !(Math.abs(dx) + Math.abs(dz) < 4 && dy <= 0)) {
                            put(world, box, dx, 22 + dy, dz, hash(cx + dx, dy + 40, cz + dz) % 6 == 0 ? bloom : leaf);
                        }
                    }
                }
            }
            for (int[] l : new int[][]{{6, 6}, {-6, 6}, {6, -6}, {-6, -6}, {9, 0}, {-9, 0}, {0, 9}, {0, -9}}) {   // lamps hung from the boughs
                fill(world, box, l[0], 15, l[1], l[0], 18, l[1], Blocks.CHAIN.getDefaultState());
                put(world, box, l[0], 14, l[1], hanging(soul));
            }
            // The flet: a round floor of pale wood among the branches, railed, reached by a stair that winds once round the trunk.
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    int d = dx * dx + dz * dz;
                    boolean trunk = Math.abs(dx) + Math.abs(dz) < 4 && Math.abs(dx) <= 2 && Math.abs(dz) <= 2;
                    if (d > 40 || trunk) {
                        continue;
                    }
                    int ring = ringIndex(dx, dz);
                    if (ring < 12 || ring > 19) {   // (the stair comes up through the floor on the north and west)
                        put(world, box, dx, FLET - 1, dz, plank);
                    }
                    if (d > 29) {
                        put(world, box, dx, FLET, dz, post);
                    }
                }
            }
            for (int i = 0; i < 20; i++) {
                BlockState slab = Blocks.BIRCH_SLAB.getDefaultState();
                put(world, box, RING[i][0], i / 2, RING[i][1], (i & 1) == 0 ? slab : top(slab));
                fill(world, box, RING[i][0], i / 2 + 1, RING[i][1], RING[i][0], i / 2 + 3, RING[i][1], AIR);
            }
            put(world, box, 5, FLET, 0, stairs(Blocks.WARPED_STAIRS.getDefaultState(), Direction.EAST));   // the throne, its back to the east
            put(world, box, 5, FLET, -1, Blocks.FLOWERING_AZALEA.getDefaultState());
            put(world, box, 5, FLET, 1, Blocks.FLOWERING_AZALEA.getDefaultState());
            put(world, box, 0, FLET + 3, 4, hanging(soul));
            put(world, box, 0, FLET + 4, 4, leaf);
            folk(world, box, 4, FLET, 0, Look.ELF_EMPEROR, Job.LEADER, e, null, meet);
            folk(world, box, 3, FLET, -3, Look.ELF_WARDEN, Job.GUARD, e, null, meet);
            folk(world, box, 3, FLET, 3, Look.ELF_WARDEN, Job.GUARD, e, null, meet);

            // North-east: the school of sorcery, two floors of books.
            house(world, box, 8, -19, 18, -9, 2, Direction.WEST, HOUSE);
            fill(world, box, 10, 0, -18, 16, 2, -18, Blocks.BOOKSHELF.getDefaultState());
            put(world, box, 13, 0, -14, Blocks.ENCHANTING_TABLE.getDefaultState());
            put(world, box, 17, 0, -11, Blocks.BREWING_STAND.getDefaultState());
            put(world, box, 17, 0, -13, Blocks.LECTERN.getDefaultState());
            fill(world, box, 10, 5, -18, 16, 6, -18, Blocks.BOOKSHELF.getDefaultState());
            bed(world, box, 16, 5, -11, Direction.EAST, Blocks.CYAN_BED.getDefaultState());
            put(world, box, 13, 0, -10, Blocks.AMETHYST_CLUSTER.getDefaultState());
            folk(world, box, 12, 0, -12, Look.ELF_MAGE, Job.MERCHANT, e, at(14, 5, -13), meet);
            folk(world, box, 6, 0, -9, Look.ELF_MAGE, Job.ADVENTURER, e, at(12, 5, -12), meet);
            folk(world, box, 20, 0, -5, Look.ELF_MAGE, Job.ADVENTURER, e, at(12, 5, -14), meet);
            // North-west: two houses.
            house(world, box, -18, -19, -11, -12, 1, Direction.SOUTH, HOUSE);
            bed(world, box, -17, 0, -17, Direction.NORTH, Blocks.LIME_BED.getDefaultState());
            put(world, box, -12, 0, -18, Blocks.CHEST.getDefaultState());
            folk(world, box, -14, 0, -9, Look.ELF_LADY, Job.VILLAGER, e, at(-14, 0, -15), meet);
            house(world, box, -22, -9, -15, -3, 1, Direction.EAST, HOUSE);
            bed(world, box, -21, 0, -7, Direction.NORTH, Blocks.LIME_BED.getDefaultState());
            put(world, box, -21, 0, -4, Blocks.LOOM.getDefaultState());
            folk(world, box, -12, 0, -6, Look.ELF_LADY, Job.VILLAGER, e, at(-18, 0, -6), meet);
            // South-east: the bowyer's, with butts to shoot at, and the lodge where guests are fed.
            house(world, box, 9, 5, 17, 12, 1, Direction.WEST, HOUSE);
            put(world, box, 16, 0, 6, Blocks.FLETCHING_TABLE.getDefaultState());
            put(world, box, 16, 0, 11, Blocks.CHEST.getDefaultState());
            put(world, box, 14, 0, 11, Blocks.CRAFTING_TABLE.getDefaultState());
            for (int[] t : new int[][]{{20, 6}, {20, 9}}) {
                put(world, box, t[0], 0, t[1], Blocks.HAY_BLOCK.getDefaultState());
                put(world, box, t[0], 1, t[1], Blocks.TARGET.getDefaultState());
            }
            folk(world, box, 12, 0, 8, Look.ELF_WARDEN, Job.SMITH, e, at(14, 0, 9), meet);
            house(world, box, 4, 15, 12, 21, 1, Direction.NORTH, HOUSE);
            fill(world, box, 5, 0, 20, 7, 0, 20, Blocks.BARREL.getDefaultState());
            put(world, box, 11, 0, 20, Blocks.SMOKER.getDefaultState());
            put(world, box, 9, 0, 17, post);
            put(world, box, 9, 1, 17, Blocks.BIRCH_PRESSURE_PLATE.getDefaultState());
            folk(world, box, 8, 0, 18, Look.ELF_LADY, Job.INNKEEPER, e, at(6, 0, 17), meet);
            // South-west: the moon pool, lit from beneath, and the healer who keeps it.
            for (int dx = -5; dx <= 5; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    int d = dx * dx + dz * dz;
                    if (d <= 16) {
                        put(world, box, -12 + dx, 0, 12 + dz, AIR);
                        put(world, box, -12 + dx, -1, 12 + dz, Blocks.WATER.getDefaultState());
                        put(world, box, -12 + dx, -2, 12 + dz, d % 5 == 0 ? Blocks.SEA_LANTERN.getDefaultState() : Blocks.PRISMARINE.getDefaultState());
                        if (hash(cx + dx, 6, cz + dz) % 7 == 0) {
                            put(world, box, -12 + dx, 0, 12 + dz, Blocks.LILY_PAD.getDefaultState());
                        }
                    } else if (d <= 27) {
                        put(world, box, -12 + dx, 0, 12 + dz, AIR);
                        put(world, box, -12 + dx, -1, 12 + dz, Blocks.MOSSY_STONE_BRICKS.getDefaultState());
                    }
                }
            }
            folk(world, box, -6, 0, 9, Look.ELF_LADY, Job.HEALER, e, at(-16, 0, -6), meet);
            folk(world, box, -6, 0, 19, Look.ELF_LADY, Job.FARMER, e, at(-13, 0, -15), meet);
            // West: the paddock. (Tensura's unicorn and pegasus, where Tensura is installed.)
            pen(world, box, -22, 3, -15, 8, post, Blocks.BIRCH_FENCE_GATE.getDefaultState());
            put(world, box, -21, 0, 7, Blocks.HAY_BLOCK.getDefaultState());
            native_(world, box, -19, 0, 5, "unicorn");
            native_(world, box, -17, 0, 6, "pegasus");
            put(world, box, 4, 0, 9, LivingWorld.GUILD_BOARD.getDefaultState());
            put(world, box, 4, 1, 9, soul);
            for (int[] g : new int[][]{{2, 22}, {-2, -22}, {22, 2}, {-22, -2}}) {
                folk(world, box, g[0], 0, g[1], Look.ELF_WARDEN, Job.GUARD, e, null, meet);
            }
        }

        static int ringIndex(int dx, int dz) {
            for (int i = 0; i < RING.length; i++) {
                if (RING[i][0] == dx && RING[i][1] == dz) {
                    return i;
                }
            }
            return -1;
        }
    }

    // =====================================================================================================
    /**
     * The great den of Fangmarch: a round palisade of acacia with a gate of bone, a sunken ring of sand
     * where anyone may be challenged, the king's long hall, hunters' tents, a cook fire, a smith, and pens
     * of Tensura's cattledeer and hover lizards.
     */
    public static class Den extends Place {
        public static final int HALF = 26, PEOPLE = 16;
        static final Palette HALL = new Palette(Blocks.RED_SANDSTONE.getDefaultState(), Blocks.ORANGE_TERRACOTTA.getDefaultState(), Blocks.ACACIA_LOG.getDefaultState(),
                Blocks.MUD_BRICK_STAIRS.getDefaultState(), Blocks.MUD_BRICKS.getDefaultState(), Blocks.PACKED_MUD.getDefaultState(),
                Blocks.ACACIA_DOOR.getDefaultState(), Blocks.ACACIA_FENCE.getDefaultState(), Blocks.LANTERN.getDefaultState());

        Den(int cx, int cy, int cz, long seed) {
            super(Worldgen.DEN, cx, cy, cz, seed, new BlockBox(cx - HALF, cy, cz - HALF, cx + HALF, cy + 16, cz + HALF));
        }

        public Den(NbtCompound nbt) {
            super(Worldgen.DEN, nbt);
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator, Random random, BlockBox box, ChunkPos chunkPos, BlockPos pivot) {
            BlockState log = Blocks.ACACIA_LOG.getDefaultState(), bone = Blocks.BONE_BLOCK.getDefaultState(), fence = Blocks.ACACIA_FENCE.getDefaultState();
            BlockState fire = Blocks.CAMPFIRE.getDefaultState();
            Faction fm = Faction.FANGMARCH;
            BlockPos meet = at(0, 0, 9);
            for (int dx = -HALF; dx <= HALF; dx++) {
                for (int dz = -HALF; dz <= HALF; dz++) {
                    double r = Math.sqrt(dx * dx + dz * dz);
                    if (r > HALF) {
                        continue;
                    }
                    int h = hash(cx + dx, 0, cz + dz) % 6;
                    column(world, box, dx, dz, 15, h == 0 ? Blocks.COARSE_DIRT.getDefaultState() : h == 1 ? Blocks.PACKED_MUD.getDefaultState() : h == 2 ? Blocks.DIRT_PATH.getDefaultState()
                            : Blocks.GRASS_BLOCK.getDefaultState(), Blocks.DIRT.getDefaultState());
                    if (r >= 24.4 && r < 25.5 && !(dz > 0 && Math.abs(dx) <= 2)) {   // the palisade, with its gate to the south
                        fill(world, box, dx, 0, dz, dx, 3 + hash(cx + dx, 5, cz + dz) % 2, dz, log);
                    }
                    if (r <= 6.5) {   // the fighting ring: sand, a step down
                        put(world, box, dx, -1, dz, AIR);
                        put(world, box, dx, -2, dz, Blocks.SAND.getDefaultState());
                        put(world, box, dx, -3, dz, Blocks.SANDSTONE.getDefaultState());
                    } else if (r <= 7.6) {
                        put(world, box, dx, -1, dz, Blocks.CUT_SANDSTONE.getDefaultState());
                        if (Math.abs(dx) > 1 && Math.abs(dz) > 1 && (dx + dz & 1) == 0) {
                            put(world, box, dx, 0, dz, Blocks.SANDSTONE_WALL.getDefaultState());
                        }
                    }
                }
            }
            for (int s : new int[]{-1, 1}) {   // the gate: two great tusks
                fill(world, box, s * 3, 0, 25, s * 3, 4, 25, bone);
                fill(world, box, s * 2, 5, 25, s * 2, 6, 25, bone);
                put(world, box, s, 7, 25, bone);
                put(world, box, s * 5, 0, 22, fence);
                put(world, box, s * 5, 1, 22, fence);
                put(world, box, s * 5, 2, 22, Blocks.SKELETON_SKULL.getDefaultState());
            }
            for (int[] c : new int[][]{{6, 6}, {-6, 6}, {6, -6}, {-6, -6}}) {
                put(world, box, c[0], 0, c[1], fire);
            }
            folk(world, box, -2, -1, 0, Look.BEAST_WARRIOR, Job.GUARD, fm, at(-14, 0, -5), meet);
            folk(world, box, 2, -1, 0, Look.BEAST_WARRIOR, Job.GUARD, fm, at(14, 0, -5), meet);

            // North: the king's hall, open to its rafters, with a seat of bone and white fur.
            house(world, box, -7, -22, 7, -12, 2, Direction.SOUTH, HALL);
            fill(world, box, -6, 4, -21, 6, 4, -13, AIR);
            fill(world, box, -6, 0, -14, -6, 4, -14, AIR);   // (no ladder: there is no upper floor)
            fill(world, box, -1, 0, -12, 1, 2, -12, AIR);
            fill(world, box, -3, 0, -21, 3, 0, -19, bone);
            fill(world, box, -1, 1, -21, 1, 3, -21, bone);
            put(world, box, 0, 1, -21, Blocks.WHITE_WOOL.getDefaultState());
            put(world, box, 0, 1, -20, Blocks.WHITE_CARPET.getDefaultState());
            for (int s : new int[]{-4, 4}) {
                put(world, box, s, 0, -16, fire);
                put(world, box, s, 0, -20, Blocks.SKELETON_SKULL.getDefaultState());
                put(world, box, s, 6, -17, hanging(Blocks.LANTERN.getDefaultState()));
                put(world, box, s, 7, -17, Blocks.MUD_BRICKS.getDefaultState());
            }
            chest(world, box, random, 5, 0, -21, "chests/keep");
            folk(world, box, 0, 1, -19, Look.BEAST_KING, Job.LEADER, fm, null, meet);
            folk(world, box, -3, 0, -14, Look.BEAST_WARRIOR, Job.GUARD, fm, null, meet);
            folk(world, box, 3, 0, -14, Look.BEAST_WARRIOR, Job.GUARD, fm, null, meet);

            // The hunters' tents, east and west.
            tent(world, box, -15, -6, 3, Blocks.ORANGE_WOOL.getDefaultState(), Direction.EAST);
            tent(world, box, 15, -6, 3, Blocks.WHITE_WOOL.getDefaultState(), Direction.WEST);
            bed(world, box, -16, 0, -7, Direction.NORTH, Blocks.ORANGE_BED.getDefaultState());
            bed(world, box, 16, 0, -7, Direction.NORTH, Blocks.ORANGE_BED.getDefaultState());
            for (int[] rack : new int[][]{{-11, -11}, {9, -11}}) {   // racks of drying hides
                for (int end : new int[]{0, 2}) {
                    fill(world, box, rack[0] + end, 0, rack[1], rack[0] + end, 1, rack[1], fence);
                }
                put(world, box, rack[0] + 1, 1, rack[1], top(Blocks.ACACIA_SLAB.getDefaultState()));
            }
            folk(world, box, -11, 0, -5, Look.BEAST_HUNTER, Job.ADVENTURER, fm, at(-15, 0, -5), meet);
            folk(world, box, 11, 0, -5, Look.BEAST_HUNTER, Job.ADVENTURER, fm, at(15, 0, -5), meet);
            folk(world, box, 0, 0, 13, Look.BEAST_HUNTER, Job.ADVENTURER, fm, at(-14, 0, -7), meet);
            // South-east: the trader's stall and the cook fire.
            for (int[] c : new int[][]{{10, 10}, {12, 10}, {10, 12}, {12, 12}}) {
                fill(world, box, c[0], 0, c[1], c[0], 2, c[1], fence);
            }
            fill(world, box, 10, 3, 10, 12, 3, 12, Blocks.YELLOW_WOOL.getDefaultState());
            put(world, box, 11, 0, 12, Blocks.BARREL.getDefaultState());
            folk(world, box, 11, 0, 11, Look.BEAST_TRADER, Job.MERCHANT, fm, at(14, 0, -7), meet);
            put(world, box, 8, 0, 17, fire);
            put(world, box, 10, 0, 18, Blocks.SMOKER.getDefaultState());
            put(world, box, 10, 0, 16, Blocks.BARREL.getDefaultState());
            put(world, box, 6, 0, 17, stairs(Blocks.ACACIA_STAIRS.getDefaultState(), Direction.WEST));
            put(world, box, 8, 0, 19, stairs(Blocks.ACACIA_STAIRS.getDefaultState(), Direction.SOUTH));
            folk(world, box, 9, 0, 17, Look.BEAST_TRADER, Job.INNKEEPER, fm, at(15, 0, -4), meet);
            // South-west: the smith's tent, and the herd. (Tensura's cattledeer, where Tensura is installed.)
            tent(world, box, -12, 8, 2, Blocks.BROWN_WOOL.getDefaultState(), Direction.EAST);
            put(world, box, -9, 0, 7, Blocks.ANVIL.getDefaultState());
            put(world, box, -9, 0, 9, Blocks.BLAST_FURNACE.getDefaultState());
            folk(world, box, -8, 0, 8, Look.BEAST_WARRIOR, Job.SMITH, fm, at(-12, 0, 8), meet);
            pen(world, box, -16, 12, -9, 18, fence, Blocks.ACACIA_FENCE_GATE.getDefaultState());
            put(world, box, -15, 0, 17, Blocks.HAY_BLOCK.getDefaultState());
            put(world, box, -10, 0, 17, Blocks.WATER_CAULDRON.getDefaultState().with(net.minecraft.block.LeveledCauldronBlock.LEVEL, 3));
            for (int[] c : new int[][]{{-14, 14}, {-12, 16}, {-11, 14}}) {
                native_(world, box, c[0], 0, c[1], "cattledeer");
            }
            folk(world, box, -7, 0, 13, Look.BEAST_HUNTER, Job.FARMER, fm, at(-16, 0, -5), meet);
            // East: the mounts. (Tensura's hover lizards.)
            pen(world, box, 15, 2, 20, 7, fence, Blocks.ACACIA_FENCE_GATE.getDefaultState());
            native_(world, box, 17, 0, 4, "hover_lizard");
            native_(world, box, 18, 0, 5, "hover_lizard");
            put(world, box, 4, 0, 10, LivingWorld.GUILD_BOARD.getDefaultState());
            put(world, box, 4, 1, 10, Blocks.LANTERN.getDefaultState());
            for (int[] g : new int[][]{{-4, 22}, {4, 22}, {-19, -2}, {19, -3}}) {
                folk(world, box, g[0], 0, g[1], Look.BEAST_WARRIOR, Job.GUARD, fm, null, meet);
            }
        }
    }
}
