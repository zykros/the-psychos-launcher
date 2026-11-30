package zavi.psychotokens;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.SlotActionType;

/**
 * A chest-style window used as a menu: its own slots show things to click
 * and can never be taken from or added to. The player's inventory below
 * works as usual, apart from the shortcuts that would move items into the
 * menu (shift-click, double-click gathering, dragging, hotbar swaps).
 */
public abstract class MenuHandler extends GenericContainerScreenHandler {
    protected final SimpleInventory menu;
    protected final int menuSlots;

    protected MenuHandler(int rows, int syncId, PlayerInventory playerInventory) {
        this(rows, syncId, playerInventory, new SimpleInventory(rows * 9));
    }

    private MenuHandler(int rows, int syncId, PlayerInventory playerInventory, SimpleInventory menu) {
        super(type(rows), syncId, playerInventory, menu, rows);
        this.menu = menu;
        this.menuSlots = rows * 9;
    }

    private static ScreenHandlerType<GenericContainerScreenHandler> type(int rows) {
        return switch (rows) {
            case 1 -> ScreenHandlerType.GENERIC_9X1;
            case 2 -> ScreenHandlerType.GENERIC_9X2;
            case 3 -> ScreenHandlerType.GENERIC_9X3;
            case 4 -> ScreenHandlerType.GENERIC_9X4;
            case 5 -> ScreenHandlerType.GENERIC_9X5;
            default -> ScreenHandlerType.GENERIC_9X6;
        };
    }

    /** A menu slot was clicked. */
    protected abstract void onPick(int slot, PlayerEntity player);

    /** Called after anything that may have changed what the menu should show. */
    protected void refresh(PlayerEntity player) {}

    @Override
    public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity player) {
        if (slotIndex >= 0 && slotIndex < menuSlots) {
            if (actionType == SlotActionType.PICKUP || actionType == SlotActionType.QUICK_MOVE) {
                onPick(slotIndex, player);
            }
            refresh(player);
            this.syncState(); // the player's game guessed what the click would do; put it right
            return;
        }
        if (actionType != SlotActionType.PICKUP && actionType != SlotActionType.THROW && actionType != SlotActionType.CLONE) {
            refresh(player);
            this.syncState();
            return;
        }
        super.onSlotClick(slotIndex, button, actionType, player);
        refresh(player);
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        return true;
    }
}
