package zavi.livingarmor.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zavi.livingarmor.client.WornView;

/**
 * A worn Living Armor looks about for itself. The game would show it the
 * world through its wearer's eyes; instead the view circles the wearer at
 * a little distance, turned by the armor player's own mouse.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow private boolean detached;

    @Shadow protected abstract void setRotation(float yRot, float xRot);

    @Shadow protected abstract void setPosition(double x, double y, double z);

    @Shadow protected abstract void move(float zoom, float dy, float dx);

    @Shadow protected abstract float getMaxZoom(float maxZoom);

    @Inject(method = "setup", at = @At("TAIL"))
    private void psychoLivingArmor$circleTheWearer(BlockGetter level, Entity entity, boolean detached, boolean thirdPersonReverse, float partialTick, CallbackInfo ci) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || entity == player || !WornView.circles(entity)) {
            return;
        }
        this.detached = true;
        setRotation(player.getViewYRot(partialTick), player.getViewXRot(partialTick));
        setPosition(Mth.lerp(partialTick, entity.xo, entity.getX()), Mth.lerp(partialTick, entity.yo, entity.getY()) + entity.getEyeHeight() * 0.9,
                Mth.lerp(partialTick, entity.zo, entity.getZ()));
        move(-getMaxZoom(WornView.DISTANCE), 0.0f, 0.0f);
    }
}
