package zavi.livingarmor.legion;

import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.Stage;

/** What an owner's skills and awakening add to their legion, vessel and wearing. Filled in by the skills; nothing on their own. */
public final class Bonus {
    private Bonus() {}

    public interface Source {
        default int constructs(LivingEntity owner) {
            return 0;
        }

        default double capacity(LivingEntity owner, Stage stage) {
            return 0;
        }

        /** A multiplier on what raising costs. */
        default double createCost(LivingEntity owner) {
            return 1;
        }

        /** Blocks added to the command range. */
        default double range(LivingEntity owner) {
            return 0;
        }

        /** A multiplier on the upkeep of one construct. */
        default double upkeep(LivingEntity owner, Stats stats) {
            return 1;
        }

        /** Do this owner's constructs tell one another of the foes they see? */
        default boolean network(LivingEntity owner) {
            return false;
        }

        /** A multiplier on what a wearer gets of the armor's enchantments. */
        default double armament(LivingEntity owner) {
            return 1;
        }

        /** A multiplier on how much a young spirit's own armor slows it. */
        default double weight(LivingEntity owner) {
            return 1;
        }

        /** A multiplier on the blows this owner's constructs deal. */
        default double strike(LivingEntity owner) {
            return 1;
        }

        /** The share of a construct's blow that is dealt again as harm to the soul. */
        default double soul(LivingEntity owner) {
            return 0;
        }

        /** A multiplier on the blows that land on this construct. */
        default double ward(LivingEntity owner, ConstructEntity body) {
            return 1;
        }

        /** A multiplier on the magicules of repairs, new pieces and mending. */
        default double forge(LivingEntity owner) {
            return 1;
        }

        /** Sleeping constructs an owner may keep beyond the usual room. */
        default int arsenal(LivingEntity owner) {
            return 0;
        }

        /** A multiplier on what waking a construct costs and how long it takes. */
        default double wake(LivingEntity owner) {
            return 1;
        }

        /** Points added to the share of a blow a worn Living Armor takes. */
        default double intercept(LivingEntity armor) {
            return 0;
        }

        /** A multiplier on the magicules a taken blow costs a worn Living Armor. */
        default double interceptCost(LivingEntity armor) {
            return 1;
        }

        /** Points added to the share of a blow a worn construct takes. */
        default double guardians(LivingEntity owner) {
            return 0;
        }

        /** A multiplier on the magicules that reach a wearer when the armor gives of its own. */
        default double transfer(LivingEntity armor) {
            return 1;
        }
    }

    public static Source source = new Source() {};

    static int constructs(LivingEntity owner) {
        return source.constructs(owner);
    }

    static double capacity(LivingEntity owner, Stage stage) {
        return source.capacity(owner, stage);
    }

    static double createCost(LivingEntity owner) {
        return source.createCost(owner);
    }

    static double range(LivingEntity owner) {
        return source.range(owner);
    }

    public static double upkeep(LivingEntity owner, Stats stats) {
        return owner == null ? 1 : source.upkeep(owner, stats);
    }

    public static boolean network(LivingEntity owner) {
        return owner != null && source.network(owner);
    }

    public static double armament(LivingEntity owner) {
        return owner == null ? 1 : source.armament(owner);
    }

    public static double weight(LivingEntity owner) {
        return owner == null ? 1 : source.weight(owner);
    }

    public static double strike(LivingEntity owner) {
        return owner == null ? 1 : source.strike(owner);
    }

    public static double soul(LivingEntity owner) {
        return owner == null ? 0 : source.soul(owner);
    }

    public static double ward(LivingEntity owner, ConstructEntity body) {
        return owner == null ? 1 : source.ward(owner, body);
    }

    public static double forge(LivingEntity owner) {
        return owner == null ? 1 : source.forge(owner);
    }

    public static int arsenal(LivingEntity owner) {
        return owner == null ? 0 : source.arsenal(owner);
    }

    public static double wake(LivingEntity owner) {
        return owner == null ? 1 : source.wake(owner);
    }

    public static double intercept(LivingEntity armor) {
        return armor == null ? 0 : source.intercept(armor);
    }

    public static double interceptCost(LivingEntity armor) {
        return armor == null ? 1 : source.interceptCost(armor);
    }

    public static double guardians(LivingEntity owner) {
        return owner == null ? 0 : source.guardians(owner);
    }

    public static double transfer(LivingEntity armor) {
        return armor == null ? 1 : source.transfer(armor);
    }
}
