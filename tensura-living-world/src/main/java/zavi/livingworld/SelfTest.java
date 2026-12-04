package zavi.livingworld;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A look at what the real Tensura makes of this mod, for whoever works on it: started with
 * -Dliving_world.selftest on a server that has Tensura, it stands one of each of our creatures in the world
 * and says in the log what EP Tensura gave it (from our entity_existence files), then raises the four places
 * that keep Tensura's animals and says which of them really came. It does nothing on an ordinary server.
 * This mod's own tests cannot run beside Tensura (see the working notes), which is why this exists.
 */
final class SelfTest {
    private static int ticks;
    private static final List<LivingEntity> stood = new ArrayList<>();

    private SelfTest() {}

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(SelfTest::tick);
    }

    private static void tick(MinecraftServer server) {
        ticks++;
        ServerWorld world = server.getOverworld();
        BlockPos at = world.getSpawnPos().up(3);
        try {
            if (ticks == 20) {
                for (EntityType<?> type : new EntityType<?>[]{LivingWorld.FOLK, LivingWorld.SOLDIER, LivingWorld.LEADER, LivingWorld.GRUNT, LivingWorld.BRUTE, LivingWorld.SHAMAN, LivingWorld.CHIEF}) {
                    Entity e = type.create(world);
                    if (e instanceof LivingEntity l) {
                        l.refreshPositionAndAngles(at, 0, 0);
                        l.setNoGravity(true);
                        world.spawnEntity(l);
                        stood.add(l);
                    }
                }
            } else if (ticks == 60) {
                for (LivingEntity l : stood) {
                    LivingWorld.LOG.info("[selftest] {} has EP {} in Tensura's eyes", Registries.ENTITY_TYPE.getId(l.getType()), Tensura.ep(l));
                    l.discard();
                }
                int n = 0;
                for (String kind : new String[]{"capital", "hold", "grove", "den"}) {
                    int x = at.getX() + 200 + n++ * 120, y = world.getBottomY() + 60, z = at.getZ() + 200;
                    Worldgen.raise(world, kind, x, y, z);
                    Map<String, Integer> who = new TreeMap<>();
                    for (Entity e : world.getOtherEntities(null, new Box(x - 60, y - 40, z - 80, x + 60, y + 40, z + 60))) {
                        if (!(e instanceof net.minecraft.entity.ItemEntity)) {
                            who.merge(Registries.ENTITY_TYPE.getId(e.getType()).toString(), 1, Integer::sum);
                        }
                    }
                    LivingWorld.LOG.info("[selftest] {} raised: {}", kind, who);
                }
                // On the road: a Fangmarch caravan (its beast of burden should be Tensura's cattledeer), and beasts falling on it (Tensura's own).
                WorldState state = WorldState.of(server);
                Roads.Road lane = new Roads.Road(990001, Roads.kind("den"), at.getX() + 0.0, at.getZ() - 40.0, Roads.kind("capital"), at.getX() + 0.0, at.getZ() - 120.0);
                world.getChunk(at.getX() >> 4, (at.getZ() - 40) >> 4);
                state.roads.add(lane);
                Travel.Party party = Travel.start(state, lane, Travel.Kind.CARAVAN, false);
                party.pinned = true;
                party.quiet = 1 << 20;
                Travel.show(world, state, party);
                Travel.waylay(world, state, lane, party, false);
                Map<String, Integer> who = new TreeMap<>();
                for (java.util.List<java.util.UUID> ids : java.util.List.of(party.bodies, party.foes)) {
                    for (java.util.UUID id : ids) {
                        Entity e = world.getEntity(id);
                        who.merge((ids == party.foes ? "foe " : "") + (e == null ? "missing" : Registries.ENTITY_TYPE.getId(e.getType()).toString()
                                + (e instanceof net.minecraft.entity.mob.MobEntity m && m.getLeashHolder() != null ? " (on a lead)" : "")), 1, Integer::sum);
                    }
                }
                LivingWorld.LOG.info("[selftest] a Fangmarch caravan, waylaid by beasts: {}", who);
                Travel.end(world, state, party);
                state.roads.remove(lane);
            }
        } catch (RuntimeException | LinkageError e) {
            LivingWorld.LOG.error("[selftest] failed", e);
        }
    }
}
