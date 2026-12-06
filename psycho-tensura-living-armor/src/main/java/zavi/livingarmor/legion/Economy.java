package zavi.livingarmor.legion;

import zavi.livingarmor.Config;

/**
 * What a construct costs its owner in magicules. Tensura gives everyone
 * about the same few magicules back a second, whether they hold a
 * thousand or half a million, so a plain price is ruinous to a young
 * spirit and nothing to an old one. Each price is therefore two parts:
 * a small plain one by the construct's strength, and a share of the
 * owner's own greatest magicules, by how much of their command the
 * construct takes up. Filling one's whole command costs about the same
 * part of oneself at every stage.
 */
public final class Economy {
    private Economy() {}

    /** The part of an owner's command a construct takes: 0.5 for half of it. */
    public static double share(Stats stats, double fullCapacity) {
        return fullCapacity <= 0 ? 1 : stats.capacity() / fullCapacity;
    }

    /** To raise it. */
    public static double create(double greatest, double fullCapacity, Stats stats) {
        return stats.create() + greatest * Config.get().legion.createPercentOfMax / 100.0 * share(stats, fullCapacity);
    }

    /** To keep it, a second. */
    public static double upkeep(double greatest, double fullCapacity, Stats stats) {
        return stats.upkeep() + greatest * Config.get().legion.upkeepPercentOfMax / 100.0 * share(stats, fullCapacity);
    }

    /** To recall it over this many blocks. */
    public static double recall(double greatest, double fullCapacity, Stats stats, double blocks) {
        Config.Legion n = Config.get().legion;
        return (n.recallBase + n.recallPerBlock * blocks) * stats.capacity()
                + greatest * (n.recallPercentOfMax + n.recallPercentPerBlock * blocks) / 100.0 * share(stats, fullCapacity);
    }
}
