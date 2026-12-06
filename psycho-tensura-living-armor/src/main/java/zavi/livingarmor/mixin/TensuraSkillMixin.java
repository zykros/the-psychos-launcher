package zavi.livingarmor.mixin;

import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.tensura.ability.TensuraSkill;
import io.github.manasmods.tensura.effect.debuff.SleepEffect;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zavi.livingarmor.skill.ArmorSkills;

/**
 * Tensura refuses every skill to a spectator, and a worn Living Armor is
 * one to the game. For a worn armor, and only for the skills the settings
 * allow it from inside a wearer, the two checks are made here without
 * that one refusal; everything else they look at (sleep, sealing effects,
 * places where skills are forbidden) is still asked.
 */
@Mixin(value = TensuraSkill.class, remap = false)
public abstract class TensuraSkillMixin {
    @Shadow
    protected abstract boolean isAffectedByStatus(ManasSkillInstance instance, LivingEntity entity, int mode);

    @Shadow
    protected abstract boolean canActivateInArea(ManasSkillInstance instance, LivingEntity entity, int mode, boolean worldRestriction, boolean message);

    @Inject(method = "canInteractSkill", at = @At("HEAD"), cancellable = true, require = 0)
    private void psychoLivingArmor$wornMayInteract(ManasSkillInstance instance, LivingEntity entity, CallbackInfoReturnable<Boolean> answer) {
        if (entity.isSpectator() && instance.getMastery() >= 0.0 && ArmorSkills.usableWorn(entity, (TensuraSkill) (Object) this)) {
            answer.setReturnValue(!SleepEffect.isForcedSleeping(entity) && !isAffectedByStatus(instance, entity, 0) && canActivateInArea(instance, entity, -1, false, false));
        }
    }

    @Inject(method = "canActivateSkill", at = @At("HEAD"), cancellable = true, require = 0)
    private void psychoLivingArmor$wornMayActivate(ManasSkillInstance instance, LivingEntity entity, int mode, CallbackInfoReturnable<Boolean> answer) {
        if (entity.isSpectator() && instance.getMastery() >= 0.0 && ArmorSkills.usableWorn(entity, (TensuraSkill) (Object) this)) {
            answer.setReturnValue(!SleepEffect.isForcedSleeping(entity) && !isAffectedByStatus(instance, entity, mode) && canActivateInArea(instance, entity, mode, true, true));
        }
    }
}
