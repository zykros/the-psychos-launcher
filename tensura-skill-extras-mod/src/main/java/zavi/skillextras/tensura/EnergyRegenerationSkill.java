package zavi.skillextras.tensura;

import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.tensura.ability.skill.Skill;
import io.github.manasmods.tensura.registry.attribute.TensuraAttributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import zavi.skillextras.Config;
import zavi.skillextras.SkillExtras;

/**
 * Energy Regeneration: while it is switched on, the slime's aura and
 * magicules come back faster. It costs nothing to keep on.
 *
 * Tensura works out both regenerations from two attributes
 * ("aura regeneration multiplier" and "magicule regeneration multiplier");
 * the skill adds to those and takes its share away again when switched off.
 * The amounts are put right every time the skill ticks, so they survive a
 * death, follow mastery, and follow a changed setting.
 */
public class EnergyRegenerationSkill extends Skill {
    public static final ResourceLocation MODIFIER = SkillExtras.id("energy_regeneration");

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
    public void onToggleOn(ManasSkillInstance instance, LivingEntity entity) {
        apply(instance, entity, true);
    }

    @Override
    public void onToggleOff(ManasSkillInstance instance, LivingEntity entity) {
        apply(instance, entity, false);
    }

    @Override
    public void onTick(ManasSkillInstance instance, LivingEntity entity) {
        apply(instance, entity, instance.isToggled());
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

    private void apply(ManasSkillInstance instance, LivingEntity entity, boolean on) {
        Config config = Config.get();
        double times = instance.isMastered(entity) ? config.masteredRegenMultiplier : 1.0;
        set(entity, TensuraAttributes.AURA_REGENERATION_MULTIPLIER, on ? config.auraRegenBonus * times : 0);
        set(entity, TensuraAttributes.MAGICULE_REGENERATION_MULTIPLIER, on ? config.magiculeRegenBonus * times : 0);
    }

    private static void set(LivingEntity entity, Holder<Attribute> attribute, double bonus) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier now = instance.getModifier(MODIFIER);
        if (bonus <= 0) {
            if (now != null) {
                instance.removeModifier(MODIFIER);
            }
        } else if (now == null || now.amount() != bonus) {
            instance.addOrReplacePermanentModifier(new AttributeModifier(MODIFIER, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }
}
