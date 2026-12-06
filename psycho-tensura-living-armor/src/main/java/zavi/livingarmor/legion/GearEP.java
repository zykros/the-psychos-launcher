package zavi.livingarmor.legion;

import io.github.manasmods.tensura.registry.item.misc.TensuraDataComponents;
import net.minecraft.world.item.ItemStack;

/** The EP Tensura keeps on a piece of its own gear (magisteel and the like grow with their owner); 0 for anything else. */
final class GearEP {
    private GearEP() {}

    static double of(ItemStack stack) {
        try {
            Double ep = stack.get(TensuraDataComponents.EP.get());
            return ep == null || ep.isNaN() || ep < 0 ? 0 : ep;
        } catch (RuntimeException | LinkageError e) {
            return 0;
        }
    }
}
