package zavi.livingworld;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.TradeOfferList;
import net.minecraft.village.TradedItem;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The legends: six people of whom the world has exactly one each. Two keep a house (the sage in the Evergrove, the master
 * smith in Ironhold), three walk the roads from place to place (the sword saint, the hero, the demon sovereign), and one
 * is the Horde's (its lord, in whichever war camp is strongest). None of them dies: bested, one withdraws for some days
 * and comes back. Each remembers every player it has met, and each has one boon to give, once, to a player who earns it.
 *
 * Beside Tensura each is what it is in Tensura's own measure: EP in the hundreds of thousands to millions, magicules and
 * aura that its feats are paid from, a list of Tensura's skills it knows, and a boon that is a real Tensura skill taught
 * to the player. Without Tensura the boons are goods.
 *
 * The names and the people are our own. Nothing here grows with the player: each legend is as strong as it is.
 */
public final class Legends {
    public enum Legend {
        SAINT("saint", "Ishara of the Still Blade", "the Sword Saint", FolkEntity.Look.SWORD_SAINT, null, 1,
                new String[]{"heavy_slash", "aura_sword", "instant_move", "thought_acceleration", "danger_sense", "strength"}, new String[]{"heavy_slash", "aura_sword", "danger_sense"}),
        HERO("hero", "Caldris the Dawnward", "the Hero", FolkEntity.Look.HERO, null, 2,
                new String[]{"hero_haki", "battlewill", "self_regeneration", "strengthen_body", "magic_sense"}, new String[]{"battlewill", "strengthen_body", "self_regeneration"}),
        SAGE("sage", "Mother Yewen", "the Sage of the Evergrove", FolkEntity.Look.SAGE, "grove", 2,
                new String[]{"sage", "chant_annulment", "mana_manipulation", "magic_sense", "thought_acceleration"}, new String[]{"sage", "thought_acceleration", "mana_manipulation"}),
        SMITH("smith", "Durgan Emberhand", "the Master Smith of Ironhold", FolkEntity.Look.MASTER_SMITH, "hold", 1,
                new String[]{"godly_craftsman", "steel_strength", "body_armor", "strength"}, new String[]{}),
        SOVEREIGN("sovereign", "Vhalreth the Pale Sovereign", "the Demon Sovereign", FolkEntity.Look.SOVEREIGN, null, 4,
                new String[]{"demon_lord_haki", "haki", "ultraspeed_regeneration", "magic_sense", "thought_acceleration", "coercion"}, new String[]{"haki", "coercion", "magic_sense"}),
        // (New legends go at the end: a save keeps them by their place in this list.)
        ORC_LORD("orc_lord", "Gorzhul the Maw", "the Lord of the Horde", null, null, 20,
                new String[]{"starved", "steel_strength", "self_regeneration"}, new String[]{"steel_strength", "strength", "self_regeneration"});

        public final String id, name, title;
        public final FolkEntity.Look look;
        /** The kind of place it keeps its house in (null: it wanders, or is the Horde's). */
        public final String home;
        /** How many times the EP its kind of creature starts with it has beside Tensura (a legend starts from 500,000, the Horde's chief from 22,000). */
        public final double times;
        /** The Tensura skills it knows, and those it can teach: a player is taught the first of them they do not know yet. */
        public final String[] knows, boons;

        Legend(String id, String name, String title, FolkEntity.Look look, String home, double times, String[] knows, String[] boons) {
            this.id = id;
            this.name = name;
            this.title = title;
            this.look = look;
            this.home = home;
            this.times = times;
            this.knows = knows;
            this.boons = boons;
        }

        public boolean wanders() {
            return home == null && this != ORC_LORD;
        }

        public static Legend of(FolkEntity.Look look) {
            for (Legend l : values()) {
                if (l.look == look) {
                    return l;
                }
            }
            return null;
        }

        public static Legend byId(String id) {
            for (Legend l : values()) {
                if (l.id.equals(id)) {
                    return l;
                }
            }
            return null;
        }
    }

    /** What the world remembers of a legend. */
    public static final class State {
        public static final int UNSEEN = 0, AT_PLACE = 1, ON_ROAD = 2, AWAY = 3;
        public int where;
        /** While at a place: the place's key, or for the Horde's lord the war camp's drum. */
        public long place;
        /** Exactly where it stands, if somebody has said (0: by its place). */
        public long spot;
        /** While on the road: its party (see Travel). */
        public int party;
        /** The day it moves on, or comes back. */
        public long until;
        /** How much of its health it has left (kept while nobody is near enough to see it). */
        public float health = 1;
        /** Whether the news has spoken of it. */
        public boolean rumoured;
        public final Set<UUID> met = new HashSet<>(), boon = new HashSet<>();
        /** How far each player has come in what it asks of them. */
        public final Map<UUID, Integer> deed = new HashMap<>();
        /** In the flesh just now (not kept). */
        public UUID body;
    }

    /** What the hero asks: this many raiders or monsters slain at his side. And what the sage asks: this many magic crystals. */
    public static final int HERO_KILLS = 5, SAGE_CRYSTALS = 3, SAINT_BLOWS = 12;
    public static final float SOVEREIGN_WOUND = 150;

    private Legends() {}

    static State[] fresh() {
        State[] all = new State[Legend.values().length];
        for (int i = 0; i < all.length; i++) {
            all[i] = new State();
        }
        return all;
    }

    public static State of(WorldState state, Legend l) {
        return state.legends[l.ordinal()];
    }

    private static String short_(Legend l) {
        return l.name.split(" ")[0].equals("Mother") ? "Mother Yewen" : l.name.split(" ")[0];
    }

    // ---- the turning of the days ----

    public static void day(MinecraftServer server, WorldState state, Random random) {
        if (!LivingWorld.settings().legends) {
            return;
        }
        ServerWorld world = server.getOverworld();
        for (Legend l : Legend.values()) {
            State st = of(state, l);
            switch (st.where) {
                case State.AWAY -> {
                    if (state.day >= st.until) {
                        st.where = State.UNSEEN;
                        st.health = 1;
                        state.tell(server, "It is said that " + l.name + ", " + l.title + ", walks the world again.");
                    }
                }
                case State.UNSEEN -> enter(server, state, l, st, random);
                case State.ON_ROAD -> {
                    if (Travel.party(state, st.party) == null) {   // its road is gone from under it
                        st.where = State.UNSEEN;
                        st.party = 0;
                    }
                }
                default -> {
                    if (l == Legend.ORC_LORD) {
                        WorldState.Camp camp = st.spot != 0 ? null : state.campIfKnown(st.place);
                        if (st.spot == 0 && (camp == null || camp.status != WorldState.Camp.ACTIVE) && st.body == null) {
                            st.where = State.UNSEEN;   // his camp is broken: he will be heard of in another
                        }
                        continue;
                    }
                    Roads.Place here = state.places.get(st.place);
                    if (here == null) {
                        if (st.spot == 0 || state.day >= st.until && st.body == null) {
                            st.where = State.UNSEEN;
                            st.spot = 0;
                        }
                        continue;
                    }
                    if (l == Legend.HERO) {
                        War.Siege siege = War.siege(state, here);
                        if (siege != null && siege.host > 2) {   // the hero does not walk past a town under siege
                            siege.host -= 2;
                            state.tell(server, l.name + " stood on the wall of " + here.title() + ", and the besiegers lost heart.");
                            continue;
                        }
                    }
                    if (l.wanders() && state.day >= st.until && st.body == null) {
                        depart(world, state, l, st, here, random);
                    }
                }
            }
        }
        state.markDirty();
    }

    /** A legend the world has not seen (or has lost sight of) turns up somewhere it knows. */
    public static void enter(MinecraftServer server, WorldState state, Legend l, State st, Random random) {
        if (l == Legend.ORC_LORD) {
            long best = 0;
            int most = 0;
            for (Map.Entry<Long, WorldState.Camp> e : state.camps.entrySet()) {
                if (e.getValue().status == WorldState.Camp.ACTIVE && e.getValue().strength > most) {
                    most = e.getValue().strength;
                    best = e.getKey();
                }
            }
            if (most > 0) {
                BlockPos at = BlockPos.fromLong(best);
                settle(state, st, best);
                state.tell(server, "The Horde's raiders speak of a lord: " + l.name + ", in the war camp near " + at.getX() + ", " + at.getZ() + ".");
                st.rumoured = true;
            }
            return;
        }
        List<Roads.Place> fit = new ArrayList<>();
        for (Roads.Place p : state.places.values()) {
            if (l.home == null ? p.visited : p.kind == Roads.kind(l.home)) {
                fit.add(p);
            }
        }
        if (fit.isEmpty()) {
            return;   // nowhere it could be is known yet
        }
        Roads.Place at = fit.get(random.nextInt(fit.size()));
        settle(state, st, at.key());
        st.until = state.day + 1 + random.nextInt(3);
        if (l.home != null) {
            state.tell(server, "It is said that " + l.name + ", " + l.title + ", keeps a house in " + at.title() + ".");
            st.rumoured = true;
        } else if (random.nextBoolean() || !st.rumoured) {
            state.tell(server, "Travellers say that " + l.name + ", " + l.title + ", has been seen at " + at.title() + ".");
            st.rumoured = true;
        }
    }

    private static void settle(WorldState state, State st, long place) {
        st.where = State.AT_PLACE;
        st.place = place;
        st.spot = 0;
        st.party = 0;
        state.markDirty();
    }

    /** A wanderer takes a road out of the place it has rested at. */
    public static Travel.Party depart(ServerWorld world, WorldState state, Legend l, State st, Roads.Place here, Random random) {
        List<Roads.Road> roads = Roads.of(state, here);
        if (roads.isEmpty()) {
            st.until = state.day + 2;
            return null;
        }
        Roads.Road road = roads.get(random.nextInt(roads.size()));
        if (l == Legend.HERO) {   // the hero goes where he is needed: towards a place under siege, if one is a road away
            for (Roads.Road r : roads) {
                int[] end = Roads.farEnd(r, here);
                Roads.Place there = state.places.get(ChunkPos.toLong(end[1] >> 4, end[2] >> 4));
                if (there != null && War.siege(state, there) != null) {
                    road = r;
                }
            }
        }
        boolean back = ChunkPos.toLong(road.ax >> 4, road.az >> 4) != here.key();
        Travel.Party p = Travel.start(state, road, Travel.Kind.LEGEND, back, l.look.nation);
        p.legend = l.ordinal();
        st.where = State.ON_ROAD;
        st.party = p.id;
        st.spot = 0;
        if (random.nextBoolean()) {
            state.tell(world.getServer(), l.name + " has taken the road from " + here.title() + " toward " + Roads.title(Roads.farEnd(road, here)[0]) + ".");
            st.rumoured = true;
        }
        state.markDirty();
        return p;
    }

    /** A wanderer has come to the end of its road: it rests there a day or three. */
    static void arrived(ServerWorld world, WorldState state, Roads.Road road, Travel.Party p) {
        Legend l = Legend.values()[Math.floorMod(p.legend, Legend.values().length)];
        State st = of(state, l);
        settle(state, st, p.back ? ChunkPos.toLong(road.ax >> 4, road.az >> 4) : ChunkPos.toLong(road.bx >> 4, road.bz >> 4));
        st.until = state.day + 1 + world.getRandom().nextInt(3);
    }

    // ---- in the flesh ----

    private static boolean playerNear(ServerWorld world, double x, double z, double reach) {
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (!p.isSpectator() && (p.getX() - x) * (p.getX() - x) + (p.getZ() - z) * (p.getZ() - z) < reach * reach) {
                return true;
            }
        }
        return false;
    }

    /** Once a second: a legend at a place is there in the flesh while somebody is near, and only then. */
    static void second(ServerWorld world, WorldState state) {
        if (!LivingWorld.settings().legends) {
            return;
        }
        for (Legend l : Legend.values()) {
            second(world, state, l);
        }
    }

    public static void second(ServerWorld world, WorldState state, Legend l) {
        State st = of(state, l);
        Entity e = st.body == null ? null : world.getEntity(st.body);
        if (e instanceof LivingEntity live && live.isAlive()) {
            st.health = Math.max(0.05f, Math.min(1f, live.getHealth() / live.getMaxHealth()));
        } else if (st.body != null) {
            Travel.LIVE.remove(st.body);
            st.body = null;
            e = null;
        }
        if (st.where == State.ON_ROAD) {
            return;   // (on the road it is Travel that puts it in the world and takes it out)
        }
        if (st.where != State.AT_PLACE) {
            if (e != null) {
                vanish(world, st);
            }
            return;
        }
        int[] at = anchor(state, l, st);
        if (at == null) {
            return;
        }
        boolean house = l.home != null && st.spot == 0;   // (in its house it is found by its lord's side, so the lord must be there first)
        boolean watched = world.isChunkLoaded(at[0] >> 4, at[1] >> 4) && playerNear(world, at[0], at[1], e != null ? (house ? 96 : 112) : house ? 48 : 80);
        if (watched && e == null) {
            appear(world, state, l, st, at);
        } else if (!watched && e != null) {
            vanish(world, st);
        }
    }

    /** Roughly where a legend at a place is to be found: x and z. */
    public static int[] anchor(WorldState state, Legend l, State st) {
        if (st.spot != 0) {
            BlockPos p = BlockPos.fromLong(st.spot);
            return new int[]{p.getX(), p.getZ()};
        }
        if (l == Legend.ORC_LORD) {
            BlockPos drum = BlockPos.fromLong(st.place);
            return new int[]{drum.getX() + 3, drum.getZ() + 2};
        }
        Roads.Place here = state.places.get(st.place);
        if (here == null) {
            return null;
        }
        return l.home != null ? new int[]{here.x, here.z} : new int[]{here.x + 6, here.gateZ() + 5};
    }

    private static boolean standable(ServerWorld world, BlockPos p) {
        return world.getBlockState(p).getCollisionShape(world, p).isEmpty() && world.getBlockState(p.up()).getCollisionShape(world, p.up()).isEmpty()
                && !world.getBlockState(p.down()).getCollisionShape(world, p.down()).isEmpty();
    }

    public static void appear(ServerWorld world, WorldState state, Legend l, State st, int[] at) {
        BlockPos pos = null;
        if (st.spot != 0) {
            pos = BlockPos.fromLong(st.spot);
        } else if (l.home != null) {
            // In its house: at the side of the lord of the place, wherever the lord keeps court.
            Roads.Place here = state.places.get(st.place);
            for (FolkEntity lord : world.getEntitiesByClass(FolkEntity.class, new Box(at[0] - 70, world.getBottomY(), at[1] - 70, at[0] + 70, world.getTopY(), at[1] + 70), f -> f.getType() == LivingWorld.LEADER)) {
                BlockPos post = lord.post();
                for (int[] d : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}, {-2, 2}, {3, 0}, {-3, 0}}) {
                    if (pos == null && standable(world, post.add(d[0], 0, d[1]))) {
                        pos = post.add(d[0], 0, d[1]);
                    }
                }
            }
            if (pos == null && here != null) {   // no lord to be found: by the gate, like a wanderer
                int x = here.x - 6, z = here.gateZ() + 5;
                pos = new BlockPos(x, world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            }
        }
        if (pos == null) {
            pos = new BlockPos(at[0], world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, at[0], at[1]), at[1]);
        }
        if (l == Legend.ORC_LORD) {
            RaiderEntity lord = LivingWorld.CHIEF.create(world);
            if (lord == null) {
                return;
            }
            lord.crown(l.name);
            lord.setHealth(lord.getMaxHealth() * st.health);
            lord.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 180, 0);
            lord.addCommandTag(Travel.TAG);
            lord.setPersistent();
            Travel.LIVE.add(lord.getUuid());
            st.body = lord.getUuid();
            world.spawnEntity(lord);
            return;
        }
        FolkEntity f = body(world, state, l);
        f.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 180, 0);
        f.settle(pos, pos, null);
        world.spawnEntity(f);
    }

    /** Takes a legend out of the world (it is still wherever the world remembers it to be). */
    public static void vanish(ServerWorld world, State st) {
        if (st.body != null) {
            Entity e = world.getEntity(st.body);
            if (e != null) {
                e.discard();
            }
            Travel.LIVE.remove(st.body);
            st.body = null;
        }
    }

    /** The person a legend is, ready to be put in the world: named, marked as one of the world's own, as strong as that legend is and as hurt as it was last seen. */
    public static FolkEntity body(ServerWorld world, WorldState state, Legend l) {
        State st = of(state, l);
        FolkEntity f = FolkEntity.make(world, l.look, FolkEntity.Job.LEGEND, l.look.nation);
        f.mind = new Mind(l);
        f.setCustomName(Text.literal(l.name));
        switch (l) {   // on top of what every legend has (600 health, 26 a blow, 20 armour)
            case SAINT -> {
                f.bonus(EntityAttributes.GENERIC_ATTACK_DAMAGE, "legend", 8);
                f.bonus(EntityAttributes.GENERIC_MOVEMENT_SPEED, "legend", 0.06);
            }
            case HERO -> {
                f.bonus(EntityAttributes.GENERIC_MAX_HEALTH, "legend", 200);
                f.bonus(EntityAttributes.GENERIC_ATTACK_DAMAGE, "legend", 6);
            }
            case SAGE -> {
                f.bonus(EntityAttributes.GENERIC_MAX_HEALTH, "legend", -200);
                f.bonus(EntityAttributes.GENERIC_ATTACK_DAMAGE, "legend", -16);
            }
            case SMITH -> f.bonus(EntityAttributes.GENERIC_ARMOR, "legend", 6);
            case SOVEREIGN -> {
                f.bonus(EntityAttributes.GENERIC_MAX_HEALTH, "legend", 400);
                f.bonus(EntityAttributes.GENERIC_ATTACK_DAMAGE, "legend", 14);
            }
            default -> { }
        }
        f.setHealth(f.getMaxHealth() * st.health);
        f.addCommandTag(Travel.TAG);
        Travel.LIVE.add(f.getUuid());
        st.body = f.getUuid();
        return f;
    }

    private static void sound(ServerWorld world, Entity at, String name, SoundEvent otherwise, float loud, float pitch) {
        SoundEvent s = Sounds.effect(name);
        world.playSound(null, at.getX(), at.getY(), at.getZ(), s != null ? s : otherwise, SoundCategory.NEUTRAL, loud, pitch);
    }

    // ---- what becomes of them ----

    /** Brought to the brink, a legend does not die: it withdraws from the world for some days. */
    static void defeated(FolkEntity f, ServerPlayerEntity by) {
        if (!(f.getWorld() instanceof ServerWorld world) || f.mind == null) {
            return;
        }
        Legend l = f.mind.legend;
        WorldState state = WorldState.of(world.getServer());
        State st = of(state, l);
        world.spawnParticles(ParticleTypes.CLOUD, f.getX(), f.getBodyY(0.5), f.getZ(), 60, 0.5, 0.9, 0.5, 0.06);
        if (by != null) {
            f.say(by, l == Legend.SOVEREIGN ? "...So. There is one such as you in this age. We shall meet again." : "Enough. I yield the field... for now.");
            if (l == Legend.SOVEREIGN) {
                if (!st.boon.contains(by.getUuid())) {
                    boon(by, l, f);   // whoever can put him down outright has more than passed his test
                }
            } else {
                state.esteem(by, l.look.nation, -25, "you struck down " + l.name);
            }
        }
        withdraw(world, state, l, st, LivingWorld.settings().legendsReturnDays);
        state.tell(world.getServer(), l.name + ", " + l.title + ", has been bested" + (by != null ? " by " + by.getName().getString() : "") + " and has withdrawn from the world"
                + (LivingWorld.settings().legendsReturnDays > 0 ? " for a time." : "."));
    }

    private static void withdraw(ServerWorld world, WorldState state, Legend l, State st, int days) {
        Travel.Party p = st.where == State.ON_ROAD ? Travel.party(state, st.party) : null;
        st.where = State.AWAY;
        st.until = days > 0 ? state.day + days : Long.MAX_VALUE;
        st.health = 1;
        st.spot = 0;
        st.party = 0;
        if (p != null) {
            Travel.end(world, state, p);
        }
        vanish(world, st);
        state.markDirty();
    }

    /** The Horde's lord is slain: the war camps are thrown into disarray, and those who did it are remembered by every nation. */
    static void fell(ServerWorld world, RaiderEntity lord, ServerPlayerEntity by) {
        WorldState state = WorldState.of(world.getServer());
        Legend l = Legend.ORC_LORD;
        State st = of(state, l);
        if (st.where == State.AWAY) {
            return;
        }
        SoundEvent last = Sounds.voice("orc_lord", "death");
        if (last != null) {
            world.playSound(null, lord.getX(), lord.getY(), lord.getZ(), last, SoundCategory.HOSTILE, 3f, 1f);
        }
        state.grow(Faction.HORDE, -10, 0);
        for (WorldState.Camp camp : state.camps.values()) {
            if (camp.status == WorldState.Camp.ACTIVE) {
                camp.strength = Math.max(1, camp.strength - 3);
            }
        }
        Set<ServerPlayerEntity> there = new HashSet<>(world.getEntitiesByClass(ServerPlayerEntity.class, lord.getBoundingBox().expand(32), p -> p.isAlive() && !p.isSpectator()));
        if (by != null) {
            there.add(by);
        }
        for (ServerPlayerEntity p : there) {
            for (Faction f : Faction.NATIONS) {
                state.esteem(p, f, 8, "the fall of " + l.name);
            }
            if (!st.boon.contains(p.getUuid())) {
                boon(p, l, lord);
            }
        }
        int days = LivingWorld.settings().legendsReturnDays;
        Travel.LIVE.remove(lord.getUuid());
        st.body = null;
        withdraw(world, state, l, st, days * 2);
        state.tell(world.getServer(), l.name + ", " + l.title + ", has been slain" + (by != null ? " by " + by.getName().getString() : "") + ". The war camps are in disarray.");
    }

    /** A raider or a monster dies beside the hero by a player's hand: that is what the hero asks. */
    public static void onDeath(LivingEntity dead, DamageSource source) {
        if (!(dead.getWorld() instanceof ServerWorld world) || !(dead instanceof RaiderEntity || dead instanceof Monster)) {
            return;
        }
        ServerPlayerEntity by = source.getAttacker() instanceof ServerPlayerEntity p ? p : dead.getPrimeAdversary() instanceof ServerPlayerEntity p ? p : null;
        if (by == null) {
            return;
        }
        WorldState state = WorldState.of(world.getServer());
        State st = of(state, Legend.HERO);
        Entity hero = st.body == null ? null : world.getEntity(st.body);
        if (hero instanceof FolkEntity f && f.isAlive() && f.squaredDistanceTo(dead) < 24 * 24 && !st.boon.contains(by.getUuid())) {
            int n = st.deed.merge(by.getUuid(), 1, Integer::sum);
            state.markDirty();
            if (n >= HERO_KILLS) {
                f.shout("boon");
                f.say(by, "You fight for others. Take this from me: it has kept me alive more than once.");
                boon(by, Legend.HERO, f);
            } else {
                by.sendMessage(Text.literal(short_(Legend.HERO) + " saw that. (" + n + " of " + HERO_KILLS + " at his side)").formatted(Formatting.GOLD), true);
            }
        }
    }

    /** A legend's boon, given once to a player: beside Tensura, one of Tensura's own skills; and coin, and their strength made whole. */
    static void boon(ServerPlayerEntity p, Legend l, Entity from) {
        WorldState state = WorldState.of(p.getServer());
        State st = of(state, l);
        st.boon.add(p.getUuid());
        st.met.add(p.getUuid());
        state.markDirty();
        String taught = null;
        if (Tensura.powers()) {
            for (String skill : l.boons) {
                if (taught == null && !Tensura.knows(p, skill) && Tensura.grant(p, skill)) {
                    taught = skill;
                }
            }
        }
        p.getInventory().offerOrDrop(new ItemStack(Tensura.coin(2), l == Legend.SOVEREIGN || l == Legend.ORC_LORD ? 30 : 15));
        if (taught == null) {
            p.getInventory().offerOrDrop(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, l == Legend.SOVEREIGN || l == Legend.ORC_LORD ? 2 : 1));
        }
        Tensura.restore(p, 1);
        p.heal(40);
        ServerWorld world = p.getServerWorld();
        world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getBodyY(0.6), p.getZ(), 60, 0.5, 0.8, 0.5, 0.3);
        sound(world, p, "legend_boon", SoundEvents.ENTITY_PLAYER_LEVELUP, 1.5f, 1f);
        p.sendMessage(Text.literal("✦ The boon of " + l.name + (taught != null ? ": you have learnt " + pretty(taught) + "." : ".")).formatted(Formatting.GOLD, Formatting.BOLD), false);
        state.tell(p.getServer(), p.getName().getString() + " has earned the regard of " + l.name + ", " + l.title + ".");
    }

    static String pretty(String skill) {
        StringBuilder out = new StringBuilder();
        for (String word : skill.split("_")) {
            out.append(out.length() > 0 ? " " : "").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }

    // ---- the master smith's forge ----

    private static ItemStack forged(FolkEntity smith, ItemStack work, Object... enchantments) {
        var registry = smith.getWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT);
        for (int i = 0; i + 1 < enchantments.length; i += 2) {
            @SuppressWarnings("unchecked")
            RegistryKey<Enchantment> key = (RegistryKey<Enchantment>) enchantments[i];
            int level = (Integer) enchantments[i + 1];
            registry.getEntry(key).ifPresent(e -> work.addEnchantment(e, level));
        }
        work.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME, Text.literal("Emberhand's " + work.getName().getString()).formatted(Formatting.GOLD));
        return work;
    }

    /** What the master smith makes: bring him the metal and the gold, and he forges it as nobody else can. One of each a day. */
    static void forge(FolkEntity smith, TradeOfferList o) {
        Item gold = Tensura.coin(2);
        Object[][] works = {
                {"pure_magisteel_ingot", Items.DIAMOND, 3, 8, "pure_magisteel_katana", Items.DIAMOND_SWORD, new Object[]{Enchantments.SHARPNESS, 4, Enchantments.UNBREAKING, 3}},
                {"adamantite_ingot", Items.NETHERITE_INGOT, 3, 20, "adamantite_katana", Items.NETHERITE_SWORD, new Object[]{Enchantments.SHARPNESS, 5, Enchantments.UNBREAKING, 3}},
                {"adamantite_ingot", Items.NETHERITE_INGOT, 4, 20, "adamantite_chestplate", Items.NETHERITE_CHESTPLATE, new Object[]{Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3}},
                {"hihiirokane_ingot", Items.NETHERITE_BLOCK, 3, 40, "hihiirokane_katana", Items.NETHERITE_AXE, new Object[]{Enchantments.SHARPNESS, 5, Enchantments.UNBREAKING, 3, Enchantments.LOOTING, 3}}};
        for (Object[] w : works) {
            Item metal = Tensura.item((String) w[0], 1, new ItemStack((Item) w[1])).getItem();
            ItemStack work = forged(smith, Tensura.item((String) w[4], 1, new ItemStack((Item) w[5])), (Object[]) w[6]);
            o.add(new TradeOffer(new TradedItem(metal, (Integer) w[2]), Optional.of(new TradedItem(gold, (Integer) w[3])), work, 1, 1, 0f));
        }
    }

    // ---- what a player is told ----

    public static void report(ServerPlayerEntity player, boolean exact) {
        WorldState state = WorldState.of(player.getServer());
        player.sendMessage(Text.literal("— Legends —").formatted(Formatting.GOLD, Formatting.BOLD), false);
        if (!LivingWorld.settings().legends) {
            player.sendMessage(Text.literal("  There are none in this world (they are switched off in its settings).").formatted(Formatting.GRAY), false);
            return;
        }
        for (Legend l : Legend.values()) {
            State st = of(state, l);
            boolean met = st.met.contains(player.getUuid());
            if (!met && !st.rumoured && !exact) {
                player.sendMessage(Text.literal("  ??? A tale nobody has told you yet.").formatted(Formatting.DARK_GRAY), false);
                continue;
            }
            String where;
            int[] at = st.where == State.AT_PLACE ? anchor(state, l, st) : null;
            Travel.Party party = st.where == State.ON_ROAD ? Travel.party(state, st.party) : null;
            Roads.Road road = party == null ? null : state.road(party.road);
            if (st.where == State.AWAY) {
                where = st.until == Long.MAX_VALUE ? "gone from the world" : "withdrawn from the world for a time";
            } else if (road != null) {
                where = "on the road between " + Roads.title(road.kindA) + " and " + Roads.title(road.kindB);
                if (exact) {
                    where += " (near " + (int) road.x(party.at) + ", " + (int) road.z(party.at) + ")";
                }
            } else if (at != null) {
                Roads.Place here = st.spot != 0 || l == Legend.ORC_LORD ? null : state.places.get(st.place);
                where = (l == Legend.ORC_LORD && st.spot == 0 ? "in a war camp of the Horde" : here != null ? "at " + here.title() : "abroad") + (met || exact || l == Legend.ORC_LORD ? ", near " + at[0] + ", " + at[1] : "");
            } else {
                where = "nobody knows where";
            }
            int deed = st.deed.getOrDefault(player.getUuid(), 0);
            String mark = st.boon.contains(player.getUuid()) ? "  ✦ you hold their boon" : l == Legend.HERO && deed > 0 ? "  (" + deed + " of " + HERO_KILLS + " at his side)" : met ? "  (met)" : "";
            player.sendMessage(Text.literal("  " + l.name).formatted(Formatting.YELLOW).append(Text.literal(", " + l.title + ": " + where + ".").formatted(Formatting.GRAY))
                    .append(Text.literal(mark).formatted(Formatting.GOLD)), false);
        }
    }

    /** An operator calls a legend to where they stand (to see it, or to put it somewhere for good: it stays three days, a resident for ever). */
    public static boolean call(ServerPlayerEntity player, String id) {
        Legend l = Legend.byId(id);
        if (l == null) {
            player.sendMessage(Text.literal("No such legend. Try: saint, hero, sage, smith, sovereign, orc_lord.").formatted(Formatting.RED), false);
            return false;
        }
        WorldState state = WorldState.of(player.getServer());
        State st = of(state, l);
        ServerWorld world = player.getServerWorld();
        Travel.Party p = st.where == State.ON_ROAD ? Travel.party(state, st.party) : null;
        if (p != null) {
            Travel.end(world, state, p);
        }
        vanish(world, st);
        st.where = State.AT_PLACE;
        st.place = 0;
        st.party = 0;
        st.spot = player.getBlockPos().asLong();
        st.until = state.day + 3;
        st.health = 1;
        st.rumoured = true;
        state.markDirty();
        second(world, state, l);
        player.sendMessage(Text.literal(l.name + ", " + l.title + ", is here.").formatted(Formatting.GOLD), false);
        return true;
    }

    // ---- kept with the world ----

    private static NbtList ids(Set<UUID> set) {
        NbtList out = new NbtList();
        set.forEach(id -> out.add(net.minecraft.nbt.NbtString.of(id.toString())));
        return out;
    }

    private static void ids(NbtList list, Set<UUID> into) {
        for (int i = 0; i < list.size(); i++) {
            try {
                into.add(UUID.fromString(list.getString(i)));
            } catch (IllegalArgumentException e) {
                // (a name that is no id: left out)
            }
        }
    }

    static NbtCompound write(WorldState state) {
        NbtCompound all = new NbtCompound();
        for (Legend l : Legend.values()) {
            State st = of(state, l);
            NbtCompound n = new NbtCompound();
            n.putInt("where", st.where);
            n.putLong("place", st.place);
            n.putLong("spot", st.spot);
            n.putInt("party", st.party);
            n.putLong("until", st.until);
            n.putFloat("health", st.health);
            n.putBoolean("rumoured", st.rumoured);
            n.put("met", ids(st.met));
            n.put("boon", ids(st.boon));
            NbtCompound deeds = new NbtCompound();
            st.deed.forEach((id, count) -> deeds.putInt(id.toString(), count));
            n.put("deed", deeds);
            all.put(l.id, n);
        }
        return all;
    }

    static void read(WorldState state, NbtCompound all) {
        for (Legend l : Legend.values()) {
            if (!all.contains(l.id, NbtElement.COMPOUND_TYPE)) {
                continue;   // (a world from before this legend: it has yet to be seen)
            }
            NbtCompound n = all.getCompound(l.id);
            State st = of(state, l);
            st.where = Math.floorMod(n.getInt("where"), 4);
            st.place = n.getLong("place");
            st.spot = n.getLong("spot");
            st.party = n.getInt("party");
            st.until = n.getLong("until");
            st.health = n.contains("health") ? Math.max(0.05f, Math.min(1f, n.getFloat("health"))) : 1;
            st.rumoured = n.getBoolean("rumoured");
            ids(n.getList("met", NbtElement.STRING_TYPE), st.met);
            ids(n.getList("boon", NbtElement.STRING_TYPE), st.boon);
            NbtCompound deeds = n.getCompound("deed");
            for (String key : deeds.getKeys()) {
                try {
                    st.deed.put(UUID.fromString(key), deeds.getInt(key));
                } catch (IllegalArgumentException e) {
                    // (left out)
                }
            }
        }
    }

    // ---- what makes a legend a legend ----

    /**
     * A legend's mind: how it speaks to a player, the test it sets, and its feats in a fight. Every feat is shown before it lands
     * (a line of cuts, a ring of light, marked ground), can be stepped out of, harms only whoever the legend is fighting, and never
     * touches a block. Beside Tensura each is paid for from the legend's own aura or magicules.
     */
    public static final class Mind {
        public static final int NONE = 0, FLASH = 1, RADIANCE = 2, ORBS = 3, QUAKE = 4;
        public final Legend legend;
        UUID duel;
        int duelAt, blows;
        float duelHealth;
        int move, wind = -1, cool = 60, blink = 100;
        Vec3d aim;
        final List<Vec3d> orbs = new ArrayList<>();
        private final Map<UUID, Long> tea = new HashMap<>();

        public Mind(Legend legend) {
            this.legend = legend;
        }

        /** Whether it goes after raiders and monsters of its own accord. */
        boolean hunts() {
            return legend == Legend.SAINT || legend == Legend.HERO;
        }

        public boolean duelling(Entity e) {
            return duel != null && e != null && duel.equals(e.getUuid());
        }

        public int move() {
            return wind >= 0 ? move : NONE;
        }

        private static boolean pay(FolkEntity f, double amount, boolean aura) {
            return !Tensura.powers() || (aura ? Tensura.exert(f, amount) : Tensura.draw(f, amount));
        }

        private boolean victim(FolkEntity f, Entity e) {
            return e != f && e instanceof LivingEntity l && l.isAlive() && (e == f.getTarget() || hunts() && e instanceof MobEntity && !(e instanceof FolkEntity) && f.enemy(l));
        }

        // -- meeting a player --

        void talk(FolkEntity f, ServerPlayerEntity p) {
            WorldState state = WorldState.of(p.getServer());
            State st = Legends.of(state, legend);
            if (st.met.add(p.getUuid())) {
                p.sendMessage(Text.literal("✦ You have met " + legend.name + ", " + legend.title + ".").formatted(Formatting.GOLD), false);
                state.markDirty();
            }
            if (duel != null) {
                f.say(p, duelling(p) ? "Less talk." : "Not now.");
                return;
            }
            boolean has = st.boon.contains(p.getUuid());
            switch (legend) {
                case SAINT -> {
                    if (p.isSneaking()) {
                        challenge(f, p, "Then come. Land " + SAINT_BLOWS + " clean blows on me before I put you on your back. I will not kill you.");
                    } else {
                        f.voice("greet");
                        f.say(p, has ? "You again. The road agrees with you. Sneak and ask, if you want another lesson."
                                : "I have walked every road in these lands and met few worth teaching. Sneak and ask, if you think you are one.");
                    }
                }
                case SOVEREIGN -> {
                    if (p.isSneaking()) {
                        challenge(f, p, "You ask ME? ...Very well. Wound me, truly wound me, and I will remember your name. I will not hold back.");
                    } else {
                        f.voice("greet");
                        f.say(p, has ? "Ah. The one who drew my blood. Walk on; I am in a pleasant mood."
                                : "Kingdoms rise and fall like grass. I walk, and I watch. Sneak and ask, if you would test yourself against me... it may be the last thing you do.");
                    }
                }
                case HERO -> {
                    f.voice("greet");
                    int n = st.deed.getOrDefault(p.getUuid(), 0);
                    f.say(p, has ? "Good to see you standing. The roads are a little safer for the two of us."
                            : "Wherever the Horde raids or monsters gather, I go. Fight at my side: I will know what you are made of soon enough. (" + n + " of " + HERO_KILLS + ")");
                }
                case SAGE -> {
                    Item crystal = Tensura.item("medium_quality_magic_crystal", 1, new ItemStack(Items.AMETHYST_SHARD)).getItem();
                    ItemStack held = p.getMainHandStack();
                    if (!has && held.isOf(crystal) && held.getCount() >= SAGE_CRYSTALS) {
                        held.decrement(SAGE_CRYSTALS);
                        f.shout("boon");
                        f.say(p, "Good clear stones. Sit. Listen. This took me four hundred years to learn, and you shall have it in an afternoon.");
                        boon(p, legend, f);
                        return;
                    }
                    f.voice("greet");
                    long now = f.getWorld().getTime();
                    if (state.standing(p, Faction.EVERGROVE) >= 0 && now - tea.getOrDefault(p.getUuid(), -24000L) >= 24000) {
                        tea.put(p.getUuid(), now);
                        p.heal(20);
                        boolean whole = Tensura.restore(p, 1);
                        f.say(p, "Drink. It is only tea... mostly." + (whole ? " (Your magicules and aura are whole again.)" : ""));
                    } else {
                        f.say(p, has ? "Back again? The kettle is always on." : "Bring me " + SAGE_CRYSTALS + " " + new ItemStack(crystal).getName().getString()
                                + (SAGE_CRYSTALS > 1 ? "s" : "") + ", held in your hand, and I will teach you something worth more than they are.");
                    }
                }
                case SMITH -> {
                    f.voice("greet");
                    if (state.standing(p, Faction.IRONHOLD) < LivingWorld.settings().noTradeBelow) {
                        f.say(p, "I know what you have done in these halls. Out.");
                    } else if (p.isSneaking() || f.getOffers().isEmpty()) {
                        f.say(p, "Bring me the metal and the gold and I will make you a blade kings would kill for. One of each a day: good work is not hurried.");
                    } else {
                        f.setCustomer(p);
                        f.sendOffers(p, f.getDisplayName(), 1);
                    }
                }
                default -> { }
            }
        }

        private void challenge(FolkEntity f, ServerPlayerEntity p, String terms) {
            if (p.isCreative()) {
                f.say(p, "(Not in creative mode: there would be nothing to learn.)");
                return;
            }
            duel = p.getUuid();
            duelAt = f.age;
            blows = 0;
            duelHealth = f.getHealth();
            cool = 50;
            blink = 60;
            f.shout("alert");
            f.say(p, terms);
            f.setTarget(p);
        }

        static final int WON = 0, LOST = 1, DRAWN = 2;

        void endDuel(FolkEntity f, ServerPlayerEntity p, int how) {
            duel = null;
            wind = -1;
            orbs.clear();
            f.setTarget(null);
            f.setAttacker(null);
            f.safeUntil = f.age + 100;
            f.setHealth(Math.max(f.getHealth(), duelHealth));
            if (p == null) {
                return;
            }
            State st = Legends.of(WorldState.of(p.getServer()), legend);
            if (how == WON) {
                f.shout("boon");
                if (st.boon.contains(p.getUuid())) {
                    f.say(p, legend == Legend.SAINT ? "Better than last time. Keep walking." : "Again you surprise me. Go.");
                } else {
                    f.say(p, legend == Legend.SAINT ? "There. That last one, I felt. Take this: it is the first thing my own teacher gave me."
                            : "Ha! Blood. Mine. How long has it been... You have earned a gift, little one. Use it to grow more interesting.");
                    boon(p, legend, f);
                }
            } else if (how == LOST) {
                f.shout("win");
                f.say(p, legend == Legend.SAINT ? "Enough. You are brave, and you are not ready. Come again." : "As I thought.");
            } else {
                f.say(p, legend == Legend.SAINT ? "We will leave it there." : "You bore me. Begone.");
            }
        }

        // -- blows --

        /** Its own blade in a lesson: the sword saint never strikes a pupil down, she ends the lesson instead. Null: strike as anybody would. */
        Boolean strike(FolkEntity f, Entity target) {
            if (legend == Legend.SAINT && duelling(target) && target instanceof ServerPlayerEntity p) {
                if (p.getHealth() <= 8) {
                    endDuel(f, p, LOST);
                    return false;
                }
                f.swingHand(net.minecraft.util.Hand.MAIN_HAND);
                return p.damage(f.getDamageSources().mobAttack(f), Math.min((float) f.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE), p.getHealth() - 2));
            }
            return null;
        }

        private void harm(FolkEntity f, LivingEntity e, float amount, boolean magic) {
            if (legend == Legend.SAINT && duelling(e)) {
                if (e.getHealth() <= 8) {
                    return;   // (the lesson ends at her next blow)
                }
                amount = Math.min(amount, e.getHealth() - 2);
            }
            e.damage(magic ? f.getDamageSources().indirectMagic(f, f) : f.getDamageSources().mobAttack(f), amount);
        }

        /** What a blow against it comes to: null if it comes to nothing (turned aside, or the blow that would have been its last). */
        Float hurt(FolkEntity f, DamageSource source, float amount) {
            if (source.isOf(DamageTypes.GENERIC_KILL) || source.isOf(DamageTypes.OUT_OF_WORLD) || !(f.getWorld() instanceof ServerWorld world)) {
                return amount;
            }
            Entity by = source.getAttacker();
            if (legend == Legend.SAINT && by != null && wind < 0 && f.age >= f.safeUntil) {
                Vec3d to = by.getPos().subtract(f.getPos()).multiply(1, 0, 1);
                if (to.lengthSquared() > 0.01 && to.normalize().dotProduct(f.getRotationVec(1f).multiply(1, 0, 1).normalize()) > 0.3 && f.getRandom().nextFloat() < 0.4f && pay(f, 100, true)) {
                    // She turns a blow from the front aside, two times in five: come at her from the side, or as she finishes a cut.
                    sound(world, f, "saint_parry", SoundEvents.ITEM_SHIELD_BLOCK, 1f, 1.3f);
                    world.spawnParticles(ParticleTypes.CRIT, f.getX() + to.normalize().x * 0.6, f.getBodyY(0.6), f.getZ() + to.normalize().z * 0.6, 8, 0.1, 0.2, 0.1, 0.2);
                    return null;
                }
            }
            if (duelling(by) && by instanceof ServerPlayerEntity p && amount >= 1) {
                blows++;
                if (legend == Legend.SAINT) {
                    p.sendMessage(Text.literal("Clean blow: " + blows + " of " + SAINT_BLOWS).formatted(Formatting.GOLD), true);
                    if (blows >= SAINT_BLOWS) {
                        endDuel(f, p, WON);
                        return null;
                    }
                }
            }
            if (amount >= f.getHealth()) {
                ServerPlayerEntity p = by instanceof ServerPlayerEntity sp ? sp : null;
                if (duelling(by)) {
                    endDuel(f, p, WON);
                } else {
                    defeated(f, p);
                }
                return null;
            }
            return amount;
        }

        // -- each tick --

        public void tick(FolkEntity f) {
            if (!(f.getWorld() instanceof ServerWorld world)) {
                return;
            }
            if (duel != null) {
                ServerPlayerEntity rival = world.getServer().getPlayerManager().getPlayer(duel);
                if (rival == null || rival.getWorld() != world || rival.isSpectator() || rival.squaredDistanceTo(f) > 48 * 48) {
                    endDuel(f, rival, DRAWN);
                } else if (!rival.isAlive()) {
                    endDuel(f, rival, LOST);
                } else if (legend == Legend.SOVEREIGN && duelHealth - f.getHealth() >= SOVEREIGN_WOUND) {
                    endDuel(f, rival, WON);
                } else if (f.age - duelAt > 20 * 150) {
                    endDuel(f, rival, DRAWN);
                } else if (f.getTarget() != rival) {
                    f.setTarget(rival);
                }
            }
            LivingEntity target = f.getTarget();
            if (target == null || !target.isAlive()) {
                wind = -1;
                orbs.clear();
                return;
            }
            if (wind >= 0) {
                wound(f, world, target);
                return;
            }
            cool--;
            double d = f.distanceTo(target);
            switch (legend) {
                case SAINT -> {
                    if (cool <= 0 && d > 2.5 && d < 14 && pay(f, 300, true)) {
                        begin(f, FLASH, 14);
                        aim = target.getPos();
                        sound(world, f, "saint_flash", SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.4f, 1f);
                    }
                }
                case HERO -> {
                    if (cool <= 0 && d < 6 && pay(f, 1500, false)) {
                        begin(f, RADIANCE, 20);
                        f.shout("alert");
                        sound(world, f, "hero_radiance", SoundEvents.BLOCK_BEACON_ACTIVATE, 1.6f, 1.2f);
                    }
                }
                case SOVEREIGN -> {
                    if (f.age % 20 == 0 && d < 8) {
                        // His presence: whoever stands against him is slowed, and beside Tensura their aura drains away (never the last of it).
                        target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 0, true, false));
                        Tensura.exert(target, Tensura.maxAura(target) * 0.02);
                    }
                    if (--blink <= 0 && d > 4 && d < 24) {
                        blink = 140;
                        Vec3d behind = target.getPos().subtract(target.getRotationVec(1f).multiply(1, 0, 1).normalize().multiply(2));
                        if (world.isSpaceEmpty(f, f.getBoundingBox().offset(behind.subtract(f.getPos())))) {
                            world.spawnParticles(ParticleTypes.PORTAL, f.getX(), f.getBodyY(0.5), f.getZ(), 40, 0.3, 0.8, 0.3, 0.4);
                            f.requestTeleport(behind.x, behind.y, behind.z);
                            world.spawnParticles(ParticleTypes.LARGE_SMOKE, behind.x, behind.y + 1, behind.z, 20, 0.3, 0.8, 0.3, 0.02);
                            sound(world, f, "sovereign_blink", SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1f, 0.7f);
                        }
                    } else if (cool <= 0 && d < 20 && pay(f, 3000, false)) {
                        begin(f, ORBS, 26);
                        orbs.clear();
                        orbs.add(target.getPos());
                        for (int i = 0; i < 2; i++) {
                            orbs.add(target.getPos().add((f.getRandom().nextDouble() - 0.5) * 9, 0, (f.getRandom().nextDouble() - 0.5) * 9));
                        }
                        sound(world, f, "sovereign_orb", SoundEvents.ENTITY_WITHER_AMBIENT, 1.4f, 0.8f);
                    }
                }
                case SMITH -> {
                    if (cool <= 0 && d < 3.5 && pay(f, 300, true)) {
                        begin(f, QUAKE, 16);
                        world.playSound(null, f.getX(), f.getY(), f.getZ(), SoundEvents.BLOCK_ANVIL_PLACE, SoundCategory.NEUTRAL, 1f, 0.6f);
                    }
                }
                default -> { }
            }
        }

        private void begin(FolkEntity f, int what, int ticks) {
            move = what;
            wind = ticks;
            f.getNavigation().stop();
        }

        private static void ring(ServerWorld world, net.minecraft.particle.ParticleEffect what, Vec3d at, double radius, int points) {
            for (int i = 0; i < points; i++) {
                double a = Math.PI * 2 * i / points;
                world.spawnParticles(what, at.x + Math.cos(a) * radius, at.y + 0.15, at.z + Math.sin(a) * radius, 1, 0, 0, 0, 0);
            }
        }

        /** A feat being wound up, and landing when the count runs out. */
        private void wound(FolkEntity f, ServerWorld world, LivingEntity target) {
            wind--;
            f.getNavigation().stop();
            switch (move) {
                case FLASH -> {
                    Vec3d from = f.getPos(), line = aim.subtract(from).multiply(1, 0, 1);
                    double len = Math.max(0.1, line.length());
                    Vec3d dir = line.multiply(1 / len);
                    f.getLookControl().lookAt(aim.x, aim.y + 1, aim.z);
                    if (wind % 3 == 0) {   // the cut is shown along the ground before she makes it: step off the line
                        for (double t = 1; t < len + 2; t += 1.2) {
                            world.spawnParticles(ParticleTypes.CRIT, from.x + dir.x * t, from.y + 0.3, from.z + dir.z * t, 1, 0, 0, 0, 0);
                        }
                    }
                    if (wind == 0) {
                        Vec3d end = aim.add(dir.multiply(2));
                        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, new Box(from, end).expand(1.8, 2, 1.8), e -> victim(f, e))) {
                            Vec3d rel = e.getPos().subtract(from);
                            double along = rel.x * dir.x + rel.z * dir.z, off = Math.abs(rel.x * dir.z - rel.z * dir.x);
                            if (along > -0.5 && along < len + 2.5 && off < 1.6) {
                                harm(f, e, (float) f.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * 1.4f, false);
                                world.spawnParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getBodyY(0.6), e.getZ(), 2, 0.3, 0.2, 0.3, 0);
                            }
                        }
                        Vec3d to = world.isSpaceEmpty(f, f.getBoundingBox().offset(end.subtract(from))) ? end : aim.subtract(dir);
                        if (world.isSpaceEmpty(f, f.getBoundingBox().offset(to.subtract(from)))) {
                            f.requestTeleport(to.x, to.y, to.z);
                        }
                        world.spawnParticles(ParticleTypes.CLOUD, from.x, from.y + 0.2, from.z, 10, 0.2, 0.1, 0.2, 0.02);
                        cool = 110;
                    }
                }
                case RADIANCE -> {
                    if (wind % 2 == 0) {
                        ring(world, ParticleTypes.END_ROD, f.getPos(), 6.0 * (20 - wind) / 20, 28);
                    }
                    if (wind == 0) {
                        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, f.getBoundingBox().expand(8, 3, 8), e -> e != f && e.isAlive())) {
                            if (victim(f, e)) {
                                if (e.squaredDistanceTo(f) < 36) {
                                    harm(f, e, 18, true);
                                }
                            } else if (e instanceof ServerPlayerEntity || e instanceof FolkEntity) {
                                e.heal(8);   // and those he stands with are mended
                            }
                        }
                        world.spawnParticles(ParticleTypes.FLASH, f.getX(), f.getBodyY(0.6), f.getZ(), 1, 0, 0, 0, 0);
                        world.spawnParticles(ParticleTypes.END_ROD, f.getX(), f.getBodyY(0.6), f.getZ(), 60, 2.5, 0.6, 2.5, 0.05);
                        cool = 160;
                    }
                }
                case ORBS -> {
                    f.getLookControl().lookAt(target, 30, 30);
                    if (wind % 2 == 0) {
                        for (Vec3d orb : orbs) {   // the ground is marked before it bursts: get out of the ring
                            ring(world, ParticleTypes.WITCH, orb, 2.6, 14);
                        }
                    }
                    if (wind == 0) {
                        for (Vec3d orb : orbs) {
                            for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, new Box(orb.x - 2.6, orb.y - 2, orb.z - 2.6, orb.x + 2.6, orb.y + 3, orb.z + 2.6), e -> victim(f, e))) {
                                if ((e.getX() - orb.x) * (e.getX() - orb.x) + (e.getZ() - orb.z) * (e.getZ() - orb.z) < 2.6 * 2.6) {
                                    harm(f, e, 22, true);
                                }
                            }
                            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, orb.x, orb.y + 0.6, orb.z, 40, 1.0, 0.8, 1.0, 0.03);
                            world.spawnParticles(ParticleTypes.SQUID_INK, orb.x, orb.y + 0.6, orb.z, 20, 0.9, 0.6, 0.9, 0.02);
                        }
                        world.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.NEUTRAL, 0.8f, 0.6f);
                        orbs.clear();
                        cool = 90;
                    }
                }
                case QUAKE -> {
                    if (wind % 4 == 0) {
                        ring(world, ParticleTypes.CRIT, f.getPos(), 3.8, 20);
                    }
                    if (wind == 0) {
                        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, f.getBoundingBox().expand(3.8, 1.5, 3.8), e -> victim(f, e))) {
                            harm(f, e, 16, false);
                            e.addVelocity(0, 0.6, 0);
                            e.velocityModified = true;
                        }
                        world.spawnParticles(ParticleTypes.CLOUD, f.getX(), f.getY() + 0.1, f.getZ(), 40, 2.0, 0.1, 2.0, 0.05);
                        world.playSound(null, f.getX(), f.getY(), f.getZ(), SoundEvents.BLOCK_ANVIL_LAND, SoundCategory.NEUTRAL, 1.2f, 0.5f);
                        cool = 100;
                    }
                }
                default -> wind = -1;
            }
        }
    }
}
