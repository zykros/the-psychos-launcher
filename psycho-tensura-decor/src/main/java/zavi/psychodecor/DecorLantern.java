package zavi.psychodecor;

import net.minecraft.block.BlockState;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

/** A lantern of ours: it stands or hangs exactly as the game's own does, with its own two shapes. */
public class DecorLantern extends LanternBlock {
    private final VoxelShape standing;
    private final VoxelShape hanging;

    public DecorLantern(PsychoDecor.Spec spec, Settings settings) {
        super(settings);
        standing = DecorBlock.shape(PsychoDecor.SHAPES.get(spec.name()), Direction.NORTH);
        hanging = DecorBlock.shape(PsychoDecor.SHAPES.get(spec.name() + "_hanging"), Direction.NORTH);
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return state.get(HANGING) ? hanging : standing;
    }
}
