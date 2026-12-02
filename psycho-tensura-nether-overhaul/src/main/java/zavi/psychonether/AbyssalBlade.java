package zavi.psychonether;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterials;

/** The Primordial's sword: every blow carries Black Flame (fire and wither). */
public class AbyssalBlade extends SwordItem {
    public AbyssalBlade(Settings settings) {
        super(ToolMaterials.NETHERITE, settings);
    }

    @Override
    public boolean postHit(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        target.setOnFireFor(5);
        target.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER, 100, 1), attacker);
        return super.postHit(stack, target, attacker);
    }
}
