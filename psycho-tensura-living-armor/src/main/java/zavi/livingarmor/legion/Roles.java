package zavi.livingarmor.legion;

import zavi.livingarmor.Stage;

/** The specializations a construct can be given, and what each changes about it. */
public final class Roles {
    private Roles() {}

    /** Multipliers on health, bare damage, speed, the cost to raise and the reserve; capacity points added; and the stage it asks of the owner. */
    public record Kind(double health, double damage, double speed, double cost, double reserve, double capacity, Stage from) {}

    private static final Kind[] KINDS = {
            new Kind(1, 1, 1, 1, 1, 0, Stage.LIVING),              // none
            new Kind(1.25, 0.85, 0.9, 1, 1, 0, Stage.DREAD),       // guardian
            new Kind(1.1, 1.15, 1, 1, 1, 0, Stage.DREAD),          // vanguard
            new Kind(0.85, 1.2, 1.25, 1, 1, 0, Stage.DREAD),       // duelist
            new Kind(0.85, 1, 1.05, 1, 1, 0, Stage.DREAD),         // marksman
            new Kind(0.9, 0.9, 1, 1.5, 2.5, 1.5, Stage.LORD),      // spellbound
            new Kind(1.3, 1, 0.8, 1, 1.2, 0, Stage.DREAD),         // sentinel
            new Kind(1.3, 1.15, 1, 2, 1.5, 4, Stage.SOVEREIGN),    // commander
    };

    public static Kind of(Construct.Role role) {
        return KINDS[role == null ? 0 : role.ordinal()];
    }
}
