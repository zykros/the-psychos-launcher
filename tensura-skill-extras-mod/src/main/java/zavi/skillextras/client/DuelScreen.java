package zavi.skillextras.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import zavi.skillextras.DuelNet;
import zavi.skillextras.PossessionDuel;
import zavi.skillextras.Sounds;

/**
 * The screen of a possession battle: the mob above on the right, the
 * player below on the left, a Will bar for each, what just happened, and
 * the four moves. Everything it shows comes from the server
 * (DuelNet.State); a button only says which move was chosen.
 *
 * The battle's music is this game's own doing: its theme loops from the
 * screen's opening to the battle's end, in place of the game's music and
 * as loud as the Music slider says, and a win ends on a few bright notes.
 * Nobody else hears it.
 */
public class DuelScreen extends Screen {
    private static final int PANEL = 0xE0100818, EDGE = 0xFF6B4BB8, TEXT = 0xFFF2ECFF, DIM = 0xFFA79BC8;
    private DuelNet.State state;
    /** The Will bars as drawn: they slide to the real numbers. */
    private float shownWill, shownFoe;
    private final Button[] moves = new Button[4];
    private boolean waiting;
    private int leaveAsked, closeIn = -1, ticksSince;
    /** The theme while it plays; one at most, whatever screens come and go. */
    private static SoundInstance theme, fanfare;

    public DuelScreen(DuelNet.State state) {
        super(Component.translatable("tensura_skill_extras.duel.title"));
        this.state = state;
        shownWill = state.will();
        shownFoe = state.foeWill();
    }

    /** News from the server. */
    public void update(DuelNet.State next) {
        boolean newTurn = next.turns() != state.turns() || next.end() != 0;
        state = next;
        ticksSince = 0;
        if (newTurn) {
            waiting = false;
        }
        if (next.end() != 0 && closeIn < 0) {
            quiet();
            if (next.end() == PossessionDuel.End.WON.ordinal()) {
                fanfare = music(Sounds.DUEL_VICTORY, false);
                Minecraft.getInstance().getSoundManager().play(fanfare);
            }
            closeIn = next.end() == PossessionDuel.End.WON.ordinal() ? 30 : 50;
        }
        refresh();
    }

    private static SoundInstance music(SoundEvent sound, boolean loops) {
        return new SimpleSoundInstance(sound.getLocation(), SoundSource.MUSIC, 1f, 1f, SoundInstance.createUnseededRandom(), loops, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true);
    }

    /** The theme begins, and the game's own music gives way to it. */
    private void strike() {
        Minecraft game = Minecraft.getInstance();
        if (state.end() != 0 || theme != null && game.getSoundManager().isActive(theme)) {
            return;
        }
        game.getMusicManager().stopPlaying();
        theme = music(Sounds.DUEL_MUSIC, true);
        game.getSoundManager().play(theme);
    }

    private static void quiet() {
        if (theme != null) {
            Minecraft.getInstance().getSoundManager().stop(theme);
            theme = null;
        }
    }

    /** Whether the battle's theme is playing in this game. */
    public static boolean playing() {
        return theme != null && Minecraft.getInstance().getSoundManager().isActive(theme);
    }

    /** Whether the notes of a win are playing in this game. */
    public static boolean fanfare() {
        return fanfare != null && Minecraft.getInstance().getSoundManager().isActive(fanfare);
    }

    /** However the screen goes, the theme goes with it. */
    @Override
    public void removed() {
        quiet();
        super.removed();
    }

    private int left() {
        return Math.max(8, width / 2 - 190);
    }

    private int right() {
        return Math.min(width - 8, width / 2 + 190);
    }

    private int boxTop() {
        return height - 86;
    }

    @Override
    protected void init() {
        String[] keys = {"strike", "drain", "guard", "possess"};
        int w = (right() - left() - 12) / 2 - (right() - left()) / 4, x0 = left() + (right() - left()) / 2 + 2;
        w = (right() - x0 - 10) / 2;
        for (int i = 0; i < 4; i++) {
            int move = i;
            moves[i] = Button.builder(Component.empty(), b -> choose(move)).bounds(x0 + (i % 2) * (w + 4), boxTop() + 10 + (i / 2) * 26, w, 20)
                    .tooltip(Tooltip.create(Component.translatable("tensura_skill_extras.duel.tip." + keys[i]))).build();
            addRenderableWidget(moves[i]);
        }
        refresh();
        strike();
    }

    private void refresh() {
        if (moves[0] == null) {
            return;
        }
        moves[0].setMessage(Component.translatable("tensura_skill_extras.duel.move.strike"));
        moves[1].setMessage(Component.translatable("tensura_skill_extras.duel.move.drain"));
        moves[2].setMessage(Component.translatable("tensura_skill_extras.duel.move.guard"));
        moves[3].setMessage(Component.translatable("tensura_skill_extras.duel.move.possess", state.chance()));
        for (Button move : moves) {
            move.active = !waiting && state.end() == 0;
        }
    }

    private void choose(int move) {
        if (waiting || state.end() != 0) {
            return;
        }
        waiting = true;
        leaveAsked = 0;
        refresh();
        ClientPlayNetworking.send(new DuelNet.Act(move));
    }

    @Override
    public void tick() {
        ticksSince++;
        Minecraft game = Minecraft.getInstance();
        // a song of the game's own that starts in the middle of a battle is sent away
        if (theme != null && ticksSince % 20 == 0 && game.getMusicManager().isPlayingMusic(game.getSituationalMusic())) {
            game.getMusicManager().stopPlaying();
        }
        if (leaveAsked > 0) {
            leaveAsked--;
        }
        if (closeIn > 0 && --closeIn == 0) {
            Minecraft.getInstance().setScreen(null);
        }
    }

    /** Esc: once to be asked, twice to give up. After the end it just closes. */
    @Override
    public void onClose() {
        if (state.end() != 0) {
            super.onClose();
        } else if (leaveAsked > 0) {
            ClientPlayNetworking.send(new DuelNet.Act(PossessionDuel.Move.FLEE.ordinal()));
            leaveAsked = 0;
        } else {
            leaveAsked = 80;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fillGradient(0, 0, width, height, 0xD0080410, 0xE0180830);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        shownWill += (state.will() - shownWill) * 0.2f;
        shownFoe += (state.foeWill() - shownFoe) * 0.2f;
        Minecraft game = Minecraft.getInstance();
        int l = left(), r = right(), top = boxTop(), mid = (l + r) / 2;
        if (leaveAsked <= 0) {
            g.drawCenteredString(font, title, width / 2, 8, DIM);
        }

        // the mob: its plate on the left, itself on the right
        int foeFloor = Math.max(70, top / 2 + 4);
        plate(g, l, 26, mid - l - 10, state.mobName(), shownFoe, 0xFFE0487A);
        ground(g, r - 90, foeFloor);
        Entity mob = game.level == null ? null : game.level.getEntity(state.mobId());
        if (mob instanceof LivingEntity living && living.isAlive()) {
            figure(g, living, r - 150, foeFloor - 96, r - 30, foeFloor + 4, 44, mouseX, mouseY);
        }
        // the player: themselves on the left, their plate on the right
        ground(g, l + 80, top - 6);
        if (game.player != null) {
            int tall = Mth.clamp(top - 70, 60, 124);
            figure(g, game.player, l + 20, top - 2 - tall, l + 140, top - 2, tall * 6 / 10, mouseX, mouseY);
        }
        plate(g, mid + 10, top - 44, r - mid - 10, Component.translatable("tensura_skill_extras.duel.you"), shownWill, 0xFF5AC8FF);

        // what happened, and the moves (the buttons are widgets, drawn by super)
        g.fill(l, top, r, height - 8, PANEL);
        g.renderOutline(l, top, r - l, height - 8 - top, EDGE);
        int textWidth = mid - l - 8;
        int y = top + 10;
        for (var line : font.split(state.first(), textWidth)) {
            g.drawString(font, line, l + 8, y, TEXT);
            y += 10;
        }
        y += 3;
        for (var line : font.split(state.second(), textWidth)) {
            g.drawString(font, line, l + 8, y, DIM);
            y += 10;
        }
        if (state.end() == 0) {
            int seconds = Math.max(0, state.seconds() - ticksSince / 20);
            g.drawString(font, Component.translatable("tensura_skill_extras.duel.time", seconds), l + 8, height - 22, seconds <= 3 ? 0xFFFF6060 : DIM);
        }
        if (leaveAsked > 0) {
            g.fill(0, 4, width, 18, 0xF0200008);
            g.drawCenteredString(font, Component.translatable("tensura_skill_extras.duel.flee"), width / 2, 7, 0xFFFF8080);
        }
        for (Button move : moves) {
            if (move != null) {
                move.render(g, mouseX, mouseY, delta);
            }
        }
    }

    private void plate(GuiGraphics g, int x, int y, int w, Component name, float will, int colour) {
        g.fill(x, y, x + w, y + 36, PANEL);
        g.renderOutline(x, y, w, 36, EDGE);
        g.drawString(font, font.plainSubstrByWidth(name.getString(), w - 12), x + 6, y + 5, TEXT);
        String label = Component.translatable("tensura_skill_extras.duel.will").getString();
        g.drawString(font, label, x + 6, y + 21, DIM);
        int bx = x + 10 + font.width(label), bw = x + w - 34 - bx;
        g.fill(bx, y + 21, bx + bw, y + 29, 0xFF20182C);
        float part = Mth.clamp(will / (float) PossessionDuel.FULL, 0f, 1f);
        g.fill(bx, y + 21, bx + Math.round(bw * part), y + 29, part < 0.25f ? 0xFFFF5050 : colour);
        g.renderOutline(bx - 1, y + 20, bw + 2, 10, 0xFF000000);
        g.drawString(font, String.valueOf(Math.round(will)), x + w - 28, y + 21, TEXT);
    }

    private static void ground(GuiGraphics g, int x, int y) {
        for (int i = 0; i < 5; i++) {
            g.fill(x - 56 + i * 7, y - 4 + i, x + 56 - i * 7, y - 3 + i, 0x40B090FF);
        }
    }

    private static void figure(GuiGraphics g, LivingEntity who, int x1, int y1, int x2, int y2, int size, int mouseX, int mouseY) {
        float tall = Math.max(who.getBbHeight(), who.getBbWidth());
        int scale = Math.max(6, Math.round(size * 1.8f / Math.max(0.6f, tall)));
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, x1, y1, x2, y2, scale, 0.0625f, mouseX, mouseY, who);
    }
}
