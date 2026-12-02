package zavi.skillextras.tensura;

import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.tensura.ability.skill.Skill;
import io.github.manasmods.tensura.registry.attribute.TensuraAttributes;
import io.github.manasmods.tensura.storage.TensuraStorages;
import io.github.manasmods.tensura.storage.ep.IExistence;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import zavi.skillextras.AuraVisual;
import zavi.skillextras.Config;
import zavi.skillextras.SkillExtras;

import java.util.Optional;

/**
 * Energy Regeneration: while it is switched on, a percentage of the
 * slime's maximum aura and magicules comes back every second, on top of
 * what Tensura gives everyone. It costs nothing to keep on.
 *
 * Tensura's own regeneration is a fixed amount (about 10 aura a second
 * whatever the maximum), which is nothing to a strong slime; a percentage
 * keeps the skill worth having at every level. It rests while its owner is
 * holding an Aura Pressure, or that skill's plain cost would be paid back
 * faster than it is taken.
 */
public class EnergyRegenerationSkill extends Skill {
    /** Version 1.0.0 worked by adding to Tensura's regeneration multipliers under this name; any left on a player are removed. */
    public static final ResourceLocation OLD_MODIFIER = SkillExtras.id("energy_regeneration");

    public EnergyRegenerationSkill() {
        super(SkillType.INTRINSIC);
    }

    @Override
    public ResourceLocation getSkillIcon() {
        return SkillExtras.id("textures/skill/intrinsic/energy_regeneration.png");
    }

    @Override
    public boolean canBeToggled(ManasSkillInstance instance, LivingEntity entity) {
        return instance.getMastery() >= 0.0;
    }

    @Override
    public boolean canTick(ManasSkillInstance instance, LivingEntity entity) {
        return true;
    }

    @Override
    public void onTick(ManasSkillInstance instance, LivingEntity entity) {
        if (instance.isToggled()) {
            // Mastery comes with use, at the pace Tensura gives its own switched-on skills.
            CompoundTag tag = instance.getOrCreateTag();
            int time = tag.getInt("activatedTimes");
            if (time % BASE_CONFIG.Mastery.masteryActivateTime == 0) {
                instance.addMasteryPoint(entity);
            }
            tag.putInt("activatedTimes", time + 1);
        }
    }

    /**
     * One second of the skill for this creature, if it has it switched on and may use it.
     * Returns the aura given back (for tests and the picture client's log).
     */
    public static double second(LivingEntity entity) {
        removeOld(entity, TensuraAttributes.AURA_REGENERATION_MULTIPLIER);
        removeOld(entity, TensuraAttributes.MAGICULE_REGENERATION_MULTIPLIER);
        Optional<ManasSkillInstance> learnt = SkillAPI.getSkillsFrom(entity).getSkill(TensuraHook.ENERGY_REGENERATION.get());
        if (learnt.isEmpty() || !learnt.get().isToggled() || !learnt.get().canInteractSkill(entity) || !entity.isAlive()) {
            return 0;
        }
        if (AuraVisual.showing(entity.getUUID())) {
            return 0; // holding an Aura Pressure
        }
        Config config = Config.get();
        double times = learnt.get().isMastered(entity) ? config.masteredRegenMultiplier : 1.0;
        IExistence energy = TensuraStorages.getExistenceFrom(entity);
        double maxAura = EnergyHelper.getMaxAura(entity), maxMagicule = EnergyHelper.getMaxMagicule(entity);
        // Only ever tops up towards the maximum: energy above it (Tensura allows that, and punishes it) is left alone.
        double aura = Math.max(0, Math.min(maxAura - energy.getAura(), maxAura * config.auraRegenPercent * times / 100.0));
        double magicule = Math.max(0, Math.min(maxMagicule - energy.getMagicule(), maxMagicule * config.magiculeRegenPercent * times / 100.0));
        if (aura > 0) {
            energy.setAura(energy.getAura() + aura);
        }
        if (magicule > 0) {
            energy.setMagicule(energy.getMagicule() + magicule);
        }
        if (aura > 0 || magicule > 0) {
            energy.markDirty();
        }
        return aura;
    }

    private static void removeOld(LivingEntity entity, Holder<Attribute> attribute) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null && instance.getModifier(OLD_MODIFIER) != null) {
            instance.removeModifier(OLD_MODIFIER);
        }
    }
}
