package zavi.livingworld;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;

import java.util.function.Predicate;

/**
 * How a spellcaster fights, shared by the orc shamans and the guild's
 * mages: it keeps its distance, and every few seconds marks the ground
 * where its enemy stands and, a second later, strikes that spot. The mark
 * shows the whole second, and the strike lands where the enemy was, not
 * where it is: anyone who keeps moving is not hit.
 */
public final class Caster {
    public static final int WINDUP = 22, EVERY = 70;
    /** What one spell costs in magicules, beside Tensura. */
    public static final double COST = 300;
    private int wind = -1, wait = 30;
    /** What Tensura's skills make of this caster: how much of a spell's price it pays, how many ticks sooner it is ready again, and whether an enemy near is jamming it. */
    public double thrift = 1;
    public int quick;
    public boolean jammed;
    private Vec3d aim;

    public boolean winding() {
        return wind >= 0;
    }

    /** For the tests. */
    public Vec3d aim() {
        return aim;
    }

    public void tick(PathAwareEntity self, LivingEntity target, Predicate<LivingEntity> friend, float damage) {
        if (!(self.getWorld() instanceof ServerWorld world)) {
            return;
        }
        boolean evil = self instanceof RaiderEntity;
        ParticleEffect mark = evil ? ParticleTypes.WITCH : ParticleTypes.ENCHANTED_HIT;
        if (wind >= 0) {
            wind++;
            for (int i = 0; i < 6; i++) {   // a ring on the ground, closing as the second runs out
                double a = self.getRandom().nextDouble() * Math.PI * 2, r = 1.8 * (1 - wind / (double) WINDUP) + 0.4;
                world.spawnParticles(mark, aim.x + Math.cos(a) * r, aim.y + 0.1, aim.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
            }
            if (wind >= WINDUP) {
                wind = -1;
                wait = EVERY - quick;
                world.spawnParticles(evil ? ParticleTypes.SCULK_SOUL : ParticleTypes.END_ROD, aim.x, aim.y + 0.5, aim.z, 30, 0.6, 0.8, 0.6, 0.05);
                SoundEvent boom = Sounds.effect(evil ? "hex_strike" : "spell_strike");
                world.playSound(null, aim.x, aim.y, aim.z, boom != null ? boom : SoundEvents.ENTITY_EVOKER_CAST_SPELL, SoundCategory.HOSTILE, 1f, 1f);
                for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, new net.minecraft.util.math.Box(aim, aim).expand(1.8, 2.5, 1.8), e -> e != self && e.isAlive() && !friend.test(e))) {
                    e.damage(world.getDamageSources().indirectMagic(self, self), damage);
                }
            }
            return;
        }
        if (target == null || !target.isAlive()) {
            wait = Math.max(wait, 20);
            return;
        }
        double d = self.squaredDistanceTo(target);
        if (d < 36) {   // too close: back away
            Vec3d away = self.getPos().subtract(target.getPos()).normalize().multiply(6).add(self.getPos());
            self.getNavigation().startMovingTo(away.x, away.y, away.z, 1.1);
        } else if (d > 196) {
            self.getNavigation().startMovingTo(target, 1.0);
        } else if (self.age % 20 == 0) {
            self.getNavigation().stop();
        }
        self.getLookControl().lookAt(target, 30f, 30f);
        if (--wait <= 0 && d < 256 && self.canSee(target)) {
            // Beside Tensura a spell is paid for in magicules: the land's where it has them to give, else the caster's own.
            // One who has run dry can only wait until some come back.
            if (!Tensura.draw(self, COST * thrift * (jammed ? 2 : 1))) {
                wait = 40;
                world.spawnParticles(ParticleTypes.SMOKE, self.getX(), self.getBodyY(0.9), self.getZ(), 6, 0.2, 0.2, 0.2, 0.01);
                return;
            }
            wind = 0;
            aim = target.getPos();
            SoundEvent chant = Sounds.effect(evil ? "hex_chant" : "spell_chant");
            world.playSound(null, self.getX(), self.getY(), self.getZ(), chant != null ? chant : SoundEvents.ENTITY_EVOKER_PREPARE_ATTACK, SoundCategory.HOSTILE, 1f, 1f);
        }
    }
}
