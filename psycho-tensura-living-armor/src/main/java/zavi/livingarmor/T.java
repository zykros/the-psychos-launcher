package zavi.livingarmor;

import io.github.manasmods.manascore.race.api.ManasRaceInstance;
import io.github.manasmods.manascore.race.api.RaceAPI;
import io.github.manasmods.tensura.storage.TensuraStorages;
import io.github.manasmods.tensura.storage.ep.IExistence;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.race.ArmorRace;

import java.util.Optional;

/**
 * The few things asked of Tensura all over the mod, in one place: who is
 * a Living Armor and of what stage, and magicules. Magicules are taken by
 * setting the number, never with Tensura's drainEnergy (which kills
 * whoever it empties), nobody is ever taken to nothing (Tensura answers
 * that with sleep), and nobody is filled past their greatest (Tensura
 * answers that with poisoning).
 */
public final class T {
    private T() {}

    public static Optional<ManasRaceInstance> race(LivingEntity entity) {
        return RaceAPI.getRaceFrom(entity).getRace();
    }

    /** The stage of a Living Armor, or null for anybody else. */
    public static Stage stage(LivingEntity entity) {
        if (entity == null) {
            return null;
        }
        Optional<ManasRaceInstance> race = race(entity);
        return race.isPresent() && race.get().getRace() instanceof ArmorRace armor ? armor.stage : null;
    }

    public static boolean isArmor(LivingEntity entity) {
        return stage(entity) != null;
    }

    /** What the race remembers about this player (counters for its evolutions and skills); Tensura carries it through evolutions. */
    public static CompoundTag memory(LivingEntity entity) {
        Optional<ManasRaceInstance> race = race(entity);
        return race.isPresent() ? race.get().getOrCreateTag() : new CompoundTag();
    }

    public static void remembered(LivingEntity entity) {
        race(entity).ifPresent(ManasRaceInstance::markDirty);
    }

    public static IExistence existence(LivingEntity entity) {
        return TensuraStorages.getExistenceFrom(entity);
    }

    public static double magicule(LivingEntity entity) {
        return existence(entity).getMagicule();
    }

    public static double maxMagicule(LivingEntity entity) {
        return EnergyHelper.getMaxMagicule(entity);
    }

    public static double aura(LivingEntity entity) {
        return existence(entity).getAura();
    }

    public static double maxAura(LivingEntity entity) {
        return EnergyHelper.getMaxAura(entity);
    }

    /** Base EP: greatest aura plus greatest magicules, before what gear and skills add. */
    public static double ep(LivingEntity entity) {
        return EnergyHelper.getBaseMaxEP(entity);
    }

    /** This percentage of the creature's greatest magicules. */
    public static double share(LivingEntity entity, double percent) {
        return maxMagicule(entity) * percent / 100.0;
    }

    /** Whether the creature could pay this many magicules and still keep one. */
    public static boolean canPay(LivingEntity entity, double cost) {
        return cost <= 0 || magicule(entity) - cost >= 1;
    }

    /** Takes this many magicules if the creature can pay and keep one; false, and nothing taken, if not. */
    public static boolean pay(LivingEntity entity, double cost) {
        if (cost <= 0) {
            return true;
        }
        IExistence existence = existence(entity);
        if (existence.getMagicule() - cost < 1) {
            return false;
        }
        existence.setMagicule(existence.getMagicule() - cost);
        existence.markDirty();
        return true;
    }

    /** Takes up to this many magicules, leaving at least one; says how many were taken. */
    public static double take(LivingEntity entity, double amount) {
        IExistence existence = existence(entity);
        double taken = Math.max(0, Math.min(amount, existence.getMagicule() - 1));
        if (taken > 0) {
            existence.setMagicule(existence.getMagicule() - taken);
            existence.markDirty();
        }
        return taken;
    }

    /** Gives up to this many magicules, never past the greatest; says how many were given. */
    public static double give(LivingEntity entity, double amount) {
        IExistence existence = existence(entity);
        double given = Math.max(0, Math.min(amount, maxMagicule(entity) - existence.getMagicule()));
        if (given > 0) {
            existence.setMagicule(existence.getMagicule() + given);
            existence.markDirty();
        }
        return given;
    }
}
