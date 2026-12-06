package zavi.livingarmor;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The mod's own sounds. The recordings are made by tools/make_sounds.py,
 * whose list must match NAMES here (a test checks that every file is
 * there and is named in sounds.json).
 */
public final class Sounds {
    public static final List<String> NAMES = List.of("raise", "dissolve", "possess", "release", "barrier", "guard", "command", "recall", "rite", "forge",
            "imbue", "perception", "absolute_guard", "sanctuary", "intervention", "domain", "domain_fall", "ascend", "evolve");
    private static final Map<String, SoundEvent> ALL = new LinkedHashMap<>();

    private Sounds() {}

    static void register() {
        for (String name : NAMES) {
            ResourceLocation id = LivingArmor.id(name);
            ALL.put(name, Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id)));
        }
    }

    public static SoundEvent of(String name) {
        SoundEvent sound = ALL.get(name);
        if (sound == null) {
            throw new IllegalArgumentException("no sound named " + name);
        }
        return sound;
    }

    /** Plays one where something is, for everyone near. */
    public static void at(Entity where, String name, float volume, float pitch) {
        if (!where.level().isClientSide) {
            where.level().playSound(null, where.getX(), where.getY(), where.getZ(), of(name), SoundSource.PLAYERS, volume, pitch);
        }
    }

    public static void at(Level level, Vec3 where, String name, float volume, float pitch) {
        if (!level.isClientSide) {
            level.playSound(null, where.x, where.y, where.z, of(name), SoundSource.PLAYERS, volume, pitch);
        }
    }
}
