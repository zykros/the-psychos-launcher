package zavi.psychotokens;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * The window a Psycho Home opens: one button showing where home is, so a
 * stray right-click does not use the warp up.
 */
public class HomeHandler extends MenuHandler {
    public static final int HOME_SLOT = 4;

    public HomeHandler(int syncId, PlayerInventory playerInventory) {
        super(1, syncId, playerInventory);
        ItemStack button;
        if (playerInventory.player instanceof ServerPlayerEntity sp && Warp.home(sp) != null) {
            BlockPos pos = sp.getSpawnPointPosition();
            button = new ItemStack(Items.RED_BED);
            button.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Your home").styled(s -> s.withColor(Formatting.AQUA).withBold(true).withItalic(false)));
            button.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                    Text.literal(pos.toShortString() + " in the " + sp.getSpawnPointDimension().getValue().getPath().replace('_', ' ')).styled(s -> s.withColor(Formatting.GRAY).withItalic(false)),
                    Text.literal("Click to warp there").styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)))));
        } else {
            button = new ItemStack(Items.BARRIER);
            button.set(DataComponentTypes.CUSTOM_NAME, Text.literal("No home to warp to").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
            button.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                    Text.literal("Sleep in a bed (or use a respawn anchor) to save one.").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)))));
        }
        menu.setStack(HOME_SLOT, button);
    }

    @Override
    protected void onPick(int slot, PlayerEntity player) {
        if (slot == HOME_SLOT && player instanceof ServerPlayerEntity sp && Warp.toHome(sp)) {
            sp.closeHandledScreen();
        }
    }
}
