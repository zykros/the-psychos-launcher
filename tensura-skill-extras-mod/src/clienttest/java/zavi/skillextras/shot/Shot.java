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
        if (client.screen != null) {
            client.setScreen(null);
        }
        MinecraftServer server = client.getSingleplayerServer();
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
     * SHOT=armor, with Tensura: the player becomes a Living Armor and is worn by a cow (the wearing itself,
     * as answering yes starts it; only the asking needs a second player). The real server then runs it:
     * the view moves into the wearer, magicules drain, a skill is learnt and used. The game's sneak key is
     * then pressed, which is how an armour steps out. See TensuraShot.
     */
    private void armor(Minecraft client, MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        final int on = 160;
        if (inWorld > 100 && inWorld <= on + 420 && inWorld % 40 == 0) {
            server.execute(() -> TensuraShot.armorReport(player, watched, "t" + inWorld));
        }
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 60 -> server.execute(() -> {
                user.discard();
                user = null;
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(server.overworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 0f, 10f);
                TensuraShot.becomeArmor(player);
            });
            case on -> server.execute(() -> TensuraShot.wear(player, watched));
            case on + 100 -> picture(client, "armor-1-from-inside");
            case on + 240 -> client.options.keyShift.setDown(true);
            case on + 250 -> client.options.keyShift.setDown(false);
            case on + 300 -> picture(client, "armor-2-stepped-out");
            case on + 430 -> client.stop();
            default -> { }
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
