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

    private boolean posed;
    private zavi.livingworld.Ecology.Territory pack;
    private final boolean fresh = "new".equals(System.getenv("SHOT")), war = "war".equals(System.getenv("SHOT")), legends = "legends".equals(System.getenv("SHOT")), ecology = "ecology".equals(System.getenv("SHOT")), roadsOnly = war || legends || ecology || "roads".equals(System.getenv("SHOT"));
    private int ticks, inWorld, site = fresh || roadsOnly ? NEW : -1, step, wait;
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
            if (client.currentScreen != null && ticks % 60 == 0) {   // a question before the world opens (a new dimension makes the game ask once): say what it is, and say yes
                StringBuilder buttons = new StringBuilder();
                net.minecraft.client.gui.widget.ButtonWidget yes = null;
                for (net.minecraft.client.gui.Element e : client.currentScreen.children()) {
                    if (e instanceof net.minecraft.client.gui.widget.ButtonWidget b) {
                        String label = b.getMessage().getString();
                        buttons.append(" [").append(label).append("]");
                        if (yes == null && (label.contains("know what") || label.contains("Proceed") || label.equals("Yes") || label.contains("Continue"))) {
                            yes = b;
                        }
                    }
                }
                LivingWorld.LOG.info("[shot] before the world: screen {} \"{}\" with buttons{}", client.currentScreen.getClass().getSimpleName(), client.currentScreen.getTitle().getString(), buttons);
                if (yes != null) {
                    yes.onPress();
                }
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
        if (wildActor != null) {
            zavi.livingworld.WildEntity a = wildActor;
            server.execute(a::tickForTest);
        }
        if (actor != null) {   // (its mind is off for the picture, so its skill is moved along by hand)
            zavi.livingworld.VillainEntity a = actor;
            server.execute(() -> {
                a.tickForTest();
                for (zavi.livingworld.VillainEntity g : a.getWorld().getEntitiesByClass(zavi.livingworld.VillainEntity.class, a.getBoundingBox().expand(30), zavi.livingworld.VillainEntity::phantom)) {
                    g.tickForTest();
                }
            });
        }
        if (inWorld < 40 || busy || --wait > 0) {
            return;
        }
        if ("wild".equals(System.getenv("SHOT"))) {
            wild(client, server);
            return;
        }
        if ("villains".equals(System.getenv("SHOT"))) {
            villains(client, server);
            return;
        }
        if ("labyrinth".equals(System.getenv("SHOT"))) {
            labyrinth(client, server);
            return;
        }
        if ("people".equals(System.getenv("SHOT")) && site < SITES.size()) {
            site = SITES.size();
            step = 0;
        }
        if (roadsOnly && site == NEW + 1) {
            roads(client, server);
            return;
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

    private int roadStep, roadWaits, shotAt;
    private zavi.livingworld.Roads.Road road;
    private zavi.livingworld.Travel.Party caravan;
    private final List<Integer> along = new ArrayList<>();

    private static float yaw(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** Stands the player over a step of the road, a little back from it, looking along it (or back along it). */
    private void over(MinecraftServer server, int i, double back, double up, boolean reversed, float pitch) {
        ServerWorld world = server.getOverworld();
        int j = Math.min(road.length() - 1, i + 8), h = Math.max(0, i - 8);
        double ux = road.x(j) - road.x(h), uz = road.z(j) - road.z(h), len = Math.max(0.01, Math.hypot(ux, uz));
        double x = road.x(i) - ux / len * back, z = road.z(i) - uz / len * back;
        world.getChunk((int) x >> 4, (int) z >> 4);
        int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(road.x(i)), (int) Math.floor(road.z(i)));
        player(server).teleport(world, x + 0.5, y + up, z + 0.5, yaw(reversed ? -ux : ux, reversed ? -uz : uz) + (back < 0 ? 180 : 0), pitch);
    }

    /**
     * SHOT=roads. After the citadel: waits for the world to find the citadel (the player is near it), survey its
     * neighbours and lay its roads; then photographs the gate's signposts, the road at several steps, a bridge if the
     * road crosses water, a caravan walking it, and raiders falling on the caravan.
     */
    private void roads(MinecraftClient client, MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        zavi.livingworld.WorldState state = zavi.livingworld.WorldState.of(server);
        switch (roadStep) {
            case 0 -> {
                server.execute(() -> {
                    ServerPlayerEntity p = player(server);
                    p.changeGameMode(GameMode.CREATIVE);
                    p.getAbilities().flying = true;
                    p.sendAbilitiesUpdate();
                    p.teleport(world, found.getX() + 0.5, ground + 12, found.getZ() + 40.5, 180f, 20f);
                });
                roadStep = 1;
                wait = 40;
            }
            case 1 -> {
                zavi.livingworld.Roads.Place here = zavi.livingworld.Roads.nearest(state, found, 200);
                if ((here == null || !here.searched) && ++roadWaits < 150) {
                    wait = 20;
                    return;
                }
                LivingWorld.LOG.info("[shot] after {} s: the citadel is {}; {} places known, {} roads", roadWaits, here == null ? "not found" : here.searched ? "surveyed" : "not surveyed yet",
                        state.places.size(), state.roads.size());
                for (zavi.livingworld.Roads.Place pl : state.places.values()) {
                    LivingWorld.LOG.info("[shot] place: {} at {}, {} (visited {})", zavi.livingworld.Roads.title(pl.kind), pl.x, pl.z, pl.visited);
                }
                for (zavi.livingworld.Roads.Road r : state.roads) {
                    LivingWorld.LOG.info("[shot] road {}: {} to {}, {} steps", r.id, zavi.livingworld.Roads.title(r.kindA), zavi.livingworld.Roads.title(r.kindB), r.length());
                    road = road == null || r.length() < road.length() ? r : road;
                }
                if (road == null) {
                    client.scheduleStop();
                    return;
                }
                // Where the road first meets water, by what the world's maker says of the ground (nothing need be built to ask).
                var gen = world.getChunkManager().getChunkGenerator();
                int wet = -1;
                for (int i = 60; i < road.length() - 60 && wet < 0; i += 6) {
                    if (gen.getHeight((int) road.x(i), (int) road.z(i), Heightmap.Type.OCEAN_FLOOR_WG, world, world.getChunkManager().getNoiseConfig()) < gen.getSeaLevel() - 1) {
                        wet = i;
                    }
                }
                LivingWorld.LOG.info("[shot] the road first meets water at step {}", wet);
                along.addAll(List.of(26, 70, 150, 260, 420));
                if (wet > 0) {
                    along.add(wet - 10);
                    along.add(wet + 4);
                }
                along.add(road.length() - 60);
                along.removeIf(i -> i < 0 || i >= road.length() - 20);
                roadStep = 2;
            }
            case 2 -> {   // the signposts, from outside the gate looking back at it
                if (war) {
                    roadStep = 20;
                    return;
                }
                if (legends) {
                    roadStep = 40;
                    return;
                }
                if (ecology) {
                    roadStep = 60;
                    return;
                }
                server.execute(() -> {
                    int gz = road.az + zavi.livingworld.Worldgen.half("citadel") + 9;
                    player(server).teleport(world, road.ax + 4.5, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, road.ax + 4, gz) + 2.2, gz + 0.5, 180f, 14f);
                });
                wait = 100;
                roadStep = 3;
            }
            case 3 -> {
                picture(client, "road-signposts");
                roadStep = 4;
            }
            case 4 -> {
                if (shotAt >= along.size()) {
                    roadStep = 6;
                    return;
                }
                int i = along.get(shotAt);
                server.execute(() -> over(server, i, 10, 5, false, 20f));
                wait = 110;
                roadStep = 5;
            }
            case 5 -> {
                int i = along.get(shotAt);
                int[] g = zavi.livingworld.Roads.ground(world, (int) Math.floor(road.x(i)), (int) Math.floor(road.z(i)));
                LivingWorld.LOG.info("[shot] step {} of the road: {} at y {} (kind {}), laid in {} chunks so far", i, world.getBlockState(new BlockPos((int) Math.floor(road.x(i)), g[0] + (g[1] == 1 ? 1 : 0),
                        (int) Math.floor(road.z(i)))).getBlock().getName().getString(), g[0], g[1], road.paved.size());
                picture(client, "road-step-" + i);
                shotAt++;
                roadStep = 4;
            }
            case 6 -> {   // a caravan sets out
                server.execute(() -> {
                    caravan = zavi.livingworld.Travel.start(state, road, zavi.livingworld.Travel.Kind.CARAVAN, false);
                    caravan.at = 60;
                    caravan.quiet = 1 << 20;
                    over(server, 70, -2, 1.6, false, 10f);
                });
                wait = 90;
                roadStep = 7;
            }
            case 7 -> {
                LivingWorld.LOG.info("[shot] the caravan: shown {}, {} bodies, at step {}", caravan.shown, caravan.bodies.size(), caravan.at);
                picture(client, "road-caravan");
                wait = 100;
                roadStep = 8;
            }
            case 8 -> {
                LivingWorld.LOG.info("[shot] five seconds on the caravan is at step {}", caravan.at);
                server.execute(() -> {
                    over(server, (int) caravan.at + 8, -2, 3, false, 18f);
                    zavi.livingworld.Travel.waylay(world, state, road, caravan, true);
                });
                wait = 50;
                roadStep = 9;
            }
            case 9 -> {
                LivingWorld.LOG.info("[shot] waylaid: {} foes", caravan.foes.size());
                picture(client, "road-ambush");
                wait = 20;
                roadStep = 10;
            }
            // ---- SHOT=war: an army on the road, a siege at the citadel's gate, the gate fallen with the victor's standard, refugees ----
            case 20 -> {
                server.execute(() -> {
                    zavi.livingworld.War.declare(server, state, zavi.livingworld.Faction.BRIGHTMOOR, zavi.livingworld.Faction.VALEMONT);
                    caravan = zavi.livingworld.Travel.start(state, road, zavi.livingworld.Travel.Kind.ARMY, true, zavi.livingworld.Faction.BRIGHTMOOR);
                    caravan.host = 14;
                    caravan.foe = zavi.livingworld.Faction.VALEMONT;
                    caravan.target = seat(state).key();
                    caravan.at = Math.min(road.length() - 1, 130);
                    caravan.quiet = 1 << 20;
                    over(server, 118, -3, 2.2, true, 12f);
                });
                wait = 110;
                roadStep = 21;
            }
            case 21 -> {
                LivingWorld.LOG.info("[shot] the army: shown {}, {} bodies, at step {}", caravan.shown, caravan.bodies.size(), caravan.at);
                picture(client, "war-army");
                server.execute(() -> {
                    zavi.livingworld.Travel.end(world, state, caravan);
                    zavi.livingworld.Roads.Place t = seat(state);
                    siege = zavi.livingworld.War.besiege(world, state, t, zavi.livingworld.Faction.BRIGHTMOOR, 14);
                    gate(server, t, 12, 9, 40, 22f);
                });
                wait = 160;
                roadStep = 22;
            }
            case 22 -> {
                zavi.livingworld.Roads.Place t = seat(state);
                LivingWorld.LOG.info("[shot] the siege: shown {}, {} attackers and {} defenders in the flesh, host {}, garrison {}", siege.shown, siege.attackers.size(), siege.defenders.size(), siege.host, t.garrison);
                picture(client, "war-siege");
                server.execute(() -> gate(server, t, 5, 3.5, 20, 12f));
                wait = 80;
                roadStep = 23;
            }
            case 23 -> {
                zavi.livingworld.Roads.Place t = seat(state);
                LivingWorld.LOG.info("[shot] the battle a little later: host {}, garrison {}", siege.host, t.garrison);
                picture(client, "war-battle");
                server.execute(() -> {
                    t.garrison = 0;   // the gate is carried
                    gate(server, t, 9, 7, 24, 20f);
                });
                wait = 100;
                roadStep = 24;
            }
            case 24 -> {
                zavi.livingworld.Roads.Place t = seat(state);
                LivingWorld.LOG.info("[shot] fallen: the citadel is held by {}, garrison {}, lord exiled {}; sieges left {}", t.holds().id, t.garrison, t.exiled, state.sieges.size());
                picture(client, "war-fallen");
                server.execute(() -> player(server).teleport(world, t.x - 0.5, ground + 3.2, t.gateZ() + 8.5, 160f, 8f));
                wait = 60;
                roadStep = 25;
            }
            case 25 -> {
                picture(client, "war-standard");
                zavi.livingworld.Travel.Party flight = null;
                for (zavi.livingworld.Travel.Party p : state.parties) {
                    flight = p.kind == zavi.livingworld.Travel.Kind.REFUGEES ? p : flight;
                }
                LivingWorld.LOG.info("[shot] refugees on the road: {}", flight != null);
                if (flight == null) {
                    roadStep = 99;
                    return;
                }
                caravan = flight;
                for (zavi.livingworld.Roads.Road r : state.roads) {
                    road = r.id == flight.road ? r : road;
                }
                server.execute(() -> {
                    caravan.quiet = 1 << 20;
                    boolean back = caravan.at > road.length() / 2.0;
                    caravan.at = back ? road.length() - 70 : 70;
                    over(server, back ? road.length() - 82 : 82, -3, 2.2, back, 12f);
                });
                wait = 110;
                roadStep = 26;
            }
            case 26 -> {
                LivingWorld.LOG.info("[shot] the refugees: shown {}, {} bodies, at step {}", caravan.shown, caravan.bodies.size(), caravan.at);
                picture(client, "war-refugees");
                wait = 20;
                roadStep = 99;
            }
            // ---- SHOT=legends: the six of them in a row outside the citadel's gate, then the sovereign marking the ground under an iron golem ----
            case 40 -> {
                server.execute(() -> {
                    zavi.livingworld.Roads.Place t = seat(state);
                    int z = t.gateZ() + 16, x0 = t.x - 8;
                    int i = 0;
                    for (zavi.livingworld.Legends.Legend l : zavi.livingworld.Legends.Legend.values()) {
                        zavi.livingworld.Legends.State st = zavi.livingworld.Legends.of(state, l);
                        int x = x0 + i++ * 3;
                        zavi.livingworld.Legends.vanish(world, st);
                        st.where = zavi.livingworld.Legends.State.AT_PLACE;
                        st.health = 1;
                        st.spot = new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z).asLong();
                    }
                    int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x0 + 7, z);
                    player(server).teleport(world, x0 + 8.0, y + 2.2, z - 9.5, 0f, 8f);
                });
                wait = 60;
                roadStep = 41;
            }
            case 41 -> {
                if (!posed) {   // left to themselves the hero and the sword saint go for the Horde's lord: for the picture they stand still
                    posed = true;
                    server.execute(() -> {
                        zavi.livingworld.Roads.Place t = seat(state);
                        int z = t.gateZ() + 16, x0 = t.x - 8, i = 0;
                        for (zavi.livingworld.Legends.Legend l : zavi.livingworld.Legends.Legend.values()) {
                            zavi.livingworld.Legends.State st = zavi.livingworld.Legends.of(state, l);
                            int x = x0 + i++ * 3;
                            if (st.body != null && world.getEntity(st.body) instanceof net.minecraft.entity.mob.MobEntity m) {
                                m.setTarget(null);
                                m.setAiDisabled(true);
                                m.setHealth(m.getMaxHealth());
                                m.refreshPositionAndAngles(x + 0.5, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5, 180f, 0f);
                                m.setHeadYaw(180f);
                                m.setBodyYaw(180f);
                            }
                        }
                    });
                    wait = 30;
                    return;
                }
                StringBuilder who = new StringBuilder();
                for (zavi.livingworld.Legends.Legend l : zavi.livingworld.Legends.Legend.values()) {
                    net.minecraft.entity.Entity e = zavi.livingworld.Legends.of(state, l).body == null ? null : world.getEntity(zavi.livingworld.Legends.of(state, l).body);
                    who.append(l.id).append(e == null ? " (not there) " : " at " + e.getBlockPos().toShortString() + "; ");
                }
                LivingWorld.LOG.info("[shot] the legends: {}", who);
                picture(client, "legends-row");
                server.execute(() -> {
                    zavi.livingworld.Roads.Place t = seat(state);
                    int z = t.gateZ() + 16, x0 = t.x - 8;
                    int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x0 + 3, z);
                    player(server).teleport(world, x0 + 3.5, y + 1.7, z - 4.5, 0f, 6f);
                });
                wait = 50;
                roadStep = 42;
            }
            case 42 -> {
                picture(client, "legends-left");
                server.execute(() -> {
                    zavi.livingworld.Roads.Place t = seat(state);
                    int z = t.gateZ() + 16, x0 = t.x - 8;
                    int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x0 + 12, z);
                    player(server).teleport(world, x0 + 12.5, y + 1.9, z - 5.0, 0f, 6f);
                });
                wait = 50;
                roadStep = 43;
            }
            case 43 -> {
                picture(client, "legends-right");
                server.execute(() -> {
                    // The sovereign is given an iron golem to fight, a little way off, and watched from the side.
                    zavi.livingworld.Legends.State st = zavi.livingworld.Legends.of(state, zavi.livingworld.Legends.Legend.SOVEREIGN);
                    net.minecraft.entity.Entity e = world.getEntity(st.body);
                    if (e instanceof zavi.livingworld.FolkEntity f) {
                        net.minecraft.entity.passive.IronGolemEntity golem = net.minecraft.entity.EntityType.IRON_GOLEM.create(world);
                        golem.refreshPositionAndAngles(f.getX(), f.getY(), f.getZ() + 9, 0, 0);
                        golem.setAiDisabled(true);
                        world.spawnEntity(golem);
                        f.setAiDisabled(false);
                        f.setTarget(golem);
                        player(server).teleport(world, f.getX() - 9, f.getY() + 4, f.getZ() + 6, -80f, 22f);
                    }
                });
                wait = 20;
                roadStep = 44;
            }
            case 44, 45, 46, 47, 48, 49, 50, 51 -> {   // a picture every second and a half: one of them should catch the marked ground
                zavi.livingworld.Legends.State st = zavi.livingworld.Legends.of(state, zavi.livingworld.Legends.Legend.SOVEREIGN);
                net.minecraft.entity.Entity e = st.body == null ? null : world.getEntity(st.body);
                int move = e instanceof zavi.livingworld.FolkEntity f && f.mind() != null ? f.mind().move() : -1;
                LivingWorld.LOG.info("[shot] the sovereign's move: {}", move);
                picture(client, "legends-sovereign-" + (roadStep - 43) + (move == zavi.livingworld.Legends.Mind.ORBS ? "-orbs" : ""));
                wait = move == zavi.livingworld.Legends.Mind.ORBS ? 8 : 30;
                roadStep++;
            }
            // ---- SHOT=ecology: an ancient spider brood and a young wolf pack on open ground south of the citadel ----
            case 60, 62 -> {
                boolean first = roadStep == 60;
                server.execute(() -> {
                    zavi.livingworld.Roads.Place t = seat(state);
                    int x = t.x - 90, z = t.gateZ() + (first ? 90 : 170);
                    for (int cx = (x >> 4) - 3; cx <= (x >> 4) + 3; cx++) {
                        for (int cz = (z >> 4) - 3; cz <= (z >> 4) + 3; cz++) {
                            world.getChunk(cx, cz);
                        }
                    }
                    BlockPos at = new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                    zavi.livingworld.Ecology.Territory made = zavi.livingworld.Ecology.make(state, at, first ? zavi.livingworld.Ecology.Kind.SPIDERS : zavi.livingworld.Ecology.Kind.WOLVES, first ? 2 : 0);
                    zavi.livingworld.Ecology.appear(world, state, made);
                    pack = made;
                    player(server).teleport(world, x + 0.5, at.getY() + 5.0, z - 9.5, 0f, 28f);
                });
                wait = 120;
                roadStep++;
            }
            case 61, 63 -> {
                net.minecraft.entity.Entity lead = pack.leaderBody == null ? null : world.getEntity(pack.leaderBody);
                LivingWorld.LOG.info("[shot] {} under {}: {} in the pack, leader {}", pack.title(), pack.name, pack.bodies.size(), lead == null ? "not there" : lead.getName().getString() + " at " + lead.getBlockPos().toShortString());
                picture(client, roadStep == 61 ? "ecology-spiders" : "ecology-wolves");
                if (roadStep == 61 && lead != null) {
                    server.execute(() -> player(server).teleport(world, lead.getX(), lead.getY() + 2.0, lead.getZ() - 5.0, 0f, 18f));
                    wait = 30;
                    roadStep = 64;
                } else {
                    roadStep = roadStep == 61 ? 62 : 65;
                }
            }
            case 64 -> {
                picture(client, "ecology-leader");
                roadStep = 62;
            }
            default -> client.scheduleStop();
        }
    }

    private zavi.livingworld.War.Siege siege;

    private zavi.livingworld.Roads.Place seat(zavi.livingworld.WorldState state) {
        return zavi.livingworld.Roads.nearest(state, found, 200);
    }

    /** Stands the player before a place's south gate, looking back at it. */
    private void gate(MinecraftServer server, zavi.livingworld.Roads.Place t, double aside, double up, double out, float pitch) {
        ServerWorld world = server.getOverworld();
        int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, t.x, t.gateZ() + 6);
        player(server).teleport(world, t.x + aside + 0.5, y + up, t.gateZ() + out + 0.5, yaw(-aside, -out), pitch);
    }

    private int labStep;
    private BlockPos labAt;

    /** SHOT=labyrinth: down into the real dimension (floors 1, 25 and 35, then the tenth floor's warden and its hoard), out again, a gate's shrine, a vault's ruin, and into the vault. */
    private void labyrinth(MinecraftClient client, MinecraftServer server) {
        ServerWorld over = server.getOverworld();
        int[] maze = {1, 25, 35};
        switch (labStep) {
            case 0, 2, 4 -> {
                int floor = maze[labStep / 2];
                server.execute(() -> {
                    ServerPlayerEntity p = player(server);
                    p.changeGameMode(GameMode.CREATIVE);
                    boolean ok = zavi.livingworld.Labyrinth.enter(p, zavi.livingworld.Labyrinth.floor(floor));
                    LivingWorld.LOG.info("[shot] floor {}: entered {}, now in {} at {}; {} creatures and {} chests on it; walls of {}", floor, ok, p.getWorld().getRegistryKey().getValue(), p.getBlockPos().toShortString(),
                            zavi.livingworld.Labyrinth.SPAWNED.size(), zavi.livingworld.Labyrinth.chests, zavi.livingworld.Labyrinth.stone(floor)[0].getBlock());
                });
                wait = 70;
                labStep++;
            }
            case 1, 3, 5 -> {
                picture(client, "labyrinth-floor-" + maze[labStep / 2]);
                labStep++;
            }
            case 6 -> {
                server.execute(() -> {
                    ServerPlayerEntity p = player(server);
                    zavi.livingworld.Labyrinth.enter(p, zavi.livingworld.Labyrinth.floor(10));
                    p.teleport((ServerWorld) p.getWorld(), p.getX(), p.getY() + 3, p.getZ(), 180f, 12f);
                    p.getAbilities().flying = true;
                    p.sendAbilitiesUpdate();
                });
                wait = 70;
                labStep++;
            }
            case 7 -> {
                picture(client, "labyrinth-warden");
                server.execute(() -> {
                    ServerPlayerEntity p = player(server);
                    for (net.minecraft.entity.mob.MobEntity m : ((ServerWorld) p.getWorld()).getEntitiesByClass(net.minecraft.entity.mob.MobEntity.class, zavi.livingworld.Labyrinth.floor(10).box(), e -> e.getCommandTags().contains("lw_warden"))) {
                        LivingWorld.LOG.info("[shot] the warden: {} called {}, health {}", net.minecraft.registry.Registries.ENTITY_TYPE.getId(m.getType()), m.getName().getString(), m.getMaxHealth());
                        boolean hit = m.damage(p.getDamageSources().playerAttack(p), 99999);
                        LivingWorld.LOG.info("[shot] struck: {}, alive {}", hit, m.isAlive());
                    }
                });
                wait = 40;
                labStep++;
            }
            case 8 -> {
                picture(client, "labyrinth-hoard");
                server.execute(() -> {
                    ServerPlayerEntity p = player(server);
                    zavi.livingworld.Labyrinth.Run run = zavi.livingworld.Labyrinth.run(zavi.livingworld.WorldState.of(server).labyrinth, p);
                    LivingWorld.LOG.info("[shot] after the warden: checkpoint {}, deepest {}, may start at 11: {}", run.checkpoint, run.deepest, zavi.livingworld.Labyrinth.mayStart(run, 11));
                    zavi.livingworld.Labyrinth.leave(p, "");
                    LivingWorld.LOG.info("[shot] left: now in {} at {}", p.getWorld().getRegistryKey().getValue(), p.getBlockPos().toShortString());
                });
                wait = 60;
                labStep++;
            }
            case 9, 11 -> {
                boolean gate = labStep == 9;
                server.execute(() -> {
                    ServerPlayerEntity p = player(server);
                    int x = p.getBlockX() + (gate ? 0 : 24), z = p.getBlockZ() + 14;
                    for (int cx = (x >> 4) - 2; cx <= (x >> 4) + 2; cx++) {
                        for (int cz = (z >> 4) - 2; cz <= (z >> 4) + 2; cz++) {
                            over.getChunk(cx, cz);
                        }
                    }
                    int y = over.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                    zavi.livingworld.Worldgen.raise(over, gate ? "gate" : "dungeon", x, y, z);
                    labAt = new BlockPos(x, y, z);
                    p.teleport(over, x + 0.5, y + 4.5, z + (gate ? -11.5 : 11.5), gate ? 0f : 180f, 16f);
                    p.getAbilities().flying = true;
                    p.sendAbilitiesUpdate();
                });
                wait = 80;
                labStep++;
            }
            case 10, 12 -> {
                picture(client, labStep == 10 ? "labyrinth-gate" : "labyrinth-ruin");
                if (labStep == 10) {
                    server.execute(() -> player(server).teleport(over, labAt.getX() + 0.5, labAt.getY(), labAt.getZ() - 14.0, 0f, 0f));
                    wait = 10;
                }
                labStep++;
            }
            case 13 -> {
                server.execute(() -> {
                    ServerPlayerEntity p = player(server);
                    zavi.livingworld.Labyrinth.door(p, labAt.north(2));
                    LivingWorld.LOG.info("[shot] through the vault's door: now in {} at {}; {} creatures", p.getWorld().getRegistryKey().getValue(), p.getBlockPos().toShortString(), zavi.livingworld.Labyrinth.SPAWNED.size());
                });
                wait = 70;
                labStep++;
            }
            case 14 -> {
                picture(client, "labyrinth-vault");
                labStep++;
            }
            default -> client.scheduleStop();
        }
    }

    private int vilStep;
    private final java.util.List<zavi.livingworld.VillainEntity> shown = new java.util.ArrayList<>();
    private zavi.livingworld.VillainEntity actor;

    /** SHOT=villains: in the tenth floor's hall, the twelve villains six at a time, then two of their great skills falling on an iron golem. */
    private void villains(MinecraftClient client, MinecraftServer server) {
        zavi.livingworld.Labyrinth.Spec hall = zavi.livingworld.Labyrinth.floor(10);
        double cx = hall.ox() + 16.5, z0 = hall.oz();
        zavi.livingworld.VillainEntity.Who[] all = zavi.livingworld.VillainEntity.Who.values();
        switch (vilStep) {
            case 0 -> {
                server.execute(() -> {
                    ServerPlayerEntity p = player(server);
                    p.changeGameMode(GameMode.CREATIVE);
                    zavi.livingworld.Labyrinth.enter(p, hall);
                    ServerWorld w = (ServerWorld) p.getWorld();
                    for (zavi.livingworld.VillainEntity v : w.getEntitiesByClass(zavi.livingworld.VillainEntity.class, hall.box(), e -> true)) {
                        LivingWorld.LOG.info("[shot] this hall is held by {} (health {}, attack {})", v.getName().getString(), v.getMaxHealth(), v.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE));
                        v.discard();
                    }
                    p.teleport(w, cx, 65.6, z0 + 23.5, 180f, 8f);
                    p.getAbilities().flying = true;
                    p.sendAbilitiesUpdate();
                });
                wait = 60;
                vilStep++;
            }
            case 1, 3 -> {
                int from = vilStep == 1 ? 0 : 6;
                server.execute(() -> {
                    ServerWorld w = (ServerWorld) player(server).getWorld();
                    shown.forEach(net.minecraft.entity.Entity::discard);
                    shown.clear();
                    for (int i = 0; i < 6; i++) {
                        zavi.livingworld.VillainEntity v = LivingWorld.VILLAIN.create(w);
                        v.become(all[from + i], 10);
                        v.setAiDisabled(true);
                        v.refreshPositionAndAngles(cx + (i - 2.5) * 2.5, 64, z0 + 16.5, 0f, 0f);
                        v.setHeadYaw(0f);
                        v.setBodyYaw(0f);
                        v.setCustomNameVisible(true);
                        w.spawnEntity(v);
                        shown.add(v);
                    }
                });
                wait = 50;
                vilStep++;
            }
            case 2, 4 -> {
                picture(client, vilStep == 2 ? "villains-1" : "villains-2");
                vilStep++;
            }
            case 5, 7 -> {
                zavi.livingworld.VillainEntity.Who who = vilStep == 5 ? zavi.livingworld.VillainEntity.Who.PUPPETEER : zavi.livingworld.VillainEntity.Who.PROGENITOR;
                server.execute(() -> {
                    ServerPlayerEntity p = player(server);
                    ServerWorld w = (ServerWorld) p.getWorld();
                    w.getEntitiesByClass(net.minecraft.entity.mob.MobEntity.class, hall.box(), e -> true).forEach(net.minecraft.entity.Entity::discard);
                    shown.clear();
                    zavi.livingworld.VillainEntity v = LivingWorld.VILLAIN.create(w);
                    v.become(who, 10);
                    v.setAiDisabled(true);
                    v.refreshPositionAndAngles(cx, 64, z0 + 10.5, 0f, 0f);
                    w.spawnEntity(v);
                    net.minecraft.entity.passive.IronGolemEntity golem = net.minecraft.entity.EntityType.IRON_GOLEM.create(w);
                    golem.setAiDisabled(true);
                    golem.refreshPositionAndAngles(cx, 64, z0 + 17.5, 180f, 0f);
                    w.spawnEntity(golem);
                    v.great(golem);
                    v.say("ult");
                    actor = v;
                    p.teleport(w, cx, 69.5, z0 + 27.5, 180f, 38f);
                });
                wait = vilStep == 5 ? 46 : 34;
                vilStep++;
            }
            case 6, 8 -> {
                picture(client, vilStep == 6 ? "villains-threads" : "villains-thorns");
                vilStep++;
            }
            default -> client.scheduleStop();
        }
    }

    private int wildStep;

    private void lookAt(MinecraftServer server, double cx, double cy, double cz, double tx, double ty, double tz) {
        double dx = tx - cx, dy = ty - cy, dz = tz - cz;
        float yaw = (float) (Math.atan2(-dx, dz) * 180 / Math.PI), pitch = (float) (-Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * 180 / Math.PI);
        player(server).teleport(server.getOverworld(), cx, cy - 1.62, cz, yaw, pitch);
    }

    /** SHOT=wild: each wild creature of 1.8.0 alone on a stone floor in the sky, from the front quarter and from the side, then two skills being drawn. */
    private void wild(MinecraftClient client, MinecraftServer server) {
        zavi.livingworld.WildEntity.Kind[] all = zavi.livingworld.WildEntity.Kind.values();
        double X = 24.5, Z = 24.5;
        if (wildStep == 0) {
            server.execute(() -> {
                ServerPlayerEntity p = player(server);
                p.changeGameMode(GameMode.CREATIVE);
                p.teleport(server.getOverworld(), X, 203, Z + 6, 180f, 10f);
                p.getAbilities().flying = true;
                p.sendAbilitiesUpdate();
            });
            wait = 100;
            wildStep++;
            return;
        }
        if (wildStep == 1) {
            server.execute(() -> {
                ServerWorld w = server.getOverworld();
                for (int x = 2; x <= 46; x++) {
                    for (int z = 2; z <= 46; z++) {
                        w.setBlockState(new BlockPos(x, 199, z), net.minecraft.block.Blocks.SMOOTH_STONE.getDefaultState());
                    }
                }
                w.getEntitiesByClass(net.minecraft.entity.mob.MobEntity.class, new net.minecraft.util.math.Box(-20, 190, -20, 70, 230, 70), e -> true).forEach(net.minecraft.entity.Entity::discard);   // (left by an earlier run)
            });
            wait = 60;
            wildStep++;
            return;
        }
        int n = (wildStep - 2) / 4, phase = (wildStep - 2) % 4;
        if (n >= all.length) {
            int extra = wildStep - 2 - all.length * 4;
            if (extra == 0 || extra == 2) {
                String who = extra == 0 ? "rime_drake" : "hollow_magus";
                zavi.livingworld.WildEntity.Skill skill = extra == 0 ? zavi.livingworld.WildEntity.Skill.BREATH : zavi.livingworld.WildEntity.Skill.NOVA;
                server.execute(() -> {
                    ServerWorld w = server.getOverworld();
                    wildShown.forEach(net.minecraft.entity.Entity::discard);
                    wildShown.clear();
                    zavi.livingworld.WildEntity e = zavi.livingworld.WildEntity.TYPES.get(zavi.livingworld.WildEntity.Kind.of(who)).create(w);
                    e.setAiDisabled(true);
                    e.refreshPositionAndAngles(X, 200, Z - 5, 0f, 0f);
                    w.spawnEntity(e);
                    net.minecraft.entity.passive.IronGolemEntity golem = net.minecraft.entity.EntityType.IRON_GOLEM.create(w);
                    golem.setAiDisabled(true);
                    golem.refreshPositionAndAngles(X, 200, Z + 2, 180f, 0f);
                    w.spawnEntity(golem);
                    wildShown.add(e);
                    wildShown.add(golem);
                    golem.setPersistent();
                    e.cast(skill, golem);
                    wildActor = e;
                    lookAt(server, X + 9, 208, Z + 9, X, 200.5, Z - 1);
                });
                wait = 22;
            } else if (extra == 1 || extra == 3) {
                picture(client, extra == 1 ? "wild-breath" : "wild-nova");
                wait = 10;
            } else if (extra == 4) {   // do they come by themselves? A night far from where the world began, and a count.
                server.execute(() -> {
                    ServerWorld w = server.getOverworld();
                    wildShown.forEach(net.minecraft.entity.Entity::discard);
                    wildActor = null;
                    server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
                    w.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(true, server);
                    w.setTimeOfDay(18000);
                    w.getChunk(1500 >> 4, 1500 >> 4);
                    int y = w.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, 1500, 1500);
                    ServerPlayerEntity p = player(server);
                    p.getAbilities().flying = false;
                    p.sendAbilitiesUpdate();
                    p.teleport(w, 1500.5, y + 1, 1500.5, 0f, 0f);
                    LivingWorld.LOG.info("[shot] night at 1500, {}, 1500 in {}", y, w.getBiome(new BlockPos(1500, y, 1500)).getKey().map(k -> k.getValue().toString()).orElse("?"));
                });
                wait = 1500;
            } else if (extra == 5 || extra == 6) {
                server.execute(() -> {
                    ServerWorld w = server.getOverworld();
                    java.util.Map<String, Integer> count = new java.util.TreeMap<>();
                    int other = 0;
                    for (net.minecraft.entity.Entity e : w.iterateEntities()) {
                        if (e instanceof zavi.livingworld.WildEntity wild) {
                            count.merge(wild.kind().id, 1, Integer::sum);
                        } else if (e instanceof net.minecraft.entity.mob.Monster) {
                            other++;
                        }
                    }
                    LivingWorld.LOG.info("[shot] after a while of night: wild creatures {}, other monsters {}", count, other);
                    w.setTimeOfDay(6000);
                });
                wait = extra == 5 ? 900 : 5;
            } else {
                client.scheduleStop();
            }
            wildStep++;
            return;
        }
        zavi.livingworld.WildEntity.Kind k = all[n];
        double far = 1.4 + Math.max(k.width * 1.7, k.height) * 1.25, lift = k.fly ? 1.0 : 0, mid = 200 + lift + k.height * 0.5;
        switch (phase) {
            case 0 -> {
                server.execute(() -> {
                    ServerWorld w = server.getOverworld();
                    wildShown.forEach(net.minecraft.entity.Entity::discard);
                    wildShown.clear();
                    zavi.livingworld.WildEntity e = zavi.livingworld.WildEntity.TYPES.get(k).create(w);
                    e.setAiDisabled(true);
                    e.setSilent(true);
                    e.refreshPositionAndAngles(X, 200 + lift, Z, 0f, 0f);
                    e.setHeadYaw(0f);
                    e.setBodyYaw(0f);
                    w.spawnEntity(e);
                    wildShown.add(e);
                    lookAt(server, X + far * 0.55, mid + far * 0.22, Z + far * 0.85, X, mid, Z);
                });
                wait = 30;
            }
            case 1 -> {
                picture(client, String.format("wild-%02d-%s-front", n + 1, k.id));
                server.execute(() -> lookAt(server, X + far * 1.05, mid + far * 0.1, Z - far * 0.1, X, mid, Z));
                wait = 20;
            }
            case 2 -> {
                picture(client, String.format("wild-%02d-%s-side", n + 1, k.id));
                server.execute(() -> lookAt(server, X + 0.01, mid + far * 1.1, Z + far * 0.35, X, mid, Z));
                wait = 20;
            }
            default -> picture(client, String.format("wild-%02d-%s-top", n + 1, k.id));
        }
        wildStep++;
    }

    private zavi.livingworld.WildEntity wildActor;
    private final java.util.List<net.minecraft.entity.Entity> wildShown = new java.util.ArrayList<>();

    private void picture(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(), message -> { });
    }
}
