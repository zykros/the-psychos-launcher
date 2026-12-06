package zavi.livingarmor;

import dev.architectury.event.EventResult;
import io.github.manasmods.manascore.config.ConfigRegistry;
import io.github.manasmods.manascore.skill.api.EntityEvents;
import io.github.manasmods.tensura.config.ability.AbilityConfig;
import io.github.manasmods.tensura.config.ability.SkillConfig;
import io.github.manasmods.tensura.event.TensuraEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import zavi.livingarmor.race.Races;
import zavi.livingarmor.vessel.Vessel;

/**
 * Everything that is hung on Tensura, once, after Tensura has started
 * (see LateStart).
 */
public final class Hook {
    private static boolean done;
    public static boolean ready;

    private Hook() {}

    public static synchronized void init() {
        if (done) {
            return;
        }
        done = true;
        if (ConfigRegistry.getConfig(SkillConfig.class) == null || ConfigRegistry.getConfig(AbilityConfig.class) == null) {
            // Tensura has not loaded its settings. Touching its classes now would break them all, so add nothing.
            LivingArmor.LOG.error("Tensura's settings are not loaded yet, so Psycho Tensura Living Armor adds nothing. This version of Tensura starts differently from 2.0.1.3.");
            return;
        }
        zavi.livingarmor.skill.ArmorSkills.init();
        Races.init();
        Late.register();
        EntityEvents.LIVING_HURT.register((entity, source, amount) -> {
            Hurt.hurt(entity, source, amount);
            return EventResult.pass();
        });
        TensuraEntityEvents.PRE_ITEM_HURT_EVENT.register((stack, entity, slot, amount) -> {
            Vessel.wear(entity, slot, amount);
            return EventResult.pass();
        });
        ServerTickEvents.END_SERVER_TICK.register(Hook::tick);
        ready = true;
        LivingArmor.LOG.info("Psycho Tensura Living Armor: the Living Armor and its seven stages are registered with Tensura.");
    }

    private static int failures;
    /** How long the mod's own work has taken, and over how many ticks: read by the speed test. */
    public static long spent, ticks;

    private static void tick(net.minecraft.server.MinecraftServer server) {
        if (failures > 20) {
            return;
        }
        long began = System.nanoTime();
        try {
            Vessel.tick(server);
            Late.tick(server);
            zavi.livingarmor.skill.ArmorSkills.tick(server);
            spent += System.nanoTime() - began;
            ticks++;
        } catch (RuntimeException e) {
            if (++failures > 20) {
                LivingArmor.LOG.error("Psycho Tensura Living Armor keeps failing and has switched its own ticking off.", e);
            } else {
                LivingArmor.LOG.error("Psycho Tensura Living Armor: a tick failed.", e);
            }
        }
    }
}
