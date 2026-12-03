package zavi.psychodecor;

import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.particle.ItemStackParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.ScreenHandlerContext;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.StonecutterScreenHandler;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/**
 * A piece of furniture or decoration: a block with a shape of its own that faces the way it was put down. What a
 * particular one does when used, or by itself, is its {@code effect} in the list of blocks; a {@code seat} can be sat on.
 */
public class DecorBlock extends Block {
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    public final PsychoDecor.Spec spec;
    private final VoxelShape[] shapes = new VoxelShape[4];

    public DecorBlock(PsychoDecor.Spec spec, Settings settings) {
        super(settings);
        this.spec = spec;
        double[][] boxes = PsychoDecor.SHAPES.get(spec.name());
        for (Direction facing : Direction.Type.HORIZONTAL) {
            shapes[facing.getHorizontal()] = shape(boxes, facing);
        }
        setDefaultState(getDefaultState().with(FACING, Direction.NORTH));
    }

    /** The boxes of a model (drawn with its front to the north) as a shape, turned to face another way. */
    public static VoxelShape shape(double[][] boxes, Direction facing) {
        int turns = switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        VoxelShape all = VoxelShapes.empty();
        for (double[] b : boxes) {
            double x0 = b[0], z0 = b[2], x1 = b[3], z1 = b[5];
            for (int i = 0; i < turns; i++) {   // a quarter turn clockwise seen from above: (x, z) becomes (16 - z, x)
                double nx0 = 16 - z1, nx1 = 16 - z0, nz0 = x0, nz1 = x1;
                x0 = nx0; x1 = nx1; z0 = nz0; z1 = nz1;
            }
            all = VoxelShapes.union(all, Block.createCuboidShape(Math.max(0, x0), Math.max(0, b[1]), Math.max(0, z0), Math.min(16, x1), Math.min(24, b[4]), Math.min(16, z1)));
        }
        return all.simplify();
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        // Something that hangs on a wall faces out from the wall it was put on; anything else faces whoever put it down.
        Direction side = ctx.getSide();
        Direction facing = spec.wall() && side.getAxis().isHorizontal() ? side : ctx.getHorizontalPlayerFacing().getOpposite();
        return getDefaultState().with(FACING, facing);
    }

    @Override
    protected BlockState rotate(BlockState state, BlockRotation rotation) {
        return state.with(FACING, rotation.rotate(state.get(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, BlockMirror mirror) {
        return state.rotate(mirror.getRotation(state.get(FACING)));
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapes[state.get(FACING).getHorizontal()];
    }

    @Override
    protected boolean isTransparent(BlockState state, BlockView world, BlockPos pos) {
        return true;
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        if (spec.seat() >= 0) {
            if (player.isSneaking() || player.hasVehicle()) {
                return ActionResult.PASS;
            }
            if (!world.isClient) {
                sit(world, pos, player);
            }
            return ActionResult.success(world.isClient);
        }
        switch (spec.effect()) {
            case "slime" -> {
                if (world instanceof ServerWorld server) {
                    world.playSound(null, pos, PsychoDecor.SLIME, SoundCategory.BLOCKS, 0.8f, 0.9f + world.random.nextFloat() * 0.3f);
                    server.spawnParticles(new ItemStackParticleEffect(ParticleTypes.ITEM, new ItemStack(Items.SLIME_BALL)),
                            pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 6, 0.2, 0.1, 0.2, 0.05);
                }
            }
            case "chime" -> {
                if (!world.isClient) {
                    world.playSound(null, pos, PsychoDecor.CHIME, SoundCategory.BLOCKS, 0.7f, 0.9f + world.random.nextFloat() * 0.2f);
                }
            }
            case "bench" -> {
                if (!world.isClient) {
                    // The stonecutter's own window and rules: every decor recipe is a stonecutting recipe, so nothing new is
                    // needed in the player's game. Only "is the player still at a stonecutter?" has to be answered for our block.
                    player.openHandledScreen(new SimpleNamedScreenHandlerFactory((syncId, inventory, p) ->
                            new StonecutterScreenHandler(syncId, inventory, ScreenHandlerContext.create(world, pos)) {
                                @Override
                                public boolean canUse(PlayerEntity who) {
                                    return world.getBlockState(pos).isOf(DecorBlock.this) && who.squaredDistanceTo(pos.toCenterPos()) < 64;
                                }
                            }, Text.translatable("container.psycho_decor.carpenter_bench")));
                }
            }
            default -> {
                return ActionResult.PASS;
            }
        }
        return ActionResult.success(world.isClient);
    }

    /** Seats the player, unless someone is sitting there already. */
    public boolean sit(World world, BlockPos pos, PlayerEntity player) {
        List<SeatEntity> taken = world.getEntitiesByClass(SeatEntity.class, new Box(pos), seat -> true);
        if (!taken.isEmpty()) {
            return false;
        }
        SeatEntity seat = new SeatEntity(PsychoDecor.SEAT, world);
        seat.setPosition(pos.getX() + 0.5, pos.getY() + spec.seat() / 16.0, pos.getZ() + 0.5);
        world.spawnEntity(seat);
        player.startRiding(seat, true);
        world.playSound(null, pos, PsychoDecor.SIT, SoundCategory.BLOCKS, 0.5f, 0.95f + world.random.nextFloat() * 0.1f);
        return true;
    }

    // Only ever called in a player's game: the small things a block does by itself for those standing near.
    @Override
    public void randomDisplayTick(BlockState state, World world, BlockPos pos, Random random) {
        double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
        switch (spec.effect()) {
            case "chime" -> {
                if (random.nextInt(world.isRaining() ? 25 : 70) == 0) {
                    play(world, x, y + 0.5, z, PsychoDecor.CHIME, 0.45f, 0.85f + random.nextFloat() * 0.3f);
                }
            }
            case "fountain" -> {
                world.addParticle(ParticleTypes.SPLASH, x + (random.nextDouble() - 0.5) * 0.3, y + 0.95, z + (random.nextDouble() - 0.5) * 0.3, 0, 0, 0);
                world.addParticle(ParticleTypes.FALLING_WATER, x + (random.nextDouble() - 0.5) * 0.4, y + 0.85, z + (random.nextDouble() - 0.5) * 0.4, 0, 0, 0);
                if (random.nextInt(14) == 0) {
                    play(world, x, y + 0.5, z, PsychoDecor.FOUNTAIN, 0.35f, 0.95f + random.nextFloat() * 0.1f);
                }
            }
            case "smoke" -> {
                if (random.nextInt(3) == 0) {
                    world.addImportantParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x + (random.nextDouble() - 0.5) * 0.3, y + 1.05, z + (random.nextDouble() - 0.5) * 0.3, 0, 0.06, 0);
                }
            }
            case "fire" -> {
                Direction front = state.get(FACING);
                if (random.nextInt(2) == 0) {
                    double across = (random.nextDouble() - 0.5) * 0.6;
                    world.addParticle(ParticleTypes.FLAME, x + front.getOffsetX() * 0.52 + front.getOffsetZ() * across, y + 0.2 + random.nextDouble() * 0.4,
                            z + front.getOffsetZ() * 0.52 + front.getOffsetX() * across, 0, 0.01, 0);
                }
                if (random.nextInt(12) == 0) {
                    play(world, x, y + 0.5, z, SoundEvents.BLOCK_CAMPFIRE_CRACKLE, 0.5f, 0.8f + random.nextFloat() * 0.3f);
                }
            }
            default -> { }
        }
    }

    private static void play(World world, double x, double y, double z, SoundEvent sound, float volume, float pitch) {
        world.playSound(x, y, z, sound, SoundCategory.BLOCKS, volume, pitch, false);
    }
}
