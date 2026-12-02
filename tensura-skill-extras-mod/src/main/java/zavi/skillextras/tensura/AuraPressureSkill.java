package zavi.skillextras.tensura;

import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.tensura.ability.skill.Skill;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;
import zavi.skillextras.AuraVisual;
import zavi.skillextras.Config;
import zavi.skillextras.Pressure;
import zavi.skillextras.SkillExtras;

/**
 * Aura Pressure: hold the skill's key to unleash an aura. The longer it is
 * held the further it reaches and the more it slows everything alive inside
 * it, other players included, until they cannot move at all. It drinks the
 * user's aura every second, more as it grows, and ends when the key is let
 * go or the aura runs out.
 *
 * The slowing and the look are in Pressure and AuraVisual; both stop by
 * themselves a moment after this skill stops renewing them, so nothing is
 * left behind however the hold ends.
 */
public class AuraPressureSkill extends Skill {
    private static final String HELD = "pressureHeld";

    public AuraPressureSkill() {
        super(SkillType.INTRINSIC);
    }

    @Override
    public ResourceLocation getSkillIcon() {
        return SkillExtras.id("textures/skill/intrinsic/aura_pressure.png");
    }

    @Override
    public boolean shouldTriggerReleaseOnHeldInterrupt(ManasSkillInstance instance, LivingEntity entity, int keyNumber, int mode) {
        return true;
    }

    /** What the next second costs: a share of the user's whole aura that grows with the aura's size. */
    @Override
    public double getAuraCost(LivingEntity entity, ManasSkillInstance instance, int mode) {
        int heldTicks = instance.getTag() == null ? 0 : instance.getTag().getInt(HELD);
        double cost = Config.get().costAfter(heldTicks, EnergyHelper.getMaxAura(entity));
        return instance.isMastered(entity) ? cost * 0.75 : cost;
    }

    @Override
    public void onPressed(ManasSkillInstance instance, LivingEntity entity, int keyNumber, int mode) {
        instance.getOrCreateTag().putInt(HELD, 0);
        instance.markDirty();
        entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.5f, 0.6f);
    }

    @Override
    public boolean onHeld(ManasSkillInstance instance, LivingEntity entity, int heldTicks, int mode) {
        if (heldTicks % 20 == 0) {
            instance.getOrCreateTag().putInt(HELD, heldTicks);
            if (EnergyHelper.isOutOfEnergy(entity, instance, mode)) {
                end(instance, entity, mode); // not enough aura for another second
                return false;
            }
        }
        if (heldTicks > 0 && heldTicks % BASE_CONFIG.Mastery.masteryHoldTick == 0) {
            instance.addMasteryPoint(entity);
        }
        Config config = Config.get();
        double radius = config.radiusAfter(heldTicks);
        double slow = config.slowAfter(heldTicks);
        AuraVisual.show(entity, radius);
        boolean tell = heldTicks % 20 == 0;
        for (LivingEntity pressed : Pressure.apply(entity, radius, slow)) {
            if (tell && pressed instanceof Player player) {
                player.displayClientMessage(Component.translatable(slow >= 1 ? "tensura_skill_extras.aura_pressure.held" : "tensura_skill_extras.aura_pressure.slowed",
                        entity.getDisplayName()).withStyle(ChatFormatting.LIGHT_PURPLE), true);
            }
        }
        if (heldTicks > 0 && heldTicks % 40 == 0) {
            entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 1.5f, 0.6f);
        }
        return true;
    }

    @Override
    public void onRelease(ManasSkillInstance instance, LivingEntity entity, int heldTicks, int keyNumber, int mode) {
        end(instance, entity, mode);
    }

    /** The aura goes and the wait before the next one starts, whether the key was let go or the aura ran dry. */
    private void end(ManasSkillInstance instance, LivingEntity entity, int mode) {
        if (!AuraVisual.showing(entity.getUUID())) {
            return; // nothing was unleashed (it was pressed without the aura to pay for it), or it has ended already
        }
        AuraVisual.hide(entity.getUUID());
        Config config = Config.get();
        double seconds = instance.isMastered(entity) ? config.pressureCooldownSecondsMastered : config.pressureCooldownSeconds;
        instance.setCoolDown((int) Math.round(seconds), mode);
        instance.markDirty();
        entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.5f, 0.6f);
    }
}
