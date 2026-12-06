package zavi.livingarmor.skill;

import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Bonus;

/**
 * What a Living Armor's skills add to its legion, its vessel and its
 * wearing. Armorer's four standing gifts are here: Armor Manipulation
 * (further command, a lighter vessel), Shared Armament (a wearer gets
 * more of the armor's enchantments), Tactical Network (constructs share
 * what they see) and Parallel Command (more constructs, more command).
 */
final class Powers implements Bonus.Source {
    @Override
    public int constructs(LivingEntity owner) {
        double armorer = ArmorSkills.armorerStrength(owner);
        return armorer <= 0 ? 0 : (int) Math.floor(Config.get().armorer.parallelConstructs * armorer);
    }

    @Override
    public double capacity(LivingEntity owner, Stage stage) {
        return stage.numbers().capacity * Config.get().armorer.parallelCapacityPercent / 100.0 * ArmorSkills.armorerStrength(owner);
    }

    @Override
    public double range(LivingEntity owner) {
        Stage stage = T.stage(owner);
        return stage == null ? 0 : stage.numbers().commandRange * Config.get().armorer.manipulationRangePercent / 100.0 * ArmorSkills.armorerStrength(owner);
    }

    @Override
    public boolean network(LivingEntity owner) {
        return ArmorSkills.armorerStrength(owner) > 0;
    }

    @Override
    public double armament(LivingEntity owner) {
        double armorer = ArmorSkills.armorerStrength(owner);
        return armorer <= 0 ? 1 : 1 + (Config.get().armorer.armamentTimes - 1) * armorer;
    }

    @Override
    public double weight(LivingEntity owner) {
        return ArmorSkills.armorerStrength(owner) > 0 ? Config.get().armorer.manipulationWeightTimes : 1;
    }
}
