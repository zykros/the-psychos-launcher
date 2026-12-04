package zavi.livingworld.shot;

import com.mojang.datafixers.util.Pair;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.structure.Structure;
import zavi.livingworld.Faction;
import zavi.livingworld.FolkEntity;
import zavi.livingworld.LivingWorld;
import zavi.livingworld.RaiderEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * Not part of the mod that is shipped. Run with "gradle runClientShot" (under xvfb-run where there is no
 * screen): it opens the world "shot", which must be an ordinary world (see CLAUDE.md for how one is made),
 * finds the nearest of each place THE GAME ITSELF put in the world, goes there and saves pictures into
 * build/clientshot/screenshots. Each find is logged with a "[shot]" line. SHOT=people photographs only
 * the line-up of every kind of person and raider.
 */
public class Shot implements ClientModInitializer {
    /** A picture: where the camera stands from a place's middle (east, up, south), which way it looks, and its name. */
    private record View(double east, double up, double south, float yaw, float pitch, String name) {}

    private record Site(String structure, int roofOverGround, List<View> views) {}

    private static final List<Site> SITES = List.of(
            new Site("stormwood_capital", 4, List.of(new View(0, 46, 62, 180, 38, "capital-from-above"), new View(0, 3, 15, 180, 4, "capital-square"),
                    new View(0, 2, -19.5, 180, -2, "capital-council"), new View(18, 3, 1, 0, 6, "capital-shops"), new View(20, 4, -3, 180, 12, "capital-training-yard"),
                    new View(-12, 4, 18, 30, 8, "capital-goblin-houses"), new View(0, 4, 40, 180, 0, "capital-gate"))),
            new Site("brightmoor_town", 4, List.of(new View(0, 40, 52, 180, 38, "town-from-above"), new View(0, 3, 13, 180, 2, "town-square"),
                    new View(-11.5, 1.5, -17, 90, 4, "town-guild-hall"), new View(0, 4, -8, 180, -12, "town-keep"), new View(4, 3, 16, 300, 6, "town-smithy"),
                    new View(0, 4, 34, 180, 0, "town-gate"))),
            new Site("ironhold", 11, List.of(new View(0, 6, 22, 180, -4, "hold-gate"), new View(0, -5, -2, 180, 40, "hold-stair"),
                    new View(0, -20, -25, 180, 8, "hold-hall"), new View(-6, -22, -40, 110, 6, "hold-forges"), new View(0, -21, -55, 180, 4, "hold-king"))),
            new Site("war_camp", 1, List.of(new View(0, 16, 22, 180, 38, "camp-from-above"), new View(0, 2.5, 11, 180, 2, "camp-inside"))),
            new Site("wayside_camp", 1, List.of(new View(0, 5, 10, 180, 25, "wayside"))),
            // The seats of 1.1.0 (SHOT=new starts here). A roof of -1: take the ground from where the lowest of its people stands.
            new Site("valemont_citadel", -1, List.of(new View(0, 50, 66, 180, 38, "citadel-from-above"), new View(0, 4, 44, 180, -4, "citadel-gate"),
                    new View(0, 3, 14, 180, -6, "citadel-keep"), new View(0, 2.5, -17, 180, 0, "citadel-throne"), new View(-6, 3, 4, 90, 2, "citadel-barracks"),
                    new View(6, 3, 6, 270, 2, "citadel-nobles"))),
            new Site("solenne_cathedral", -1, List.of(new View(0, 46, 60, 180, 38, "cathedral-from-above"), new View(0, 5, 24, 180, -16, "cathedral-front"),
                    new View(0, 2.5, -1, 180, -8, "cathedral-nave"), new View(0, 3, 12, 90, 2, "cathedral-west"), new View(0, 3, 12, 270, 2, "cathedral-east"))),
            new Site("evergrove", -1, List.of(new View(0, 50, 60, 180, 40, "grove-from-above"), new View(0, 4, 24, 180, -18, "grove-tree"),
                    new View(7, 12.5, 7, 135, 8, "grove-flet"), new View(-4, 3, 6, 45, 2, "grove-pool"), new View(-4, 3, -6, 225, 0, "grove-school"),
                    new View(4, 3, -4, 300, 2, "grove-bowyer"))),
            new Site("fangmarch_den", -1, List.of(new View(0, 46, 60, 180, 38, "den-from-above"), new View(0, 4, 34, 180, 0, "den-gate"),
                    new View(0, 4, 12, 180, 10, "den-ring"), new View(0, 3, -12, 180, 0, "den-hall"), new View(-6, 3, 8, 60, 4, "den-herd"),
                    new View(6, 3, 4, 270, 4, "den-mounts"))));
    private static final int NEW = 5;

    private final boolean fresh = "new".equals(System.getenv("SHOT"));
    private int ticks, inWorld, site = fresh ? NEW : -1, step, wait;
    private BlockPos found;
    private volatile boolean busy;   // the server is still doing what was last asked of it
    private int ground;
    private boolean moved;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static ServerPlayerEntity player(MinecraftServer server) {
        return server.getPlayerManager().getPlayerList().get(0);
    }

    private void tick(MinecraftClient client) {
        ticks++;
        client.options.pauseOnLostFocus = false;
        client.options.hudHidden = true;
        if (client.world == null || client.player == null || client.getServer() == null) {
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
        if (inWorld == 20) {
            server.execute(() -> {
                player(server).changeGameMode(GameMode.SPECTATOR);
                server.getOverworld().getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
                server.getOverworld().getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
                server.getOverworld().getGameRules().get(GameRules.DO_WEATHER_CYCLE).set(false, server);
                server.getOverworld().setTimeOfDay(4000);
                server.getOverworld().setWeather(100000, 0, false, false);
            });
            return;
        }
        if (inWorld < 40 || busy || --wait > 0) {
            return;
        }
        if ("people".equals(System.getenv("SHOT")) && site < SITES.size()) {
            site = SITES.size();
            step = 0;
        }
        if (site >= SITES.size()) {
            people(client, server);
            return;
        }
        if (site < 0 || step > SITES.get(site).views.size() + 1) {
            site++;
            step = 0;
            return;
        }
        Site s = SITES.get(site);
        if (step == 0) {             // find the nearest one the game made, and go and stand over it so that it is built
            step = 1;
            wait = 200;
            busy = true;
            server.execute(() -> {
                try {
                if (zavi.livingworld.Worldgen.Coded.SEEN == null) {
                    zavi.livingworld.Worldgen.Coded.SEEN = new java.util.concurrent.ConcurrentHashMap<>();
                }
                ServerWorld world = server.getOverworld();
                RegistryEntry<Structure> entry = world.getRegistryManager().get(RegistryKeys.STRUCTURE).getEntry(RegistryKey.of(RegistryKeys.STRUCTURE, LivingWorld.id(s.structure))).orElseThrow();
                long began = System.currentTimeMillis();
                Pair<BlockPos, RegistryEntry<Structure>> at = world.getChunkManager().getChunkGenerator().locateStructure(world, RegistryEntryList.of(entry), BlockPos.ORIGIN, 12, false);
                found = at == null ? null : at.getFirst();
                LivingWorld.LOG.info("[shot] nearest {}: {} ({} ms)", s.structure, found == null ? "none within 12 rings" : found.getX() + ", " + found.getZ()
                        + ", " + (int) Math.sqrt(found.getSquaredDistance(0, found.getY(), 0)) + " blocks from the middle of the world", System.currentTimeMillis() - began);
                LivingWorld.LOG.info("[shot] good spots by biome: {}", new java.util.TreeMap<>(zavi.livingworld.Worldgen.Coded.SEEN));
                LivingWorld.LOG.info("[shot] spots so far: {} in water, {} too uneven, {} too shallow, {} good", zavi.livingworld.Worldgen.Coded.TALLY.get(0),
                        zavi.livingworld.Worldgen.Coded.TALLY.get(1), zavi.livingworld.Worldgen.Coded.TALLY.get(2), zavi.livingworld.Worldgen.Coded.TALLY.get(3));
                if (found != null) {
                    found = new BlockPos((found.getX() >> 4 << 4) + 8, 0, (found.getZ() >> 4 << 4) + 8);
                    player(server).teleport(world, found.getX() + 0.5, 180, found.getZ() + 0.5, 180f, 90f);
                }
                } finally {
                    busy = false;
                }
            });
            return;
        }
        if (found == null) {
            step = 99;
            return;
        }
        if (step == 1) {             // how high it stands
            step = 2;
            wait = 5;
            server.execute(() -> {
                ServerWorld world = server.getOverworld();
                ground = world.getTopY(Heightmap.Type.WORLD_SURFACE, found.getX(), found.getZ()) - s.roofOverGround;
                if (s.roofOverGround < 0) {
                    ground = (int) Math.round(world.getEntitiesByClass(FolkEntity.class, new net.minecraft.util.math.Box(found.withY(100)).expand(40, 300, 40), f -> true)
                            .stream().mapToDouble(f -> f.getY()).min().orElse(ground));
                }
                String biome = world.getBiome(found.withY(ground)).getKey().map(k -> k.getValue().toString()).orElse("?");
                long people = world.getEntitiesByClass(FolkEntity.class, new net.minecraft.util.math.Box(found.withY(ground)).expand(60, 80, 80), f -> true).size();
                long raiders = world.getEntitiesByClass(RaiderEntity.class, new net.minecraft.util.math.Box(found.withY(ground)).expand(40), f -> true).size();
                LivingWorld.LOG.info("[shot] {} stands at y {} in {}; {} people and {} raiders there", s.structure, ground, biome, people, raiders);
            });
            return;
        }
        int v = step - 2;
        if (v < s.views.size()) {
            View view = s.views.get(v);
            if (!moved) {            // go to the next spot, and give the game time to draw it
                wait = v == 0 ? 160 : 70;
                moved = true;
                server.execute(() -> player(server).teleport(server.getOverworld(), found.getX() + 0.5 + view.east, ground + view.up, found.getZ() + 0.5 + view.south, view.yaw, view.pitch));
                return;
            }
            picture(client, view.name);
            moved = false;
        }
        step++;
    }

    private int peopleStep;
    private BlockPos stage;

    /** Everybody in a row on a stone floor in the sky, so each skin can be looked at. */
    private void people(MinecraftClient client, MinecraftServer server) {
        switch (peopleStep++) {
            case 0 -> server.execute(() -> {
                ServerWorld world = server.getOverworld();
                BlockPos p = player(server).getBlockPos();
                stage = new BlockPos(p.getX(), 200, p.getZ());
                for (BlockPos b : BlockPos.iterate(stage.add(-26, -1, -6), stage.add(26, -1, 12))) {
                    world.setBlockState(b, Blocks.SMOOTH_STONE.getDefaultState());
                }
                for (BlockPos b : BlockPos.iterate(stage.add(-26, 0, -6), stage.add(26, 6, -6))) {
                    world.setBlockState(b, Blocks.WHITE_CONCRETE.getDefaultState());
                }
                FolkEntity.Look[] looks = FolkEntity.Look.values();
                int first = fresh ? 18 : 0, last = fresh ? looks.length : 18;   // the eighteen of 1.0.0, or the fourteen of 1.1.0
                for (int i = first; i < last; i++) {
                    FolkEntity f = FolkEntity.make(world, looks[i], FolkEntity.Job.VILLAGER, looks[i].nation);
                    f.refreshPositionAndAngles(stage.getX() - 21 + (i - first) * 2 + 0.5, 200, stage.getZ() + 0.5, 0, 0);
                    f.setAiDisabled(true);
                    f.setCustomNameVisible(false);
                    f.setBodyYaw(0);
                    f.setHeadYaw(0);
                    world.spawnEntity(f);
                }
                int i = 0;
                for (var type : List.of(LivingWorld.GRUNT, LivingWorld.BRUTE, LivingWorld.SHAMAN, LivingWorld.CHIEF)) {
                    for (int back = 0; back < 2; back++) {
                        RaiderEntity r = type.create(world);
                        r.refreshPositionAndAngles(stage.getX() + 16 + i * 2.6 + 0.5, 200, stage.getZ() + 0.5 - back * 3.5, back * 180, 0);
                        r.setAiDisabled(true);
                        r.setBodyYaw(back * 180);
                        r.setHeadYaw(back * 180);
                        world.spawnEntity(r);
                        if (back == 0 && type == LivingWorld.BRUTE) {
                            r.begin(RaiderEntity.GUARD);
                        }
                        if (back == 0 && type == LivingWorld.CHIEF) {
                            r.begin(RaiderEntity.CLEAVE);
                        }
                    }
                    i++;
                }
                player(server).teleport(world, stage.getX() - 14.5, 201.2, stage.getZ() + 9.5, 180f, 0f);
            });
            case 1 -> wait = 120;
            case 2 -> {
                picture(client, "people-1");
                server.execute(() -> player(server).teleport(server.getOverworld(), stage.getX() + 2.5, 201.2, stage.getZ() + 9.5, 180f, 0f));
                wait = 60;
            }
            case 3 -> {
                picture(client, "people-2");
                server.execute(() -> player(server).teleport(server.getOverworld(), stage.getX() + 20.5, 202, stage.getZ() + 8.5, 180f, 4f));
                wait = 60;
            }
            case 4 -> {
                picture(client, "people-raiders");
                server.execute(() -> player(server).teleport(server.getOverworld(), stage.getX() - 18.5, 201.4, stage.getZ() + 3.5, 180f, 0f));
                wait = 60;
            }
            case 5 -> picture(client, "people-close");
            case 6 -> wait = 20;
            default -> client.scheduleStop();
        }
    }

    private void picture(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(), message -> { });
    }
}
