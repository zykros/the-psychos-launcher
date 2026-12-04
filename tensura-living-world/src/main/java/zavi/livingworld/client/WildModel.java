package zavi.livingworld.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import zavi.livingworld.LivingWorld;
import zavi.livingworld.WildEntity;

import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How a wild creature is drawn: a model read from the file that
 * tools/wild.py writes for its kind (assets/living_world/wild/&lt;id&gt;.json),
 * so that the boxes and the picture painted for them come from one
 * description. Each part may move in a few simple ways: with the
 * creature's stride, with time, with where it looks, while it readies a
 * skill, as it rushes, as it bites.
 */
public class WildModel extends EntityModel<WildEntity> {
    private static final int PITCH = 0, YAW = 1, ROLL = 2, X = 3, Y = 4, Z = 5;
    private static final int LIMB = 0, AGE = 1, LOOK_YAW = 2, LOOK_PITCH = 3, CAST = 4, RUSH = 5, SWING = 6;

    private record Anim(int ch, int src, float amp, float phase, float speed) {}

    private record Piece(ModelPart part, Anim[] anims) {}

    private final ModelPart root;
    private final List<Piece> pieces = new ArrayList<>();
    public final float scale, shadow;
    public final boolean glow;
    /** How far into readying a skill it is drawn (eased, so that a jaw opens rather than snaps). */
    private float cast, rush;

    private WildModel(ModelPart root, float scale, float shadow, boolean glow) {
        this.root = root;
        this.scale = scale;
        this.shadow = shadow;
        this.glow = glow;
    }

    private static float f(JsonArray a, int i) {
        return a.get(i).getAsFloat();
    }

    public static WildModel load(ResourceManager resources, String id) {
        JsonObject json;
        try (Reader r = resources.openAsReader(LivingWorld.id("wild/" + id + ".json"))) {
            json = JsonParser.parseReader(r).getAsJsonObject();
        } catch (Exception e) {
            LivingWorld.LOG.warn("No model for the wild creature {}: {}", id, e.toString());
            return new WildModel(new ModelPart(List.of(), Map.of()), 1, 0.4f, false);
        }
        ModelData data = new ModelData();
        Map<String, ModelPartData> made = new HashMap<>();
        Map<String, String> parents = new HashMap<>();
        List<String> names = new ArrayList<>();
        Map<String, Anim[]> anims = new HashMap<>();
        for (JsonElement pe : json.getAsJsonArray("parts")) {
            JsonObject p = pe.getAsJsonObject();
            String name = p.get("name").getAsString();
            ModelPartBuilder builder = ModelPartBuilder.create();
            for (JsonElement be : p.getAsJsonArray("boxes")) {
                JsonObject b = be.getAsJsonObject();
                JsonArray uv = b.getAsJsonArray("uv"), at = b.getAsJsonArray("at"), size = b.getAsJsonArray("size");
                builder.uv(uv.get(0).getAsInt(), uv.get(1).getAsInt()).mirrored(b.has("mirror"));
                if (b.has("faces")) {
                    Set<Direction> faces = EnumSet.noneOf(Direction.class);
                    for (JsonElement fe : b.getAsJsonArray("faces")) {
                        faces.add(Direction.byName(fe.getAsString()));
                    }
                    builder.cuboid(f(at, 0), f(at, 1), f(at, 2), f(size, 0), f(size, 1), f(size, 2), faces);
                } else {
                    builder.cuboid(f(at, 0), f(at, 1), f(at, 2), f(size, 0), f(size, 1), f(size, 2), new Dilation(b.has("grow") ? b.get("grow").getAsFloat() : 0));
                }
            }
            JsonArray pivot = p.getAsJsonArray("pivot");
            JsonArray rot = p.has("rot") ? p.getAsJsonArray("rot") : null;
            ModelTransform transform = ModelTransform.of(f(pivot, 0), f(pivot, 1), f(pivot, 2), rot == null ? 0 : f(rot, 0), rot == null ? 0 : f(rot, 1), rot == null ? 0 : f(rot, 2));
            String parent = p.has("parent") ? p.get("parent").getAsString() : null;
            ModelPartData under = parent == null ? data.getRoot() : made.get(parent);
            made.put(name, under.addChild(name, builder, transform));
            parents.put(name, parent);
            names.add(name);
            List<Anim> list = new ArrayList<>();
            if (p.has("anim")) {
                for (JsonElement ae : p.getAsJsonArray("anim")) {
                    JsonObject a = ae.getAsJsonObject();
                    int ch = switch (a.get("ch").getAsString()) {
                        case "pitch" -> PITCH;
                        case "yaw" -> YAW;
                        case "roll" -> ROLL;
                        case "x" -> X;
                        case "y" -> Y;
                        default -> Z;
                    };
                    int src = switch (a.get("src").getAsString()) {
                        case "limb" -> LIMB;
                        case "age" -> AGE;
                        case "yaw" -> LOOK_YAW;
                        case "pitch" -> LOOK_PITCH;
                        case "cast" -> CAST;
                        case "rush" -> RUSH;
                        default -> SWING;
                    };
                    list.add(new Anim(ch, src, a.get("amp").getAsFloat(), a.has("phase") ? a.get("phase").getAsFloat() : 0, a.has("speed") ? a.get("speed").getAsFloat() : 1));
                }
            }
            anims.put(name, list.toArray(new Anim[0]));
        }
        JsonArray tex = json.getAsJsonArray("tex");
        ModelPart root = TexturedModelData.of(data, tex.get(0).getAsInt(), tex.get(1).getAsInt()).createModel();
        WildModel model = new WildModel(root, json.get("scale").getAsFloat(), json.get("shadow").getAsFloat(), json.get("glow").getAsBoolean());
        Map<String, ModelPart> parts = new HashMap<>();
        for (String name : names) {   // (parents come before their children in the file)
            String parent = parents.get(name);
            ModelPart part = (parent == null ? root : parts.get(parent)).getChild(name);
            parts.put(name, part);
            model.pieces.add(new Piece(part, anims.get(name)));
        }
        return model;
    }

    @Override
    public void animateModel(WildEntity who, float limb, float limbDistance, float tickDelta) {
        int stance = who.stance();
        cast = MathHelper.lerp(0.25f, cast, stance == WildEntity.CAST ? 1 : 0);   // (one model serves every creature of its kind: good enough, they seldom cast together)
        rush = MathHelper.lerp(0.4f, rush, stance == WildEntity.RUSH ? 1 : 0);
    }

    @Override
    public void setAngles(WildEntity who, float limb, float limbDistance, float age, float headYaw, float headPitch) {
        float swing = MathHelper.sin(handSwingProgress * MathHelper.PI);
        for (Piece piece : pieces) {
            ModelPart part = piece.part;
            part.resetTransform();
            for (Anim a : piece.anims) {
                float v = switch (a.src) {
                    case LIMB -> MathHelper.cos(limb * a.speed + a.phase) * limbDistance * a.amp;
                    case AGE -> MathHelper.sin(age * a.speed + a.phase) * a.amp;
                    case LOOK_YAW -> headYaw * MathHelper.RADIANS_PER_DEGREE * a.amp;
                    case LOOK_PITCH -> headPitch * MathHelper.RADIANS_PER_DEGREE * a.amp;
                    case CAST -> cast * a.amp;
                    case RUSH -> rush * a.amp;
                    default -> swing * a.amp;
                };
                switch (a.ch) {
                    case PITCH -> part.pitch += v;
                    case YAW -> part.yaw += v;
                    case ROLL -> part.roll += v;
                    case X -> part.pivotX += v;
                    case Y -> part.pivotY -= v;
                    default -> part.pivotZ += v;
                }
            }
        }
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumer vertices, int light, int overlay, int color) {
        root.render(matrices, vertices, light, overlay, color);
    }
}
