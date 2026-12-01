package zavi.psychotokens.test;

import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A stand-in for Universal Graves' grave manager, with the same names the
 * mod asks for (read from universal-graves 3.4.4), so the asking can be
 * tested without that mod on the test server.
 */
public final class FakeGraveManager {
    public static FakeGraveManager INSTANCE;
    private final Map<UUID, List<Grave>> graves = new HashMap<>();

    public record Location(Identifier world, BlockPos blockPos) {}

    public static final class Grave {
        private final Location location;
        private final boolean removed;

        Grave(Location location, boolean removed) {
            this.location = location;
            this.removed = removed;
        }

        public boolean isRemoved() {
            return removed;
        }

        public Location getLocation() {
            return location;
        }
    }

    public void add(UUID owner, Identifier world, BlockPos pos, boolean removed) {
        graves.computeIfAbsent(owner, k -> new ArrayList<>()).add(new Grave(new Location(world, pos), removed));
    }

    public Collection<Grave> getByUuid(UUID owner) {
        return graves.get(owner); // null when there are none, as a plain map gives
    }
}
