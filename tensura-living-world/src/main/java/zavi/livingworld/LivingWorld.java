package zavi.livingworld;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnLocationTypes;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tensura: Living World. Fills the Overworld of a pack built around
 * Tensura: Reincarnated with civilisation: towns and their people,
 * nations with standings of their own, an adventurers' guild, and the
 * Orc Horde's war camps. See the README for what is in it and what is
 * planned.
 */
public class LivingWorld implements ModInitializer {
    public static final String ID = "living_world";
    public static final Logger LOG = LoggerFactory.getLogger(ID);
    private static volatile Settings settings = new Settings();

    public static EntityType<FolkEntity> FOLK, SOLDIER, LEADER, LEGEND;
    public static EntityType<RaiderEntity> GRUNT, BRUTE, SHAMAN, CHIEF;
    public static EntityType<VillainEntity> VILLAIN;
    public static Block GUILD_BOARD, WAR_DRUM;
    public static Block LABYRINTH_GATE, DUNGEON_DOOR, LABYRINTH_DESCENT, LABYRINTH_RETURN;
    /** What the roads are made of (see Roads). Walking is a little faster on the three road surfaces. */
    /** Each nation's standard, by its place among the nations (the Horde has none). */
    public static final Block[] STANDARDS = new Block[Faction.values().length];
    public static Block TRODDEN_ROAD, COBBLED_ROAD, FLAGSTONE_ROAD, BRIDGE_PLANKS, BRIDGE_RAIL, ROAD_POST, WAYLAMP, MILESTONE;
    public static Item GUILD_TAG;

    public static Identifier id(String path) {
        return Identifier.of(ID, path);
    }

    public static Settings settings() {
        return settings;
    }

    private static EntityType<FolkEntity> folk(String name, int tier) {
        EntityType<FolkEntity> type = Registry.register(Registries.ENTITY_TYPE, id(name), EntityType.Builder.<FolkEntity>create(FolkEntity::new, SpawnGroup.MISC)
                .dimensions(0.6f, 1.9f).maxTrackingRange(10).build());
        FabricDefaultAttributeRegistry.register(type, FolkEntity.attributes(tier));
        return type;
    }

    private static EntityType<RaiderEntity> raider(String name, RaiderEntity.Kind kind, float width, float height) {
        EntityType<RaiderEntity> type = Registry.register(Registries.ENTITY_TYPE, id(name), EntityType.Builder.<RaiderEntity>create(RaiderEntity::new, SpawnGroup.MONSTER)
                .dimensions(width, height).maxTrackingRange(10).build());
        FabricDefaultAttributeRegistry.register(type, RaiderEntity.attributes(kind));
        return type;
    }

    @Override
    public void onInitialize() {
        settings = Settings.load();
        Sounds.register();

        FOLK = folk("folk", 0);
        SOLDIER = folk("soldier", 1);
        LEADER = folk("leader", 2);
        LEGEND = folk("legend", 3);
        GRUNT = raider("orc_grunt", RaiderEntity.Kind.GRUNT, 0.7f, 2.1f);
        BRUTE = raider("orc_brute", RaiderEntity.Kind.BRUTE, 0.85f, 2.4f);
        SHAMAN = raider("orc_shaman", RaiderEntity.Kind.SHAMAN, 0.7f, 2.0f);
        CHIEF = raider("orc_chief", RaiderEntity.Kind.CHIEF, 1.1f, 3.0f);
        VILLAIN = Registry.register(Registries.ENTITY_TYPE, id("villain"), EntityType.Builder.<VillainEntity>create(VillainEntity::new, SpawnGroup.MONSTER)
                .dimensions(0.75f, 2.4f).maxTrackingRange(10).build());
        FabricDefaultAttributeRegistry.register(VILLAIN, VillainEntity.attributes());
        for (WildEntity.Kind k : WildEntity.Kind.values()) {   // the wild creatures (1.8.0): a type each, so each has its own size, spawning and EP
            EntityType<WildEntity> type = Registry.register(Registries.ENTITY_TYPE, id(k.id), EntityType.Builder.<WildEntity>create(WildEntity::new, SpawnGroup.MONSTER)
                    .dimensions(k.width, k.height).maxTrackingRange(k.tier == 2 ? 12 : 8).build());
            FabricDefaultAttributeRegistry.register(type, k.attributes());
            WildEntity.bind(k, type);
            SpawnRestriction.register(type, SpawnLocationTypes.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, WildEntity::canSpawn);
        }
        SpawnRestriction.register(GRUNT, SpawnLocationTypes.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, HostileEntity::canSpawnInDark);
        SpawnRestriction.register(BRUTE, SpawnLocationTypes.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, HostileEntity::canSpawnInDark);

        GUILD_BOARD = block("guild_board", new Blocks2.GuildBoard(AbstractBlock.Settings.create().mapColor(MapColor.OAK_TAN).strength(2.5f, 6.0f).sounds(BlockSoundGroup.WOOD).burnable()));
        WAR_DRUM = block("war_drum", new Blocks2.WarDrum(AbstractBlock.Settings.create().mapColor(MapColor.SPRUCE_BROWN).strength(6.0f, 6.0f).sounds(BlockSoundGroup.WOOD).ticksRandomly()));
        LABYRINTH_GATE = block("labyrinth_gate", new Blocks2.Way(AbstractBlock.Settings.create().mapColor(MapColor.CYAN).strength(-1.0f, 3600000.0f).luminance(s -> 10).sounds(BlockSoundGroup.STONE), 0));
        DUNGEON_DOOR = block("dungeon_door", new Blocks2.Way(AbstractBlock.Settings.create().mapColor(MapColor.STONE_GRAY).strength(-1.0f, 3600000.0f).luminance(s -> 6).sounds(BlockSoundGroup.STONE), 1));
        LABYRINTH_DESCENT = block("labyrinth_descent", new Blocks2.Way(AbstractBlock.Settings.create().mapColor(MapColor.PURPLE).strength(-1.0f, 3600000.0f).luminance(s -> 12).sounds(BlockSoundGroup.STONE), 2));
        LABYRINTH_RETURN = block("labyrinth_return", new Blocks2.Way(AbstractBlock.Settings.create().mapColor(MapColor.GOLD).strength(-1.0f, 3600000.0f).luminance(s -> 12).sounds(BlockSoundGroup.STONE), 3));
        TRODDEN_ROAD = block("trodden_road", new Block(AbstractBlock.Settings.create().mapColor(MapColor.DIRT_BROWN).strength(0.8f).sounds(BlockSoundGroup.GRAVEL).velocityMultiplier(1.08f)));
        COBBLED_ROAD = block("cobbled_road", new Block(AbstractBlock.Settings.create().mapColor(MapColor.STONE_GRAY).strength(2.0f, 6.0f).requiresTool().sounds(BlockSoundGroup.STONE).velocityMultiplier(1.08f)));
        FLAGSTONE_ROAD = block("flagstone_road", new Block(AbstractBlock.Settings.create().mapColor(MapColor.PALE_YELLOW).strength(1.2f, 4.0f).requiresTool().sounds(BlockSoundGroup.STONE).velocityMultiplier(1.08f)));
        BRIDGE_PLANKS = block("bridge_planks", new Block(AbstractBlock.Settings.create().mapColor(MapColor.SPRUCE_BROWN).strength(2.0f, 3.0f).sounds(BlockSoundGroup.WOOD).burnable()));
        BRIDGE_RAIL = block("bridge_rail", new net.minecraft.block.FenceBlock(AbstractBlock.Settings.create().mapColor(MapColor.SPRUCE_BROWN).strength(2.0f, 3.0f).sounds(BlockSoundGroup.WOOD).burnable()));
        ROAD_POST = block("road_post", new Blocks2.Shaped(AbstractBlock.Settings.create().mapColor(MapColor.SPRUCE_BROWN).strength(2.0f, 3.0f).sounds(BlockSoundGroup.WOOD).burnable().nonOpaque(), 5, 0, 5, 11, 16, 11));
        WAYLAMP = block("waylamp", new Blocks2.Shaped(AbstractBlock.Settings.create().mapColor(MapColor.ORANGE).strength(1.0f).sounds(BlockSoundGroup.LANTERN).luminance(s -> 15).nonOpaque(), 3, 0, 3, 13, 14, 13));
        MILESTONE = block("milestone", new Blocks2.Shaped(AbstractBlock.Settings.create().mapColor(MapColor.STONE_GRAY).strength(2.0f, 6.0f).requiresTool().sounds(BlockSoundGroup.STONE).nonOpaque(), 2, 0, 2, 14, 16, 14));
        for (Faction f : Faction.NATIONS) {   // the cloth each nation flies over a place it holds
            STANDARDS[f.ordinal()] = block("standard_" + f.id, new Blocks2.Standard(AbstractBlock.Settings.create().mapColor(MapColor.SPRUCE_BROWN).strength(2.0f, 3.0f)
                    .sounds(BlockSoundGroup.WOOD).burnable().nonOpaque()));
        }
        GUILD_TAG = item("guild_tag", new Item(new Item.Settings().maxCount(1)) {
            @Override
            public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
                if (user instanceof ServerPlayerEntity p) {
                    Guild.status(p);
                }
                return TypedActionResult.success(user.getStackInHand(hand), world.isClient);
            }
        });
        String[] eggs = {"folk", "soldier", "leader", "orc_grunt", "orc_brute", "orc_shaman", "orc_chief"};
        int[][] colours = {{0x7fbf5a, 0xf2e2c0}, {0x4a6fa8, 0xc8c8d0}, {0xf0f0f8, 0xd8a838}, {0x6b6a3a, 0x8a2a1e}, {0x55552e, 0x9aa0a8}, {0x4a3a5c, 0x7fd858}, {0x2e3a2c, 0xc02018}};
        EntityType<?>[] types = {FOLK, SOLDIER, LEADER, GRUNT, BRUTE, SHAMAN, CHIEF};
        for (int i = 0; i < eggs.length; i++) {
            @SuppressWarnings("unchecked")
            EntityType<? extends net.minecraft.entity.mob.MobEntity> type = (EntityType<? extends net.minecraft.entity.mob.MobEntity>) types[i];
            item(eggs[i] + "_spawn_egg", new SpawnEggItem(type, colours[i][0], colours[i][1], new Item.Settings()));
        }
        for (WildEntity.Kind k : WildEntity.Kind.values()) {
            item(k.id + "_spawn_egg", new SpawnEggItem(WildEntity.TYPES.get(k), k.night ? 0x1c1a26 : 0x3a4a30, k.colour, new Item.Settings()));
        }
        Registry.register(Registries.ITEM_GROUP, id("all"), FabricItemGroup.builder().icon(() -> new ItemStack(GUILD_TAG))
                .displayName(Text.translatable("itemGroup.living_world")).entries((context, entries) -> {
                    entries.add(GUILD_TAG);
                    entries.add(GUILD_BOARD.asItem());
                    entries.add(LABYRINTH_GATE.asItem());
                    entries.add(DUNGEON_DOOR.asItem());
                    entries.add(WAR_DRUM.asItem());
                    for (Block road : new Block[]{TRODDEN_ROAD, COBBLED_ROAD, FLAGSTONE_ROAD, BRIDGE_PLANKS, BRIDGE_RAIL, ROAD_POST, WAYLAMP, MILESTONE}) {
                        entries.add(road.asItem());
                    }
                    for (Faction f : Faction.NATIONS) {
                        entries.add(STANDARDS[f.ordinal()].asItem());
                    }
                    for (String egg : eggs) {
                        entries.add(Registries.ITEM.get(id(egg + "_spawn_egg")));
                    }
                    for (WildEntity.Kind k : WildEntity.Kind.values()) {
                        entries.add(Registries.ITEM.get(id(k.id + "_spawn_egg")));
                    }
                }).build());

        Worldgen.register();
        Guild.register();
        ServerLivingEntityEvents.AFTER_DEATH.register(Guild::onDeath);
        ServerTickEvents.END_SERVER_TICK.register(WorldState::tick);
        ServerTickEvents.END_SERVER_TICK.register(Roads::tick);
        ServerTickEvents.END_SERVER_TICK.register(Travel::tick);
        ServerLivingEntityEvents.AFTER_DEATH.register(Travel::onDeath);
        ServerLivingEntityEvents.AFTER_DEATH.register(War::onDeath);
        ServerLivingEntityEvents.AFTER_DEATH.register(Legends::onDeath);
        ServerLivingEntityEvents.AFTER_DEATH.register(Ecology::onDeath);
        ServerTickEvents.END_SERVER_TICK.register(Ecology::tick);
        ServerTickEvents.END_SERVER_TICK.register(Labyrinth::tick);
        ServerLivingEntityEvents.AFTER_DEATH.register(Labyrinth::onDeath);
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> Labyrinth.allowDeath(entity));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register(Labyrinth::loaded);
        // Nobody digs through the Labyrinth's walls.
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, be) -> world.getRegistryKey() != Labyrinth.WORLD || player.isCreative());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> Roads.loaded(world, chunk.getPos()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> Travel.loaded(entity));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server -> LOG.info(Tensura.report()));
        if (System.getProperty("living_world.selftest") != null) {   // (see SelfTest: a look at what the real Tensura makes of us)
            SelfTest.register();
        }
        if (settings.roamingRaiderWeight > 0) {   // raiding parties on the move, away from any camp
            var wild = BiomeSelectors.foundInOverworld().and(BiomeSelectors.tag(BiomeTags.IS_FOREST).or(BiomeSelectors.tag(BiomeTags.IS_TAIGA))
                    .or(BiomeSelectors.tag(BiomeTags.IS_SAVANNA)).or(BiomeSelectors.tag(BiomeTags.IS_BADLANDS))
                    .or(c -> c.getBiomeKey().getValue().getPath().contains("plains")));
            BiomeModifications.addSpawn(wild, SpawnGroup.MONSTER, GRUNT, settings.roamingRaiderWeight, 2, 4);
            BiomeModifications.addSpawn(wild, SpawnGroup.MONSTER, BRUTE, Math.max(1, settings.roamingRaiderWeight / 3), 1, 1);
        }
        if (settings.wildCreatures > 0) {   // where each wild creature lives (WildEntity.canSpawn has the rest: darkness, distance, towns)
            wild(WildEntity.Kind.WISP, 12, 1, 3, "");
            wild(WildEntity.Kind.BONE_HOUND, 10, 2, 4, "plains", "forest", "taiga", "snowy", "savanna", "meadow");
            wild(WildEntity.Kind.THORNLING, 10, 2, 3, "forest", "jungle", "swamp", "grove", "meadow");
            wild(WildEntity.Kind.HEX_CROW, 8, 1, 3, "forest", "taiga", "plains", "windswept", "badlands");
            wild(WildEntity.Kind.GLOOM_MAW, 8, 1, 2, "");
            wild(WildEntity.Kind.CRAWLER, 4, 1, 1, "jungle", "badlands", "savanna", "desert");
            wild(WildEntity.Kind.MASK_WIDOW, 4, 1, 1, "dark_forest", "old_growth", "taiga", "jungle");
            wild(WildEntity.Kind.GAZER, 3, 1, 1, "swamp", "dark_forest", "badlands", "peaks", "windswept");
            wild(WildEntity.Kind.MIRE_LANTERN, 8, 1, 1, "swamp");
            wild(WildEntity.Kind.STITCHED_BRUTE, 3, 1, 1, "plains", "taiga", "snowy", "forest");
            wild(WildEntity.Kind.DEATHGUARD, 3, 1, 1, "plains", "badlands", "savanna", "desert", "snowy_plains");
            wild(WildEntity.Kind.HOLLOW_MAGUS, 2, 1, 1, "dark_forest", "swamp", "snowy", "badlands", "ice_spikes");
            wild(WildEntity.Kind.SOUL_STAG, 2, 1, 1, "forest", "taiga", "grove", "meadow");
            wild(WildEntity.Kind.STORM_ROC, 2, 1, 1, "peaks", "windswept", "plateau", "slopes", "meadow");
            wild(WildEntity.Kind.RIME_DRAKE, 2, 1, 1, "snowy", "frozen", "ice_spikes", "grove");
            wild(WildEntity.Kind.DUNE_DEVOURER, 2, 1, 1, "desert", "badlands");
            wild(WildEntity.Kind.SORROW_COLOSSUS, 1, 1, 1, "plains", "desert", "savanna", "snowy_plains");
        }
        LOG.info("Tensura: Living World ready ({}; settings in {})", Tensura.present() ? "Tensura found" : "Tensura is not on this server", Settings.path());
    }

    /** Lets a wild creature appear in the Overworld's biomes whose names have one of these words in them ("" is all of them, oceans and rivers apart). */
    private static void wild(WildEntity.Kind kind, int weight, int least, int most, String... words) {
        BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld().and(c -> {
            String path = c.getBiomeKey().getValue().getPath();
            if (path.contains("ocean") || path.contains("river") || path.contains("mushroom") || path.contains("deep_dark")) {
                return false;
            }
            for (String word : words) {
                if (path.contains(word)) {
                    return true;
                }
            }
            return false;
        }), SpawnGroup.MONSTER, WildEntity.TYPES.get(kind), weight, least, most);
    }

    private static Block block(String name, Block block) {
        Registry.register(Registries.BLOCK, id(name), block);
        Registry.register(Registries.ITEM, id(name), new BlockItem(block, new Item.Settings()));
        return block;
    }

    private static Item item(String name, Item item) {
        return Registry.register(Registries.ITEM, id(name), item);
    }
}
