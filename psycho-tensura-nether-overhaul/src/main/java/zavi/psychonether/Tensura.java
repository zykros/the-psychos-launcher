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
