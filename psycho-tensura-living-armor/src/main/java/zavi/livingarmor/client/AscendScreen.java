package zavi.livingarmor.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.net.Net;

/**
 * The one choice between the two Ultimate Skills. Each side says what it
 * gives; a side's button must be pressed twice, because the choice
 * cannot be taken back. The server decides whether the choice is open.
 */
public class AscendScreen extends Screen {
    private static final String[] KEYS = {"hephaestus", "aegis"};
    private static final int[] TINT = {0xFFFFC46B, 0xFF8FD8FF};
    private final Button[] choose = new Button[2];
    private int armed = -1;

    public AscendScreen() {
        super(Component.translatable("psycho_living_armor.ascend.title"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int panel() {
        return Math.min(190, (width - 30) / 2);
    }

    private int left(int side) {
        int w = panel();
        return width / 2 + (side == 0 ? -w - 5 : 5);
    }

    private int top() {
        return Math.max(4, height / 2 - 112);
    }

    private int bottom() {
        return Math.min(height - 4, top() + 224);
    }

    @Override
    protected void init() {
        for (int side = 0; side < 2; side++) {
            int which = side;
            choose[side] = Button.builder(Component.translatable("psycho_living_armor.ascend.choose"), b -> press(which))
                    .bounds(left(side) + 8, bottom() - 26, panel() - 16, 20).build();
            addRenderableWidget(choose[side]);
        }
    }

    private void press(int side) {
        if (armed != side) {
            armed = side;
            for (int i = 0; i < 2; i++) {
                choose[i].setMessage(Component.translatable(i == side ? "psycho_living_armor.ascend.confirm" : "psycho_living_armor.ascend.choose"));
            }
            return;
        }
        if (ClientPlayNetworking.canSend(Net.Ascend.TYPE)) {
            ClientPlayNetworking.send(new Net.Ascend(side));
        }
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int w = panel(), t = top(), b = bottom();
        g.drawCenteredString(font, title, width / 2, Math.max(2, t - 12), 0xFFFFE9B0);
        for (int side = 0; side < 2; side++) {
            int l = left(side);
            g.fill(l, t, l + w, b, 0xE0100C18);
            g.renderOutline(l, t, w, b - t, armed == side ? TINT[side] : 0xFF4A4460);
            ResourceLocation icon = LivingArmor.id("textures/skill/" + KEYS[side] + ".png");
            g.blit(icon, l + 8, t + 8, 0, 0, 24, 24, 24, 24);
            g.drawString(font, Component.translatable("psycho_living_armor.skill." + KEYS[side]), l + 38, t + 10, TINT[side]);
            g.drawString(font, Component.translatable("psycho_living_armor.ascend." + KEYS[side] + ".lord"), l + 38, t + 21, 0xFFA8A0C0);
            int y = t + 40;
            for (int i = 1; i <= 6 && y < b - 36; i++) {
                for (FormattedCharSequence line : font.split(Component.translatable("psycho_living_armor.ascend." + KEYS[side] + "." + i), w - 16)) {
                    if (y >= b - 36) {
                        break;
                    }
                    g.drawString(font, line, l + 8, y, 0xFFE4E0F0);
                    y += 9;
                }
                y += 3;
            }
        }
        g.drawCenteredString(font, Component.translatable("psycho_living_armor.ascend.final"), width / 2, Math.min(height - 10, b + 3), 0xFFFF9090);
    }
}
