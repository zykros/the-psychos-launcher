package zavi.livingarmor.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import zavi.livingarmor.legion.Orders;

/**
 * Orders in a hurry: hold the key, move the mouse towards an order, let
 * go. What the player was pointing at when the wheel opened is what the
 * order is about (the foe to focus, the ally to assist, the spot to
 * hold).
 */
public class RadialScreen extends Screen {
    private record Wedge(String key, Orders.Command command) {}

    private static final Wedge[] WEDGES = {
            new Wedge("follow", Orders.Command.FOLLOW), new Wedge("focus", Orders.Command.FOCUS), new Wedge("hold", Orders.Command.HOLD),
            new Wedge("guard", Orders.Command.GUARD), new Wedge("retreat", Orders.Command.RETREAT), new Wedge("recall", Orders.Command.RECALL),
            new Wedge("stance", null), new Wedge("assist", Orders.Command.ASSIST), new Wedge("attach", Orders.Command.ATTACH),
            new Wedge("formation", Orders.Command.FORMATION),
    };
    private final Entity pointed;
    private final BlockPos spot;
    private final int key;
    private int chosen = -1;

    public RadialScreen(int key) {
        super(Component.translatable("psycho_living_armor.radial.title"));
        this.key = key;
        pointed = LegionView.pointedEntity(48);
        spot = LegionView.pointedSpot(48);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, width, height, 0x60080410);
    }

    private int radius() {
        return Math.min(86, Math.min(width, height) / 2 - 26);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int cx = width / 2, cy = height / 2, r = radius();
        double dx = mouseX - cx, dy = mouseY - cy;
        chosen = -1;
        if (dx * dx + dy * dy > 18 * 18) {
            double angle = Math.atan2(dy, dx) + Math.PI / 2;
            double turn = (angle / (Math.PI * 2) % 1 + 1) % 1;
            chosen = (int) Math.floor(turn * WEDGES.length + 0.5) % WEDGES.length;
        }
        for (int i = 0; i < WEDGES.length; i++) {
            double angle = Math.PI * 2 * i / WEDGES.length - Math.PI / 2;
            int x = cx + (int) Math.round(Math.cos(angle) * r), y = cy + (int) Math.round(Math.sin(angle) * r * 0.82);
            Component label = label(WEDGES[i]);
            int w = Math.max(54, font.width(label) + 10);
            boolean on = i == chosen, can = can(WEDGES[i]);
            g.fill(x - w / 2, y - 9, x + w / 2, y + 9, on ? 0xF05A3FC0 : 0xE0181228);
            g.renderOutline(x - w / 2, y - 9, w, 18, on ? 0xFFE8DCFF : 0xFF6B5BD0);
            g.drawCenteredString(font, label, x, y - 4, can ? on ? 0xFFFFFFFF : 0xFFD8CCFF : 0xFF6A6080);
        }
        int count = LegionView.SELECTED.size();
        g.drawCenteredString(font, count == 0 ? Component.translatable("psycho_living_armor.radial.all") : Component.translatable("psycho_living_armor.radial.some", count),
                cx, cy - 10, 0xFFEDE8FF);
        Component about = pointed != null ? pointed.getName() : spot != null ? Component.translatable("psycho_living_armor.radial.spot") : Component.empty();
        g.drawCenteredString(font, font.plainSubstrByWidth(about.getString(), 110), cx, cy + 2, 0xFFA79BC8);
    }

    private Component label(Wedge wedge) {
        if (wedge.command == null) {
            return Component.translatable("psycho_living_armor.order." + LegionView.nextStance().name().toLowerCase(java.util.Locale.ROOT));
        }
        return Component.translatable("psycho_living_armor.order." + wedge.key);
    }

    private boolean can(Wedge wedge) {
        if (wedge.command == Orders.Command.FOCUS || wedge.command == Orders.Command.ASSIST || wedge.command == Orders.Command.ATTACH) {
            return pointed != null;
        }
        return true;
    }

    private void act() {
        if (chosen >= 0 && can(WEDGES[chosen])) {
            Wedge wedge = WEDGES[chosen];
            Orders.Command command = wedge.command == null ? LegionView.nextStance() : wedge.command;
            int number = command == Orders.Command.FORMATION ? -1 : 0;
            // "hold" and "guard" take the spot pointed at; with nothing pointed at, each holds where it stands
            LegionView.order(command, pointed, command == Orders.Command.HOLD || command == Orders.Command.GUARD ? spot : null, number);
        }
        Minecraft.getInstance().setScreen(null);
    }

    @Override
    public void tick() {
        // letting go of the key gives the order
        if (key != InputConstants.UNKNOWN.getValue() && !InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), key)) {
            act();
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        act();
        return true;
    }
}
