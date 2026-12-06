package zavi.livingarmor.mixin;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zavi.livingarmor.client.SpiritLayer;

/**
 * A Living Armor has no body: when a player of that race is drawn, every
 * part of the player's own shape is switched off, which leaves the armor
 * they wear (drawn by the game as ever) standing empty. The glow inside
 * is SpiritLayer's. The arm seen in first person is left alone.
 */
@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererMixin {
    @Unique
    private boolean psychoLivingArmor$hand;

    @Inject(method = "renderHand", at = @At("HEAD"), require = 0)
    private void psychoLivingArmor$handBegins(CallbackInfo info) {
        psychoLivingArmor$hand = true;
    }

    @Inject(method = "renderHand", at = @At("RETURN"), require = 0)
    private void psychoLivingArmor$handEnds(CallbackInfo info) {
        psychoLivingArmor$hand = false;
    }

    @Inject(method = "setModelProperties", at = @At("TAIL"), require = 0)
    private void psychoLivingArmor$nobodyInside(AbstractClientPlayer player, CallbackInfo info) {
        if (!psychoLivingArmor$hand && !player.isSpectator() && SpiritLayer.stageOf(player) != null) {
            ((PlayerRenderer) (Object) this).getModel().setAllVisible(false);
        }
    }
}
