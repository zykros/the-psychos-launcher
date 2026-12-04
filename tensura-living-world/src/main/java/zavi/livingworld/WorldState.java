package zavi.livingworld;

import net.minecraft.entity.LivingEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the world remembers, kept in the overworld's data/living_world.dat:
 * how the nations stand with one another and how strong and rich each is,
 * each player's standing with each nation, every war camp met so far and
 * what has become of it, and the latest news. Once a game day the world
 * moves on by itself (see day): camps grow or regroup, other adventurers
 * take work, nations make and break agreements.
 */
public class WorldState extends PersistentState {
    public static final int F = Faction.values().length;

    /** A war camp: where its drum stands, and how it fares. */
    public static final class Camp {
        public static final int ACTIVE = 0, BROKEN = 1, CLEARED = 2;
        public int status, strength = 6;
        public long brokenDay;
        public boolean drum = true;
    }

    final int[][] relations = new int[F][F];
    final int[] strength = new int[F], wealth = new int[F];
    final Map<UUID, int[]> standing = new HashMap<>();
    public final Map<Long, Camp> camps = new HashMap<>();
    public final Map<UUID, Guild.Member> members = new HashMap<>();
    public final Map<Long, Guild.Board> boards = new HashMap<>();
    public final List<String> news = new ArrayList<>();
    /** The places of the nations a player has come near or the world has heard of, the roads between them, and who is on those roads. */
    public final Map<Long, Roads.Place> places = new java.util.LinkedHashMap<>();
    public final List<Roads.Road> roads = new ArrayList<>();
    public final List<Travel.Party> parties = new ArrayList<>();
    /** Who is at war with whom, and which places have an army before them (see War). */
    public final List<War.Conflict> wars = new ArrayList<>();
    public final List<War.Siege> sieges = new ArrayList<>();
    /** The legends: where each is, and what each player is to it (see Legends). */
    public final Legends.State[] legends = Legends.fresh();
    /** Monster territories by their cell, and the cells found to hold none. */
    public final Map<Long, Ecology.Territory> territories = new java.util.LinkedHashMap<>();
    public final java.util.Set<Long> barren = new java.util.HashSet<>();
    /** The Labyrinth and the dungeons: who has been how deep, and what state each floor is in. */
    public final Labyrinth.Data labyrinth = new Labyrinth.Data();
    /** Which roads cross each chunk (worked out from the roads, not kept). */
    final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<List<Roads.Road>> roadChunks = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    int lastId;
    public long day = -1;

    static final Type<WorldState> TYPE = new Type<>(WorldState::new, WorldState::read, null);

    WorldState() {
        for (Faction a : Faction.values()) {
            for (Faction b : Faction.values()) {
                relations[a.ordinal()][b.ordinal()] = Faction.startingRelation(a, b);
            }
            strength[a.ordinal()] = a == Faction.HORDE ? 40 : a == Faction.VALEMONT || a == Faction.FANGMARCH ? 80 : a == Faction.SOLENNE ? 75 : 60;
            wealth[a.ordinal()] = a == Faction.HORDE ? 5 : a == Faction.BRIGHTMOOR || a == Faction.IRONHOLD || a == Faction.VALEMONT ? 70 : a == Faction.FANGMARCH ? 35 : 50;
        }
    }

    public static WorldState of(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(TYPE, "living_world");
    }

    // ---- the nations with one another ----

    public int relation(Faction a, Faction b) {
        return relations[a.ordinal()][b.ordinal()];
    }

    public void shift(Faction a, Faction b, int by) {
        if (a != b) {
            int now = Math.max(-100, Math.min(100, relations[a.ordinal()][b.ordinal()] + by));
            relations[a.ordinal()][b.ordinal()] = relations[b.ordinal()][a.ordinal()] = now;
            markDirty();
        }
    }

    public int strength(Faction f) {
        return strength[f.ordinal()];
    }

    public int wealth(Faction f) {
        return wealth[f.ordinal()];
    }

    public void grow(Faction f, int might, int gold) {
        strength[f.ordinal()] = Math.max(0, Math.min(100, strength[f.ordinal()] + might));
        wealth[f.ordinal()] = Math.max(0, Math.min(100, wealth[f.ordinal()] + gold));
        markDirty();
    }

    // ---- a player with the nations ----

    /** Where a newcomer starts with every nation: nobody knows them, but everybody can see what race they are (see Faction.welcome). */
    static int[] newcomer(String race) {
        int[] s = new int[F];
        for (Faction f : Faction.values()) {
            s[f.ordinal()] = f.welcome(race);
        }
        return s;
    }

    private int[] of(ServerPlayerEntity player) {
        int[] s = standing.get(player.getUuid());
        if (s == null || s.length < F) {   // new to the world, or known from before there were so many nations: the new ones judge by race
            int[] fresh = newcomer(Tensura.race(player));
            if (s != null) {
                System.arraycopy(s, 0, fresh, 0, s.length);
            }
            standing.put(player.getUuid(), s = fresh);
            markDirty();
        }
        return s;
    }

    public int standing(ServerPlayerEntity player, Faction f) {
        return of(player)[f.ordinal()];
    }

    /** Moves a player's standing with a nation, and tells them why. Its friends and enemies hear of it too, a third as loudly. */
    public void esteem(ServerPlayerEntity player, Faction f, int by, String why) {
        if (by == 0 || f == Faction.HORDE) {
            return;
        }
        int[] s = of(player);
        int before = s[f.ordinal()];
        s[f.ordinal()] = Math.max(-100, Math.min(100, before + by));
        for (Faction other : Faction.values()) {
            if (other != f && other != Faction.HORDE && Math.abs(by) >= 6) {
                int rel = relation(f, other);
                int echo = rel >= 25 ? by / 3 : rel <= -36 ? -by / 3 : 0;
                s[other.ordinal()] = Math.max(-100, Math.min(100, s[other.ordinal()] + echo));
            }
        }
        markDirty();
        String was = Faction.standing(before), is = Faction.standing(s[f.ordinal()]);
        player.sendMessage(Text.literal(f.title + ": " + (by > 0 ? "+" : "") + by + " (" + why + ")" + (was.equals(is) ? "" : ". You are now: " + is))
                .formatted(by > 0 ? Formatting.GREEN : Formatting.RED), !was.equals(is) ? false : true);
    }

    // ---- roads ----

    void index(Roads.Road road) {
        for (long chunk : road.chunks.keySet()) {
            roadChunks.computeIfAbsent(chunk, k -> new ArrayList<>()).add(road);
        }
    }

    public Roads.Road road(int id) {
        for (Roads.Road r : roads) {
            if (r.id == id) {
                return r;
            }
        }
        return null;
    }

    // ---- war camps ----

    public Camp camp(BlockPos drum) {
        return camps.computeIfAbsent(drum.asLong(), k -> {
            markDirty();
            return new Camp();
        });
    }

    public Camp campIfKnown(long drum) {
        return camps.get(drum);
    }

    /** The nearest camp still under a chief, within reach of a spot; null if none is known. */
    public BlockPos nearestActiveCamp(BlockPos from, int reach) {
        BlockPos best = null;
        double bestD = (double) reach * reach;
        for (Map.Entry<Long, Camp> e : camps.entrySet()) {
            if (e.getValue().status == Camp.ACTIVE) {
                BlockPos p = BlockPos.fromLong(e.getKey());
                double d = p.getSquaredDistance(from);
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
        }
        return best;
    }

    /** A camp's chief is dead: by a player's hand (who is thanked for it), or a rival party's (player null). */
    public void chiefSlain(MinecraftServer server, BlockPos drum, ServerPlayerEntity by) {
        Camp camp = camp(drum);
        if (camp.status != Camp.ACTIVE) {
            return;
        }
        camp.status = camp.drum ? Camp.BROKEN : Camp.CLEARED;
        camp.brokenDay = day;
        grow(Faction.HORDE, -4, 0);
        tell(server, "The war camp near " + drum.getX() + ", " + drum.getZ() + " has lost its chief" + (by == null ? " to a party of adventurers." : " to " + by.getName().getString() + ".")
                + (camp.drum ? " Its drum still stands: the Horde will be back." : " The Horde will not return there."));
        if (by != null) {
            esteem(by, Faction.BRIGHTMOOR, 8, "a war camp broken");
            esteem(by, Faction.FEDERATION, 6, "a war camp broken");
            esteem(by, Faction.IRONHOLD, 4, "a war camp broken");
            esteem(by, Faction.FANGMARCH, 5, "a war camp broken");
            esteem(by, Faction.VALEMONT, 4, "a war camp broken");
            esteem(by, Faction.SOLENNE, 4, "a war camp broken");
            esteem(by, Faction.EVERGROVE, 3, "a war camp broken");
        }
    }

    /** A camp's drum is broken: no more raiders will gather to it. */
    public void drumBroken(MinecraftServer server, BlockPos drum, ServerPlayerEntity by) {
        Camp camp = camp(drum);
        camp.drum = false;
        if (camp.status == Camp.BROKEN) {
            camp.status = Camp.CLEARED;
            tell(server, "The war drum near " + drum.getX() + ", " + drum.getZ() + " is silent for good.");
            if (by != null) {
                esteem(by, Faction.BRIGHTMOOR, 4, "a war drum silenced");
            }
        }
        markDirty();
    }

    // ---- news, and the turning of the days ----

    public void tell(MinecraftServer server, String what) {
        news.add(what);
        while (news.size() > 12) {
            news.remove(0);
        }
        markDirty();
        if (LivingWorld.settings().tellNews) {
            server.getPlayerManager().broadcast(Text.literal("✦ " + what).formatted(Formatting.GRAY, Formatting.ITALIC), false);
        }
    }

    /** Called every tick; does its work once each game day. */
    public static void tick(MinecraftServer server) {
        long today = server.getOverworld().getTimeOfDay() / 24000;
        WorldState state = of(server);
        if (state.day < 0) {
            state.day = today;
            state.markDirty();
        } else if (today > state.day) {
            state.day = today;
            state.day(server, server.getOverworld().getRandom());
        }
    }

    /** One day passes for the world, whether or not anyone is watching. */
    public void day(MinecraftServer server, Random random) {
        Settings settings = LivingWorld.settings();
        for (Map.Entry<Long, Camp> e : camps.entrySet()) {
            Camp camp = e.getValue();
            BlockPos at = BlockPos.fromLong(e.getKey());
            if (camp.status == Camp.ACTIVE) {
                if (random.nextInt(3) == 0 && camp.strength < settings.campMostRaiders) {
                    camp.strength++;   // left alone, a camp gathers more raiders
                }
                // Other adventurers hunt chiefs too. Half of them come back.
                if (random.nextDouble() < settings.rivalPartyChance / 2) {
                    if (random.nextBoolean()) {
                        chiefSlain(server, at, null);
                    } else {
                        camp.strength = Math.min(settings.campMostRaiders, camp.strength + 1);
                        tell(server, "A party sent against the war camp near " + at.getX() + ", " + at.getZ() + " has not come back.");
                    }
                }
            } else if (camp.status == Camp.BROKEN && settings.campReturnDays > 0 && day - camp.brokenDay >= settings.campReturnDays) {
                camp.status = Camp.ACTIVE;
                camp.strength = 5;
                grow(Faction.HORDE, 3, 0);
                tell(server, "A new chief has risen in the war camp near " + at.getX() + ", " + at.getZ() + ".");
            }
        }
        Guild.day(this, random);
        War.day(server, this, random);
        Legends.day(server, this, random);
        Ecology.day(server, this, random);
        if (random.nextDouble() < settings.worldEventChance) {
            event(server, random);
        }
        markDirty();
    }

    /** Something between two nations: trade draws them together, an incident pushes them apart. Who gains is theirs, not the player's. */
    void event(MinecraftServer server, Random random) {
        Faction[] all = Faction.NATIONS;
        Faction a = all[random.nextInt(all.length)], b = all[random.nextInt(all.length)];
        if (a == b) {
            grow(a, random.nextInt(5) - 2, random.nextInt(7) - 3);   // a good or a bad harvest
            return;
        }
        int rel = relation(a, b);
        // Nations that already trust each other mostly grow closer; those that do not, mostly quarrel.
        boolean good = random.nextInt(100) < 50 + rel / 2;
        if (good) {
            shift(a, b, 3 + random.nextInt(4));
            grow(a, 0, 2);
            grow(b, 0, 2);
            tell(server, pick(random, "Caravans are running between the %s and the %s.", "Envoys of the %s have been received by the %s.",
                    "The %s and the %s have agreed new terms of trade.").formatted(a.title, b.title));
        } else {
            shift(a, b, -(3 + random.nextInt(5)));
            grow(a, 1, -1);
            grow(b, 1, -1);
            tell(server, pick(random, "There has been an incident on the border between the %s and the %s.", "The %s has turned back merchants of the %s.",
                    "Hard words have passed between the %s and the %s.").formatted(a.title, b.title));
        }
        String before = Faction.word(rel), after = Faction.word(relation(a, b));
        if (!before.equals(after)) {
            tell(server, "The " + a.title + " and the " + b.title + " now stand: " + after + ".");
        }
    }

    static String pick(Random random, String... lines) {
        return lines[random.nextInt(lines.length)];
    }

    /** What something slain was worth, for the guild's books. */
    public static double worth(LivingEntity dead) {
        return Tensura.threat(dead);
    }

    // ---- kept with the world ----

    public static WorldState readForTest(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        return read(nbt, lookup);
    }

    static WorldState read(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        WorldState s = new WorldState();
        s.day = nbt.contains("day") ? nbt.getLong("day") : -1;
        int[] rel = nbt.getIntArray("relations"), might = nbt.getIntArray("strength"), gold = nbt.getIntArray("wealth");
        // A world from before a nation was added has shorter lists: what it knew is kept, and the new nations start as a new world's do.
        int was = might.length;
        if (was > 0 && was <= F && rel.length == was * was && gold.length == was) {
            for (int i = 0; i < was * was; i++) {
                s.relations[i / was][i % was] = rel[i];
            }
            System.arraycopy(might, 0, s.strength, 0, was);
            System.arraycopy(gold, 0, s.wealth, 0, was);
        }
        NbtCompound standing = nbt.getCompound("standing");
        for (String key : standing.getKeys()) {
            int[] v = standing.getIntArray(key);
            if (v.length > 0 && v.length <= F) {
                try {
                    s.standing.put(UUID.fromString(key), v);
                } catch (IllegalArgumentException ignored) {
                    // not a player's entry
                }
            }
        }
        NbtList camps = nbt.getList("camps", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < camps.size(); i++) {
            NbtCompound c = camps.getCompound(i);
            Camp camp = new Camp();
            camp.status = c.getInt("status");
            camp.strength = c.getInt("strength");
            camp.brokenDay = c.getLong("brokenDay");
            camp.drum = c.getBoolean("drum");
            s.camps.put(c.getLong("at"), camp);
        }
        NbtList news = nbt.getList("news", NbtElement.STRING_TYPE);
        for (int i = 0; i < news.size(); i++) {
            s.news.add(news.getString(i));
        }
        Guild.read(s, nbt.getCompound("guild"));
        Roads.read(s, nbt.getCompound("roads"));
        Travel.read(s, nbt.getList("travellers", Travel.listType()));
        War.read(s, nbt.getCompound("war"));
        Legends.read(s, nbt.getCompound("legends"));
        Ecology.read(s, nbt.getCompound("ecology"));
        Labyrinth.read(s, nbt.getCompound("labyrinth"));
        return s;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) {
        nbt.putLong("day", day);
        int[] rel = new int[F * F];
        for (int i = 0; i < F * F; i++) {
            rel[i] = relations[i / F][i % F];
        }
        nbt.putIntArray("relations", rel);
        nbt.putIntArray("strength", strength);
        nbt.putIntArray("wealth", wealth);
        NbtCompound st = new NbtCompound();
        standing.forEach((id, v) -> st.putIntArray(id.toString(), v));
        nbt.put("standing", st);
        NbtList list = new NbtList();
        camps.forEach((at, camp) -> {
            NbtCompound c = new NbtCompound();
            c.putLong("at", at);
            c.putInt("status", camp.status);
            c.putInt("strength", camp.strength);
            c.putLong("brokenDay", camp.brokenDay);
            c.putBoolean("drum", camp.drum);
            list.add(c);
        });
        nbt.put("camps", list);
        NbtList told = new NbtList();
        news.forEach(n -> told.add(NbtString.of(n)));
        nbt.put("news", told);
        nbt.put("guild", Guild.write(this));
        nbt.put("roads", Roads.write(this));
        nbt.put("travellers", Travel.write(this));
        nbt.put("war", War.write(this));
        nbt.put("legends", Legends.write(this));
        nbt.put("ecology", Ecology.write(this));
        nbt.put("labyrinth", Labyrinth.write(this));
        return nbt;
    }
}
