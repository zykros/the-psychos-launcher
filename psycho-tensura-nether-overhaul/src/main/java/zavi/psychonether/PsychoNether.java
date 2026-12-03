package zavi.psychonether;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnLocationTypes;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterials;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import net.minecraft.world.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.EnumMap;
import java.util.Map;

/**
 * Psycho Tensura Nether Overhaul: the Nether as a land of demons, for a
 * pack built around Tensura. See the README for what is in it.
 */
public class PsychoNether implements ModInitializer {
    public static final String ID = "psycho_nether";
    public static final Logger LOG = LoggerFactory.getLogger(ID);
    private static volatile Settings settings = new Settings();
    private static final Map<Rank, EntityType<DemonEntity>> TYPES = new EnumMap<>(Rank.class);

    public static EntityType<CitizenEntity> CITIZEN;
    public static EntityType<DragonEntity> DRAGON;
    public static EntityType<CalamityEntity> CALAMITY;
    public static EntityType<HellfangEntity> HELLFANG;
    public static EntityType<TyrantEntity> TYRANT;
    public static EntityType<OozeEntity> OOZE;
    public static EntityType<JesterEntity> JESTER;
    public static EntityType<ReaverEntity> REAVER;
    public static EntityType<GuardEntity> GUARD;
    public static Block QUEST_BOARD, PLASTER, DEMONITE_ORE, AURA_MOSS, EMBER_STONE, GRAVE_SOIL, SPIRIT_CRYSTAL, ABYSS_GRASS;
    public static Block DEMON_ALTAR, AURA_CRYSTAL, ABYSS_STONE, ABYSS_BRICKS, ABYSS_TILES, DEMON_LANTERN, SOULBLOOM, EMBERTHORN;
    public static Item DEMONITE, DEMON_HORN, DEMON_CORE, PRIMORDIAL_SIGIL, PRIMORDIAL_HEART, ABYSSAL_BLADE;

    public static Identifier id(String path) {
        return Identifier.of(ID, path);
    }

    public static Settings settings() {
        return settings;
    }

    public static EntityType<DemonEntity> type(Rank rank) {
        return TYPES.get(rank);
    }

    @Override
    public void onInitialize() {
        settings = Settings.load();
        Sounds.register();

        for (Rank rank : Rank.values()) {
            EntityType<DemonEntity> type = Registry.register(Registries.ENTITY_TYPE, id(rank.id),
                    EntityType.Builder.<DemonEntity>create((t, world) -> new DemonEntity(t, world, rank), SpawnGroup.MONSTER)
                            .dimensions(rank.width, rank.height).eyeHeight(rank.height * 0.87f).makeFireImmune().maxTrackingRange(10).build());
            TYPES.put(rank, type);
            FabricDefaultAttributeRegistry.register(type, DemonEntity.attributes(rank));
            if (!rank.bar() || rank == Rank.ARCH) {   // an Arch Demon now and then walks the land too
                SpawnRestriction.register(type, SpawnLocationTypes.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, DemonEntity::canSpawn);
            }
        }

        CITIZEN = Registry.register(Registries.ENTITY_TYPE, id("citizen"), EntityType.Builder.<CitizenEntity>create(CitizenEntity::new, SpawnGroup.MISC)
                .dimensions(0.6f, 1.95f).makeFireImmune().maxTrackingRange(10).build());
        FabricDefaultAttributeRegistry.register(CITIZEN, CitizenEntity.attributes());
        DRAGON = Registry.register(Registries.ENTITY_TYPE, id("abyss_dragon"), EntityType.Builder.<DragonEntity>create(DragonEntity::new, SpawnGroup.MONSTER)
                .dimensions(5.0f, 3.0f).makeFireImmune().maxTrackingRange(12).build());
        FabricDefaultAttributeRegistry.register(DRAGON, DragonEntity.attributes());
        CALAMITY = Registry.register(Registries.ENTITY_TYPE, id("calamity_dragon"), EntityType.Builder.<CalamityEntity>create(CalamityEntity::new, SpawnGroup.MONSTER)
                .dimensions(9.0f, 7.0f).makeFireImmune().maxTrackingRange(16).build());
        FabricDefaultAttributeRegistry.register(CALAMITY, CalamityEntity.attributes());
        TYRANT = Registry.register(Registries.ENTITY_TYPE, id("inferno_tyrant"), EntityType.Builder.<TyrantEntity>create(TyrantEntity::new, SpawnGroup.MONSTER)
                .dimensions(2.4f, 7.0f).eyeHeight(6.3f).makeFireImmune().maxTrackingRange(12).build());
        FabricDefaultAttributeRegistry.register(TYRANT, TyrantEntity.attributes());
        SpawnRestriction.register(TYRANT, SpawnLocationTypes.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, TyrantEntity::canSpawn);
        OOZE = Registry.register(Registries.ENTITY_TYPE, id("abyss_ooze"), EntityType.Builder.<OozeEntity>create(OozeEntity::new, SpawnGroup.MONSTER)
                .dimensions(1.1f, 1.9f).makeFireImmune().maxTrackingRange(8).build());
        FabricDefaultAttributeRegistry.register(OOZE, OozeEntity.attributes());
        SpawnRestriction.register(OOZE, SpawnLocationTypes.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, OozeEntity::canSpawn);
        JESTER = Registry.register(Registries.ENTITY_TYPE, id("moon_jester"), EntityType.Builder.<JesterEntity>create(JesterEntity::new, SpawnGroup.MONSTER)
                .dimensions(1.1f, 3.6f).eyeHeight(3.2f).makeFireImmune().maxTrackingRange(12).build());
        FabricDefaultAttributeRegistry.register(JESTER, JesterEntity.attributes());
        SpawnRestriction.register(JESTER, SpawnLocationTypes.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, JesterEntity::canSpawn);
        HELLFANG = Registry.register(Registries.ENTITY_TYPE, id("hellfang"), EntityType.Builder.<HellfangEntity>create(HellfangEntity::new, SpawnGroup.MONSTER)
                .dimensions(1.5f, 1.7f).makeFireImmune().maxTrackingRange(10).build());
        FabricDefaultAttributeRegistry.register(HELLFANG, HellfangEntity.attributes());
        SpawnRestriction.register(HELLFANG, SpawnLocationTypes.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, HellfangEntity::canSpawn);
        REAVER = Registry.register(Registries.ENTITY_TYPE, id("sky_reaver"), EntityType.Builder.<ReaverEntity>create(ReaverEntity::new, SpawnGroup.MONSTER)
                .dimensions(3.2f, 2.2f).makeFireImmune().maxTrackingRange(12).build());
        FabricDefaultAttributeRegistry.register(REAVER, ReaverEntity.attributes());
        SpawnRestriction.register(REAVER, SpawnLocationTypes.ON_GROUND, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, ReaverEntity::canSpawn);

        GUARD = Registry.register(Registries.ENTITY_TYPE, id("guard"), EntityType.Builder.<GuardEntity>create(GuardEntity::new, SpawnGroup.MISC)
                .dimensions(0.7f, 2.1f).makeFireImmune().maxTrackingRange(10).build());
        FabricDefaultAttributeRegistry.register(GUARD, GuardEntity.attributes());
        QUEST_BOARD = block("quest_board", new QuestBoardBlock(AbstractBlock.Settings.create().mapColor(MapColor.DARK_CRIMSON).strength(3.0f, 1200.0f).sounds(BlockSoundGroup.NETHER_WOOD)), Rarity.UNCOMMON);
        DEMONITE_ORE = block("demonite_ore", new net.minecraft.block.ExperienceDroppingBlock(net.minecraft.util.math.intprovider.UniformIntProvider.create(6, 12),
                AbstractBlock.Settings.create().mapColor(MapColor.DARK_RED).strength(30.0f, 1200.0f).requiresTool().luminance(s -> 4).sounds(BlockSoundGroup.NETHER_ORE)), Rarity.COMMON);
        AURA_MOSS = block("aura_moss", new Block(AbstractBlock.Settings.create().mapColor(MapColor.MAGENTA).strength(0.6f).luminance(s -> 4).sounds(BlockSoundGroup.MOSS_BLOCK)), Rarity.COMMON);
        EMBER_STONE = block("ember_stone", new Block(AbstractBlock.Settings.create().mapColor(MapColor.BLACK).strength(1.8f, 6.0f).requiresTool().luminance(s -> 6).sounds(BlockSoundGroup.BASALT)), Rarity.COMMON);
        GRAVE_SOIL = block("grave_soil", new Block(AbstractBlock.Settings.create().mapColor(MapColor.LIGHT_GRAY).strength(0.5f).sounds(BlockSoundGroup.SOUL_SOIL)), Rarity.COMMON);
        SPIRIT_CRYSTAL = block("spirit_crystal", new Block(AbstractBlock.Settings.create().mapColor(MapColor.CYAN).strength(1.5f).luminance(s -> 14).sounds(BlockSoundGroup.AMETHYST_BLOCK)), Rarity.UNCOMMON);
        ABYSS_GRASS = block("abyss_grass", new HellPlant(AbstractBlock.Settings.create().mapColor(MapColor.PURPLE).noCollision().breakInstantly().luminance(s -> 3)
                .sounds(BlockSoundGroup.ROOTS).offset(AbstractBlock.OffsetType.XZ).pistonBehavior(net.minecraft.block.piston.PistonBehavior.DESTROY).replaceable()), Rarity.COMMON);
        PLASTER = block("plaster", new Block(AbstractBlock.Settings.create().mapColor(MapColor.WHITE).strength(1.5f, 6.0f).requiresTool().sounds(BlockSoundGroup.STONE)), Rarity.COMMON);
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register(Quests::onDeath);

        DEMON_ALTAR = block("demon_altar", new DemonAltarBlock(AbstractBlock.Settings.create().mapColor(MapColor.BLACK)
                .strength(-1.0f, 3600000.0f).luminance(s -> 10).dropsNothing().sounds(BlockSoundGroup.NETHERITE)), Rarity.EPIC);
        AURA_CRYSTAL = block("aura_crystal", new Block(AbstractBlock.Settings.create().mapColor(MapColor.PURPLE)
                .strength(1.5f).luminance(s -> 12).sounds(BlockSoundGroup.AMETHYST_BLOCK)), Rarity.UNCOMMON);

        ABYSS_STONE = block("abyss_stone", new Block(AbstractBlock.Settings.create().mapColor(MapColor.BLACK).strength(2.0f, 6.0f).requiresTool().sounds(BlockSoundGroup.DEEPSLATE)), Rarity.COMMON);
        ABYSS_BRICKS = block("abyss_bricks", new Block(AbstractBlock.Settings.create().mapColor(MapColor.BLACK).strength(2.5f, 8.0f).requiresTool().sounds(BlockSoundGroup.DEEPSLATE_BRICKS)), Rarity.COMMON);
        ABYSS_TILES = block("abyss_tiles", new Block(AbstractBlock.Settings.create().mapColor(MapColor.PURPLE).strength(2.5f, 8.0f).requiresTool().sounds(BlockSoundGroup.DEEPSLATE_TILES)), Rarity.COMMON);
        DEMON_LANTERN = block("demon_lantern", new Block(AbstractBlock.Settings.create().mapColor(MapColor.MAGENTA).strength(1.0f).luminance(s -> 15).sounds(BlockSoundGroup.LANTERN)), Rarity.COMMON);
        SOULBLOOM = block("soulbloom", new HellPlant(AbstractBlock.Settings.create().mapColor(MapColor.CYAN).noCollision().breakInstantly().luminance(s -> 9)
                .sounds(BlockSoundGroup.GRASS).offset(AbstractBlock.OffsetType.XZ).pistonBehavior(net.minecraft.block.piston.PistonBehavior.DESTROY)), Rarity.COMMON);
        EMBERTHORN = block("emberthorn", new HellPlant.Thorn(AbstractBlock.Settings.create().mapColor(MapColor.ORANGE).noCollision().breakInstantly().luminance(s -> 6)
                .sounds(BlockSoundGroup.GRASS).offset(AbstractBlock.OffsetType.XZ).pistonBehavior(net.minecraft.block.piston.PistonBehavior.DESTROY)), Rarity.COMMON);

        DEMONITE = item("demonite", new Item(new Item.Settings().fireproof()));
        Gear.register();
        DEMON_HORN = item("demon_horn", new Item(new Item.Settings().food(new FoodComponent.Builder().nutrition(1).saturationModifier(0.1f).alwaysEdible()
                .statusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 600, 0), 1f).build())));
        DEMON_CORE = item("demon_core", new Item(new Item.Settings().rarity(Rarity.RARE).fireproof().component(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true)));
        PRIMORDIAL_SIGIL = item("primordial_sigil", new Item(new Item.Settings().rarity(Rarity.EPIC).fireproof().component(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true)));
        PRIMORDIAL_HEART = item("primordial_heart", new Item(new Item.Settings().rarity(Rarity.EPIC).fireproof().maxCount(1)
                .component(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true)
                .food(new FoodComponent.Builder().nutrition(8).saturationModifier(1.2f).alwaysEdible()
                        .statusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 12000, 1), 1f)
                        .statusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 12000, 1), 1f)
                        .statusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 12000, 0), 1f)
                        .statusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 2400, 1), 1f).build())));
        ABYSSAL_BLADE = item("abyssal_blade", new AbyssalBlade(new Item.Settings().rarity(Rarity.EPIC).fireproof()
                .attributeModifiers(SwordItem.createAttributeModifiers(ToolMaterials.NETHERITE, 5, -2.4f))));

        int[][] eggs = {{0xe678aa, 0xffd250}, {0x281e46, 0x9a4dff}, {0x7864c8, 0xc83c28}, {0xd6a064, 0x5a783c}, {0x1c1c22, 0xd01818}, {0x16121a, 0xbe1828},
                {0xb090e0, 0x40c0b0}, {0x40b050, 0x802030}, {0x3060d0, 0x802030}, {0xf0c030, 0x202028}, {0xe8e8f0, 0xc02030}, {0x101014, 0xc0c0c8}, {0xc01828, 0x203050}, {0x1a163a, 0x64b4ff}};
        for (Rank rank : Rank.values()) {
            item(rank.id + "_spawn_egg", new SpawnEggItem(type(rank), eggs[rank.ordinal()][0], eggs[rank.ordinal()][1], new Item.Settings()));
        }

        item("citizen_spawn_egg", new SpawnEggItem(CITIZEN, 0x3a8a4a, 0x7a3fb0, new Item.Settings()));
        item("guard_spawn_egg", new SpawnEggItem(GUARD, 0x4a7a3a, 0x50506a, new Item.Settings()));
        item("abyss_dragon_spawn_egg", new SpawnEggItem(DRAGON, 0x2a0810, 0xb040ff, new Item.Settings()));
        item("calamity_dragon_spawn_egg", new SpawnEggItem(CALAMITY, 0x10142c, 0x6aa8ff, new Item.Settings()));
        item("hellfang_spawn_egg", new SpawnEggItem(HELLFANG, 0x3e4269, 0xf0f2f8, new Item.Settings()));
        item("sky_reaver_spawn_egg", new SpawnEggItem(REAVER, 0x1c2a5a, 0x7fd8ff, new Item.Settings()));
        item("inferno_tyrant_spawn_egg", new SpawnEggItem(TYRANT, 0x5a3418, 0xff5a1e, new Item.Settings()));
        item("moon_jester_spawn_egg", new SpawnEggItem(JESTER, 0x17161c, 0xb04cff, new Item.Settings()));
        item("abyss_ooze_spawn_egg", new SpawnEggItem(OOZE, 0x2a2834, 0xd8e86a, new Item.Settings()));

        Registry.register(Registries.ITEM_GROUP, id("all"), FabricItemGroup.builder().icon(() -> new ItemStack(DEMON_CORE))
                .displayName(Text.translatable("itemGroup.psycho_nether")).entries((context, entries) -> {
                    for (Item item : new Item[]{DEMONITE, DEMON_HORN, DEMON_CORE, PRIMORDIAL_SIGIL, PRIMORDIAL_HEART, ABYSSAL_BLADE, DEMON_ALTAR.asItem(), AURA_CRYSTAL.asItem(),
                            ABYSS_STONE.asItem(), ABYSS_BRICKS.asItem(), ABYSS_TILES.asItem(), DEMON_LANTERN.asItem(), SOULBLOOM.asItem(), EMBERTHORN.asItem()}) {
                        entries.add(item);
                    }
                    for (Rank rank : Rank.values()) {
                        entries.add(Registries.ITEM.get(id(rank.id + "_spawn_egg")));
                    }
                    Gear.ALL.forEach(entries::add);
                    entries.add(QUEST_BOARD.asItem());
                    entries.add(PLASTER.asItem());
                    for (Block b : new Block[]{DEMONITE_ORE, AURA_MOSS, EMBER_STONE, GRAVE_SOIL, SPIRIT_CRYSTAL, ABYSS_GRASS}) {
                        entries.add(b.asItem());
                    }
                    entries.add(Registries.ITEM.get(id("citizen_spawn_egg")));
                    entries.add(Registries.ITEM.get(id("guard_spawn_egg")));
                    entries.add(Registries.ITEM.get(id("abyss_dragon_spawn_egg")));
                    entries.add(Registries.ITEM.get(id("calamity_dragon_spawn_egg")));
                    entries.add(Registries.ITEM.get(id("hellfang_spawn_egg")));
                    entries.add(Registries.ITEM.get(id("sky_reaver_spawn_egg")));
                    entries.add(Registries.ITEM.get(id("inferno_tyrant_spawn_egg")));
                    entries.add(Registries.ITEM.get(id("abyss_ooze_spawn_egg")));
                    entries.add(Registries.ITEM.get(id("moon_jester_spawn_egg")));
                }).build());

        Worldgen.register();

        ServerTickEvents.END_SERVER_TICK.register(Bolts::tick);
        ServerTickEvents.END_SERVER_TICK.register(Achievements::tick);
        ServerTickEvents.END_SERVER_TICK.register(GearPower::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(GearPower::clear);
        GearPower.register();
        ServerLifecycleEvents.SERVER_STOPPING.register(Bolts::clear);
        LOG.info("Psycho Tensura Nether Overhaul ready ({}; settings in {})", Tensura.present() ? "Tensura found" : "Tensura is not on this server", Settings.path());
    }

    private static Block block(String name, Block block, Rarity rarity) {
        Registry.register(Registries.BLOCK, id(name), block);
        Registry.register(Registries.ITEM, id(name), new BlockItem(block, new Item.Settings().rarity(rarity)));
        return block;
    }

    private static Item item(String name, Item item) {
        return Registry.register(Registries.ITEM, id(name), item);
    }
}
