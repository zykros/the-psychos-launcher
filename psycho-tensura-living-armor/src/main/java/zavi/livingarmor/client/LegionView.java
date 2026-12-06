package zavi.livingarmor.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import zavi.livingarmor.Stage;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.net.Net;
import zavi.livingarmor.net.Sync;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What this player's game knows of their own legion: what the server
 * last said, which constructs are selected, and what the player is
 * pointing at. Orders go out from here, and only ever as requests.
 */
public final class LegionView {
    private LegionView() {}

    /** False until the server has said anything. */
    public static boolean known;
    public static int serving, most;
    public static double used, capacity;
    public static Sync last;
    /** The constructs the next order is for; none means all. */
    public static final Set<UUID> SELECTED = new LinkedHashSet<>();

    public static void heard(Sync sync) {
        last = sync;
        known = true;
        serving = sync.serving();
        most = sync.most();
        used = sync.used();
        capacity = sync.capacity();
        Set<UUID> there = new LinkedHashSet<>();
        for (Sync.Entry e : sync.entries()) {
            there.add(e.id());
        }
        SELECTED.retainAll(there);
    }

    public static void forget() {
        known = false;
        last = null;
        SELECTED.clear();
    }

    public static List<Sync.Entry> entries() {
        return last == null ? List.of() : last.entries();
    }

    /** The command capacity still free; a stage's own figure until the server has said. */
    public static double free(Stage stage) {
        return known ? Math.max(0, capacity - used) : stage.numbers().capacity;
    }

    public static void watch(boolean open) {
        if (ClientPlayNetworking.canSend(Net.Watch.TYPE)) {
            ClientPlayNetworking.send(new Net.Watch(open));
        }
    }

    // ---- pointing ----

    /** The creature the player is looking at, up to this far; null for none. */
    public static Entity pointedEntity(double reach) {
        Minecraft game = Minecraft.getInstance();
        Entity eye = game.getCameraEntity();
        if (eye == null || game.level == null) {
            return null;
        }
        Vec3 from = eye.getEyePosition(1f), look = eye.getViewVector(1f), to = from.add(look.scale(reach));
        HitResult block = eye.pick(reach, 1f, false);
        if (block.getType() != HitResult.Type.MISS) {
            to = block.getLocation();
        }
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(eye, from, to, eye.getBoundingBox().expandTowards(look.scale(reach)).inflate(1),
                e -> !e.isSpectator() && e.isPickable() && e != game.player, from.distanceToSqr(to));
        return hit == null ? null : hit.getEntity();
    }

    /** The block space the player is looking at (the one above a floor, beside a wall), up to this far; null for none. */
    public static BlockPos pointedSpot(double reach) {
        Entity eye = Minecraft.getInstance().getCameraEntity();
        if (eye == null) {
            return null;
        }
        HitResult hit = eye.pick(reach, 1f, false);
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? block.getBlockPos().relative(block.getDirection()) : null;
    }

    // ---- orders ----

    public static void order(Orders.Command command, Entity target, BlockPos spot, int number) {
        order(new ArrayList<>(SELECTED), command, target, spot, number);
    }

    public static void order(List<UUID> ids, Orders.Command command, Entity target, BlockPos spot, int number) {
        if (ClientPlayNetworking.canSend(Net.Order.TYPE)) {
            ClientPlayNetworking.send(new Net.Order(ids, command.ordinal(), target == null ? -1 : target.getId(), spot == null ? Net.Order.NOWHERE : spot.asLong(), number));
        }
    }

    /** Selects the construct pointed at, or failing that the nearest of the player's own; a second press on one lets it go. */
    public static void selectNear() {
        Minecraft game = Minecraft.getInstance();
        if (game.player == null || game.level == null) {
            return;
        }
        ConstructEntity chosen = pointedEntity(48) instanceof ConstructEntity pointed && game.player.getUUID().equals(pointed.getOwnerUUID()) ? pointed : null;
        if (chosen == null) {
            double best = Double.MAX_VALUE;
            for (ConstructEntity one : game.level.getEntitiesOfClass(ConstructEntity.class, game.player.getBoundingBox().inflate(48))) {
                double far = one.distanceToSqr(game.player);
                if (game.player.getUUID().equals(one.getOwnerUUID()) && !SELECTED.contains(one.getUUID()) && far < best) {
                    best = far;
                    chosen = one;
                }
            }
        }
        if (chosen != null && !SELECTED.remove(chosen.getUUID())) {
            SELECTED.add(chosen.getUUID());
        }
    }

    /** Selects every construct of the player's in sight, or none if all of them already are. */
    public static void selectAll() {
        Minecraft game = Minecraft.getInstance();
        if (game.player == null || game.level == null) {
            return;
        }
        Set<UUID> all = new LinkedHashSet<>();
        for (ConstructEntity one : game.level.getEntitiesOfClass(ConstructEntity.class, game.player.getBoundingBox().inflate(96))) {
            if (game.player.getUUID().equals(one.getOwnerUUID())) {
                all.add(one.getUUID());
            }
        }
        for (Sync.Entry e : entries()) {
            all.add(e.id());
        }
        if (SELECTED.containsAll(all)) {
            SELECTED.clear();
        } else {
            SELECTED.addAll(all);
        }
    }

    /** The stance after the one most of the selection has: aggressive, defensive, passive, round again. */
    public static Orders.Command nextStance() {
        int stance = -1;
        Minecraft game = Minecraft.getInstance();
        if (game.level != null && game.player != null) {
            for (ConstructEntity one : game.level.getEntitiesOfClass(ConstructEntity.class, game.player.getBoundingBox().inflate(96))) {
                if (game.player.getUUID().equals(one.getOwnerUUID()) && (SELECTED.isEmpty() || SELECTED.contains(one.getUUID()))) {
                    stance = one.stance().ordinal();
                    break;
                }
            }
        }
        if (stance < 0) {
            for (Sync.Entry e : entries()) {
                if (SELECTED.isEmpty() || SELECTED.contains(e.id())) {
                    stance = e.stance();
                    break;
                }
            }
        }
        return switch (stance) {
            case 0 -> Orders.Command.DEFENSIVE;
            case 1 -> Orders.Command.PASSIVE;
            default -> Orders.Command.AGGRESSIVE;
        };
    }
}
