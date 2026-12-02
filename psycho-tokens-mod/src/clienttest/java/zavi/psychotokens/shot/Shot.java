package zavi.psychotokens.shot;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import zavi.psychotokens.Tokens;

/**
 * Not part of the mod that is shipped. Run with "gradle runClientShot"
 * (under xvfb-run where there is no screen): it opens the world "shot",
 * drops a token on a stone floor and saves pictures of the beam, near and
 * far, by day and by night, into build/clientshot/screenshots.
 */
public class Shot implements ClientModInitializer {
    private int ticks, inWorld;
    private BlockPos floor;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(MinecraftClient client) {
        ticks++;
        client.options.pauseOnLostFocus = false;
        client.options.hudHidden = true;
        if (client.world == null || client.player == null || client.getServer() == null) {
            if (ticks % 200 == 0) {
                picture(client, "waiting-" + ticks);
            }
            if (ticks > 20 * 240) {
                client.scheduleStop();
            }
            return;
        }
        if (client.currentScreen != null) {
            client.setScreen(null);
        }
        inWorld++;
        MinecraftServer server = client.getServer();
        if ("timer".equals(System.getenv("SHOT"))) {
            timer(client, server);
            return;
        }
        if ("invasion".equals(System.getenv("SHOT"))) {
            invasion(client, server);
            return;
        }
        if ("note".equals(System.getenv("SHOT"))) {
            deathNote(client, server);
            return;
        }
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 60 -> server.execute(() -> stand(server, 4, 12f));
            case 120 -> picture(client, "day-near");
            case 125 -> server.execute(() -> stand(server, 22, -18f));
            case 185 -> picture(client, "day-far");
            case 190 -> server.execute(() -> server.getOverworld().setTimeOfDay(18000));
            case 250 -> picture(client, "night-far");
            case 255 -> server.execute(() -> stand(server, 4, 12f));
            case 315 -> picture(client, "night-near");
            case 320 -> server.execute(() -> stand(server, 1.6, 40f));
            case 380 -> picture(client, "night-close");
            case 390 -> server.execute(() -> openPortal(server));
            case 395 -> server.execute(() -> standAt(server, 10, 8, -6f));
            case 460 -> picture(client, "portal-night");
            case 465 -> server.execute(() -> server.getOverworld().setTimeOfDay(6000));
            case 520 -> picture(client, "portal-day");
            case 525 -> server.execute(() -> standAt(server, 10, 3.5, -22f));
            case 580 -> picture(client, "portal-close");
            case 590 -> client.scheduleStop();
            default -> {}
        }
    }

    /**
     * SHOT=timer: nothing is started by hand. With invasionEveryMinutes set very low in
     * build/clientshot/config/psychotokens.json, the player just stands there, and a picture is
     * taken every two seconds to catch the invasion that should come by itself.
     */
    private void timer(MinecraftClient client, MinecraftServer server) {
        if (inWorld == 20) {
            server.execute(() -> setUp(server));
        } else if (inWorld == 50) {
            server.execute(() -> server.getPlayerManager().getPlayerList().get(0).teleport(
                    server.getOverworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 12.5, 180f, 8f));
        } else if (inWorld == 60) {
            client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
        } else if (inWorld >= 80 && inWorld <= 880 && inWorld % 40 == 0) {
            boolean visiting = zavi.psychotokens.Invasions.isVisiting(server.getPlayerManager().getPlayerList().get(0));
            System.out.println("[timer] tick " + inWorld + " visiting=" + visiting);
            picture(client, String.format("timer-%03d%s", inWorld, visiting ? "-visit" : ""));
        } else if (inWorld == 900) {
            client.scheduleStop();
        }
    }

    /** SHOT=invasion: the Psychos come to visit. Pictures from behind the player as they come, wander, go home and leave tokens. */
    private void invasion(MinecraftClient client, MinecraftServer server) {
        final int came = 80;
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 50 -> server.execute(() -> {
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                player.teleport(server.getOverworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 12.5, 180f, 8f);
            });
            case 70 -> client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
            case came -> server.execute(() -> zavi.psychotokens.Invasions.start(server.getPlayerManager().getPlayerList().get(0), 160, 10, 4));
            case came + 12 -> picture(client, "visit-1-the-head");
            case came + 40 -> picture(client, "visit-2-hopping-out");
            case came + 100 -> picture(client, "visit-3-wandering");
            case came + 150 -> picture(client, "visit-4-wandering");
            case came + 195 -> picture(client, "visit-5-going-home");
            case came + 290 -> picture(client, "visit-6-tokens-left");
            case came + 300 -> client.scheduleStop();
            default -> {}
        }
    }

    /**
     * SHOT=note: the Psycho Death Note. The player is handed one, the game
     * writes a name in it the way closing the book does, and pictures are
     * taken as the Psychos come: from behind the player, and through their eyes.
     */
    private void deathNote(MinecraftClient client, MinecraftServer server) {
        final int wrote = 80;
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 50 -> server.execute(() -> {
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                player.teleport(server.getOverworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 8.5, 180f, -12f);
                player.getInventory().clear();
                player.getInventory().setStack(0, zavi.psychotokens.DeathNote.create(1));
                player.getInventory().selectedSlot = 0;
            });
            case 70 -> client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
            case wrote -> client.getNetworkHandler().sendPacket(new net.minecraft.network.packet.c2s.play.BookUpdateC2SPacket(
                    0, java.util.List.of("L"), java.util.Optional.empty()));
            case wrote + 30 -> picture(client, "note-1-they-come");
            case wrote + 66 -> picture(client, "note-2-surrounded");
            case wrote + 68 -> client.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);
            case wrote + 74 -> picture(client, "note-3-through-their-eyes");
            case wrote + 92 -> picture(client, "note-4-the-big-one");
            case wrote + 94 -> client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
            case wrote + 106 -> picture(client, "note-5-mouth-open");
            case wrote + 119 -> picture(client, "note-6-eaten");
            case wrote + 135 -> picture(client, "note-7-after");
            case wrote + 170 -> client.scheduleStop();
            default -> {}
        }
    }

    private void setUp(MinecraftServer server) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
        ServerWorld world = server.getOverworld();
        world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
        world.getGameRules().get(GameRules.DO_WEATHER_CYCLE).set(false, server);
        world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
        world.setWeather(100000, 0, false, false);
        world.setTimeOfDay(6000);
        player.changeGameMode(GameMode.CREATIVE);
        floor = new BlockPos(player.getBlockX(), 120, player.getBlockZ());
        for (int x = -30; x <= 30; x++) {
            for (int z = -30; z <= 30; z++) {
                world.setBlockState(floor.add(x, 0, z), ((x + z) & 1) == 0 ? Blocks.STONE.getDefaultState() : Blocks.DEEPSLATE.getDefaultState());
            }
        }
        drop(world, Tokens.create(1), 0);
        drop(world, new ItemStack(Items.DIAMOND), 2); // an ordinary item beside it, to compare
    }

    private void drop(ServerWorld world, ItemStack stack, double aside) {
        ItemEntity item = new ItemEntity(world, floor.getX() + 0.5 + aside, floor.getY() + 1, floor.getZ() + 0.5, stack, 0, 0, 0);
        item.setPickupDelayInfinite();
        item.setNeverDespawn();
        world.spawnEntity(item);
    }

    /** Opens a Psycho Portal ten blocks east of the token, to a home across the floor. */
    private void openPortal(MinecraftServer server) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
        player.setSpawnPoint(server.getOverworld().getRegistryKey(), floor.add(-25, 1, -25), 0f, true, false);
        player.teleport(server.getOverworld(), floor.getX() + 10.5, floor.getY() + 1, floor.getZ() + 0.5, 180f, 0f);
        player.getInventory().offerOrDrop(zavi.psychotokens.Warp.create(zavi.psychotokens.Warp.Kind.PORTAL, 1));
        zavi.psychotokens.Portals.open(player);
    }

    private void standAt(MinecraftServer server, double east, double back, float pitch) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
        player.teleport(server.getOverworld(), floor.getX() + 0.5 + east, floor.getY() + 1, floor.getZ() + 0.5 + back, 180f, pitch);
    }

    /** Stands the player some blocks south of the token, looking at it. */
    private void stand(MinecraftServer server, double back, float pitch) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
        player.teleport(server.getOverworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5 + back, 180f, pitch);
    }

    private void picture(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(), message -> {});
    }
}
