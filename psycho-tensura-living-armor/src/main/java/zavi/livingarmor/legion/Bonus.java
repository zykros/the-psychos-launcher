package zavi.livingarmor.legion;

import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.Stage;

/** What an owner's skills add to their legion, vessel and wearing. Filled in by the skills; nothing on their own. */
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

        /** A multiplier on the upkeep. */
        default double upkeep(LivingEntity owner) {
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

    static double upkeep(LivingEntity owner) {
        return source.upkeep(owner);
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
}
