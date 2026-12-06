package zavi.livingarmor.skill;

import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.tensura.ability.skill.Skill;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.Config;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.T;

/**
 * One of the two Ultimate Skills (one class, told apart by the name each
 * is registered under).
 *
 * Hephaestus, Lord of the Divine Forge: one art by hand, Shared
 * Perception. Aegis, Lord of Eternal Protection: two, Absolute Guard and
 * Spiritual Sanctuary. Everything else each does is always at work: see
 * Powers and Ultimates. They do nothing for anyone who is not a Living
 * Armor.
 */
public class UltimateSkill extends Skill {
    public static final int GUARD = 0, SANCTUARY = 1;
    private final String key;

    public UltimateSkill(String key) {
        super(SkillType.ULTIMATE);
        this.key = key;
    }

    public String key() {
        return key;
    }

    @Override
    public ResourceLocation getSkillIcon() {
        return LivingArmor.id("textures/skill/" + key + ".png");
    }

    @Override
    public boolean canInteractSkill(ManasSkillInstance instance, LivingEntity entity) {
        return entity.isSpectator() && instance.getMastery() >= 0 && ArmorSkills.usableWorn(entity, this) || super.canInteractSkill(instance, entity);
    }

    @Override
    public boolean canActivateSkill(ManasSkillInstance instance, LivingEntity entity, int mode) {
        return entity.isSpectator() && instance.getMastery() >= 0 && ArmorSkills.usableWorn(entity, this) || super.canActivateSkill(instance, entity, mode);
    }

    private boolean aegis() {
        return key.equals(Ultimates.AEGIS);
    }

    @Override
    public int getModes(ManasSkillInstance instance) {
        return aegis() ? 2 : 1;
    }

    @Override
    public int nextMode(LivingEntity entity, ManasSkillInstance instance, int mode, boolean reverse) {
        return aegis() ? 1 - Math.max(0, Math.min(1, mode)) : 0;
    }

    @Override
    public String getModeId(ManasSkillInstance instance, int mode) {
        if (aegis()) {
            return mode == SANCTUARY ? "aegis.sanctuary" : "aegis.guard";
        }
        return "hephaestus.perception";
    }

    @Override
    public double getMagiculeCost(LivingEntity entity, ManasSkillInstance instance, int mode) {
        return 0;   // each art takes what it costs itself
    }

    @Override
    public void onPressed(ManasSkillInstance instance, LivingEntity entity, int keyNumber, int mode) {
        if (entity.level().isClientSide()) {
            return;
        }
        if (!T.isArmor(entity)) {
            Ultimates.say(entity, "not_armor");
            return;
        }
        Config.Ultimate n = Config.get().ultimate;
        boolean done;
        double cooldown;
        if (!aegis()) {
            done = Ultimates.perceive(entity);
            cooldown = n.perceptionCooldown;
        } else if (mode == SANCTUARY) {
            done = Ultimates.sanctuary(entity);
            cooldown = n.sanctuaryCooldown;
        } else {
            done = Ultimates.guard(entity);
            cooldown = n.guardCooldown;
        }
        if (done) {
            instance.addMasteryPoint(entity);
            instance.setCoolDown((int) Math.max(1, cooldown), mode);
            instance.markDirty();
        }
    }
}
