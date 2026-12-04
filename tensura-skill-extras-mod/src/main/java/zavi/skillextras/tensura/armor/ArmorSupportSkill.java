package zavi.skillextras.tensura.armor;

import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.tensura.ability.skill.Skill;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import zavi.skillextras.Config;
import zavi.skillextras.SkillExtras;

/**
 * One of the Living Armor's support skills (one class, five skills, told
 * apart by the name they are registered under). Each is a switch. Nothing
 * happens here when it is flipped: once a second ArmorEnergy looks at
 * which of them a worn armour has switched on, charges for them and does
 * their good to the wearer. Unworn, a switched-on skill costs nothing and
 * does nothing; it is simply ready for the next wearing.
 *
 * Tensura lets nobody touch a skill while they are a spectator, which a
 * worn armour is, so these skills allow it for an armour: the switches can
 * be flipped from inside the wearer.
 */
public class ArmorSupportSkill extends Skill {
    private final String key;

    public ArmorSupportSkill(String key) {
        super(SkillType.INTRINSIC);
        this.key = key;
    }

    public String key() {
        return key;
    }

    public Config.ArmorSkill settings() {
        return Config.get().armorSkills().get(key);
    }

    @Override
    public ResourceLocation getSkillIcon() {
        return SkillExtras.id("textures/skill/intrinsic/armor_" + key + ".png");
    }

    @Override
    public boolean canBeToggled(ManasSkillInstance instance, LivingEntity entity) {
        return instance.getMastery() >= 0.0;
    }

    @Override
    public boolean canInteractSkill(ManasSkillInstance instance, LivingEntity entity) {
        if (entity.isSpectator() && instance.getMastery() >= 0.0 && ArmorEnergy.armorRace(entity).isPresent()) {
            return true;
        }
        return super.canInteractSkill(instance, entity);
    }

    /** What a second of it costs this armour: a share of its maximum magicules, a quarter less once mastered. */
    public double cost(ManasSkillInstance instance, LivingEntity entity) {
        return ArmorEnergy.share(entity, settings().magiculeCostPercent) * (instance.isMastered(entity) ? 0.75 : 1.0);
    }

    @Override
    public double getMagiculeCost(LivingEntity entity, ManasSkillInstance instance, int mode) {
        return cost(instance, entity);
    }
}
