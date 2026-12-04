package zavi.livingworld;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Adventurers' Guild. A player joins at a guild board, takes one piece
 * of work at a time from what the board offers that day, and is paid at
 * any board. The work comes from the world as it is: a hunt is only
 * offered for creatures this server really has, and a camp is only posted
 * while it really stands. Other parties take work too: some of each day's
 * notices are already gone by the time a player reads them.
 *
 * Rank runs from F to Special S. It takes guild points (from finished
 * work) and proof: the strongest foe the member has ever slain, measured
 * in Tensura's EP. Points alone make nobody an A rank.
 */
public final class Guild {
    public static final String[] RANKS = {"F", "E", "D", "C", "B", "A", "Special A", "S", "Special S"};
    static final int[] PAY = {40, 80, 160, 320, 800, 2000, 6000, 20000, 60000};
    static final int[] POINTS = {2, 4, 7, 12, 20, 35, 60, 100, 160};
    public static final int HUNT = 0, CAMP = 1, GATHER = 2;

    public static final class Quest {
        public int kind, need, rank;
        public String title = "", target = "";   // target: creature ids or an item id, separated by commas
        public long camp;
        public boolean rival;                     // another party took it before any player read the board

        NbtCompound write() {
            NbtCompound n = new NbtCompound();
            n.putInt("kind", kind);
            n.putInt("need", need);
            n.putInt("rank", rank);
            n.putString("title", title);
            n.putString("target", target);
            n.putLong("camp", camp);
            n.putBoolean("rival", rival);
            return n;
        }

        static Quest read(NbtCompound n) {
            Quest q = new Quest();
            q.kind = n.getInt("kind");
            q.need = Math.max(1, n.getInt("need"));
            q.rank = Math.max(0, Math.min(RANKS.length - 1, n.getInt("rank")));
            q.title = n.getString("title");
            q.target = n.getString("target");
            q.camp = n.getLong("camp");
            q.rival = n.getBoolean("rival");
            return q;
        }

        public String task() {
            return switch (kind) {
                case CAMP -> "Slay the chief of the war camp near " + BlockPos.fromLong(camp).getX() + ", " + BlockPos.fromLong(camp).getZ();
                case GATHER -> "Bring " + need + " " + name(target);
                default -> "Slay " + need + " " + name(target.split(",")[0]);
            };
        }
    }

    public static final class Member {
        public boolean joined;
        public int rank, points, progress, done;
        public double bestFoe;
        public Quest quest;
    }

    public static final class Board {
        public long day = -1;
        public final List<Quest> offers = new ArrayList<>();
    }

    private record Work(int kind, String title, int rank, int need, String... targets) {}

    // Every hunt names creatures by id. One is only ever posted if this server has at least one of them, so the
    // list can name Tensura's creatures (ids read from tensura-fabric 2.0.1.3) and the Nether mod's without needing either.
    private static final List<Work> WORK = List.of(
            new Work(HUNT, "Rabbit Season", 0, 6, "tensura:horned_rabbit", "minecraft:rabbit"),
            new Work(HUNT, "The Night Watch", 0, 8, "minecraft:zombie"),
            new Work(HUNT, "Webs on the Road", 0, 6, "minecraft:spider"),
            new Work(GATHER, "Herbs for the Healers", 0, 12, "tensura:hipokute_grass", "minecraft:wheat"),
            new Work(HUNT, "Wolves at the Road", 1, 5, "tensura:direwolf", "minecraft:wolf"),
            new Work(HUNT, "Bone Pickers", 1, 10, "minecraft:skeleton"),
            new Work(HUNT, "Ant Trouble", 1, 6, "tensura:giant_ant"),
            new Work(HUNT, "Bats in the Mine", 1, 5, "tensura:giant_bat"),
            new Work(GATHER, "Iron for the Forge", 1, 16, "minecraft:iron_ingot"),
            new Work(HUNT, "Raiders on the Road", 2, 8, "living_world:orc_grunt"),
            new Work(HUNT, "Black Webs", 2, 5, "tensura:black_spider", "minecraft:cave_spider"),
            new Work(GATHER, "Stones of Power", 2, 4, "tensura:magic_stone", "minecraft:amethyst_shard"),
            new Work(HUNT, "Break the Shield Wall", 3, 5, "living_world:orc_brute"),
            new Work(HUNT, "Hexes in the Night", 3, 4, "living_world:orc_shaman"),
            new Work(HUNT, "Armoured Beasts", 3, 3, "tensura:armorsaurus"),
            new Work(HUNT, "Knights of the Web", 3, 3, "tensura:knight_spider"),
            new Work(HUNT, "A Chief's Head", 4, 1, "living_world:orc_chief"),
            new Work(HUNT, "Tiger Hunt", 4, 2, "tensura:blade_tiger"),
            new Work(HUNT, "The Thousand Legs", 4, 1, "tensura:evil_centipede"),
            new Work(HUNT, "Serpent of the Storm", 5, 1, "tensura:tempest_serpent"),
            new Work(HUNT, "Lesser Evils", 5, 3, "tensura:lesser_daemon", "psycho_nether:greater_demon"),
            new Work(HUNT, "A Lord of Orcs", 6, 1, "tensura:orc_lord", "psycho_nether:arch_demon"),
            new Work(HUNT, "Greater Evils", 6, 1, "tensura:greater_daemon", "psycho_nether:abyss_knight"),
            new Work(HUNT, "The Calamity in the Sky", 7, 1, "tensura:charybdis", "psycho_nether:abyss_dragon"),
            new Work(HUNT, "Disaster", 8, 1, "tensura:orc_disaster", "psycho_nether:calamity_dragon", "minecraft:wither"));

    private static final Map<UUID, Long> lastBoard = new HashMap<>();

    private Guild() {}

    static String name(String id) {
        Identifier i = Identifier.tryParse(id);
        if (i == null) {
            return id;
        }
        if (Registries.ENTITY_TYPE.containsId(i)) {
            return Registries.ENTITY_TYPE.get(i).getName().getString();
        }
        return Registries.ITEM.containsId(i) ? Registries.ITEM.get(i).getName().getString() : id;
    }

    private static boolean known(String id, int kind) {
        Identifier i = Identifier.tryParse(id);
        return i != null && (kind == GATHER ? Registries.ITEM.containsId(i) : Registries.ENTITY_TYPE.containsId(i));
    }

    /** What a board offers on a day: the same for everyone who reads it, and already picked over by other parties. */
    public static List<Quest> offers(WorldState state, BlockPos board, long day, double rivalChance) {
        java.util.Random random = new java.util.Random(board.asLong() * 31 + day);
        List<Quest> offers = new ArrayList<>();
        BlockPos camp = state.nearestActiveCamp(board, 1200);
        if (camp != null) {
            Quest q = new Quest();
            q.kind = CAMP;
            q.title = "Silence the War Camp";
            q.rank = 2;
            q.need = 1;
            q.camp = camp.asLong();
            offers.add(q);
        }
        // Mostly bread-and-butter work, one notice for seasoned members, and now and then one that nobody dares take.
        int[][] bands = {{0, 1}, {0, 2}, {1, 3}, {3, 5}, {5, 8}};
        for (int[] band : bands) {
            List<Quest> fits = new ArrayList<>();
            for (Work w : WORK) {
                if (w.rank < band[0] || w.rank > band[1]) {
                    continue;
                }
                List<String> have = new ArrayList<>();
                for (String t : w.targets) {
                    if (known(t, w.kind)) {
                        have.add(t);
                        if (w.kind == GATHER) {
                            break;   // the first thing this server has is the thing asked for
                        }
                    }
                }
                boolean dup = offers.stream().anyMatch(o -> o.title.equals(w.title));
                if (!have.isEmpty() && !dup) {
                    Quest q = new Quest();
                    q.kind = w.kind;
                    q.title = w.title;
                    q.rank = w.rank;
                    q.need = w.need;
                    q.target = String.join(",", have);
                    fits.add(q);
                }
            }
            if (!fits.isEmpty()) {
                Quest q = fits.get(random.nextInt(fits.size()));
                // Nobody else is queueing up for the calamities, and the first notice is always left for a newcomer.
                q.rival = random.nextDouble() < rivalChance && q.rank <= 4 && band != bands[0];
                offers.add(q);
            }
        }
        return offers;
    }

    static void day(WorldState state, Random random) {
        state.boards.clear();   // yesterday's notices come down
    }

    static Member member(WorldState state, ServerPlayerEntity player) {
        return state.members.computeIfAbsent(player.getUuid(), id -> new Member());
    }

    /** For the tests and the curious. */
    public static Member where(ServerPlayerEntity player) {
        return member(WorldState.of(player.getServer()), player);
    }

    private static MutableText button(String label, String command, String hint, Formatting colour) {
        return Text.literal("[" + label + "]").setStyle(Style.EMPTY.withColor(colour).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal(hint))));
    }

    private static void sound(ServerPlayerEntity player, String name, SoundEvent otherwise) {
        SoundEvent s = Sounds.effect(name);
        player.getWorld().playSound(null, player.getBlockPos(), s != null ? s : otherwise, SoundCategory.PLAYERS, 1f, 1f);
    }

    /** A player reads a board: is paid for finished work, hears how unfinished work stands, and sees the day's notices. */
    public static void read(ServerPlayerEntity player, BlockPos at) {
        WorldState state = WorldState.of(player.getServer());
        Member m = member(state, player);
        lastBoard.put(player.getUuid(), at.asLong());
        if (!m.joined) {
            player.sendMessage(Text.literal("The Adventurers' Guild. ").formatted(Formatting.GOLD).append(Text.literal("Members only: ").formatted(Formatting.YELLOW))
                    .append(button("Join the guild", "/guild join", "Register as an F rank adventurer", Formatting.GREEN)), false);
            return;
        }
        if (m.quest != null) {
            settle(state, m, player);
        }
        Board board = state.boards.computeIfAbsent(at.asLong(), k -> new Board());
        if (board.day != state.day) {
            board.day = state.day;
            board.offers.clear();
            board.offers.addAll(offers(state, at, state.day, LivingWorld.settings().rivalPartyChance));
            state.markDirty();
        }
        player.sendMessage(Text.literal("— Guild board — ").formatted(Formatting.GOLD, Formatting.BOLD)
                .append(Text.literal("You are rank " + RANKS[m.rank] + ", " + m.points + " points.").setStyle(Style.EMPTY.withColor(Formatting.YELLOW).withBold(false))), false);
        if (board.offers.isEmpty()) {
            player.sendMessage(Text.literal("  No work today.").formatted(Formatting.GRAY), false);
        }
        for (int i = 0; i < board.offers.size(); i++) {
            Quest q = board.offers.get(i);
            MutableText line = Text.literal("  [" + RANKS[q.rank] + "] " + q.title + ": " + q.task() + ". Pays " + pay(q) + ". ");
            if (q.rival) {
                line.formatted(Formatting.DARK_GRAY, Formatting.STRIKETHROUGH);
                player.sendMessage(line.append(Text.literal(" taken by another party").setStyle(Style.EMPTY.withStrikethrough(false).withColor(Formatting.DARK_GRAY).withItalic(true))), false);
            } else if (q.rank > m.rank + 1) {
                player.sendMessage(line.formatted(Formatting.GRAY).append(Text.literal("(rank " + RANKS[q.rank - 1] + " or above)").formatted(Formatting.RED)), false);
            } else if (m.quest != null) {
                player.sendMessage(line.formatted(Formatting.GRAY), false);
            } else {
                player.sendMessage(line.formatted(Formatting.WHITE).append(button("Take", "/guild take " + (i + 1), "Take this work", Formatting.GREEN)), false);
            }
        }
        if (m.quest != null) {
            player.sendMessage(Text.literal("  You already have work: " + m.quest.title + ". ").formatted(Formatting.YELLOW)
                    .append(button("Give it up", "/guild abandon", "Hand the work back (costs 2 points)", Formatting.RED)), false);
        }
    }

    static String pay(Quest q) {
        ItemStack coins = Tensura.coins(PAY[q.rank]);
        return coins.getCount() + " " + coins.getName().getString();
    }

    /** Finished work is paid; unfinished work is reported; work that somebody else finished is struck off. */
    private static void settle(WorldState state, Member m, ServerPlayerEntity player) {
        Quest q = m.quest;
        if (q.kind == CAMP && m.progress < 1) {
            WorldState.Camp camp = state.campIfKnown(q.camp);
            if (camp != null && camp.status != WorldState.Camp.ACTIVE) {
                player.sendMessage(Text.literal("That chief is already dead: another party got there first. The notice comes down.").formatted(Formatting.GRAY), false);
                m.quest = null;
                state.markDirty();
                return;
            }
        }
        if (q.kind == GATHER) {
            Item item = Registries.ITEM.get(Identifier.tryParse(q.target));
            m.progress = Math.min(q.need, player.getInventory().count(item));
            if (m.progress >= q.need) {
                player.getInventory().remove(s -> s.isOf(item), q.need, player.playerScreenHandler.getCraftingInput());
            }
        }
        if (m.progress < q.need) {
            player.sendMessage(Text.literal("Your work: " + q.title + " (" + q.task() + "): " + m.progress + " of " + q.need + ".").formatted(Formatting.YELLOW), false);
            return;
        }
        player.getInventory().offerOrDrop(Tensura.coins(PAY[q.rank]));
        player.addExperience(20 + q.rank * 30);
        m.points += POINTS[q.rank];
        m.done++;
        m.quest = null;
        m.progress = 0;
        player.sendMessage(Text.literal("✦ Work done: " + q.title + ". Paid " + pay(q) + ", " + POINTS[q.rank] + " guild points.").formatted(Formatting.GREEN, Formatting.BOLD), false);
        sound(player, "quest_done", SoundEvents.ENTITY_PLAYER_LEVELUP);
        state.esteem(player, Faction.BRIGHTMOOR, 1 + q.rank, "guild work done");
        promote(state, m, player);
        state.markDirty();
    }

    /** Raises a member as far as their points and their proof allow, and says what the next rank still wants. */
    static void promote(WorldState state, Member m, ServerPlayerEntity player) {
        Settings s = LivingWorld.settings();
        while (m.rank < RANKS.length - 1 && m.points >= s.rankPoints[m.rank] && m.bestFoe >= s.rankFoe[m.rank]) {
            m.rank++;
            state.tell(player.getServer(), player.getName().getString() + " has been raised to rank " + RANKS[m.rank] + " by the Adventurers' Guild.");
            sound(player, "rank_up", SoundEvents.UI_TOAST_CHALLENGE_COMPLETE);
        }
        if (m.rank < RANKS.length - 1) {
            int points = s.rankPoints[m.rank];
            double foe = s.rankFoe[m.rank];
            String lacks = (m.points < points ? (points - m.points) + " more points" : "")
                    + (m.points < points && m.bestFoe < foe ? " and " : "") + (m.bestFoe < foe ? "to have slain a foe of " + (long) foe + " EP or more (your best: " + (long) m.bestFoe + ")" : "");
            player.sendMessage(Text.literal("  Rank " + RANKS[m.rank + 1] + " wants " + lacks + ".").formatted(Formatting.GRAY), false);
        }
    }

    public static boolean join(ServerPlayerEntity player) {
        WorldState state = WorldState.of(player.getServer());
        Member m = member(state, player);
        if (m.joined) {
            return false;
        }
        m.joined = true;
        state.markDirty();
        player.getInventory().offerOrDrop(new ItemStack(LivingWorld.GUILD_TAG));
        player.sendMessage(Text.literal("✦ You are now an F rank adventurer. Read a guild board for work.").formatted(Formatting.GREEN, Formatting.BOLD), false);
        sound(player, "quest_take", SoundEvents.ITEM_BOOK_PAGE_TURN);
        return true;
    }

    /** Takes the n-th notice (from 1) off the board the player last read. */
    public static boolean take(ServerPlayerEntity player, int n) {
        WorldState state = WorldState.of(player.getServer());
        Member m = member(state, player);
        Long at = lastBoard.get(player.getUuid());
        Board board = at == null ? null : state.boards.get(at);
        if (!m.joined || m.quest != null || board == null || board.day != state.day || n < 1 || n > board.offers.size()
                || BlockPos.fromLong(at).getSquaredDistance(player.getBlockPos()) > 100) {
            player.sendMessage(Text.literal("Read a guild board first.").formatted(Formatting.RED), false);
            return false;
        }
        Quest q = board.offers.get(n - 1);
        if (q.rival || q.rank > m.rank + 1) {
            player.sendMessage(Text.literal("That work is not yours to take.").formatted(Formatting.RED), false);
            return false;
        }
        board.offers.remove(n - 1);
        m.quest = q;
        m.progress = 0;
        state.markDirty();
        player.sendMessage(Text.literal("✦ Work taken: " + q.title).formatted(Formatting.GOLD, Formatting.BOLD), false);
        player.sendMessage(Text.literal("  " + q.task() + ". Come back to any guild board when it is done.").formatted(Formatting.YELLOW), false);
        sound(player, "quest_take", SoundEvents.ITEM_BOOK_PAGE_TURN);
        return true;
    }

    public static void abandon(ServerPlayerEntity player) {
        WorldState state = WorldState.of(player.getServer());
        Member m = member(state, player);
        if (m.quest != null) {
            m.quest = null;
            m.progress = 0;
            m.points = Math.max(0, m.points - 2);
            state.markDirty();
            player.sendMessage(Text.literal("You hand the work back. The guild notes it (2 points lost).").formatted(Formatting.GRAY), false);
        }
    }

    /** Something died. Whoever is to thank has it written in the guild's books, and counted towards their work. */
    public static void onDeath(LivingEntity dead, DamageSource source) {
        ServerPlayerEntity killer = source.getAttacker() instanceof ServerPlayerEntity p ? p : dead.getPrimeAdversary() instanceof ServerPlayerEntity p ? p : null;
        if (killer != null) {
            count(killer, dead);
        }
    }

    public static boolean count(ServerPlayerEntity killer, LivingEntity dead) {
        WorldState state = WorldState.of(killer.getServer());
        Member m = member(state, killer);
        if (!(dead instanceof FolkEntity)) {   // murdering townsfolk proves nothing
            double worth = WorldState.worth(dead);
            if (worth > m.bestFoe) {
                m.bestFoe = worth;
                state.markDirty();
            }
        }
        Quest q = m.quest;
        if (q == null || m.progress >= q.need) {
            return false;
        }
        String id = Registries.ENTITY_TYPE.getId(dead.getType()).toString();
        boolean counts = q.kind == HUNT && List.of(q.target.split(",")).contains(id)
                || q.kind == CAMP && dead instanceof RaiderEntity r && r.kind() == RaiderEntity.Kind.CHIEF && r.camp() == q.camp;
        if (!counts) {
            return false;
        }
        m.progress++;
        state.markDirty();
        killer.sendMessage(Text.literal(q.title + ": " + m.progress + "/" + q.need + (m.progress >= q.need ? " — done! Return to a guild board." : ""))
                .formatted(m.progress >= q.need ? Formatting.GREEN : Formatting.YELLOW), true);
        return true;
    }

    /** What a member's tag says when they look at it. */
    public static void status(ServerPlayerEntity player) {
        WorldState state = WorldState.of(player.getServer());
        Member m = member(state, player);
        if (!m.joined) {
            player.sendMessage(Text.literal("You are not a member of the Adventurers' Guild. Join at any guild board.").formatted(Formatting.GRAY), false);
        } else {
            player.sendMessage(Text.literal("Adventurer, rank " + RANKS[m.rank] + ": " + m.points + " points, " + m.done + " pieces of work done, strongest foe slain " + (long) m.bestFoe + " EP.").formatted(Formatting.GOLD), false);
            if (m.quest != null) {
                player.sendMessage(Text.literal("  Work in hand: " + m.quest.title + " (" + m.quest.task() + "): " + m.progress + " of " + m.quest.need + ".").formatted(Formatting.YELLOW), false);
            }
            promote(state, m, player);
        }
        for (Faction f : Faction.values()) {
            if (f != Faction.HORDE) {
                int rep = state.standing(player, f);
                player.sendMessage(Text.literal("  " + f.title + ": " + Faction.standing(rep) + " (" + rep + ")").setStyle(Style.EMPTY.withColor(f.colour)), false);
            }
        }
    }

    public static void nations(ServerPlayerEntity player) {
        WorldState state = WorldState.of(player.getServer());
        player.sendMessage(Text.literal("— The nations —").formatted(Formatting.GOLD, Formatting.BOLD), false);
        Faction[] all = Faction.values();
        for (Faction f : all) {
            StringBuilder line = new StringBuilder("  " + f.title + " (" + f.what + "): strength " + state.strength(f) + ", wealth " + state.wealth(f) + ".");
            for (Faction o : all) {
                if (o != f && o != Faction.HORDE && f != Faction.HORDE) {
                    line.append(" ").append(Faction.word(state.relation(f, o))).append(" with ").append(o.title.replace("Kingdom of ", "")).append(";");
                }
            }
            player.sendMessage(Text.literal(line.toString()).setStyle(Style.EMPTY.withColor(f.colour)), false);
        }
        for (String n : state.news) {
            player.sendMessage(Text.literal("  ✦ " + n).formatted(Formatting.GRAY, Formatting.ITALIC), false);
        }
    }

    /** The roads out of the nearest place the world knows of, and who is on them. */
    public static void roads(ServerPlayerEntity player) {
        WorldState state = WorldState.of(player.getServer());
        Roads.Place here = Roads.nearest(state, player.getBlockPos(), 1e9);
        if (here == null || player.getWorld() != player.getServer().getOverworld()) {
            player.sendMessage(Text.literal("No place of the nations is known yet. Roads are laid from a place once somebody has been to it.").formatted(Formatting.GRAY), false);
            return;
        }
        int far = (int) Math.hypot(here.x - player.getX(), here.z - player.getZ());
        player.sendMessage(Text.literal("— Roads from " + Roads.title(here.kind) + " —").formatted(Formatting.GOLD, Formatting.BOLD), false);
        player.sendMessage(Text.literal("  Its south gate is at " + here.x + ", " + here.gateZ() + (far > 80 ? " (" + far + " blocks " + Roads.compass(here.x - player.getX(), here.z - player.getZ()) + " of you)." : "."))
                .formatted(Formatting.GRAY), false);
        List<Roads.Road> roads = Roads.of(state, here);
        if (roads.isEmpty()) {
            player.sendMessage(Text.literal(here.searched ? "  No road leaves it: no other place lies near enough, or the sea is in the way." : "  The surveyors are still out: ask again in a minute.")
                    .formatted(Formatting.GRAY), false);
        }
        for (Roads.Road r : roads) {
            int[] end = Roads.farEnd(r, here);
            StringBuilder line = new StringBuilder("  To " + Roads.title(end[0]) + ": " + (int) Math.hypot(end[1] - here.x, end[2] - here.z) + " blocks " + Roads.compass(end[1] - here.x, end[2] - here.z) + ".");
            for (Travel.Party p : state.parties) {
                if (p.road == r.id) {
                    line.append(" ").append(p.kind.title).append(" of the ").append(p.nation.title).append(" is on it.");
                }
            }
            BlockPos camp = state.nearestActiveCamp(new BlockPos((int) r.x(r.length() / 2.0), 64, (int) r.z(r.length() / 2.0)), 400);
            player.sendMessage(Text.literal(line.toString()).setStyle(Style.EMPTY.withColor(Roads.nation(end[0]).colour))
                    .append(Text.literal(camp != null ? " Dangerous: a war camp of the Horde lies near it." : "").formatted(Formatting.RED)), false);
        }
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<net.minecraft.server.command.ServerCommandSource, String> nation(String name) {
        return CommandManager.argument(name, com.mojang.brigadier.arguments.StringArgumentType.word()).suggests((c, b) -> {
            for (Faction f : Faction.NATIONS) {
                b.suggest(f.id);
            }
            return b.buildFuture();
        });
    }

    private static int warBy(com.mojang.brigadier.context.CommandContext<net.minecraft.server.command.ServerCommandSource> c, boolean declare) {
        Faction a = Faction.byId(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "a")), b = Faction.byId(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "b"));
        WorldState state = WorldState.of(c.getSource().getServer());
        if (a == null || b == null || a == b || a == Faction.HORDE || b == Faction.HORDE) {
            c.getSource().sendError(Text.literal("Name two different nations: federation, ironhold, brightmoor, valemont, solenne, evergrove, fangmarch."));
            return 0;
        }
        War.Conflict war = War.conflict(state, a, b);
        if (declare && war == null) {
            War.declare(c.getSource().getServer(), state, a, b);
        } else if (!declare && war != null) {
            War.end(c.getSource().getServer(), state, war, "");
        } else {
            c.getSource().sendError(Text.literal(declare ? "They are at war already." : "They are not at war."));
            return 0;
        }
        return 1;
    }

    /** Whether one of the Labyrinth's gates stands within a few steps of a player. */
    private static boolean atGate(ServerPlayerEntity player) {
        for (BlockPos p : BlockPos.iterateOutwards(player.getBlockPos(), 6, 4, 6)) {
            if (player.getWorld().getBlockState(p).isOf(LivingWorld.LABYRINTH_GATE)) {
                return true;
            }
        }
        return false;
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(CommandManager.literal("labyrinth")
                .executes(c -> {
                    Labyrinth.status(c.getSource().getPlayerOrThrow());
                    return 1;
                })
                // What a gate's buttons run: only at a gate, and only from a floor the player may start at. Whoever runs the server may go anywhere.
                .then(CommandManager.literal("enter").then(CommandManager.argument("floor", IntegerArgumentType.integer(1, Labyrinth.FLOORS)).executes(c -> {
                    ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
                    int floor = IntegerArgumentType.getInteger(c, "floor");
                    boolean op = c.getSource().hasPermissionLevel(2);
                    if (!op && (Labyrinth.inside(p) || !atGate(p))) {
                        p.sendMessage(Text.literal("Stand at a Labyrinth Gate to go down.").formatted(Formatting.RED), false);
                        return 0;
                    }
                    if (!op && !Labyrinth.mayStart(Labyrinth.run(WorldState.of(p.getServer()).labyrinth, p), floor)) {
                        p.sendMessage(Text.literal("You may start from floor 1, or from below a warden's hall you have seen cleared.").formatted(Formatting.RED), false);
                        return 0;
                    }
                    return Labyrinth.enter(p, Labyrinth.floor(floor)) ? 1 : 0;
                })))
                .then(CommandManager.literal("leave").requires(s -> s.hasPermissionLevel(2)).executes(c -> {
                    Labyrinth.leave(c.getSource().getPlayerOrThrow(), "You are taken out of the Labyrinth.");
                    return 1;
                }))));
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(CommandManager.literal("guild")
                .executes(c -> {
                    status(c.getSource().getPlayerOrThrow());
                    return 1;
                })
                .then(CommandManager.literal("join").executes(c -> join(c.getSource().getPlayerOrThrow()) ? 1 : 0))
                .then(CommandManager.literal("take").then(CommandManager.argument("notice", IntegerArgumentType.integer(1, 20))
                        .executes(c -> take(c.getSource().getPlayerOrThrow(), IntegerArgumentType.getInteger(c, "notice")) ? 1 : 0)))
                .then(CommandManager.literal("abandon").executes(c -> {
                    abandon(c.getSource().getPlayerOrThrow());
                    return 1;
                }))
                .then(CommandManager.literal("roads").executes(c -> {
                    roads(c.getSource().getPlayerOrThrow());
                    return 1;
                }))
                .then(CommandManager.literal("war").executes(c -> {
                            War.report(c.getSource().getPlayerOrThrow());
                            return 1;
                        })
                        // For whoever runs the server: start or stop a war by hand ("/guild war declare valemont federation").
                        .then(CommandManager.literal("declare").requires(s -> s.hasPermissionLevel(2)).then(nation("a").then(nation("b").executes(c -> warBy(c, true)))))
                        .then(CommandManager.literal("end").requires(s -> s.hasPermissionLevel(2)).then(nation("a").then(nation("b").executes(c -> warBy(c, false))))))
                .then(CommandManager.literal("legends").executes(c -> {
                            Legends.report(c.getSource().getPlayerOrThrow(), false);
                            return 1;
                        })
                        .then(CommandManager.literal("where").requires(s -> s.hasPermissionLevel(2)).executes(c -> {
                            Legends.report(c.getSource().getPlayerOrThrow(), true);
                            return 1;
                        }))
                        .then(CommandManager.literal("call").requires(s -> s.hasPermissionLevel(2))
                                .then(CommandManager.argument("who", com.mojang.brigadier.arguments.StringArgumentType.word()).suggests((c, b) -> {
                                    for (Legends.Legend l : Legends.Legend.values()) {
                                        b.suggest(l.id);
                                    }
                                    return b.buildFuture();
                                }).executes(c -> Legends.call(c.getSource().getPlayerOrThrow(), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "who")) ? 1 : 0))))
                .then(CommandManager.literal("territories").executes(c -> {
                            Ecology.report(c.getSource().getPlayerOrThrow());
                            return 1;
                        })
                        // For whoever runs the server: "/guild territories make spiders 2" puts an ancient brood where they stand.
                        .then(CommandManager.literal("make").requires(s -> s.hasPermissionLevel(2))
                                .then(CommandManager.argument("pack", com.mojang.brigadier.arguments.StringArgumentType.word()).suggests((c, b) -> {
                                    for (Ecology.Kind k : Ecology.Kind.values()) {
                                        b.suggest(k.id);
                                    }
                                    return b.buildFuture();
                                }).executes(c -> Ecology.create(c.getSource().getPlayerOrThrow(), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "pack"), 0) ? 1 : 0)
                                        .then(CommandManager.argument("age", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 2))
                                                .executes(c -> Ecology.create(c.getSource().getPlayerOrThrow(), com.mojang.brigadier.arguments.StringArgumentType.getString(c, "pack"),
                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "age")) ? 1 : 0)))))
                .then(CommandManager.literal("nations").executes(c -> {
                    nations(c.getSource().getPlayerOrThrow());
                    return 1;
                }))));
    }

    // ---- kept with the world ----

    static NbtCompound write(WorldState state) {
        NbtCompound all = new NbtCompound();
        NbtCompound members = new NbtCompound();
        state.members.forEach((id, m) -> {
            NbtCompound n = new NbtCompound();
            n.putBoolean("joined", m.joined);
            n.putInt("rank", m.rank);
            n.putInt("points", m.points);
            n.putInt("progress", m.progress);
            n.putInt("done", m.done);
            n.putDouble("bestFoe", m.bestFoe);
            if (m.quest != null) {
                n.put("quest", m.quest.write());
            }
            members.put(id.toString(), n);
        });
        all.put("members", members);
        NbtList boards = new NbtList();
        state.boards.forEach((at, b) -> {
            NbtCompound n = new NbtCompound();
            n.putLong("at", at);
            n.putLong("day", b.day);
            NbtList offers = new NbtList();
            b.offers.forEach(q -> offers.add(q.write()));
            n.put("offers", offers);
            boards.add(n);
        });
        all.put("boards", boards);
        return all;
    }

    static void read(WorldState state, NbtCompound all) {
        NbtCompound members = all.getCompound("members");
        for (String key : members.getKeys()) {
            try {
                NbtCompound n = members.getCompound(key);
                Member m = new Member();
                m.joined = n.getBoolean("joined");
                m.rank = Math.max(0, Math.min(RANKS.length - 1, n.getInt("rank")));
                m.points = n.getInt("points");
                m.progress = n.getInt("progress");
                m.done = n.getInt("done");
                m.bestFoe = n.getDouble("bestFoe");
                m.quest = n.contains("quest") ? Quest.read(n.getCompound("quest")) : null;
                state.members.put(UUID.fromString(key), m);
            } catch (IllegalArgumentException ignored) {
                // not a player's entry
            }
        }
        NbtList boards = all.getList("boards", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < boards.size(); i++) {
            NbtCompound n = boards.getCompound(i);
            Board b = new Board();
            b.day = n.getLong("day");
            NbtList offers = n.getList("offers", NbtElement.COMPOUND_TYPE);
            for (int j = 0; j < offers.size(); j++) {
                b.offers.add(Quest.read(offers.getCompound(j)));
            }
            state.boards.put(n.getLong("at"), b);
        }
    }
}
