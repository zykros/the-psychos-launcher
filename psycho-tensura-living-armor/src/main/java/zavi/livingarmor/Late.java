package zavi.livingarmor;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.link.Links;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

/** The parts of the mod that are hung on Tensura after the races: skills, the legion, wearing. */
final class Late {
    private Late() {}

    static void register() {
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (source.getEntity() instanceof ConstructEntity construct && construct.record != null) {
                Legion.felled(construct, entity);
            }
            Links.died(entity);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> Say.register(dispatcher));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            Links.left(handler.player);
            Legion.left(handler.player);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            Links.joined(handler.player);
            Legion.joined(handler.player);
            zavi.livingarmor.net.Net.send(handler.player, new zavi.livingarmor.net.Net.Settings(Config.forPlayers()));
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            Links.stopping(server);
            Legion.stopping(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            Links.stopped();
            Legion.stopped();
            zavi.livingarmor.skill.Ultimates.forget();
            zavi.livingarmor.skill.Domain.forget();
        });
    }

    static void tick(MinecraftServer server) {
        Links.tick(server);
        Legion.tick(server);
    }
}
