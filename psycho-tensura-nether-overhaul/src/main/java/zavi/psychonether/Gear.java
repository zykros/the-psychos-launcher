package zavi.psychonether;

import net.minecraft.block.Block;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.ArmorMaterial;
import net.minecraft.item.AxeItem;
import net.minecraft.item.HoeItem;
import net.minecraft.item.Item;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.ShovelItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.recipe.Ingredient;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Rarity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Tools and armour of demonite, the rarest thing in the Nether's rock.
 *
 * How strong they are depends on the company they keep. Tensura's metals
 * are far beyond the game's own (its best, hihi'irokane, has 3600 uses, a
 * speed of 27 and 76 more damage, where netherite has 2031, 9 and 4;
 * read from tensura-fabric 2.0.1.5), so on a server with Tensura demonite
 * is set in that league: about two thirds of hihi'irokane's damage to start
 * with, because beside Tensura the gear also grows with its wearer's EP, up
 * to twice as strong (see GearPower), which takes it well past hihi'irokane.
 * Without Tensura those numbers would be absurd, and it is a step above
 * netherite instead, and does not grow.
 */
public final class Gear {
    public static final List<Item> ALL = new ArrayList<>();
    public static Item SWORD, PICKAXE, AXE, SHOVEL, HOE, HELMET, CHESTPLATE, LEGGINGS, BOOTS;

    private Gear() {}

    /** The numbers behind the tools: {uses, speed, extra damage, enchantability}. */
    public static float[] tool(boolean tensura) {
        return tensura ? new float[]{4000, 28, 48, 50} : new float[]{2600, 10, 5, 18};
    }

    /** The numbers behind the armour: {helmet, chestplate, leggings, boots, toughness, knockback resistance, enchantability}. */
    public static float[] armour(boolean tensura) {
        return tensura ? new float[]{4, 9, 7, 4, 5f, 0.2f, 48} : new float[]{4, 9, 7, 4, 4f, 0.15f, 18};
    }

    public static void register() {
        float[] t = tool(Tensura.present());
        ToolMaterial demonite = new ToolMaterial() {
            @Override
            public int getDurability() {
                return (int) t[0];
            }

            @Override
            public float getMiningSpeedMultiplier() {
                return t[1];
            }

            @Override
            public float getAttackDamage() {
                return t[2];
            }

            @Override
            public TagKey<Block> getInverseTag() {
                return BlockTags.INCORRECT_FOR_NETHERITE_TOOL;
            }

            @Override
            public int getEnchantability() {
                return (int) t[3];
            }

            @Override
            public Ingredient getRepairIngredient() {
                return Ingredient.ofItems(PsychoNether.DEMONITE);
            }
        };
        SWORD = add("demonite_sword", new SwordItem(demonite, settings().attributeModifiers(SwordItem.createAttributeModifiers(demonite, 3, -2.4f))));
        PICKAXE = add("demonite_pickaxe", new PickaxeItem(demonite, settings().attributeModifiers(PickaxeItem.createAttributeModifiers(demonite, 1f, -2.8f))));
        AXE = add("demonite_axe", new AxeItem(demonite, settings().attributeModifiers(AxeItem.createAttributeModifiers(demonite, 5f, -3f))));
        SHOVEL = add("demonite_shovel", new ShovelItem(demonite, settings().attributeModifiers(ShovelItem.createAttributeModifiers(demonite, 1.5f, -3f))));
        HOE = add("demonite_hoe", new HoeItem(demonite, settings().attributeModifiers(HoeItem.createAttributeModifiers(demonite, -t[2], 0f))));

        float[] a = armour(Tensura.present());
        Map<ArmorItem.Type, Integer> defence = new EnumMap<>(ArmorItem.Type.class);
        defence.put(ArmorItem.Type.HELMET, (int) a[0]);
        defence.put(ArmorItem.Type.CHESTPLATE, (int) a[1]);
        defence.put(ArmorItem.Type.LEGGINGS, (int) a[2]);
        defence.put(ArmorItem.Type.BOOTS, (int) a[3]);
        defence.put(ArmorItem.Type.BODY, (int) a[1]);
        RegistryEntry<ArmorMaterial> material = Registry.registerReference(Registries.ARMOR_MATERIAL, PsychoNether.id("demonite"),
                new ArmorMaterial(defence, (int) a[6], SoundEvents.ITEM_ARMOR_EQUIP_NETHERITE, () -> Ingredient.ofItems(PsychoNether.DEMONITE),
                        List.of(new ArmorMaterial.Layer(PsychoNether.id("demonite"))), a[4], a[5]));
        HELMET = add("demonite_helmet", new ArmorItem(material, ArmorItem.Type.HELMET, settings().maxDamage(ArmorItem.Type.HELMET.getMaxDamage(50))));
        CHESTPLATE = add("demonite_chestplate", new ArmorItem(material, ArmorItem.Type.CHESTPLATE, settings().maxDamage(ArmorItem.Type.CHESTPLATE.getMaxDamage(50))));
        LEGGINGS = add("demonite_leggings", new ArmorItem(material, ArmorItem.Type.LEGGINGS, settings().maxDamage(ArmorItem.Type.LEGGINGS.getMaxDamage(50))));
        BOOTS = add("demonite_boots", new ArmorItem(material, ArmorItem.Type.BOOTS, settings().maxDamage(ArmorItem.Type.BOOTS.getMaxDamage(50))));
    }

    private static Item.Settings settings() {
        return new Item.Settings().fireproof().rarity(Rarity.EPIC);
    }

    private static Item add(String name, Item item) {
        ALL.add(item);
        return Registry.register(Registries.ITEM, PsychoNether.id(name), item);
    }
}
