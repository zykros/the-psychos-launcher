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
        if (client.currentScreen != null && !(client.currentScreen instanceof zavi.psychotokens.client.GachaScreen)) {
            client.setScreen(null);
        }
        inWorld++;
        MinecraftServer server = client.getServer();
        if ("gacha".equals(System.getenv("SHOT"))) {
            gacha(client, server);
            return;
        }
        if ("grave".equals(System.getenv("SHOT"))) {
            grave(client, server);
            return;
        }
        if ("pets".equals(System.getenv("SHOT"))) {
            pets(client, server);
            return;
        }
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
     * SHOT=gacha: the pet screen. The player is given tokens, opens the screen, pulls ten (through
     * the server, as a click would), and the reveal is photographed as it plays; then a Legendary
     * and the Mythic card are shown, and the collection.
     */
    private void gacha(MinecraftClient client, MinecraftServer server) {
        var screen = client.currentScreen instanceof zavi.psychotokens.client.GachaScreen g ? g : null;
        switch (inWorld) {
            case 20 -> server.execute(() -> {
                setUp(server);
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                player.getInventory().clear();
                zavi.psychotokens.Tokens.give(player, 120);
                player.getInventory().offerOrDrop(zavi.psychotokens.pets.PetGacha.capsule(3));
            });
            case 50 -> zavi.psychotokens.client.PetClient.ask(zavi.psychotokens.pets.PetNet.OPEN, "");
            case 100 -> picture(client, "gacha-1-main");
            case 104 -> zavi.psychotokens.client.PetClient.ask(zavi.psychotokens.pets.PetNet.PULL_TEN, "");
            case 124 -> picture(client, "gacha-2-shaking");
            case 150 -> picture(client, "gacha-3-card");
            case 185 -> picture(client, "gacha-4-card");
            case 190 -> screen.keyPressed(32, 0, 0);
            case 210 -> picture(client, "gacha-5-ten-together");
            case 214 -> screen.mouseClicked(2, 2, 0);
            case 220 -> screen.reveal(java.util.List.of(new zavi.psychotokens.client.PetClient.Pulled(zavi.psychotokens.pets.Pets.byId("solmane"), true, 0)));
            case 272 -> picture(client, "gacha-6-legendary");
            case 276 -> screen.mouseClicked(2, 2, 0);
            case 280 -> screen.reveal(java.util.List.of(new zavi.psychotokens.client.PetClient.Pulled(zavi.psychotokens.pets.Pets.byId("petanko"), true, 0)));
            case 332 -> picture(client, "gacha-7-mythic");
            case 336 -> screen.mouseClicked(2, 2, 0);
            case 340 -> screen.showCollection(true);
            case 370 -> picture(client, "gacha-8-collection");
            case 380 -> client.scheduleStop();
            default -> {}
        }
    }

    private static final String[] PARADE = {"petanko", "solmane", "dumplo", "breezle", "berribop", "waffin", "lunamoth", "puddlepip"};

    /**
     * SHOT=grave: the pet grave. The player has a pet out and things in the pet storage, is
     * killed for real, comes back, walks to the waiting pet and clicks it. A "[shot]" line in the
     * log says what the server thinks at each step.
     */
    private void grave(MinecraftClient client, MinecraftServer server) {
        java.util.function.Consumer<String> say = step -> server.execute(() -> {
            ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
            var bag = zavi.psychotokens.pets.PetBag.of(player);
            var shown = zavi.psychotokens.pets.PetGraves.shownFor(player);
            System.out.println("[shot] " + step + ": waiting " + bag.waiting() + (bag.waiting() ? " " + zavi.psychotokens.pets.PetGraves.where(bag) + " settled " + bag.waitSettled : "")
                    + ", pet out " + (zavi.psychotokens.pets.PetCompanions.petOf(player) != null) + ", grave shown " + (shown != null) + ", storage slot 0 " + bag.storage.get(0)
                    + ", window " + player.currentScreenHandler.getClass().getSimpleName() + ", player at " + player.getBlockPos() + " alive " + player.isAlive());
        });
        switch (inWorld) {
            case 20 -> server.execute(() -> {
                setUp(server);
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                var bag = zavi.psychotokens.pets.PetBag.of(player);
                zavi.psychotokens.pets.PetGraves.recall(player);
                bag.owned.put("petanko", 1);
                bag.active = "petanko";
                bag.storage.set(0, new ItemStack(Items.DIAMOND, 12));
                player.setSpawnPoint(server.getOverworld().getRegistryKey(), floor.add(-20, 1, -20), 0f, true, false);
                player.teleport(server.getOverworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 8.5, 180f, 20f);
                zavi.psychotokens.pets.PetCompanions.refresh(player);
            });
            case 40 -> client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
            case 80 -> {
                picture(client, "grave-1-before");
                say.accept("before");
            }
            case 85 -> server.execute(() -> server.getPlayerManager().getPlayerList().get(0).kill());
            case 100 -> {
                say.accept("dead");
                client.player.requestRespawn();
            }
            case 130 -> {
                say.accept("respawned, far away");
                server.execute(() -> zavi.psychotokens.pets.PetStorageHandler.open(server.getPlayerManager().getPlayerList().get(0), 0)); // must stay shut
                say.accept("tried the storage");
            }
            case 150 -> server.execute(() -> { // walks back to where they died
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                var bag = zavi.psychotokens.pets.PetBag.of(player);
                player.teleport(server.getOverworld(), bag.waitX, floor.getY() + 1, bag.waitZ + 3.2, 180f, 22f);
            });
            case 160 -> client.options.setPerspective(net.minecraft.client.option.Perspective.FIRST_PERSON);
            case 210 -> {
                picture(client, "grave-2-waiting");
                say.accept("back at the grave");
            }
            case 215 -> server.execute(() -> {
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                var bag = zavi.psychotokens.pets.PetBag.of(player);
                player.teleport(server.getOverworld(), bag.waitX, floor.getY() + 1, bag.waitZ + 1.6, 180f, 38f);
            });
            case 250 -> picture(client, "grave-3-close");
            case 255 -> { // the real click: what the game sends when the crosshair is on the pet
                if (client.crosshairTarget instanceof net.minecraft.util.hit.EntityHitResult hit) {
                    System.out.println("[shot] the crosshair is on " + hit.getEntity().getType());
                    client.interactionManager.interactEntity(client.player, hit.getEntity(), net.minecraft.util.Hand.MAIN_HAND);
                } else {
                    System.out.println("[shot] the crosshair is on nothing; clicking through the server instead");
                    server.execute(() -> {
                        ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                        var shown = zavi.psychotokens.pets.PetGraves.shownFor(player);
                        zavi.psychotokens.pets.PetCompanions.touched(player, shown[1], false);
                    });
                }
            }
            case 262 -> client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
            case 300 -> {
                picture(client, "grave-4-together-again");
                say.accept("after the click");
            }
            case 320 -> client.scheduleStop();
            default -> {}
        }
    }

    /**
     * SHOT=pets: the player is given every pet and walks along with one after another at their
     * side, so each way of moving is seen; then one is petted, and a zombie is stood nearby.
     */
    private void pets(MinecraftClient client, MinecraftServer server) {
        if (inWorld == 20) {
            server.execute(() -> {
                setUp(server);
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                var bag = zavi.psychotokens.pets.PetBag.of(player);
                zavi.psychotokens.pets.Pets.all().forEach(pet -> bag.owned.put(pet.id(), 1));
                player.teleport(server.getOverworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 10.5, -90f, 30f);
            });
        } else if (inWorld == 40) {
            client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
        } else if (inWorld >= 60 && inWorld < 60 + PARADE.length * 60) {
            int n = (inWorld - 60) / 60, at = (inWorld - 60) % 60;
            server.execute(() -> {
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                if (at == 0) {
                    zavi.psychotokens.pets.PetBag.of(player).active = PARADE[n];
                    zavi.psychotokens.pets.PetCompanions.refresh(player);
                } else if (at > 8 && at <= 34) { // walking east, the pet keeping up
                    player.teleport(server.getOverworld(), player.getX() + 0.13, player.getY(), player.getZ(), -90f, 30f);
                } else if (at > 34) {            // and back west
                    player.teleport(server.getOverworld(), player.getX() - 0.13, player.getY(), player.getZ(), 90f, 30f);
                }
            });
            if (at == 26 || at == 52) {
                picture(client, String.format("pet-%d-%s-%s", n, PARADE[n], at == 26 ? "a" : "b"));
            }
        } else if (inWorld == 60 + PARADE.length * 60 + 30) {
            picture(client, "pet-standing");
            server.execute(() -> {
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                zavi.psychotokens.pets.PetCompanions.touched(player, zavi.psychotokens.pets.PetCompanions.bodyOf(player), true);
            });
        } else if (inWorld == 60 + PARADE.length * 60 + 44) {
            picture(client, "pet-happy");
        } else if (inWorld == 60 + PARADE.length * 60 + 80) {
            server.execute(() -> {
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().get(0);
                var zombie = net.minecraft.entity.EntityType.ZOMBIE.create(server.getOverworld());
                zombie.refreshPositionAndAngles(player.getX() + 4, player.getY(), player.getZ() - 5, 0, 0);
                zombie.setAiDisabled(true);
                server.getOverworld().spawnEntity(zombie);
            });
        } else if (inWorld == 60 + PARADE.length * 60 + 130) {
            picture(client, "pet-alert");
        } else if (inWorld == 60 + PARADE.length * 60 + 140) {
            client.scheduleStop();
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
