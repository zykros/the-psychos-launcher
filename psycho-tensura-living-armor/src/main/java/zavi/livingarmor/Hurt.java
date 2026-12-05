package zavi.livingarmor;

import io.github.manasmods.manascore.network.api.util.Changeable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.vessel.Vessel;

/**
 * The one place a blow is changed before it lands (ManasCore's hurt
 * event, which Tensura itself uses): first whoever stands in for the
 * struck takes their share, then a Living Armor's own body answers for
 * what is missing of it.
 */
final class Hurt {
    private Hurt() {}

    static void hurt(LivingEntity entity, DamageSource source, Changeable<Float> amount) {
        if (entity.level().isClientSide || amount.get() == null || amount.get() <= 0) {
            return;
        }
        Vessel.hurt(entity, amount);
    }
}
