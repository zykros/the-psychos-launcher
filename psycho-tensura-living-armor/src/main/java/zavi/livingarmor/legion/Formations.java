package zavi.livingarmor.legion;

import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.Stage;

import java.util.List;

/** Where each construct of a legion should stand. */
public final class Formations {
    private Formations() {}

    /** The owner picks a formation by its number; false if their stage has not unlocked it. */
    static boolean choose(LivingEntity owner, Stage stage, int number) {
        return false;
    }

    /** A formation's number from its name, 0 for none. */
    public static int number(String name) {
        return 0;
    }

    /** How many formations a stage has unlocked. */
    public static int unlocked(Stage stage) {
        return 0;
    }

    static void second(LivingEntity owner, List<Construct> mine, Stage stage) {
    }
}
