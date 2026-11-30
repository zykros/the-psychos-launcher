package zavi.psychotokens;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Rarity;

import java.util.List;

/**
 * The Psycho Token itself. It is an ordinary item carrying a hidden mark,
 * a name and a glow, rather than a new kind of item: that is what lets the
 * mod run on the server alone, with nothing for players to install.
 */
public final class Tokens {
    private static final String MARK = "psycho_token";
    /**
     * Tells the game which picture to draw. Players who have the mod (the
     * launcher's sync gives it to them) see the Psychos face; anyone
     * without it sees a glowing gold nugget, and everything still works.
     */
    public static final int MODEL = 7701;

    private Tokens() {}

    public static ItemStack create(int count) {
        ItemStack stack = new ItemStack(Items.GOLD_NUGGET, Math.max(1, Math.min(64, count)));
        NbtCompound tag = new NbtCompound();
        tag.putBoolean(MARK, true);
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(tag));
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Psycho Token").styled(s -> s.withColor(Formatting.GREEN).withBold(true).withItalic(false)));
        stack.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                Text.literal("A rare drop from monsters.").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)),
                Text.literal("Right-click to open the shop.").styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)))));
        stack.set(DataComponentTypes.CUSTOM_MODEL_DATA, new CustomModelDataComponent(MODEL));
        stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponentTypes.RARITY, Rarity.EPIC);
        return stack;
    }

    public static boolean isToken(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.isOf(Items.GOLD_NUGGET)) {
            return false;
        }
        NbtComponent data = stack.get(DataComponentTypes.CUSTOM_DATA);
        return data != null && data.contains(MARK);
    }

    /** How many tokens the player is carrying. */
    public static int count(PlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        int total = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (isToken(s)) {
                total += s.getCount();
            }
        }
        return total;
    }

    /** Takes tokens from the player; false (and nothing taken) if they do not have enough. */
    public static boolean take(PlayerEntity player, int amount) {
        if (amount <= 0) {
            return true;
        }
        if (count(player) < amount) {
            return false;
        }
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.size() && amount > 0; i++) {
            ItemStack s = inv.getStack(i);
            if (isToken(s)) {
                int used = Math.min(amount, s.getCount());
                s.decrement(used);
                amount -= used;
            }
        }
        inv.markDirty();
        return true;
    }

    /** Gives tokens to the player, dropping at their feet what does not fit. */
    public static void give(PlayerEntity player, int amount) {
        while (amount > 0) {
            int n = Math.min(64, amount);
            player.getInventory().offerOrDrop(create(n));
            amount -= n;
        }
    }
}
