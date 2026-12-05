package zavi.livingarmor;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * Reads what a piece of equipment really is from the item itself: the
 * attribute numbers it gives in its slot, how worn it is and its
 * enchantments. Nothing here knows any material by name, so any mod's
 * armor and weapons are read the same way as the game's own.
 */
public final class Gear {
    public static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private Gear() {}

    /** The plain amount an item adds to an attribute while in a slot (multiplying modifiers are left out: there is no base to multiply). */
    public static double gives(ItemStack stack, EquipmentSlot slot, Holder<Attribute> attribute) {
        if (stack.isEmpty()) {
            return 0;
        }
        double[] sum = {0};
        stack.forEachModifier(slot, (holder, modifier) -> {
            if (holder.equals(attribute) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
                sum[0] += modifier.amount();
            }
        });
        return sum[0];
    }

    public static double armor(ItemStack stack, EquipmentSlot slot) {
        return gives(stack, slot, Attributes.ARMOR);
    }

    public static double toughness(ItemStack stack, EquipmentSlot slot) {
        return gives(stack, slot, Attributes.ARMOR_TOUGHNESS);
    }

    public static double knockback(ItemStack stack, EquipmentSlot slot) {
        return gives(stack, slot, Attributes.KNOCKBACK_RESISTANCE);
    }

    /** What a weapon adds to a bare hand's blow. */
    public static double damage(ItemStack stack) {
        return gives(stack, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE);
    }

    /** What a weapon adds to (usually takes from) a bare hand's 4 swings a second. */
    public static double speed(ItemStack stack) {
        return gives(stack, EquipmentSlot.MAINHAND, Attributes.ATTACK_SPEED);
    }

    /** How whole an item is: 1 for new or unbreakable, towards 0 as it wears out. */
    public static double condition(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        if (!stack.isDamageableItem()) {
            return 1;
        }
        return 1.0 - (double) stack.getDamageValue() / stack.getMaxDamage();
    }

    /** The level of an enchantment on an item, 0 if it has none. */
    public static int level(ItemStack stack, ResourceKey<Enchantment> enchantment) {
        if (stack.isEmpty()) {
            return 0;
        }
        ItemEnchantments all = stack.getEnchantments();
        for (Holder<Enchantment> holder : all.keySet()) {
            if (holder.is(enchantment)) {
                return all.getLevel(holder);
            }
        }
        return 0;
    }

    /** All the levels of every enchantment on an item, added up: a rough measure of how enchanted it is. */
    public static int enchantedness(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        int sum = 0;
        ItemEnchantments all = stack.getEnchantments();
        for (Holder<Enchantment> holder : all.keySet()) {
            sum += all.getLevel(holder);
        }
        return sum;
    }

    public static boolean fits(ItemStack stack, EquipmentSlot slot) {
        return !stack.isEmpty() && slotOf(stack) == slot;
    }

    /** Where the game says a thing is worn; the main hand for what is not worn at all. */
    public static EquipmentSlot slotOf(ItemStack stack) {
        net.minecraft.world.item.Equipable worn = net.minecraft.world.item.Equipable.get(stack);
        return worn == null ? EquipmentSlot.MAINHAND : worn.getEquipmentSlot();
    }

    static EquipmentSlotGroup group(EquipmentSlot slot) {
        return EquipmentSlotGroup.bySlot(slot);
    }
}
