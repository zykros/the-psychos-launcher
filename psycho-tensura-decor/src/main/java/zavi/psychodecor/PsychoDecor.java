package zavi.psychodecor;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.CarpetBlock;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.MapColor;
import net.minecraft.block.PaneBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.WallBlock;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Psycho Tensura Decor: blocks to build and furnish a village with.
 *
 * <p>The blocks are not listed here. tools/make_assets.py writes psycho_decor_blocks.json (each block's name, kind and
 * material, and the boxes of the shaped ones) along with every picture, model, name, drop and recipe; this class reads
 * that file and makes a block of each. So a block is added in that script and nowhere else.
 */
public class PsychoDecor implements ModInitializer {
    public static final String ID = "psycho_decor";
    public static final Logger LOG = LoggerFactory.getLogger(ID);
    /** Every block of the mod by its name, in the order the list gives them. */
    public static final Map<String, Block> BLOCKS = new LinkedHashMap<>();
    /** The boxes of the shaped blocks, in sixteenths of a block, the front to the north. */
    public static final Map<String, double[][]> SHAPES = new LinkedHashMap<>();

    public static final SoundEvent CHIME = sound("chime");
    public static final SoundEvent SLIME = sound("slime");
    public static final SoundEvent FOUNTAIN = sound("fountain");
    public static final SoundEvent SIT = sound("sit");
    public static final SoundEvent SLIDE = sound("slide");

    public static EntityType<SeatEntity> SEAT;

    public static Identifier id(String path) {
        return Identifier.of(ID, path);
    }

    public static Block block(String name) {
        Block block = BLOCKS.get(name);
        if (block == null) {
            throw new IllegalArgumentException("no such decor block: " + name);
        }
        return block;
    }

    private static SoundEvent sound(String name) {
        return Registry.register(Registries.SOUND_EVENT, id(name), SoundEvent.of(id(name)));
    }

    @Override
    public void onInitialize() {
        SEAT = Registry.register(Registries.ENTITY_TYPE, id("seat"), EntityType.Builder.<SeatEntity>create(SeatEntity::new, SpawnGroup.MISC)
                .dimensions(0.001f, 0.001f).maxTrackingRange(8).disableSaving().build());
        JsonObject list;
        try (Reader in = new InputStreamReader(PsychoDecor.class.getResourceAsStream("/psycho_decor_blocks.json"), StandardCharsets.UTF_8)) {
            list = new Gson().fromJson(in, JsonObject.class);
        } catch (Exception e) {
            throw new IllegalStateException("Psycho Tensura Decor: its list of blocks is missing from the jar", e);
        }
        for (Map.Entry<String, JsonElement> shape : list.getAsJsonObject("shapes").entrySet()) {
            JsonArray boxes = shape.getValue().getAsJsonArray();
            double[][] out = new double[boxes.size()][6];
            for (int i = 0; i < out.length; i++) {
                for (int j = 0; j < 6; j++) {
                    out[i][j] = boxes.get(i).getAsJsonArray().get(j).getAsDouble();
                }
            }
            SHAPES.put(shape.getKey(), out);
        }
        for (JsonElement each : list.getAsJsonArray("blocks")) {
            Spec spec = Spec.of(each.getAsJsonObject());
            Block block = Registry.register(Registries.BLOCK, id(spec.name()), make(spec));
            Registry.register(Registries.ITEM, id(spec.name()), new BlockItem(block, new Item.Settings()));
            BLOCKS.put(spec.name(), block);
        }
        Registry.register(Registries.ITEM_GROUP, id("decor"), FabricItemGroup.builder()
                .displayName(Text.translatable("itemGroup." + ID))
                .icon(() -> new ItemStack(block("paper_lantern")))
                .entries((context, entries) -> BLOCKS.values().forEach(entries::add))
                .build());
        LOG.info("Psycho Tensura Decor: {} blocks", BLOCKS.size());
    }

    /** What one line of the list says about a block. */
    public record Spec(String name, String kind, String material, int light, String base, double seat, boolean wall, boolean solid, String effect, String opens) {
        static Spec of(JsonObject o) {
            return new Spec(o.get("name").getAsString(), o.get("kind").getAsString(), o.get("material").getAsString(),
                    o.has("light") ? o.get("light").getAsInt() : 0, o.has("base") ? o.get("base").getAsString() : null,
                    o.has("seat") ? o.get("seat").getAsDouble() : -1, o.has("wall") && o.get("wall").getAsBoolean(),
                    !o.has("solid") || o.get("solid").getAsBoolean(), o.has("effect") ? o.get("effect").getAsString() : "", o.has("opens") ? o.get("opens").getAsString() : "");
        }
    }

    private static AbstractBlock.Settings settings(Spec spec) {
        AbstractBlock.Settings s = AbstractBlock.Settings.create();
        switch (spec.material()) {
            case "wood" -> s.mapColor(MapColor.OAK_TAN).strength(2f, 3f).sounds(BlockSoundGroup.WOOD);
            case "stone" -> s.mapColor(MapColor.STONE_GRAY).strength(1.5f, 6f).sounds(BlockSoundGroup.STONE);
            case "plant" -> s.mapColor(MapColor.PALE_YELLOW).strength(0.4f).sounds(BlockSoundGroup.GRASS);
            case "cloth" -> s.mapColor(MapColor.BLUE).strength(0.6f).sounds(BlockSoundGroup.WOOL);
            case "paper" -> s.mapColor(MapColor.OFF_WHITE).strength(0.4f).sounds(BlockSoundGroup.BAMBOO_WOOD);
            case "glass" -> s.mapColor(MapColor.BLUE).strength(0.4f).sounds(BlockSoundGroup.GLASS);
            case "lamp" -> s.mapColor(MapColor.LIGHT_BLUE).strength(1f).sounds(BlockSoundGroup.LANTERN);
            case "slime" -> s.mapColor(MapColor.LIGHT_BLUE).strength(0.5f).sounds(BlockSoundGroup.SLIME);
            default -> throw new IllegalArgumentException(spec.name() + ": unknown material " + spec.material());
        }
        if (spec.light() > 0) {
            s.luminance(state -> spec.light());
        }
        return s;
    }

    private static Block make(Spec spec) {
        AbstractBlock.Settings s = settings(spec);
        return switch (spec.kind()) {
            case "cube" -> new Block(s);
            case "pillar" -> new PillarBlock(s);
            case "stairs" -> new Stairs(block(spec.base()), s);
            case "slab" -> new SlabBlock(s);
            case "wall" -> new WallBlock(s);
            case "fence" -> new FenceBlock(s);
            case "pane" -> new Pane(s.nonOpaque());
            case "carpet" -> new CarpetBlock(s);
            case "lantern" -> new DecorLantern(spec, s.nonOpaque());
            case "decor" -> spec.opens().isEmpty() ? new DecorBlock(spec, spec.solid() ? s.nonOpaque() : s.nonOpaque().noCollision()) : new OpeningBlock(spec, s.nonOpaque());
            default -> throw new IllegalArgumentException(spec.name() + ": unknown kind " + spec.kind());
        };
    }

    private static class Stairs extends StairsBlock {
        Stairs(Block base, Settings settings) {
            super(base.getDefaultState(), settings);
        }
    }

    private static class Pane extends PaneBlock {
        Pane(Settings settings) {
            super(settings);
        }
    }
}
