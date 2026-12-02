package zavi.psychonether.test;

import net.minecraft.entity.LivingEntity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** A stand-in for Tensura's TensuraStorages, with the same names the mod asks for (read from tensura-fabric 2.0.1.5). */
public final class FakeTensura {
    public static final Map<UUID, Double> EP = new ConcurrentHashMap<>();

    public static final Map<UUID, Double> MAGICULE = new ConcurrentHashMap<>();
    public static int dirtied;

    public interface IExistence {
        double getEP();

        double getMagicule();

        void setMagicule(double magicule);

        void markDirty();
    }

    private record Hidden(UUID who, double ep) implements IExistence {
        @Override
        public double getEP() {
            return ep;
        }

        @Override
        public double getMagicule() {
            return MAGICULE.getOrDefault(who, 0.0);
        }

        @Override
        public void setMagicule(double magicule) {
            MAGICULE.put(who, magicule);
        }

        @Override
        public void markDirty() {
            dirtied++;
        }
    }

    public static IExistence getExistenceFrom(LivingEntity entity) {
        Double ep = EP.get(entity.getUuid());
        return ep == null ? null : new Hidden(entity.getUuid(), ep);
    }
}
