package zavi.psychotokens;

import net.minecraft.block.BlockState;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Collection;
import java.util.UUID;

/**
 * Where a Psycho Death should really put its owner. The place a player
 * died is not always where their grave is: the Universal Graves mod moves
 * it to somewhere a grave can stand (out of the air, out of lava). And
 * landing on the exact spot can mean landing inside the grave.
 *
 * So the warp asks Universal Graves, when the server has it, for the
 * player's grave near the death point, and stands the player on safe
 * ground beside whichever it is going to, facing it.
 */
public final class Graves {
    /** A grave further than this from the death point is some other death's. */
    public static final int NEAR = 48;
    private static boolean complained;

    private Graves() {}

    /**
     * The player's grave nearest a death point, if Universal Graves is on
     * the server and has one within reach; otherwise null.
     *
     * Universal Graves is asked by name rather than built against, so the
     * mod runs the same without it. (Read from universal-graves 3.4.4:
     * GraveManager.INSTANCE.getByUuid(UUID), Grave.isRemoved() and
     * Grave.getLocation(), a record of world() and blockPos().)
     */
    public static BlockPos graveNear(ServerPlayerEntity player, RegistryKey<World> dimension, BlockPos died) {
        return graveNear("eu.pb4.graves.grave.GraveManager", player.getUuid(), dimension, died);
    }

    /** The same, asking a grave manager by its class name (the tests use a stand-in). */
    public static BlockPos graveNear(String managerClass, UUID owner, RegistryKey<World> dimension, BlockPos died) {
        try {
            Class<?> manager = Class.forName(managerClass);
            Object instance = manager.getField("INSTANCE").get(null);
            if (instance == null) {
                return null;
            }
            Object graves = manager.getMethod("getByUuid", UUID.class).invoke(instance, owner);
            if (!(graves instanceof Collection<?> all)) {
                return null;
            }
            BlockPos best = null;
            for (Object grave : all) {
                if (Boolean.TRUE.equals(grave.getClass().getMethod("isRemoved").invoke(grave))) {
                    continue;
                }
                Object location = grave.getClass().getMethod("getLocation").invoke(grave);
                Object world = location.getClass().getMethod("world").invoke(location);
                Object pos = location.getClass().getMethod("blockPos").invoke(location);
                if (!(world instanceof Identifier id) || !(pos instanceof BlockPos at) || !id.equals(dimension.getValue())) {
                    continue;
                }
                if (at.getSquaredDistance(died) <= NEAR * NEAR && (best == null || at.getSquaredDistance(died) < best.getSquaredDistance(died))) {
                    best = at;
                }
            }
            return best;
        } catch (ClassNotFoundException e) {
            return null; // Universal Graves is not on this server
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!complained) {
                complained = true;
                PsychoTokens.LOG.warn("Could not ask Universal Graves where graves are ({}); Psycho Death will use the place of death instead", e.toString());
            }
            return null;
        }
    }

    /** Somewhere to stand, and which way to look. */
    public record Landing(Vec3d pos, float yaw, float pitch) {}

    /**
     * Safe ground next to a block, looking at it: one or two blocks away,
     * on something solid, with room for a body, not in lava or fire. If
     * there is none (the block hangs in the open air, say), the block
     * itself, as before.
     */
    public static Landing beside(ServerWorld world, BlockPos target, float fallbackYaw) {
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                for (int dy = 2; dy >= -3; dy--) {
                    BlockPos feet = target.add(dx, dy, dz);
                    if (!canStand(world, feet)) {
                        continue;
                    }
                    // Nearest first, and level with the grave rather than above or below it.
                    double score = dx * dx + dz * dz + Math.abs(dy) * 1.5;
                    if (score < bestScore) {
                        bestScore = score;
                        best = feet;
                    }
                }
            }
        }
        if (best == null) {
            return new Landing(new Vec3d(target.getX() + 0.5, target.getY() + 0.1, target.getZ() + 0.5), fallbackYaw, 0f);
        }
        Vec3d stand = new Vec3d(best.getX() + 0.5, best.getY(), best.getZ() + 0.5);
        double lookX = target.getX() + 0.5 - stand.x, lookY = target.getY() + 0.5 - (stand.y + 1.6), lookZ = target.getZ() + 0.5 - stand.z;
        float yaw = (float) (Math.toDegrees(Math.atan2(lookZ, lookX)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(lookY, Math.sqrt(lookX * lookX + lookZ * lookZ)));
        return new Landing(stand, yaw, pitch);
    }

    private static boolean canStand(ServerWorld world, BlockPos feet) {
        if (feet.getY() <= world.getBottomY() || feet.getY() + 1 >= world.getTopY()) {
            return false;
        }
        BlockState below = world.getBlockState(feet.down());
        return below.isSideSolidFullSquare(world, feet.down(), Direction.UP) && clear(world, feet) && clear(world, feet.up());
    }

    /** Room for a body: nothing to collide with, no liquid, no fire. */
    private static boolean clear(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return state.getCollisionShape(world, pos).isEmpty() && state.getFluidState().isEmpty()
                && !state.isIn(net.minecraft.registry.tag.BlockTags.FIRE) && !state.isOf(net.minecraft.block.Blocks.SWEET_BERRY_BUSH)
                && !state.isOf(net.minecraft.block.Blocks.POWDER_SNOW) && !state.isOf(net.minecraft.block.Blocks.WITHER_ROSE);
    }
}
