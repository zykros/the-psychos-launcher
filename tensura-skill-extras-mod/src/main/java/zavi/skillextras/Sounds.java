package zavi.skillextras;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The mod's own sounds: one for each of the Living Armor's arts, one for
 * a combo and one for an empowered blow landing. The recordings are made
 * by tools/make_sounds.py, whose list must match NAMES here (a test checks
 * that every file is there).
 */
public final class Sounds {
    public static final List<String> NAMES = List.of("transfusion", "empower", "bulwark", "aura_burst", "retribution", "purge", "combo", "empower_hit",
            "duel_strike", "duel_drain", "duel_guard", "duel_fail", "duel_music", "duel_victory");
    private static final Map<String, SoundEvent> ALL = new LinkedHashMap<>();
    /** The sound of each art, by the art's name. */
    public static final Map<String, SoundEvent> ART = new LinkedHashMap<>();
    /** The sounds of a possession battle, by name. */
    public static final Map<String, SoundEvent> DUEL = new LinkedHashMap<>();
    public static SoundEvent COMBO, EMPOWER_HIT;
    /** A possession battle's theme, which loops, and the few notes of a win. Played by the fighter's own game. */
    public static SoundEvent DUEL_MUSIC, DUEL_VICTORY;

    private Sounds() {}

    static void register() {
        for (String name : NAMES) {
            ResourceLocation id = SkillExtras.id("armor." + name);
            ALL.put(name, Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id)));
        }
        COMBO = ALL.get("combo");
        EMPOWER_HIT = ALL.get("empower_hit");
        DUEL_MUSIC = ALL.get("duel_music");
        DUEL_VICTORY = ALL.get("duel_victory");
        for (String duel : NAMES.subList(8, 12)) {
            DUEL.put(duel, ALL.get(duel));
        }
        for (String art : NAMES.subList(0, 6)) {
            ART.put(art, ALL.get(art));
        }
    }

    static void play(LivingEntity at, SoundEvent sound) {
        if (sound != null) {
            at.level().playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, 1.2f, 1f);
        }
    }
}
