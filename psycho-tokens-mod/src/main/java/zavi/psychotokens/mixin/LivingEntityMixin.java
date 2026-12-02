package zavi.psychotokens.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import zavi.psychotokens.BossScaling;

/** A boss that has grown to match a strong player hits harder (see BossScaling). */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @ModifyVariable(method = "damage(Lnet/minecraft/entity/damage/DamageSource;F)Z", at = @At("HEAD"), argsOnly = true)
    private float psychotokens$grownBoss(float amount, DamageSource source) {
        return BossScaling.scale(source, amount);
    }
}
