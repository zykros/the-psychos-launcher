package zavi.psychotokens.mixin;

import net.minecraft.item.ItemStack;
import net.minecraft.recipe.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zavi.psychotokens.NoCrafting;

/**
 * A Psycho Token or Psycho Warp never counts as an ingredient. This covers
 * machines from other mods that look through recipes by themselves.
 */
@Mixin(Ingredient.class)
public abstract class IngredientMixin {
    @Inject(method = "test(Lnet/minecraft/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true)
    private void psychotokens$notAnIngredient(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (NoCrafting.blocks(stack)) {
            cir.setReturnValue(false);
        }
    }
}
