package zavi.livingworld;

import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.PaneBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.WallBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.StructureWorldAccess;

/**
 * What every building made in code shares: where it stands (its middle,
 * and the level its ground floor is at), and the tools for laying blocks
 * and settling people. Everything is given in the building's own terms:
 * so many blocks east and south of the middle, so many above the ground.
 * A building is made a chunk at a time, so every tool lays only what
 * falls inside the chunk being made.
 */
abstract class Built extends StructurePiece {
    static final BlockState AIR = Blocks.AIR.getDefaultState();
    final int cx, cy, cz;
    final long seed;

    /** What a kind of house is made of. */
    record Palette(BlockState footing, BlockState wall, BlockState frame, BlockState roof, BlockState ridge, BlockState floor, BlockState door, BlockState glass, BlockState lamp) {}

    Built(StructurePieceType type, int cx, int cy, int cz, long seed, BlockBox box) {
        super(type, 0, box);
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        this.seed = seed;
    }

    Built(StructurePieceType type, NbtCompound nbt) {
        super(type, nbt);
        cx = nbt.getInt("cx");
        cy = nbt.getInt("cy");
        cz = nbt.getInt("cz");
        seed = nbt.getLong("seed");
    }

    @Override
    protected void writeNbt(StructureContext context, NbtCompound nbt) {
        nbt.putInt("cx", cx);
        nbt.putInt("cy", cy);
        nbt.putInt("cz", cz);
        nbt.putLong("seed", seed);
    }

    static int hash(int x, int y, int z) {
        int h = x * 73428767 ^ y * 912931 ^ z * 43859273;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        return (h ^ (h >>> 15)) & 0x7fffffff;
    }

    BlockPos at(int dx, int dy, int dz) {
        return new BlockPos(cx + dx, cy + dy, cz + dz);
    }

    void put(StructureWorldAccess world, BlockBox box, int dx, int dy, int dz, BlockState state) {
        BlockPos p = at(dx, dy, dz);
        if (box.contains(p)) {
            world.setBlockState(p, state, 2);
            if (state.getBlock() instanceof FenceBlock || state.getBlock() instanceof WallBlock || state.getBlock() instanceof PaneBlock) {
                world.getChunk(p).markBlockForPostProcessing(p);   // so that it joins up with its neighbours
            }
        }
    }

    void fill(StructureWorldAccess world, BlockBox box, int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        for (int x = Math.max(cx + x0, box.getMinX()); x <= Math.min(cx + x1, box.getMaxX()); x++) {
            for (int z = Math.max(cz + z0, box.getMinZ()); z <= Math.min(cz + z1, box.getMaxZ()); z++) {
                for (int y = y0; y <= y1; y++) {
                    put(world, box, x - cx, y, z - cz, state);
                }
            }
        }
    }

    /** One column made ready to build on: cleared above, floored, and packed underneath down to solid ground. */
    void column(StructureWorldAccess world, BlockBox box, int dx, int dz, int clear, BlockState floor, BlockState under) {
        BlockPos top = at(dx, 0, dz);
        if (!box.contains(top)) {
            return;
        }
        for (int dy = 0; dy <= clear; dy++) {
            BlockPos p = top.up(dy);
            if (!world.getBlockState(p).isAir()) {
                world.setBlockState(p, AIR, 2);
            }
        }
        world.setBlockState(top.down(), floor, 2);
        for (int dy = 2; dy <= 14; dy++) {
            BlockPos p = top.down(dy);
            BlockState s = world.getBlockState(p);
            if (!s.isAir() && s.getFluidState().isEmpty() && s.isOpaque()) {
                break;
            }
            world.setBlockState(p, under, 2);
        }
    }

    void chest(StructureWorldAccess world, BlockBox box, Random random, int dx, int dy, int dz, String table) {
        BlockPos p = at(dx, dy, dz);
        if (box.contains(p)) {
            world.setBlockState(p, Blocks.CHEST.getDefaultState(), 2);
            if (world.getBlockEntity(p) instanceof ChestBlockEntity c) {
                c.setLootTable(RegistryKey.of(RegistryKeys.LOOT_TABLE, LivingWorld.id(table)), random.nextLong());
            }
        }
    }

    void bed(StructureWorldAccess world, BlockBox box, int dx, int dy, int dz, Direction head, BlockState bed) {
        put(world, box, dx, dy, dz, bed.with(BedBlock.FACING, head).with(BedBlock.PART, BedPart.FOOT));
        put(world, box, dx + head.getOffsetX(), dy, dz + head.getOffsetZ(), bed.with(BedBlock.FACING, head).with(BedBlock.PART, BedPart.HEAD));
    }

    void door(StructureWorldAccess world, BlockBox box, int dx, int dy, int dz, Direction outward, BlockState door) {
        BlockState leaf = door.with(DoorBlock.FACING, outward.getOpposite());
        put(world, box, dx, dy, dz, leaf.with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        put(world, box, dx, dy + 1, dz, leaf.with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    /** A lamp on a post. */
    void lamp(StructureWorldAccess world, BlockBox box, int dx, int dz, BlockState post, BlockState lamp) {
        put(world, box, dx, 0, dz, post);
        put(world, box, dx, 1, dz, post);
        put(world, box, dx, 2, dz, lamp);
    }

    /** A blossom tree: a short trunk and a round crown. */
    void tree(StructureWorldAccess world, BlockBox box, int dx, int dz, BlockState log, BlockState leaves) {
        int tall = 4 + hash(cx + dx, 7, cz + dz) % 2;
        BlockState leaf = leaves.contains(LeavesBlock.PERSISTENT) ? leaves.with(LeavesBlock.PERSISTENT, true) : leaves;
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = -1; y <= 2; y++) {
                    int d = x * x + z * z + y * y * 2;
                    if (d <= 6 && (d < 6 || hash(cx + dx + x, y, cz + dz + z) % 3 != 0)) {
                        put(world, box, dx + x, tall + y, dz + z, leaf);
                    }
                }
            }
        }
        for (int y = 0; y < tall; y++) {
            put(world, box, dx, y, dz, log);
        }
    }

    /**
     * A proper house: a footing, walls between corner posts, a real door, windows on every side, a lamp, and
     * a pitched roof of stairs with an overhang. With two storeys the upper one has its own floor, reached
     * by a ladder. Its floor is at ground level; the inside is left empty for whoever fits it out.
     */
    void house(StructureWorldAccess world, BlockBox box, int x0, int z0, int x1, int z1, int storeys, Direction door, Palette p) {
        int top = storeys * 4, mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
        fill(world, box, x0, -1, z0, x1, -1, z1, p.floor);
        fill(world, box, x0, 0, z0, x1, 0, z1, p.footing);
        fill(world, box, x0, 1, z0, x1, top - 1, z1, p.wall);
        if (storeys > 1) {
            fill(world, box, x0, 4, z0, x1, 4, z1, p.frame);
        }
        fill(world, box, x0 + 1, 0, z0 + 1, x1 - 1, top - 1, z1 - 1, AIR);
        for (int[] corner : new int[][]{{x0, z0}, {x0, z1}, {x1, z0}, {x1, z1}}) {
            fill(world, box, corner[0], 0, corner[1], corner[0], top - 1, corner[1], p.frame);
        }
        for (int storey = 0; storey < storeys; storey++) {
            int y = storey * 4 + 1;
            for (Direction side : Direction.Type.HORIZONTAL) {
                boolean alongX = side.getAxis() == Direction.Axis.Z;
                int wx = side == Direction.WEST ? x0 : side == Direction.EAST ? x1 : mx, wz = side == Direction.NORTH ? z0 : side == Direction.SOUTH ? z1 : mz;
                if (side == door && storey == 0) {
                    door(world, box, wx, 0, wz, side, p.door);
                } else {
                    int span = (alongX ? x1 - x0 : z1 - z0) / 2 - 1;
                    for (int d = -span; d <= span; d += 2) {
                        if (d != 0 || span < 2) {
                            put(world, box, wx + (alongX ? d : 0), y, wz + (alongX ? 0 : d), p.glass);
                        }
                    }
                }
            }
        }
        if (storeys > 1) {
            fill(world, box, x0 + 1, 4, z0 + 1, x1 - 1, 4, z1 - 1, p.floor);
            for (int y = 0; y <= 4; y++) {
                put(world, box, x0 + 1, y, z1 - 1, Blocks.LADDER.getDefaultState().with(net.minecraft.block.LadderBlock.FACING, Direction.EAST));
            }
        }
        put(world, box, mx, top - 1, mz, p.lamp.contains(LanternBlock.HANGING) ? p.lamp.with(LanternBlock.HANGING, true) : p.lamp);
        boolean ridgeAlongZ = (z1 - z0) >= (x1 - x0);
        int lo = ridgeAlongZ ? x0 - 1 : z0 - 1, hi = ridgeAlongZ ? x1 + 1 : z1 + 1;
        for (int i = 0; lo + i <= hi - i; i++) {
            int a = lo + i, b = hi - i, y = top + i;
            for (int along = (ridgeAlongZ ? z0 : x0) - 1; along <= (ridgeAlongZ ? z1 : x1) + 1; along++) {
                if (a == b) {
                    put(world, box, ridgeAlongZ ? a : along, y, ridgeAlongZ ? along : a, p.ridge);
                } else {
                    put(world, box, ridgeAlongZ ? a : along, y, ridgeAlongZ ? along : a, p.roof.with(StairsBlock.FACING, ridgeAlongZ ? Direction.EAST : Direction.SOUTH));
                    put(world, box, ridgeAlongZ ? b : along, y, ridgeAlongZ ? along : b, p.roof.with(StairsBlock.FACING, ridgeAlongZ ? Direction.WEST : Direction.NORTH));
                }
            }
            for (int across = a + 1; across <= b - 1; across++) {
                put(world, box, ridgeAlongZ ? across : x0, y, ridgeAlongZ ? z0 : across, p.wall);
                put(world, box, ridgeAlongZ ? across : x1, y, ridgeAlongZ ? z1 : across, p.wall);
            }
        }
    }

    /** A field: rows of a crop on tilled earth, with a channel of water down the middle. */
    void field(StructureWorldAccess world, BlockBox box, int x0, int z0, int x1, int z1, BlockState... crops) {
        int mz = (z0 + z1) / 2;
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (z == mz) {
                    put(world, box, x, -1, z, Blocks.WATER.getDefaultState());
                } else {
                    put(world, box, x, -1, z, Blocks.FARMLAND.getDefaultState().with(net.minecraft.block.FarmlandBlock.MOISTURE, 7));
                    BlockState crop = crops[Math.floorMod(x - x0, crops.length)];
                    var age = crop.getProperties().stream().filter(pr -> pr.getName().equals("age")).findFirst();
                    if (age.isPresent() && age.get() instanceof net.minecraft.state.property.IntProperty ip) {
                        int most = ip.getValues().stream().max(Integer::compare).orElse(0);
                        crop = crop.with(ip, Math.max(0, most - hash(cx + x, 3, cz + z) % 3));
                    }
                    put(world, box, x, 0, z, crop);
                }
            }
        }
    }

    /** Somebody who lives here: placed at their work, and told where home is and where the town gathers. */
    FolkEntity folk(StructureWorldAccess world, BlockBox box, int dx, int dy, int dz, FolkEntity.Look look, FolkEntity.Job job, Faction faction, BlockPos home, BlockPos meet) {
        BlockPos p = at(dx, dy, dz);
        if (!box.contains(p)) {
            return null;
        }
        FolkEntity f = FolkEntity.make(world.toServerWorld(), look, job, faction);
        if (f != null) {
            f.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, hash(p.getX(), 0, p.getZ()) % 360, 0);
            f.settle(home != null ? home : p, p, meet);
            f.setPersistent();
            world.spawnEntityAndPassengers(f);
        }
        return f;
    }

    /** One of Tensura's own people (a goblin, a dwarf) come to live here, where Tensura is installed. */
    void native_(StructureWorldAccess world, BlockBox box, int dx, int dy, int dz, String id) {
        BlockPos p = at(dx, dy, dz);
        if (!box.contains(p)) {
            return;
        }
        try {
            Entity e = Tensura.creature(world.toServerWorld(), id);
            if (e != null) {
                e.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
                if (e instanceof MobEntity m) {
                    m.initialize(world, world.getLocalDifficulty(p), SpawnReason.STRUCTURE, null);
                    m.setPersistent();
                }
                world.spawnEntityAndPassengers(e);
            }
        } catch (RuntimeException | LinkageError ex) {
            LivingWorld.LOG.warn("Could not settle a Tensura {} here ({})", id, ex.toString());
        }
    }

    RaiderEntity raider(StructureWorldAccess world, BlockBox box, int dx, int dz, net.minecraft.entity.EntityType<RaiderEntity> type, BlockPos drum) {
        BlockPos p = at(dx, 0, dz);
        if (!box.contains(p)) {
            return null;
        }
        RaiderEntity r = type.create(world.toServerWorld());
        if (r != null) {
            r.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, hash(p.getX(), 1, p.getZ()) % 360, 0);
            r.initialize(world, world.getLocalDifficulty(p), SpawnReason.STRUCTURE, null);
            r.setCamp(drum);
            world.spawnEntityAndPassengers(r);
        }
        return r;
    }
}
