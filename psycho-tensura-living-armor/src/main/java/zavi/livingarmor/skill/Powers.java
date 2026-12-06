package zavi.livingarmor.skill;

import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Bonus;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Stats;

/**
 * What a Living Armor's skills and awakening add to its legion, its
 * vessel and its wearing.
 *
 * Armorer's four standing gifts: Armor Manipulation (further command, a
 * lighter vessel), Shared Armament (a wearer gets more of the armor's
 * enchantments), Tactical Network (constructs share what they see) and
 * Parallel Command (more constructs, more command).
 *
 * The awakened stages: the Abyssal one's constructs strike harder and at
 * the soul; the Celestial one's are harder to fell.
 *
 * Hephaestus: Spiritual Foundry, Divine Armament, Legion Authority and
 * Sovereign Arsenal. Aegis: Life Link, Energy Circulation and the
 * Multi-Guardian Network. A Sovereign's Domain: shared foes, and
 * defenders that stand firmer inside it.
 */
final class Powers implements Bonus.Source {
    @Override
    public int constructs(LivingEntity owner) {
        double armorer = ArmorSkills.armorerStrength(owner);
        return armorer <= 0 ? 0 : (int) Math.floor(Config.get().armorer.parallelConstructs * armorer);
    }

    @Override
    public double capacity(LivingEntity owner, Stage stage) {
        double percent = Config.get().armorer.parallelCapacityPercent * ArmorSkills.armorerStrength(owner);
        if (Ultimates.has(owner, Ultimates.HEPHAESTUS)) {
            percent += Config.get().ultimate.authorityCapacityPercent;
        }
        return stage.numbers().capacity * percent / 100.0;
    }

    @Override
    public double createCost(LivingEntity owner) {
        return forge(owner);
    }

    @Override
    public double range(LivingEntity owner) {
        Stage stage = T.stage(owner);
        if (stage == null) {
            return 0;
        }
        double percent = Config.get().armorer.manipulationRangePercent * ArmorSkills.armorerStrength(owner);
        if (Ultimates.has(owner, Ultimates.HEPHAESTUS)) {
            percent += Config.get().ultimate.authorityRangePercent;
        }
        return stage.numbers().commandRange * percent / 100.0;
    }

    @Override
    public double upkeep(LivingEntity owner, Stats stats) {
        Config.Ultimate n = Config.get().ultimate;
        return stats.capacity() >= n.armamentFromCapacity && Ultimates.has(owner, Ultimates.HEPHAESTUS) ? n.armamentUpkeepTimes : 1;
    }

    @Override
    public boolean network(LivingEntity owner) {
        return ArmorSkills.armorerStrength(owner) > 0 || Domain.of(owner.getUUID()) != null;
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

    @Override
    public double strike(LivingEntity owner) {
        return T.stage(owner) == Stage.ABYSSAL ? Config.get().paths.abyssalStrikeTimes : 1;
    }

    @Override
    public double soul(LivingEntity owner) {
        return T.stage(owner) == Stage.ABYSSAL ? Config.get().paths.abyssalSoulPercent / 100.0 : 0;
    }

    @Override
    public double ward(LivingEntity owner, ConstructEntity body) {
        double times = T.stage(owner) == Stage.CELESTIAL ? Config.get().paths.celestialWardTimes : 1;
        if (body.record != null && (body.record.role == Construct.Role.GUARDIAN || body.record.role == Construct.Role.SENTINEL) && Domain.covers(owner.getUUID(), body)) {
            times *= 1 - Config.get().domain.defendersEasePercent / 100.0;
        }
        return times;
    }

    @Override
    public double forge(LivingEntity owner) {
        return Ultimates.has(owner, Ultimates.HEPHAESTUS) ? Config.get().ultimate.foundryTimes : 1;
    }

    @Override
    public int arsenal(LivingEntity owner) {
        return Ultimates.has(owner, Ultimates.HEPHAESTUS) ? Config.get().ultimate.arsenalVessels : 0;
    }

    @Override
    public double wake(LivingEntity owner) {
        return Ultimates.has(owner, Ultimates.HEPHAESTUS) ? Config.get().ultimate.arsenalWakeTimes : 1;
    }

    @Override
    public double intercept(LivingEntity armor) {
        return Ultimates.has(armor, Ultimates.AEGIS) ? Config.get().ultimate.lifeLinkInterceptPoints : 0;
    }

    @Override
    public double interceptCost(LivingEntity armor) {
        return Ultimates.has(armor, Ultimates.AEGIS) ? Config.get().ultimate.lifeLinkCostTimes : 1;
    }

    @Override
    public double guardians(LivingEntity owner) {
        return Ultimates.has(owner, Ultimates.AEGIS) ? Config.get().ultimate.guardiansInterceptPoints : 0;
    }

    @Override
    public double transfer(LivingEntity armor) {
        return Ultimates.has(armor, Ultimates.AEGIS) ? Config.get().ultimate.circulationTimes : 1;
    }
}
