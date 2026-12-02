package zavi.psychonether;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/** Something that grows in the Nether: on netherrack, soul soil, nylium, bone, blackstone and abyss stone. */
public class HellPlant extends PlantBlock {
    public static final MapCodec<HellPlant> CODEC = createCodec(HellPlant::new);
    private static final VoxelShape SHAPE = createCuboidShape(3, 0, 3, 13, 14, 13);

    public HellPlant(Settings settings) {
        super(settings);
    }

    @Override
    protected MapCodec<? extends PlantBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected boolean canPlantOnTop(BlockState floor, BlockView world, BlockPos pos) {
        return floor.isIn(BlockTags.NYLIUM) || floor.isOf(Blocks.NETHERRACK) || floor.isOf(Blocks.SOUL_SOIL) || floor.isOf(Blocks.SOUL_SAND)
                || floor.isOf(Blocks.BLACKSTONE) || floor.isOf(Blocks.BONE_BLOCK) || floor.isOf(Blocks.CRYING_OBSIDIAN) || floor.isOf(PsychoNether.ABYSS_STONE)
                || floor.isOf(PsychoNether.AURA_MOSS) || floor.isOf(PsychoNether.GRAVE_SOIL) || floor.isOf(PsychoNether.EMBER_STONE);
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return SHAPE;
    }

    /** Emberthorn: the same, but walking through it burns anything that is not a demon. */
    public static class Thorn extends HellPlant {
        public static final MapCodec<Thorn> CODEC = createCodec(Thorn::new);

        public Thorn(Settings settings) {
            super(settings);
        }

        @Override
        protected MapCodec<? extends PlantBlock> getCodec() {
            return CODEC;
        }

        @Override
        protected void onEntityCollision(BlockState state, World world, BlockPos pos, Entity entity) {
            if (!world.isClient && entity instanceof LivingEntity living && !(entity instanceof DemonEntity) && !living.isFireImmune()) {
                living.damage(world.getDamageSources().hotFloor(), 1f);
                living.setOnFireFor(2);
            }
        }
    }
}
