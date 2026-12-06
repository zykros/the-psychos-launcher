package zavi.livingarmor.legion;

import io.github.manasmods.tensura.storage.TensuraStorages;
import io.github.manasmods.tensura.storage.ep.IExistence;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.LivingArmor;

import java.util.UUID;

/**
 * What Tensura is told about a construct's body: who summoned it (which
 * is what makes Tensura count it its owner's ally, give its owner the
 * credit for what it fells, and drop nothing when it falls), and how
 * much EP it amounts to.
 */
final class TensuraSide {
    private static boolean warned;

    private TensuraSide() {}

    static void bind(LivingEntity body, UUID owner, Stats stats) {
        try {
            IExistence existence = TensuraStorages.getExistenceFrom(body);
            existence.setSummoner(owner);
            double half = Math.max(1, stats.ep() / 2);
            EnergyHelper.setMaxAura(body, half);
            EnergyHelper.setMaxMagicule(body, half);
            existence.setAura(half);
            existence.setMagicule(half);
            existence.markDirty();
        } catch (RuntimeException | LinkageError e) {
            if (!warned) {
                warned = true;
                LivingArmor.LOG.warn("Could not tell Tensura about an animated armor; it will fight, but Tensura will not know whose it is.", e);
            }
        }
    }
}
