package zavi.psychonether;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.goal.WanderAroundGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

/**
 * A guard of the Infernal Capital. It stands at the gates, leaves players
 * alone (unless one strikes it), and fights any demon or other monster
 * that comes near. It does not go for the dragon or the great bosses'
 * lairs: it keeps to its post.
 */
public class GuardEntity extends PathAwareEntity {
    public GuardEntity(EntityType<? extends GuardEntity> type, World world) {
        super(type, world);
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return MobEntity.createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 100).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 12)
                .add(EntityAttributes.GENERIC_ARMOR, 14).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.32).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 24)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.6);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(1, new MeleeAttackGoal(this, 1.0, true));
        goalSelector.add(5, new WanderAroundGoal(this, 0.6));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 8f));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this, GuardEntity.class, CitizenEntity.class));
        targetSelector.add(2, new ActiveTargetGoal<>(this, MobEntity.class, 5, true, false, e -> e instanceof Monster && !(e instanceof DragonEntity)));
    }

    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        setPersistent();
        setPositionTarget(getBlockPos(), 10); // its post
        return super.initialize(world, difficulty, reason, data);
    }

    private int lastCall = -600;
    private boolean fighting;

    @Override
    protected void mobTick() {
        super.mobTick();
        // Its challenge, called out when it turns on a monster; and a word to a player who comes close, now and then.
        boolean now = getTarget() != null && getTarget().isAlive();
        if (now && !fighting && age - lastCall > 200) {
            say("alert");
        } else if (!now && age % 100 == 0 && age - lastCall > 1200 && getWorld().getClosestPlayer(this, 5) != null) {
            say("greet");
        }
        fighting = now;
        if (age % 40 == 0 && getHealth() < getMaxHealth()) {
            heal(2f);
        }
    }

    private void say(String moment) {
        net.minecraft.sound.SoundEvent line = Sounds.person("guard", moment);
        if (line != null) {
            lastCall = age;
            getWorld().playSound(null, getX(), getEyeY(), getZ(), line, net.minecraft.sound.SoundCategory.VOICE, 1.4f, 1f);
        }
    }

    @Override
    public boolean cannotDespawn() {
        return true;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_PIGLIN_BRUTE_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_PIGLIN_BRUTE_DEATH;
    }
}
