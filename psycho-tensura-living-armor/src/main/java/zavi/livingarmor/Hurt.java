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
        if (source.getEntity() instanceof zavi.livingarmor.legion.ConstructEntity construct) {
            // a construct's arrow or spell never harms its own side
            java.util.UUID owner = construct.getOwnerUUID();
            if (construct.sameSide(entity) || owner != null && zavi.livingarmor.link.Links.wears(owner, entity)) {
                amount.set(0f);
                return;
            }
            net.minecraft.world.entity.LivingEntity master = construct.getOwner();
            double strike = zavi.livingarmor.legion.Bonus.strike(master), soul = zavi.livingarmor.legion.Bonus.soul(master);
            if (strike != 1) {
                amount.set((float) (amount.get() * strike));
            }
            if (soul > 0 && entity.isAlive()) {
                // the Abyssal legion's blows also cut at the soul; Tensura's own rules say what that does
                io.github.manasmods.tensura.damage.TensuraDamageHelper.directSpiritualHurt(entity, construct, (float) (amount.get() * soul));
            }
            if (source.getDirectEntity() != construct) {
                zavi.livingarmor.legion.Legion.struck(construct, entity, Math.min(amount.get(), entity.getHealth()));
            }
        }
        zavi.livingarmor.skill.Ultimates.hurt(entity, source, amount);
        zavi.livingarmor.legion.RoleMind.shield(entity, source, amount);
        zavi.livingarmor.link.Links.hurt(entity, source, amount);
        Vessel.hurt(entity, amount);
        // what a Living Armor deals with its own hands is counted towards its first evolution
        if (source.getEntity() instanceof net.minecraft.world.entity.player.Player striker && source.getDirectEntity() == striker && striker != entity && T.isArmor(striker)) {
            zavi.livingarmor.race.Deeds.add(striker, zavi.livingarmor.race.Deeds.FOUGHT, Math.min(amount.get(), entity.getHealth()));
        }
    }
}
