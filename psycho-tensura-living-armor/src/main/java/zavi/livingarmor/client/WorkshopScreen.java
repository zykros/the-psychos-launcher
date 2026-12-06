package zavi.livingarmor.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.legion.Roles;
import zavi.livingarmor.legion.Stats;
import zavi.livingarmor.legion.Workshop;
import zavi.livingarmor.net.Net;
import zavi.livingarmor.net.Sync;

import java.util.List;
import java.util.UUID;

/**
 * Looking after one construct. Its six pieces across the top (click one
 * to look at it), what it is and has done on the right, and below: repair
 * the chosen piece, mend its body, change its role or spell, fill its
 * reserve. Clicking something in the pack offers it in place of the piece
 * it would replace, with what that would change and cost; nothing is
 * taken until Replace has been pressed twice, and the old piece is
 * destroyed. The screen only names places and slots: the server works
 * everything out again for itself.
 */
public class WorkshopScreen extends Screen {
    private static final int W = 252, H = 222, PANEL = 0xF0141021, EDGE = 0xFF6B5BD0, SOCKET = 0xFF241C3C, TEXT = 0xFFEDE8FF, DIM = 0xFFA79BC8, BAD = 0xFFFF7070,
            GOOD = 0xFF8CF0B0;
    private static final String[] PLACES = {"head", "chest", "legs", "feet", "weapon", "off"};
    final UUID id;
    /** The place being looked at, and the pack slot offered for it (-1: none). */
    private int place, offered = -1;
    private int armed;
    private Button repair, replace, mend, role, spell, fill;

    public WorkshopScreen(UUID id) {
        super(Component.translatable("psycho_living_armor.workshop.title"));
        this.id = id;
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return Math.max(2, (height - H) / 2);
    }

    private Sync.Entry entry() {
        for (Sync.Entry e : LegionView.entries()) {
            if (e.id().equals(id)) {
                return e;
            }
        }
        return null;
    }

    @Override
    protected void init() {
        int l = left(), t = top(), y = t + H - 134;
        repair = add("repair", l + 8, y, 76, () -> send(Workshop.REPAIR, place, -1));
        replace = add("replace", l + 88, y, 76, this::replace);
        mend = add("mend", l + 168, y, 76, () -> send(Workshop.MEND, -1, -1));
        role = add("role", l + 8, y + 22, 116, () -> order(Orders.Command.ROLE, nextRole()));
        spell = add("spell", l + 128, y + 22, 60, () -> order(Orders.Command.SPELL, -1));
        fill = add("fill", l + 192, y + 22, 52, () -> order(Orders.Command.GIVE_RESERVE, 100));
        LegionView.watch(true);
    }

    private Button add(String key, int x, int y, int w, Runnable does) {
        Button button = Button.builder(Component.translatable("psycho_living_armor.workshop." + key), b -> does.run()).bounds(x, y, w, 20).build();
        addRenderableWidget(button);
        return button;
    }

    private void send(int action, int where, int slot) {
        if (ClientPlayNetworking.canSend(Net.Forge.TYPE)) {
            ClientPlayNetworking.send(new Net.Forge(id, action, where, slot));
        }
        armed = 0;
    }

    private void order(Orders.Command command, int number) {
        LegionView.order(List.of(id), command, null, null, number);
    }

    private void replace() {
        if (offered < 0) {
            return;
        }
        if (armed <= 0) {
            armed = 80;
            return;
        }
        send(Workshop.REPLACE, place, offered);
        offered = -1;
    }

    /** The next role the owner's stage allows, going round. */
    private int nextRole() {
        Sync.Entry e = entry();
        Stage stage = T.stage(Minecraft.getInstance().player);
        Construct.Role[] all = Construct.Role.values();
        int now = e == null ? 0 : e.role();
        for (int step = 1; step <= all.length; step++) {
            Construct.Role next = all[(now + step) % all.length];
            if (stage != null && stage.atLeast(Roles.of(next).from())) {
                return next.ordinal();
            }
        }
        return 0;
    }

    @Override
    public void tick() {
        if (armed > 0) {
            armed--;
        }
        Minecraft game = Minecraft.getInstance();
        if (game.player == null || !T.isArmor(game.player) || LegionView.known && entry() == null) {
            // it has fallen, or been released
            game.setScreen(new LegionScreen());
        }
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(new LegionScreen());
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

    private int packX(int slot) {
        return left() + 8 + (slot % 9) * 18;
    }

    private int packY(int slot) {
        return slot < 9 ? top() + H - 26 : top() + H - 86 + (slot / 9 - 1) * 18;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = 0; i < 6; i++) {
            int x = left() + 8 + i * 20, y = top() + 18;
            if (mx >= x && mx < x + 18 && my >= y && my < y + 22) {
                place = i;
                offered = -1;
                armed = 0;
                return true;
            }
        }
        Inventory pack = Minecraft.getInstance().player.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            int x = packX(slot), y = packY(slot);
            if (mx >= x && mx < x + 18 && my >= y && my < y + 18) {
                ItemStack stack = pack.getItem(slot);
                armed = 0;
                if (slot == offered || stack.isEmpty()) {
                    offered = -1;
                    return true;
                }
                boolean off = button == 1 || hasShiftDown();
                for (int i = 0; i < 6; i++) {
                    // armor goes where it is worn; anything else to the weapon hand, or with a right-click the off hand
                    if (Legion.fits(stack, i) && (i < 4 || i == (off ? 5 : 4))) {
                        place = i;
                        offered = slot;
                        return true;
                    }
                }
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        Minecraft game = Minecraft.getInstance();
        Sync.Entry e = entry();
        Stage stage = game.player == null ? null : T.stage(game.player);
        if (game.player == null || e == null || stage == null) {
            super.render(g, mouseX, mouseY, delta);
            return;
        }
        Inventory pack = game.player.getInventory();
        if (offered >= 0 && !Legion.fits(pack.getItem(offered), place)) {
            offered = -1;
        }
        ItemStack piece = e.gear()[place], with = offered < 0 ? ItemStack.EMPTY : pack.getItem(offered);
        Workshop.Repair fix = Workshop.repair(pack, piece);
        boolean worn = !piece.isEmpty() && piece.isDamageableItem() && piece.getDamageValue() > 0;
        boolean dormant = e.lifeOf() == Construct.Life.DORMANT, attached = e.lifeOf() == Construct.Life.ATTACHED;
        double have = T.magicule(game.player), greatest = T.maxMagicule(game.player);
        Workshop.Swap swap = offered < 0 ? null : Workshop.swap(greatest, stage, e.gear(), e.roleOf(), e.rank(), e.invested(), place, with,
                LegionView.capacity - LegionView.used, !dormant);
        double mending = Workshop.mend(e.health(), e.maxHealth(), stage);
        repair.active = fix != null && !attached && have - fix.magicules() >= 1;
        replace.active = swap != null && swap.why() == null && !attached && have - swap.magicules() >= 1;
        replace.setMessage(Component.translatable(armed > 0 ? "psycho_living_armor.raise.confirm" : "psycho_living_armor.workshop.replace"));
        mend.active = e.maxHealth() - e.health() >= 0.5f && !attached && have - mending >= 1;
        role.active = stage.atLeast(Stage.DREAD) && !attached;
        role.setMessage(Component.translatable("psycho_living_armor.workshop.role", Component.translatable("psycho_living_armor.role." + e.roleOf().name().toLowerCase(java.util.Locale.ROOT))));
        spell.visible = e.roleOf() == Construct.Role.SPELLBOUND;
        spell.setMessage(Component.translatable("psycho_living_armor.spell." + (e.spell().isEmpty() ? Workshop.SPELLS[0] : e.spell())));
        fill.active = e.maxReserve() - e.reserve() >= 1 && have > 2;

        super.render(g, mouseX, mouseY, delta);
        int l = left(), t = top();
        g.fill(l, t, l + W, t + H, PANEL);
        g.renderOutline(l, t, W, H, EDGE);
        String name = e.name().isEmpty() ? title.getString() : e.name();
        g.drawString(font, font.plainSubstrByWidth(name, 120), l + 8, t + 6, TEXT);
        String rank = Component.translatable("psycho_living_armor.rank." + e.rank()).getString();
        g.drawString(font, rank, l + W - 8 - font.width(rank), t + 6, e.rank() >= 2 ? 0xFFFFD27A : DIM);
        ItemStack hovered = ItemStack.EMPTY;

        // its six pieces, each with how whole it is
        for (int i = 0; i < 6; i++) {
            int x = l + 8 + i * 20, y = t + 18;
            ItemStack stack = e.gear()[i];
            g.fill(x, y, x + 18, y + 18, i == place ? 0xFF3C2C6C : SOCKET);
            g.renderOutline(x, y, 18, 18, i == place ? 0xFFB69CFF : EDGE);
            if (stack.isEmpty()) {
                g.drawCenteredString(font, Component.translatable("psycho_living_armor.place." + PLACES[i] + ".short"), x + 9, y + 5, 0xFF5A5078);
            } else {
                g.renderItem(stack, x + 1, y + 1);
                if (stack.isDamageableItem()) {
                    float whole = 1f - (float) stack.getDamageValue() / stack.getMaxDamage();
                    g.fill(x, y + 19, x + 18, y + 21, 0xFF20182C);
                    g.fill(x, y + 19, x + Math.round(18 * whole), y + 21, whole < 0.25f ? BAD : whole < 0.6f ? 0xFFFFD27A : GOOD);
                }
                if (mouseX >= x && mouseX < x + 18 && mouseY >= y && mouseY < y + 22) {
                    hovered = stack;
                }
            }
        }

        // what it is and has done
        int x = l + 134, y = t + 18;
        line(g, x, y, "health", RaiseScreen.whole(e.health()) + " / " + RaiseScreen.whole(e.maxHealth()), e.health() < e.maxHealth() * 0.5f ? BAD : TEXT);
        line(g, x, y + 10, "reserve", WornView.brief(e.reserve()) + " / " + WornView.brief(e.maxReserve()), e.reserve() < 1 ? BAD : TEXT);
        line(g, x, y + 20, "attack", RaiseScreen.one(e.blow()), TEXT);
        line(g, x, y + 30, "kills", String.valueOf(e.kills()), TEXT);
        line(g, x, y + 40, "served", time(e.served()), TEXT);

        // the piece being looked at, and what can be done with it
        y = t + 44;
        if (swap != null) {
            g.drawString(font, font.plainSubstrByWidth(with.getHoverName().getString(), 120), l + 8, y, 0xFFB69CFF);
            if (swap.why() != null) {
                g.drawString(font, Component.translatable("psycho_living_armor.forge.cannot." + swap.why()), l + 8, y + 10, BAD);
            } else {
                Stats now = Stats.of(e.gear(), stage, e.roleOf(), e.rank());
                g.drawString(font, Component.translatable("psycho_living_armor.workshop.change", signed(swap.after().health() - now.health()),
                        signed(swap.after().armor() - now.armor())), l + 8, y + 10, TEXT);
                g.drawString(font, Component.translatable("psycho_living_armor.workshop.change2", signed(swap.after().blow() - now.blow())), l + 8, y + 20, TEXT);
                g.drawString(font, Component.translatable(piece.isEmpty() ? "psycho_living_armor.workshop.added" : "psycho_living_armor.workshop.destroyed",
                        WornView.brief(swap.magicules())), l + 8, y + 30, armed > 0 || have - swap.magicules() < 1 ? BAD : GOOD);
            }
        } else if (piece.isEmpty()) {
            g.drawString(font, Component.translatable("psycho_living_armor.workshop.empty"), l + 8, y, DIM);
        } else {
            g.drawString(font, font.plainSubstrByWidth(piece.getHoverName().getString(), 120), l + 8, y, TEXT);
            if (piece.isDamageableItem()) {
                g.drawString(font, Component.translatable("psycho_living_armor.workshop.wear", piece.getMaxDamage() - piece.getDamageValue(), piece.getMaxDamage()), l + 8,
                        y + 10, DIM);
            }
            if (fix != null) {
                ItemStack material = pack.getItem(fix.slot());
                g.drawString(font, Component.translatable("psycho_living_armor.workshop.fix", fix.restored(), font.plainSubstrByWidth(material.getHoverName().getString(), 70),
                        WornView.brief(fix.magicules())), l + 8, y + 20, have - fix.magicules() >= 1 ? GOOD : BAD);
            } else if (worn) {
                g.drawString(font, Component.translatable("psycho_living_armor.forge.cannot.no_material"), l + 8, y + 20, BAD);
            }
        }
        if (attached) {
            g.drawString(font, Component.translatable("psycho_living_armor.forge.cannot.attached"), l + 8, t + H - 146, BAD);
        } else if (mend.active || e.maxHealth() - e.health() >= 0.5f) {
            String cost = Component.translatable("psycho_living_armor.workshop.mending", WornView.brief(mending)).getString();
            g.drawString(font, cost, l + W - 8 - font.width(cost), t + H - 146, have - mending >= 1 ? DIM : BAD);
        }

        // the pack
        for (int slot = 0; slot < 36; slot++) {
            int sx = packX(slot), sy = packY(slot);
            boolean chosen = slot == offered, used = fix != null && fix.slot() == slot && offered < 0;
            g.fill(sx, sy, sx + 18, sy + 18, chosen ? 0xFF3C2C6C : SOCKET);
            g.renderOutline(sx, sy, 18, 18, chosen ? 0xFFB69CFF : used ? GOOD : 0xFF362C55);
            ItemStack stack = pack.getItem(slot);
            if (!stack.isEmpty()) {
                g.renderItem(stack, sx + 1, sy + 1);
                g.renderItemDecorations(font, stack, sx + 1, sy + 1);
                if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) {
                    hovered = stack;
                }
            }
        }
        for (Button button : new Button[]{repair, replace, mend, role, spell, fill}) {
            button.render(g, mouseX, mouseY, delta);
        }
        if (!hovered.isEmpty()) {
            g.renderTooltip(font, hovered, mouseX, mouseY);
        }
    }

    private void line(GuiGraphics g, int x, int y, String key, String value, int colour) {
        g.drawString(font, Component.translatable("psycho_living_armor.stat." + key), x, y, DIM);
        g.drawString(font, value, left() + W - 8 - font.width(value), y, colour);
    }

    private static String signed(double value) {
        String text = RaiseScreen.one(Math.abs(value));
        return (value < -0.05 ? "-" : "+") + text;
    }

    private static String time(long seconds) {
        return seconds >= 3600 ? seconds / 3600 + "h " + seconds % 3600 / 60 + "m" : seconds / 60 + "m";
    }
}
