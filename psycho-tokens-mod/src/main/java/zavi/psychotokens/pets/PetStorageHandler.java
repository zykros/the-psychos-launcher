package zavi.psychotokens.pets;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;

/**
 * The window onto the storage a player's pets share: a big chest. The top
 * five rows are storage (45 slots a page); slots the storage has not grown
 * into yet are greyed out. The bottom row is buttons: pages, whether the
 * pet picks things up, and the way to the pets screen.
 */
public class PetStorageHandler extends ScreenHandler {
    private static final int ROWS = 6, STORE = PetBag.PAGE, PREV = 45, PICKUP = 47, INFO = 49, PETS = 51, NEXT = 53;
    private final PetBag.Of bag;
    private final ServerPlayerEntity owner;
    private final int page;
    private final Page view = new Page();

    /** The page of storage, and the row of buttons, as the chest's contents. */
    private final class Page implements Inventory {
        @Override
        public int size() {
            return ROWS * 9;
        }

        @Override
        public boolean isEmpty() {
            return false;
        }

        @Override
        public ItemStack getStack(int slot) {
            if (slot >= STORE) {
                return button(slot);
            }
            return unlocked(slot) ? bag.storage.get(page * STORE + slot) : locked();
        }

        @Override
        public ItemStack removeStack(int slot, int amount) {
            if (!unlocked(slot)) {
                return ItemStack.EMPTY;
            }
            ItemStack out = bag.storage.get(page * STORE + slot).split(amount);
            markDirty();
            return out;
        }

        @Override
        public ItemStack removeStack(int slot) {
            if (!unlocked(slot)) {
                return ItemStack.EMPTY;
            }
            ItemStack out = bag.storage.set(page * STORE + slot, ItemStack.EMPTY);
            markDirty();
            return out;
        }

        @Override
        public void setStack(int slot, ItemStack stack) {
            if (unlocked(slot)) {
                bag.storage.set(page * STORE + slot, stack);
                markDirty();
            }
        }

        @Override
        public void markDirty() {
            PetBag.changed(owner);
        }

        @Override
        public boolean canPlayerUse(PlayerEntity player) {
            return true;
        }

        @Override
        public void clear() {}
    }

    /** A slot of the chest: storage that can be used, storage still locked, or a button. */
    private final class BagSlot extends Slot {
        BagSlot(int index, int x, int y) {
            super(view, index, x, y);
        }

        @Override
        public boolean canInsert(ItemStack stack) {
            return unlocked(getIndex());
        }

        @Override
        public boolean canTakeItems(PlayerEntity player) {
            return unlocked(getIndex());
        }
    }

    public PetStorageHandler(int syncId, PlayerInventory playerInventory, ServerPlayerEntity owner, int page) {
        super(ScreenHandlerType.GENERIC_9X6, syncId);
        this.owner = owner;
        this.bag = PetBag.of(owner);
        this.page = Math.max(0, Math.min(pages() - 1, page));
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new BagSlot(col + row * 9, 8 + col * 18, 18 + row * 18));
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 140 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, 8 + col * 18, 198));
        }
    }

    /** How many pages there are to look at: those the storage reaches into. */
    private int pages() {
        return Math.max(1, (bag.capacity() + STORE - 1) / STORE);
    }

    private boolean unlocked(int slot) {
        return slot >= 0 && slot < STORE && page * STORE + slot < bag.capacity();
    }

    private static ItemStack named(Item item, Formatting colour, String name, String... lines) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal(name).styled(s -> s.withColor(colour).withBold(true).withItalic(false)));
        List<Text> lore = new ArrayList<>();
        for (String line : lines) {
            lore.add(Text.literal(line).styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
        }
        stack.set(DataComponentTypes.LORE, new LoreComponent(lore));
        return stack;
    }

    private static ItemStack locked() {
        return named(Items.GRAY_STAINED_GLASS_PANE, Formatting.DARK_GRAY, "Locked", "Pull a pet you already have", "to grow the storage.");
    }

    private ItemStack button(int slot) {
        return switch (slot) {
            case PREV -> page > 0 ? named(Items.ARROW, Formatting.WHITE, "Previous page") : filler();
            case NEXT -> page < pages() - 1 ? named(Items.ARROW, Formatting.WHITE, "Next page") : filler();
            case PICKUP -> bag.pickup
                    ? named(Items.HOPPER, Formatting.GREEN, "Picking things up: ON", "Your pet fetches items lying near you", "and puts them in here.", "Click to turn off.")
                    : named(Items.BARRIER, Formatting.RED, "Picking things up: OFF", "Click to turn on.");
            case INFO -> named(Items.CHEST, Formatting.GOLD, "Pet Storage: level " + bag.level,
                    bag.capacity() + " slots, " + bag.used() + " in use. Page " + (page + 1) + " of " + pages() + ".",
                    bag.needed() == 0 ? "As big as it gets." : "Next level: " + bag.progress + " of " + bag.needed() + " (from pets you pull again).",
                    "All your pets share this storage.");
            case PETS -> named(Items.SLIME_BALL, Formatting.LIGHT_PURPLE, "Pets and gacha", "Choose your pet, see your collection,", "and pull for more.");
            default -> filler();
        };
    }

    private static ItemStack filler() {
        ItemStack pane = new ItemStack(Items.BLACK_STAINED_GLASS_PANE);
        pane.set(DataComponentTypes.CUSTOM_NAME, Text.literal(" "));
        return pane;
    }

    public static void open(ServerPlayerEntity player, int page) {
        PetBag.Of bag = PetBag.of(player);
        if (bag.waiting()) { // the pet is at the grave, and the storage with it
            PetGraves.remind(player);
            return;
        }
        int pages = Math.max(1, (bag.capacity() + STORE - 1) / STORE);
        int at = Math.max(0, Math.min(pages - 1, page));
        player.openHandledScreen(new SimpleNamedScreenHandlerFactory((syncId, inventory, p) -> new PetStorageHandler(syncId, inventory, player, at),
                Text.literal("Pet Storage" + (pages > 1 ? " (" + (at + 1) + "/" + pages + ")" : ""))));
        PetCompanions.sound(player, "pet.storage", 0.7f, 1f);
    }

    @Override
    public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity player) {
        if (slotIndex >= STORE && slotIndex < ROWS * 9) { // the row of buttons
            if (actionType == SlotActionType.PICKUP || actionType == SlotActionType.QUICK_MOVE) {
                switch (slotIndex) {
                    case PREV -> {
                        if (page > 0) {
                            open(owner, page - 1);
                        }
                    }
                    case NEXT -> {
                        if (page < pages() - 1) {
                            open(owner, page + 1);
                        }
                    }
                    case PICKUP -> {
                        bag.pickup = !bag.pickup;
                        PetBag.changed(owner);
                    }
                    case PETS -> {
                        owner.closeHandledScreen();
                        PetNet.open(owner);
                    }
                    default -> {}
                }
            }
            syncState();
            return;
        }
        if (slotIndex >= 0 && slotIndex < STORE && !unlocked(slotIndex)) { // a locked slot: nothing in, nothing out
            syncState();
            return;
        }
        super.onSlotClick(slotIndex, button, actionType, player);
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasStack() || (index < ROWS * 9 && !unlocked(index))) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getStack();
        ItemStack before = stack.copy();
        if (index < STORE) {
            if (!insertItem(stack, ROWS * 9, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!insertItem(stack, 0, STORE, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setStack(ItemStack.EMPTY);
        } else {
            slot.markDirty();
        }
        PetBag.changed(owner);
        return before;
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        return !bag.waiting(); // shut the moment its owner dies
    }
}
