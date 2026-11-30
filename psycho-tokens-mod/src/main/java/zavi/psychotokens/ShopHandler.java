package zavi.psychotokens;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The shop: a chest-style window whose top rows show what is for sale.
 * Clicking an offer buys it. Nothing can be taken out of or put into the
 * shop's own slots; the player's inventory below works as usual, apart from
 * the shortcuts that would move items into the shop.
 */
public class ShopHandler extends GenericContainerScreenHandler {
    private static final int ROWS = 6;
    private static final int SHOP_SLOTS = ROWS * 9;
    private static final int BALANCE_SLOT = SHOP_SLOTS - 5; // middle of the bottom row

    private final SimpleInventory shop;
    private final List<Config.Offer> offers = new ArrayList<>(); // by slot; null where there is none

    public ShopHandler(int syncId, PlayerInventory playerInventory, Config config) {
        this(syncId, playerInventory, new SimpleInventory(SHOP_SLOTS), config);
    }

    private ShopHandler(int syncId, PlayerInventory playerInventory, SimpleInventory shop, Config config) {
        super(ScreenHandlerType.GENERIC_9X6, syncId, playerInventory, shop, ROWS);
        this.shop = shop;
        for (int i = 0; i < SHOP_SLOTS; i++) {
            offers.add(null);
        }
        int slot = 0;
        for (Config.Offer offer : config.shop) {
            if (slot >= SHOP_SLOTS - 9) {
                break; // the bottom row is kept for the balance
            }
            ItemStack shown = display(offer);
            if (shown.isEmpty()) {
                continue; // an item this server does not have (a typo, or a mod that was removed)
            }
            shop.setStack(slot, shown);
            offers.set(slot, offer);
            slot++;
        }
        for (int i = SHOP_SLOTS - 9; i < SHOP_SLOTS; i++) {
            shop.setStack(i, filler());
        }
        showBalance(playerInventory.player);
    }

    private static Optional<Item> item(String id) {
        Identifier ident = Identifier.tryParse(id == null ? "" : id.trim());
        if (ident == null) {
            return Optional.empty();
        }
        return Registries.ITEM.getOrEmpty(ident).filter(i -> i != Items.AIR);
    }

    /** The stack actually handed over for an offer (empty if the item does not exist). */
    private static ItemStack goods(Config.Offer offer) {
        Optional<Item> it = item(offer.item);
        if (it.isEmpty() || offer.count < 1) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(it.get(), Math.min(offer.count, it.get().getMaxCount() * 9));
    }

    /** The stack shown in the shop for an offer: the goods, with the price underneath. */
    private static ItemStack display(Config.Offer offer) {
        ItemStack goods = goods(offer);
        if (goods.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack shown = goods.copyWithCount(Math.min(goods.getCount(), goods.getMaxCount()));
        int price = Math.max(0, offer.price);
        List<Text> lore = new ArrayList<>();
        lore.add(Text.literal("You get: " + goods.getCount()).styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
        lore.add(Text.literal("Price: " + price + (price == 1 ? " Psycho Token" : " Psycho Tokens")).styled(s -> s.withColor(Formatting.GREEN).withItalic(false)));
        lore.add(Text.literal("Click to buy").styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)));
        shown.set(DataComponentTypes.LORE, new LoreComponent(lore));
        return shown;
    }

    private static ItemStack filler() {
        ItemStack pane = new ItemStack(Items.BLACK_STAINED_GLASS_PANE);
        pane.set(DataComponentTypes.CUSTOM_NAME, Text.literal(" "));
        return pane;
    }

    private void showBalance(PlayerEntity player) {
        int have = Tokens.count(player);
        ItemStack balance = Tokens.create(Math.max(1, Math.min(64, have)));
        balance.set(DataComponentTypes.CUSTOM_NAME, Text.literal("You have " + have + (have == 1 ? " Psycho Token" : " Psycho Tokens"))
                .styled(s -> s.withColor(Formatting.GREEN).withBold(true).withItalic(false)));
        balance.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                Text.literal("Monsters drop them now and then.").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)))));
        shop.setStack(BALANCE_SLOT, balance);
    }

    @Override
    public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity player) {
        boolean inShop = slotIndex >= 0 && slotIndex < SHOP_SLOTS;
        if (inShop) {
            if (actionType == SlotActionType.PICKUP || actionType == SlotActionType.QUICK_MOVE) {
                buy(slotIndex, player);
            }
            resync(player);
            return;
        }
        // In the player's own inventory: allow ordinary moving about, but not
        // the shortcuts that reach into the shop (shift-click, double-click
        // gathering, dragging across slots, swapping with the hotbar).
        if (actionType != SlotActionType.PICKUP && actionType != SlotActionType.THROW && actionType != SlotActionType.CLONE) {
            resync(player);
            return;
        }
        super.onSlotClick(slotIndex, button, actionType, player);
        showBalance(player);
    }

    private void buy(int slot, PlayerEntity player) {
        Config.Offer offer = offers.get(slot);
        if (offer == null) {
            return;
        }
        ItemStack goods = goods(offer);
        if (goods.isEmpty()) {
            return;
        }
        int price = Math.max(0, offer.price);
        if (!Tokens.take(player, price)) {
            int have = Tokens.count(player);
            player.sendMessage(Text.literal("That costs " + price + " Psycho Token" + (price == 1 ? "" : "s") + "; you have " + have + ".").formatted(Formatting.RED), false);
            sound(player, false);
            return;
        }
        Text name = goods.getName();
        int count = goods.getCount();
        // Hand it over in normal-sized stacks; what does not fit drops at the player's feet.
        while (!goods.isEmpty()) {
            player.getInventory().offerOrDrop(goods.split(goods.getMaxCount()));
        }
        player.sendMessage(Text.literal("Bought " + count + " × ").formatted(Formatting.GREEN).append(name)
                .append(Text.literal(" for " + price + " Psycho Token" + (price == 1 ? "" : "s") + ".").formatted(Formatting.GREEN)), false);
        sound(player, true);
        showBalance(player);
    }

    private static void sound(PlayerEntity player, boolean ok) {
        if (player instanceof ServerPlayerEntity sp) {
            sp.playSoundToPlayer(ok ? SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP : SoundEvents.ENTITY_VILLAGER_NO, SoundCategory.PLAYERS, 0.8f, 1.0f);
        }
    }

    /** The player's game guessed what the click would do; put it right. */
    private void resync(PlayerEntity player) {
        showBalance(player);
        this.syncState();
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
