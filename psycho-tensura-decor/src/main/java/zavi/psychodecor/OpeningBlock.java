package zavi.psychodecor;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.enums.DoorHinge;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/**
 * A window or a paper screen: a thin panel across the middle of its block that a click opens and shuts. A window
 * ("swing") keeps its frame and swings its two halves out; a screen ("slide") slides aside, towards the side it was
 * put down nearer to (its hinge), and can then be walked through. Panels of the same kind stacked one on another, facing
 * the same way, open and shut together, so a doorway two blocks high is one door.
 */
public class OpeningBlock extends DecorBlock {
    public static final BooleanProperty OPEN = Properties.OPEN;
    public static final EnumProperty<DoorHinge> HINGE = Properties.DOOR_HINGE;
    private final VoxelShape[] open = new VoxelShape[8];   // by facing, then (for a screen) the left hinge's four

    public OpeningBlock(PsychoDecor.Spec spec, Settings settings) {
        super(spec, settings);
        double[][] boxes = PsychoDecor.SHAPES.get(spec.name() + "_open");
        double[][] mirrored = new double[boxes.length][];
        for (int i = 0; i < boxes.length; i++) {
            double[] b = boxes[i];
            mirrored[i] = new double[] {16 - b[3], b[1], b[2], 16 - b[0], b[4], b[5]};
        }
        for (Direction facing : Direction.Type.HORIZONTAL) {
            open[facing.getHorizontal()] = shape(boxes, facing);
            open[4 + facing.getHorizontal()] = shape(slides() ? mirrored : boxes, facing);
        }
        setDefaultState(getDefaultState().with(OPEN, false).with(HINGE, DoorHinge.RIGHT));
    }

    private boolean slides() {
        return spec.opens().equals("slide");
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(OPEN, HINGE);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        BlockState state = super.getPlacementState(ctx);
        // One of the same kind right above or below decides, so that a tall doorway slides one way.
        for (Direction d : new Direction[] {Direction.DOWN, Direction.UP}) {
            BlockState next = ctx.getWorld().getBlockState(ctx.getBlockPos().offset(d));
            if (next.isOf(this)) {
                return state.with(FACING, next.get(FACING)).with(HINGE, next.get(HINGE)).with(OPEN, next.get(OPEN));
            }
        }
        // Otherwise the hinge is the side of the block the player pointed at, as seen from in front of the panel.
        Direction facing = state.get(FACING);
        Vec3d hit = ctx.getHitPos().subtract(Vec3d.of(ctx.getBlockPos()));
        Direction right = facing.rotateYClockwise();   // the panel's right in its model's own terms: east when it faces north
        double along = (hit.x - 0.5) * right.getOffsetX() + (hit.z - 0.5) * right.getOffsetZ();
        return state.with(HINGE, along >= 0 ? DoorHinge.RIGHT : DoorHinge.LEFT);
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        if (!state.get(OPEN)) {
            return super.getOutlineShape(state, world, pos, context);
        }
        return open[(state.get(HINGE) == DoorHinge.LEFT ? 4 : 0) + state.get(FACING).getHorizontal()];
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        if (!world.isClient) {
            toggle(world, pos);
        }
        return ActionResult.success(world.isClient);
    }

    /** Opens or shuts this panel and every one of its kind stacked with it. */
    public void toggle(World world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        boolean now = !state.get(OPEN);
        BlockPos low = pos;
        while (same(world.getBlockState(low.down()), state)) {
            low = low.down();
        }
        for (BlockPos at = low; same(world.getBlockState(at), state); at = at.up()) {
            world.setBlockState(at, world.getBlockState(at).with(OPEN, now), Block.NOTIFY_ALL);
        }
        if (slides()) {
            world.playSound(null, pos, PsychoDecor.SLIDE, SoundCategory.BLOCKS, 0.7f, 0.95f + world.random.nextFloat() * 0.1f);
        } else {
            world.playSound(null, pos, now ? SoundEvents.BLOCK_WOODEN_TRAPDOOR_OPEN : SoundEvents.BLOCK_WOODEN_TRAPDOOR_CLOSE, SoundCategory.BLOCKS, 0.8f, 1.1f);
        }
    }

    private boolean same(BlockState other, BlockState state) {
        return other.isOf(this) && other.get(FACING) == state.get(FACING);
    }
}
