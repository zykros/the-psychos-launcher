package zavi.shadershot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.mojang.datafixers.util.Pair;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Not shipped. Opens the world "shot" (making it the first time) and then obeys
 * the script file named by the SHOT_SCRIPT environment variable. Whenever that
 * file changes, the shader pack is loaded again and the script is run again, so
 * one running game serves many tries.
 *
 * Script lines:
 *   cmd <command>            a server command, run as the player
 *   top <x> <z> <up> <yaw> <pitch>   stand <up> blocks above the ground there
 *   biome <id> <up> <yaw> <pitch>    the same, at the nearest biome of that kind
 *   wait <ticks>
 *   shot <name>              save run/screenshots/<name>.png
 *   floor <x> <z> <up> <yaw> <pitch> the same in the world the player is in, under a roof
 *   pack <name>              change to another shader pack in run/shaderpacks
 *   hud <true|false>         show the hand and the hotbar
 *   fov <degrees>
 *   stop                     close the game
 */
public class Shot implements ClientModInitializer {
    private boolean opened;
    private long seen = -1;
    private List<String> script = new ArrayList<>();
    private int line, wait, inWorld;
    private boolean hud;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        client.options.pauseOnLostFocus = false;
        client.options.hideGui = !hud;
        if (client.level == null || client.player == null || client.getSingleplayerServer() == null) {
            if (!opened && client.screen instanceof TitleScreen) {
                opened = true;
                open(client);
            }
            return;
        }
        if (client.screen != null) {
            client.setScreen(null);
        }
        if (++inWorld < 40) {
            return;
        }
        MinecraftServer server = client.getSingleplayerServer();
        if (inWorld == 40) {
            server.execute(() -> {
                ServerLevel world = server.overworld();
                world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                world.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            });
        }
        try {
            Path file = Path.of(System.getenv("SHOT_SCRIPT"));
            long changed = Files.getLastModifiedTime(file).toMillis();
            if (changed != seen) {
                seen = changed;
                script = Files.readAllLines(file);
                line = 0;
                wait = 5;
                reload();
                System.out.println("[shot] script begins");
            }
        } catch (Exception e) {
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        while (line < script.size() && wait == 0) {
            String text = script.get(line++).trim();
            if (text.isEmpty() || text.startsWith("#")) {
                continue;
            }
            String[] part = text.split(" ", 2);
            String rest = part.length > 1 ? part[1] : "";
            switch (part[0]) {
                case "wait" -> wait = Integer.parseInt(rest);
                case "shot" -> {
                    Screenshot.grab(client.gameDirectory, rest + ".png", client.getMainRenderTarget(), message -> {});
                    wait = 2;
                }
                case "fov" -> client.options.fov().set(Integer.parseInt(rest));
                case "cmd" -> server.execute(() -> {
                    ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                    server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4).withSuppressedOutput(), rest);
                });
                case "top" -> {
                    String[] a = rest.split(" ");
                    server.execute(() -> top(server, Integer.parseInt(a[0]), Integer.parseInt(a[1]), Double.parseDouble(a[2]),
                            Float.parseFloat(a[3]), Float.parseFloat(a[4])));
                }
                case "biome" -> {
                    String[] a = rest.split(" ");
                    server.execute(() -> biome(server, a[0], Double.parseDouble(a[1]), Float.parseFloat(a[2]), Float.parseFloat(a[3])));
                }
                case "pack" -> {
                    pack(rest);
                    wait = 100;
                }
                case "hud" -> hud = Boolean.parseBoolean(rest);
                case "floor" -> {
                    String[] a = rest.split(" ");
                    server.execute(() -> floor(server, Integer.parseInt(a[0]), Integer.parseInt(a[1]), Double.parseDouble(a[2]),
                            Float.parseFloat(a[3]), Float.parseFloat(a[4])));
                }
                case "stop" -> client.stop();
                default -> System.out.println("[shot] not understood: " + text);
            }
            if (line == script.size()) {
                System.out.println("[shot] script done");
            }
        }
    }

    private void open(Minecraft client) {
        if (client.getLevelSource().levelExists("shot")) {
            client.createWorldOpenFlows().openWorld("shot", () -> {});
            return;
        }
        long seed = Long.parseLong(System.getenv().getOrDefault("SHOT_SEED", "7701"));
        LevelSettings info = new LevelSettings("shot", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        client.createWorldOpenFlows().createFreshLevel("shot", info, new WorldOptions(seed, true, false),
                WorldPresets::createNormalWorldDimensions, client.screen);
    }

    private void top(MinecraftServer server, int x, int z, double up, float yaw, float pitch) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        ServerLevel world = server.overworld();
        world.getChunk(x >> 4, z >> 4);
        int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(world, x + 0.5, y + up, z + 0.5, yaw, pitch);
        System.out.println("[shot] at " + x + " " + (y + up) + " " + z);
    }

    /** In the world the player is in (the Nether, say): the highest open floor under y 110 at that spot. */
    private void floor(MinecraftServer server, int x, int z, double up, float yaw, float pitch) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        ServerLevel world = player.serverLevel();
        world.getChunk(x >> 4, z >> 4);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, 110, z);
        int open = 0;
        while (at.getY() > world.getMinBuildHeight() + 2) {
            boolean air = world.getBlockState(at).isAir();
            if (!air && open >= 4) {
                break;
            }
            open = air ? open + 1 : 0;
            at.move(0, -1, 0);
        }
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(world, x + 0.5, at.getY() + 1 + up, z + 0.5, yaw, pitch);
        System.out.println("[shot] at " + x + " " + (at.getY() + 1 + up) + " " + z);
    }

    private void biome(MinecraftServer server, String id, double up, float yaw, float pitch) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        ServerLevel world = server.overworld();
        ResourceKey<Biome> key = ResourceKey.create(Registries.BIOME, ResourceLocation.parse(id));
        Pair<BlockPos, Holder<Biome>> found = world.findClosestBiome3d(entry -> entry.is(key), player.blockPosition(), 6400, 32, 64);
        if (found == null) {
            System.out.println("[shot] no " + id + " found");
            return;
        }
        top(server, found.getFirst().getX(), found.getFirst().getZ(), up, yaw, pitch);
    }

    /** Changes to another shader pack in run/shaderpacks (a folder or a zip, by its name). */
    private void pack(String name) {
        try {
            Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
            Object config = iris.getMethod("getIrisConfig").invoke(null);
            config.getClass().getMethod("setShaderPackName", String.class).invoke(config, name);
            config.getClass().getMethod("save").invoke(config);
            iris.getMethod("reload").invoke(null);
        } catch (Throwable e) {
            System.out.println("[shot] could not change the shader pack: " + e);
        }
    }

    private void reload() {
        try {
            Class.forName("net.irisshaders.iris.Iris").getMethod("reload").invoke(null);
        } catch (Throwable e) {
            System.out.println("[shot] could not reload the shader pack: " + e);
        }
    }
}
