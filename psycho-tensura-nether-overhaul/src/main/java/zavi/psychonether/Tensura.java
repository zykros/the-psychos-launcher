package zavi.psychonether;

import net.minecraft.entity.LivingEntity;

import java.lang.reflect.Method;

/**
 * Asks the Tensura: Reincarnated mod how strong somebody is: their
 * existence points (EP). Tensura is asked by name rather than built
 * against, so this mod runs without it. (Read from tensura-fabric 2.0.1.5:
 * io.github.manasmods.tensura.storage.TensuraStorages.getExistenceFrom(LivingEntity),
 * which gives an IExistence with getEP().)
 */
public final class Tensura {
    static final String STORAGES = "io.github.manasmods.tensura.storage.TensuraStorages";
    private static boolean complained;
    private static Boolean present;

    private Tensura() {}

    /** Whether Tensura is on this server at all. */
    public static boolean present() {
        if (present == null) {
            try {
                Class.forName(STORAGES);
                present = true;
            } catch (ClassNotFoundException | LinkageError e) {
                present = false;
            }
        }
        return present;
    }

    /** Somebody's EP, or 0 when Tensura is not on the server (or cannot be asked). */
    public static double ep(LivingEntity entity) {
        return present() ? ep(STORAGES, entity) : 0;
    }

    /** How many magicules somebody has just now, or 0 without Tensura. */
    public static double magicule(LivingEntity entity) {
        return present() ? magicule(STORAGES, entity) : 0;
    }

    public static double magicule(String storagesClass, LivingEntity entity) {
        try {
            Method from = Class.forName(storagesClass).getMethod("getExistenceFrom", LivingEntity.class);
            Object existence = from.invoke(null, entity);
            Object m = existence == null ? null : from.getReturnType().getMethod("getMagicule").invoke(existence);
            return m instanceof Number n && n.doubleValue() > 0 ? n.doubleValue() : 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return 0;
        }
    }

    /**
     * Takes magicules from somebody: true if they had that many. If they
     * had fewer, what they had is taken and the answer is false. (Tensura's
     * own names, read from tensura-fabric 2.0.1.5: IExistence.getMagicule(),
     * setMagicule(double) and markDirty(), which is what sends the change
     * to the player's game.) Only ever lowers the number, never below 0.
     */
    public static boolean drain(LivingEntity entity, double amount) {
        return present() && drain(STORAGES, entity, amount);
    }

    public static boolean drain(String storagesClass, LivingEntity entity, double amount) {
        try {
            Method from = Class.forName(storagesClass).getMethod("getExistenceFrom", LivingEntity.class);
            Object existence = from.invoke(null, entity);
            if (existence == null) {
                return false;
            }
            Class<?> type = from.getReturnType();
            Object m = type.getMethod("getMagicule").invoke(existence);
            double have = m instanceof Number n ? n.doubleValue() : 0;
            if (Double.isNaN(have) || have <= 0) {
                return false;
            }
            type.getMethod("setMagicule", double.class).invoke(existence, Math.max(0, have - amount));
            type.getMethod("markDirty").invoke(existence);
            return have >= amount;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (!complained) {
                complained = true;
                PsychoNether.LOG.warn("Could not draw magicules through Tensura ({}); demonite gear will not drain them", e.toString());
            }
            return true; // if Tensura cannot be asked, the gear is not starved for it
        }
    }

    /** The same, asking a storage class by its name (the tests use a stand-in). */
    public static double ep(String storagesClass, LivingEntity entity) {
        try {
            Method from = Class.forName(storagesClass).getMethod("getExistenceFrom", LivingEntity.class);
            Object existence = from.invoke(null, entity);
            if (existence == null) {
                return 0;
            }
            // Asked through the declared type: the object behind it need not be a public class.
            Object ep = from.getReturnType().getMethod("getEP").invoke(existence);
            return ep instanceof Number n && n.doubleValue() > 0 && !Double.isNaN(n.doubleValue()) ? n.doubleValue() : 0;
        } catch (ClassNotFoundException e) {
            return 0;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (!complained) {
                complained = true;
                PsychoNether.LOG.warn("Could not ask Tensura how strong a player is ({}); demons will not grow with players' power", e.toString());
            }
            return 0;
        }
    }
}
