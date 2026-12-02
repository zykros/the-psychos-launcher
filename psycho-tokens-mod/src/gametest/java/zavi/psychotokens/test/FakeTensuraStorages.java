package zavi.psychotokens.test;

import net.minecraft.entity.LivingEntity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A stand-in for Tensura's TensuraStorages, with the same names the mod
 * asks for (read from tensura-fabric 2.0.1.5), so the asking can be tested
 * without that mod on the test server. As in Tensura, what comes back is
 * declared as an interface and is really a class nobody else can see.
 */
public final class FakeTensuraStorages {
    public static final Map<UUID, Double> EP = new ConcurrentHashMap<>();

    public interface IExistence {
        double getEP();
    }

    private record Hidden(double ep) implements IExistence {
        @Override
        public double getEP() {
            return ep;
        }
    }

    public static IExistence getExistenceFrom(LivingEntity entity) {
        Double ep = EP.get(entity.getUuid());
        return ep == null ? null : new Hidden(ep);
    }
}
