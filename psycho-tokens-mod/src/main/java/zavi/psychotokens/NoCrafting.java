package zavi.psychotokens;

import net.minecraft.item.ItemStack;
import net.minecraft.recipe.input.RecipeInput;

/**
 * Tokens and warps are a gold nugget and an echo shard underneath, so the
 * game would happily craft them away (nine tokens into a gold ingot, eight
 * warps into a recovery compass). This says which stacks must never be
 * used as an ingredient; the mixins apply it.
 */
public final class NoCrafting {
    private NoCrafting() {}

    public static boolean blocks(ItemStack stack) {
        return Tokens.isToken(stack) || Warp.isWarp(stack) || DeathNote.isNote(stack)
                || zavi.psychotokens.pets.PetGacha.isCapsule(stack) || zavi.psychotokens.pets.Pets.of(stack) != null;
    }

    public static boolean blocks(RecipeInput input) {
        if (input == null) {
            return false;
        }
        for (int i = 0; i < input.getSize(); i++) {
            if (blocks(input.getStackInSlot(i))) {
                return true;
            }
        }
        return false;
    }
}
