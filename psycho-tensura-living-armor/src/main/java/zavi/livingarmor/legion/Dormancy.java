package zavi.livingarmor.legion;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;

/**
 * Putting a construct away as a spirit and calling it back. Asleep it
 * costs nothing and takes up no command, but it does not mend, it cannot
 * be put away in the middle of a fight, and waking it takes time and
 * magicules: it is storage, not a way out of a blow.
 */
public final class Dormancy {
    private Dormancy() {}

    public enum Answer { OK, NOT_YOURS, FIGHTING, ALREADY, TOO_MANY, NO_CAPACITY, NO_MAGICULES, NO_ROOM }

    /** Puts one to sleep whatever it is doing (its owner stopped being a Living Armor, or it starved). */
    static void sleep(MinecraftServer server, Construct c, long now) {
        ConstructEntity body = Legion.body(c.id);
        if (body != null) {
            body.store();
            body.withdraw();
        }
        c.life = Construct.Life.DORMANT;
        c.dormantSince = now;
        c.wakeAt = 0;
        c.focus = null;
        c.wearer = null;
        Legion.state(server).setDirty();
    }

    /** The owner asks for one to be put away. */
    public static Answer rest(LivingEntity owner, Construct c) {
        if (c == null || !c.owner.equals(owner.getUUID())) {
            return Answer.NOT_YOURS;
        }
        if (c.life == Construct.Life.DORMANT) {
            return Answer.ALREADY;
        }
        long now = owner.level().getGameTime();
        Stage stage = T.stage(owner);
        MinecraftServer server = owner.getServer();
        if (now - c.lastFight < Config.get().legion.dormantCombatLockSeconds * 20) {
            return Answer.FIGHTING;
        }
        if (stage != null) {
            int asleep = 0;
            for (Construct other : Legion.state(server).of(c.owner)) {
                if (other.life == Construct.Life.DORMANT) {
                    asleep++;
                }
            }
            if (asleep >= Math.ceil(Legion.most(owner, stage) * Config.get().legion.dormantPerActive) + Bonus.arsenal(owner)) {
                return Answer.NO_ROOM;
            }
        }
        if (c.life == Construct.Life.ATTACHED) {
            zavi.livingarmor.link.Links.endFor(server, c, zavi.livingarmor.link.Links.End.ORDERED);
        }
        sleep(server, c, now);
        return Answer.OK;
    }

    /** The owner asks for one to be woken: paid for now, awake in a while. */
    public static Answer wake(LivingEntity owner, Construct c) {
        if (c == null || !c.owner.equals(owner.getUUID())) {
            return Answer.NOT_YOURS;
        }
        if (c.life != Construct.Life.DORMANT || c.wakeAt != 0) {
            return Answer.ALREADY;
        }
        Stage stage = T.stage(owner);
        if (stage == null) {
            return Answer.NOT_YOURS;
        }
        MinecraftServer server = owner.getServer();
        int waking = 0;
        double wakingCapacity = 0;
        for (Construct other : Legion.state(server).of(c.owner)) {
            if (other.life == Construct.Life.DORMANT && other.wakeAt != 0) {
                waking++;
                wakingCapacity += Stats.of(other, stage).capacity();
            }
        }
        if (Legion.serving(server, c.owner) + waking >= Legion.most(owner, stage)) {
            return Answer.TOO_MANY;
        }
        if (Legion.used(server, c.owner, stage) + wakingCapacity + Stats.of(c, stage).capacity() > Legion.capacity(owner, stage) + 1.0e-6) {
            return Answer.NO_CAPACITY;
        }
        double cost = Math.max(1, c.invested * Config.get().legion.wakeCostShare * Bonus.wake(owner));
        if (!T.pay(owner, cost)) {
            return Answer.NO_MAGICULES;
        }
        c.wakeAt = owner.level().getGameTime() + (long) (Config.get().legion.wakeSeconds * 20 * Bonus.wake(owner));
        Legion.state(server).setDirty();
        return Answer.OK;
    }

    /** Once a second for a sleeping construct of an owner who is here. */
    static void second(LivingEntity owner, Construct c, Stage stage, long now) {
        if (c.wakeAt != 0 && now >= c.wakeAt) {
            c.wakeAt = 0;
            c.life = Construct.Life.ACTIVE;
            c.move = Construct.Move.FOLLOW;
            c.anchor = null;
            c.emptySince = 0;
            Legion.state(owner.getServer()).setDirty();
        }
    }
}
