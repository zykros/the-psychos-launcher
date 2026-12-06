package zavi.livingarmor.legion;

import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;

/** Looking after a construct: its role, its reserve, its repairs and its equipment. */
public final class Workshop {
    private Workshop() {}

    /** Gives a construct a role. Null if done, else why not. */
    static String role(LivingEntity owner, Stage stage, Construct c, int number) {
        if (number < 0 || number >= Construct.Role.values().length) {
            return "nothing";
        }
        Construct.Role role = Construct.Role.values()[number];
        if (!stage.atLeast(Roles.of(role).from())) {
            return "locked";
        }
        if (role == c.role) {
            return null;
        }
        // a dearer role must fit the command that is free, and the difference in its making is paid
        double before = Stats.of(c, stage).capacity();
        Construct.Role old = c.role;
        c.role = role;
        Stats after = Stats.of(c, stage);
        if (c.life != Construct.Life.DORMANT
                && Legion.used(owner.getServer(), c.owner, stage) > Legion.capacity(owner, stage) + 1.0e-6 && after.capacity() > before) {
            c.role = old;
            return "no_capacity";
        }
        double extra = Math.max(0, Economy.create(T.maxMagicule(owner), stage.numbers().capacity, after) - c.invested);
        if (!T.pay(owner, extra)) {
            c.role = old;
            return "no_magicules";
        }
        c.invested += extra;
        c.reserve = Math.min(c.reserve, after.reserve());
        ConstructEntity body = Legion.body(c.id);
        if (body != null) {
            body.restat();
        }
        return null;
    }

    /** The spells a Spellbound Armor can be given. */
    public static final String[] SPELLS = {"bolt", "ward", "mend"};

    /** Gives a Spellbound Armor its spell by number, or the next one for -1. Null if done, else why not. */
    static String spell(Construct c, int number) {
        if (c.role != Construct.Role.SPELLBOUND) {
            return "locked";
        }
        int now = java.util.Arrays.asList(SPELLS).indexOf(c.spell);
        int next = number < 0 ? (Math.max(0, now) + 1) % SPELLS.length : number;
        if (next >= SPELLS.length) {
            return "nothing";
        }
        c.spell = SPELLS[next];
        return null;
    }

    /** Gives a construct magicules for its reserve: "percent" of what it lacks, from its owner's own. */
    static String fill(LivingEntity owner, Stage stage, Construct c, int percent) {
        double most = Stats.of(c, stage).reserve();
        double lacks = Math.max(0, most - c.reserve) * Math.max(1, Math.min(100, percent)) / 100.0;
        if (lacks < 1) {
            return "nothing";
        }
        double given = T.take(owner, lacks);
        if (given < 1) {
            return "no_magicules";
        }
        c.reserve = Math.min(most, c.reserve + given);
        if (c.reserve > 0) {
            c.emptySince = 0;
        }
        return null;
    }
}
