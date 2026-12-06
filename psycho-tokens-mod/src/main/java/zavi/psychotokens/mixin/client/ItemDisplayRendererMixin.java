package zavi.psychotokens.mixin.client;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.decoration.DisplayEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zavi.psychotokens.client.PetRenderer;

/**
 * A Psycho Pet is, to the server and to a game without the mod, an item
 * held up in the air. Here the mod draws it instead: a living, moving
 * picture in place of a flat card.
 */
@Mixin(targets = "net.minecraft.client.render.entity.DisplayEntityRenderer$ItemDisplayEntityRenderer")
public abstract class ItemDisplayRendererMixin {
    @Inject(method = "render(Lnet/minecraft/entity/decoration/DisplayEntity$ItemDisplayEntity;Lnet/minecraft/entity/decoration/DisplayEntity$ItemDisplayEntity$Data;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;IF)V",
            at = @At("HEAD"), cancellable = true)
    private void psychotokens$drawPet(DisplayEntity.ItemDisplayEntity entity, DisplayEntity.ItemDisplayEntity.Data data, MatrixStack matrices,
                                      VertexConsumerProvider consumers, int light, float lerp, CallbackInfo ci) {
        if (PetRenderer.draw(entity, data.itemStack(), matrices, consumers, light)) {
            ci.cancel();
        }
    }
}
