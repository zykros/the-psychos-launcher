package zavi.psychotokens.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import zavi.psychotokens.pets.Pets;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws a Psycho Pet. Each pet is one small picture, and all its life
 * comes from how that picture is bent and moved every frame: it breathes,
 * sways, squashes as it lands and stretches as it leaps, leans into a run
 * and lets its top lag behind and swing back, hops or waddles or rolls or
 * floats or ripples according to its kind, and turns round like a card
 * flipping over. Left alone it finds things to do: a pair of hops, a
 * wiggle, a look over its shoulder, a stretch, a sniff at the ground, a
 * twirl. It bounces when it is happy, trembles when it is worried and sags
 * when it sleeps, with a little picture over its head to say which.
 *
 * The picture is drawn on a fine grid of points so it can bend smoothly.
 */
public final class PetRenderer {
    private static final int ACROSS = 6, UP = 10;

    /** What is remembered about a pet between frames, to give its movement weight. */
    private static final class Motion {
        Vec3d last;
        double time = -1;
        float speed;         // how fast it is going over the ground, smoothed (blocks a second)
        float sideways;      // the part of that across the screen: positive is to the viewer's right
        float lag, lagSpeed; // the top of the picture trailing behind, on a spring
        float stride;        // how far along its hop, waddle or roll it is
        float facing = 1;    // -1 to 1: which way the picture is flipped, eased
        int state = -1;
        double stateSince;
    }

    private static final Map<Entity, Motion> motions = new WeakHashMap<>();

    private PetRenderer() {}

    private static Identifier texture(Pets.Pet pet) {
        return Identifier.of("psychotokens", "textures/item/pet/" + pet.id() + ".png");
    }

    /** Draws the pet an item display shows; false if it is not showing one (the game then draws it as usual). */
    public static boolean draw(Entity entity, ItemStack stack, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        Pets.Pet pet = Pets.of(stack);
        MinecraftClient client = MinecraftClient.getInstance();
        if (pet == null || client.world == null) {
            return false;
        }
        float delta = client.getRenderTickCounter().getTickDelta(false);
        double now = (client.world.getTime() + delta) / 20.0; // seconds
        Motion m = motions.computeIfAbsent(entity, e -> new Motion());
        feel(m, entity, delta, now, client);
        int state = Pets.stateOf(stack);
        if (state != m.state) {
            m.state = state;
            m.stateSince = now;
        }
        float t = (float) now + (entity.getId() % 17) * 0.37f; // so two pets side by side are not in step
        float since = (float) (now - m.stateSince);
        float small = 1f / Math.max(0.2f, pet.rarity().size);    // a tiny pet takes many quick steps to keep up
        float moving = MathHelper.clamp(m.speed / 1.6f, 0f, 1f); // 0 standing to 1 at a run
        float step = m.stride * small;
        String kind = pet.moves();

        // The pose, built up from its kind, what it is up to, and its mood.
        float lift = 0, stretch = 0, tilt = 0, lean = m.sideways * 0.12f, wave = 0, waveDeep = 0, turn = 0, spin = 0, nod = 0;
        stretch += MathHelper.sin(t * 2.6f) * 0.035f;       // breathing
        float sway = MathHelper.sin(t * 1.9f) * 0.03f;      // an idle sway at the top
        switch (kind) {
            case "hop" -> {
                float hop = Math.abs(MathHelper.sin(step * 2.2f));
                lift += hop * 0.42f * moving;
                stretch += (hop - 0.42f) * 0.36f * moving;  // long in the air, squat as it lands
            }
            case "waddle" -> {
                tilt += MathHelper.sin(step * 2.6f) * 13f * moving;
                lift += Math.abs(MathHelper.sin(step * 2.6f)) * 0.1f * moving;
                stretch += MathHelper.sin(step * 5.2f) * 0.05f * moving;
            }
            case "roll" -> {
                spin = step * 80f * Math.signum(m.facing);
                lift += Math.abs(MathHelper.sin(step * 2.4f)) * 0.12f * moving;
            }
            case "float" -> {
                lift += 0.1f + MathHelper.sin(t * 2.4f) * 0.12f;
                tilt += m.sideways * -9f + MathHelper.sin(t * 1.5f) * 4f;
                stretch += MathHelper.sin(t * 4.8f) * 0.03f;
            }
            case "wiggle" -> {
                wave = 0.05f + 0.07f * moving;
                waveDeep = 5.5f;
                lift += 0.05f + MathHelper.sin(t * 2.9f) * 0.05f;
            }
            default -> { // "flutter": the flat cat ripples like a sheet and turns to show how thin it is
                wave = 0.05f + 0.07f * moving;
                waveDeep = 3.2f;
                lift += 0.15f + MathHelper.sin(t * 1.9f) * 0.14f;
                turn = MathHelper.sin(t * 1.0f) * 42f + MathHelper.sin(t * 2.6f) * 10f;
                tilt += MathHelper.sin(t * 1.3f) * 7f;
            }
        }

        // Left to itself it does not just stand there: every few seconds, something. Which, and when,
        // comes from the pet itself, so each one keeps its own time.
        float turnAbout = 1; // the paper-thin flip as it turns to look the other way
        if (state == Pets.IDLE && moving < 0.15f) {
            float beat = (t + (entity.getId() % 7) * 0.9f) / 2.6f;
            int which = Math.floorMod((int) Math.floor(beat) * 31 + entity.getId() * 7, 8);
            float into = beat - (float) Math.floor(beat);       // 0 to 1 through this beat
            float act = MathHelper.clamp(into / 0.55f, 0f, 1f);  // the first half of the beat is the antic, then a rest
            float arc = MathHelper.sin(act * 3.14159f);         // up and back down
            switch (which) {
                case 0 -> {                                     // two quick little hops
                    float hops = Math.abs(MathHelper.sin(act * 6.28318f));
                    lift += hops * 0.3f * (act < 1 ? 1 : 0);
                    stretch += (hops - 0.4f) * 0.2f * (act < 1 ? 1 : 0);
                }
                case 1 -> tilt += MathHelper.sin(act * 12.566f) * 12f * arc;   // a happy wiggle
                case 2 -> turnAbout = MathHelper.cos(act * 3.14159f * 2);      // a look over its shoulder and back
                case 3 -> {                                     // a big stretch upwards, then a settle
                    stretch += arc * 0.22f;
                    lift += arc * 0.04f;
                }
                case 4 -> nod = arc * 0.16f;                    // leaning forward for a sniff at the ground
                case 5 -> {                                     // one full twirl
                    turnAbout = MathHelper.cos(act * 6.28318f);
                    lift += arc * 0.18f;
                }
                default -> {}                                   // or it just stands and breathes
            }
        }

        String emote = null;
        float shake = 0;
        switch (state) {
            case Pets.HAPPY -> {
                float bounce = Math.abs(MathHelper.sin(since * 10f));
                lift += bounce * 0.38f;
                stretch += (bounce - 0.4f) * 0.3f;
                tilt += MathHelper.sin(since * 10f) * 10f;
                emote = "heart";
            }
            case Pets.ALERT -> {
                stretch += 0.2f;
                shake = MathHelper.sin(since * 50f) * 0.04f;
                lift += Math.abs(MathHelper.sin(since * 7f)) * 0.12f;
                emote = "alert";
            }
            case Pets.ASLEEP -> {
                stretch = -0.2f + MathHelper.sin(t * 1.2f) * 0.05f; // slumped, breathing slowly
                sway = 0;
                lift *= 0.3f;
                tilt = 0;
                turn *= 0.2f;
                emote = "sleep";
            }
            default -> {}
        }
        float pop = MathHelper.clamp(since * 5f, 0f, 1f); // a springy overshoot whenever it changes what it is doing
        stretch += (1 - pop) * 0.25f * MathHelper.sin(pop * 9.42f);

        matrices.push();
        if (turn != 0) {
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(turn));
        }
        matrices.translate(shake, lift, 0);
        // Bending happens about the feet, half a block below the middle of the picture.
        matrices.translate(0, -0.5f, 0);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(tilt));
        matrices.translate(0, 0.5f, 0);
        if (spin != 0) {
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(spin));
        }
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer buffer = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(texture(pet)));
        float tall = 1 + stretch;
        // It turns like a card flipping over: its width shrinks to nothing and opens out again, facing the other way.
        float face = m.facing * turnAbout;
        float wide = (1 - stretch * 0.6f) * Math.max(0.06f, Math.abs(face));
        boolean flipped = face > 0; // the pictures are drawn facing left
        for (int row = 0; row < UP; row++) {
            float v0 = row / (float) UP, v1 = (row + 1) / (float) UP;
            for (int col = 0; col < ACROSS; col++) {
                float u0 = col / (float) ACROSS, u1 = (col + 1) / (float) ACROSS;
                corner(entry, buffer, u0, v0, wide, tall, lean, m.lag, sway, nod, wave, waveDeep, t, flipped, light);
                corner(entry, buffer, u1, v0, wide, tall, lean, m.lag, sway, nod, wave, waveDeep, t, flipped, light);
                corner(entry, buffer, u1, v1, wide, tall, lean, m.lag, sway, nod, wave, waveDeep, t, flipped, light);
                corner(entry, buffer, u0, v1, wide, tall, lean, m.lag, sway, nod, wave, waveDeep, t, flipped, light);
            }
        }
        matrices.pop();

        if (emote != null) { // the little picture over its head, popping in and bobbing
            float grow = MathHelper.clamp(since * 7f, 0f, 1f);
            float size = 0.55f * (grow + 0.3f * MathHelper.sin(grow * 3.14f));
            matrices.push();
            matrices.translate(0.3f, 0.6f + lift + MathHelper.sin(t * 4f) * 0.05f, 0.02f);
            MatrixStack.Entry e = matrices.peek();
            VertexConsumer b = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(Identifier.of("psychotokens", "textures/gui/emote_" + emote + ".png")));
            point(e, b, -size / 2, 0, 0, 0, 1, light);
            point(e, b, size / 2, 0, 0, 1, 1, light);
            point(e, b, size / 2, size, 0, 1, 0, light);
            point(e, b, -size / 2, size, 0, 0, 0, light);
            matrices.pop();
        }
        return true;
    }

    /** One point of the bending grid: where on the picture (u across, v up from the feet), and where that lands. */
    private static void corner(MatrixStack.Entry entry, VertexConsumer buffer, float u, float v, float wide, float tall, float lean, float lag, float sway,
                               float nod, float wave, float waveDeep, float t, boolean flipped, int light) {
        float x = (u - 0.5f) * wide;
        float y = -0.5f + v * tall;
        x += lean * v;                 // leaning into its run
        x += lag * v * v;              // the top trailing behind and swinging back
        x += sway * v;
        x += (flipped ? nod : -nod) * v * v; // its head dipping forward
        y -= Math.abs(nod) * v * v * 0.5f;
        float z = 0;
        if (wave != 0) {               // a ripple running through it
            x += MathHelper.sin(t * 5.2f + v * waveDeep) * wave * (0.35f + v);
            z = MathHelper.sin(t * 4.1f + u * 4.5f + v * 2f) * wave * 0.8f;
        }
        point(entry, buffer, x, y, z, flipped ? 1 - u : u, 1 - v, light);
    }

    private static void point(MatrixStack.Entry entry, VertexConsumer buffer, float x, float y, float z, float u, float v, int light) {
        buffer.vertex(entry, x, y, z).color(0xFFFFFFFF).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, 0f, 1f, 0f);
    }

    /** Works out how the pet is moving from where it was last frame, and eases everything that follows from it. */
    private static void feel(Motion m, Entity entity, float delta, double now, MinecraftClient client) {
        Vec3d at = entity.getLerpedPos(delta);
        double dt = m.time < 0 ? 0 : now - m.time;
        if (m.last == null || dt <= 0 || dt > 0.5) { // first sight, or the game was paused: start afresh
            m.last = at;
            m.time = now;
            return;
        }
        if (dt < 0.004) {
            return; // the same frame drawn twice (shadows, reflections): nothing has moved
        }
        float vx = (float) ((at.x - m.last.x) / dt), vz = (float) ((at.z - m.last.z) / dt);
        float speed = MathHelper.sqrt(vx * vx + vz * vz);
        // Across the screen: the camera's "right" is a quarter turn from where it looks.
        float yaw = client.gameRenderer.getCamera().getYaw() * 0.017453292f;
        float sideways = -(vx * MathHelper.cos(yaw) + vz * MathHelper.sin(yaw));
        float ease = (float) Math.min(1, dt * 9);
        m.speed += (speed - m.speed) * ease;
        m.sideways += (sideways - m.sideways) * ease;
        m.stride += (float) (m.speed * dt);
        if (Math.abs(m.sideways) > 0.2f) {
            m.facing += (Math.signum(m.sideways) - m.facing) * (float) Math.min(1, dt * 9);
        }
        // The spring that makes the top of the picture trail behind and wobble back.
        float pull = -m.sideways * 0.11f;
        m.lagSpeed += ((pull - m.lag) * 90f - m.lagSpeed * 6f) * (float) dt;
        m.lag = MathHelper.clamp(m.lag + m.lagSpeed * (float) dt, -0.45f, 0.45f);
        m.last = at;
        m.time = now;
    }
}
