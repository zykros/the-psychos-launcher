package zavi.psychonether.client;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.util.math.MathHelper;
import zavi.psychonether.DemonEntity;

/**
 * The body every demon shares: a person's shape, with extra parts that
 * are shown or hidden by rank. The lesser ranks are masked jesters (a
 * ruff, tufts of hair); the great demons look human (wild hair, a cape),
 * and the demon lord (the Primordial) hides its eyes under long hair.
 */
public class DemonModel extends BipedEntityModel<DemonEntity> {
    private final ModelPart leftWing, rightWing, tail, ruff, cape, leftHorn, rightHorn, spikes;

    public DemonModel(ModelPart root) {
        super(root);
        leftWing = body.getChild("left_wing");
        rightWing = body.getChild("right_wing");
        tail = body.getChild("tail");
        ruff = body.getChild("ruff");
        cape = body.getChild("cape");
        leftHorn = head.getChild("left_horn");
        rightHorn = head.getChild("right_horn");
        spikes = head.getChild("spikes");
    }

    public static TexturedModelData data() {
        ModelData data = BipedEntityModel.getModelData(Dilation.NONE, 0f);
        ModelPartData root = data.getRoot();
        ModelPartData head = root.getChild("head");
        head.addChild("left_horn", ModelPartBuilder.create().uv(0, 32).cuboid(-1f, -5f, -1f, 2f, 5f, 2f),
                ModelTransform.of(3f, -7f, -1f, -0.35f, 0f, 0.45f));
        head.addChild("right_horn", ModelPartBuilder.create().uv(0, 32).mirrored().cuboid(-1f, -5f, -1f, 2f, 5f, 2f),
                ModelTransform.of(-3f, -7f, -1f, -0.35f, 0f, -0.45f));
        // Hair standing up from the head: three tufts, leaning back.
        head.addChild("spikes", ModelPartBuilder.create()
                        .uv(8, 32).cuboid(-4f, -11f, -1f, 3f, 4f, 3f)
                        .uv(8, 32).cuboid(-1f, -12f, 0f, 3f, 5f, 3f)
                        .uv(8, 32).cuboid(2f, -11f, -1f, 3f, 4f, 3f)
                        .uv(20, 32).cuboid(-3f, -10f, 3f, 6f, 5f, 2f),
                ModelTransform.of(0f, 0f, 0f, -0.2f, 0f, 0f));
        ModelPartData body = root.getChild("body");
        body.addChild("ruff", ModelPartBuilder.create().uv(0, 64).cuboid(-6f, -1f, -6f, 12f, 2f, 12f), ModelTransform.pivot(0f, 0f, 0f));
        body.addChild("cape", ModelPartBuilder.create().uv(0, 88).cuboid(-6.5f, 0f, 0f, 13f, 21f, 1f), ModelTransform.of(0f, 0f, 2.2f, 0.12f, 0f, 0f));
        body.addChild("left_wing", ModelPartBuilder.create().uv(0, 40).cuboid(0f, -12f, 0f, 14f, 16f, 1f),
                ModelTransform.of(1f, 4f, 2f, 0.15f, -0.9f, 0f));
        body.addChild("right_wing", ModelPartBuilder.create().uv(0, 40).mirrored().cuboid(-14f, -12f, 0f, 14f, 16f, 1f),
                ModelTransform.of(-1f, 4f, 2f, 0.15f, 0.9f, 0f));
        body.addChild("tail", ModelPartBuilder.create().uv(32, 32).cuboid(-1f, 0f, 0f, 2f, 2f, 10f),
                ModelTransform.of(0f, 10f, 2f, -0.7f, 0f, 0f));
        return TexturedModelData.of(data, 128, 128);
    }

    /** The wash of colour a follower of one of the seven is drawn in (white for none). */
    private int tint = -1;

    @Override
    public void render(net.minecraft.client.util.math.MatrixStack matrices, net.minecraft.client.render.VertexConsumer vertices, int light, int overlay, int color) {
        super.render(matrices, vertices, light, overlay, net.minecraft.util.math.ColorHelper.Argb.mixColor(color, tint));
    }

    @Override
    public void setAngles(DemonEntity demon, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        super.setAngles(demon, limbAngle, limbDistance, age, headYaw, headPitch);
        tint = demon.sworn() ? 0xFF000000 | DemonEntity.TINTS[demon.faction() - 1] : -1;
        zavi.psychonether.Rank rank = demon.rank;
        boolean noble = rank.kind != zavi.psychonether.Rank.Kind.MOB;
        ruff.visible = !noble;   // the great demons' collars are painted on
        cape.visible = noble;
        spikes.visible = false;   // hair is painted on now; kept in the model for whoever wants tufts again
        leftHorn.visible = rightHorn.visible = rank == zavi.psychonether.Rank.IMP || rank == zavi.psychonether.Rank.GREATER
                || rank == zavi.psychonether.Rank.ARCH;
        leftWing.visible = rightWing.visible = false;
        tail.visible = false;
        cape.pitch = 0.12f + limbDistance * 0.6f + net.minecraft.util.math.MathHelper.sin(age * 0.07f) * 0.04f;
        float beat = MathHelper.sin(age * (demon.isCasting() ? 0.5f : 0.12f)) * (demon.isCasting() ? 0.35f : 0.12f);
        leftWing.yaw = -0.9f + beat;
        rightWing.yaw = 0.9f - beat;
        tail.yaw = MathHelper.sin(age * 0.1f) * 0.3f;
        if (demon.isCasting()) {
            rightArm.pitch = -2.7f + MathHelper.sin(age * 0.4f) * 0.1f;
            leftArm.pitch = -2.7f - MathHelper.sin(age * 0.4f) * 0.1f;
            rightArm.roll = -0.25f;
            leftArm.roll = 0.25f;
        }
    }
}
