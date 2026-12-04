package zavi.skillextras.tensura;

import dev.architectury.registry.registries.RegistrySupplier;
import io.github.manasmods.manascore.config.ConfigRegistry;
import io.github.manasmods.manascore.skill.api.ManasSkill;
import io.github.manasmods.manascore.skill.impl.SkillRegistry;
import io.github.manasmods.tensura.config.ability.AbilityConfig;
import io.github.manasmods.tensura.config.ability.SkillConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import zavi.skillextras.SkillExtras;

import java.util.List;

/**
 * Everything that touches Tensura: Reincarnated. Only loaded when Tensura
 * is installed. Written against Tensura 2.0.1.3 and ManasCore 4.0.0.2 (what
 * Slimes Adventure 1.13.4 has), the way Tensura's own add-ons register
 * skills: into ManasCore's skill registry under this mod's own name.
 */
public final class TensuraHook {
    public static RegistrySupplier<EnergyRegenerationSkill> ENERGY_REGENERATION;
    public static RegistrySupplier<AuraPressureSkill> AURA_PRESSURE;

    private TensuraHook() {}

    public static void init() {
        if (ConfigRegistry.getConfig(SkillConfig.class) == null || ConfigRegistry.getConfig(AbilityConfig.class) == null) {
            // Tensura has not loaded its settings. Touching its skill classes now would break them all, so add nothing.
            SkillExtras.LOG.error("Tensura's settings are not loaded yet, so Tensura Skill Extras adds no skills. This version of Tensura starts differently from 2.0.1.3.");
            return;
        }
        ENERGY_REGENERATION = SkillRegistry.SKILLS.register(SkillExtras.id("energy_regeneration"), EnergyRegenerationSkill::new);
        AURA_PRESSURE = SkillRegistry.SKILLS.register(SkillExtras.id("aura_pressure"), AuraPressureSkill::new);
        ServerTickEvents.END_SERVER_TICK.register(SlimeOnly::tick);
        ServerTickEvents.END_SERVER_TICK.register(TensuraHook::regenerate);
        zavi.skillextras.tensura.armor.ArmorRaces.init();
        zavi.skillextras.tensura.armor.ArmorSkills.init();
        ServerTickEvents.END_SERVER_TICK.register(zavi.skillextras.tensura.armor.ArmorSkills::tick);
        ServerTickEvents.END_SERVER_TICK.register(zavi.skillextras.tensura.armor.ArmorEnergy::tick);
        Possession.init();
        SkillExtras.LOG.info("Tensura Skill Extras: Energy Regeneration and Aura Pressure are registered, for slimes only, and the Living Armor race with its five evolutions.");
    }

    private static boolean broken;

    /** Once a second, Energy Regeneration gives every player who has it on their share back. */
    private static void regenerate(MinecraftServer server) {
        if (broken || server.getTickCount() % 20 != 0) {
            return;
        }
        try {
            Possession.second();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                EnergyRegenerationSkill.second(player);
            }
        } catch (Throwable e) {
            broken = true;
            SkillExtras.LOG.error("Energy Regeneration does not work with this version of Tensura and is switched off.", e);
        }
    }

    /** The skills of this mod, all of them for slimes only. */
    static List<ManasSkill> skills() {
        if (ENERGY_REGENERATION == null) {
            return List.of();
        }
        return List.of(ENERGY_REGENERATION.get(), AURA_PRESSURE.get());
    }
}
