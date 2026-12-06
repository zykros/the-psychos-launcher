package zavi.livingarmor.legion;

import io.github.manasmods.tensura.util.SubordinateHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Config;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Whom a construct may fight, and whom it chooses. The rules: never its
 * owner, never anything of its owner's (other constructs, Tensura
 * subordinates, tamed animals), never anyone Tensura or the game's teams
 * call an ally; a player only on its owner's word, and only where
 * players may fight each other; another player's creature only when it
 * is itself the threat.
 */
public final class Targeting {
    private Targeting() {}

    /** May this construct fight that creature at all? "ordered" is true when its owner named the target. */
    public static boolean may(ConstructEntity construct, LivingEntity target, boolean ordered) {
        if (target == null || target == construct || !target.isAlive() || target.isRemoved() || target.level() != construct.level()) {
            return false;
        }
        if (target instanceof ArmorStand || !target.canBeSeenAsEnemy()) {
            return false;
        }
        UUID owner = construct.getOwnerUUID();
        if (owner == null || owner.equals(target.getUUID())) {
            return false;
        }
        UUID theirs = owner(target);
        if (owner.equals(theirs)) {
            return false;
        }
        LivingEntity master = construct.getOwner();
        if (master != null && (master.isAlliedTo(target) || target.isAlliedTo(master) || SubordinateHelper.isAlly(master, target))) {
            return false;
        }
        if (construct.record != null && target.getUUID().equals(construct.record.ward)) {
            return false;
        }
        // whoever wears its owner, or one of its owner's constructs, is under its protection
        if (zavi.livingarmor.link.Links.wears(owner, target)) {
            return false;
        }
        Player player = target instanceof Player p ? p : theirs != null && target.level().getPlayerByUUID(theirs) != null ? target.level().getPlayerByUUID(theirs) : null;
        if (player != null) {
            // a player, or a player's creature: only if ordered or if it is the one attacking, and only where players may fight
            if (!Config.get().legion.mayAttackPlayers || target.getServer() == null || !target.getServer().isPvpAllowed()) {
                return false;
            }
            if (master instanceof Player mine && !mine.canHarmPlayer(player)) {
                return false;
            }
            return ordered || threat(construct, target);
        }
        return true;
    }

    /** Whose creature this is, by Tensura's reckoning (which takes in summons, named subordinates and tamed animals); null for nobody's. */
    public static UUID owner(LivingEntity entity) {
        if (entity instanceof ConstructEntity construct) {
            return construct.getOwnerUUID();
        }
        try {
            return SubordinateHelper.getSubordinateOwnerUUID(entity);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Is that creature attacking this construct, its owner, whoever it guards, or another of its owner's constructs? */
    public static boolean threat(ConstructEntity construct, LivingEntity target) {
        LivingEntity master = construct.getOwner();
        LivingEntity ward = construct.ward();
        // an owner that is being worn has its wearer's enemies for its own
        LivingEntity worn = construct.getOwnerUUID() == null ? null : zavi.livingarmor.link.Links.wearerOf(construct.getOwnerUUID());
        if (worn != null && struck(worn, target)) {
            return true;
        }
        if (target instanceof Mob mob) {
            LivingEntity after = mob.getTarget();
            if (after != null && (after == construct || after == master || after == ward || after == worn
                    || after instanceof ConstructEntity fellow && Objects.equals(fellow.getOwnerUUID(), construct.getOwnerUUID()))) {
                return true;
            }
        }
        return struck(construct, target) || struck(master, target) || struck(ward, target);
    }

    /** Did that creature strike this one within the last five seconds? */
    private static boolean struck(LivingEntity who, LivingEntity by) {
        return who != null && who.getLastHurtByMob() == by && who.tickCount - who.getLastHurtByMobTimestamp() < 100;
    }

    /** Is that creature a foe by nature: a monster that is nobody's? */
    public static boolean hostile(LivingEntity target) {
        return target instanceof Enemy && owner(target) == null;
    }

    /**
     * The foe this construct should take up, or null. Threats come before
     * mere monsters, and nearer before further; a defensive construct takes
     * up only threats. Nothing further from its post than its leash.
     */
    public static LivingEntity pick(ConstructEntity construct, Vec3 post, UUID avoid) {
        Construct record = construct.record;
        if (record == null || record.stance == Construct.Stance.PASSIVE || record.move == Construct.Move.RETREAT) {
            return null;
        }
        Config.Legion n = Config.get().legion;
        double sight = n.sight + record.rank() * Config.get().roles.rankSight + (record.role == Construct.Role.MARKSMAN ? 6 : 0), leash = construct.leash();
        // a Guardian looks to what is nearest its charge, not nearest itself
        LivingEntity charge = record.role == Construct.Role.GUARDIAN ? (construct.ward() != null ? construct.ward() : construct.getOwner()) : null;
        AABB box = construct.getBoundingBox().inflate(sight, sight / 2, sight);
        List<LivingEntity> near = construct.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != construct && e.isAlive());
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        boolean aggressive = record.stance == Construct.Stance.AGGRESSIVE;
        for (LivingEntity one : near) {
            if (one.getUUID().equals(avoid) || one instanceof ConstructEntity || one.getUUID().equals(construct.getOwnerUUID())) {
                continue;
            }
            boolean threat = threat(construct, one);
            if (!threat && !(aggressive && hostile(one))) {
                continue;
            }
            if (!may(construct, one, false)) {
                continue;
            }
            if (post != null && one.position().distanceToSqr(post) > leash * leash) {
                continue;
            }
            if (!threat && !construct.getSensing().hasLineOfSight(one)) {
                continue;
            }
            double score = (charge != null ? charge.distanceToSqr(one) : construct.distanceToSqr(one)) - (threat ? 10000 : 0);
            if (score < bestScore) {
                bestScore = score;
                best = one;
            }
        }
        boolean network = Bonus.network(construct.getOwner());
        if (best == null && (network || construct.record != null && (Commanders.leader(construct.record.id) != null || construct.record.role == Construct.Role.COMMANDER))) {
            // the Tactical Network: with no foe of its own, it takes up one a fellow nearby is fighting
            double reach = Config.get().armorer.networkRange;
            for (ConstructEntity fellow : Legion.BODIES.values()) {
                LivingEntity theirs = fellow.getTarget();
                if (fellow == construct || theirs == null || !construct.sameOwner(fellow) || fellow.level() != construct.level() || fellow.distanceToSqr(construct) > reach * reach
                        || theirs.getUUID().equals(avoid) || !may(construct, theirs, false) || !network && !Commanders.together(construct, fellow)) {
                    continue;
                }
                if (post != null && theirs.position().distanceToSqr(post) > leash * leash) {
                    continue;
                }
                double score = construct.distanceToSqr(theirs);
                if (score < bestScore) {
                    bestScore = score;
                    best = theirs;
                }
            }
        }
        return best;
    }
}
