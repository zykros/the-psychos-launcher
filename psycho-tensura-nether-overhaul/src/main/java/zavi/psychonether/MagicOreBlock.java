package zavi.psychonether;

import net.minecraft.block.BlockState;
import net.minecraft.block.ExperienceDroppingBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.util.math.intprovider.UniformIntProvider;

import java.util.List;

/**
 * Magic ore: found all through the Nether's rock. Mined, it gives
 * Tensura's Magic Ore Shards (one to three) where the server has Tensura,
 * and amethyst shards where it has not, and a little experience. (What it
 * drops is decided here rather than in a loot file, because a loot file
 * that names another mod's item is thrown away whole when that mod is
 * missing.) With a silk-touch tool it drops itself.
 */
public class MagicOreBlock extends ExperienceDroppingBlock {
    public MagicOreBlock(Settings settings) {
        super(UniformIntProvider.create(2, 5), settings);
    }

    @Override
    protected List<ItemStack> getDroppedStacks(BlockState state, LootContextParameterSet.Builder builder) {
        ItemStack tool = builder.getOptional(LootContextParameters.TOOL);
        if (tool != null && net.minecraft.enchantment.EnchantmentHelper.hasAnyEnchantmentsIn(tool, net.minecraft.registry.tag.EnchantmentTags.PREVENTS_BEE_SPAWNS_WHEN_MINING)) {
            return List.of(new ItemStack(this));
        }
        int count = 1 + builder.getWorld().random.nextInt(3);
        return List.of(Goods.tensura("magic_ore_shard", count, new ItemStack(Items.AMETHYST_SHARD, count)));
    }
}
