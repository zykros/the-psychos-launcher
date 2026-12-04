package zavi.livingworld;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

/** The mod's two blocks that do something. */
public final class Blocks2 {
    private Blocks2() {}

    /** A block that is not a whole cube: a post, a lamp, a milestone. Its outline is what a player bumps into. */
    public static class Shaped extends Block {
        private final net.minecraft.util.shape.VoxelShape shape;

        public Shaped(Settings settings, double x0, double y0, double z0, double x1, double y1, double z1) {
            super(settings);
            shape = Block.createCuboidShape(x0, y0, z0, x1, y1, z1);
        }

        @Override
        protected net.minecraft.util.shape.VoxelShape getOutlineShape(BlockState state, net.minecraft.world.BlockView world, BlockPos pos, net.minecraft.block.ShapeContext context) {
            return shape;
        }
    }

    /** A nation's standard: a pole with its cloth, two blocks tall to the eye and one to the touch. Which nation's it is, is which block it is. */
    public static class Standard extends Shaped {
        public Standard(Settings settings) {
            super(settings, 6, 0, 7, 10, 16, 11);
        }
    }

    /** The Labyrinth's four stones: 0 a gate in the Overworld, 1 a dungeon's door, 2 a floor's way on, 3 a floor's way out. Right-click one. */
    public static class Way extends Block {
        private final int what;

        public Way(Settings settings, int what) {
            super(settings);
            this.what = what;
        }

        @Override
        protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
            if (player instanceof ServerPlayerEntity sp) {
                boolean inside = Labyrinth.inside(sp);
                if (what == 0 && !inside) {
                    Labyrinth.gate(sp);
                } else if (what == 1 && !inside) {
                    Labyrinth.door(sp, pos);
                } else if (what == 2 && inside) {
                    Labyrinth.descend(sp, pos);
                } else if (what == 3 && inside) {
                    Labyrinth.leave(sp, "You step out of the Labyrinth.");
                }
            }
            return ActionResult.success(world.isClient);
        }
    }

    /** A guild board: right-click it to join, to see the day's work, and to be paid (see Guild). */
    public static class GuildBoard extends Block {
        public GuildBoard(Settings settings) {
            super(settings);
        }

        @Override
        protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
            if (player instanceof ServerPlayerEntity sp) {
                Guild.read(sp, pos);
            }
            return ActionResult.success(world.isClient);
        }
    }

    /**
     * A war camp's drum: the heart of the camp. While the camp has a
     * chief, raiders gather to the drum up to the camp's strength; if the
     * chief was slain and the days have passed, it is the drum that a new
     * chief answers. Break it and nothing gathers there again.
     */
    public static class WarDrum extends Block {
        public WarDrum(Settings settings) {
            super(settings);
        }

        @Override
        protected void randomTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
            muster(world, pos, random);
        }

        /** Brings the camp up towards its strength, one raider at a time; true if somebody came. */
        public static boolean muster(ServerWorld world, BlockPos pos, Random random) {
            WorldState.Camp camp = WorldState.of(world.getServer()).camp(pos);
            if (camp.status != WorldState.Camp.ACTIVE) {
                return false;
            }
            var here = world.getEntitiesByClass(RaiderEntity.class, new net.minecraft.util.math.Box(pos).expand(40, 16, 40), r -> r.isAlive() && r.camp() == pos.asLong());
            boolean chief = here.stream().anyMatch(r -> r.kind() == RaiderEntity.Kind.CHIEF);
            if (chief && here.size() >= Math.min(camp.strength, LivingWorld.settings().campMostRaiders)) {
                return false;
            }
            int roll = random.nextInt(10);
            var type = !chief ? LivingWorld.CHIEF : roll < 6 ? LivingWorld.GRUNT : roll < 9 ? LivingWorld.BRUTE : LivingWorld.SHAMAN;
            RaiderEntity r = type.create(world);
            if (r == null) {
                return false;
            }
            int x = pos.getX() + random.nextInt(9) - 4, z = pos.getZ() + random.nextInt(9) - 4;
            int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (Math.abs(y - pos.getY()) > 6) {
                y = pos.getY() + 1;
            }
            r.refreshPositionAndAngles(x + 0.5, y, z + 0.5, random.nextFloat() * 360, 0);
            r.initialize(world, world.getLocalDifficulty(pos), SpawnReason.STRUCTURE, null);
            r.setCamp(pos);
            world.spawnEntity(r);
            return true;
        }

        @Override
        public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
            if (world instanceof ServerWorld sw) {
                WorldState.of(sw.getServer()).drumBroken(sw.getServer(), pos, player instanceof ServerPlayerEntity sp ? sp : null);
            }
            return super.onBreak(world, pos, state, player);
        }
    }
}
