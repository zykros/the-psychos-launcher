package zavi.psychotokens;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * A one-button window: it says what is about to happen and does it when
 * the button is clicked, so a stray right-click does not use an item up.
 * If it cannot be done, the button is a "no" sign saying why.
 */
public class ConfirmHandler extends MenuHandler {
    public static final int BUTTON_SLOT = 4;
    private final Predicate<ServerPlayerEntity> action;

    /** A button that does something. */
    public ConfirmHandler(int syncId, PlayerInventory playerInventory, Item icon, Formatting colour, String title, List<String> details, Predicate<ServerPlayerEntity> action) {
        super(1, syncId, playerInventory);
        this.action = action;
        ItemStack button = new ItemStack(icon);
        button.set(DataComponentTypes.CUSTOM_NAME, Text.literal(title).styled(s -> s.withColor(colour).withBold(true).withItalic(false)));
        List<Text> lore = new ArrayList<>();
        for (String line : details) {
            lore.add(Text.literal(line).styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
        }
        if (action != null) {
            lore.add(Text.literal("Click to do it").styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)));
        }
        button.set(DataComponentTypes.LORE, new LoreComponent(lore));
        menu.setStack(BUTTON_SLOT, button);
    }

    /** A sign saying why it cannot be done. */
    public ConfirmHandler(int syncId, PlayerInventory playerInventory, String why) {
        this(syncId, playerInventory, Items.BARRIER, Formatting.GRAY, "Not now", List.of(why), null);
    }

    @Override
    protected void onPick(int slot, PlayerEntity player) {
        if (slot == BUTTON_SLOT && action != null && player instanceof ServerPlayerEntity sp && action.test(sp)) {
            sp.closeHandledScreen();
        }
    }
}
