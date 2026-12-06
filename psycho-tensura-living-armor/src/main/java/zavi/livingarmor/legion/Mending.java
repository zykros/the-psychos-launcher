package zavi.livingarmor.legion;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import zavi.livingarmor.Gear;

/**
 * Mending on a construct's equipment. A construct picks up no experience
 * orbs, so what it would have mended with is taken from what it fells:
 * the experience the foe was worth mends its Mending pieces, two points
 * of durability for each point, as orbs do for a player.
 */
final class Mending {
    private Mending() {}

    static void onKill(ConstructEntity body, LivingEntity foe) {
        int worth = Math.max(1, Math.min(50, Math.round(foe.getMaxHealth() / 4)));
        int mend = worth * 2;
        for (int i = 0; i < Construct.SLOTS.length && mend > 0; i++) {
            ItemStack stack = body.getItemBySlot(Construct.SLOTS[i]);
            if (stack.isEmpty() || !stack.isDamaged() || Gear.level(stack, Enchantments.MENDING) <= 0) {
                continue;
            }
            int now = Math.min(mend, stack.getDamageValue());
            stack.setDamageValue(stack.getDamageValue() - now);
            mend -= now;
        }
    }
}
