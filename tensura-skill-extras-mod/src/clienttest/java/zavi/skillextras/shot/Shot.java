package zavi.skillextras.shot;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import zavi.skillextras.AuraVisual;
import zavi.skillextras.Config;
import zavi.skillextras.Pressure;

/**
 * Not part of the mod that is shipped. Run with "gradle runClientShot"
 * (under xvfb-run where there is no screen): it opens the world "shot",
 * stands a husk on a grass floor as the aura's user with animals around
 * it, holds an Aura Pressure on it the way the skill would, and saves
 * pictures as the aura grows, by day and by night, into
 * build/clientshot/screenshots. Tensura is not in this run.
 */
public class Shot implements ClientModInitializer {
    private int ticks, inWorld;
    private BlockPos floor;
    private volatile LivingEntity user;
    private volatile LivingEntity watched;   // a cow near the user, to report how slowed it is
    private volatile int held = -1;     // ticks the aura has been held, -1 when it is not

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            LivingEntity u = user;
            if (u != null && held >= 0) {
                Config c = Config.get();
                AuraVisual.show(u, c.radiusAfter(held));
                Pressure.apply(u, c.radiusAfter(held), c.slowAfter(held));
                held += 3; // three times the real pace, to keep the run short
            }
        });
    }

    private void tick(Minecraft client) {
        ticks++;
        client.options.pauseOnLostFocus = false;
        client.options.hideGui = true;
        if (client.level == null || client.player == null || client.getSingleplayerServer() == null) {
            if (ticks % 200 == 0) {
                picture(client, "waiting-" + ticks);
            }
            if (ticks > 20 * 240) {
                client.stop();
            }
            return;
        }
        inWorld++;
        if ("races".equals(System.getenv("SHOT"))) {
            races(client);
            return;
        }
        MinecraftServer server = client.getSingleplayerServer();
        if ("duel".equals(System.getenv("SHOT"))) {
            if (client.screen != null && inWorld < 150) {
                client.setScreen(null);
            }
            duel(client, server);
            return;
        }
        if (client.screen != null) {
            client.setScreen(null);
        }
        if ("tensura".equals(System.getenv("SHOT"))) {
            tensura(client, server);
            return;
        }
        if ("armor".equals(System.getenv("SHOT"))) {
            armor(client, server);
            return;
        }
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 60 -> server.execute(() -> stand(server, 9, 2, 8f));
            case 100 -> held = 0;
            case 112 -> picture(client, "1-unleashed");
            case 160 -> server.execute(() -> stand(server, 16, 4, 6f));
            case 200 -> picture(client, "2-growing");
            case 205 -> server.execute(() -> stand(server, 30, 6, 0f));
            case 320 -> picture(client, "3-full-day");
            case 325 -> server.execute(() -> server.overworld().setDayTime(18000));
            case 385 -> picture(client, "4-full-night");
            case 390 -> server.execute(() -> stand(server, 6, 0, -25f));
            case 450 -> picture(client, "5-inside-night");
            case 455 -> server.execute(() -> server.overworld().setDayTime(6000));
            case 515 -> picture(client, "6-inside-day");
            case 520 -> server.execute(() -> stand(server, 30, 18, 28f));
            case 580 -> picture(client, "7-from-above");
            case 585 -> held = -1;
            case 625 -> picture(client, "8-released");
            case 635 -> client.stop();
            default -> {}
        }
    }

    /**
     * SHOT=races, with Tensura and a world the player has never been in: Tensura shows a new player its
     * race selection screen, and this photographs it as it is, then stepped back to the last race in its list.
     */
    private void races(Minecraft client) {
        client.options.hideGui = false;
        switch (inWorld) {
            case 120 -> picture(client, "races-1");
            case 130, 140 -> {
                // The screen shows one race at a time; the arrow at its top left steps back: to "Random", then to the last race.
                if (client.screen != null) {
                    double scale = client.getWindow().getGuiScale();
                    client.screen.mouseClicked(335 / scale, 157 / scale, 0);
                    client.screen.mouseReleased(335 / scale, 157 / scale, 0);
                }
            }
            case 170 -> picture(client, "races-2-last-in-the-list");
            case 180 -> client.stop();
            default -> { }
        }
    }

    /**
     * SHOT=armor, with Tensura: a husk stands in for the wearer (only the asking needs a second player).
     * First the look: each of the six forms is put on the husk in turn and photographed from the front,
     * the game's own third-person view of whoever the player is riding inside. Then the real thing: the
     * player becomes a Living Armor, is worn by the wounded husk, and Tensura's own key for skill slot 1
     * is held down, as a player's finger would hold it, with Blood Transfusion in that slot. A [shot]
     * line a second says what the server saw. Then the sneak key, which is how an armour steps out.
     */
    private void armor(Minecraft client, MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        java.util.List<String> forms = zavi.skillextras.ArmorLink.FORMS;
        final int look = 120, each = 50, real = look + each * forms.size() + 40;
        if (inWorld >= look && inWorld < look + each * forms.size()) {
            int i = (inWorld - look) / each, at = (inWorld - look) % each;
            if (at == 0) {
                server.execute(() -> {
                    zavi.skillextras.ArmorLink.takeOff(user);
                    Config.ArmorForm numbers = Config.get().armorForms().get(forms.get(i));
                    player.teleportTo(user.getX() + 1.5, user.getY(), user.getZ());
                    zavi.skillextras.ArmorLink.equip(player, user, zavi.skillextras.ArmorLink.Form.of(forms.get(i), numbers));
                    zavi.skillextras.ArmorLink.linkOfArmor(player.getUUID()).free = true;
                    if (i == 3) {
                        server.overworld().setDayTime(18000);   // the last three by night, to see their light
                    }
                });
            } else if (at == 40) {
                picture(client, "form-" + (i + 1) + "-" + forms.get(i));
            }
            return;
        }
        if (inWorld > real && inWorld <= real + 340 && inWorld % 20 == 0) {
            server.execute(() -> TensuraShot.artReport(player, user, "t" + (inWorld - real)));
        }
        if (inWorld == 20) {
            server.execute(() -> setUp(server));
        } else if (inWorld == 60) {
            server.execute(() -> {
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(server.overworld(), floor.getX() + 1.5, floor.getY() + 1, floor.getZ() + 0.5, 0f, 10f);
            });
        } else if (inWorld == 90) {
            client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        } else if (inWorld == real - 30) {
            server.execute(() -> {
                zavi.skillextras.ArmorLink.takeOff(user);
                server.overworld().setDayTime(6000);
                TensuraShot.becomeArmorWithBlood(player);
            });
        } else if (inWorld == real) {
            server.execute(() -> TensuraShot.wearHurt(player, user));
        } else if (inWorld == real + 60) {
            TensuraShot.slotKey(true);
        } else if (inWorld == real + 110) {
            picture(client, "art-1-blood-transfusion");
        } else if (inWorld == real + 115) {
            server.execute(() -> server.overworld().setDayTime(18000));
        } else if (inWorld == real + 165) {
            picture(client, "art-2-blood-transfusion-night");
        } else if (inWorld == real + 200) {
            TensuraShot.slotKey(false);
        } else if (inWorld == real + 240) {
            picture(client, "art-3-after");
        } else if (inWorld == real + 260) {
            client.options.keyShift.setDown(true);
        } else if (inWorld == real + 270) {
            client.options.keyShift.setDown(false);
        } else if (inWorld == real + 330) {
            client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        } else if (inWorld == real + 350) {
            client.stop();
        }
    }

    /**
     * SHOT=duel, with Tensura: the player is a Lesser Daemon facing a direwolf of its own EP. Tensura's
     * own key for skill slot 1 is pressed as a finger would press it: once to leave the body, once more at
     * the wolf, which must start a battle and open its screen. The buttons are then clicked with the mouse
     * the screen is given. The first battle is given up (Esc twice); the second is won.
     */
    private void duel(Minecraft client, MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        if (inWorld > 60 && inWorld % 20 == 0 && watched != null) {
            server.execute(() -> TensuraShot.duelReport(player, watched, "t" + inWorld));
        }
        // beside the wolf and away from the body just left: Possession aimed at one's own body simply goes back into it
        if (inWorld > 180 && inWorld % 10 == 0) {
            boolean jingle = zavi.skillextras.client.DuelScreen.fanfare();
            zavi.skillextras.SkillExtras.LOG.info("[shot] t{} music: battle screen {}, theme playing {}, fanfare playing {}, the game's own music {}", inWorld,
                    client.screen instanceof zavi.skillextras.client.DuelScreen, zavi.skillextras.client.DuelScreen.playing(), jingle,
                    client.getMusicManager().isPlayingMusic(client.getSituationalMusic()));
        }
        Runnable face = () -> server.execute(() -> player.teleportTo(server.overworld(), floor.getX() + 3.5, floor.getY() + 1, floor.getZ() + 3.5, 90f, 12f));
        Runnable aim = () -> server.execute(() -> player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, watched.getBoundingBox().getCenter()));
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 60 -> server.execute(() -> {
                for (var e : server.overworld().getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(floor).inflate(40), e -> !(e instanceof ServerPlayer))) {
                    e.discard();
                }
                user = null;
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(server.overworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 0f, 12f);
                watched = TensuraShot.becomeDaemon(player);
            });
            case 100, 150, 400 -> TensuraShot.slotKey(true);
            case 104, 154, 404 -> TensuraShot.slotKey(false);
            case 125, 375 -> face.run();
            case 138, 388 -> aim.run();
            case 200 -> picture(client, "duel-1-begins");
            case 205 -> click(client, 0);
            case 235 -> picture(client, "duel-2-after-strike");
            case 240 -> click(client, 1);
            case 255 -> click(client, 2);
            case 285 -> picture(client, "duel-3-after-drain-and-guard");
            case 290 -> {
                if (client.screen != null) {
                    client.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                }
            }
            case 300 -> picture(client, "duel-4-asked-to-give-up");
            case 305 -> {
                if (client.screen != null) {
                    client.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                }
            }
            case 320 -> picture(client, "duel-5-gave-up");
            case 370 -> server.execute(() -> TensuraShot.rested(player));
            case 440 -> server.execute(() -> {
                var d = zavi.skillextras.PossessionDuel.of(player);
                if (d != null) {
                    d.foeWill = 0;
                }
            });
            case 465 -> picture(client, "duel-6-no-will-left");
            case 470 -> click(client, 3);
            case 485 -> picture(client, "duel-7-won");
            case 540 -> {
                client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
            }
            case 570 -> picture(client, "duel-8-in-the-wolfs-body");
            case 580 -> client.stop();
            default -> {}
        }
    }

    /** Clicks a battle move with the mouse, where its button is on the screen. */
    private static void click(Minecraft client, int move) {
        if (client.screen == null) {
            zavi.skillextras.SkillExtras.LOG.info("[shot] no screen to click move {}", move);
            return;
        }
        int seen = 0;
        for (var child : client.screen.children()) {
            if (child instanceof net.minecraft.client.gui.components.Button button && seen++ == move) {
                boolean took = client.screen.mouseClicked(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0, 0);
                zavi.skillextras.SkillExtras.LOG.info("[shot] clicked move {} ({}): {}", move, button.getMessage().getString(), took);
            }
        }
    }

    /** SHOT=tensura: the player, as a slime, really uses Aura Pressure. See TensuraShot. */
    private void tensura(Minecraft client, MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        final int press = 120;
        if (inWorld > press && inWorld <= press + 1100 && (inWorld - press) % 40 == 0) {
            int second = (inWorld - press) / 20;
            server.execute(() -> TensuraShot.report(player, watched, second + "s"));
        }
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 60 -> server.execute(() -> {
                user.discard();
                user = null;
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(server.overworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 180f, 10f);
                TensuraShot.becomeSlime(player);
            });
            case 80 -> client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            case press - 10 -> picture(client, "tensura-0-slime");
            case press -> server.execute(() -> TensuraShot.press(player));
            case press + 30 -> picture(client, "tensura-1-unleashed");
            case press + 300 -> picture(client, "tensura-2-after-15s");
            case press + 600 -> picture(client, "tensura-3-after-30s");
            case press + 900 -> server.execute(() -> TensuraShot.release(player));
            case press + 940 -> picture(client, "tensura-4-released");
            case press + 1110 -> client.stop();
            default -> {}
        }
    }

    private void setUp(MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        ServerLevel world = server.overworld();
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        world.setWeatherParameters(100000, 0, false, false);
        world.setDayTime(6000);
        player.setGameMode(GameType.CREATIVE);
        floor = new BlockPos(player.getBlockX(), 120, player.getBlockZ());
        for (int x = -40; x <= 40; x++) {
            for (int z = -40; z <= 40; z++) {
                world.setBlockAndUpdate(floor.offset(x, 0, z), ((x + z) & 1) == 0 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState());
            }
        }
        user = mob(world, EntityType.HUSK, 0, 0, true); // a husk: a zombie would burn in the sun
        watched = mob(world, EntityType.COW, 4, 2, false);
        mob(world, EntityType.PIG, -5, -3, false);
        mob(world, EntityType.SHEEP, 2, -7, false);
        mob(world, EntityType.VILLAGER, -8, 5, false);
        mob(world, EntityType.CHICKEN, 9, -2, false);
    }

    private <T extends Mob> T mob(ServerLevel world, EntityType<T> type, double east, double south, boolean still) {
        T mob = type.create(world);
        mob.moveTo(floor.getX() + 0.5 + east, floor.getY() + 1, floor.getZ() + 0.5 + south, 0, 0);
        mob.setNoAi(still);
        mob.setPersistenceRequired();
        mob.setSilent(true);
        world.addFreshEntity(mob);
        return mob;
    }

    /** Stands the player some blocks south of the user and so far up, looking at it. */
    private void stand(MinecraftServer server, double back, double up, float pitch) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(server.overworld(), floor.getX() + 0.5, floor.getY() + 1 + up, floor.getZ() + 0.5 + back, 180f, pitch);
    }

    private void picture(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), message -> {});
    }
}
