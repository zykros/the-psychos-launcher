package zavi.skillextras;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What an Aura Pressure looks like: a tall blue flame with pink edges
 * standing around its user, and a glowing ring on the ground marking how
 * far it reaches. Both grow with the aura.
 *
 * They are two display entities showing the mod's two pictures (the flame
 * always turns to face whoever is looking, like the anime's flat aura),
 * set up through NBT because display entities' setters are private. They
 * are renewed every tick the aura is held and removed when that stops; one
 * left in the world by a crash carries a tag and is removed when it loads.
 */
public final class AuraVisual {
    static final String TAG = "tensura_skill_extras_aura";
    /** The flame's picture is this many times as wide and as tall as the aura reaches: the egg shape of the anime's aura. */
    public static final float FLAME_WIDTH = 1.9f;
    public static final float FLAME_HEIGHT = 3.0f;
    /** This much of the picture's height is sunk below the user's feet, so the egg's foot rests in the ground, not on it. */
    private static final float FLAME_SUNK = 0.03f;
    private static final int LINGER_TICKS = 3;
    private static final int RESIZE_EVERY = 4;
    private static final Vector3f BLUE = new Vector3f(0.35f, 0.65f, 1f);
    private static final Vector3f PINK = new Vector3f(1f, 0.35f, 0.85f);

    private static final class Aura {
        ServerLevel world;
        Entity flame, ring;
        float radius;
        int renewed, age;
    }

    private static final Map<UUID, Aura> auras = new HashMap<>();
    private static final Set<UUID> ours = new HashSet<>();

    private AuraVisual() {}

    /** Shows the aura around its user at this size for this tick, creating it if need be. */
    public static void show(LivingEntity user, double radius) {
        if (!(user.level() instanceof ServerLevel world)) {
            return;
        }
        Aura aura = auras.get(user.getUUID());
        if (aura != null && (aura.world != world || aura.flame.isRemoved() || aura.ring.isRemoved())) {
            remove(aura);
            aura = null;
        }
        Vec3 feet = user.position();
        float r = (float) radius;
        if (aura == null) {
            aura = new Aura();
            aura.world = world;
            aura.radius = r;
            aura.flame = display(world, flameAt(feet, r), SkillExtras.AURA_FLAME, nbt -> {
                nbt.putString("billboard", "vertical");
                nbt.put("transformation", flameShape(r));
            });
            aura.ring = display(world, ringAt(feet), SkillExtras.AURA_RING, nbt -> nbt.put("transformation", ringShape(r)));
            auras.put(user.getUUID(), aura);
        } else {
            aura.age++;
            if (aura.age % RESIZE_EVERY == 0 && r != aura.radius) {
                aura.radius = r;
                resize(aura.flame, flameShape(r));
                resize(aura.ring, ringShape(r));
            }
            // The flame is placed by the size it is being shown at, so its foot stays at the user's feet while it grows.
            Vec3 flame = flameAt(feet, aura.radius);
            aura.flame.setPos(flame.x, flame.y, flame.z);
            Vec3 ring = ringAt(feet);
            aura.ring.setPos(ring.x, ring.y, ring.z);
        }
        aura.renewed = world.getServer().getTickCount();
        sparks(world, feet, r, aura.age);
    }

    /** Takes the aura away at once (it also goes by itself a moment after it stops being shown). */
    public static void hide(UUID user) {
        Aura aura = auras.remove(user);
        if (aura != null) {
            remove(aura);
        }
    }

    public static boolean showing(UUID user) {
        return auras.containsKey(user);
    }

    /** How far the aura shown around this user reaches, or 0 when there is none. */
    public static float radiusOf(UUID user) {
        Aura aura = auras.get(user);
        return aura == null ? 0 : aura.radius;
    }

    private static Vec3 flameAt(Vec3 feet, float radius) {
        return feet.add(0, radius * FLAME_HEIGHT * (0.5 - FLAME_SUNK), 0);
    }

    private static Vec3 ringAt(Vec3 feet) {
        return feet.add(0, 0.06, 0);
    }

    private static CompoundTag flameShape(float radius) {
        return shape(new float[] {0, 0, 0, 1}, radius * FLAME_WIDTH, radius * FLAME_HEIGHT, 1);
    }

    private static CompoundTag ringShape(float radius) {
        // Laid flat: a quarter turn about the east-west axis.
        float h = (float) Math.sqrt(0.5);
        return shape(new float[] {-h, 0, 0, h}, radius * 2, radius * 2, 1);
    }

    private static CompoundTag shape(float[] turn, float wide, float tall, float deep) {
        CompoundTag t = new CompoundTag();
        t.put("translation", floats(0, 0, 0));
        t.put("left_rotation", floats(turn));
        t.put("scale", floats(wide, tall, deep));
        t.put("right_rotation", floats(0, 0, 0, 1));
        return t;
    }

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float v : values) {
            list.add(FloatTag.valueOf(v));
        }
        return list;
    }

    private static Entity display(ServerLevel world, Vec3 at, Item picture, java.util.function.Consumer<CompoundTag> settings) {
        Entity entity = EntityType.ITEM_DISPLAY.create(world);
        entity.moveTo(at.x, at.y, at.z, 0, 0);
        CompoundTag nbt = entity.saveWithoutId(new CompoundTag());
        nbt.put("item", new ItemStack(picture).save(world.registryAccess()));
        nbt.putString("item_display", "fixed");
        CompoundTag light = new CompoundTag(); // always fully lit: an aura glows in the dark
        light.putInt("sky", 15);
        light.putInt("block", 15);
        nbt.put("brightness", light);
        nbt.putFloat("view_range", 4f);
        nbt.putInt("teleport_duration", 2);   // glides after a user who walks
        nbt.putInt("interpolation_duration", RESIZE_EVERY + 1); // and swells smoothly
        settings.accept(nbt);
        entity.load(nbt);
        entity.addTag(TAG);
        ours.add(entity.getUUID());
        world.addFreshEntity(entity);
        return entity;
    }

    private static void resize(Entity display, CompoundTag shape) {
        CompoundTag nbt = display.saveWithoutId(new CompoundTag());
        nbt.put("transformation", shape);
        nbt.putInt("start_interpolation", 0);
        display.load(nbt);
    }

    /** A few motes of blue and pink dust rising inside the aura. (Dust only: the pack draws other particles enormous.) */
    private static void sparks(ServerLevel world, Vec3 feet, float radius, int age) {
        if (age % 2 != 0) {
            return;
        }
        int count = Math.min(12, 2 + (int) radius);
        for (int i = 0; i < count; i++) {
            double angle = world.random.nextDouble() * Math.PI * 2;
            double out = Math.sqrt(world.random.nextDouble()) * radius;
            double up = world.random.nextDouble() * Math.min(radius, 4.0);
            world.sendParticles(new DustParticleOptions(world.random.nextInt(3) == 0 ? PINK : BLUE, 1.2f),
                    feet.x + Math.cos(angle) * out, feet.y + 0.2 + up, feet.z + Math.sin(angle) * out, 1, 0, 0.05, 0, 0);
        }
    }

    private static void remove(Aura aura) {
        for (Entity e : new Entity[] {aura.flame, aura.ring}) {
            ours.remove(e.getUUID());
            e.discard();
        }
    }

    /** Removes auras that have stopped being renewed. */
    static void tick(MinecraftServer server) {
        if (auras.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        for (Iterator<Aura> it = auras.values().iterator(); it.hasNext();) {
            Aura aura = it.next();
            if (now - aura.renewed > LINGER_TICKS) {
                remove(aura);
                it.remove();
            }
        }
    }

    static void clear() {
        for (Aura aura : auras.values()) {
            remove(aura);
        }
        auras.clear();
        ours.clear();
    }

    /** An aura picture that is in the world but not one of ours was left by a crash: remove it. */
    static void onLoad(Entity entity, ServerLevel world) {
        if (entity.getTags().contains(TAG) && !ours.contains(entity.getUUID())) {
            entity.discard();
        }
    }
}
