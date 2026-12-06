package zavi.psychotokens;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtFloat;
import net.minecraft.nbt.NbtList;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Psycho Portals: a pair of giant Psycho heads, one where the portal was
 * opened and one at its owner's home. Each opens its mouth on a turning
 * abyss; walking into either takes anyone to the other, as often as they
 * like, until it closes after five minutes.
 *
 * The heads are display entities (a big picture and a line of text), sent
 * by the server like everything else, and no blocks are changed. A portal
 * does not outlast a restart; a head left behind by one is removed when
 * its part of the world is next loaded.
 */
public final class Portals {
    public static final int OPEN_TICKS = 5 * 60 * 20;
    public static final double REACH = 1.25;      // how close to a head's middle takes you through
    public static final float HEAD_SIZE = 3.5f;   // blocks
    private static final double HEAD_UP = HEAD_SIZE / 2; // the head's middle: its chin rests on the ground, so the mouth is at walking height
    /** The head with its mouth open on the abyss (an animated picture; the closed one is the item's own). */
    public static final int OPEN_MOUTH_MODEL = 7706;
    public static final int MOUTH_TICKS = 20;     // it stays shut this long after appearing and before closing
    private static final double TOO_CLOSE = 16;   // a portal to a home this near is no use
    private static final String TAG = "psychotokens_portal";
    private static final Vector3f PURPLE = new Vector3f(0.75f, 0.35f, 1f);

    /** One end of a portal: where it is, what stands there, and who has just arrived at it. */
    static final class End {
        final RegistryKey<World> dimension;
        final Vec3d pos;
        final String leadsTo;
        Entity head, label;
        int showing; // which picture the head has now
        final Set<UUID> arrived = new HashSet<>(); // not sent back until they have stepped away

        End(RegistryKey<World> dimension, Vec3d pos, String leadsTo) {
            this.dimension = dimension;
            this.pos = pos;
            this.leadsTo = leadsTo;
        }
    }

    static final class Portal {
        final UUID owner;
        final End[] ends;
        final int closesAt;

        Portal(UUID owner, End here, End home, int closesAt) {
            this.owner = owner;
            this.ends = new End[] {here, home};
            this.closesAt = closesAt;
        }
    }

    private static final List<Portal> open = new ArrayList<>();
    private static final Set<UUID> ours = new HashSet<>();      // the display entities of open portals
    private static final List<Entity> strays = new ArrayList<>(); // left behind by a restart; removed on the next tick

    private Portals() {}

    public static boolean hasOpen(ServerPlayerEntity player) {
        return open.stream().anyMatch(p -> p.owner.equals(player.getUuid()));
    }

    /** Why this player cannot open a portal right now, or null if they can. */
    public static String whyNot(ServerPlayerEntity player) {
        if (hasOpen(player)) {
            return "You already have a Psycho Portal open.";
        }
        if (player.getSpawnPointPosition() == null) {
            return "You have no home yet. Sleep in a bed (or use a respawn anchor) to save one.";
        }
        TeleportTarget home = Warp.home(player);
        if (home == null) {
            return "Your home bed or respawn anchor is missing or blocked, so a portal has nowhere to lead.";
        }
        if (home.world() == player.getServerWorld() && home.pos().squaredDistanceTo(player.getPos()) < TOO_CLOSE * TOO_CLOSE) {
            return "You are already at home. Open the portal somewhere further away.";
        }
        return null;
    }

    /** Uses one Psycho Portal to open a way between where the player stands and their home. */
    public static boolean open(ServerPlayerEntity player) {
        String no = whyNot(player);
        if (no != null) {
            player.sendMessage(Text.literal(no).formatted(Formatting.RED), false);
            return false;
        }
        TeleportTarget home = Warp.home(player);
        if (!Warp.takeOne(player, Warp.Kind.PORTAL)) {
            player.sendMessage(Text.literal("You need a Psycho Portal to do that.").formatted(Formatting.RED), false);
            return false;
        }
        MinecraftServer server = player.getServer();
        String name = player.getGameProfile().getName();
        End here = new End(player.getWorld().getRegistryKey(), player.getPos(), name + "'s home");
        End there = new End(home.world().getRegistryKey(), home.pos(), "where " + name + " opened it");
        here.arrived.add(player.getUuid()); // the owner is standing in it
        Portal portal = new Portal(player.getUuid(), here, there, server.getTicks() + OPEN_TICKS);
        open.add(portal);
        for (End end : portal.ends) {
            ServerWorld world = server.getWorld(end.dimension);
            if (world != null) {
                world.playSound(null, end.pos.x, end.pos.y, end.pos.z, SoundEvents.BLOCK_PORTAL_TRIGGER, SoundCategory.PLAYERS, 0.6f, 1.3f);
            }
        }
        server.getPlayerManager().broadcast(Text.literal("✦ ").formatted(Formatting.LIGHT_PURPLE).append(player.getDisplayName())
                .append(Text.literal(" opened a Psycho Portal to their home. It stays open for 5 minutes.").formatted(Formatting.LIGHT_PURPLE)), false);
        return true;
    }

    public static void tick(MinecraftServer server) {
        for (Entity stray : strays) {
            stray.discard();
        }
        strays.clear();
        int now = server.getTicks();
        for (Iterator<Portal> it = open.iterator(); it.hasNext(); ) {
            Portal portal = it.next();
            if (now >= portal.closesAt) {
                close(server, portal);
                it.remove();
                continue;
            }
            for (int i = 0; i < 2; i++) {
                End end = portal.ends[i];
                ServerWorld world = server.getWorld(end.dimension);
                if (world == null) {
                    continue;
                }
                dress(world, end, portal.closesAt - now);
                if (now % 4 == 0) {
                    swirl(world, end, now);
                }
                for (ServerPlayerEntity player : List.copyOf(world.getPlayers())) {
                    touch(server, portal, i, player);
                }
            }
        }
    }

    /** Sends a player through if they are in this end of the portal and did not just arrive at it. */
    private static boolean touch(MinecraftServer server, Portal portal, int which, ServerPlayerEntity player) {
        End end = portal.ends[which], other = portal.ends[1 - which];
        boolean inside = player.getWorld().getRegistryKey() == end.dimension && !player.isSpectator() && player.isAlive()
                && Math.abs(player.getY() - end.pos.y) < 2.5
                && (player.getX() - end.pos.x) * (player.getX() - end.pos.x) + (player.getZ() - end.pos.z) * (player.getZ() - end.pos.z) < REACH * REACH;
        if (!inside) {
            end.arrived.remove(player.getUuid());
            return false;
        }
        ServerWorld to = server.getWorld(other.dimension);
        if (end.arrived.contains(player.getUuid()) || to == null) {
            return false;
        }
        other.arrived.add(player.getUuid());
        Warp.move(player, to, other.pos.x, other.pos.y, other.pos.z, player.getYaw(), player.getPitch());
        return true;
    }

    /** Walks a player into the portal they are standing in, if any (what the tick does for everyone online). */
    public static boolean step(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        boolean went = false;
        for (Portal portal : open) {
            for (int i = 0; i < 2 && !went; i++) {
                went = touch(server, portal, i, player);
            }
        }
        return went;
    }

    /** Stands the giant head and its sign at an end once that part of the world is loaded, and keeps the countdown going. */
    private static void dress(ServerWorld world, End end, int ticksLeft) {
        if (!world.shouldTickEntity(net.minecraft.util.math.BlockPos.ofFloored(end.pos))) {
            return; // nobody is near; it appears when someone comes
        }
        // The mouth opens a moment after the portal does, and shuts just before it closes.
        boolean mouthOpen = OPEN_TICKS - ticksLeft >= MOUTH_TICKS && ticksLeft > MOUTH_TICKS;
        int model = mouthOpen ? OPEN_MOUTH_MODEL : Warp.Kind.PORTAL.model;
        if (end.head == null || end.head.isRemoved()) {
            end.head = display(world, EntityType.ITEM_DISPLAY, end.pos.add(0, HEAD_UP, 0), nbt -> {
                nbt.put("item", face(world, model));
                nbt.putString("item_display", "fixed");
                nbt.putString("billboard", "vertical");
                nbt.put("transformation", scale(HEAD_SIZE));
            });
            end.showing = model;
        } else if (end.showing != model) {
            NbtCompound nbt = end.head.writeNbt(new NbtCompound());
            nbt.put("item", face(world, model));
            end.head.readNbt(nbt);
            end.showing = model;
            world.playSound(null, end.pos.x, end.pos.y, end.pos.z, mouthOpen ? SoundEvents.BLOCK_END_PORTAL_FRAME_FILL : SoundEvents.BLOCK_ENDER_CHEST_CLOSE,
                    SoundCategory.PLAYERS, 1.0f, mouthOpen ? 0.6f : 0.8f);
        }
        int seconds = (ticksLeft + 19) / 20;
        String text = "Psycho Portal\nto " + end.leadsTo + "\ncloses in " + seconds / 60 + ":" + String.format("%02d", seconds % 60);
        if (end.label == null || end.label.isRemoved()) {
            end.label = display(world, EntityType.TEXT_DISPLAY, end.pos.add(0, HEAD_UP + HEAD_SIZE / 2 + 0.5, 0), nbt -> {
                nbt.putString("billboard", "center");
                nbt.put("transformation", scale(1.4f));
            });
        }
        if (ticksLeft % 20 == 0 || end.label.age == 0) {
            NbtCompound nbt = end.label.writeNbt(new NbtCompound());
            nbt.putString("text", Text.Serialization.toJsonString(Text.literal(text).formatted(Formatting.LIGHT_PURPLE), world.getRegistryManager()));
            end.label.readNbt(nbt);
        }
    }

    public static net.minecraft.nbt.NbtElement face(ServerWorld world, int model) {
        ItemStack face = new ItemStack(Items.ECHO_SHARD);
        face.set(DataComponentTypes.CUSTOM_MODEL_DATA, new CustomModelDataComponent(model));
        return face.encode(world.getRegistryManager());
    }

    public static NbtCompound scale(float by) {
        NbtCompound t = new NbtCompound();
        t.put("translation", floats(0, 0, 0));
        t.put("left_rotation", floats(0, 0, 0, 1));
        t.put("scale", floats(by, by, by));
        t.put("right_rotation", floats(0, 0, 0, 1));
        return t;
    }

    private static NbtList floats(float... values) {
        NbtList list = new NbtList();
        for (float v : values) {
            list.add(NbtFloat.of(v));
        }
        return list;
    }

    /** Stands a display entity of ours in the world: fully lit, tagged so one left behind by a restart is cleared away. */
    public static Entity display(ServerWorld world, EntityType<?> type, Vec3d at, java.util.function.Consumer<NbtCompound> settings) {
        Entity entity = type.create(world);
        entity.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
        NbtCompound nbt = entity.writeNbt(new NbtCompound());
        NbtCompound light = new NbtCompound(); // always fully lit, so it shows in the dark
        light.putInt("sky", 15);
        light.putInt("block", 15);
        nbt.put("brightness", light);
        nbt.putFloat("view_range", 4f);
        settings.accept(nbt);
        entity.readNbt(nbt);
        entity.addCommandTag(TAG);
        ours.add(entity.getUuid());
        world.spawnEntity(entity);
        return entity;
    }

    /** A turning ring of purple dust at the foot. (Dust only: see Beams.) */
    private static void swirl(ServerWorld world, End end, int tick) {
        for (int i = 0; i < 6; i++) {
            double angle = i * Math.PI / 3 + tick * 0.08;
            world.spawnParticles(new DustParticleEffect(PURPLE, 1.1f), end.pos.x + Math.cos(angle) * REACH, end.pos.y + 0.15 + (i % 3) * 0.5,
                    end.pos.z + Math.sin(angle) * REACH, 1, 0.02, 0.05, 0.02, 0);
        }
    }

    private static void close(MinecraftServer server, Portal portal) {
        for (End end : portal.ends) {
            for (Entity e : new Entity[] {end.head, end.label}) {
                if (e != null) {
                    ours.remove(e.getUuid());
                    if (e.isRemoved() && e.getRemovalReason() != null && !e.getRemovalReason().shouldDestroy()) {
                        continue; // unloaded with its part of the world: removed as a stray when that loads again
                    }
                    e.discard();
                }
            }
            ServerWorld world = server.getWorld(end.dimension);
            if (world != null) {
                world.playSound(null, end.pos.x, end.pos.y, end.pos.z, SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 1.0f, 1.2f);
            }
        }
        ServerPlayerEntity owner = server.getPlayerManager().getPlayer(portal.owner);
        if (owner != null) {
            owner.sendMessage(Text.literal("Your Psycho Portal has closed.").formatted(Formatting.LIGHT_PURPLE), false);
        }
    }

    /** Closes every portal (the server is stopping, or a test is tidying up). */
    public static void closeAll(MinecraftServer server) {
        for (Portal portal : open) {
            close(server, portal);
        }
        open.clear();
    }

    /** Takes away a display entity made with display(). */
    public static void remove(Entity entity) {
        if (entity != null) {
            ours.remove(entity.getUuid());
            entity.discard();
        }
    }

    /** A head or sign whose portal is gone (the server restarted while it was open) is removed as it loads. */
    public static void onLoad(Entity entity) {
        if (entity.getCommandTags().contains(TAG) && !ours.contains(entity.getUuid())) {
            strays.add(entity);
        }
    }

    /** For the tests: how many ticks until the player's portal closes, or -1. */
    public static int ticksLeft(ServerPlayerEntity player) {
        for (Portal p : open) {
            if (p.owner.equals(player.getUuid())) {
                return p.closesAt - player.getServer().getTicks();
            }
        }
        return -1;
    }

    /** For the tests: which picture the head at an end of the player's portal shows, or 0. */
    public static int showing(ServerPlayerEntity player, int which) {
        for (Portal p : open) {
            if (p.owner.equals(player.getUuid())) {
                return p.ends[which].showing;
            }
        }
        return 0;
    }

    /** For the tests: the giant head at an end of the player's portal (0 here, 1 home), once it stands. */
    public static Entity head(ServerPlayerEntity player, int which) {
        for (Portal p : open) {
            if (p.owner.equals(player.getUuid())) {
                return p.ends[which].head;
            }
        }
        return null;
    }
}
