package zavi.livingarmor.race;

import dev.architectury.event.EventResult;
import dev.architectury.registry.registries.RegistrySupplier;
import io.github.manasmods.manascore.config.ConfigRegistry;
import io.github.manasmods.manascore.race.api.ManasRace;
import io.github.manasmods.manascore.race.impl.RaceRegistry;
import io.github.manasmods.manascore.skill.api.ManasSkill;
import io.github.manasmods.tensura.config.ReincarnationConfig;
import io.github.manasmods.tensura.event.TensuraEntityEvents;
import io.github.manasmods.tensura.storage.ep.IExistence;
import net.minecraft.world.entity.LivingEntity;
import zavi.livingarmor.Config;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Registers the seven races with Tensura and puts the first on Tensura's
 * race selection screen (the lists in tensura/reincarnation_config; done
 * once, so a host who takes it out of a list by hand is not overruled).
 */
public final class Races {
    private static final Map<Stage, RegistrySupplier<ManasRace>> BY_STAGE = new EnumMap<>(Stage.class);
    /** Who is awakening right now, and whether as a hero: heard from Tensura just before it asks the race what to become. */
    private static final Map<UUID, Boolean> AWAKENING = new ConcurrentHashMap<>();
    /** The race abilities each stage is born with; filled in by the skills when they register. */
    private static Function<Stage, List<ManasSkill>> skills = stage -> List.of();

    private Races() {}

    public static void init() {
        for (Stage stage : Stage.ALL) {
            BY_STAGE.put(stage, RaceRegistry.RACES.register(LivingArmor.id(stage.id), () -> new ArmorRace(stage)));
        }
        TensuraEntityEvents.AWAKENING_EVENT.register((entity, hero) -> {
            AWAKENING.put(entity.getUUID(), hero.get());
            return EventResult.pass();
        });
        try {
            addToSelection();
        } catch (RuntimeException e) {
            LivingArmor.LOG.error("Could not add the Living Armor to Tensura's race selection lists. It can still be given with: /tensura edit race <player> set {} true",
                    LivingArmor.id(Stage.LIVING.id), e);
        }
    }

    public static ManasRace of(Stage stage) {
        return BY_STAGE.get(stage).get();
    }

    public static void skills(Function<Stage, List<ManasSkill>> forStage) {
        skills = forStage;
    }

    static List<ManasSkill> skills(Stage stage) {
        return skills.apply(stage);
    }

    /**
     * Whether this creature's awakening is a hero's. During an awakening Tensura has just said so; at any
     * other time (the evolution screen asking what would come) it is told from what the creature carries:
     * a True Hero, or a hero's egg without a demon lord's seed.
     */
    static boolean awakeningAsHero(LivingEntity entity) {
        Boolean said = AWAKENING.get(entity.getUUID());
        IExistence existence = T.existence(entity);
        if (existence.isTrueHero()) {
            return true;
        }
        if (existence.isTrueDemonLord()) {
            return false;
        }
        if (said != null) {
            return said;
        }
        return existence.isHeroEgg() && !existence.isDemonLordSeed();
    }

    private static void addToSelection() {
        if (Config.get().addedToRaceList) {
            return;
        }
        ReincarnationConfig tensura = ConfigRegistry.getConfig(ReincarnationConfig.class);
        if (tensura == null) {
            return;
        }
        String id = LivingArmor.id(Stage.LIVING.id).toString();
        ReincarnationConfig.Races lists = tensura.Races;
        lists.startingRaces = with(lists.startingRaces, id);
        lists.randomRaces = with(lists.randomRaces, id);
        lists.reincarnationRaces = with(lists.reincarnationRaces, id);
        lists.reincarnationRandomRaces = with(lists.reincarnationRandomRaces, id);
        lists.reincarnationRacesMastered = with(lists.reincarnationRacesMastered, id);
        lists.reincarnationRandomRacesMastered = with(lists.reincarnationRandomRacesMastered, id);
        tensura.save();
        Config.get().addedToRaceList = true;
        Config.save();
        LivingArmor.LOG.info("Psycho Tensura Living Armor: the Living Armor is now on Tensura's race selection screen.");
    }

    private static List<String> with(List<String> list, String id) {
        List<String> longer = new ArrayList<>(list);
        if (!longer.contains(id)) {
            longer.add(id);
        }
        return longer;
    }
}
