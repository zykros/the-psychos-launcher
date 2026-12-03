package zavi.psychonether;

import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The demons' voices and the sounds of their skills. The voices are in
 * Japanese: a line when a demon first sees a player, and the name of each
 * skill called out as it is used. The files are made by
 * tools/make_sounds.py, whose table this must match (a test checks that
 * every sound named here has its file).
 */
public final class Sounds {
    /** Which moments each rank has a line for. */
    public static final Map<Rank, List<String>> VOICE = Map.ofEntries(
            Map.entry(Rank.VIOLET, List.of("arrive", "shadow", "summon", "hellfire", "siphon", "void")),
            Map.entry(Rank.VERDANT, List.of("arrive", "flame", "summon", "miasma", "siphon")),
            Map.entry(Rank.AZURE, List.of("arrive", "lightning", "shadow", "summon", "frost", "wheel")),
            Map.entry(Rank.AMBER, List.of("arrive", "flame", "slam", "cannon", "meteor", "rush")),
            Map.entry(Rank.PEARL, List.of("arrive", "flame", "lightning", "hellfire", "wheel", "frost")),
            Map.entry(Rank.ONYX, List.of("arrive", "flame", "shadow", "cannon", "void", "meteor")),
            Map.entry(Rank.CRIMSON, List.of("arrive", "flame", "lightning", "shadow", "slam", "cannon", "rush", "meteor")),
            Map.entry(Rank.IMP, List.of("arrive", "flame")),
            Map.entry(Rank.SHADE, List.of("arrive", "shadow")),
            Map.entry(Rank.LESSER, List.of("arrive", "flame")),
            Map.entry(Rank.GREATER, List.of("arrive", "flame", "lightning", "shadow")),
            Map.entry(Rank.KNIGHT, List.of("arrive", "slam")),
            Map.entry(Rank.ARCH, List.of("arrive", "flame", "lightning", "shadow", "summon")),
            Map.entry(Rank.PRIMORDIAL, List.of("arrive", "flame", "lightning", "shadow", "slam", "summon", "cannon", "hellfire", "phase2", "phase3", "death")));
    public static final List<String> EFFECTS = List.of("flame_cast", "flame_hit", "lightning", "cannon_charge", "cannon_fire", "hellfire", "slam", "summon", "dragon_roar", "quest_take", "quest_done",
            "siphon", "miasma", "frost", "meteor", "wheel", "void", "rush",
            "calamity_roar", "calamity_breath", "calamity_gale", "calamity_charge", "calamity_beam",
            "hellfang_howl", "hellfang_growl", "reaver_call", "reaver_screech", "reaver_spit",
            "tyrant_roar", "tyrant_flame", "tyrant_nova", "ooze_gurgle", "ooze_spit", "ooze_slam", "jester_whisper", "jester_grasp", "jester_orb");
    /** The people of the capital: who says what. */
    public static final Map<String, List<String>> PEOPLE = Map.of("citizen_smith", List.of("greet"), "citizen_merchant", List.of("greet"),
            "citizen_alchemist", List.of("greet"), "guard", List.of("alert", "greet"),
            "inferno_tyrant", List.of("arrive", "pillar", "nova", "rage", "death"),
            "moon_jester", List.of("arrive", "laugh", "taunt", "grasp", "storm", "death"),
            "world_voice", Achievements.ALL);   // (the voice that announces the demonite achievements)
    /** The air of each of the three biomes (named in the biomes' own files). */
    public static final List<String> AMBIENCE = List.of("abyssal_wastes", "aura_hollows", "fallen_boneyard");
    /** The Abyss Dragon speaks too. */
    public static final List<String> DRAGON = List.of("arrive", "breath");

    private static final Map<String, SoundEvent> ALL = new HashMap<>();

    private Sounds() {}

    public static void register() {
        VOICE.forEach((rank, moments) -> moments.forEach(moment -> add("voice." + rank.id + "." + moment)));
        EFFECTS.forEach(effect -> add("sfx." + effect));
        DRAGON.forEach(moment -> add("voice.abyss_dragon." + moment));
        PEOPLE.forEach((who, moments) -> moments.forEach(moment -> add("voice." + who + "." + moment)));
        AMBIENCE.forEach(biome -> add("ambient." + biome));
    }

    private static void add(String name) {
        Identifier id = PsychoNether.id(name);
        ALL.put(name, Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id)));
    }

    /** A rank's line for a moment, or null if it has nothing to say then. */
    public static SoundEvent voice(Rank rank, String moment) {
        return ALL.get("voice." + rank.id + "." + moment);
    }

    /** A line of one of the capital's people ("citizen_smith", "guard"...), or null. */
    public static SoundEvent person(String who, String moment) {
        return ALL.get("voice." + who + "." + moment);
    }

    public static SoundEvent dragon(String moment) {
        return ALL.get("voice.abyss_dragon." + moment);
    }

    public static SoundEvent effect(String name) {
        return ALL.get("sfx." + name);
    }
}
