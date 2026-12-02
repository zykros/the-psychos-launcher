package zavi.psychonether.client;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.util.math.MathHelper;
import zavi.psychonether.DragonEntity;

/** The Abyss Dragon's body: a long trunk, a neck and horned head, two great wings, a tail in two lengths and four legs. */
public class DragonModel extends SinglePartEntityModel<DragonEntity> {
    private final ModelPart root, neck, head, jaw, leftWing, rightWing, tail, tailEnd;

    public DragonModel(ModelPart root) {
        this.root = root;
        ModelPart body = root.getChild("body");
        neck = body.getChild("neck");
        head = neck.getChild("head");
        jaw = head.getChild("jaw");
        leftWing = body.getChild("left_wing");
        rightWing = body.getChild("right_wing");
        tail = body.getChild("tail");
        tailEnd = tail.getChild("tail_end");
    }

    public static TexturedModelData data() {
        ModelData data = new ModelData();
        ModelPartData body = data.getRoot().addChild("body", ModelPartBuilder.create().uv(0, 0).cuboid(-6f, -5f, -12f, 12f, 10f, 24f), ModelTransform.pivot(0f, 10f, 0f));
        ModelPartData neck = body.addChild("neck", ModelPartBuilder.create().uv(0, 40).cuboid(-3f, -3f, -10f, 6f, 6f, 10f), ModelTransform.of(0f, -2f, -12f, -0.5f, 0f, 0f));
        ModelPartData head = neck.addChild("head", ModelPartBuilder.create().uv(40, 40).cuboid(-4f, -4f, -10f, 8f, 5f, 10f)
                .uv(100, 0).cuboid(-4f, -9f, -2f, 2f, 6f, 2f).uv(100, 0).cuboid(2f, -9f, -2f, 2f, 6f, 2f), ModelTransform.of(0f, 0f, -10f, 0.5f, 0f, 0f));
        head.addChild("jaw", ModelPartBuilder.create().uv(80, 40).cuboid(-3.5f, 0f, -9f, 7f, 2f, 9f), ModelTransform.pivot(0f, 1f, -1f));
        ModelPartData tail = body.addChild("tail", ModelPartBuilder.create().uv(0, 60).cuboid(-3f, -3f, 0f, 6f, 6f, 14f), ModelTransform.pivot(0f, -1f, 12f));
        tail.addChild("tail_end", ModelPartBuilder.create().uv(44, 60).cuboid(-2f, -2f, 0f, 4f, 4f, 14f), ModelTransform.pivot(0f, 0f, 14f));
        body.addChild("left_wing", ModelPartBuilder.create().uv(0, 90).cuboid(0f, -0.5f, -8f, 30f, 1f, 18f), ModelTransform.pivot(6f, -4f, -2f));
        body.addChild("right_wing", ModelPartBuilder.create().uv(0, 90).mirrored().cuboid(-30f, -0.5f, -8f, 30f, 1f, 18f), ModelTransform.pivot(-6f, -4f, -2f));
        for (int i = 0; i < 4; i++) {
            body.addChild("leg" + i, ModelPartBuilder.create().uv(80, 0).cuboid(-2f, 0f, -2f, 4f, 9f, 4f), ModelTransform.of(i % 2 == 0 ? 5f : -5f, 4f, i < 2 ? -8f : 8f, 0.5f, 0f, 0f));
        }
        return TexturedModelData.of(data, 128, 128);
    }

    @Override
    public ModelPart getPart() {
        return root;
    }

    @Override
    public void setAngles(DragonEntity dragon, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        boolean breathing = dragon.isAttacking();
        float beat = MathHelper.sin(age * 0.25f);
        leftWing.roll = -0.15f - beat * 0.55f;
        rightWing.roll = 0.15f + beat * 0.55f;
        neck.yaw = headYaw * 0.008f;
        head.yaw = headYaw * 0.008f;
        head.pitch = 0.5f + headPitch * 0.01f;
        jaw.pitch = breathing ? 0.6f : 0.08f + Math.max(0f, MathHelper.sin(age * 0.05f)) * 0.1f;
        tail.yaw = MathHelper.sin(age * 0.1f) * 0.25f;
        tailEnd.yaw = MathHelper.sin(age * 0.1f - 0.8f) * 0.35f;
    }
}
