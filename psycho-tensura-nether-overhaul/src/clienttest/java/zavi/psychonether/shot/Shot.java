package zavi.psychonether.shot;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import zavi.psychonether.DemonEntity;
import zavi.psychonether.PsychoNether;
import zavi.psychonether.Rank;

import java.util.ArrayList;
import java.util.List;

/**
 * Not part of the mod that is shipped. Run with "gradle runClientShot"
 * (under xvfb-run where there is no screen): it opens the world "shot" and
 * saves pictures into build/clientshot/screenshots. By default the demons
 * standing in a row and the Primordial's skills; with SHOT=land, the three
 * biomes, a Demon Tower and an Abyssal Sanctum in the Nether.
 */
public class Shot implements ClientModInitializer {
    private int ticks, inWorld;
    private BlockPos floor;
    private DemonEntity boss;
    private LivingEntity victim;
    private final List<DemonEntity> row = new ArrayList<>();
    private BlockPos tower, sanctum;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (boss != null && boss.isAlive() && victim != null) {
                boss.setTarget(victim);
                boss.tickSkillsForTest();
            }
        });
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
        if ("town".equals(System.getenv("SHOT"))) {
            town(client, server);
            return;
        }
        if ("castle".equals(System.getenv("SHOT"))) {
            castles(client, server);
            return;
        }
        if ("land".equals(System.getenv("SHOT"))) {
            land(client, server);
            return;
        }
        if ("jester".equals(System.getenv("SHOT"))) {
            jesters(client, server);
            return;
        }
        if ("new".equals(System.getenv("SHOT"))) {
            newcomers(client, server);
            return;
        }
        if ("beast".equals(System.getenv("SHOT"))) {
            beasts(client, server);
            return;
        }
        if ("faction".equals(System.getenv("SHOT"))) {
            switch (inWorld) {
                case 20 -> server.execute(() -> factions(server));
                case 40 -> server.execute(() -> stand(server, 0, 13, 6f));
                case 140 -> picture(client, "factions");
                case 145 -> server.execute(() -> stand(server, -6, 6, 4f));
                case 200 -> picture(client, "factions-left");
                case 205 -> server.execute(() -> stand(server, 6, 6, 4f));
                case 260 -> picture(client, "factions-right");
                case 280 -> client.scheduleStop();
                default -> { }
            }
            return;
        }
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 40 -> server.execute(() -> stand(server, 0, 24, -3f));
            case 120 -> picture(client, "row-day");
            case 125 -> server.execute(() -> server.getOverworld().setTimeOfDay(18000));
            case 190 -> picture(client, "row-night");
            case 195 -> server.execute(() -> stand(server, -14, 9, -4f));
            case 250 -> picture(client, "row-small-ones");
            case 255 -> server.execute(() -> stand(server, 14, 10, -8f));
            case 310 -> picture(client, "row-big-ones");
            case 315 -> server.execute(() -> fight(server));
            case 320 -> server.execute(() -> stand(server, 56, 16, -2f));
            case 330 -> server.execute(() -> boss.begin(DemonEntity.Cast.CANNON));
            case 362 -> picture(client, "skill-cannon-aim");
            case 372 -> picture(client, "skill-cannon-fire");
            case 400 -> server.execute(() -> boss.begin(DemonEntity.Cast.LIGHTNING));
            case 418 -> picture(client, "skill-lightning-mark");
            case 424 -> picture(client, "skill-lightning-strike");
            case 450 -> server.execute(() -> boss.begin(DemonEntity.Cast.HELLFIRE));
            case 480 -> picture(client, "skill-hellfire");
            case 520 -> server.execute(() -> boss.begin(DemonEntity.Cast.SUMMON));
            case 560 -> picture(client, "skill-summon");
            case 570 -> server.execute(() -> zavi.psychonether.Bolts.fire(boss, boss.getEyePos(), victim.getPos().add(0, 1.5, 0), 1f));
            case 576 -> picture(client, "skill-black-flame");
            case 600 -> client.scheduleStop();
            default -> { }
        }
    }

    private ServerPlayerEntity player(MinecraftServer server) {
        return server.getPlayerManager().getPlayerList().get(0);
    }

    private void setUp(MinecraftServer server) {
        ServerPlayerEntity player = player(server);
        ServerWorld world = server.getOverworld();
        world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
        world.getGameRules().get(GameRules.DO_WEATHER_CYCLE).set(false, server);
        world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
        world.setWeather(100000, 0, false, false);
        world.setTimeOfDay(6000);
        player.changeGameMode(GameMode.CREATIVE);
        floor = new BlockPos(player.getBlockX(), 120, player.getBlockZ());
        for (int x = -75; x <= 75; x++) {
            for (int z = -30; z <= 30; z++) {
                world.setBlockState(floor.add(x, 0, z), ((x + z) & 1) == 0 ? Blocks.SMOOTH_STONE.getDefaultState() : Blocks.STONE.getDefaultState());
            }
        }
        double x = -25;
        for (Rank rank : Rank.values()) {
            DemonEntity d = PsychoNether.type(rank).create(world);
            d.refreshPositionAndAngles(floor.getX() + 0.5 + x, floor.getY() + 1, floor.getZ() + 0.5, 0, 0);
            d.setAiDisabled(true);
            d.setPersistent();
            d.headYaw = 0;
            d.bodyYaw = 0;
            world.spawnEntity(d);
            row.add(d);
            x += 2.2 + rank.width * 1.6;
        }
    }

    private zavi.psychonether.CalamityEntity calamity;
    private final java.util.List<zavi.psychonether.HellfangEntity> wolves = new java.util.ArrayList<>();
    private final java.util.List<zavi.psychonether.ReaverEntity> reavers = new java.util.ArrayList<>();

    private void from(MinecraftServer server, double east, double up, double back, float yaw, float pitch) {
        player(server).teleport(server.getOverworld(), floor.getX() + 0.5 + east, floor.getY() + 1 + up, floor.getZ() + 0.5 + back, yaw, pitch);
    }

    private void pose(MinecraftServer server, zavi.psychonether.CalamityEntity.Move move, double up) {
        server.execute(() -> {
            calamity.refreshPositionAndAngles(floor.getX() + 0.5, floor.getY() + 1 + up, floor.getZ() - 13.5, 0, 0);
            calamity.show(move);
        });
    }

    /** SHOT=beast: the Calamity Dragon in each of its poses, with an iron golem beside it for size; then Hellfangs and Sky Reavers. */
    // ---- SHOT=jester: the Moonmask Jester's two forms, front and side-on, and some of their moves ----
    private void jesters(MinecraftClient client, MinecraftServer server) {
        switch (inWorld) {
            case 20 -> server.execute(() -> {
                ServerPlayerEntity player = player(server);
                ServerWorld world = server.getOverworld();
                world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
                world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
                world.setWeather(100000, 0, false, false);
                world.setTimeOfDay(6000);
                player.changeGameMode(GameMode.CREATIVE);
                floor = new BlockPos(player.getBlockX(), 140, player.getBlockZ());
                for (int x = -30; x <= 30; x++) {
                    for (int z = -30; z <= 30; z++) {
                        world.setBlockState(floor.add(x, 0, z), ((x + z) & 1) == 0 ? Blocks.SMOOTH_STONE.getDefaultState() : Blocks.STONE.getDefaultState());
                    }
                }
                var A = zavi.psychonether.JesterEntity.Act.class;
                var acts = new zavi.psychonether.JesterEntity.Act[]{zavi.psychonether.JesterEntity.Act.NONE, zavi.psychonether.JesterEntity.Act.NONE, zavi.psychonether.JesterEntity.Act.GRASP,
                        zavi.psychonether.JesterEntity.Act.NONE, zavi.psychonether.JesterEntity.Act.NONE, zavi.psychonether.JesterEntity.Act.GUARD};
                for (int i = 0; i < 6; i++) {
                    var jester = PsychoNether.JESTER.create(world);
                    jester.refreshPositionAndAngles(floor.getX() + 0.5 - 15 + i * 6, floor.getY() + 1, floor.getZ() - 5.5, i % 3 == 1 ? 90 : 0, 0);
                    jester.setForm(i < 3 ? zavi.psychonether.JesterEntity.Form.PHANTOM : zavi.psychonether.JesterEntity.Form.ARMED);
                    jester.setAiDisabled(true);
                    jester.setPersistent();
                    jester.headYaw = jester.bodyYaw = jester.getYaw();
                    jester.show(acts[i]);
                    world.spawnEntity(jester);
                }
            });
            case 40 -> server.execute(() -> from(server, 0, 0, 9, 180f, -8f));
            case 130 -> picture(client, "jester-wide");
            case 132 -> server.execute(() -> from(server, -12, 0, 1, 180f, -12f));
            case 170 -> picture(client, "jester-phantom");
            case 172 -> server.execute(() -> from(server, 6, 0, 1, 180f, -12f));
            case 210 -> picture(client, "jester-armed");
            case 212 -> server.execute(() -> {
                server.getOverworld().setTimeOfDay(18000);
                from(server, -6, 0, 5, 180f, -10f);
            });
            case 270 -> picture(client, "jester-night");
            case 290 -> client.scheduleStop();
            default -> { }
        }
    }

    // ---- SHOT=new: the Inferno Tyrant in three poses (front, side-on, casting) and the three kinds of ooze ----
    private void newcomers(MinecraftClient client, MinecraftServer server) {
        switch (inWorld) {
            case 20 -> server.execute(() -> {
                ServerPlayerEntity player = player(server);
                ServerWorld world = server.getOverworld();
                world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
                world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
                world.setWeather(100000, 0, false, false);
                world.setTimeOfDay(6000);
                player.changeGameMode(GameMode.CREATIVE);
                floor = new BlockPos(player.getBlockX(), 120, player.getBlockZ());
                for (int x = -30; x <= 30; x++) {
                    for (int z = -30; z <= 30; z++) {
                        world.setBlockState(floor.add(x, 0, z), ((x + z) & 1) == 0 ? Blocks.SMOOTH_STONE.getDefaultState() : Blocks.STONE.getDefaultState());
                    }
                }
                var poses = new zavi.psychonether.TyrantEntity.Act[]{zavi.psychonether.TyrantEntity.Act.METEOR, zavi.psychonether.TyrantEntity.Act.NONE, zavi.psychonether.TyrantEntity.Act.NONE,
                        zavi.psychonether.TyrantEntity.Act.NOVA};
                for (int i = 0; i < 4; i++) {
                    var tyrant = PsychoNether.TYRANT.create(world);
                    tyrant.refreshPositionAndAngles(floor.getX() + 0.5 - 13.5 + i * 9, floor.getY() + 1, floor.getZ() - 11.5, i == 2 ? 90 : 0, 0);
                    tyrant.setAiDisabled(true);
                    tyrant.setPersistent();
                    tyrant.headYaw = tyrant.bodyYaw = tyrant.getYaw();
                    tyrant.show(poses[i]);
                    world.spawnEntity(tyrant);
                }
                var kinds = zavi.psychonether.OozeEntity.Kind.values();
                var acts = new zavi.psychonether.OozeEntity.Act[]{zavi.psychonether.OozeEntity.Act.NONE, zavi.psychonether.OozeEntity.Act.NONE, zavi.psychonether.OozeEntity.Act.NONE,
                        zavi.psychonether.OozeEntity.Act.NONE, zavi.psychonether.OozeEntity.Act.SLAM};
                for (int i = 0; i < 5; i++) {
                    var ooze = PsychoNether.OOZE.create(world);
                    ooze.refreshPositionAndAngles(floor.getX() + 0.5 - 6 + i * 3, floor.getY() + 1, floor.getZ() - 2.5, i == 3 ? 90 : 0, 0);
                    ooze.setKind(kinds[i < 3 ? i : i == 3 ? 1 : 2]);
                    ooze.setAiDisabled(true);
                    ooze.setPersistent();
                    ooze.headYaw = ooze.bodyYaw = ooze.getYaw();
                    world.spawnEntity(ooze);
                    if (acts[i] != zavi.psychonether.OozeEntity.Act.NONE) {
                        ooze.begin(acts[i]);
                    }
                }
            });
            case 40 -> server.execute(() -> from(server, 0, 0, 9, 180f, -14f));
            case 130 -> picture(client, "new-wide");
            case 132 -> server.execute(() -> from(server, 0, 0, 3, 180f, 0f));
            case 170 -> picture(client, "new-oozes");
            case 172 -> server.execute(() -> from(server, 0, 0, -2, 180f, -22f));
            case 210 -> picture(client, "new-tyrants");
            case 212 -> server.execute(() -> from(server, -4.5, 0, -6, 180f, -40f));
            case 250 -> picture(client, "new-tyrant-close");
            case 252 -> server.execute(() -> {
                server.getOverworld().setTimeOfDay(18000);
                from(server, 0, 0, 5, 180f, -14f);
            });
            case 310 -> picture(client, "new-night");
            case 330 -> client.scheduleStop();
            default -> { }
        }
    }

    private void beasts(MinecraftClient client, MinecraftServer server) {
        var M = zavi.psychonether.CalamityEntity.Move.class;
        switch (inWorld) {
            case 20 -> server.execute(() -> {
                ServerPlayerEntity player = player(server);
                ServerWorld world = server.getOverworld();
                world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
                world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
                world.setWeather(100000, 0, false, false);
                world.setTimeOfDay(6000);
                player.changeGameMode(GameMode.CREATIVE);
                floor = new BlockPos(player.getBlockX(), 120, player.getBlockZ());
                for (int x = -45; x <= 45; x++) {
                    for (int z = -45; z <= 45; z++) {
                        world.setBlockState(floor.add(x, 0, z), ((x + z) & 1) == 0 ? Blocks.SMOOTH_STONE.getDefaultState() : Blocks.STONE.getDefaultState());
                    }
                }
                calamity = PsychoNether.CALAMITY.create(world);
                calamity.refreshPositionAndAngles(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() - 13.5, 0, 0);
                calamity.setAiDisabled(true);
                calamity.setPersistent();
                calamity.show(zavi.psychonether.CalamityEntity.Move.GROUND);
                world.spawnEntity(calamity);
                var golem = EntityType.IRON_GOLEM.create(world);
                golem.refreshPositionAndAngles(floor.getX() + 10.5, floor.getY() + 1, floor.getZ() - 6.5, 0, 0);
                golem.setAiDisabled(true);
                world.spawnEntity(golem);
                var acts = zavi.psychonether.HellfangEntity.Act.values();
                for (int i = 0; i < 5; i++) {
                    var wolf = PsychoNether.HELLFANG.create(world);
                    wolf.refreshPositionAndAngles(floor.getX() - 7.5 + i * 3.75, floor.getY() + 1, floor.getZ() + 30.5, i == 4 ? 0 : 90, 0);
                    wolf.setAiDisabled(true);
                    wolf.setPersistent();
                    wolf.headYaw = wolf.bodyYaw = wolf.getYaw();
                    wolf.begin(new zavi.psychonether.HellfangEntity.Act[]{acts[0], acts[1], acts[3], acts[5], acts[0]}[i]);
                    world.spawnEntity(wolf);
                    wolves.add(wolf);
                }
                var does = zavi.psychonether.ReaverEntity.Act.values();
                for (int i = 0; i < 3; i++) {
                    var reaver = PsychoNether.REAVER.create(world);
                    reaver.refreshPositionAndAngles(floor.getX() - 10.5 + i * 10, floor.getY() + 5, floor.getZ() + 26.5, i == 2 ? 0 : 90, 0);
                    reaver.setAiDisabled(true);
                    reaver.setPersistent();
                    reaver.headYaw = reaver.bodyYaw = reaver.getYaw();
                    reaver.begin(does[i == 1 ? 1 : i == 2 ? 3 : 0]);
                    world.spawnEntity(reaver);
                    reavers.add(reaver);
                }
            });
            case 40 -> server.execute(() -> from(server, 0, 3, 16, 180f, 0f));
            case 130 -> picture(client, "calamity-ground");
            case 132 -> server.execute(() -> from(server, 9, 9, 7, 140f, -8f));
            case 160 -> picture(client, "calamity-head");
            case 162 -> server.execute(() -> from(server, 30, 4, -13, 90f, 0f));
            case 190 -> picture(client, "calamity-ground-side");
            case 192 -> pose(server, zavi.psychonether.CalamityEntity.Move.ROAR, 0);
            case 240 -> picture(client, "calamity-roar-side");
            case 242 -> server.execute(() -> from(server, 14, 3, 14, 150f, -5f));
            case 290 -> picture(client, "calamity-roar");
            case 292 -> pose(server, zavi.psychonether.CalamityEntity.Move.REST, 0);
            case 340 -> picture(client, "calamity-rest");
            case 342 -> pose(server, zavi.psychonether.CalamityEntity.Move.GALE, 0);
            case 390 -> picture(client, "calamity-gale");
            case 392 -> pose(server, zavi.psychonether.CalamityEntity.Move.TAIL, 0);
            case 440 -> picture(client, "calamity-tail");
            case 442 -> pose(server, zavi.psychonether.CalamityEntity.Move.CIRCLE, 9);
            case 444 -> server.execute(() -> from(server, 16, 2, 18, 150f, -22f));
            case 500 -> picture(client, "calamity-fly");
            case 502 -> pose(server, zavi.psychonether.CalamityEntity.Move.BREATH, 9);
            case 550 -> picture(client, "calamity-breath");
            case 552 -> pose(server, zavi.psychonether.CalamityEntity.Move.CRASH, 9);
            case 600 -> picture(client, "calamity-crash");
            case 602 -> server.execute(() -> from(server, 30, 12, -13, 90f, 10f));
            case 650 -> picture(client, "calamity-crash-side");
            case 652 -> pose(server, zavi.psychonether.CalamityEntity.Move.CIRCLE, 9);
            case 700 -> picture(client, "calamity-fly-side");
            case 702 -> server.execute(() -> from(server, 0, 1, 39, 180f, 0f));
            case 760 -> picture(client, "wolves-and-reavers");
            case 762 -> server.execute(() -> from(server, 0, 0.6, 38, 180f, 2f));
            case 820 -> picture(client, "wolves");
            case 822 -> server.execute(() -> from(server, 5.5, 0.3, 34.2, 207f, 0f));
            case 850 -> picture(client, "wolf-close");
            case 852 -> server.execute(() -> from(server, 0, 5, 40, 180f, -3f));
            case 880 -> picture(client, "reavers");
            case 882 -> server.execute(() -> from(server, 7, 4.6, 32.5, 202f, 0f));
            case 910 -> picture(client, "reaver-close");
            case 912 -> server.execute(() -> from(server, 12, 5, 27.5, 90f, 5f));
            case 940 -> picture(client, "reavers-side");
            // And awake: set on a golem that cannot be hurt, to see its fire.
            case 942 -> server.execute(() -> {
                ServerWorld world = server.getOverworld();
                var golem = EntityType.IRON_GOLEM.create(world);
                golem.refreshPositionAndAngles(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 6.5, 0, 0);
                golem.setAiDisabled(true);
                golem.setInvulnerable(true);
                world.spawnEntity(golem);
                calamity.refreshPositionAndAngles(floor.getX() + 0.5, floor.getY() + 10, floor.getZ() - 13.5, 0, 0);
                calamity.setAiDisabled(false);
                calamity.hunt(golem);
                calamity.begin(zavi.psychonether.CalamityEntity.Move.CIRCLE);
                calamity.begin(zavi.psychonether.CalamityEntity.Move.BEAM);
                from(server, 30, 5, -3, 90f, 0f);
            });
            case 980 -> picture(client, "fight-beam-gathering");
            case 1012 -> picture(client, "fight-beam");
            case 1030 -> picture(client, "fight-beam-2");
            case 1050 -> server.execute(() -> calamity.begin(zavi.psychonether.CalamityEntity.Move.BREATH));
            case 1100 -> picture(client, "fight-breath");
            case 1160 -> server.execute(() -> calamity.begin(zavi.psychonether.CalamityEntity.Move.STARFALL));
            case 1215 -> picture(client, "fight-starfall");
            case 1275 -> server.execute(() -> calamity.begin(zavi.psychonether.CalamityEntity.Move.CRASH));
            case 1305 -> picture(client, "fight-crash-mark");
            case 1345 -> picture(client, "fight-crash-landed");
            case 1400 -> picture(client, "fight-on-foot");
            case 1420 -> client.scheduleStop();
            default -> { }
        }
    }

    /** SHOT=faction: four ranks in rows, unsworn on the left and then one column for each of the seven colours. */
    private void factions(MinecraftServer server) {
        ServerPlayerEntity player = player(server);
        ServerWorld world = server.getOverworld();
        world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
        world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
        world.setWeather(100000, 0, false, false);
        world.setTimeOfDay(6000);
        player.changeGameMode(GameMode.CREATIVE);
        floor = new BlockPos(player.getBlockX(), 120, player.getBlockZ());
        for (int x = -20; x <= 20; x++) {
            for (int z = -16; z <= 16; z++) {
                world.setBlockState(floor.add(x, 0, z), ((x + z) & 1) == 0 ? Blocks.SMOOTH_STONE.getDefaultState() : Blocks.STONE.getDefaultState());
            }
        }
        Rank[] ranks = {Rank.IMP, Rank.SHADE, Rank.LESSER, Rank.GREATER};
        for (int f = 0; f <= 7; f++) {
            for (int r = 0; r < ranks.length; r++) {
                DemonEntity d = PsychoNether.type(ranks[r]).create(world);
                d.refreshPositionAndAngles(floor.getX() + 0.5 + (f - 3.5) * 3, floor.getY() + 1, floor.getZ() + 0.5 - r * 3, 0, 0);
                d.setAiDisabled(true);
                d.setPersistent();
                d.setFaction(f);
                d.headYaw = 0;
                d.bodyYaw = 0;
                world.spawnEntity(d);
            }
        }
    }

    /** The Primordial and something for it to aim at, off to one side of the row. */
    private void fight(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        boss = PsychoNether.type(Rank.PRIMORDIAL).create(world);
        boss.refreshPositionAndAngles(floor.getX() + 50.5, floor.getY() + 1, floor.getZ() + 0.5, -90, 0);
        boss.setAiDisabled(true);
        world.spawnEntity(boss);
        victim = EntityType.IRON_GOLEM.create(world);
        victim.refreshPositionAndAngles(floor.getX() + 62.5, floor.getY() + 1, floor.getZ() + 0.5, 90, 0);
        ((net.minecraft.entity.mob.MobEntity) victim).setAiDisabled(true);
        victim.setInvulnerable(true);
        world.spawnEntity(victim);
    }

    private void stand(MinecraftServer server, double east, double back, float pitch) {
        player(server).teleport(server.getOverworld(), floor.getX() + 0.5 + east, floor.getY() + 1, floor.getZ() + 0.5 + back, 180f, pitch);
    }

    // ---- SHOT=land ----

    private static final String[] BIOMES = {"abyssal_wastes", "aura_hollows", "fallen_boneyard"};

    private void land(MinecraftClient client, MinecraftServer server) {
        if (inWorld == 20) {
            server.execute(() -> {
                player(server).changeGameMode(GameMode.SPECTATOR);
                server.getOverworld().getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
            });
        }
        for (int i = 0; i < BIOMES.length; i++) {
            int at = 40 + i * 420, n = i;
            if (inWorld == at) {
                server.execute(() -> toBiome(server, BIOMES[n]));
            } else if (inWorld == at + 200) {
                picture(client, "land-" + BIOMES[n] + "-1");
                server.execute(() -> turn(server, 120f));
            } else if (inWorld == at + 300) {
                picture(client, "land-" + BIOMES[n] + "-2");
                server.execute(() -> turn(server, 120f));
            } else if (inWorld == at + 400) {
                picture(client, "land-" + BIOMES[n] + "-3");
            }
        }
        int t = 40 + BIOMES.length * 420;
        if (inWorld == t) {
            server.execute(() -> build(server));
        } else if (inWorld == t + 20) {
            server.execute(() -> look(server, tower.add(0, 12, 26), 180f, -18f));
        } else if (inWorld == t + 220) {
            picture(client, "tower-outside");
            server.execute(() -> look(server, tower.add(0, zavi.psychonether.Worldgen.Tower.TOP + 2, 6), 180f, 8f));
        } else if (inWorld == t + 320) {
            picture(client, "tower-roof");
            server.execute(() -> look(server, tower.add(0, 9, 4), 180f, 20f));
        } else if (inWorld == t + 420) {
            picture(client, "tower-inside");
            server.execute(() -> look(server, sanctum.add(0, 4, 6), 180f, 22f));
        } else if (inWorld == t + 620) {
            picture(client, "sanctum-altar");
            server.execute(() -> look(server, sanctum.add(-15, 3, 5), 180f, 10f));
        } else if (inWorld == t + 720) {
            picture(client, "sanctum-entrance");
            server.execute(() -> look(server, sanctum.add(-15, zavi.psychonether.Worldgen.Sanctum.DEPTH + 3, 7), 180f, 20f));
        } else if (inWorld == t + 820) {
            picture(client, "sanctum-gate");
        } else if (inWorld == t + 840) {
            client.scheduleStop();
        }
    }

    private BlockPos capital, roost;
    private static final int CASTLES = 12;
    private final BlockPos[] castles = new BlockPos[CASTLES];
    private final zavi.psychonether.Worldgen.Castle.Plan[] plans = new zavi.psychonether.Worldgen.Castle.Plan[CASTLES];
    private volatile int built;
    private static final String[] COLOURS = {"violet", "verdant", "azure", "amber", "pearl", "onyx", "crimson"};

    /** Looks at a castle from a spot in its own terms (so from over its gate, whichever way it is turned). */
    private void view(MinecraftServer server, int i, int dx, int up, int dz, float pitch) {
        int[] w = plans[i].at(dx, dz);
        look(server, castles[i].add(w[0], up, w[1]), 180f + 90f * plans[i].rot, pitch);
    }

    /** SHOT=castle: twelve castles (every colour, and five of them twice), each from over its gate; then a hall and a yard. */
    private void castles(MinecraftClient client, MinecraftServer server) {
        if (inWorld == 20) {
            server.execute(() -> {
                player(server).changeGameMode(GameMode.SPECTATOR);
                server.getOverworld().getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
                ServerWorld nether = server.getWorld(World.NETHER);
                var source = server.getCommandSource().withWorld(nether).withSilent();
                for (int i = 0; i < CASTLES; i++) {
                    Rank lord = Rank.COLOURS[i % 7];
                    for (int n = 0; n < 8 && castles[i] == null; n++) {
                        int x = 7000 + i * 320, z = 7000 + n * 320;
                        if (place(server, source, "castle_" + COLOURS[i % 7], x, z)) {
                            var all = nether.getEntitiesByClass(DemonEntity.class, new Box(x - 40, 0, z - 40, x + 56, 256, z + 56), d -> true);
                            all.forEach(d -> d.setAiDisabled(true));
                            castles[i] = new BlockPos((x >> 4 << 4) + 8, all.stream().filter(d -> d.rank == lord).findFirst().get().getBlockY(), (z >> 4 << 4) + 8);
                            plans[i] = zavi.psychonether.Worldgen.Castle.last;
                        }
                    }
                    var q = plans[i];
                    System.out.println("[castle] " + i + " " + COLOURS[i % 7] + " " + castles[i] + " half " + q.half + " rot " + q.rot + " ox " + q.ox + " kx " + q.kx + " storeys " + q.storeys
                            + " crown " + q.crown + (q.chapel ? " chapel" : "") + (q.barracks ? " barracks" : "") + (q.dungeon ? " dungeon" : "") + (q.ruined ? " RUIN" : ""));
                }
                view(server, 0, plans[0].ox, 22, plans[0].half + 2, 32f);
                built = inWorld;
            });
            return;
        }
        if (built == 0) {
            return;
        }
        int n = (inWorld - built) / 110, at = (inWorld - built) % 110;
        if (n >= CASTLES + 2) {
            client.scheduleStop();
        } else if (at == 100) {
            picture(client, n < CASTLES ? "castle-" + (n < 10 ? "0" : "") + n + "-" + COLOURS[n % 7] : n == CASTLES ? "castle-hall" : "castle-yard");
            server.execute(() -> {
                if (n < CASTLES - 1) {
                    view(server, n + 1, plans[n + 1].ox, 22, plans[n + 1].half + 2, 32f);
                } else if (n == CASTLES - 1) {
                    view(server, 4, plans[4].ox, 3, plans[4].z1 - 2, 5f);      // inside the pearl castle's hall, looking up it at the throne
                } else {
                    view(server, 6, plans[6].ox, 4, plans[6].half - 6, 12f);  // in the crimson castle's yard, looking at the keep
                }
            });
        }
    }

    /** SHOT=town: the Infernal Capital and its people, and a Dragon's Roost with its dragon. */
    private void town(MinecraftClient client, MinecraftServer server) {
        switch (inWorld) {
            case 20 -> server.execute(() -> {
                player(server).changeGameMode(GameMode.SPECTATOR);
                server.getOverworld().getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
                ServerWorld nether = server.getWorld(World.NETHER);
                var source = server.getCommandSource().withWorld(nether).withSilent();
                for (int n = 0; n < 12 && (capital == null || roost == null); n++) {
                    int x = 5000 + n * 200, z = 5000;
                    if (capital == null && place(server, source, "infernal_capital", x, z)) {
                        var people = nether.getEntitiesByClass(zavi.psychonether.CitizenEntity.class, new Box(x - 40, 0, z - 40, x + 56, 256, z + 56), c -> true);
                        capital = new BlockPos((x >> 4 << 4) + 8, people.get(0).getBlockY(), (z >> 4 << 4) + 8);
                    }
                    if (roost == null && place(server, source, "dragon_roost", x, z + 400)) {
                        var dragons = nether.getEntitiesByClass(zavi.psychonether.DragonEntity.class, new Box(x - 30, 0, z + 370, x + 46, 256, z + 446), d -> true);
                        roost = new BlockPos((x >> 4 << 4) + 8, dragons.get(0).getBlockY(), ((z + 400) >> 4 << 4) + 8);
                    }
                }
                System.out.println("[town] capital " + capital + ", roost " + roost);
                look(server, capital.add(0, 13, 27), 180f, 28f);
            });
            case 260 -> {
                picture(client, "capital-from-the-gate");
                server.execute(() -> look(server, capital.add(16, 3, 17), 180f, 18f));
            }
            case 380 -> {
                picture(client, "capital-market");
                server.execute(() -> look(server, capital.add(0, 3, -15), 180f, 8f));
            }
            case 500 -> {
                picture(client, "capital-throne");
                server.execute(() -> look(server, capital.add(13, 2, -2), 180f, 10f));
            }
            case 620 -> {
                picture(client, "capital-smithy");
                server.execute(() -> look(server, roost.add(0, 2, 26), 180f, -8f));
            }
            case 820 -> picture(client, "dragon-1");
            case 850 -> picture(client, "dragon-2");
            case 880 -> picture(client, "dragon-3");
            case 900 -> client.scheduleStop();
            default -> { }
        }
    }

    private void look(MinecraftServer server, BlockPos at, float yaw, float pitch) {
        player(server).teleport(server.getWorld(World.NETHER), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, pitch);
    }

    private void turn(MinecraftServer server, float by) {
        ServerPlayerEntity p = player(server);
        p.teleport(p.getServerWorld(), p.getX(), p.getY(), p.getZ(), p.getYaw() + by, 5f);
    }

    /** Finds the biome in the Nether and puts the player somewhere open in it. */
    private void toBiome(MinecraftServer server, String name) {
        ServerWorld nether = server.getWorld(World.NETHER);
        var found = nether.locateBiome(b -> b.matchesId(PsychoNether.id(name)), new BlockPos(0, 64, 0), 6400, 32, 64);
        System.out.println("[land] " + name + " at " + (found == null ? "NOWHERE" : found.getFirst()));
        if (found == null) {
            return;
        }
        BlockPos at = found.getFirst();
        // The most open spot nearby: the floor with the most air over it.
        BlockPos best = at;
        int bestRoom = -1;
        for (int dx = -24; dx <= 24; dx += 8) {
            for (int dz = -24; dz <= 24; dz += 8) {
                for (int y = 34; y < 100; y++) {
                    BlockPos p = new BlockPos(at.getX() + dx, y, at.getZ() + dz);
                    if (nether.getBlockState(p).isAir() && !nether.getBlockState(p.down()).isAir() && nether.getBlockState(p.down()).getFluidState().isEmpty()
                            && nether.getBiome(p).matchesId(PsychoNether.id(name))) {
                        int room = 0;
                        while (room < 30 && nether.getBlockState(p.up(room + 1)).isAir()) {
                            room++;
                        }
                        if (room > bestRoom) {
                            bestRoom = room;
                            best = p;
                        }
                    }
                }
            }
        }
        System.out.println("[land] standing at " + best + " with " + bestRoom + " of air above");
        player(server).teleport(nether, best.getX() + 0.5, best.getY() + 3, best.getZ() + 0.5, 0f, 5f);
    }

    /** Raises a tower and a sanctum near the player with the game's own /place. */
    private void build(MinecraftServer server) {
        ServerWorld nether = server.getWorld(World.NETHER);
        var source = server.getCommandSource().withWorld(nether).withSilent();
        for (int n = 0; n < 12 && (tower == null || sanctum == null); n++) {
            int x = 3000 + n * 160, z = 3000;
            if (tower == null && place(server, source, "demon_tower", x, z)) {
                var arch = nether.getEntitiesByClass(DemonEntity.class, new Box(x - 16, 0, z - 16, x + 32, 256, z + 32), d -> d.rank == Rank.ARCH);
                tower = new BlockPos((x >> 4 << 4) + 8, arch.get(0).getBlockY() - 1 - zavi.psychonether.Worldgen.Tower.TOP, (z >> 4 << 4) + 8);
                arch.get(0).setAiDisabled(true);
            }
            if (sanctum == null && place(server, source, "abyssal_sanctum", x, z + 400)) {
                var knight = nether.getEntitiesByClass(DemonEntity.class, new Box(x - 32, 0, z + 368, x + 48, 256, z + 448), d -> d.rank == Rank.KNIGHT);
                sanctum = new BlockPos((x >> 4 << 4) + 8, knight.get(0).getBlockY(), ((z + 400) >> 4 << 4) + 8);
                knight.get(0).setAiDisabled(true);
            }
        }
        System.out.println("[land] tower " + tower + ", sanctum " + sanctum);
    }

    private boolean place(MinecraftServer server, net.minecraft.server.command.ServerCommandSource source, String what, int x, int z) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                source.getWorld().getChunk((x >> 4) + dx, (z >> 4) + dz);
            }
        }
        try {
            return server.getCommandManager().getDispatcher().execute("place structure psycho_nether:" + what + " " + x + " 64 " + z, source) > 0;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) {
            System.out.println("[land] could not place " + what + ": " + e.getMessage());
            return false;
        }
    }

    private void picture(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(), message -> { });
    }
}
