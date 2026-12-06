package zavi.livingarmor.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.net.Net;
import zavi.livingarmor.net.Sync;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The legion: every construct the player has, how each stands, and the
 * orders for those selected. Click a construct to select it, Ctrl-click
 * to add or take one, Shift-click for a run of them; the tabs along the
 * top are the squads. Everything shown is what the server last said.
 */
public class LegionScreen extends Screen {
    private static final int PANEL = 0xF0141021, EDGE = 0xFF6B5BD0, ROW = 0xFF1D1632, PICKED = 0xFF3C2C6C, TEXT = 0xFFEDE8FF, DIM = 0xFFA79BC8, BAD = 0xFFFF7070, GOOD = 0xFF8CF0B0;
    private static final int ROW_H = 22;
    /** The squad shown: -1 all, 0 those in none, 1 to 8. */
    private int tab = -1;
    private int scroll;
    private UUID shown, lastClicked;
    private EditBox name;
    private boolean namingSquad;
    private int releaseArmed;
    private final List<Button> orders = new ArrayList<>();
    private Button stance, rest, reserve, release, squadButton;

    public LegionScreen() {
        super(Component.translatable("psycho_living_armor.legion.title"));
    }

    private int w() {
        return Math.min(width - 8, 420);
    }

    private int h() {
        return Math.min(height - 8, 236);
    }

    private int left() {
        return (width - w()) / 2;
    }

    private int top() {
        return (height - h()) / 2;
    }

    private int listWidth() {
        return Math.min(168, w() * 42 / 100);
    }

    private int listTop() {
        return top() + 34;
    }

    private int listBottom() {
        return top() + h() - 54;
    }

    @Override
    protected void init() {
        LegionView.watch(true);
        orders.clear();
        int l = left(), bw = (w() - 12) / 7, y = top() + h() - 48;
        String[] first = {"follow", "hold", "guard", "retreat", "recall", "stance", "reserve"};
        for (int i = 0; i < first.length; i++) {
            String key = first[i];
            Button b = Button.builder(Component.translatable("psycho_living_armor.order." + key), x -> press(key)).bounds(l + 6 + i * bw, y, bw - 2, 20).build();
            orders.add(addRenderableWidget(b));
            if (key.equals("stance")) {
                stance = b;
            } else if (key.equals("reserve")) {
                reserve = b;
            }
        }
        String[] second = {"rest", "squad", "name", "fill", "workshop", "raise", "release"};
        for (int i = 0; i < second.length; i++) {
            String key = second[i];
            Button b = Button.builder(Component.translatable("psycho_living_armor.legion." + key), x -> press(key)).bounds(l + 6 + i * bw, y + 22, bw - 2, 20).build();
            addRenderableWidget(b);
            if (!key.equals("raise")) {
                orders.add(b);
            }
            if (key.equals("rest")) {
                rest = b;
            } else if (key.equals("release")) {
                release = b;
            } else if (key.equals("squad")) {
                squadButton = b;
            }
        }
        name = new EditBox(font, l + listWidth() + 14, top() + 34, w() - listWidth() - 22, 16, Component.translatable("psycho_living_armor.legion.name"));
        name.setMaxLength(32);
        name.setVisible(false);
        addRenderableWidget(name);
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

    private List<Sync.Entry> rows() {
        List<Sync.Entry> rows = new ArrayList<>();
        for (Sync.Entry e : LegionView.entries()) {
            if (tab < 0 || e.squad() == tab) {
                rows.add(e);
            }
        }
        return rows;
    }

    private Sync.Entry entry(UUID id) {
        for (Sync.Entry e : LegionView.entries()) {
            if (e.id().equals(id)) {
                return e;
            }
        }
        return null;
    }

    private List<UUID> picked() {
        return new ArrayList<>(LegionView.SELECTED);
    }

    private void press(String key) {
        if (!key.equals("release")) {
            releaseArmed = 0;
        }
        switch (key) {
            case "follow" -> LegionView.order(Orders.Command.FOLLOW, null, null, 0);
            case "hold" -> LegionView.order(Orders.Command.HOLD, null, null, 0);
            case "guard" -> LegionView.order(Orders.Command.GUARD, null, null, 8);
            case "retreat" -> LegionView.order(Orders.Command.RETREAT, null, null, 0);
            case "recall" -> LegionView.order(Orders.Command.RECALL, null, null, 0);
            case "stance" -> LegionView.order(LegionView.nextStance(), null, null, 0);
            case "reserve" -> LegionView.order(anyHeld() ? Orders.Command.FORWARD : Orders.Command.RESERVE, null, null, 0);
            case "rest" -> {
                if (!LegionView.SELECTED.isEmpty()) {
                    LegionView.order(anyDormant() ? Orders.Command.WAKE : Orders.Command.REST, null, null, 0);
                }
            }
            case "squad" -> {
                if (!LegionView.SELECTED.isEmpty()) {
                    Sync.Entry first = entry(picked().get(0));
                    LegionView.order(Orders.Command.SQUAD, null, null, first == null ? 1 : (first.squad() + 1) % 9);
                }
            }
            case "fill" -> {
                if (!LegionView.SELECTED.isEmpty()) {
                    LegionView.order(Orders.Command.GIVE_RESERVE, null, null, 100);
                }
            }
            case "name" -> {
                namingSquad = hasShiftDown() && tab > 0;
                if (namingSquad || shown != null) {
                    name.setVisible(true);
                    Sync.Entry e = shown == null ? null : entry(shown);
                    name.setValue(namingSquad ? squadName(tab, "") : e == null ? "" : e.name());
                    setFocused(name);
                    name.setFocused(true);
                }
            }
            case "workshop" -> {
                if (shown != null) {
                    Minecraft.getInstance().setScreen(new WorkshopScreen(shown));
                }
            }
            case "raise" -> Minecraft.getInstance().setScreen(new RaiseScreen());
            case "release" -> {
                if (LegionView.SELECTED.isEmpty()) {
                    return;
                }
                if (releaseArmed > 0) {
                    LegionView.order(Orders.Command.RELEASE, null, null, 0);
                    releaseArmed = 0;
                } else {
                    releaseArmed = 80;
                }
            }
            default -> {
            }
        }
    }

    private boolean anyHeld() {
        for (Sync.Entry e : LegionView.entries()) {
            if (e.held() && (LegionView.SELECTED.isEmpty() || LegionView.SELECTED.contains(e.id()))) {
                return true;
            }
        }
        return false;
    }

    private boolean anyDormant() {
        for (Sync.Entry e : LegionView.entries()) {
            if (e.lifeOf() == Construct.Life.DORMANT && LegionView.SELECTED.contains(e.id())) {
                return true;
            }
        }
        return false;
    }

    private String squadName(int squad, String otherwise) {
        return LegionView.last == null ? otherwise : LegionView.last.squads().getOrDefault(squad, otherwise);
    }

    @Override
    public void tick() {
        if (releaseArmed > 0) {
            releaseArmed--;
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (name.isVisible() && name.isFocused()) {
            if (key == 257 || key == 335) {
                if (ClientPlayNetworking.canSend(Net.Name.TYPE) && (namingSquad || shown != null)) {
                    ClientPlayNetworking.send(new Net.Name(namingSquad || shown == null ? new UUID(0, 0) : shown, namingSquad ? tab : 0, name.getValue()));
                }
                name.setVisible(false);
                name.setFocused(false);
                return true;
            }
            if (key == 256) {
                name.setVisible(false);
                name.setFocused(false);
                return true;
            }
            return name.keyPressed(key, scan, modifiers);
        }
        if (LivingArmorClient.LEGION.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int most = Math.max(0, rows().size() - (listBottom() - listTop()) / ROW_H);
        scroll = Math.max(0, Math.min(most, scroll - (int) Math.signum(dy)));
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int l = left(), t = top();
        // squad tabs
        for (int i = -1; i <= 8; i++) {
            int x = l + 6 + (i + 1) * 17, y = t + 18;
            if (mx >= x && mx < x + 16 && my >= y && my < y + 12) {
                tab = i;
                scroll = 0;
                return true;
            }
        }
        // rows
        List<Sync.Entry> rows = rows();
        if (mx >= l + 6 && mx < l + 6 + listWidth() && my >= listTop() && my < listBottom()) {
            int index = scroll + (int) ((my - listTop()) / ROW_H);
            if (index >= 0 && index < rows.size()) {
                UUID id = rows.get(index).id();
                if (hasShiftDown() && lastClicked != null) {
                    int from = -1;
                    for (int i = 0; i < rows.size(); i++) {
                        if (rows.get(i).id().equals(lastClicked)) {
                            from = i;
                        }
                    }
                    if (from >= 0) {
                        for (int i = Math.min(from, index); i <= Math.max(from, index); i++) {
                            LegionView.SELECTED.add(rows.get(i).id());
                        }
                    }
                } else if (hasControlDown()) {
                    if (!LegionView.SELECTED.remove(id)) {
                        LegionView.SELECTED.add(id);
                    }
                } else {
                    boolean only = LegionView.SELECTED.size() == 1 && LegionView.SELECTED.contains(id);
                    LegionView.SELECTED.clear();
                    if (!only) {
                        LegionView.SELECTED.add(id);
                    }
                }
                lastClicked = id;
                shown = id;
                releaseArmed = 0;
            } else if (!hasControlDown() && !hasShiftDown()) {
                LegionView.SELECTED.clear();
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int l = left(), t = top(), w = w(), h = h();
        g.fill(l, t, l + w, t + h, PANEL);
        g.renderOutline(l, t, w, h, EDGE);
        Sync sync = LegionView.last;
        String summary = sync == null ? "" : Component.translatable("psycho_living_armor.legion.summary", sync.serving(), sync.most(), RaiseScreen.one(sync.used()),
                RaiseScreen.one(sync.capacity()), RaiseScreen.one(sync.upkeep())).getString();
        if (font.width(title) + font.width(summary) + 24 <= w) {
            g.drawString(font, title, l + 6, t + 6, TEXT);
        }
        if (sync != null) {
            String top = Component.translatable("psycho_living_armor.legion.summary", sync.serving(), sync.most(), RaiseScreen.one(sync.used()), RaiseScreen.one(sync.capacity()),
                    RaiseScreen.one(sync.upkeep())).getString();
            g.drawString(font, top, l + w - 6 - font.width(top), t + 6, sync.used() > sync.capacity() + 0.01 ? BAD : DIM);
        }
        // squad tabs
        for (int i = -1; i <= 8; i++) {
            int x = l + 6 + (i + 1) * 17, y = t + 18;
            g.fill(x, y, x + 16, y + 12, i == tab ? PICKED : ROW);
            g.renderOutline(x, y, 16, 12, i == tab ? 0xFFB69CFF : 0xFF362C55);
            g.drawCenteredString(font, i < 0 ? "*" : i == 0 ? "-" : String.valueOf(i), x + 8, y + 2, i == tab ? TEXT : DIM);
        }
        if (tab > 0) {
            g.drawString(font, font.plainSubstrByWidth(squadName(tab, Component.translatable("psycho_living_armor.legion.squad_n", tab).getString()), w - 190), l + 182, t + 20, TEXT);
        } else if (tab == 0) {
            g.drawString(font, Component.translatable("psycho_living_armor.legion.no_squad"), l + 182, t + 20, DIM);
        }

        // the list
        List<Sync.Entry> rows = rows();
        int lw = listWidth(), visible = (listBottom() - listTop()) / ROW_H;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            Sync.Entry e = rows.get(scroll + i);
            int y = listTop() + i * ROW_H;
            boolean picked = LegionView.SELECTED.contains(e.id());
            g.fill(l + 6, y, l + 6 + lw, y + ROW_H - 2, picked ? PICKED : ROW);
            g.renderOutline(l + 6, y, lw, ROW_H - 2, e.id().equals(shown) ? 0xFFE8DCFF : picked ? 0xFFB69CFF : 0xFF362C55);
            g.drawString(font, font.plainSubstrByWidth(label(e), lw - 62), l + 10, y + 2, e.lifeOf() == Construct.Life.DORMANT ? DIM : TEXT);
            String state = state(e).getString();
            g.drawString(font, font.plainSubstrByWidth(state, lw - 62), l + 10, y + 11, e.hears() || e.lifeOf() != Construct.Life.ACTIVE ? DIM : 0xFF8A7A6A);
            bar(g, l + lw - 46, y + 4, 48, e.health() / Math.max(1, e.maxHealth()), 0xFFE0486A);
            bar(g, l + lw - 46, y + 12, 48, e.maxReserve() <= 0 ? 0 : e.reserve() / e.maxReserve(), 0xFF5AB8FF);
        }
        if (rows.isEmpty()) {
            int y = listTop() + 4;
            for (var part : font.split(Component.translatable(LegionView.known ? "psycho_living_armor.legion.empty" : "psycho_living_armor.legion.waiting"), lw - 8)) {
                g.drawString(font, part, l + 10, y, DIM);
                y += 10;
            }
        } else if (rows.size() > visible) {
            int track = listBottom() - listTop(), knob = Math.max(10, track * visible / rows.size());
            int ky = listTop() + (track - knob) * scroll / Math.max(1, rows.size() - visible);
            g.fill(l + 7 + lw, ky, l + 9 + lw, ky + knob, 0xFF6B5BD0);
        }

        // the one looked at
        Sync.Entry e = shown == null ? null : entry(shown);
        int x = l + lw + 14, y = t + 34, right = l + w - 8;
        ItemStack hovered = ItemStack.EMPTY;
        if (e != null && !name.isVisible()) {
            g.drawString(font, font.plainSubstrByWidth(label(e), right - x), x, y, TEXT);
        }
        if (e != null) {
            y += 20;
            for (int i = 0; i < 6; i++) {
                int ix = x + i * 20;
                g.fill(ix, y, ix + 18, y + 18, ROW);
                g.renderOutline(ix, y, 18, 18, 0xFF362C55);
                if (!e.gear()[i].isEmpty()) {
                    g.renderItem(e.gear()[i], ix + 1, y + 1);
                    g.renderItemDecorations(font, e.gear()[i], ix + 1, y + 1);
                    if (mouseX >= ix && mouseX < ix + 18 && mouseY >= y && mouseY < y + 18) {
                        hovered = e.gear()[i];
                    }
                }
            }
            y += 24;
            y = fact(g, x, y, right, "health", RaiseScreen.whole(e.health()) + " / " + RaiseScreen.whole(e.maxHealth()), TEXT);
            y = fact(g, x, y, right, "reserve", RaiseScreen.whole(e.reserve()) + " / " + RaiseScreen.whole(e.maxReserve()), e.reserve() <= 0 ? BAD : TEXT);
            y = fact(g, x, y, right, "blow", RaiseScreen.one(e.blow()) + "  /  " + RaiseScreen.whole(e.armor()), TEXT);
            y = fact(g, x, y, right, "ep", RaiseScreen.whole(e.ep()), TEXT);
            y = fact(g, x, y, right, "cost", RaiseScreen.one(e.cost()) + "  /  " + RaiseScreen.one(e.upkeep()), TEXT);
            y = fact(g, x, y, right, "role", Component.translatable("psycho_living_armor.role." + e.roleOf().name().toLowerCase(Locale.ROOT)).getString(), TEXT);
            y = fact(g, x, y, right, "rank", Component.translatable("psycho_living_armor.rank." + e.rank()).getString() + "  (" + e.kills() + ")", e.rank() >= 2 ? GOOD : TEXT);
            if (!e.target().isEmpty()) {
                y = fact(g, x, y, right, "target", font.plainSubstrByWidth(e.target(), right - x - 50), BAD);
            }
            if (y + 10 < listBottom() + 4) {
                String where = e.lifeOf() == Construct.Life.DORMANT ? "-" : e.x() + " " + e.y() + " " + e.z();
                fact(g, x, y, right, "where", where, DIM);
            }
        } else if (!name.isVisible()) {
            for (var part : font.split(Component.translatable("psycho_living_armor.legion.pick"), right - x)) {
                g.drawString(font, part, x, y, DIM);
                y += 10;
            }
        }

        boolean any = !LegionView.entries().isEmpty();
        for (Button b : orders) {
            b.active = any;
        }
        stance.setMessage(Component.translatable("psycho_living_armor.order." + LegionView.nextStance().name().toLowerCase(Locale.ROOT)));
        reserve.setMessage(Component.translatable(anyHeld() ? "psycho_living_armor.order.forward" : "psycho_living_armor.order.reserve"));
        rest.setMessage(Component.translatable(anyDormant() ? "psycho_living_armor.legion.wake" : "psycho_living_armor.legion.rest"));
        release.setMessage(Component.translatable(releaseArmed > 0 ? "psycho_living_armor.legion.release_sure" : "psycho_living_armor.legion.release"));
        if (releaseArmed > 0) {
            String warn = Component.translatable("psycho_living_armor.legion.release_warning").getString();
            g.drawString(font, warn, l + w - 8 - font.width(warn), t + h - 58, BAD);
        } else {
            int count = LegionView.SELECTED.size();
            Component who = count == 0 ? Component.translatable("psycho_living_armor.radial.all") : Component.translatable("psycho_living_armor.radial.some", count);
            g.drawString(font, who, l + 8, t + h - 58, DIM);
        }
        if (!hovered.isEmpty()) {
            g.renderTooltip(font, hovered, mouseX, mouseY);
        }
    }

    private String label(Sync.Entry e) {
        if (!e.name().isEmpty()) {
            return e.name();
        }
        int number = LegionView.entries().indexOf(e) + 1;
        return Component.translatable("psycho_living_armor.legion.unnamed", number).getString();
    }

    static Component state(Sync.Entry e) {
        if (e.lifeOf() == Construct.Life.DORMANT) {
            return e.wakeIn() > 0 ? Component.translatable("psycho_living_armor.state.waking", e.wakeIn()) : Component.translatable("psycho_living_armor.state.dormant");
        }
        if (e.lifeOf() == Construct.Life.ATTACHED) {
            return Component.translatable("psycho_living_armor.state.worn", e.wearer());
        }
        Component move = Component.translatable("psycho_living_armor.state." + (e.held() ? "held" : e.moveOf().name().toLowerCase(Locale.ROOT)));
        Component stance = Component.translatable("psycho_living_armor.stance." + e.stanceOf().name().toLowerCase(Locale.ROOT));
        return Component.literal(move.getString() + ", " + stance.getString());
    }

    private void bar(GuiGraphics g, int x, int y, int w, float part, int colour) {
        g.fill(x, y, x + w, y + 5, 0xFF0C0816);
        g.fill(x, y, x + Math.round(w * Math.max(0, Math.min(1, part))), y + 5, colour);
    }

    private int fact(GuiGraphics g, int x, int y, int right, String key, String value, int colour) {
        if (y + 9 > listBottom() + 6) {
            return y;
        }
        g.drawString(font, Component.translatable("psycho_living_armor.fact." + key), x, y, DIM);
        g.drawString(font, value, right - font.width(value), y, colour);
        return y + 10;
    }
}
