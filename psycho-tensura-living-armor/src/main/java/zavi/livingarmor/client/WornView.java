package zavi.livingarmor.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import zavi.livingarmor.link.Links;
import zavi.livingarmor.link.WornState;
import zavi.livingarmor.net.Net;

/**
 * What a player's game knows of a wearing it is part of, and what it
 * draws for it: the worn armor's own display along the bottom of its
 * screen (both lives, both magicules, the last blow, foes about, its
 * arts on the keys 1 to 5), and a small plate for the wearer.
 */
public final class WornView {
    private WornView() {}

    /** How far behind the wearer a worn armor's view sits. */
    public static final float DISTANCE = 4.5f;
    private static final int PANEL = 0xB0100818, EDGE = 0xFF6B4BB8, TEXT = 0xFFF2ECFF, DIM = 0xFFA79BC8, RED = 0xFFE0485A, BLUE = 0xFF48A8FF, BACK = 0xFF20182C;
    public static WornState state = WornState.NONE;
    private static int sinceHeard;

    public static void heard(WornState next) {
        state = next;
        sinceHeard = 0;
    }

    public static void forget() {
        state = WornState.NONE;
    }

    /** This game's player is being worn. */
    public static boolean worn() {
        return state.role() == WornState.ARMOR;
    }

    /** This game's player wears an armor. */
    public static boolean wearing() {
        return state.role() == WornState.WEARER;
    }

    /** Whether the view should circle this creature: it is the wearer of this game's player. */
    public static boolean circles(Entity entity) {
        return worn() && entity != null && entity.getId() == state.wearer();
    }

    static void tick(Minecraft game) {
        // a server that has gone quiet about it has ended it
        if (state.role() != WornState.GONE && ++sinceHeard > 100) {
            state = WornState.NONE;
        }
        if (!worn() || game.screen != null) {
            return;
        }
        // a worn armor has no hot bar; its number keys are its arts (and must not open the spectator's menu)
        for (int i = 0; i < game.options.keyHotbarSlots.length; i++) {
            while (game.options.keyHotbarSlots[i].consumeClick()) {
                if (i <= Links.LEAVE) {
                    act(i);
                }
            }
        }
    }

    public static void act(int art) {
        if (ClientPlayNetworking.canSend(Net.Act.TYPE)) {
            ClientPlayNetworking.send(new Net.Act(art));
        }
    }

    static void draw(GuiGraphics g, DeltaTracker delta) {
        Minecraft game = Minecraft.getInstance();
        if (game.options.hideGui || game.player == null || state.role() == WornState.GONE) {
            return;
        }
        if (worn()) {
            armor(g, game);
        } else {
            wearer(g, game);
        }
    }

    /**
     * Along the very bottom, where a worn armor (a spectator, to the game) has no hot bar, hearts or hunger of its own:
     * low enough to stay under the chat.
     */
    private static void armor(GuiGraphics g, Minecraft game) {
        Font font = game.font;
        WornState s = state;
        int w = Math.min(312, g.guiWidth() - 4), l = (g.guiWidth() - w) / 2, t = g.guiHeight() - 40;
        g.fill(l, t, l + w, t + 39, PANEL);
        g.renderOutline(l, t, w, 39, EDGE);
        int label = 42, side = 76, bar = (w - label - side - 20) / 2;
        row(g, font, l + 4, t + 3, label, bar, s.other(), s.wearerHealth(), s.wearerMost(), s.wearerMagicule(), s.wearerMostMagicule(), true);
        row(g, font, l + 4, t + 13, label, bar, Component.translatable("psycho_living_armor.worn.hud.you").getString(), s.armorHealth(), s.armorMost(), s.armorMagicule(),
                s.armorMostMagicule(), false);
        int x = l + w - side - 2;
        String foes = Component.translatable("psycho_living_armor.worn.hud.foes", s.foes()).getString();
        g.drawString(font, font.plainSubstrByWidth(foes, side), x, t + 3, s.foes() > 0 ? 0xFFFF7060 : DIM);
        String now = Component.translatable("psycho_living_armor.worn.hud.takes", Math.round(s.share() * 100), Math.round(s.protection() * 100)).getString();
        if (s.guard() > 0) {
            now = Component.translatable("psycho_living_armor.worn.hud.guard", (s.guard() + 19) / 20).getString();
        } else if (s.barrier() > 0) {
            now = Component.translatable("psycho_living_armor.worn.hud.barrier", RaiseScreen.one(s.barrier())).getString();
        } else if (s.blowAge() < 60) {
            now = Component.translatable("psycho_living_armor.worn.hud.blow", RaiseScreen.one(s.blow()), RaiseScreen.one(s.taken())).getString();
        }
        g.drawString(font, font.plainSubstrByWidth(now, side), x, t + 13, s.guard() > 0 || s.barrier() > 0 ? 0xFF9BE8FF : s.blowAge() < 60 ? 0xFFFFB0A0 : DIM);
        int each = (w - 6) / 5;
        for (int i = 0; i < 5; i++) {
            int bx = l + 4 + i * each, by = t + 24;
            int cooling = i < 4 ? s.cooling()[i] : 0;
            g.fill(bx, by, bx + each - 2, by + 13, cooling > 0 ? 0xFF181020 : 0xFF2A1C48);
            g.renderOutline(bx, by, each - 2, 13, cooling > 0 ? 0xFF3A2C58 : EDGE);
            g.drawString(font, String.valueOf(i + 1), bx + 3, by + 3, 0xFFFFD86B);
            String name = cooling > 0 ? (cooling + 19) / 20 + "s" : Component.translatable("psycho_living_armor.worn.art." + i).getString();
            name = font.plainSubstrByWidth(name, each - 14);
            g.drawString(font, name, bx + 11 + (each - 14 - font.width(name)) / 2, by + 3, cooling > 0 ? DIM : TEXT);
        }
    }

    private static void row(GuiGraphics g, Font font, int x, int y, int label, int bar, String name, float health, float most, float magicule, float mostMagicule, boolean other) {
        g.drawString(font, font.plainSubstrByWidth(name, label - 2), x, y, other ? TEXT : DIM);
        bar(g, font, x + label, y, bar, health, most, RED);
        bar(g, font, x + label + bar + 4, y, bar, magicule, mostMagicule, BLUE);
    }

    /** 1234, 12k, 1.2M: short enough for a bar. */
    static String brief(double number) {
        float value = (float) number;
        float a = Math.abs(value);
        return a >= 1.0e6f ? RaiseScreen.one(value / 1.0e6f) + "M" : a >= 10000 ? Math.round(value / 1000) + "k" : RaiseScreen.whole(value);
    }

    private static void bar(GuiGraphics g, Font font, int x, int y, int w, float value, float most, int colour) {
        g.fill(x, y, x + w, y + 9, BACK);
        float part = most <= 0 ? 0 : Mth.clamp(value / most, 0f, 1f);
        g.fill(x, y, x + Math.round(w * part), y + 9, part < 0.25f && colour == RED ? 0xFFFF3030 : colour);
        String text = brief(value) + "/" + brief(most);
        if (font.width(text) + 4 <= w) {
            g.drawString(font, text, x + (w - font.width(text)) / 2, y + 1, 0xFFFFFFFF);
        }
    }

    private static void wearer(GuiGraphics g, Minecraft game) {
        Font font = game.font;
        WornState s = state;
        // on the right, clear of Tensura's own bars and skill slots on the left
        int w = 100, l = g.guiWidth() - w - 4, t = g.guiHeight() / 2 - 22;
        g.fill(l, t, l + w, t + 44, PANEL);
        g.renderOutline(l, t, w, 44, EDGE);
        g.drawString(font, font.plainSubstrByWidth(s.other(), w - 8), l + 4, t + 4, TEXT);
        bar(g, font, l + 4, t + 14, w - 8, s.armorHealth(), s.armorMost(), RED);
        bar(g, font, l + 4, t + 24, w - 8, s.armorMagicule(), s.armorMostMagicule(), BLUE);
        String line = s.guard() > 0 ? Component.translatable("psycho_living_armor.worn.hud.guard", (s.guard() + 19) / 20).getString()
                : s.barrier() > 0 ? Component.translatable("psycho_living_armor.worn.hud.barrier", RaiseScreen.one(s.barrier())).getString()
                : s.blowAge() < 60 ? Component.translatable("psycho_living_armor.worn.hud.blow_wearer", RaiseScreen.one(s.blow()), RaiseScreen.one(s.taken())).getString()
                : Component.translatable("psycho_living_armor.worn.hud.takes", Math.round(s.share() * 100), Math.round(s.protection() * 100)).getString();
        g.drawString(font, font.plainSubstrByWidth(line, w - 8), l + 4, t + 34, s.guard() > 0 || s.barrier() > 0 ? 0xFF9BE8FF : DIM);
    }
}
