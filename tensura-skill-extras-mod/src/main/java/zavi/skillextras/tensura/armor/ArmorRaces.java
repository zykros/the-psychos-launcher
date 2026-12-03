package zavi.skillextras.tensura.armor;

import dev.architectury.registry.registries.RegistrySupplier;
import io.github.manasmods.manascore.config.ConfigRegistry;
import io.github.manasmods.manascore.race.api.ManasRace;
import io.github.manasmods.manascore.race.impl.RaceRegistry;
import io.github.manasmods.tensura.config.ReincarnationConfig;
import zavi.skillextras.Config;
import zavi.skillextras.SkillExtras;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registers the Living Armor and its evolutions with Tensura, and puts the
 * Living Armor on Tensura's race selection screen.
 *
 * That screen shows the races named in Tensura's own settings
 * (tensura/reincarnation_config, the lists under Races). The first time
 * this runs, living_armor is added to each of those lists and the file is
 * saved; after that it is left alone, so a host who takes it out of a list
 * by hand is not overruled.
 */
public final class ArmorRaces {
    public static final String BASE = "living_armor";
    /** The six races by form name, in the order they are registered. */
    public static final Map<String, RegistrySupplier<ManasRace>> BY_FORM = new LinkedHashMap<>();

    private ArmorRaces() {}

    public static void init() {
        for (String form : Config.get().armorForms().keySet()) {
            BY_FORM.put(form, RaceRegistry.RACES.register(SkillExtras.id(form), () -> new ArmorRace(form)));
        }
        try {
            addToSelection();
        } catch (RuntimeException e) {
            SkillExtras.LOG.error("Could not add the Living Armor to Tensura's race selection lists. It can still be given with: /tensura edit race <player> set {} true",
                    SkillExtras.id(BASE), e);
        }
    }

    public static ManasRace base() {
        return BY_FORM.get(BASE).get();
    }

    private static void addToSelection() {
        if (Config.get().armorAddedToRaceList) {
            return;
        }
        ReincarnationConfig tensura = ConfigRegistry.getConfig(ReincarnationConfig.class);
        if (tensura == null) {
            return;
        }
        String id = SkillExtras.id(BASE).toString();
        ReincarnationConfig.Races lists = tensura.Races;
        lists.startingRaces = with(lists.startingRaces, id);
        lists.randomRaces = with(lists.randomRaces, id);
        lists.reincarnationRaces = with(lists.reincarnationRaces, id);
        lists.reincarnationRandomRaces = with(lists.reincarnationRandomRaces, id);
        lists.reincarnationRacesMastered = with(lists.reincarnationRacesMastered, id);
        lists.reincarnationRandomRacesMastered = with(lists.reincarnationRandomRacesMastered, id);
        tensura.save();
        Config.get().armorAddedToRaceList = true;
        Config.save();
        SkillExtras.LOG.info("Tensura Skill Extras: the Living Armor is now on Tensura's race selection screen.");
    }

    private static List<String> with(List<String> list, String id) {
        List<String> longer = new ArrayList<>(list);
        if (!longer.contains(id)) {
            longer.add(id);
        }
        return longer;
    }
}
