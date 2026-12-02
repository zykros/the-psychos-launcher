package zavi.psychotokens;

import net.minecraft.entity.LivingEntity;

import java.lang.reflect.Method;

/**
 * Asks the Tensura: Reincarnated mod how strong somebody is: their
 * existence points (EP), the number Tensura itself uses to rank players
 * and monsters.
 *
 * Tensura is asked by name rather than built against, so the mod runs the
 * same without it. (Read from tensura-fabric 2.0.1.5:
 * io.github.manasmods.tensura.storage.TensuraStorages.getExistenceFrom(LivingEntity),
 * which gives an IExistence with getEP().)
 */
public final class Tensura {
    static final String STORAGES = "io.github.manasmods.tensura.storage.TensuraStorages";
    private static boolean complained;

    private Tensura() {}

    /** Somebody's EP, or 0 when Tensura is not on the server (or cannot be asked). */
    public static double ep(LivingEntity entity) {
        return ep(STORAGES, entity);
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
            return 0; // Tensura is not on this server
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (!complained) {
                complained = true;
                PsychoTokens.LOG.warn("Could not ask Tensura how strong a player is ({}); bosses will not grow with players' power", e.toString());
            }
            return 0;
        }
    }
}
