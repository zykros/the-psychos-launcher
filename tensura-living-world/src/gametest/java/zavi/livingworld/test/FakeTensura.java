package zavi.livingworld.test;

import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A stand-in for the Tensura classes the mod asks, with the same method names
 * (read from tensura-fabric 2.0.1.3 and manascore 4.0.0.2): TensuraStorages.getExistenceFrom(entity) with getEP,
 * getMagicule, setMagicule, getAura, setAura and markDirty; RaceAPI.getRaceFrom(entity).getRace() -> Optional of
 * something with getRaceId(); EnergyHelper.getMaxMagicule / getMaxAura / setMaxMagicule / setMaxAura;
 * AreaMagiculeHelper.consumeMagicule(entity, amount); SkillAPI.getSkillsFrom(entity) with learnSkill(Identifier)
 * and getSkill(Identifier).
 */
public final class FakeTensura {
    public static final Map<UUID, Double> EP = new ConcurrentHashMap<>();
    public static final Map<UUID, String> RACE = new ConcurrentHashMap<>();
    /** Each one's magicules, aura, greatest magicules and greatest aura. */
    public static final Map<UUID, double[]> POWER = new ConcurrentHashMap<>();
    public static final Map<UUID, Set<Identifier>> KNOWN = new ConcurrentHashMap<>();
    /** What the land has to give wherever anybody stands. */
    public static double land;
    public static int dirtied;

    public interface IExistence {
        double getEP();

        double getMagicule();

        void setMagicule(double value);

        double getAura();

        void setAura(double value);

        void markDirty();

        default double getSpiritualHealth() {
            return 500;
        }
    }

    /** TensuraDamageHelper.directSpiritualHurt(target, attacker, amount): what was taken from whose soul. */
    public static final Map<UUID, Float> SOUL = new ConcurrentHashMap<>();

    public static boolean directSpiritualHurt(LivingEntity target, net.minecraft.entity.Entity attacker, float amount) {
        SOUL.merge(target.getUuid(), amount, Float::sum);
        return true;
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
        double[] power = POWER.get(entity.getUuid());
        if (ep == null && power == null) {
            return null;
        }
        return new IExistence() {
            @Override
            public double getEP() {
                return ep != null ? ep : power[0] + power[1];
            }

            @Override
            public double getMagicule() {
                return power == null ? 0 : power[0];
            }

            @Override
            public void setMagicule(double value) {
                power[0] = value;
            }

            @Override
            public double getAura() {
                return power == null ? 0 : power[1];
            }

            @Override
            public void setAura(double value) {
                power[1] = value;
            }

            @Override
            public void markDirty() {
                dirtied++;
            }
        };
    }

    public static Races getRaceFrom(LivingEntity entity) {
        String race = RACE.get(entity.getUuid());
        return () -> race == null ? Optional.empty() : Optional.of(new RaceInstance(Identifier.of("tensura", race)));
    }

    /** As Tensura's EnergyHelper. */
    public static final class Energy {
        public static double getMaxMagicule(LivingEntity entity) {
            double[] p = POWER.get(entity.getUuid());
            return p == null ? 0 : p[2];
        }

        public static double getMaxAura(LivingEntity entity) {
            double[] p = POWER.get(entity.getUuid());
            return p == null ? 0 : p[3];
        }

        public static void setMaxMagicule(LivingEntity entity, double value) {
            POWER.get(entity.getUuid())[2] = value;
        }

        public static void setMaxAura(LivingEntity entity, double value) {
            POWER.get(entity.getUuid())[3] = value;
        }
    }

    /** As Tensura's AreaMagiculeHelper. */
    public static final class Area {
        public static boolean consumeMagicule(LivingEntity entity, double amount) {
            if (land < amount) {
                return false;
            }
            land -= amount;
            return true;
        }
    }

    /** As ManasCore's SkillAPI and the storage it gives. */
    public static final class Skills {
        public static Storage getSkillsFrom(LivingEntity entity) {
            return new Storage(KNOWN.computeIfAbsent(entity.getUuid(), id -> new HashSet<>()));
        }
    }

    public record Storage(Set<Identifier> known) {
        public boolean learnSkill(Identifier id) {
            return known.add(id);
        }

        public Optional<Identifier> getSkill(Identifier id) {
            return known.contains(id) ? Optional.of(id) : Optional.empty();
        }
    }
}
