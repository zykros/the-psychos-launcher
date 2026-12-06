package zavi.livingarmor;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;

/** The parts of the mod that are hung on Tensura after the races: skills, the legion, wearing. */
final class Late {
    private Late() {}

    static void register() {
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (source.getEntity() instanceof ConstructEntity construct && construct.record != null) {
                Legion.felled(construct, entity);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Legion.left(handler.player));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            Legion.joined(handler.player);
            zavi.livingarmor.net.Net.send(handler.player, new zavi.livingarmor.net.Net.Settings(Config.forPlayers()));
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(Legion::stopping);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> Legion.stopped());
    }

    static void tick(MinecraftServer server) {
        Legion.tick(server);
    }
}
