package zavi.livingworld.test;

import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A stand-in for the two Tensura classes the mod asks, with the same method names
 * (read from tensura-fabric 2.0.1.3 and manascore 4.0.0.2): TensuraStorages.getExistenceFrom(entity).getEP()
 * and RaceAPI.getRaceFrom(entity).getRace() -> Optional of something with getRaceId().
 */
public final class FakeTensura {
    public static final Map<UUID, Double> EP = new ConcurrentHashMap<>();
    public static final Map<UUID, String> RACE = new ConcurrentHashMap<>();

    public interface IExistence {
        double getEP();
    }

    public interface Races {
        Optional<RaceInstance> getRace();
    }

    public record RaceInstance(Identifier id) {
        public Identifier getRaceId() {
            return id;
        }
    }

    public static IExistence getExistenceFrom(LivingEntity entity) {
        Double ep = EP.get(entity.getUuid());
        return ep == null ? null : () -> ep;
    }

    public static Races getRaceFrom(LivingEntity entity) {
        String race = RACE.get(entity.getUuid());
        return () -> race == null ? Optional.empty() : Optional.of(new RaceInstance(Identifier.of("tensura", race)));
    }
}
