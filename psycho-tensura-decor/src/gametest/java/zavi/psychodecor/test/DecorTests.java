package zavi.psychodecor.test;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.StonecuttingRecipe;
import net.minecraft.recipe.input.SingleStackRecipeInput;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.GameMode;
import zavi.psychodecor.DecorBlock;
import zavi.psychodecor.OpeningBlock;
import zavi.psychodecor.PsychoDecor;
import zavi.psychodecor.SeatEntity;

/** Tests that run inside a real (headless) Minecraft server. */
public class DecorTests implements FabricGameTest {
    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new GameTestException(what);
        }
    }

    private static InputStream file(String path) {
        return PsychoDecor.class.getResourceAsStream(path);
    }

    private static JsonObject json(String path) {
        InputStream in = file(path);
        check(in != null, "missing from the jar: " + path);
        return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
    }

    private static void models(JsonElement in, Set<String> out) {
        if (in.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : in.getAsJsonObject().entrySet()) {
                if (e.getKey().equals("model")) {
                    out.add(e.getValue().getAsString());
                } else {
                    models(e.getValue(), out);
                }
            }
        } else if (in.isJsonArray()) {
            in.getAsJsonArray().forEach(e -> models(e, out));
        }
    }

    // Every block has an item, a name, a drop, a block state file, and every model and picture those lead to is in the jar.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void everyBlockIsWhole(TestContext ctx) {
        check(PsychoDecor.BLOCKS.size() >= 70, "only " + PsychoDecor.BLOCKS.size() + " blocks");
        JsonObject names = json("/assets/psycho_decor/lang/en_us.json");
        for (Map.Entry<String, Block> e : PsychoDecor.BLOCKS.entrySet()) {
            String name = e.getKey();
            check(e.getValue().asItem() != Items.AIR, name + " has no item");
            check(names.has("block.psycho_decor." + name), name + " has no name");
            json("/data/psycho_decor/loot_table/blocks/" + name + ".json");
            Set<String> models = new HashSet<>();
            models(json("/assets/psycho_decor/blockstates/" + name + ".json"), models);
            check(!models.isEmpty(), name + " shows no model");
            models.add("psycho_decor:item/" + name);
            for (String model : models) {
                check(model.startsWith("psycho_decor:"), name + " shows " + model);
                JsonObject m = json("/assets/psycho_decor/models/" + model.substring(13) + ".json");
                if (m.has("textures")) {
                    for (Map.Entry<String, JsonElement> t : m.getAsJsonObject("textures").entrySet()) {
                        String picture = t.getValue().getAsString();
                        check(picture.startsWith("psycho_decor:") && file("/assets/psycho_decor/textures/" + picture.substring(13) + ".png") != null,
                                name + ": no picture " + picture);
                    }
                }
            }
            // (Only our own shaped blocks in every state: the game's walls have states with no shape that never occur.)
            boolean ours = e.getValue() instanceof DecorBlock || e.getValue() instanceof LanternBlock;
            for (BlockState state : ours ? e.getValue().getStateManager().getStates() : List.of(e.getValue().getDefaultState())) {
                VoxelShape shape = state.getOutlineShape(ctx.getWorld(), BlockPos.ORIGIN);
                check(!shape.isEmpty(), name + " cannot be pointed at in state " + state);
            }
        }
        JsonObject sounds = json("/assets/psycho_decor/sounds.json");
        check(sounds.size() == 5, "sounds.json has " + sounds.size() + " sounds");
        for (Map.Entry<String, JsonElement> s : sounds.entrySet()) {
            check(Registries.SOUND_EVENT.containsId(PsychoDecor.id(s.getKey())), "sound " + s.getKey() + " is not registered");
            for (JsonElement f : s.getValue().getAsJsonObject().getAsJsonArray("sounds")) {
                check(file("/assets/psycho_decor/sounds/" + f.getAsString().substring(13) + ".ogg") != null, "no sound file " + f);
            }
        }
        ctx.complete();
    }

    // Everything can be made: each block is the result of some recipe the server really loaded, and planks alone give dozens.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void everyBlockCanBeMade(TestContext ctx) {
        Set<Block> made = new HashSet<>();
        for (RecipeEntry<?> recipe : ctx.getWorld().getRecipeManager().values()) {
            if (recipe.id().getNamespace().equals(PsychoDecor.ID)) {
                made.add(Block.getBlockFromItem(recipe.value().getResult(ctx.getWorld().getRegistryManager()).getItem()));
            }
        }
        for (Map.Entry<String, Block> e : PsychoDecor.BLOCKS.entrySet()) {
            check(made.contains(e.getValue()), "nothing makes " + e.getKey());
        }
        List<RecipeEntry<StonecuttingRecipe>> fromPlanks = ctx.getWorld().getRecipeManager()
                .getAllMatches(RecipeType.STONECUTTING, new SingleStackRecipeInput(new ItemStack(Items.SPRUCE_PLANKS)), ctx.getWorld());
        long ours = fromPlanks.stream().filter(r -> r.id().getNamespace().equals(PsychoDecor.ID)).count();
        check(ours >= 25, "planks only make " + ours + " decor blocks");
        // Our own blocks carry the tags that make the game treat them as what they are.
        check(PsychoDecor.block("cabin_planks_fence").getDefaultState().isIn(BlockTags.FENCES), "the railing is not a fence");
        check(PsychoDecor.block("river_stone_wall").getDefaultState().isIn(BlockTags.WALLS), "the wall is not a wall");
        check(PsychoDecor.block("cabin_planks").getDefaultState().isIn(BlockTags.AXE_MINEABLE), "planks are not for the axe");
        ctx.complete();
    }

    // A piece that hangs on a wall has its boxes on the wall's side whichever way it faces, and a table is in the way.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void shapesTurnWithTheBlock(TestContext ctx) {
        Block sign = PsychoDecor.block("inn_sign");
        for (Direction facing : Direction.Type.HORIZONTAL) {
            Box box = sign.getDefaultState().with(DecorBlock.FACING, facing).getOutlineShape(ctx.getWorld(), BlockPos.ORIGIN).getBoundingBox();
            Direction wall = facing.getOpposite();
            double towardsWall = wall.getAxis() == Direction.Axis.X ? (wall.getOffsetX() > 0 ? box.maxX : 1 - box.minX) : (wall.getOffsetZ() > 0 ? box.maxZ : 1 - box.minZ);
            double depth = wall.getAxis() == Direction.Axis.X ? box.getLengthX() : box.getLengthZ();
            check(Math.abs(towardsWall - 1) < 1e-6 && depth < 0.1, "a sign facing " + facing + " is not flat against the wall behind it: " + box);
        }
        ctx.setBlockState(2, 2, 2, PsychoDecor.block("log_table"));
        ctx.setBlockState(3, 2, 2, PsychoDecor.block("noren"));
        check(!ctx.getBlockState(new BlockPos(2, 2, 2)).getCollisionShape(ctx.getWorld(), BlockPos.ORIGIN).isEmpty(), "a table can be walked through");
        check(ctx.getBlockState(new BlockPos(3, 2, 2)).getCollisionShape(ctx.getWorld(), BlockPos.ORIGIN).isEmpty(), "a door curtain cannot be walked through");
        ctx.complete();
    }

    // Sitting: one player to a seat, and the seat is gone once its block is.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void aBenchSeatsOne(TestContext ctx) {
        BlockPos at = new BlockPos(2, 2, 2);
        ctx.setBlockState(at, PsychoDecor.block("log_bench"));
        DecorBlock bench = (DecorBlock) PsychoDecor.block("log_bench");
        PlayerEntity first = ctx.createMockPlayer(GameMode.SURVIVAL), second = ctx.createMockPlayer(GameMode.SURVIVAL);
        BlockPos real = ctx.getAbsolutePos(at);
        check(bench.sit(ctx.getWorld(), real, first), "the first player could not sit");
        check(first.getVehicle() instanceof SeatEntity, "the first player is not sitting");
        check(Math.abs(first.getVehicle().getY() - (real.getY() + 9 / 16.0)) < 1e-6, "the seat is not at the bench's height");
        check(!bench.sit(ctx.getWorld(), real, second), "a second player sat on a taken seat");
        check(!second.hasVehicle(), "the second player is sitting");
        ctx.runAtTick(5, () -> {
            check(first.hasVehicle(), "the player fell off the bench");
            ctx.setBlockState(at, Blocks.AIR);
        });
        ctx.runAtTick(10, () -> {
            check(ctx.getWorld().getEntitiesByClass(SeatEntity.class, new Box(real).expand(2), s -> true).isEmpty(), "the seat outlived its bench");
            check(!first.hasVehicle(), "the player is still sitting on nothing");
            ctx.complete();
        });
    }

    // Lanterns light up, hang and stand; a double slab drops two; a stool is a seat and a table is not.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void lightsAndDrops(TestContext ctx) {
        for (String name : new String[] {"paper_lantern", "red_lantern", "crystal_lamp"}) {
            BlockState lantern = PsychoDecor.block(name).getDefaultState();
            check(lantern.getLuminance() == 15, name + " gives light " + lantern.getLuminance());
            VoxelShape standing = lantern.getOutlineShape(ctx.getWorld(), BlockPos.ORIGIN), hanging = lantern.with(LanternBlock.HANGING, true).getOutlineShape(ctx.getWorld(), BlockPos.ORIGIN);
            check(standing.getBoundingBox().minY == 0 && hanging.getBoundingBox().maxY == 1, name + " does not reach what it stands on or hangs from");
        }
        check(PsychoDecor.block("hearth").getDefaultState().getLuminance() == 13, "the hearth is dark");
        BlockState slab = PsychoDecor.block("thatch_slab").getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE);
        List<ItemStack> drops = Block.getDroppedStacks(slab, ctx.getWorld(), ctx.getAbsolutePos(new BlockPos(1, 2, 1)), null);
        check(drops.size() == 1 && drops.get(0).getCount() == 2, "a double slab drops " + drops);
        drops = Block.getDroppedStacks(PsychoDecor.block("chair").getDefaultState(), ctx.getWorld(), ctx.getAbsolutePos(new BlockPos(1, 2, 1)), null);
        check(drops.size() == 1 && drops.get(0).isOf(PsychoDecor.block("chair").asItem()), "a chair drops " + drops);
        check(((DecorBlock) PsychoDecor.block("stool")).spec.seat() == 8, "a stool is not a seat");
        check(((DecorBlock) PsychoDecor.block("log_table")).spec.seat() < 0, "a table is a seat");
        ctx.complete();
    }

    // A screen two blocks high slides open as one door and can then be walked through; a window opens and keeps its frame.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void screensAndWindowsOpen(TestContext ctx) {
        OpeningBlock shoji = (OpeningBlock) PsychoDecor.block("shoji"), window = (OpeningBlock) PsychoDecor.block("cabin_window");
        BlockPos low = new BlockPos(2, 2, 2), high = low.up(), other = new BlockPos(4, 2, 2);
        ctx.setBlockState(low, shoji.getDefaultState());
        ctx.setBlockState(high, shoji.getDefaultState());
        ctx.setBlockState(other, shoji.getDefaultState());
        Box shut = ctx.getBlockState(low).getCollisionShape(ctx.getWorld(), BlockPos.ORIGIN).getBoundingBox();
        check(shut.getLengthX() == 1 && shut.getLengthZ() < 0.1, "a shut screen does not close its block: " + shut);
        shoji.toggle(ctx.getWorld(), ctx.getAbsolutePos(high));
        check(ctx.getBlockState(low).get(OpeningBlock.OPEN) && ctx.getBlockState(high).get(OpeningBlock.OPEN), "the two halves of a tall screen did not open together");
        check(!ctx.getBlockState(other).get(OpeningBlock.OPEN), "a screen that was not touched opened");
        Box right = ctx.getBlockState(low).getCollisionShape(ctx.getWorld(), BlockPos.ORIGIN).getBoundingBox();
        check(right.getLengthX() < 0.2 && right.maxX == 1, "a screen slid to the right is still in the way: " + right);
        Box left = ctx.getBlockState(low).with(OpeningBlock.HINGE, net.minecraft.block.enums.DoorHinge.LEFT).getCollisionShape(ctx.getWorld(), BlockPos.ORIGIN).getBoundingBox();
        check(left.getLengthX() < 0.2 && left.minX == 0, "a screen slid to the left is still in the way: " + left);
        Box east = ctx.getBlockState(low).with(DecorBlock.FACING, Direction.EAST).getCollisionShape(ctx.getWorld(), BlockPos.ORIGIN).getBoundingBox();
        check(east.getLengthZ() < 0.2 && east.maxZ == 1, "a screen facing east does not slide along its own wall: " + east);
        shoji.toggle(ctx.getWorld(), ctx.getAbsolutePos(low));
        check(!ctx.getBlockState(low).get(OpeningBlock.OPEN) && !ctx.getBlockState(high).get(OpeningBlock.OPEN), "the screen did not shut again");

        BlockPos pane = new BlockPos(2, 2, 5);
        ctx.setBlockState(pane, window.getDefaultState());
        window.toggle(ctx.getWorld(), ctx.getAbsolutePos(pane));
        check(ctx.getBlockState(pane).get(OpeningBlock.OPEN), "the window did not open");
        Box frame = ctx.getBlockState(pane).getOutlineShape(ctx.getWorld(), BlockPos.ORIGIN).getBoundingBox();
        check(frame.getLengthX() == 1 && frame.getLengthY() == 1 && frame.minZ < 0.1, "an open window lost its frame or its casements: " + frame);
        // Clear glass in the picture itself: the panes are see-through, the frame is not.
        try {
            java.awt.image.BufferedImage glass = javax.imageio.ImageIO.read(PsychoDecor.class.getResourceAsStream("/assets/psycho_decor/textures/block/cabin_window.png"));
            check((glass.getRGB(20, 20) >>> 24) < 230, "the window's glass is not see-through");
            check((glass.getRGB(2, 30) >>> 24) == 255 && (glass.getRGB(30, 2) >>> 24) == 255, "the window's frame is see-through");
        } catch (java.io.IOException e) {
            throw new GameTestException("cannot read the window's picture: " + e);
        }
        ctx.complete();
    }
}
