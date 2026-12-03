package zavi.psychonether.client;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.util.math.MathHelper;
import zavi.psychonether.ReaverEntity;
import zavi.psychonether.ReaverEntity.Act;

/** The Sky Reaver: a shark's long body and jaws, a back fin, a fluked tail in two lengths, and a bat's wings that bend in the middle. */
public class ReaverModel extends SinglePartEntityModel<ReaverEntity> {
    private final ModelPart root, body, head, jaw, tail, tailEnd, leftWing, leftOuter, rightWing, rightOuter;
    private float tickDelta;

    public ReaverModel(ModelPart root) {
        this.root = root;
        body = root.getChild("body");
        head = body.getChild("head");
        jaw = head.getChild("jaw");
        tail = body.getChild("tail");
        tailEnd = tail.getChild("tail_end");
        leftWing = body.getChild("left_wing");
        leftOuter = leftWing.getChild("outer");
        rightWing = body.getChild("right_wing");
        rightOuter = rightWing.getChild("outer");
    }

    public static TexturedModelData data() {
        ModelData data = new ModelData();
        ModelPartData body = data.getRoot().addChild("body", ModelPartBuilder.create().uv(0, 0).cuboid(-5f, -4f, -12f, 10f, 8f, 22f)
                .uv(0, 64).cuboid(-0.5f, -9f, -3f, 1f, 5f, 8f), ModelTransform.pivot(0f, 14f, 0f));
        ModelPartData head = body.addChild("head", ModelPartBuilder.create().uv(0, 30).cuboid(-5.5f, -4.5f, -9f, 11f, 7f, 9f), ModelTransform.pivot(0f, 0f, -12f));
        head.addChild("jaw", ModelPartBuilder.create().uv(40, 30).cuboid(-5f, 0f, -8f, 10f, 2f, 8f), ModelTransform.pivot(0f, 2.5f, -0.5f));
        ModelPartData tail = body.addChild("tail", ModelPartBuilder.create().uv(0, 48).cuboid(-3f, -3f, 0f, 6f, 6f, 10f), ModelTransform.pivot(0f, 0f, 10f));
        tail.addChild("tail_end", ModelPartBuilder.create().uv(32, 48).cuboid(-2f, -2f, 0f, 4f, 4f, 10f).uv(60, 48).cuboid(-6f, -0.5f, 7f, 12f, 1f, 6f), ModelTransform.pivot(0f, 0f, 10f));
        body.addChild("left_wing", ModelPartBuilder.create().uv(0, 80).cuboid(0f, -0.5f, -5f, 20f, 1f, 14f), ModelTransform.pivot(5f, -2f, -4f))
                .addChild("outer", ModelPartBuilder.create().uv(0, 96).cuboid(0f, -0.5f, -5f, 16f, 1f, 12f), ModelTransform.pivot(20f, 0f, 0f));
        body.addChild("right_wing", ModelPartBuilder.create().mirrored().uv(0, 80).cuboid(-20f, -0.5f, -5f, 20f, 1f, 14f), ModelTransform.pivot(-5f, -2f, -4f))
                .addChild("outer", ModelPartBuilder.create().mirrored().uv(0, 96).cuboid(-16f, -0.5f, -5f, 16f, 1f, 12f), ModelTransform.pivot(-20f, 0f, 0f));
        return TexturedModelData.of(data, 128, 128);
    }

    @Override
    public ModelPart getPart() {
        return root;
    }

    @Override
    public void animateModel(ReaverEntity reaver, float limbAngle, float limbDistance, float tickDelta) {
        this.tickDelta = tickDelta;
    }

    @Override
    public void setAngles(ReaverEntity reaver, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        Act act = reaver.shown;
        float t = reaver.shownFor + tickDelta;
        float beat = MathHelper.sin(age * 0.2f), late = MathHelper.sin(age * 0.2f - 0.9f);
        float wing = beat * 0.5f, outer = late * 0.55f, sweep = 0f, mouth = 0.08f + Math.max(0f, MathHelper.sin(age * 0.05f)) * 0.12f;
        body.pitch = 0f;
        body.roll = 0f;
        switch (act) {
            case VOLLEY -> {
                body.pitch = -0.3f;
                mouth = 0.5f + (t % 8 < 3 ? 0.4f : 0f);
                wing = MathHelper.sin(age * 0.4f) * 0.55f;
                outer = MathHelper.sin(age * 0.4f - 0.9f) * 0.55f;
            }
            case SWOOP -> {
                if (t < 16) {   // drawing back, wings up
                    body.pitch = -0.5f;
                    wing = 0.8f;
                    outer = 0.3f;
                    mouth = 0.9f;
                } else {        // and through, rolling once over
                    body.pitch = 0.25f;
                    body.roll = MathHelper.clamp((t - 16) / 14f, 0f, 1f) * (float) Math.PI * 2;
                    wing = 0.25f;
                    outer = -0.1f;
                    sweep = 0.8f;
                    mouth = 0.8f;
                }
            }
            case SCREECH -> {
                body.pitch = -0.45f;
                wing = 0.7f + MathHelper.sin(age * 1.2f) * 0.06f;
                outer = 0.2f;
                mouth = 1.0f;
            }
            default -> { }
        }
        leftWing.roll = -wing;
        rightWing.roll = wing;
        leftOuter.roll = -outer;
        rightOuter.roll = outer;
        leftWing.yaw = -sweep;
        rightWing.yaw = sweep;
        jaw.pitch = mouth;
        tail.yaw = MathHelper.sin(age * 0.18f) * 0.3f;
        tailEnd.yaw = MathHelper.sin(age * 0.18f - 0.9f) * 0.4f;
    }
}
