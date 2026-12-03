package zavi.psychonether.client;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.util.math.MathHelper;
import zavi.psychonether.HellfangEntity;
import zavi.psychonether.HellfangEntity.Act;

/** The Hellfang: a wolf's body with a great white mane, one horn, bound forelegs and a brush of a tail. */
public class HellfangModel extends SinglePartEntityModel<HellfangEntity> {
    private final ModelPart root, body, head, jaw, tail;
    private final ModelPart[] legs = new ModelPart[4];

    public HellfangModel(ModelPart root) {
        this.root = root;
        body = root.getChild("body");
        head = body.getChild("head");
        jaw = head.getChild("jaw");
        tail = body.getChild("tail");
        for (int i = 0; i < 4; i++) {
            legs[i] = root.getChild("leg" + i);
        }
    }

    public static TexturedModelData data() {
        ModelData data = new ModelData();
        ModelPartData body = data.getRoot().addChild("body", ModelPartBuilder.create().uv(0, 0).cuboid(-4f, -4f, -8f, 8f, 8f, 16f)
                .uv(48, 0).cuboid(-6f, -6.5f, -10f, 12f, 12f, 9f), ModelTransform.pivot(0f, 12f, 0f));
        ModelPartData head = body.addChild("head", ModelPartBuilder.create().uv(0, 24).cuboid(-3.5f, -4f, -6f, 7f, 7f, 6f)
                .uv(26, 24).cuboid(-2f, -1f, -10f, 4f, 3f, 4f)
                .uv(44, 24).cuboid(-3.5f, -7f, -3f, 2f, 3f, 1f).uv(44, 24).cuboid(1.5f, -7f, -3f, 2f, 3f, 1f), ModelTransform.pivot(0f, -1.5f, -9.5f));
        head.addChild("horn", ModelPartBuilder.create().uv(52, 24).cuboid(-0.5f, -5f, -0.5f, 1f, 5f, 1f), ModelTransform.of(0f, -3.5f, -4.5f, 0.35f, 0f, 0f));
        head.addChild("jaw", ModelPartBuilder.create().uv(50, 40).cuboid(-2f, 0f, -4f, 4f, 1f, 4f), ModelTransform.pivot(0f, 2f, -6f));
        body.addChild("tail", ModelPartBuilder.create().uv(0, 40).cuboid(-2.5f, -2.5f, 0f, 5f, 5f, 9f).uv(30, 40).cuboid(-2f, -2f, 9f, 4f, 4f, 4f), ModelTransform.of(0f, -2.5f, 7.5f, 0.9f, 0f, 0f));
        for (int i = 0; i < 4; i++) {
            data.getRoot().addChild("leg" + i, ModelPartBuilder.create().uv(60, 24).cuboid(-1.5f, 0f, -1.5f, 3f, 4f, 3f).uv(72, 24).cuboid(-1.5f, 4f, -1.5f, 3f, 4f, 3f),
                    ModelTransform.pivot(i % 2 == 0 ? 2.6f : -2.6f, 16f, i < 2 ? -5.5f : 6f));
        }
        return TexturedModelData.of(data, 128, 64);
    }

    @Override
    public ModelPart getPart() {
        return root;
    }

    @Override
    public void setAngles(HellfangEntity wolf, float limbAngle, float limbDistance, float age, float headYaw, float headPitch) {
        Act act = wolf.shownAct();
        body.pitch = 0f;
        body.pivotY = 12f;
        head.pitch = headPitch * 0.017453292f;
        head.yaw = headYaw * 0.017453292f * 0.6f;
        jaw.pitch = 0.05f;
        tail.pitch = 0.9f;
        tail.yaw = MathHelper.sin(age * 0.15f) * 0.2f;
        for (int i = 0; i < 4; i++) {
            legs[i].pitch = MathHelper.cos(limbAngle * 0.6662f + (i == 0 || i == 3 ? 0f : (float) Math.PI)) * 1.2f * limbDistance;
            legs[i].pivotY = 16f;
        }
        switch (act) {
            case CROUCH -> {   // forelegs down, haunches up, snarling
                body.pitch = 0.3f;
                body.pivotY = 13.5f;
                head.pitch = -0.2f;
                jaw.pitch = 0.5f;
                tail.pitch = 0.3f;
                legs[0].pitch = legs[1].pitch = -0.9f;
            }
            case LEAP -> {
                body.pitch = -0.3f;
                jaw.pitch = 0.7f;
                tail.pitch = 0.1f;
                legs[0].pitch = legs[1].pitch = -1.2f;
                legs[2].pitch = legs[3].pitch = 1.2f;
            }
            case HOWL -> {
                body.pitch = -0.2f;
                head.pitch = -1.1f;
                jaw.pitch = 0.5f + MathHelper.sin(age * 0.6f) * 0.08f;
                tail.pitch = 1.3f;
            }
            case HORN -> {   // head lowered, horn forward
                head.pitch = 0.6f;
                body.pitch = 0.12f;
                tail.pitch = 1.2f;
            }
            case STEP -> {
                body.pivotY = 14f;
                head.pitch = 0.3f;
            }
            default -> { }
        }
    }
}
