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
    private static final List<FolkEntity> army = new ArrayList<>();
    private static final List<LivingEntity> legends = new ArrayList<>();

    private SelfTest() {}

    static void register() {
        ServerTickEvents.END_SERVER_TICK.register(SelfTest::tick);
    }

    private static final java.util.List<Ecology.Territory> PACKS = new java.util.ArrayList<>();
    private static final LivingEntity[] SOUL = new LivingEntity[2];
    private static final List<WildEntity> WILD = new ArrayList<>();

    private static void tick(MinecraftServer server) {
        ticks++;
        ServerWorld world = server.getOverworld();
        BlockPos at = world.getSpawnPos().up(3);
        try {
            if (ticks == 22) {   // the wild creatures of 1.8.0: one of each, to see what Tensura makes of them
                for (WildEntity.Kind k : WildEntity.Kind.values()) {
                    WildEntity e = WildEntity.TYPES.get(k).create(world);
                    e.setAiDisabled(true);
                    e.refreshPositionAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
                    world.spawnEntity(e);
                    WILD.add(e);
                }
            }
            if (ticks == 50) {
                for (WildEntity e : WILD) {
                    WildEntity.Kind k = e.kind();
                    double before = Tensura.magicule(e);
                    boolean paid = Tensura.spend(e, k.cost());
                    LivingWorld.LOG.info("[selftest] wild {}: EP {}, health {}, attack {}, armour {}, soul {}; knows {} of its {} skills; a skill costs {} of its {} magicules: {} (now {})",
                            k.id, Tensura.ep(e), e.getMaxHealth(), e.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE),
                            e.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ARMOR), Tensura.soulHealth(e),
                            Tensura.known(e).stream().filter(n -> java.util.Arrays.stream(k.knows).anyMatch(n::contains)).count(), k.knows.length, k.cost(), before, paid, Tensura.magicule(e));
                    e.discard();
                }
                WILD.clear();
            }
            if (ticks == 25) {   // the packs of 1.5.0: an ancient one of each kind, in the flesh
                for (Ecology.Kind k : Ecology.Kind.values()) {
                    Ecology.Territory t = new Ecology.Territory();
                    t.x = at.getX();
                    t.y = at.getY();
                    t.z = at.getZ();
                    t.kind = k;
                    t.stage = 2;
                    t.pack = 1;
                    t.name = "Test";
                    t.built = true;
                    Ecology.appear(world, WorldState.of(server), t);
                    PACKS.add(t);
                }
            }
            if (ticks == 60) {
                for (Ecology.Territory t : PACKS) {
                    Ecology.tickForTest(world, WorldState.of(server), t);
                }
            }
            if (ticks == 70) {
                for (Ecology.Territory t : PACKS) {
                    StringBuilder who = new StringBuilder();
                    for (java.util.UUID id : Ecology.living(t)) {
                        if (world.getEntity(id) instanceof net.minecraft.entity.mob.MobEntity m) {
                            who.append(id.equals(t.leaderBody) ? " LEADER " : " member ").append(Registries.ENTITY_TYPE.getId(m.getType())).append(" EP ").append(Tensura.ep(m))
                                    .append(" health ").append(m.getHealth()).append(" of ").append(m.getMaxHealth()).append(" attack ")
                                    .append(m.getAttributes().hasAttribute(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE) ? m.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE) : -1)
                                    .append(" scale ").append(m.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_SCALE)).append(m.isAlive() ? ";" : " (dead);");
                        } else {
                            who.append(" (one is gone);");
                        }
                    }
                    LivingWorld.LOG.info("[selftest] an ancient {}:{}", t.kind.title, who);
                    Ecology.vanish(world, t);
                }
            }
            // The Labyrinth of 1.6.0, built in this world (the test server has no dimensions of its own): what it is made of and who is in it.
            int[] lab = {1, 35, 10, 100};
            if (ticks == 28 || ticks == 75) {
                for (int f : lab) {
                    Labyrinth.Spec spec = Labyrinth.floor(f);
                    for (int cx = (spec.ox() >> 4) - 1; cx <= (spec.ox() + spec.size() >> 4) + 1; cx++) {
                        for (int cz = (spec.oz() >> 4) - 1; cz <= (spec.oz() + spec.size() >> 4) + 1; cz++) {
                            world.setChunkForced(cx, cz, ticks == 28);
                        }
                    }
                }
            }
            if (ticks == 40) {
                Labyrinth.pretend(world.getRegistryKey());
                for (int f : lab) {
                    Labyrinth.build(world, WorldState.of(server).labyrinth, Labyrinth.floor(f));
                }
            }
            if (ticks == 62) {
                for (int f : lab) {
                    Labyrinth.Spec spec = Labyrinth.floor(f);
                    Labyrinth.temper(world, spec.box());
                    java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
                    StringBuilder wardens = new StringBuilder();
                    java.util.List<net.minecraft.entity.mob.MobEntity> all = world.getEntitiesByClass(net.minecraft.entity.mob.MobEntity.class, spec.box(), e -> e.getCommandTags().contains("lw_floor"));
                    for (net.minecraft.entity.mob.MobEntity m : all) {
                        String id = Registries.ENTITY_TYPE.getId(m.getType()).toString();
                        if (m.getCommandTags().contains("lw_warden")) {
                            wardens.append(' ').append(id).append(" \"").append(m.getName().getString()).append("\" EP ").append(Tensura.ep(m)).append(" health ").append(m.getHealth()).append(" of ").append(m.getMaxHealth()).append(';');
                        } else {
                            kinds.merge(id, 1, Integer::sum);
                        }
                    }
                    double ep = 0;
                    net.minecraft.entity.mob.MobEntity one = null;
                    for (net.minecraft.entity.mob.MobEntity m : all) {
                        if (!m.getCommandTags().contains("lw_warden")) {
                            one = m;
                            ep = Math.max(ep, Tensura.ep(m));
                        }
                    }
                    LivingWorld.LOG.info("[selftest] labyrinth floor {}: walls of {}, light {}; creatures {}; strongest EP {}{}; wardens:{}", f, Labyrinth.stone(spec.depth())[0].getBlock(),
                            world.getBlockState(new net.minecraft.util.math.BlockPos(spec.ox(), 64, spec.oz())).getBlock(), kinds, ep, one == null ? "" : ", one has health " + one.getHealth() + " of " + one.getMaxHealth(), wardens);
                    all.forEach(Entity::discard);
                }
                Labyrinth.pretend(null);
                // A villain's blow on a soul, by Tensura's own rules: a king of ours has 1000 of it.
                VillainEntity count = LivingWorld.VILLAIN.create(world);
                Entity king = LivingWorld.LEADER.create(world);
                if (count != null && king instanceof LivingEntity l) {
                    count.become(VillainEntity.Who.COUNT, 50);
                    count.refreshPositionAndAngles(at.up(3), 0, 0);
                    l.refreshPositionAndAngles(at.up(3).east(2), 0, 0);
                    count.setAiDisabled(true);
                    world.spawnEntity(count);
                    world.spawnEntity(l);
                    SOUL[0] = count;
                    SOUL[1] = l;
                }
            }
            if (ticks == 72 && SOUL[0] instanceof VillainEntity count && SOUL[1] != null) {
                double before = Tensura.soulHealth(SOUL[1]);
                boolean struck = Tensura.soul(SOUL[1], count, 120);
                LivingWorld.LOG.info("[selftest] villain {}: EP {}, health {}, attack {}, skills {} of {}; a soul of {} struck for 120: {}, now {}", count.getName().getString(), Tensura.ep(count), count.getMaxHealth(),
                        count.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE), Tensura.known(count).stream().filter(k -> java.util.Arrays.stream(count.who().knows).anyMatch(k::contains)).count(),
                        count.who().knows.length, before, struck, Tensura.soulHealth(SOUL[1]));
                Tensura.school(count, count.who().knows);
                LivingWorld.LOG.info("[selftest] villain schooled: knows {} of its {} skills", Tensura.known(count).stream().filter(k -> java.util.Arrays.stream(count.who().knows).anyMatch(k::contains)).count(), count.who().knows.length);
                count.discard();
                SOUL[1].discard();
            }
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
                // War (1.3.0): one soldier of each nation, a captain and a sorcerer, left to stand two seconds so that Tensura and their own training reach them.
                for (Faction nation : Faction.NATIONS) {
                    FolkEntity one = FolkEntity.make(world, Travel.SWORD[nation.ordinal()], FolkEntity.Job.SOLDIER, nation);
                    one.refreshPositionAndAngles(at, 0, 0);
                    one.setNoGravity(true);
                    one.setAiDisabled(false);
                    world.spawnEntity(one);
                    army.add(one);
                }
                for (Object[] who2 : new Object[][]{{FolkEntity.Look.VALE_KNIGHT, FolkEntity.Job.CAPTAIN, Faction.VALEMONT}, {FolkEntity.Look.ELF_MAGE, FolkEntity.Job.SOLDIER, Faction.EVERGROVE},
                        {FolkEntity.Look.VALE_KING, FolkEntity.Job.LEADER, Faction.VALEMONT}}) {
                    FolkEntity one = FolkEntity.make(world, (FolkEntity.Look) who2[0], (FolkEntity.Job) who2[1], (Faction) who2[2]);
                    one.refreshPositionAndAngles(at, 0, 0);
                    one.setNoGravity(true);
                    world.spawnEntity(one);
                    army.add(one);
                }
                // The legends (1.4.0): each in the flesh, and the Horde's lord.
                for (Legends.Legend l : Legends.Legend.values()) {
                    if (l.look != null) {
                        FolkEntity one = Legends.body(world, state, l);
                        one.refreshPositionAndAngles(at, 0, 0);
                        one.setNoGravity(true);
                        world.spawnEntity(one);
                        legends.add(one);
                    }
                }
                RaiderEntity lord = LivingWorld.CHIEF.create(world);
                lord.crown(Legends.Legend.ORC_LORD.name);
                lord.refreshPositionAndAngles(at, 0, 0);
                lord.setNoGravity(true);
                lord.addCommandTag(Travel.TAG);
                Travel.LIVE.add(lord.getUuid());
                world.spawnEntity(lord);
                legends.add(lord);
            } else if (ticks == 105) {
                for (LivingEntity one : legends) {
                    Legends.Legend l = one instanceof FolkEntity f ? f.mind().legend : Legends.Legend.ORC_LORD;
                    StringBuilder knows = new StringBuilder();
                    for (String skill : l.knows) {
                        knows.append(Tensura.knows(one, skill) ? " " : " (NOT ").append(skill).append(Tensura.knows(one, skill) ? "" : ")");
                    }
                    LivingWorld.LOG.info("[selftest] legend {}: EP {}, magicules {} of {}, aura {} of {}, health {}, attack {}, armour {}; knows:{}", l.name, Tensura.ep(one), Tensura.magicule(one),
                            Tensura.maxMagicule(one), Tensura.aura(one), Tensura.maxAura(one), one.getMaxHealth(), one.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE),
                            one.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ARMOR), knows);
                    // What a player would be taught: a stand-in player is taught each boon in turn.
                    net.minecraft.server.network.ServerPlayerEntity pupil = net.fabricmc.fabric.api.entity.FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "pupil"));
                    StringBuilder taught = new StringBuilder();
                    for (String skill : l.boons) {
                        double before = Tensura.maxMagicule(pupil);
                        boolean ok = !Tensura.knows(pupil, skill) && Tensura.grant(pupil, skill);
                        taught.append(' ').append(skill).append(ok ? " yes" : " NO").append(" (max magicules ").append(before).append(" to ").append(Tensura.maxMagicule(pupil)).append(')');
                    }
                    LivingWorld.LOG.info("[selftest] legend {} can teach a player:{}", l.name, taught);
                }
                legends.forEach(Entity::discard);
                legends.clear();
            } else if (ticks == 110 && !army.isEmpty()) {
                for (FolkEntity one : army) {
                    StringBuilder knows = new StringBuilder();
                    java.util.Set<String> all = new java.util.TreeSet<>(java.util.List.of(Tensura.LORDLY));
                    all.addAll(java.util.List.of(Tensura.TRAINING[one.faction().ordinal()]));
                    for (String skill : all) {
                        knows.append(Tensura.knows(one, skill) ? " " : " (NOT ").append(skill).append(Tensura.knows(one, skill) ? "" : ")");
                    }
                    LivingWorld.LOG.info("[selftest] {} {} of {}: EP {}, magicules {} of {}, aura {} of {}, human-like to Tensura: {}; knows:{}", one.job(), one.look(), one.faction().id, Tensura.ep(one),
                            Tensura.magicule(one), Tensura.maxMagicule(one), Tensura.aura(one), Tensura.maxAura(one),
                            one.getType().isIn(net.minecraft.registry.tag.TagKey.of(net.minecraft.registry.RegistryKeys.ENTITY_TYPE, net.minecraft.util.Identifier.of("tensura", "human_like"))), knows);
                }
                for (LivingEntity l : stood) {
                    LivingWorld.LOG.info("[selftest] by Tensura's own list, an untrained {} knows {}", Registries.ENTITY_TYPE.getId(l.getType()), Tensura.known(l));
                }
                for (FolkEntity one : army) {
                    LivingWorld.LOG.info("[selftest] by Tensura's own list, the {} of {} knows {}; gluttony: {}", one.look(), one.faction().id, Tensura.known(one), Tensura.knows(one, "gluttony"));
                }
                FolkEntity mage = army.get(army.size() - 2);
                double before = Tensura.magicule(mage);
                boolean paid = Tensura.spend(mage, 300);
                double after = Tensura.magicule(mage);
                int drawn = 0;
                while (drawn < 200 && Tensura.draw(mage, 300)) {
                    drawn++;
                }
                LivingWorld.LOG.info("[selftest] a sorcerer's spell: spend 300 -> {} ({} to {}); then {} more spells drawn from the land and herself before she ran dry at {}; rest gives back: {} -> {}",
                        paid, before, after, drawn, Tensura.magicule(mage), Tensura.restore(mage, 0.5), Tensura.magicule(mage));
                // A blow of 20 on a guard of Brightmoor (no ward against blows) and on a knight of Valemont (Tensura's physical attack resistance).
                net.minecraft.entity.mob.ZombieEntity zombie = EntityType.ZOMBIE.create(world);
                zombie.refreshPositionAndAngles(at, 0, 0);
                for (int i : new int[]{2, 3}) {
                    FolkEntity one = army.get(i);
                    float health = one.getHealth();
                    one.damage(world.getDamageSources().mobAttack(zombie), 20f);
                    LivingWorld.LOG.info("[selftest] a blow of 20 takes {} off a {} of {}", health - one.getHealth(), one.look(), one.faction().id);
                }
                for (FolkEntity one : army) {
                    LivingWorld.LOG.info("[selftest] {} of {}: attack {}, armour {}, speed {}, health {} of {}, magicules {}", one.look(), one.faction().id,
                            one.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE), one.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ARMOR),
                            one.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_MOVEMENT_SPEED), one.getHealth(), one.getMaxHealth(), Tensura.magicule(one));
                }
            } else if (ticks == 220 && !army.isEmpty()) {
                for (FolkEntity one : army) {
                    LivingWorld.LOG.info("[selftest] five seconds on, {} of {}: alive {}, health {} of {}, magicules {} of {}, aura {}", one.look(), one.faction().id, one.isAlive(), one.getHealth(), one.getMaxHealth(),
                            Tensura.magicule(one), Tensura.maxMagicule(one), Tensura.aura(one));
                }
                army.forEach(Entity::discard);
                army.clear();
            }
        } catch (RuntimeException | LinkageError e) {
            LivingWorld.LOG.error("[selftest] failed", e);
        }
    }
}
