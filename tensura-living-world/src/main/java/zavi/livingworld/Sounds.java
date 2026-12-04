package zavi.livingworld;

import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The people's voices (a few words of Japanese when greeted, a shout when
 * a guard turns on an enemy) and the sounds of the world. The files are
 * made by tools/make_sounds.py, whose table this must match (a test
 * checks that every sound named here has its file).
 */
public final class Sounds {
    /** Who says what: a voice (see FolkEntity.Look) and its moments. */
    public static final Map<String, List<String>> VOICES = voices(Map.ofEntries(
            Map.entry("merchant", List.of("greet", "flee")), Map.entry("farmer", List.of("greet")), Map.entry("innkeeper", List.of("greet")),
            Map.entry("guard", List.of("greet", "alert", "war")), Map.entry("swordsman", List.of("greet", "alert")), Map.entry("mage", List.of("greet", "alert")),
            Map.entry("clerk", List.of("greet")), Map.entry("guildmaster", List.of("greet", "alert")), Map.entry("goblin", List.of("greet", "flee")),
            Map.entry("hobgoblin", List.of("greet", "alert", "war")), Map.entry("oni_warrior", List.of("greet", "alert")), Map.entry("oni_maiden", List.of("greet")),
            Map.entry("oni_general", List.of("greet", "alert")), Map.entry("orc_worker", List.of("greet")), Map.entry("lizardfolk", List.of("greet", "alert")),
            Map.entry("dwarf_smith", List.of("greet", "flee")), Map.entry("dwarf_guard", List.of("greet", "alert", "war")), Map.entry("dwarf_king", List.of("greet", "alert")),
            Map.entry("vale_knight", List.of("greet", "alert", "war")), Map.entry("vale_noble", List.of("greet", "flee")), Map.entry("vale_king", List.of("greet", "alert")),
            Map.entry("paladin", List.of("greet", "alert", "war")), Map.entry("priestess", List.of("greet", "flee")), Map.entry("pontiff", List.of("greet", "alert")),
            Map.entry("elf_warden", List.of("greet", "alert", "war")), Map.entry("elf_mage", List.of("greet", "alert")), Map.entry("elf_lady", List.of("greet", "flee")),
            Map.entry("elf_emperor", List.of("greet", "alert")), Map.entry("beast_warrior", List.of("greet", "alert", "war")), Map.entry("beast_hunter", List.of("greet", "alert")),
            Map.entry("beast_trader", List.of("greet", "flee")), Map.entry("beast_king", List.of("greet", "alert")),
            Map.entry("orc_chief", List.of("charge", "frenzy", "death")),
            // The legends (1.4.0).
            Map.entry("sword_saint", List.of("greet", "alert", "boon", "win")), Map.entry("hero", List.of("greet", "alert", "boon")), Map.entry("sage", List.of("greet", "alert", "boon")),
            Map.entry("master_smith", List.of("greet", "alert", "boon")), Map.entry("sovereign", List.of("greet", "alert", "boon", "win")), Map.entry("orc_lord", List.of("alert", "death"))));

    /** The villains of the Labyrinth (1.7.0) each say the same seven things, in their own words. */
    private static Map<String, List<String>> voices(Map<String, List<String>> people) {
        Map<String, List<String>> all = new HashMap<>(people);
        for (VillainEntity.Who w : VillainEntity.Who.values()) {
            all.put(w.voice(), VillainEntity.MOMENTS);
        }
        for (WildEntity.Kind k : WildEntity.Kind.values()) {   // the wild creatures of 1.8.0 that have words
            if (k.voice) {
                all.put("wild_" + k.id, List.of("alert", "skill", "death"));
            }
        }
        return Map.copyOf(all);
    }

    public static final List<String> EFFECTS = effects(List.of("quest_take", "quest_done", "rank_up", "war_drum", "orc_grunt", "shield_up", "shield_block", "shield_break",
            "hex_chant", "hex_strike", "hex_mend", "spell_chant", "spell_strike", "chief_windup", "chief_cleave", "chief_charge", "chief_dazed", "chief_roar",
            "war_horn", "siege_cheer", "siege_fall", "saint_flash", "saint_parry", "hero_radiance", "sovereign_orb", "sovereign_blink", "legend_boon",
            "labyrinth_descend", "labyrinth_return", "labyrinth_cleared",
            // The villains' great skills (1.7.0), one each.
            "ult_mirror", "ult_warlord", "ult_tyrant", "ult_falcon", "ult_puppeteer", "ult_chimera", "ult_count", "ult_marshal", "ult_emperor", "ult_admiral", "ult_progenitor", "ult_prophet"));

    /** Every wild creature of 1.8.0 has four sounds of its own. */
    private static List<String> effects(List<String> named) {
        List<String> all = new java.util.ArrayList<>(named);
        for (WildEntity.Kind k : WildEntity.Kind.values()) {
            for (String moment : List.of("idle", "hurt", "death", "skill")) {
                all.add("wild_" + k.id + "_" + moment);
            }
        }
        return List.copyOf(all);
    }

    private static final Map<String, SoundEvent> ALL = new HashMap<>();

    private Sounds() {}

    public static void register() {
        VOICES.forEach((who, moments) -> moments.forEach(moment -> add("voice." + who + "." + moment)));
        EFFECTS.forEach(effect -> add("sfx." + effect));
    }

    private static void add(String name) {
        Identifier id = LivingWorld.id(name);
        ALL.put(name, Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id)));
    }

    public static SoundEvent voice(String who, String moment) {
        return ALL.get("voice." + who + "." + moment);
    }

    public static SoundEvent effect(String name) {
        return ALL.get("sfx." + name);
    }
}
