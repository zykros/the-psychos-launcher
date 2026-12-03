package zavi.psychodecor.shot;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.block.enums.DoorHinge;
import zavi.psychodecor.DecorBlock;
import zavi.psychodecor.OpeningBlock;
import zavi.psychodecor.PsychoDecor;

/**
 * Not part of the mod that is shipped. Run with "gradle runClientShot" (under xvfb-run where there is no screen): it
 * opens the world "shot", builds a cabin and its yard out of the mod's blocks, lays every block out in rows behind
 * it, and saves pictures into build/clientshot/screenshots.
 */
public class Shot implements ClientModInitializer {
    private int ticks, inWorld;
    private BlockPos o;   // the middle of the cabin's floor
    private ServerWorld world;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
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
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 40 -> server.execute(() -> look(server, 2, 3, 15, 172f, 2f));
            case 140 -> picture(client, "cabin-day");
            case 145 -> server.execute(() -> look(server, 0.5, 1.6, 8, 180f, -4f));
            case 172 -> picture(client, "windows");
            case 175 -> server.execute(() -> look(server, 9, 2.2, 9, 135f, 8f));
            case 200 -> picture(client, "yard-right");
            case 205 -> server.execute(() -> look(server, -9, 2.2, 9, 225f, 8f));
            case 260 -> picture(client, "yard-left");
            case 265 -> server.execute(() -> look(server, 0, 1, 2, 180f, 0f));
            case 320 -> picture(client, "inside");
            case 325 -> server.execute(() -> look(server, -11, 5, -8, 180f, 28f));
            case 380 -> picture(client, "rows-1");
            case 385 -> server.execute(() -> look(server, 0, 5, -8, 180f, 28f));
            case 440 -> picture(client, "rows-2");
            case 445 -> server.execute(() -> look(server, 11, 5, -8, 180f, 28f));
            case 500 -> picture(client, "rows-3");
            case 505 -> server.execute(() -> {
                world.setTimeOfDay(18000);
                look(server, 2, 3, 15, 172f, 2f);
            });
            case 580 -> picture(client, "cabin-night");
            case 585 -> server.execute(() -> {
                world.setTimeOfDay(6000);
                ServerPlayerEntity player = player(server);
                player.changeGameMode(GameMode.SURVIVAL);
                look(server, 5, 1, 8, 180f, 0f);
                BlockPos bench = o.add(5, 1, 8);
                ((DecorBlock) world.getBlockState(bench).getBlock()).sit(world, bench, player);
            });
            case 600 -> client.options.setPerspective(Perspective.THIRD_PERSON_FRONT);
            case 660 -> picture(client, "sitting");
            case 680 -> client.scheduleStop();
            default -> { }
        }
    }

    private ServerPlayerEntity player(MinecraftServer server) {
        return server.getPlayerManager().getPlayerList().get(0);
    }

    private void look(MinecraftServer server, double east, double up, double south, float yaw, float pitch) {
        player(server).teleport(world, o.getX() + 0.5 + east, o.getY() + up, o.getZ() + 0.5 + south, yaw, pitch);
    }

    private static BlockState b(String name) {
        return PsychoDecor.block(name).getDefaultState();
    }

    private static BlockState facing(String name, Direction d) {
        return b(name).with(DecorBlock.FACING, d);
    }

    private void set(int x, int y, int z, BlockState state) {
        world.setBlockState(o.add(x, y, z), state);
    }

    private void setUp(MinecraftServer server) {
        ServerPlayerEntity player = player(server);
        world = server.getOverworld();
        world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, server);
        world.getGameRules().get(GameRules.DO_WEATHER_CYCLE).set(false, server);
        world.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, server);
        world.setWeather(100000, 0, false, false);
        world.setTimeOfDay(6000);
        player.changeGameMode(GameMode.CREATIVE);
        player.getAbilities().flying = true;
        player.sendAbilitiesUpdate();
        o = new BlockPos(player.getBlockX(), 120, player.getBlockZ());
        for (int x = -30; x <= 30; x++) {
            for (int z = -40; z <= 24; z++) {
                set(x, 0, z, Blocks.GRASS_BLOCK.getDefaultState());
            }
        }
        cabin();
        yard();
        rows();
    }

    // A log cabin with a blue tiled roof, its front to the south (towards where the pictures are taken from).
    private void cabin() {
        for (int x = -5; x <= 5; x++) {
            for (int z = -4; z <= 4; z++) {
                set(x, 0, z, b("river_stone"));
                if (Math.abs(x) < 5 && Math.abs(z) < 4) {
                    set(x, 0, z, b(Math.abs(x) < 3 && z < 2 ? "tatami" : "dark_planks"));
                }
            }
        }
        for (int y = 1; y <= 4; y++) {
            for (int x = -5; x <= 5; x++) {
                for (int z = -4; z <= 4; z++) {
                    boolean ew = Math.abs(x) == 5, ns = Math.abs(z) == 4;
                    if (ew && ns) {
                        set(x, y, z, b("dark_planks"));
                    } else if (ns) {
                        set(x, y, z, b("cabin_logs"));
                    } else if (ew) {
                        set(x, y, z, b("timber_plaster" + (y == 4 ? "" : z == 0 ? "_cross" : z < 0 ? "_slash" : "_backslash")));
                    }
                }
            }
        }
        // The door, with its curtain, and two windows with flower boxes.
        set(0, 1, 4, Blocks.AIR.getDefaultState()); set(0, 2, 4, facing("noren", Direction.SOUTH));
        for (int x : new int[] {-3, -2, 2, 3}) {
            set(x, 2, 4, facing("cabin_window", Direction.SOUTH).with(OpeningBlock.OPEN, x == 2 || x == 3));
            set(x, 2, 5, facing("flower_box", Direction.SOUTH));
            for (int y = 2; y <= 3; y++) {   // paper screens in the back wall: the right-hand pair slid open, each its own way
                set(x, y, -4, facing("shoji", Direction.SOUTH).with(OpeningBlock.OPEN, x > 0).with(OpeningBlock.HINGE, x == 2 ? DoorHinge.RIGHT : DoorHinge.LEFT));
            }
        }
        set(1, 3, 5, facing("inn_sign", Direction.SOUTH));
        // The roof: tiles rising from the front and the back to a ridge, gables of timbered plaster.
        BlockState tiles = b("blue_roof_tiles_stairs");
        for (int x = -6; x <= 6; x++) {
            for (int i = 0; i <= 4; i++) {
                set(x, 4 + i, 5 - i, tiles.with(StairsBlock.FACING, Direction.NORTH));
                set(x, 4 + i, -5 + i, tiles.with(StairsBlock.FACING, Direction.SOUTH));
                if (Math.abs(x) == 5) {
                    for (int z = -4 + i; z <= 4 - i; z++) {
                        set(x, 5 + i, z, b(z == 0 ? "timber_plaster_cross" : "timber_plaster"));
                    }
                }
            }
            set(x, 9, 0, b("blue_roof_tiles_slab"));
        }
        set(3, 9, -2, b("stone_bricks")); set(3, 10, -2, b("chimney")); set(3, 8, -2, b("stone_bricks"));
        // Eave lanterns and a chime.
        set(-4, 3, 5, b("paper_lantern").with(LanternBlock.HANGING, true));
        set(4, 3, 5, b("red_lantern").with(LanternBlock.HANGING, true));
        set(-1, 3, 5, b("wind_chime"));
        // Inside: a low table and cushions on the mats, a hearth, a chest of drawers, a shelf, a sword rack.
        set(0, 1, -1, b("low_table"));
        set(-1, 1, -1, b("cushion_blue")); set(1, 1, -1, b("cushion_red")); set(0, 1, -2, b("cushion_blue"));
        set(-4, 1, -3, facing("hearth", Direction.SOUTH)); set(-4, 2, -3, b("stone_bricks")); set(-4, 3, -3, b("stone_bricks"));
        set(4, 1, -3, facing("tansu", Direction.SOUTH)); set(3, 1, -3, facing("scroll_shelf", Direction.SOUTH)); set(4, 2, -3, b("crystal_lamp"));
        set(0, 3, -3, facing("weapon_rack", Direction.SOUTH));
        set(-2, 4, 0, b("paper_lantern").with(LanternBlock.HANGING, true)); set(-2, 5, 0, b("dark_planks"));
        set(2, 4, 0, b("paper_lantern").with(LanternBlock.HANGING, true)); set(2, 5, 0, b("dark_planks"));
        set(-3, 1, 1, facing("chair", Direction.EAST)); set(-4, 1, 3, b("tatami_mat"));
    }

    private void yard() {
        for (int z = 5; z <= 16; z++) {
            for (int x = -1; x <= 1; x++) {
                set(x, 0, z, b("flagstone"));
            }
        }
        set(-2, 1, 8, facing("inn_signpost", Direction.SOUTH));
        // A table with benches, as in the owner's picture.
        set(5, 1, 9, facing("log_table", Direction.SOUTH)); set(6, 1, 9, facing("log_table", Direction.SOUTH));
        set(5, 1, 8, facing("log_bench", Direction.SOUTH)); set(6, 1, 8, facing("log_bench", Direction.SOUTH));
        set(5, 1, 10, facing("log_bench", Direction.SOUTH)); set(6, 1, 10, facing("log_bench", Direction.SOUTH));
        set(8, 1, 9, b("stool")); set(5, 2, 9, b("paper_lantern"));
        // A market stall under an awning.
        for (int x = -9; x <= -7; x++) {
            set(x, 3, 8, facing(x == -8 ? "awning_blue" : "awning_red", Direction.SOUTH));
        }
        set(-9, 1, 7, b("cabin_planks_fence")); set(-9, 2, 7, b("cabin_planks_fence")); set(-9, 3, 7, b("cabin_planks_fence"));
        set(-7, 1, 7, b("cabin_planks_fence")); set(-7, 2, 7, b("cabin_planks_fence")); set(-7, 3, 7, b("cabin_planks_fence"));
        set(-8, 3, 7, b("cabin_planks_slab").with(SlabBlock.TYPE, SlabType.TOP));
        set(-9, 1, 8, b("crate")); set(-8, 1, 8, b("cabin_planks_slab").with(SlabBlock.TYPE, SlabType.TOP)); set(-7, 1, 8, b("keg"));
        set(-7, 2, 8, facing("slime_statue", Direction.SOUTH)); set(-6, 1, 8, b("keg").with(PillarBlock.AXIS, Direction.Axis.X));
        set(-9, 2, 8, b("smithy_sign").with(DecorBlock.FACING, Direction.SOUTH));
        // A fountain ringed with hedges, street lamps along the path, planters by the door.
        set(-5, 1, 12, b("fountain"));
        for (int x = -6; x <= -4; x++) {
            set(x, 1, 14, b(x == -5 ? "flower_hedge" : "hedge"));
        }
        set(-2, 1, 13, b("street_lamp")); set(2, 1, 13, b("street_lamp"));
        set(-1, 1, 5, b("barrel_planter")); set(1, 1, 5, b("flower_planter"));
        for (int x = 3; x <= 9; x++) {
            set(x, 1, 12, b(x % 2 == 0 ? "dark_planks_fence" : "cabin_planks_fence"));
        }
        for (int x = 3; x <= 9; x++) {
            set(x, 1, 6, b("river_stone_wall"));
        }
        set(9, 1, 7, b("shop_signpost").with(DecorBlock.FACING, Direction.WEST));
    }

    // Every block of the mod, in rows north of the cabin, with a second block on top where it helps to see one stacked.
    private void rows() {
        int i = 0;
        for (Block block : PsychoDecor.BLOCKS.values()) {
            int x = -17 + (i % 12) * 3, z = -12 - (i / 12) * 3;
            BlockState state = block.getDefaultState();
            if (state.contains(DecorBlock.FACING)) {
                state = state.with(DecorBlock.FACING, Direction.SOUTH);
            }
            if (block instanceof StairsBlock) {
                state = state.with(StairsBlock.FACING, Direction.NORTH).with(StairsBlock.HALF, BlockHalf.BOTTOM);
            }
            set(x, 1, z, state);
            if (block instanceof LanternBlock) {
                set(x, 4, z, Blocks.GLASS.getDefaultState());
                set(x, 3, z, state.with(LanternBlock.HANGING, true));
            }
            if (block instanceof DecorBlock decor && decor.spec.wall()) {
                set(x, 1, z - 1, Blocks.SMOOTH_STONE.getDefaultState());
            }
            i++;
        }
    }

    private void picture(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name + ".png", client.getFramebuffer(), message -> { });
    }
}
