package zavi.psychotokens.client;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BeaconBlockEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import zavi.psychotokens.Tokens;

/**
 * The beam over a Psycho Token on the ground, as a rare drop has in an
 * arcade game: a thin, solid rainbow line inside a soft rainbow glow, its
 * colours climbing, narrowing towards the top. It starts just above
 * the token so the token itself stays in plain view.
 */
public final class BeamRenderer {
    private static final float HEIGHT = 24f;      // blocks
    private static final float ABOVE_ITEM = 0.7f; // where the beam starts, above the token's feet
    private static final double SEEN_FROM = 96;   // blocks
    private static final int STEPS = 48;          // slices, each blending into the next colour

    private BeamRenderer() {}

    public static void render(WorldRenderContext context) {
        MatrixStack matrices = context.matrixStack();
        VertexConsumerProvider consumers = context.consumers();
        if (matrices == null || consumers == null || context.world() == null) {
            return;
        }
        Vec3d camera = context.camera().getPos();
        float tickDelta = context.tickCounter().getTickDelta(false);
        float time = (context.world().getTime() % 24000L) + tickDelta;
        for (Entity entity : context.world().getEntities()) {
            if (!(entity instanceof ItemEntity item) || !Tokens.isToken(item.getStack())) {
                continue;
            }
            double x = MathHelper.lerp(tickDelta, item.lastRenderX, item.getX());
            double y = MathHelper.lerp(tickDelta, item.lastRenderY, item.getY());
            double z = MathHelper.lerp(tickDelta, item.lastRenderZ, item.getZ());
            if (camera.squaredDistanceTo(x, y, z) > SEEN_FROM * SEEN_FROM) {
                continue;
            }
            matrices.push();
            matrices.translate(x - camera.x, y - camera.y + ABOVE_ITEM, z - camera.z);
            // The bright line in the middle is solid, as a beacon's beam is. That matters under
            // shader packs: they throw away see-through things that have only sky behind them,
            // which made a beam of nothing but glow vanish. It narrows to a point at the top.
            VertexConsumer solid = consumers.getBuffer(RenderLayer.getBeaconBeam(BeaconBlockEntityRenderer.BEAM_TEXTURE, false));
            column(matrices, solid, time, 0.04f, 1f, 1.0f, 3.0f, true);
            // Around it, a close glow and a wide, faint haze, fading out with height.
            VertexConsumer glow = consumers.getBuffer(RenderLayer.getBeaconBeam(BeaconBlockEntityRenderer.BEAM_TEXTURE, true));
            column(matrices, glow, time, 0.15f, 0.13f, 1.00f, -1.1f, false);
            column(matrices, glow, time, 0.075f, 0.34f, 0.95f, 1.7f, false);
            matrices.pop();
        }
    }

    /**
     * One square column: how wide, how solid, how strong its colours, and
     * how fast it turns. Each of its four edges is a quarter of the rainbow
     * on from the last, so there are several colours side by side from
     * wherever it is seen, as well as up its length.
     */
    private static void column(MatrixStack matrices, VertexConsumer buffer, float time, float radius, float alpha, float saturation, float turn, boolean solid) {
        matrices.push();
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(time * turn));
        MatrixStack.Entry entry = matrices.peek();
        float[] xs = {-1, 1, 1, -1}, zs = {-1, -1, 1, 1};
        float step = HEIGHT / STEPS;
        for (int i = 0; i < STEPS; i++) {
            float y0 = i * step, y1 = y0 + step;
            // A solid column cannot fade, so it thins instead.
            float r0 = solid ? radius * taper(y0) : radius, r1 = solid ? radius * taper(y1) : radius;
            for (int edge = 0; edge < 4; edge++) {
                int next = (edge + 1) % 4;
                float h1 = edge * 0.25f, h2 = edge * 0.25f + 0.25f;
                int a0 = colour(y0, time, alpha, saturation, h1, solid), a1 = colour(y1, time, alpha, saturation, h1, solid);
                int b0 = colour(y0, time, alpha, saturation, h2, solid), b1 = colour(y1, time, alpha, saturation, h2, solid);
                // Drawn from both sides so it shows whichever way it is turned.
                vertex(entry, buffer, xs[edge] * r0, y0, zs[edge] * r0, 0, y0, a0);
                vertex(entry, buffer, xs[edge] * r1, y1, zs[edge] * r1, 0, y1, a1);
                vertex(entry, buffer, xs[next] * r1, y1, zs[next] * r1, 1, y1, b1);
                vertex(entry, buffer, xs[next] * r0, y0, zs[next] * r0, 1, y0, b0);

                vertex(entry, buffer, xs[next] * r0, y0, zs[next] * r0, 1, y0, b0);
                vertex(entry, buffer, xs[next] * r1, y1, zs[next] * r1, 1, y1, b1);
                vertex(entry, buffer, xs[edge] * r1, y1, zs[edge] * r1, 0, y1, a1);
                vertex(entry, buffer, xs[edge] * r0, y0, zs[edge] * r0, 0, y0, a0);
            }
        }
        matrices.pop();
    }

    /** How wide the solid line is at a height: full at the foot, a third of that at the top (thinner cannot be seen from afar). */
    private static float taper(float y) {
        return 0.33f + 0.67f * Math.max(0f, 1f - y / HEIGHT);
    }

    /** The colour at a height: the rainbow climbs with time, fades in at the foot and out towards the top. */
    private static int colour(float y, float time, float alpha, float saturation, float around, boolean solid) {
        float hue = around + y * 0.11f - time * 0.015f;
        int rgb = MathHelper.hsvToRgb(hue - MathHelper.floor(hue), saturation, 1f);
        if (solid) {
            // A little below full brightness: shader packs wash a full-bright beam out to white.
            rgb = MathHelper.hsvToRgb(hue - MathHelper.floor(hue), saturation, 0.88f);
            return 0xFF000000 | (rgb & 0xFFFFFF);
        }
        float fade = MathHelper.clamp(y / 0.5f, 0f, 1f) * (float) Math.pow(1f - y / HEIGHT, 1.3);
        return (Math.round(255 * alpha * fade) << 24) | (rgb & 0xFFFFFF);
    }

    private static void vertex(MatrixStack.Entry entry, VertexConsumer buffer, float x, float y, float z, float u, float v, int colour) {
        buffer.vertex(entry, x, y, z).color(colour).texture(u, v).overlay(OverlayTexture.DEFAULT_UV)
                .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(entry, 0f, 1f, 0f);
    }
}
