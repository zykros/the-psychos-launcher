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

import java.util.List;

/** The window a Psycho Death opens: the player's saved death points, newest first. */
public class DeathHandler extends MenuHandler {
    private final List<Deaths.Point> points; // by slot

    public DeathHandler(int syncId, PlayerInventory playerInventory, List<Deaths.Point> points) {
        super(1, syncId, playerInventory);
        this.points = points.subList(0, Math.min(points.size(), 9));
        long now = System.currentTimeMillis();
        for (int i = 0; i < this.points.size(); i++) {
            Deaths.Point p = this.points.get(i);
            ItemStack skull = new ItemStack(Items.SKELETON_SKULL);
            String name = i == 0 ? "Your latest death" : "Death point " + (i + 1);
            skull.set(DataComponentTypes.CUSTOM_NAME, Text.literal(name).styled(s -> s.withColor(Formatting.RED).withBold(true).withItalic(false)));
            String where = p.pos().toShortString() + " in the " + p.dimension().getValue().getPath().replace('_', ' ');
            List<Text> lore = new java.util.ArrayList<>();
            lore.add(Text.literal(where).styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
            if (p.time() > 0) {
                lore.add(Text.literal(ago(now - p.time())).styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
            }
            if (playerInventory.player instanceof ServerPlayerEntity sp && Graves.graveNear(sp, p.dimension(), p.pos()) != null) {
                lore.add(Text.literal("Your grave is still there").styled(s -> s.withColor(Formatting.GREEN).withItalic(false)));
            }
            lore.add(Text.literal("Click to warp beside it").styled(s -> s.withColor(Formatting.YELLOW).withItalic(false)));
            skull.set(DataComponentTypes.LORE, new LoreComponent(lore));
            menu.setStack(i, skull);
        }
        if (this.points.isEmpty()) {
            ItemStack none = new ItemStack(Items.BARRIER);
            none.set(DataComponentTypes.CUSTOM_NAME, Text.literal("No death points: you have not died").styled(s -> s.withColor(Formatting.GRAY).withItalic(false)));
            menu.setStack(4, none);
        }
    }

    static String ago(long millis) {
        long minutes = Math.max(0, millis) / 60000;
        if (minutes < 1) {
            return "just now";
        }
        if (minutes < 60) {
            return minutes + (minutes == 1 ? " minute ago" : " minutes ago");
        }
        long hours = minutes / 60;
        if (hours < 48) {
            return hours + (hours == 1 ? " hour ago" : " hours ago");
        }
        return (hours / 24) + " days ago";
    }

    @Override
    protected void onPick(int slot, PlayerEntity player) {
        if (player instanceof ServerPlayerEntity sp && slot < points.size() && Warp.toDeath(sp, points.get(slot))) {
            sp.closeHandledScreen();
        }
    }
}
