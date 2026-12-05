package zavi.psychotokens.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import zavi.psychotokens.pets.PetNet;
import zavi.psychotokens.pets.Pets;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The Psycho Pet screen: the gacha, and the collection.
 *
 * The gacha side has the capsule turning in a shaft of light with the
 * rarest pets circling it, and the two pull buttons. Pulling plays the
 * capsule shaking, a flash, and then each pet arriving on a card with
 * spinning rays in the colour of its rarity. The collection side is the
 * hundred pets in a grid (the ones not yet found are shadows), where a
 * click chooses which is out.
 *
 * Nothing is decided here: every click is a request to the server.
 */
public class GachaScreen extends Screen {
    private static final Identifier BANNER = Identifier.of("psychotokens", "textures/gui/gacha_banner.png");
    private static final Identifier CAPSULE = Identifier.of("psychotokens", "textures/item/pet_capsule.png");
    private static final Identifier CAPSULE_OPEN = Identifier.of("psychotokens", "textures/gui/capsule_open.png");
    private static final Identifier TOKEN = Identifier.of("psychotokens", "textures/item/psycho_token.png");
    private static final int[] RARITY_COLOUR = {0xFFE8E8F0, 0xFF5CC8FF, 0xFFC77DFF, 0xFFFFC83D, 0xFFFF5C8A};
    private static final String[] RARITY_NAME = {"Common", "Rare", "Epic", "Legendary", "Mythic"};
    private static final int COLUMNS = 10, ROWS = 5, CELL = 26;

    /** Something to click: where it is, what it says, and what it does. */
    private final class Button {
        int x, y, w, h, colour;
        String label, small;
        Runnable action;
        boolean enabled = true;

        Button(String label, String small, int colour, Runnable action) {
            this.label = label;
            this.small = small;
            this.colour = colour;
            this.action = action;
        }

        boolean over(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        void draw(DrawContext ctx, int mx, int my) {
            boolean hover = enabled && over(mx, my);
            int base = enabled ? colour : 0xFF555566;
            int top = shade(base, hover ? 1.25f : 1.0f), bottom = shade(base, hover ? 0.85f : 0.65f);
            ctx.fill(x + 1, y + h, x + w + 1, y + h + 2, 0x66000000);                 // a soft drop shadow
            ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, hover ? 0xFFFFFFFF : 0xCC1B1030); // the rim, lit when pointed at
            ctx.fillGradient(x, y, x + w, y + h, top, bottom);
            ctx.fill(x + 1, y + 1, x + w - 1, y + 2, 0x55FFFFFF);                     // a highlight along the top
            if (hover) {                                                               // a sheen sliding across
                int at = x + (int) ((time * 90) % (w + 40)) - 20;
                ctx.enableScissor(x, y, x + w, y + h);
                ctx.fillGradient(at, y, at + 14, y + h, 0x33FFFFFF, 0x11FFFFFF);
                ctx.disableScissor();
            }
            int textY = small == null ? y + (h - 8) / 2 : y + 5;
            ctx.drawCenteredTextWithShadow(textRenderer, label, x + w / 2, textY, enabled ? 0xFFFFFFFF : 0xFFAAAAAA);
            if (small != null) {
                ctx.drawCenteredTextWithShadow(textRenderer, small, x + w / 2, y + h - 12, enabled ? 0xFFFFF3B0 : 0xFF999999);
            }
        }
    }

    /** A speck of light drifting up the backdrop. */
    private static final class Spark {
        float x, y, speed, size, phase;
    }

    private final List<Button> gachaButtons = new ArrayList<>(), collectionButtons = new ArrayList<>(), tabs = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private final Random random = new Random();
    private boolean collection;
    private int page;
    private float time;        // seconds the screen has been open
    private long lastFrame;
    private String message = "";
    private float messageUntil;
    private boolean waiting;   // a pull has been asked for and not yet answered

    // The reveal: which pulls are being shown, and how far through.
    private List<PetClient.Pulled> pulls = List.of();
    private int showing = -1;  // -1 the capsule is shaking, then the index of the card on show, then pulls.size() for the summary
    private float phaseStart;
    private boolean flashPlayed;

    public GachaScreen() {
        super(Text.literal("Psycho Pets"));
    }

    @Override
    protected void init() {
        tabs.clear();
        gachaButtons.clear();
        collectionButtons.clear();
        Button gacha = new Button("Gacha", null, 0xFFB14DFF, () -> collection = false);
        Button album = new Button("Collection", null, 0xFF3D9BFF, () -> collection = true);
        place(gacha, 8, 6, 62, 18);
        place(album, 74, 6, 76, 18);
        tabs.add(gacha);
        tabs.add(album);

        int cx = width / 2, by = height - 78;
        Button one = new Button("PULL ×1", null, 0xFF3DA8FF, () -> pull(PetNet.PULL_ONE, 1));
        Button ten = new Button("PULL ×10", null, 0xFFFF5CA8, () -> pull(PetNet.PULL_TEN, 10));
        place(one, cx - 134, by, 126, 34);
        place(ten, cx + 8, by, 126, 34);
        gachaButtons.add(one);
        gachaButtons.add(ten);

        int gridX = gridX(), gridY = gridY(), under = gridY + ROWS * CELL + 6;
        Button prev = new Button("<", null, 0xFF6A5ACD, () -> page = Math.max(0, page - 1));
        Button next = new Button(">", null, 0xFF6A5ACD, () -> page = Math.min(pages() - 1, page + 1));
        Button away = new Button("Put pet away", null, 0xFF8A6FB0, () -> PetClient.ask(PetNet.CHOOSE, ""));
        Button storage = new Button("Open storage", null, 0xFFE0963D, () -> PetClient.ask(PetNet.STORAGE, ""));
        Button fetch = new Button("Fetching", null, 0xFF3DBE6C, () -> PetClient.ask(PetNet.TOGGLE_PICKUP, ""));
        place(prev, gridX, under, 18, 18);
        place(next, gridX + COLUMNS * CELL - 18, under, 18, 18);
        place(away, gridX + 24, under, 70, 18);
        place(storage, gridX + 98, under, 70, 18);
        place(fetch, gridX + 172, under, 62, 18);
        collectionButtons.add(prev);
        collectionButtons.add(next);
        collectionButtons.add(away);
        collectionButtons.add(storage);
        collectionButtons.add(fetch);

        if (sparks.isEmpty()) {
            for (int i = 0; i < 70; i++) {
                Spark s = new Spark();
                s.x = random.nextFloat();
                s.y = random.nextFloat();
                s.speed = 0.01f + random.nextFloat() * 0.03f;
                s.size = 1 + random.nextInt(2);
                s.phase = random.nextFloat() * 6.28f;
                sparks.add(s);
            }
            sound("gacha.open", 1f);
        }
    }

    private static void place(Button b, int x, int y, int w, int h) {
        b.x = x;
        b.y = y;
        b.w = w;
        b.h = h;
    }

    private int gridX() {
        return Math.max(118, width / 2 - COLUMNS * CELL / 2 + 54);
    }

    private int gridY() {
        return Math.max(34, height / 2 - ROWS * CELL / 2 - 6);
    }

    private int pages() {
        return (Pets.all().size() + COLUMNS * ROWS - 1) / (COLUMNS * ROWS);
    }

    private static int shade(int colour, float by) {
        int r = Math.min(255, (int) (((colour >> 16) & 255) * by)), g = Math.min(255, (int) (((colour >> 8) & 255) * by)), b = Math.min(255, (int) ((colour & 255) * by));
        return (colour & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int alpha(int colour, float a) {
        return (MathHelper.clamp((int) (a * 255), 0, 255) << 24) | (colour & 0xFFFFFF);
    }

    private void sound(String name, float pitch) {
        MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvent.of(Identifier.of("psychotokens", name)), pitch, 0.8f));
    }

    private void pull(int what, int count) {
        if (waiting || revealing()) {
            return;
        }
        int withTokens = Math.max(0, count - PetClient.capsules);
        if (PetClient.tokens < withTokens * PetClient.price) {
            say("You need " + count * PetClient.price + " Psycho Tokens for that. You have " + PetClient.tokens + ".");
            return;
        }
        waiting = true;
        PetClient.ask(what, "");
    }

    /** The server's answer to a pull: play it out. */
    public void reveal(List<PetClient.Pulled> got) {
        waiting = false;
        if (got.isEmpty()) {
            return;
        }
        collection = false;
        pulls = got;
        showing = -1;
        phaseStart = time;
        flashPlayed = false;
        sound("gacha.shake", 1f);
    }

    public void say(String text) {
        waiting = false;
        message = text;
        messageUntil = time + 4;
    }

    private boolean revealing() {
        return !pulls.isEmpty();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // The backdrop is drawn in render(); the game's own blur and darkening are left out.
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        time += dt;
        RenderSystem.enableBlend();

        backdrop(ctx, dt);
        if (collection && !revealing()) {
            album(ctx, mouseX, mouseY);
        } else {
            machine(ctx, mouseX, mouseY);
        }
        header(ctx, mouseX, mouseY);
        if (revealing()) {
            revealing(ctx);
        }
        if (time < messageUntil && !message.isEmpty()) {
            int w = textRenderer.getWidth(message) + 16;
            ctx.fill(width / 2 - w / 2, height - 30, width / 2 + w / 2, height - 14, 0xDD30102A);
            ctx.drawCenteredTextWithShadow(textRenderer, message, width / 2, height - 26, 0xFFFF9AB8);
        }
    }

    /** The painted sky, darkened at the edges, with specks of light drifting up it. */
    private void backdrop(DrawContext ctx, float dt) {
        // Cover the screen with the picture, whatever shape the window is.
        float scale = Math.max(width / 640f, height / 360f);
        int w = (int) Math.ceil(640 * scale), h = (int) Math.ceil(360 * scale);
        ctx.drawTexture(BANNER, (width - w) / 2, (height - h) / 2, w, h, 0f, 0f, 640, 360, 640, 360);
        ctx.fillGradient(0, 0, width, height / 3, 0xAA120826, 0x00120826);
        ctx.fillGradient(0, height * 2 / 3, width, height, 0x00120826, 0xCC120826);
        for (Spark s : sparks) {
            s.y -= s.speed * dt;
            if (s.y < 0) {
                s.y = 1;
                s.x = random.nextFloat();
            }
            float twinkle = 0.45f + 0.55f * MathHelper.sin(time * 3 + s.phase);
            int x = (int) (s.x * width), y = (int) (s.y * height), size = (int) s.size;
            ctx.fill(x, y, x + size, y + size, alpha(0xFFFFFF, twinkle * 0.9f));
            ctx.fill(x - size, y, x + size * 2, y + size, alpha(0xFFFFFF, twinkle * 0.25f));
            ctx.fill(x, y - size, x + size, y + size * 2, alpha(0xFFFFFF, twinkle * 0.25f));
        }
    }

    /** The title, the tabs, and what the player has to spend. */
    private void header(DrawContext ctx, int mouseX, int mouseY) {
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(width / 2f, 9, 0);
        float pulse = 1.5f + 0.04f * MathHelper.sin(time * 2.4f);
        m.scale(pulse, pulse, 1);
        ctx.drawCenteredTextWithShadow(textRenderer, "✦ PSYCHO PETS ✦", 0, 0, 0xFFFFE08A);
        m.pop();
        if (!revealing()) {
            for (Button tab : tabs) {
                boolean on = (tab == tabs.get(1)) == collection;
                tab.colour = on ? (tab == tabs.get(1) ? 0xFF3D9BFF : 0xFFB14DFF) : 0xFF4A3A66;
                tab.draw(ctx, mouseX, mouseY);
            }
        }
        // Tokens and capsules, top right.
        String tokens = String.valueOf(PetClient.tokens), capsules = String.valueOf(PetClient.capsules);
        int right = width - 8, w = 44 + textRenderer.getWidth(tokens) + textRenderer.getWidth(capsules) + 14;
        ctx.fill(right - w, 5, right, 23, 0xAA1B1030);
        ctx.drawTexture(TOKEN, right - w + 3, 6, 16, 16, 0f, 0f, 16, 16, 16, 16);
        ctx.drawTextWithShadow(textRenderer, tokens, right - w + 22, 10, 0xFF9AFF8A);
        int cx = right - w + 28 + textRenderer.getWidth(tokens);
        ctx.drawTexture(CAPSULE, cx, 6, 16, 16, 0f, 0f, 256, 256, 256, 256);
        ctx.drawTextWithShadow(textRenderer, capsules, cx + 19, 10, 0xFFFFB0DA);
    }

    /** Rays of light turning about a point, fading outwards. */
    private void rays(DrawContext ctx, float cx, float cy, float radius, int colour, float strength, float turn, int count) {
        MatrixStack m = ctx.getMatrices();
        for (int i = 0; i < count; i++) {
            m.push();
            m.translate(cx, cy, 0);
            m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(turn + i * 360f / count));
            float w = radius * (i % 2 == 0 ? 0.11f : 0.06f);
            m.scale(w, radius, 1);
            // A bar from the centre outwards: bright at the middle, gone at the end.
            ctx.fillGradient(-1, -1, 1, 0, alpha(colour, 0), alpha(colour, strength * (i % 2 == 0 ? 0.55f : 0.35f)));
            m.pop();
        }
    }

    private void pet(DrawContext ctx, Pets.Pet pet, float cx, float cy, float size, boolean known) {
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(cx, cy, 0);
        m.scale(size / 256f, size / 256f, 1);
        if (!known) {
            ctx.setShaderColor(0.05f, 0.03f, 0.12f, 0.8f);
        }
        ctx.drawTexture(Identifier.of("psychotokens", "textures/gui/pet/" + pet.id() + ".png"), -128, -128, 256, 256, 0f, 0f, 256, 256, 256, 256);
        ctx.setShaderColor(1, 1, 1, 1);
        m.pop();
    }

    private void picture(DrawContext ctx, Identifier texture, float cx, float cy, float size, float turnDegrees) {
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(cx, cy, 0);
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(turnDegrees));
        m.scale(size / 256f, size / 256f, 1);
        ctx.drawTexture(texture, -128, -128, 256, 256, 0f, 0f, 256, 256, 256, 256);
        m.pop();
    }

    /** The gacha: the capsule in its light, the rarest pets circling, the buttons, the odds. */
    private void machine(DrawContext ctx, int mouseX, int mouseY) {
        float cx = width / 2f, cy = height / 2f - 26;
        float big = Math.min(110, height * 0.36f);
        if (!revealing()) {
            rays(ctx, cx, cy, big * 1.5f, 0xFFE9A8, 0.5f, time * 14, 14);
            rays(ctx, cx, cy, big * 1.1f, 0xFF9AD8, 0.5f, -time * 9 + 13, 10);
            // The rarest pets circle the capsule: shadows until they are found.
            List<Pets.Pet> stars = new ArrayList<>(Pets.ofRarity(Pets.Rarity.LEGENDARY));
            stars.addAll(Pets.ofRarity(Pets.Rarity.MYTHIC));
            for (int pass = 0; pass < 2; pass++) { // those behind the capsule first, then those in front
                for (int i = 0; i < stars.size(); i++) {
                    float angle = time * 0.5f + i * 6.283f / stars.size();
                    float depth = MathHelper.sin(angle);
                    if ((depth < 0) != (pass == 0)) {
                        continue;
                    }
                    float size = big * (0.42f + 0.1f * depth);
                    pet(ctx, stars.get(i), cx + MathHelper.cos(angle) * big * 1.25f, cy + depth * big * 0.22f + MathHelper.sin(time * 2 + i) * 2,
                            size, PetClient.owned.containsKey(stars.get(i).id()));
                }
                if (pass == 0) {
                    float bob = MathHelper.sin(time * 1.8f) * 3;
                    picture(ctx, CAPSULE, cx, cy + bob, big, MathHelper.sin(time * 1.1f) * 6);
                }
            }
            for (Button b : gachaButtons) {
                boolean ten = b == gachaButtons.get(1);
                int count = ten ? 10 : 1;
                b.small = count * PetClient.price + " tokens" + (ten ? " · Rare or better!" : PetClient.capsules > 0 ? " · or a capsule" : "");
                b.enabled = !waiting;
                b.draw(ctx, mouseX, mouseY);
            }
            StringBuilder odds = new StringBuilder();
            for (int i = 0; i < 5; i++) {
                odds.append(i == 0 ? "" : "   ").append(RARITY_NAME[i]).append(' ').append(percent(PetClient.odds[i]));
            }
            ctx.drawCenteredTextWithShadow(textRenderer, odds.toString(), width / 2, height - 38, 0xFFD8C8F0);
            ctx.drawCenteredTextWithShadow(textRenderer, "A Legendary is certain within " + Math.max(1, PetClient.pity) + " more pulls   ·   "
                    + PetClient.owned.size() + " of " + Pets.all().size() + " pets found", width / 2, height - 26, 0xFFB8A8D8);
            storageBar(ctx, width / 2 - 100, height - 14, 200);
        }
    }

    private static String percent(double chance) {
        double p = chance * 100;
        return (p >= 10 || p == Math.rint(p) ? String.valueOf(Math.round(p)) : String.valueOf(Math.round(p * 10) / 10.0)) + "%";
    }

    /** How big the pet storage is and how near the next level. */
    private void storageBar(DrawContext ctx, int x, int y, int w) {
        float filled = PetClient.needed <= 0 ? 1 : MathHelper.clamp(PetClient.progress / (float) PetClient.needed, 0, 1);
        ctx.fill(x - 1, y - 1, x + w + 1, y + 9, 0xCC1B1030);
        ctx.fillGradient(x, y, x + (int) (w * filled), y + 8, 0xFFFFC83D, 0xFFE0782D);
        if (!PetClient.waiting.isEmpty()) { // the pet is at the grave and the storage is shut
            ctx.fillGradient(x, y, x + w, y + 8, 0xFF7A2D3D, 0xFF4A1B30);
            ctx.drawCenteredTextWithShadow(textRenderer, "Storage locked · your pet waits at your grave", x + w / 2, y, 0xFFFFB0B0);
            return;
        }
        String text = "Storage Lv " + PetClient.level + " · " + PetClient.capacity + " slots" + (PetClient.needed <= 0 ? " · MAX" : " · next " + PetClient.progress + "/" + PetClient.needed);
        ctx.drawCenteredTextWithShadow(textRenderer, text, x + w / 2, y, 0xFFFFFFFF);
    }

    /** The collection: every pet in a grid, a big look at the one pointed at, and the buttons. */
    private void album(DrawContext ctx, int mouseX, int mouseY) {
        int gridX = gridX(), gridY = gridY();
        List<Pets.Pet> all = Pets.all();
        Pets.Pet pointed = null;
        ctx.fill(gridX - 6, gridY - 6, gridX + COLUMNS * CELL + 6, gridY + ROWS * CELL + 30, 0xB81B1030);
        for (int i = 0; i < COLUMNS * ROWS; i++) {
            int n = page * COLUMNS * ROWS + i;
            if (n >= all.size()) {
                break;
            }
            Pets.Pet pet = all.get(n);
            int x = gridX + (i % COLUMNS) * CELL, y = gridY + (i / COLUMNS) * CELL;
            boolean have = PetClient.owned.containsKey(pet.id()), out = pet.id().equals(PetClient.active);
            boolean hover = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
            int colour = RARITY_COLOUR[pet.rarity().ordinal()];
            ctx.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, have ? alpha(colour, out ? 0.55f : 0.22f) : 0x55000000);
            if (out) { // the pet that is out: a rim that breathes
                int rim = alpha(0xFFFFFF, 0.6f + 0.4f * MathHelper.sin(time * 5));
                ctx.fill(x, y, x + CELL, y + 1, rim);
                ctx.fill(x, y + CELL - 1, x + CELL, y + CELL, rim);
                ctx.fill(x, y, x + 1, y + CELL, rim);
                ctx.fill(x + CELL - 1, y, x + CELL, y + CELL, rim);
            }
            float grow = hover ? 1.18f : 1f, bob = have && hover ? MathHelper.sin(time * 9) * 1.5f : 0;
            pet(ctx, pet, x + CELL / 2f, y + CELL / 2f - bob, (CELL - 4) * grow, have);
            if (hover) {
                pointed = pet;
            }
        }
        collectionButtons.get(0).enabled = page > 0;
        collectionButtons.get(1).enabled = page < pages() - 1;
        collectionButtons.get(2).enabled = !PetClient.active.isEmpty();
        collectionButtons.get(4).label = PetClient.pickup ? "Fetch: ON" : "Fetch: OFF";
        collectionButtons.get(4).colour = PetClient.pickup ? 0xFF3DBE6C : 0xFF9A4A4A;
        for (Button b : collectionButtons) {
            b.draw(ctx, mouseX, mouseY);
        }
        // To the left: a big look at the pet pointed at (or the one that is out).
        Pets.Pet look = pointed != null ? pointed : Pets.byId(PetClient.active);
        int px = gridX - 62, py = gridY + 44;
        if (look != null) {
            boolean have = PetClient.owned.containsKey(look.id());
            int colour = RARITY_COLOUR[look.rarity().ordinal()];
            rays(ctx, px, py, 60, colour & 0xFFFFFF, have ? 0.6f : 0.2f, time * 20, 12);
            float bob = MathHelper.sin(time * 3) * 2.5f, squash = 1 + MathHelper.sin(time * 6) * 0.03f;
            MatrixStack m = ctx.getMatrices();
            m.push();
            m.translate(px, py + 40, 0);
            m.scale(1 / squash, squash, 1);
            pet(ctx, look, 0, -40 - bob, 84, have);
            m.pop();
            ctx.drawCenteredTextWithShadow(textRenderer, have ? look.name() : "???", px, py + 50, colour);
            ctx.drawCenteredTextWithShadow(textRenderer, look.rarity().starString() + " " + look.rarity().title, px, py + 62, colour);
            Integer count = PetClient.owned.get(look.id());
            ctx.drawCenteredTextWithShadow(textRenderer, count == null ? "Not found yet" : look.id().equals(PetClient.active) ? "With you now" : "Pulled ×" + count + " · click to bring out",
                    px, py + 74, 0xFFD8C8F0);
        } else {
            ctx.drawCenteredTextWithShadow(textRenderer, "No pet is out.", px, py, 0xFFD8C8F0);
            ctx.drawCenteredTextWithShadow(textRenderer, "Click one to bring it out.", px, py + 12, 0xFFD8C8F0);
        }
        ctx.drawCenteredTextWithShadow(textRenderer, PetClient.owned.size() + " / " + all.size() + " found   ·   page " + (page + 1) + " of " + pages(),
                gridX + COLUMNS * CELL / 2, gridY - 18, 0xFFFFE08A);
        storageBar(ctx, gridX + 30, gridY + ROWS * CELL + 32, COLUMNS * CELL - 60);
    }

    /** A pull being played out: the capsule shakes and bursts, then the pets arrive one card at a time, then all together. */
    private void revealing(DrawContext ctx) {
        float cx = width / 2f, cy = height / 2f - 10;
        float since = time - phaseStart;
        ctx.fill(0, 0, width, height, 0x99080314);
        int best = 0;
        for (PetClient.Pulled p : pulls) {
            best = Math.max(best, p.pet().rarity().ordinal());
        }
        if (showing < 0) { // the capsule: shaking harder and harder, glowing the colour of the best thing inside
            float shakeFor = 1.5f, build = MathHelper.clamp(since / shakeFor, 0, 1);
            float shake = MathHelper.sin(since * (22 + build * 30)) * (4 + build * 16);
            float size = Math.min(130, height * 0.42f) * (1 + build * 0.12f);
            rays(ctx, cx, cy, size * (0.9f + build * 0.9f), RARITY_COLOUR[build > 0.55f ? best : 0] & 0xFFFFFF, 0.3f + build * 0.6f, time * (30 + build * 120), 16);
            picture(ctx, CAPSULE, cx + MathHelper.sin(since * 31) * build * 3, cy, size, shake);
            ctx.drawCenteredTextWithShadow(textRenderer, pulls.size() == 1 ? "Something is inside..." : "Ten capsules...", (int) cx, (int) (cy + size * 0.62f), 0xFFFFE08A);
            if (since >= shakeFor) {
                next();
            }
            return;
        }
        if (showing >= pulls.size()) {
            summary(ctx);
            return;
        }
        PetClient.Pulled pulled = pulls.get(showing);
        Pets.Pet pet = pulled.pet();
        int tier = pet.rarity().ordinal(), colour = RARITY_COLOUR[tier];
        if (!flashPlayed) {
            flashPlayed = true;
            sound("gacha." + (tier == 0 ? "common" : tier == 1 ? "rare" : tier == 2 ? "epic" : "legendary"), 1f);
        }
        float pop = MathHelper.clamp(since / 0.35f, 0, 1);
        float overshoot = pop < 1 ? pop * (1 + 0.5f * MathHelper.sin(pop * 3.14159f)) : 1; // springs past full size and back
        float size = Math.min(150, height * 0.46f);
        if (tier >= 3) {
            ctx.fill(0, 0, width, height, alpha(colour, 0.12f + 0.05f * MathHelper.sin(time * 6)));
        }
        rays(ctx, cx, cy, size * (1.1f + tier * 0.18f), colour & 0xFFFFFF, 0.55f + tier * 0.1f, time * (18 + tier * 10), 12 + tier * 2);
        rays(ctx, cx, cy, size * (0.8f + tier * 0.1f), 0xFFFFFF, 0.3f, -time * 26, 8);
        if (since < 0.6f) { // the opened capsule falling away
            picture(ctx, CAPSULE_OPEN, cx, cy + since * 160, size * 0.8f * (1 - since), since * 80);
        }
        float bob = MathHelper.sin(time * 3.2f) * 4, squash = 1 + MathHelper.sin(time * 6.4f) * 0.035f;
        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(cx, cy + size * 0.45f, 0);
        m.scale(overshoot / squash, overshoot * squash, 1);
        pet(ctx, pet, 0, -size * 0.45f - bob, size, true);
        m.pop();
        // Sparkles flying out from behind it.
        for (int i = 0; i < 10 + tier * 6; i++) {
            float life = (since * (0.5f + (i % 5) * 0.12f) + i * 0.137f) % 1f;
            float angle = i * 2.399f;
            float far = size * (0.3f + life * 0.9f);
            int sx = (int) (cx + MathHelper.cos(angle) * far), sy = (int) (cy + MathHelper.sin(angle) * far * 0.8f);
            int a = alpha(i % 3 == 0 ? 0xFFFFFF : colour, (1 - life) * 0.9f);
            ctx.fill(sx - 1, sy, sx + 2, sy + 1, a);
            ctx.fill(sx, sy - 1, sx + 1, sy + 2, a);
        }
        int textY = (int) (cy + size * 0.56f);
        m.push();
        m.translate(cx, textY, 0);
        m.scale(2 * overshoot, 2 * overshoot, 1);
        ctx.drawCenteredTextWithShadow(textRenderer, pet.name(), 0, 0, colour);
        m.pop();
        ctx.drawCenteredTextWithShadow(textRenderer, pet.rarity().starString() + "  " + pet.rarity().title, (int) cx, textY + 22, colour);
        if (pulled.isNew()) {
            float beat = 1.3f + 0.12f * MathHelper.sin(time * 9);
            m.push();
            m.translate(cx + size * 0.42f, cy - size * 0.38f, 0);
            m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(14));
            m.scale(beat, beat, 1);
            ctx.drawCenteredTextWithShadow(textRenderer, "NEW!", 0, 0, 0xFFFF5C8A);
            m.pop();
        } else {
            ctx.drawCenteredTextWithShadow(textRenderer, "You have this one: pet storage +" + pulled.gain(), (int) cx, textY + 34, 0xFFFFC83D);
        }
        ctx.drawCenteredTextWithShadow(textRenderer, pulls.size() > 1 ? (showing + 1) + " / " + pulls.size() + "   ·   click for the next, Space to skip" : "Click to carry on",
                (int) cx, height - 16, 0xFFB8A8D8);
        if (pulls.size() > 1 && since > (tier >= 3 ? 3.2f : tier == 2 ? 1.8f : 1.1f)) {
            next(); // ten pulls move on by themselves; the rarer the pet, the longer the look
        }
    }

    /** All the pets of a ten-pull together. */
    private void summary(DrawContext ctx) {
        int per = Math.min(5, pulls.size()), rows = (pulls.size() + per - 1) / per;
        int cell = Math.min(64, Math.min((width - 40) / per, (height - 90) / rows));
        int x0 = width / 2 - per * cell / 2, y0 = height / 2 - rows * cell / 2 - 6;
        float since = time - phaseStart;
        ctx.drawCenteredTextWithShadow(textRenderer, "You pulled:", width / 2, y0 - 16, 0xFFFFE08A);
        for (int i = 0; i < pulls.size(); i++) {
            float arrive = MathHelper.clamp((since - i * 0.06f) / 0.25f, 0, 1);
            if (arrive <= 0) {
                continue;
            }
            PetClient.Pulled p = pulls.get(i);
            int x = x0 + (i % per) * cell, y = y0 + (i / per) * cell, colour = RARITY_COLOUR[p.pet().rarity().ordinal()];
            ctx.fill(x + 2, y + 2, x + cell - 2, y + cell - 2, alpha(colour, 0.28f));
            ctx.fill(x + 2, y + cell - 4, x + cell - 2, y + cell - 2, colour);
            if (p.pet().rarity().ordinal() >= 2) {
                rays(ctx, x + cell / 2f, y + cell / 2f, cell * 0.55f, colour & 0xFFFFFF, 0.5f, time * 30, 10);
            }
            pet(ctx, p.pet(), x + cell / 2f, y + cell / 2f - 3, (cell - 14) * (arrive + 0.3f * MathHelper.sin(arrive * 3.14159f)), true);
            if (p.isNew()) {
                ctx.drawTextWithShadow(textRenderer, "NEW", x + 4, y + 4, 0xFFFF5C8A);
            }
        }
        ctx.drawCenteredTextWithShadow(textRenderer, "Click to carry on", width / 2, y0 + rows * cell + 8, 0xFFB8A8D8);
    }

    /** On to the next card; after the last of several, the summary; after that, back to the gacha. */
    private void next() {
        showing++;
        phaseStart = time;
        flashPlayed = false;
        if (showing > pulls.size() || (showing == pulls.size() && pulls.size() == 1)) {
            pulls = List.of();
            showing = -1;
        } else {
            sound("gacha.card", 1f + showing * 0.03f);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (revealing()) {
            if (showing >= 0 && time - phaseStart > 0.25f) {
                next();
            }
            return true;
        }
        for (Button b : tabs) {
            if (b.over(mx, my)) {
                sound("gacha.click", 1f);
                b.action.run();
                return true;
            }
        }
        for (Button b : collection ? collectionButtons : gachaButtons) {
            if (b.enabled && b.over(mx, my)) {
                sound("gacha.click", 1f);
                b.action.run();
                return true;
            }
        }
        if (collection) {
            int col = (int) Math.floor((mx - gridX()) / CELL), row = (int) Math.floor((my - gridY()) / CELL);
            if (mx >= gridX() && my >= gridY() && col < COLUMNS && row < ROWS) {
                int n = page * COLUMNS * ROWS + row * COLUMNS + col;
                if (n < Pets.all().size() && PetClient.owned.containsKey(Pets.all().get(n).id())) {
                    sound("gacha.click", 1.2f);
                    PetClient.ask(PetNet.CHOOSE, Pets.all().get(n).id());
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (revealing() && keyCode == 32 && showing >= 0) { // Space: straight to the end
            if (pulls.size() > 1 && showing < pulls.size()) {
                showing = pulls.size();
                phaseStart = time;
            } else {
                next();
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** For the picture-taking client: which side is showing. */
    public void showCollection(boolean yes) {
        collection = yes;
    }
}
