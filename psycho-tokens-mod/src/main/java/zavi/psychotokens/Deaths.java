package zavi.psychotokens;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.GlobalPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Each player's saved death points: where they died, newest first. The
 * game itself only remembers the last one. Kept with the world (in its
 * data folder), so they survive restarts.
 */
public final class Deaths extends PersistentState {
    /** One place a player died, and when (milliseconds, as the clock counts them). */
    public record Point(RegistryKey<World> dimension, BlockPos pos, long time) {}

    public static final int MOST = 9; // one row of the menu

    private static final Type<Deaths> TYPE = new Type<>(Deaths::new, Deaths::read, null);
    private final Map<UUID, List<Point>> byPlayer = new HashMap<>();

    public static Deaths of(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, "psychotokens_deaths");
    }

    /** Saves where the player is as a death point, dropping the oldest beyond the number kept. */
    public static void record(ServerPlayerEntity player) {
        if (player.getServer() == null) {
            return;
        }
        Deaths d = of(player.getServer());
        List<Point> points = d.byPlayer.computeIfAbsent(player.getUuid(), k -> new ArrayList<>());
        points.add(0, new Point(player.getWorld().getRegistryKey(), player.getBlockPos(), System.currentTimeMillis()));
        int keep = Math.max(1, Math.min(MOST, PsychoTokens.config().deathPointsKept));
        while (points.size() > keep) {
            points.remove(points.size() - 1);
        }
        d.markDirty();
    }

    /**
     * The player's death points that can still be reached, newest first.
     * Someone who last died before the mod kept its own list still gets
     * the one place the game remembers.
     */
    public static List<Point> list(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        List<Point> out = new ArrayList<>();
        if (server == null) {
            return out;
        }
        for (Point p : of(server).byPlayer.getOrDefault(player.getUuid(), List.of())) {
            if (server.getWorld(p.dimension()) != null && out.size() < MOST) {
                out.add(p);
            }
        }
        if (out.isEmpty()) {
            Optional<GlobalPos> last = player.getLastDeathPos();
            if (last.isPresent() && server.getWorld(last.get().dimension()) != null) {
                out.add(new Point(last.get().dimension(), last.get().pos(), 0));
            }
        }
        return out;
    }

    /** Forgets a player's death points (for the tests). */
    public static void clear(ServerPlayerEntity player) {
        if (player.getServer() != null) {
            Deaths d = of(player.getServer());
            d.byPlayer.remove(player.getUuid());
            d.markDirty();
        }
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        NbtCompound players = new NbtCompound();
        byPlayer.forEach((id, points) -> {
            NbtList list = new NbtList();
            for (Point p : points) {
                NbtCompound c = new NbtCompound();
                c.putString("dim", p.dimension().getValue().toString());
                c.putInt("x", p.pos().getX());
                c.putInt("y", p.pos().getY());
                c.putInt("z", p.pos().getZ());
                c.putLong("time", p.time());
                list.add(c);
            }
            players.put(id.toString(), list);
        });
        nbt.put("players", players);
        return nbt;
    }

    static Deaths read(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        Deaths d = new Deaths();
        NbtCompound players = nbt.getCompound("players");
        for (String key : players.getKeys()) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            List<Point> points = new ArrayList<>();
            NbtList list = players.getList(key, NbtElement.COMPOUND_TYPE);
            for (int i = 0; i < list.size() && points.size() < MOST; i++) {
                NbtCompound c = list.getCompound(i);
                Identifier dim = Identifier.tryParse(c.getString("dim"));
                if (dim != null) {
                    points.add(new Point(RegistryKey.of(RegistryKeys.WORLD, dim), new BlockPos(c.getInt("x"), c.getInt("y"), c.getInt("z")), c.getLong("time")));
                }
            }
            d.byPlayer.put(id, points);
        }
        return d;
    }

    /** Writes and reads the list back, as a restart would (for the tests). */
    public static boolean survivesSaving(ServerPlayerEntity player) {
        Deaths d = of(player.getServer());
        Deaths back = read(d.writeNbt(new NbtCompound(), player.getServer().getRegistryManager()), player.getServer().getRegistryManager());
        return back.byPlayer.getOrDefault(player.getUuid(), List.of()).equals(d.byPlayer.getOrDefault(player.getUuid(), List.of()));
    }
}
