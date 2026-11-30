package zavi.psychotokens.mixin;

import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.RecipeManager;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.input.RecipeInput;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zavi.psychotokens.NoCrafting;

import java.util.List;
import java.util.Optional;

/**
 * No recipe is found while a Psycho Token or Psycho Warp is among the
 * ingredients: crafting tables, the crafter, furnaces, the stonecutter and
 * anything else that asks the server for a recipe.
 *
 * The game has three ways of asking for the first match. Each is named in
 * full: by name alone, only one of them is found on a real server.
 */
@Mixin(RecipeManager.class)
public abstract class RecipeManagerMixin {
    private static final String START = "(Lnet/minecraft/recipe/RecipeType;Lnet/minecraft/recipe/input/RecipeInput;Lnet/minecraft/world/World;";

    @Inject(method = "getFirstMatch" + START + ")Ljava/util/Optional;", at = @At("HEAD"), cancellable = true)
    private void psychotokens$noFirstMatch(RecipeType<?> type, RecipeInput input, World world, CallbackInfoReturnable<Optional<?>> cir) {
        if (NoCrafting.blocks(input)) {
            cir.setReturnValue(Optional.empty());
        }
    }

    @Inject(method = "getFirstMatch" + START + "Lnet/minecraft/util/Identifier;)Ljava/util/Optional;", at = @At("HEAD"), cancellable = true)
    private void psychotokens$noFirstMatchById(RecipeType<?> type, RecipeInput input, World world, Identifier id, CallbackInfoReturnable<Optional<?>> cir) {
        if (NoCrafting.blocks(input)) {
            cir.setReturnValue(Optional.empty());
        }
    }

    @Inject(method = "getFirstMatch" + START + "Lnet/minecraft/recipe/RecipeEntry;)Ljava/util/Optional;", at = @At("HEAD"), cancellable = true)
    private void psychotokens$noFirstMatchByRecipe(RecipeType<?> type, RecipeInput input, World world, RecipeEntry<?> recipe, CallbackInfoReturnable<Optional<?>> cir) {
        if (NoCrafting.blocks(input)) {
            cir.setReturnValue(Optional.empty());
        }
    }

    @Inject(method = "getAllMatches" + START + ")Ljava/util/List;", at = @At("HEAD"), cancellable = true)
    private void psychotokens$noMatches(RecipeType<?> type, RecipeInput input, World world, CallbackInfoReturnable<List<?>> cir) {
        if (NoCrafting.blocks(input)) {
            cir.setReturnValue(List.of());
        }
    }
}
