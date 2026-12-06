package zavi.livingarmor.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Stats;
import zavi.livingarmor.net.Net;

import java.util.ArrayList;
import java.util.List;

/**
 * Armor Animation: choosing the armor to give a spirit. The player
 * clicks pieces in their pack into six places (helmet, chestplate,
 * leggings, boots, weapon, off hand); the screen reckons what would
 * stand up and what it would cost; nothing is taken until Raise has
 * been pressed twice. The screen only names slots: the server looks at
 * what is really in them.
 */
public class RaiseScreen extends Screen {
    private static final int W = 252, H = 206, PANEL = 0xF0141021, EDGE = 0xFF6B5BD0, SOCKET = 0xFF241C3C, TEXT = 0xFFEDE8FF, DIM = 0xFFA79BC8, BAD = 0xFFFF7070, GOOD = 0xFF8CF0B0;
    private static final String[] PLACES = {"head", "chest", "legs", "feet", "weapon", "off"};
    /** The inventory slot chosen for each place, -1 for none. */
    private final int[] slots = {-1, -1, -1, -1, -1, -1};
    private Button raise;
    private int armed;

    public RaiseScreen() {
        super(Component.translatable("psycho_living_armor.raise.title"));
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return Math.max(2, (height - H) / 2);
    }

    @Override
    protected void init() {
        raise = Button.builder(Component.translatable("psycho_living_armor.raise.button"), b -> press()).bounds(left() + W - 118, top() + H - 26, 110, 20).build();
        addRenderableWidget(raise);
        addRenderableWidget(Button.builder(Component.translatable("psycho_living_armor.raise.best"), b -> best()).bounds(left() + 8, top() + H - 26, 60, 20).build());
        LegionView.watch(true);
    }

    private Inventory inventory() {
        return Minecraft.getInstance().player.getInventory();
    }

    private ItemStack[] chosen() {
        ItemStack[] chosen = new ItemStack[6];
        Inventory inventory = inventory();
        for (int i = 0; i < 6; i++) {
            chosen[i] = slots[i] < 0 ? ItemStack.EMPTY : inventory.getItem(slots[i]);
            if (slots[i] >= 0 && !Legion.fits(chosen[i], i)) {
                // it has been moved or used up since it was chosen
                slots[i] = -1;
                chosen[i] = ItemStack.EMPTY;
            }
        }
        return chosen;
    }

    private boolean full() {
        return slots[0] >= 0 && slots[1] >= 0 && slots[2] >= 0 && slots[3] >= 0;
    }

    private void press() {
        if (!full()) {
            return;
        }
        if (armed <= 0) {
            armed = 80;
            return;
        }
        ClientPlayNetworking.send(new Net.Raise(slots.clone()));
        onClose();
    }

    /** Fills the places with the strongest of what the pack holds. */
    private void best() {
        Inventory inventory = inventory();
        Stage stage = T.stage(Minecraft.getInstance().player);
        for (int place = 0; place < 5; place++) {
            int bestSlot = -1;
            double bestScore = -1;
            for (int slot = 0; slot < 36; slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (!Legion.fits(stack, place) || place == 4 && zavi.livingarmor.Gear.damage(stack) <= 0) {
                    continue;
                }
                ItemStack[] one = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
                one[place] = stack;
                double score = Stats.of(one, stage, Construct.Role.NONE, 0).strength();
                if (score > bestScore) {
                    bestScore = score;
                    bestSlot = slot;
                }
            }
            slots[place] = bestSlot;
        }
        armed = 0;
    }

    @Override
    public void tick() {
        if (armed > 0) {
            armed--;
        }
        if (Minecraft.getInstance().player == null || !T.isArmor(Minecraft.getInstance().player)) {
            onClose();
        }
    }

    private int packX(int slot) {
        return left() + 8 + (slot % 9) * 18;
    }

    private int packY(int slot) {
        // the hotbar (0 to 8) is the bottom row, as in the game's own inventory
        return slot < 9 ? top() + H - 50 : top() + H - 110 + (slot / 9 - 1) * 18;
    }

    private int placeX(int place) {
        return left() + 8;
    }

    private int placeY(int place) {
        return top() + 20 + place * 12 + (place >= 4 ? 4 : 0);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int place = 0; place < 6; place++) {
            int x = left() + 8 + place * 20, y = top() + 18;
            if (mx >= x && mx < x + 18 && my >= y && my < y + 18) {
                slots[place] = -1;
                armed = 0;
                return true;
            }
        }
        for (int slot = 0; slot < 36; slot++) {
            int x = packX(slot), y = packY(slot);
            if (mx >= x && mx < x + 18 && my >= y && my < y + 18) {
                choose(slot, button == 1 || hasShiftDown());
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private void choose(int slot, boolean off) {
        ItemStack stack = inventory().getItem(slot);
        armed = 0;
        for (int place = 0; place < 6; place++) {
            if (slots[place] == slot) {
                slots[place] = -1;
                return;
            }
        }
        if (stack.isEmpty()) {
            return;
        }
        for (int place = 0; place < 4; place++) {
            if (Legion.fits(stack, place)) {
                slots[place] = slot;
                return;
            }
        }
        if (Legion.fits(stack, 4)) {
            int place = off || slots[4] >= 0 && slots[5] < 0 ? 5 : 4;
            slots[place] = slot;
        }
    }

    @Override
    public void removed() {
        LegionView.watch(false);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        Minecraft game = Minecraft.getInstance();
        if (game.player == null) {
            return;
        }
        int l = left(), t = top();
        g.fill(l, t, l + W, t + H, PANEL);
        g.renderOutline(l, t, W, H, EDGE);
        g.drawString(font, title, l + 8, t + 6, TEXT);
        ItemStack[] chosen = chosen();
        ItemStack hovered = ItemStack.EMPTY;

        // the six places
        for (int place = 0; place < 6; place++) {
            int x = l + 8 + place * 20, y = t + 18;
            g.fill(x, y, x + 18, y + 18, SOCKET);
            g.renderOutline(x, y, 18, 18, place < 4 && chosen[place].isEmpty() ? 0xFF8A4A6A : EDGE);
            if (chosen[place].isEmpty()) {
                g.drawCenteredString(font, Component.translatable("psycho_living_armor.place." + PLACES[place] + ".short"), x + 9, y + 5, 0xFF5A5078);
            } else {
                g.renderItem(chosen[place], x + 1, y + 1);
                g.renderItemDecorations(font, chosen[place], x + 1, y + 1);
                if (mouseX >= x && mouseX < x + 18 && mouseY >= y && mouseY < y + 18) {
                    hovered = chosen[place];
                }
            }
        }

        // what would stand up
        Stage stage = T.stage(game.player);
        int x = l + 134, y = t + 18;
        if (full() && stage != null) {
            Stats s = Stats.of(chosen, stage, Construct.Role.NONE, 0);
            double have = T.magicule(game.player);
            line(g, x, y, "health", whole(s.health()), TEXT);
            line(g, x, y + 10, "defense", whole(s.armor()) + " / " + whole(s.toughness()), TEXT);
            line(g, x, y + 20, "attack", one(s.blow()), TEXT);
            line(g, x, y + 30, "ep", whole(s.ep()), TEXT);
            double greatest = T.maxMagicule(game.player), create = zavi.livingarmor.legion.Economy.create(greatest, stage.numbers().capacity, s);
            line(g, x, y + 44, "cost", whole(create), have - create >= 1 ? GOOD : BAD);
            line(g, x, y + 54, "upkeep", one(zavi.livingarmor.legion.Economy.upkeep(greatest, stage.numbers().capacity, s)), TEXT);
            line(g, x, y + 64, "capacity", one(s.capacity()) + " / " + one(LegionView.free(stage)), s.capacity() <= LegionView.free(stage) + 1.0e-6 ? GOOD : BAD);
            if (LegionView.known && LegionView.serving >= LegionView.most) {
                g.drawString(font, Component.translatable("psycho_living_armor.raise.too_many"), l + 8, t + 84, BAD);
            }
        } else {
            for (var part : font.split(Component.translatable("psycho_living_armor.raise.how"), W - 142)) {
                g.drawString(font, part, x, y, DIM);
                y += 10;
            }
        }

        // its enchantments
        List<Component> enchantments = new ArrayList<>();
        for (ItemStack stack : chosen) {
            if (stack.isEmpty()) {
                continue;
            }
            for (Holder<Enchantment> holder : stack.getEnchantments().keySet()) {
                enchantments.add(Enchantment.getFullname(holder, stack.getEnchantments().getLevel(holder)));
            }
        }
        int ey = t + 40;
        for (int i = 0; i < enchantments.size() && i < 4; i++) {
            Component shown = i == 3 && enchantments.size() > 4 ? Component.translatable("psycho_living_armor.raise.more", enchantments.size() - 3) : enchantments.get(i);
            g.drawString(font, font.plainSubstrByWidth(shown.getString(), 122), l + 8, ey, 0xFFB69CFF);
            ey += 10;
        }

        // the pack
        Inventory inventory = inventory();
        for (int slot = 0; slot < 36; slot++) {
            int sx = packX(slot), sy = packY(slot);
            boolean taken = false;
            for (int chosenSlot : slots) {
                taken |= chosenSlot == slot;
            }
            g.fill(sx, sy, sx + 18, sy + 18, taken ? 0xFF3C2C6C : SOCKET);
            g.renderOutline(sx, sy, 18, 18, taken ? 0xFFB69CFF : 0xFF362C55);
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) {
                g.renderItem(stack, sx + 1, sy + 1);
                g.renderItemDecorations(font, stack, sx + 1, sy + 1);
                if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) {
                    hovered = stack;
                }
            }
        }
        raise.active = full();
        raise.setMessage(Component.translatable(armed > 0 ? "psycho_living_armor.raise.confirm" : "psycho_living_armor.raise.button"));
        if (armed > 0) {
            g.drawString(font, Component.translatable("psycho_living_armor.raise.warning"), l + 74, t + H - 38, BAD);
        }
        raise.render(g, mouseX, mouseY, delta);
        if (!hovered.isEmpty()) {
            g.renderTooltip(font, hovered, mouseX, mouseY);
        }
    }

    private void line(GuiGraphics g, int x, int y, String key, String value, int colour) {
        g.drawString(font, Component.translatable("psycho_living_armor.stat." + key), x, y, DIM);
        g.drawString(font, value, left() + W - 8 - font.width(value), y, colour);
    }

    static String whole(double value) {
        return String.valueOf(Math.round(value));
    }

    static String one(double value) {
        return Math.abs(value - Math.round(value)) < 0.05 ? String.valueOf(Math.round(value)) : String.format(java.util.Locale.ROOT, "%.1f", value);
    }
}
