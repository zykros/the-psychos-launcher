package zavi.psychotokens;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.GlobalPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The window a Psycho Warp opens: pick a player, or your grave. */
public class WarpHandler extends MenuHandler {
    private static final int ROWS = 3;
    private static final int GRAVE_SLOT = ROWS * 9 - 5; // middle of the bottom row
    private final List<UUID> targets = new ArrayList<>(); // by slot

    public WarpHandler(int syncId, PlayerInventory playerInventory, List<ServerPlayerEntity> others) {
        super(ROWS, syncId, playerInventory);
        for (ServerPlayerEntity other : others) {
            if (targets.size() >= (ROWS - 1) * 9) {
                break;
            }
            ItemStack head = new ItemStack(Items.PLAYER_HEAD);
            head.set(DataComponentTypes.PROFILE, new ProfileComponent(other.getGameProfile()));
            head.set(DataComponentTypes.CUSTOM_NAME, Text.literal(other.getGameProfile().getName()).styled(s -> s.withColor(Formatting.LIGHT_PURPLE).withBold(true).withItalic(false)));
            head.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                    Text.literal("Click to warp to them").styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)))));
            menu.setStack(targets.size(), head);
            targets.add(other.getUuid());
        }
        if (targets.isEmpty()) {
            ItemStack none = new ItemStack(Items.BARRIER);
            none.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Nobody else is online").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
            menu.setStack(4, none);
        }
        for (int i = (ROWS - 1) * 9; i < ROWS * 9; i++) {
            ItemStack pane = new ItemStack(Items.BLACK_STAINED_GLASS_PANE);
            pane.set(DataComponentTypes.CUSTOM_NAME, Text.literal(" "));
            menu.setStack(i, pane);
        }
        ItemStack grave = new ItemStack(Items.SKELETON_SKULL);
        Optional<GlobalPos> pos = playerInventory.player instanceof ServerPlayerEntity sp ? Warp.grave(sp) : Optional.empty();
        if (pos.isPresent()) {
            String where = pos.get().dimension().getValue().getPath().replace('_', ' ');
            grave.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Your grave").styled(s -> s.withColor(Formatting.LIGHT_PURPLE).withBold(true).withItalic(false)));
            grave.set(DataComponentTypes.LORE, new LoreComponent(List.of(
                    Text.literal("Where you last died: " + pos.get().pos().toShortString() + " in the " + where).styled(s -> s.withColor(Formatting.GRAY).withItalic(false)),
                    Text.literal("Click to warp there").styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)))));
        } else {
            grave.set(DataComponentTypes.CUSTOM_NAME, Text.literal("No grave: you have not died").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
        }
        menu.setStack(GRAVE_SLOT, grave);
    }

    @Override
    protected void onPick(int slot, PlayerEntity player) {
        if (!(player instanceof ServerPlayerEntity sp)) {
            return;
        }
        boolean went = false;
        if (slot == GRAVE_SLOT) {
            went = Warp.toGrave(sp);
        } else if (slot < targets.size()) {
            ServerPlayerEntity target = sp.getServer() == null ? null : sp.getServer().getPlayerManager().getPlayer(targets.get(slot));
            went = Warp.toPlayer(sp, target);
        }
        if (went) {
            sp.closeHandledScreen();
        }
    }
}
