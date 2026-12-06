package zavi.livingarmor.client;

import zavi.livingarmor.Stage;

/** What this player's game has been told about their own legion. */
public final class LegionView {
    private LegionView() {}

    /** False until the server has said anything. */
    public static boolean known;
    public static int serving, most;
    public static double used, capacity;

    /** The command capacity still free; a stage's own figure until the server has said. */
    public static double free(Stage stage) {
        return known ? Math.max(0, capacity - used) : stage.numbers().capacity;
    }
}
