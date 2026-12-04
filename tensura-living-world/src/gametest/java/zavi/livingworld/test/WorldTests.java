package zavi.livingworld.test;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import zavi.livingworld.Caster;
import zavi.livingworld.Ecology;
import zavi.livingworld.Faction;
import zavi.livingworld.War;
import zavi.livingworld.FolkEntity;
import zavi.livingworld.Guild;
import zavi.livingworld.Labyrinth;
import zavi.livingworld.Legends;
import zavi.livingworld.LivingWorld;
import zavi.livingworld.RaiderEntity;
import zavi.livingworld.Sounds;
import zavi.livingworld.Roads;
import zavi.livingworld.Tensura;
import zavi.livingworld.Travel;
import zavi.livingworld.WorldState;
import zavi.livingworld.Worldgen;

import java.util.UUID;

/** Tests that run inside a real (headless) Minecraft server. */
public class WorldTests implements FabricGameTest {
    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new GameTestException(what);
        }
    }

    private static void named(Runnable part) {
        try {
            part.run();
        } catch (GameTestException e) {
            throw e;
        } catch (RuntimeException e) {
            StringBuilder where = new StringBuilder(e.toString());
            for (int i = 0; i < Math.min(6, e.getStackTrace().length); i++) {
                where.append(" < ").append(e.getStackTrace()[i]);
            }
            throw new GameTestException(where.toString());
        }
    }

    /** A player of the test's own (each test its own, so their guild books and standings do not mix). */
    private static ServerPlayerEntity someone(TestContext ctx, String name, double x, double z) {
        ServerPlayerEntity p = FakePlayer.get(ctx.getWorld(), new GameProfile(UUID.randomUUID(), name));
        Vec3d at = ctx.getAbsolute(new Vec3d(x, 2, z));
        p.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
        return p;
    }

    // Every kind of person and raider can be made, has its picture, and every sound named in the code has its file.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void everyoneExistsWithPictureAndVoice(TestContext ctx) {
        named(() -> {
            for (FolkEntity.Look look : FolkEntity.Look.values()) {
                check(LivingWorld.class.getResource("/assets/living_world/textures/entity/" + look.texture() + ".png") != null, look + " has no picture");
                check(Sounds.VOICES.containsKey(look.voice), look + " has no voice");
            }
            for (FolkEntity.Job job : FolkEntity.Job.values()) {
                FolkEntity f = FolkEntity.make(ctx.getWorld(), FolkEntity.Look.GOBLIN, job, Faction.FEDERATION);
                check(f.job() == job && f.look() == FolkEntity.Look.GOBLIN && f.faction() == Faction.FEDERATION, "a " + job + " should come out as asked");
                check(f.hasCustomName() && f.cannotDespawn(), "a townsperson has a name and stays");
                check((f.getType() == LivingWorld.LEADER) == (job == FolkEntity.Job.LEADER), job + " is the wrong kind of creature");
                f.discard();
            }
            for (String kind : new String[]{"grunt", "brute", "shaman", "chief"}) {
                check(LivingWorld.class.getResource("/assets/living_world/textures/entity/orc_" + kind + ".png") != null, kind + " has no picture");
                check(LivingWorld.class.getResource("/data/living_world/loot_table/entities/orc_" + kind + ".json") != null, kind + " drops nothing");
                check(LivingWorld.class.getResource("/data/living_world/entity_existence/orc_" + kind + ".json") != null, kind + " has no EP file for Tensura");
            }
            Sounds.VOICES.forEach((who, moments) -> moments.forEach(moment -> {
                check(Sounds.voice(who, moment) != null, who + "." + moment + " is not registered");
                check(LivingWorld.class.getResource("/assets/living_world/sounds/voice/" + who + "/" + moment + ".ogg") != null, who + "." + moment + " has no sound file");
            }));
            for (String effect : Sounds.EFFECTS) {
                check(LivingWorld.class.getResource("/assets/living_world/sounds/sfx/" + effect + ".ogg") != null, effect + " has no sound file");
            }
            ctx.complete();
        });
    }

    // Tensura is asked by its own names: EP, and what race a player is. A monster is a monster to the kingdoms of men.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void tensuraIsAskedByName(TestContext ctx) {
        named(() -> {
            String fake = FakeTensura.class.getName();
            LivingEntity pig = ctx.spawnMob(EntityType.PIG, 2, 2, 2);
            check(Tensura.ep(fake, pig) == 0, "somebody Tensura knows nothing of has 0 EP");
            FakeTensura.EP.put(pig.getUuid(), 4321.0);
            check(Tensura.ep(fake, pig) == 4321.0, "EP should be read through Tensura's names");
            check(Tensura.race(fake, pig).isEmpty(), "no race chosen yet reads as none");
            FakeTensura.RACE.put(pig.getUuid(), "slime");
            check(Tensura.race(fake, pig).equals("slime"), "the race should be read through ManasCore's names, not " + Tensura.race(fake, pig));
            check(Tensura.ep("no.such.Class", pig) == 0 && Tensura.race("no.such.Class", pig).isEmpty(), "without Tensura the answers are 0 and none");
            // Money and goods fall back to the plain game's where Tensura has none.
            check(!Tensura.coins(40).isEmpty() && !Tensura.coins(60000).isEmpty(), "there is always something to pay with");
            check(Tensura.item("no_such_thing", 3, new ItemStack(Items.BREAD, 3)).isOf(Items.BREAD), "a missing Tensura item gives the fallback");
            if (!Tensura.present()) {
                check(Tensura.threat(pig) == pig.getMaxHealth() * 100, "without Tensura, danger is health times 100");
            }
            ctx.complete();
        });
    }

    // Standing: it moves, it is told, friends and enemies of a nation hear of it, and the words match the numbers.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void standingMovesAndEchoes(TestContext ctx) {
        named(() -> {
            ServerPlayerEntity p = someone(ctx, "standing", 2, 2);
            WorldState state = WorldState.of(ctx.getWorld().getServer());
            int fed = state.standing(p, Faction.FEDERATION), iron = state.standing(p, Faction.IRONHOLD), vale = state.standing(p, Faction.VALEMONT);
            state.esteem(p, Faction.FEDERATION, 30, "a test");
            check(state.standing(p, Faction.FEDERATION) == fed + 30, "thirty more with the federation");
            check(state.standing(p, Faction.IRONHOLD) == iron + 10, "its friends the dwarves hear of it, a third as loudly, not " + (state.standing(p, Faction.IRONHOLD) - iron));
            check(state.standing(p, Faction.VALEMONT) == vale - 10, "its enemy Valemont thinks the less of you for it");
            state.esteem(p, Faction.HORDE, 50, "a test");
            check(state.standing(p, Faction.HORDE) == -100, "nobody makes friends with the Horde");
            check(Faction.standing(80).equals("Honoured") && Faction.standing(0).equals("A stranger") && Faction.standing(-60).equals("Outlaw"), "the words for standing");
            check(Faction.word(state.relation(Faction.FEDERATION, Faction.HORDE)).equals("At war"), "the federation and the Horde are at war");
            check(state.relation(Faction.FEDERATION, Faction.IRONHOLD) == state.relation(Faction.IRONHOLD, Faction.FEDERATION), "a relation is the same from both sides");
            // Striking a townsperson is held against you; trying to kill a nation's head far more, and they do not die of it.
            FolkEntity smith = FolkEntity.make(ctx.getWorld(), FolkEntity.Look.DWARF_SMITH, FolkEntity.Job.SMITH, Faction.IRONHOLD);
            Vec3d at = ctx.getAbsolute(new Vec3d(4, 2, 4));
            smith.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
            ctx.getWorld().spawnEntity(smith);
            int before = state.standing(p, Faction.IRONHOLD);
            smith.damage(ctx.getWorld().getDamageSources().playerAttack(p), 1f);
            check(state.standing(p, Faction.IRONHOLD) == before - 6, "striking a smith costs 6 with their nation");
            FolkEntity king = FolkEntity.make(ctx.getWorld(), FolkEntity.Look.DWARF_KING, FolkEntity.Job.LEADER, Faction.IRONHOLD);
            king.refreshPositionAndAngles(at.x, at.y, at.z + 2, 0, 0);
            ctx.getWorld().spawnEntity(king);
            before = state.standing(p, Faction.IRONHOLD);
            king.damage(ctx.getWorld().getDamageSources().playerAttack(p), 100000f);
            check(king.isAlive() && king.getHealth() == king.getMaxHealth(), "a nation's head withdraws instead of dying (unless the setting says otherwise)");
            check(state.standing(p, Faction.IRONHOLD) == before - 40, "and the attempt costs 40");
            smith.discard();
            king.discard();
            ctx.complete();
        });
    }

    // The guild: join at a board, take work, do it, be paid; and points alone make nobody a high rank.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void guildWorkIsTakenDoneAndPaid(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            ServerPlayerEntity p = someone(ctx, "adventurer", 2, 2);
            BlockPos board = ctx.getAbsolutePos(new BlockPos(2, 2, 3));
            world.setBlockState(board, LivingWorld.GUILD_BOARD.getDefaultState());
            check(!Guild.take(p, 1), "nobody takes work before joining");
            Guild.read(p, board);
            check(Guild.join(p) && !Guild.join(p), "a player joins once");
            Guild.Member m = Guild.where(p);
            check(m.joined && m.rank == 0 && p.getInventory().count(LivingWorld.GUILD_TAG) == 1, "a new member is rank F and is given a tag");
            Guild.read(p, board);
            boolean took = false;
            for (int n = 1; n <= 8 && !took; n++) {
                took = Guild.take(p, n);
            }
            check(took && m.quest != null, "a board should have work an F rank may take");
            check(!Guild.take(p, 1), "one piece of work at a time");
            Guild.Quest q = m.quest;
            check(q.rank <= 1 && !q.rival, "an F rank is offered F and E work only, not rank " + q.rank);
            m.points = 100000;   // points alone must not be enough
            if (q.kind == Guild.GATHER) {
                p.getInventory().insertStack(new ItemStack(Registries.ITEM.get(Identifier.of(q.target)), q.need));
            } else {
                check(q.kind == Guild.HUNT, "no camp is known here, so no camp can be posted");
                EntityType<?> type = Registries.ENTITY_TYPE.get(Identifier.of(q.target.split(",")[0]));
                LivingEntity pig = ctx.spawnMob(EntityType.PIG, 4, 2, 4);
                check(!Guild.count(p, pig), "the wrong creature does not count");
                for (int i = 0; i < q.need; i++) {
                    LivingEntity foe = (LivingEntity) type.create(world);
                    check(Guild.count(p, foe), "each of the right creature counts");
                    foe.discard();
                }
                check(m.progress == q.need, "all " + q.need + " counted, not " + m.progress);
            }
            Guild.read(p, board);
            check(m.quest == null && m.done == 1, "the work is paid at the board");
            check(!p.getInventory().isEmpty(), "and paid in coin");
            check(m.rank >= 1 && m.rank <= 4, "points alone do not make an A rank: without a strong foe slain the rank stops early, at " + Guild.RANKS[m.rank]);
            int rank = m.rank;
            // Proof: slaying something strong is what opens the higher ranks.
            MobEntity golem = ctx.spawnMob(EntityType.IRON_GOLEM, 5, 2, 5);
            Guild.count(p, golem);
            check(m.bestFoe >= 10000, "the strongest foe slain is remembered");
            golem.discard();
            Guild.read(p, board);
            for (int n = 1; n <= 8 && m.quest == null; n++) {
                Guild.take(p, n);
            }
            check(m.quest != null, "more work can be taken");
            Guild.abandon(p);
            check(m.quest == null && m.rank == rank, "work can be handed back");
            world.setBlockState(board, net.minecraft.block.Blocks.AIR.getDefaultState());
            ctx.complete();
        });
    }

    // The brute's shield: a blow from the front is turned aside; one from behind breaks its guard and leaves it reeling.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void theBrutesShieldCanBeGotRound(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            RaiderEntity brute = ctx.spawnMob(LivingWorld.BRUTE, 4, 2, 4);
            brute.setYaw(0);
            brute.setBodyYaw(0);
            brute.setHeadYaw(0);   // facing south (+z)
            ServerPlayerEntity front = someone(ctx, "front", 4.5, 7.5), behind = someone(ctx, "behind", 4.5, 1.5);
            brute.begin(RaiderEntity.GUARD);
            float health = brute.getHealth();
            check(!brute.damage(world.getDamageSources().playerAttack(front), 6f) && brute.getHealth() == health, "a blow to the raised shield does nothing");
            check(brute.stance() == RaiderEntity.GUARD, "and the guard holds");
            check(brute.damage(world.getDamageSources().playerAttack(behind), 6f) && brute.getHealth() < health, "a blow from behind lands");
            check(brute.stance() == RaiderEntity.DAZED, "and breaks the guard");
            brute.begin(RaiderEntity.GUARD);
            brute.timeUntilRegen = 0;   // (the game ignores a second blow within half a second of the first)
            front.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
            check(brute.damage(world.getDamageSources().playerAttack(front), 6f) && brute.stance() == RaiderEntity.DAZED, "an axe breaks the guard from the front");
            brute.discard();
            ctx.complete();
        });
    }

    // A camp lives by its chief: when the chief dies the camp is broken, the realm hears of it, the slayer is thanked,
    // and the camp only comes back if its drum is left standing.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 200)
    public void aCampFallsWithItsChief(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            MinecraftServer server = world.getServer();
            WorldState state = WorldState.of(server);
            BlockPos drum = ctx.getAbsolutePos(new BlockPos(4, 2, 4));
            world.setBlockState(drum, LivingWorld.WAR_DRUM.getDefaultState());
            ServerPlayerEntity p = someone(ctx, "slayer", 2, 2);
            RaiderEntity chief = ctx.spawnEntity(LivingWorld.CHIEF, 5, 2, 5), grunt = ctx.spawnEntity(LivingWorld.GRUNT, 3, 2, 5);
            chief.setCamp(drum);
            grunt.setCamp(drum);
            check(state.camp(drum).status == WorldState.Camp.ACTIVE && drum.equals(state.nearestActiveCamp(drum, 64)), "a camp with its chief is active, and known");
            check(chief.getMaxHealth() == 220 && !chief.canImmediatelyDespawn(1e9), "a chief has its own strength, whoever comes: it does not grow with the player");
            int before = state.standing(p, Faction.BRIGHTMOOR);
            chief.damage(world.getDamageSources().playerAttack(p), 100000f);
            check(chief.isDead(), "a chief can be killed");
            check(state.camp(drum).status == WorldState.Camp.BROKEN, "its camp is broken, and may regroup while the drum stands");
            check(state.standing(p, Faction.BRIGHTMOOR) > before, "the kingdom thanks whoever did it");
            check(!state.news.isEmpty() && state.news.get(state.news.size() - 1).contains("lost its chief"), "and the news goes round");
            check(Guild.where(p).bestFoe >= 20000, "the guild notes the kill as proof");
            world.breakBlock(drum, false, p);
            state.drumBroken(server, drum, p);
            check(state.camp(drum).status == WorldState.Camp.CLEARED && state.nearestActiveCamp(drum, 64) == null, "with the drum broken too, the camp is gone for good");
            // The raiders that are left lose heart.
            ctx.waitAndRun(60, () -> named(() -> {
                check(!grunt.isAlive() || grunt.routed(), "a raider whose chief is dead runs");
                grunt.discard();
                ctx.complete();
            }));
        });
    }

    // Each of the five places can be raised in the real overworld, on dry land, with the people and things that make it what it is.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 1200)
    public void thePlacesStand(TestContext ctx) {
        named(() -> {
            MinecraftServer server = ctx.getWorld().getServer();
            String wrong = Placing.all(server, server.getOverworld());
            check(wrong == null, wrong);
            ctx.complete();
        });
    }

    // What the world remembers survives being written down and read back.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void theWorldRemembers(TestContext ctx) {
        named(() -> {
            MinecraftServer server = ctx.getWorld().getServer();
            WorldState state = WorldState.of(server);
            ServerPlayerEntity p = someone(ctx, "remembered", 2, 2);
            state.esteem(p, Faction.BRIGHTMOOR, 22, "a test");
            Guild.join(p);
            Guild.where(p).points = 17;
            BlockPos drum = ctx.getAbsolutePos(new BlockPos(6, 2, 6));
            state.camp(drum).strength = 9;
            state.shift(Faction.FEDERATION, Faction.BRIGHTMOOR, 7);
            WorldState back = Placing.roundTrip(state, server);
            check(back.standing(p, Faction.BRIGHTMOOR) == state.standing(p, Faction.BRIGHTMOOR), "a player's standing is kept");
            check(back.members.get(p.getUuid()) != null && back.members.get(p.getUuid()).points == 17 && back.members.get(p.getUuid()).joined, "the guild's books are kept");
            check(back.campIfKnown(drum.asLong()) != null && back.campIfKnown(drum.asLong()).strength == 9, "the camps are kept");
            check(back.relation(Faction.FEDERATION, Faction.BRIGHTMOOR) == state.relation(Faction.FEDERATION, Faction.BRIGHTMOOR), "how the nations stand is kept");
            // A day passing must never throw, whatever the dice say.
            for (int i = 0; i < 40; i++) {
                back.day(server, net.minecraft.util.math.random.Random.create(i));
            }
            ctx.complete();
        });
    }

    // The nations of 1.1.0: who is welcome where by race, how they stand with one another, and a world saved before they existed.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void theNewNations(TestContext ctx) {
        named(() -> {
            MinecraftServer server = ctx.getWorld().getServer();
            check(Faction.values().length == 8 && Faction.HORDE.ordinal() == 4, "new nations go after the old ones: their place is kept with the world");
            for (Faction a : Faction.values()) {
                for (Faction b : Faction.values()) {
                    check(Faction.startingRelation(a, b) == Faction.startingRelation(b, a), a + " and " + b + " should stand the same from both sides");
                }
            }
            check(Faction.startingRelation(Faction.SOLENNE, Faction.FEDERATION) <= -36, "the church and the monsters' federation start as enemies");
            check(Faction.startingRelation(Faction.FANGMARCH, Faction.FEDERATION) >= 25, "beastfolk and monsters start as friends");
            // By race (Tensura's own race ids).
            check(Faction.EVERGROVE.welcome("elf") > Faction.EVERGROVE.welcome("human") && Faction.EVERGROVE.welcome("enlightened_elf") == Faction.EVERGROVE.welcome("elf"), "elves are kin to the Evergrove");
            check(Faction.FANGMARCH.welcome("beastfolk") > Faction.FANGMARCH.welcome("slime") && Faction.FANGMARCH.welcome("slime") > 0, "beastfolk are kin to Fangmarch, and it respects monsters");
            check(Faction.SOLENNE.welcome("human") > 0 && Faction.SOLENNE.welcome("slime") < LivingWorld.settings().noTradeBelow, "the church welcomes men and will not serve a monster");
            check(Faction.SOLENNE.welcome("slime") > LivingWorld.settings().outlawBelow, "but an ordinary monster is not attacked on sight");
            check(Faction.SOLENNE.welcome("vampire") <= LivingWorld.settings().outlawBelow && Faction.SOLENNE.welcome("lesser_daemon") <= LivingWorld.settings().outlawBelow,
                    "the undead and daemon-kind are hunted by the church from the first");
            check(Faction.VALEMONT.welcome("goblin") == -30 && Faction.FEDERATION.welcome("goblin") == 15 && Faction.BRIGHTMOOR.welcome("human") == 5, "the old nations judge as they did in 1.0.0");
            check(Faction.HORDE.welcome("orc") == -100 && Faction.IRONHOLD.welcome("") == 0, "nobody is welcome with the Horde; without Tensura nobody is judged");
            // A world saved by 1.0.0 knew five nations: what it knew is kept, and the new nations start afresh.
            WorldState old = new WorldState5().state;
            NbtCompound nbt = old.writeNbt(new NbtCompound(), server.getRegistryManager());
            int[] rel = new int[25], five = new int[5];
            for (int i = 0; i < 25; i++) {
                rel[i] = i / 5 == i % 5 ? 100 : -7;
            }
            java.util.Arrays.fill(five, 33);
            nbt.putIntArray("relations", rel);
            nbt.putIntArray("strength", five);
            nbt.putIntArray("wealth", five);
            ServerPlayerEntity p = someone(ctx, "oldtimer", 2, 2);
            NbtCompound st = new NbtCompound();
            st.putIntArray(p.getUuid().toString(), new int[]{11, 12, 13, 14, -100});
            nbt.put("standing", st);
            WorldState back = WorldState.readForTest(nbt, server.getRegistryManager());
            check(back.relation(Faction.FEDERATION, Faction.VALEMONT) == -7 && back.strength(Faction.IRONHOLD) == 33, "what an older world knew of the first nations is kept");
            check(back.relation(Faction.SOLENNE, Faction.VALEMONT) == Faction.startingRelation(Faction.SOLENNE, Faction.VALEMONT), "the new nations start as in a new world");
            check(back.standing(p, Faction.BRIGHTMOOR) == 13 && back.standing(p, Faction.VALEMONT) == 14, "a player's old standings are kept");
            check(back.standing(p, Faction.EVERGROVE) == Faction.EVERGROVE.welcome(Tensura.race(p)), "and the new nations judge them as a newcomer");
            // Every nation's shops have goods, with or without Tensura, and its head has something to say.
            for (Faction f : Faction.NATIONS) {
                for (FolkEntity.Job job : new FolkEntity.Job[]{FolkEntity.Job.SMITH, FolkEntity.Job.MERCHANT, FolkEntity.Job.HEALER, FolkEntity.Job.FARMER, FolkEntity.Job.INNKEEPER}) {
                    FolkEntity keeper = FolkEntity.make(ctx.getWorld(), FolkEntity.Look.HUMAN_MERCHANT, job, f);
                    check(keeper.getOffers().size() >= 4, "a " + job + " of " + f + " should have at least four things to trade, not " + keeper.getOffers().size());
                    keeper.getOffers().forEach(o -> check(!o.getSellItem().isEmpty() && !o.getOriginalFirstBuyItem().isEmpty(), "a trade of a " + job + " of " + f + " is empty"));
                    keeper.discard();
                }
            }
            for (FolkEntity.Look look : FolkEntity.Look.values()) {
                if (look.casts()) {
                    check(Sounds.VOICES.get(look.voice).contains("alert"), look + " fights and should have a shout");
                }
            }
            ctx.complete();
        });
    }

    // A road is worked out from its two ends, keeps out of the places it joins, and is laid on the ground as the ground is:
    // paved on land, bridged over water, and never over anything somebody built.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 1200)
    public void theRoadsAreLaid(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            MinecraftServer server = world.getServer();
            WorldState state = WorldState.of(server);
            // (The test world is kept from one run to the next: each run lays its road somewhere new.)
            int ox = 100000 + world.getRandom().nextInt(20000) * 512, oz = 40000;
            int town = Roads.kind("town"), hold = Roads.kind("hold");
            Roads.Place a = Roads.know(state, town, ox + 8, oz + 8, true), b = Roads.know(state, hold, ox + 408, oz - 392, false);
            Roads.Road r = Roads.join(state, a, b);
            check(Roads.join(state, a, b) == r && Roads.of(state, a).size() == 1, "two places are joined by one road, however often it is asked for");
            int n = r.length();
            check(n > 560 && n < 900, "a road between places 566 blocks apart should be a little longer than that, not " + n);
            check(Math.abs(r.x(0) - (ox + 8)) < 0.01 && Math.abs(r.z(0) - a.gateZ()) < 0.01, "a road begins outside its first place's south gate");
            check(Math.abs(r.x(n - 1) - (ox + 408)) < 0.01 && Math.abs(r.z(n - 1) - b.gateZ()) < 0.01, "and ends outside its second place's");
            for (int i = 1; i < n; i++) {
                check(Math.hypot(r.x(i) - r.x(i - 1), r.z(i) - r.z(i - 1)) < 1.6, "a road has no gaps (step " + i + ")");
                check(Math.abs(r.x(i) - (ox + 8)) > Worldgen.half("town") || Math.abs(r.z(i) - (oz + 8)) > Worldgen.half("town"), "a road goes round the town it leaves, not through it (step " + i + ")");
                check(Math.abs(r.x(i) - (ox + 408)) > 8 || Math.abs(r.z(i) - (oz - 392)) > 8, "and round the gatehouse it comes to");
            }
            double bend = 0;
            for (int i = 150; i < n - 150; i++) {   // (it bends: somewhere it is well off the straight line between its two neighbours fifty steps away)
                bend = Math.max(bend, Math.abs((r.x(i - 50) + r.x(i + 50)) / 2 - r.x(i)) + Math.abs((r.z(i - 50) + r.z(i + 50)) / 2 - r.z(i)));
            }
            check(bend > 1.5, "a long road should bend a little, as a real one does");
            // Things in its way: a house wall, a tree, and a stream.
            world.getChunk(ox >> 4, oz >> 4);
            int floor = world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, ox + 8, oz + 8) - 1;
            java.util.function.IntFunction<BlockPos> on = i -> new BlockPos((int) Math.floor(r.x(i)), floor, (int) Math.floor(r.z(i)));
            world.getChunk(on.apply(200));
            world.setBlockState(on.apply(200), Blocks.OAK_PLANKS.getDefaultState());
            world.getChunk(on.apply(260));
            for (int y = 1; y <= 4; y++) {
                world.setBlockState(on.apply(260).up(y), (y < 4 ? Blocks.OAK_LOG : Blocks.OAK_LEAVES).getDefaultState());
            }
            for (int i = 300; i <= 312; i++) {
                for (int dx = -4; dx <= 4; dx++) {
                    for (int dz = -4; dz <= 4; dz++) {
                        world.getChunk(on.apply(i).add(dx, 0, dz));
                        world.setBlockState(on.apply(i).add(dx, 0, dz), Blocks.WATER.getDefaultState());
                    }
                }
            }
            Roads.laySoon(world, state, r);
            java.util.Set<Block> made = java.util.Set.of(LivingWorld.TRODDEN_ROAD, LivingWorld.COBBLED_ROAD);
            for (int i = 2; i < n - 2; i += 7) {
                if (i >= 290 && i <= 322 || Math.abs(i - 200) < 3) {
                    continue;
                }
                check(made.contains(world.getBlockState(on.apply(i)).getBlock()), "step " + i + " of the road should be paved, not " + world.getBlockState(on.apply(i)).getBlock());
            }
            check(world.getBlockState(on.apply(5)).isOf(LivingWorld.COBBLED_ROAD) && world.getBlockState(on.apply(8)).isOf(LivingWorld.COBBLED_ROAD), "by a gate the road is cobbled");
            int earth = 0;
            for (int i = 60; i < 180; i++) {
                earth += world.getBlockState(on.apply(i)).isOf(LivingWorld.TRODDEN_ROAD) ? 1 : 0;
            }
            check(earth > 90, "out in the country it is mostly trodden earth (" + earth + " of 120 steps)");
            check(LivingWorld.TRODDEN_ROAD.getVelocityMultiplier() > 1f && Registries.ITEM.get(LivingWorld.id("waylamp")) != Items.AIR, "a road is quicker to walk than the ground beside it, and its blocks can be held");
            check(world.getBlockState(on.apply(200)).isOf(Blocks.OAK_PLANKS), "what somebody built in the road's way is left alone");
            check(world.getBlockState(on.apply(260).up(1)).isAir() && world.getBlockState(on.apply(260).up(3)).isAir() && made.contains(world.getBlockState(on.apply(260)).getBlock()),
                    "a tree in the road's way is felled");
            check(world.getBlockState(on.apply(306)).isOf(Blocks.WATER) && world.getBlockState(on.apply(306).up()).isOf(LivingWorld.BRIDGE_PLANKS), "over water the road is a bridge of planks, one above the water");
            int rails = 0, lamps = 0, stones = 0;
            for (BlockPos q : BlockPos.iterate(on.apply(306).add(-4, 2, -4), on.apply(306).add(4, 2, 4))) {
                rails += world.getBlockState(q).isOf(LivingWorld.BRIDGE_RAIL) && (world.getBlockState(q).get(net.minecraft.block.FenceBlock.NORTH) || world.getBlockState(q).get(net.minecraft.block.FenceBlock.SOUTH)
                        || world.getBlockState(q).get(net.minecraft.block.FenceBlock.EAST) || world.getBlockState(q).get(net.minecraft.block.FenceBlock.WEST)) ? 1 : 0;
            }
            check(rails >= 6, "the bridge has rails that join up (" + rails + ")");
            for (int i = 32; i < n - 12; i += 64) {
                for (BlockPos q : BlockPos.iterate(on.apply(i).add(-5, 3, -5), on.apply(i).add(5, 3, 5))) {
                    lamps += world.getBlockState(q).isOf(LivingWorld.WAYLAMP) && world.getBlockState(q.down()).isOf(LivingWorld.ROAD_POST) ? 1 : 0;
                }
            }
            check(lamps >= n / 64 - 2, "there is a lamp every 64 steps or so (" + lamps + " on " + n + " steps)");
            for (BlockPos q : BlockPos.iterate(on.apply(176).add(-5, 1, -5), on.apply(176).add(5, 1, 5))) {
                stones += world.getBlockState(q).isOf(LivingWorld.MILESTONE) && world.getBlockState(q.up()).isOf(Blocks.SPRUCE_SIGN) ? 1 : 0;
            }
            check(stones == 1, "there is a milestone at step 176");
            BlockPos post = new BlockPos(ox + 8 + 3, floor + 1, a.gateZ() + 2);
            check(world.getBlockEntity(post) instanceof net.minecraft.block.entity.SignBlockEntity sign && sign.getFrontText().getMessage(1, false).getString().equals("Ironhold")
                    && sign.getFrontText().getMessage(3, false).getString().equals("north-east"), "a signpost by the gate says where the road goes");
            check(r.paved.size() > 30, "the road remembers which chunks it has been laid in");
            // The world remembers its places and roads.
            WorldState back = Placing.roundTrip(state, server);
            check(back.places.get(a.key()) != null && back.places.get(a.key()).visited && !back.places.get(b.key()).visited, "places are kept, and whether anybody has been there");
            check(back.road(r.id) != null && back.road(r.id).length() == n && back.road(r.id).paved.size() == r.paved.size() && back.road(r.id).x(333) == r.x(333),
                    "roads are kept, come out the same when worked out again, and are not laid twice");
            // A place builds roads to its nearest neighbours within reach, and to no others.
            Roads.Place near = Roads.know(state, Roads.kind("cathedral"), ox - 392, oz + 408, false), far = Roads.know(state, Roads.kind("grove"), ox + 8, oz + 6008, false);
            java.util.List<Roads.Road> more = Roads.choose(world, state, a);
            check(more.size() == 1 && Roads.between(state, a, near) != null && Roads.between(state, a, far) == null, "a place is joined to what lies within reach, and only that");
            check(Roads.of(state, a).size() == 2 && Roads.between(state, a, near).slotA == 1, "a place's second road has a signpost of its own");
            // A place the game itself made is found by whoever comes near it.
            BlockPos den = Placing.recorded(world, "fangmarch_den", 200000 + world.getRandom().nextInt(20000) * 512);
            check(den != null, "no spot was found for a den");
            check(Roads.look(world, state, den.add(20, 0, 30)) == 1 && Roads.look(world, state, den) == 0, "a place is found once by somebody near it");
            Roads.Place found = state.places.get(net.minecraft.util.math.ChunkPos.toLong(den.getX() >> 4, den.getZ() >> 4));
            check(found != null && found.kind == Roads.kind("den") && found.visited && found.x == den.getX() && found.z == den.getZ(), "and the world knows what it is and where");
            found.searched = true;   // (no surveyors in a world of the tests: there is nothing out there to find)
            check(Guild.class != null && Roads.nearest(state, den, 100) == found, "the nearest known place can be asked for");
            ctx.complete();
        });
    }

    // Who is on the roads: parties travel whether or not anybody watches, and what becomes of them matters.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 400)
    public void travellersGoTheirWay(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            MinecraftServer server = world.getServer();
            WorldState state = WorldState.of(server);
            int tx = 100008 + world.getRandom().nextInt(20000) * 512;
            Roads.Road r = Roads.join(state, Roads.know(state, Roads.kind("town"), tx, 60008, true), Roads.know(state, Roads.kind("citadel"), tx, 60608, true));
            check(Roads.of(state, state.places.get(net.minecraft.util.math.ChunkPos.toLong(tx >> 4, 60008 >> 4))).size() == 1, "this run has a road of its own");
            state.places.values().forEach(pl -> pl.searched = true);
            // Nobody near: a caravan gets there in its own time, and both ends are the richer for it.
            // (The test world is kept between runs, and a nation's wealth stops at 100: make room, or run after run fills it up.)
            for (Faction f : new Faction[]{Faction.BRIGHTMOOR, Faction.VALEMONT}) {
                state.grow(f, 0, -100);
                state.grow(f, 0, 50);
            }
            int gold = state.wealth(Faction.BRIGHTMOOR) + state.wealth(Faction.VALEMONT);
            Travel.Party c = Travel.start(state, r, Travel.Kind.CARAVAN, false);
            c.quiet = 1 << 20;
            check(c.nation == Faction.BRIGHTMOOR && Travel.bound(state, c).startsWith("the citadel of Valemont"), "a caravan is its first end's, bound for the other: " + Travel.bound(state, c));
            int seconds = 0;
            while (!c.done && seconds < 2000) {
                Travel.second(world, state, c);
                seconds++;
            }
            check(c.done && seconds > r.length() / 4 && seconds < r.length(), "a caravan nobody watches arrives after a fitting time, not " + seconds + " s for " + r.length() + " blocks");
            check(state.wealth(Faction.BRIGHTMOOR) + state.wealth(Faction.VALEMONT) == gold + 2 && !state.parties.contains(c), "its arrival makes both nations richer, and it is gone from the road");
            // A patrol rides to the middle of its road and home again.
            Travel.Party patrol = Travel.start(state, r, Travel.Kind.PATROL, true);
            double furthest = patrol.at;
            for (int i = 0; i < 2000 && !patrol.done; i++) {
                Travel.second(world, state, patrol);
                furthest = Math.min(furthest, patrol.at);
            }
            check(patrol.done && patrol.turned && furthest < r.length() * 0.52 && furthest > r.length() * 0.4 && patrol.at > r.length() - 8, "a patrol turns at the middle and comes home");
            // Enemies send patrols, not caravans.
            Roads.Road cold = new Roads.Road(9001, Roads.kind("cathedral"), 0, 0, Roads.kind("capital"), 10, 0);
            boolean caravans = false;
            for (int i = 0; i < 60; i++) {
                check(Travel.choose(state, cold, i % 2 == 0, net.minecraft.util.math.random.Random.create(i)) == Travel.Kind.PATROL, "no caravan runs between the church and the monsters' federation");
                caravans |= Travel.choose(state, r, i % 2 == 0, net.minecraft.util.math.random.Random.create(i)) == Travel.Kind.CARAVAN;
            }
            check(caravans, "caravans run between nations on speaking terms");
            // A caravan lost by a war camp: the nation is the poorer, the camp the stronger, and the news goes round.
            BlockPos drum = new BlockPos(tx + 32, 64, 60300);
            int strength = state.camp(drum).strength;
            gold = state.wealth(Faction.BRIGHTMOOR);
            Travel.Party doomed = Travel.start(state, r, Travel.Kind.CARAVAN, false);
            Travel.lost(world, state, r, doomed, drum);
            check(doomed.done && state.wealth(Faction.BRIGHTMOOR) == gold - 2 && state.camp(drum).strength == strength + 1 && state.news.get(state.news.size() - 1).contains("lost on the road"),
                    "a lost caravan is felt: done " + doomed.done + ", gold " + gold + " to " + state.wealth(Faction.BRIGHTMOOR) + ", camp " + strength + " to " + state.camp(drum).strength + ", news: " + state.news.get(state.news.size() - 1));
            state.camps.remove(drum.asLong());
            // The world remembers who is on the road.
            Travel.Party kept = Travel.start(state, r, Travel.Kind.PILGRIMS, true);
            kept.at = 123;
            kept.quiet = 1 << 20;
            WorldState back = Placing.roundTrip(state, server);
            Travel.Party again = Travel.party(back, kept.id);
            check(again != null && again.kind == Travel.Kind.PILGRIMS && again.back && again.at == 123 && again.nation == Faction.SOLENNE && !again.shown, "travellers are kept with the world");
            Travel.end(world, state, kept);

            // In the flesh, on a few blocks of road inside this test's own ground.
            BlockPos from = ctx.getAbsolutePos(new BlockPos(1, 2, 1)), to = ctx.getAbsolutePos(new BlockPos(1, 2, 7));
            Roads.Road lane = new Roads.Road(9002 + world.getRandom().nextInt(100000), Roads.kind("town"), from.getX(), from.getZ(), Roads.kind("hold"), to.getX(), to.getZ());
            state.roads.add(lane);
            Travel.Party seen = Travel.start(state, lane, Travel.Kind.CARAVAN, false);
            seen.pinned = true;
            seen.quiet = 1 << 20;
            Travel.show(world, state, seen);
            check(seen.shown && seen.bodies.size() == 4, "a caravan is a merchant, two guards and a beast of burden, not " + seen.bodies.size());
            FolkEntity merchant = (FolkEntity) world.getEntity(seen.lead);
            check(merchant != null && merchant.job() == FolkEntity.Job.MERCHANT && merchant.faction() == Faction.BRIGHTMOOR && merchant.getOffers().size() >= 4 && merchant.journey() == seen.id,
                    "its merchant leads it, and sells on the road");
            int guards = 0, beasts = 0;
            for (UUID id : seen.bodies) {
                net.minecraft.entity.Entity e = world.getEntity(id);
                check(e != null && e.getCommandTags().contains(Travel.TAG) && Travel.live(id), "every traveller is in the world and carries the travellers' mark");
                guards += e instanceof FolkEntity f && f.job() == FolkEntity.Job.GUARD ? 1 : 0;
                beasts += e instanceof net.minecraft.entity.passive.AbstractDonkeyEntity d && d.getLeashHolder() == merchant ? 1 : 0;
            }
            check(guards == 2 && beasts == 1, "two guards, and a donkey on the merchant's lead");
            // Raiders fall on it; a player kills them, and is thanked.
            ServerPlayerEntity p = someone(ctx, "roadwarden", 2, 2);
            Guild.join(p);
            int before = state.standing(p, Faction.BRIGHTMOOR), points = Guild.where(p).points;
            Travel.waylay(world, state, lane, seen, true);
            check(seen.foes.size() >= 3 && seen.foes.size() <= 5, "three to five raiders come, not " + seen.foes.size());
            for (UUID id : new java.util.ArrayList<>(seen.foes)) {
                MobEntity foe = (MobEntity) world.getEntity(id);
                check(foe instanceof RaiderEntity && foe.getTarget() == merchant, "the raiders are the Horde's, and go for the merchant");
                foe.damage(world.getDamageSources().playerAttack(p), 100000f);
            }
            Travel.second(world, state, seen);
            check(seen.foes.isEmpty() && state.standing(p, Faction.BRIGHTMOOR) == before + 5 && Guild.where(p).points == points + 2 && !p.getInventory().isEmpty(),
                    "whoever killed the raiders is thanked by the nation, noted by the guild, and paid");
            // Somebody left over from before a restart, wearing the mark and belonging to nobody, is removed.
            MobEntity stray = ctx.spawnMob(EntityType.PIG, 6, 2, 2);
            stray.addCommandTag(Travel.TAG);
            Travel.loaded(stray);
            // It walks its few blocks of road and arrives.
            state.grow(Faction.IRONHOLD, 0, -100);   // (room to grow: the test world is kept, and wealth stops at 100)
            state.grow(Faction.IRONHOLD, 0, 50);
            int goldThen = state.wealth(Faction.IRONHOLD);
            ctx.waitAndRun(160, () -> named(() -> {
                check(!stray.isAlive(), "a traveller without a party is taken off the road");
                check(seen.done && !state.parties.contains(seen), "the caravan walked its road and arrived (it got to step " + seen.at + " of " + lane.length() + ")");
                check(merchant.isRemoved() && state.wealth(Faction.IRONHOLD) == goldThen + 1, "its people are gone from the road, and the dwarves have their goods");
                state.roads.remove(lane);
                ctx.complete();
            }));
        });
    }

    // War, with nobody watching: two nations fall out, an army marches by two roads, lays siege, the place falls and is taken back,
    // its people flee and are taken in, a truce is made, and the world remembers all of it.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void warIsFoughtFarAway(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            MinecraftServer server = world.getServer();
            WorldState s = WorldState.readForTest(new NbtCompound(), server.getRegistryManager());   // a world of this test's own
            Faction v = Faction.VALEMONT, f = Faction.FEDERATION, b = Faction.BRIGHTMOOR;
            Roads.Place citadel = Roads.know(s, Roads.kind("citadel"), 300008, 8, true), town = Roads.know(s, Roads.kind("town"), 300008, 608, true),
                    capital = Roads.know(s, Roads.kind("capital"), 300608, 608, true);
            Roads.Road one = Roads.join(s, citadel, town), two = Roads.join(s, town, capital);
            check(citadel.holds() == v && capital.holds() == f && citadel.garrison == 18 && town.garrison == 10, "a place is held by the nation that built it, with its full garrison");
            check(!War.atWar(s, v, f) && War.route(s, v, f) != null, "peace, to begin with");
            // Old hatred festers; at -70 it is war.
            net.minecraft.util.math.random.Random dice = net.minecraft.util.math.random.Random.create(7);
            s.shift(v, f, -69 - s.relation(v, f));
            War.day(server, s, dice);
            check(!War.atWar(s, v, f) || s.relation(v, f) < -69, "at -69 there is no war yet (unless the day's quarrel tipped it)");
            s.shift(v, f, -70 - s.relation(v, f));
            War.day(server, s, dice);
            War.Conflict war = War.conflict(s, v, f);
            check(war != null && s.relation(v, f) <= -75 && s.news.stream().anyMatch(n -> n.startsWith("War!")), "at -70 the two are at war, and the news says so");
            check(!War.atWar(s, v, b) && !War.atWar(s, f, f), "nobody else is at war");
            // The way to the enemy: out of the citadel, through the town, to the capital.
            War.Route route = War.route(s, v, f);
            check(route != null && route.from == citadel && route.to == capital && route.legs.size() == 2 && route.legs.get(0) >> 1 == one.id && route.legs.get(1) >> 1 == two.id,
                    "an army's way is by road, through whatever lies between");
            check(War.route(s, f, v).to == citadel && War.route(s, b, Faction.SOLENNE) == null, "the other side's way is the same roads backwards; no enemy on the roads, no way");
            for (Travel.Party p : new java.util.ArrayList<>(s.parties)) {   // (whatever the first day already raised)
                Travel.end(world, s, p);
            }
            s.sieges.clear();
            int might = s.strength(v);
            Travel.Party army = War.march(world, s, v, f, route, 12);
            army.quiet = 1 << 20;
            check(army.kind == Travel.Kind.ARMY && army.nation == v && army.foe == f && army.host == 12 && army.route.length == 1 && s.strength(v) == might - 2,
                    "an army is its nation's, costs it something to raise, and knows its road");
            int seconds = 0, first = one.length(), second = two.length();
            boolean changed = false;
            while (!army.done && seconds < 4000) {
                Travel.second(world, s, army);
                changed |= army.road == two.id;
                seconds++;
            }
            check(army.done && changed && seconds > (first + second) / 4 && seconds < first + second, "the army marched down both roads in a fitting time, not " + seconds + " s for " + (first + second) + " blocks");
            War.Siege siege = War.siege(s, capital);
            check(siege != null && siege.attacker == v && siege.host == 12 && s.news.get(s.news.size() - 1).contains("laid siege"), "at the end of its road it lays siege to the place it came for");
            check(War.besiege(world, s, capital, v, 3) == siege && siege.host == 15, "a second army joins the first");
            // Nobody watching: the dice thin both sides, and the stronger side in numbers wins in the end.
            siege.host = 40;
            capital.garrison = 3;
            for (int i = 0; i < 240 * 30 && s.sieges.contains(siege); i++) {
                War.second(world, s, siege);
            }
            check(!s.sieges.contains(siege) && capital.holds() == v && capital.holder == v && capital.garrison >= 4 && capital.posts == 4 && war.aWins + war.bWins == 1,
                    "a garrison that is spent loses its place to the besieger, who garrisons it");
            check(s.news.stream().anyMatch(n -> n.contains("has fallen to the Kingdom of Valemont")), "and the news of it goes round");
            // Its people take the road to whoever will have them: here, Brightmoor's town.
            Travel.Party fled = s.parties.stream().filter(p -> p.kind == Travel.Kind.REFUGEES).findFirst().orElse(null);
            check(fled != null && fled.nation == f && fled.road == two.id && Travel.bound(s, fled).startsWith("a town of Brightmoor"), "the people of a fallen place flee down the road away from the victor");
            fled.quiet = 1 << 20;
            int friends = s.relation(f, b);
            for (int i = 0; i < 2000 && !fled.done; i++) {
                Travel.second(world, s, fled);
            }
            check(fled.done && s.relation(f, b) == friends + 2 && s.news.get(s.news.size() - 1).contains("taken in"), "refugees who arrive are taken in, and it is remembered between the two nations");
            // Caravans out of an occupied place are the occupier's.
            check(Roads.holderB(s, two) == v && Travel.start(s, two, Travel.Kind.CARAVAN, true).nation == v, "what leaves a taken place is its holder's");
            // It is all kept with the world.
            War.besiege(world, s, citadel, f, 9);
            WorldState back = Placing.roundTrip(s, server);
            Roads.Place again = back.places.get(capital.key());
            check(War.atWar(back, v, f) && again.holder == v && again.garrison == capital.garrison && again.posts == 4 && back.sieges.size() == 1 && back.sieges.get(0).host == 9
                    && back.sieges.get(0).attacker == f, "wars, sieges and who holds what are kept with the world");
            // The besieged hold: an army that is spent goes no further.
            War.Siege weak = War.siege(s, citadel);
            weak.host = 1;
            for (int i = 0; i < 240 * 30 && s.sieges.contains(weak); i++) {
                War.second(world, s, weak);
            }
            check(citadel.holder == null && citadel.posts == 4 && s.news.stream().anyMatch(n -> n.contains("is broken")), "a garrison that outlasts the besiegers keeps its place");
            // The federation takes its capital back: it is its own again.
            War.Siege freeing = War.besiege(world, s, capital, f, 40);
            capital.garrison = 1;
            for (int i = 0; i < 240 * 30 && s.sieges.contains(freeing); i++) {
                War.second(world, s, freeing);
            }
            check(capital.holder == null && capital.holds() == f && s.news.stream().anyMatch(n -> n.contains("has taken the Stormwood capital back")), "a place taken back is its own nation's again");
            // Weariness: after the set number of days, a truce; what is held stays held.
            capital.holder = v;
            War.besiege(world, s, citadel, f, 5);
            war.since = -1 - LivingWorld.settings().warDays;
            War.day(server, s, dice);
            check(!War.atWar(s, v, f) && s.sieges.isEmpty() && s.relation(v, f) == -40 && capital.holder == v && s.news.get(s.news.size() - 1).contains("truce")
                    && s.news.get(s.news.size() - 1).contains("keeps the Stormwood capital"), "a weary war ends in a truce: the armies go home and what was taken stays taken");
            ctx.complete();
        });
    }

    // War, before a player's eyes: soldiers of the two sides at a gate, a player taking a side, the place changing hands with its
    // standard, its guards and its lord; and refugees on the road who are glad of bread.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void warIsFoughtAtTheGate(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            MinecraftServer server = world.getServer();
            WorldState state = WorldState.of(server);
            Faction v = Faction.VALEMONT, b = Faction.BRIGHTMOOR;
            BlockPos gate = ctx.getAbsolutePos(new BlockPos(5, 2, 1));
            Roads.Place town = Roads.know(state, Roads.kind("town"), gate.getX(), gate.getZ() - Worldgen.half("town") - 1, true);
            check(town.gateZ() == gate.getZ(), "the town's south gate is on this test's ground");
            int relation = state.relation(v, b);
            ServerPlayerEntity p = someone(ctx, "sellsword", 2, 6);
            int withTown = state.standing(p, b), withArmy = state.standing(p, v);
            War.declare(server, state, v, b);
            try {
                // Its own standard goes up by the gate (looked at on open ground far off: a test's own plot has a roof over it).
                WorldState far = WorldState.readForTest(new NbtCompound(), server.getRegistryManager());
                Roads.Place flagged = Roads.know(far, Roads.kind("town"), 200008 + world.getRandom().nextInt(20000) * 512, 90008, true);
                world.getChunk((flagged.x - 4) >> 4, (flagged.gateZ() + 2) >> 4);
                BlockPos pole = new BlockPos(flagged.x - 4, world.getTopY(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING, flagged.x - 4, flagged.gateZ() + 2), flagged.gateZ() + 2);
                check(War.standard(world, flagged) && world.getBlockState(pole).isOf(LivingWorld.STANDARDS[b.ordinal()]), "a place flies its holder's standard outside its south gate");
                flagged.holder = v;
                check(War.standard(world, flagged) && world.getBlockState(pole).isOf(LivingWorld.STANDARDS[v.ordinal()]) && world.getBlockState(pole.up()).isAir(), "a victor's standard replaces the old one");
                flagged.holder = null;
                world.setBlockState(pole, Blocks.OAK_PLANKS.getDefaultState());
                check(!War.standard(world, flagged) && world.getBlockState(pole).isOf(Blocks.OAK_PLANKS), "what somebody built where the standard would stand is left alone");
                // A guard and the head of the place, as the town was built with them.
                FolkEntity guard = FolkEntity.make(world, FolkEntity.Look.HUMAN_GUARD, FolkEntity.Job.GUARD, b), lord = FolkEntity.make(world, FolkEntity.Look.GUILDMASTER, FolkEntity.Job.LEADER, b);
                BlockPos post = ctx.getAbsolutePos(new BlockPos(6, 2, 1)), throne = ctx.getAbsolutePos(new BlockPos(7, 2, 1));
                guard.refreshPositionAndAngles(post, 0, 0);
                guard.settle(post, post, post);
                lord.refreshPositionAndAngles(throne, 0, 0);
                lord.settle(throne, throne, throne);
                world.spawnEntity(guard);
                world.spawnEntity(lord);
                check(!War.muster(guard, state) && guard.faction() == b && !War.muster(lord, state) && lord.isAlive(), "in its own nation's hands a place keeps its guards and its lord");
                // The army arrives.
                War.Siege siege = War.besiege(world, state, town, v, 3);
                town.garrison = 2;
                siege.pinned = true;
                siege.stand = 3;
                War.second(world, state, siege);
                check(siege.shown && siege.attackers.size() == 2 && siege.defenders.size() == 2, "at a watched siege soldiers of both sides stand at the gate: " + siege.attackers.size() + " and " + siege.defenders.size());
                FolkEntity attacker = (FolkEntity) world.getEntity(siege.attackers.get(0)), defender = (FolkEntity) world.getEntity(siege.defenders.get(0)),
                        other = (FolkEntity) world.getEntity(siege.defenders.get(1));
                check(attacker != null && attacker.faction() == v && attacker.underArms() && attacker.look() == FolkEntity.Look.VALE_KNIGHT && attacker.getCommandTags().contains(Travel.TAG)
                        && Travel.live(attacker.getUuid()), "the attackers are the besieger's soldiers, under arms");
                check(defender != null && defender.faction() == b && defender.underArms() && defender.look() == FolkEntity.Look.HUMAN_GUARD, "the defenders are the holder's");
                War.second(world, state, siege);
                check(attacker.getTarget() instanceof FolkEntity t1 && t1.faction() == b && defender.getTarget() instanceof FolkEntity t2 && t2.faction() == v, "the two sides go for one another");
                check(War.muster(guard, state) == false && guard.faction() == b, "nothing changes inside while the fight is on");
                // A sellsword takes the army's side: each of the garrison he cuts down is one fewer, and both nations mark it.
                defender.damage(world.getDamageSources().playerAttack(p), 100000f);
                check(!defender.isAlive() && town.garrison == 1 && siege.defenders.size() == 1 && siege.forAttack.containsKey(p.getUuid()), "a defender's death is one off the garrison");
                check(state.standing(p, b) == withTown - 5 && state.standing(p, v) == withArmy + 2, "striking down a soldier in a battle costs standing with his nation and earns a little with its enemy: "
                        + (state.standing(p, b) - withTown) + ", " + (state.standing(p, v) - withArmy));
                other.damage(world.getDamageSources().playerAttack(p), 100000f);
                War.second(world, state, siege);
                check(!state.sieges.contains(siege) && town.holder == v && attacker.isRemoved() && !Travel.live(attacker.getUuid()), "with its garrison gone the town is the army's, and the battle is over");
                check(state.standing(p, v) >= withArmy + 14 && !p.getInventory().isEmpty(), "whoever fought for the victor is thanked and paid");
                // Inside, the guard is the victor's now, and the lord is gone into exile.
                check(!War.muster(guard, state) && guard.faction() == v && guard.look() == FolkEntity.Look.VALE_KNIGHT && guard.isAlive(), "the guards of a taken place are replaced by the victor's");
                check(War.muster(lord, state) && lord.isRemoved() && town.exiled == FolkEntity.Look.GUILDMASTER.ordinal() + 1, "its lord goes into exile");
                // Fresh guards are posted at the gate when somebody is there to see it.
                War.restore(world, state, town);
                long posted = world.getEntitiesByClass(FolkEntity.class, new net.minecraft.util.math.Box(gate).expand(6, 14, 6), e -> e.job() == FolkEntity.Job.GUARD && e.faction() == v && !e.underArms()).size();   // (the plot's roof counts as ground here)
                check(posted == 4 && town.posts == 0 && town.exiled != 0, "the gate is manned again by four of the holder's guards (the one inside and three new), not " + posted);
                // Taken back: the old standard, the old guards, and the lord home again.
                town.holder = null;
                War.restore(world, state, town);
                FolkEntity home = world.getEntitiesByClass(FolkEntity.class, new net.minecraft.util.math.Box(throne).expand(2), e -> e.job() == FolkEntity.Job.LEADER).stream().findFirst().orElse(null);
                check(home != null && home.look() == FolkEntity.Look.GUILDMASTER && home.faction() == b && town.exiled == 0, "when a place is its own again its lord comes home");
                check(!War.muster(guard, state) && guard.faction() == b && guard.look() == FolkEntity.Look.HUMAN_GUARD, "and its guards are its own again");
                // Refugees on a few blocks of road: bread is taken once, with thanks.
                BlockPos from = ctx.getAbsolutePos(new BlockPos(1, 2, 3)), to = ctx.getAbsolutePos(new BlockPos(1, 2, 7));
                Roads.Road lane = new Roads.Road(9500 + world.getRandom().nextInt(100000), Roads.kind("town"), from.getX(), from.getZ(), Roads.kind("hold"), to.getX(), to.getZ());
                state.roads.add(lane);
                Travel.Party fled = Travel.start(state, lane, Travel.Kind.REFUGEES, false, b);
                fled.pinned = true;
                fled.quiet = 1 << 20;
                Travel.show(world, state, fled);
                FolkEntity refugee = (FolkEntity) world.getEntity(fled.lead);
                check(fled.bodies.size() == 5 && refugee != null && !refugee.job().fights(), "refugees are four townsfolk and a beast with what they could carry, not " + fled.bodies.size());
                int before = state.standing(p, b);
                check(War.fed(refugee, p, state) && state.standing(p, b) == before, "with empty hands they only tell their story");
                p.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new ItemStack(Items.BREAD, 3));
                check(War.fed(refugee, p, state) && state.standing(p, b) == before + 3 && p.getMainHandStack().getCount() == 2, "bread given to refugees is taken and remembered");
                check(War.fed(refugee, p, state) && state.standing(p, b) == before + 3 && p.getMainHandStack().getCount() == 2, "but only once a band");
                check(!War.fed(guard, p, state), "nobody else is a refugee");
                Travel.end(world, state, fled);
                state.roads.remove(lane);
                home.discard();
                guard.discard();
                world.getEntitiesByClass(FolkEntity.class, new net.minecraft.util.math.Box(gate).expand(8, 14, 8), e -> e.job() == FolkEntity.Job.GUARD).forEach(net.minecraft.entity.Entity::discard);
            } finally {
                // (this test shares the server's world with the others: leave it at peace)
                state.sieges.removeIf(x -> x.place == town.key());
                state.wars.removeIf(w -> w.between(v, b));
                state.shift(v, b, relation - state.relation(v, b));
                state.places.remove(town.key());
            }
            ctx.complete();
        });
    }

    // War and Tensura: a spell is paid for in magicules (the land's first, then the caster's, never the last of them), healers give
    // them back, soldiers know their nation's skills and a captain is several soldiers' worth.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void warDrawsOnTensura(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            String fake = FakeTensura.class.getName();
            FolkEntity mage = FolkEntity.make(world, FolkEntity.Look.ELF_MAGE, FolkEntity.Job.SOLDIER, Faction.EVERGROVE);
            mage.refreshPositionAndAngles(ctx.getAbsolutePos(new BlockPos(1, 2, 1)), 0, 0);
            world.spawnEntity(mage);
            LivingEntity pig = ctx.spawnMob(EntityType.PIG, 1, 2, 7);
            check(Tensura.spend(mage, 300) && Tensura.draw(mage, 300) && !Tensura.restore(mage, 1) && !Tensura.learn(mage, "magic_resistance") && Tensura.train(mage, Faction.EVERGROVE, true) == 0,
                    "without Tensura a spell costs nothing, and there is nothing to restore or to learn");
            Tensura.pretend(fake, fake + "$Energy", fake + "$Area", fake + "$Skills");
            try {
                FakeTensura.POWER.put(mage.getUuid(), new double[]{1000, 500, 1000, 2000});
                FakeTensura.land = 400;
                check(Tensura.magicule(mage) == 1000 && Tensura.aura(mage) == 500 && Tensura.maxMagicule(mage) == 1000 && Tensura.maxAura(mage) == 2000, "magicules and aura are read through Tensura's names");
                check(Tensura.draw(mage, 300) && FakeTensura.land == 100 && Tensura.magicule(mage) == 1000, "a spell is paid for by the land where it has the magicules");
                check(Tensura.draw(mage, 300) && FakeTensura.land == 100 && Tensura.magicule(mage) == 700, "and by the caster where the land is spent");
                check(Tensura.draw(mage, 300) && Tensura.draw(mage, 300) && Tensura.magicule(mage) == 100 && !Tensura.draw(mage, 300) && !Tensura.spend(mage, 100) && Tensura.magicule(mage) == 100,
                        "nobody is taken to their last magicule (Tensura puts them to sleep): they just cannot cast");
                // A sorcerer run dry does not cast; with magicules again, she does.
                for (int i = 0; i < 80; i++) {
                    mage.caster.tick(mage, pig, e -> false, 7f);
                }
                check(!mage.caster.winding() && mage.caster.aim() == null, "a caster with no magicules left casts nothing");
                check(Tensura.restore(mage, 0.5) && Tensura.magicule(mage) == 600 && Tensura.aura(mage) == 1500, "rest gives back a share of the greatest magicules and aura");
                check(Tensura.restore(mage, 1) && Tensura.magicule(mage) == 1000 && Tensura.aura(mage) == 2000 && !Tensura.restore(mage, 1), "never more than the greatest (too much aura drives its owner mad)");
                boolean cast = false;
                for (int i = 0; i < 80 && !cast; i++) {
                    mage.caster.tick(mage, pig, e -> false, 7f);
                    cast = mage.caster.winding();
                }
                check(cast && Tensura.magicule(mage) == 1000 - Caster.COST, "with magicules to spend she casts, and it costs her " + Caster.COST);
                // Training, and a captain.
                check(Tensura.train(mage, Faction.EVERGROVE, false) == 3 && Tensura.knows(mage, "chant_annulment") && Tensura.knows(mage, "mana_manipulation") && !Tensura.knows(mage, "body_armor"),
                        "a soldier knows its nation's skills, and not another's");
                check(Tensura.train(mage, Faction.EVERGROVE, true) == 6 && Tensura.knows(mage, "coercion"), "the head of a nation has a lord's wards besides");
                for (Faction nation : Faction.NATIONS) {
                    check(Tensura.train(pig, nation, false) >= 2, "every nation trains its soldiers in something");
                }
                check(Tensura.empower(mage, 4) && Tensura.maxMagicule(mage) == 4000 && Tensura.magicule(mage) == 4000 && Tensura.maxAura(mage) == 8000 && Tensura.ep(fake, mage) == 12000,
                        "a captain is four soldiers' worth in magicules and aura, and so in EP");
                check(FakeTensura.dirtied > 0, "Tensura is told when somebody's energy is changed");
                // What the skills are worth in a fight.
                var ATTACK = net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE;
                var ARMOUR = net.minecraft.entity.attribute.EntityAttributes.GENERIC_ARMOR;
                FolkEntity dwarf = FolkEntity.make(world, FolkEntity.Look.DWARF_GUARD, FolkEntity.Job.SOLDIER, Faction.IRONHOLD);
                dwarf.refreshPositionAndAngles(ctx.getAbsolutePos(new BlockPos(3, 2, 3)), 0, 0);
                world.spawnEntity(dwarf);
                double attack = dwarf.getAttributeValue(ATTACK), armour = dwarf.getAttributeValue(ARMOUR);
                FakeTensura.POWER.put(dwarf.getUuid(), new double[]{4000, 2000, 4000, 2000});
                dwarf.train();
                check((dwarf.gifts() & FolkEntity.STRONG) != 0 && (dwarf.gifts() & FolkEntity.ARMOURED) != 0 && (dwarf.gifts() & FolkEntity.REGEN) == 0, "a dwarf comes out of training strong and armoured");
                check(dwarf.getAttributeValue(ATTACK) == attack + 2 && dwarf.getAttributeValue(ARMOUR) == armour + 5, "strength hits harder and body armour takes less");
                check(Tensura.maxMagicule(dwarf) == 4000 && Tensura.magicule(dwarf) == 4000, "training does not cost a soldier its magicules");
                check(dwarf.tryAttack(pig) | true && Tensura.aura(dwarf) == 1850 && dwarf.getAttributeValue(ATTACK) == attack + 2, "a blow with aura behind it costs 150 aura, and the strength is lent for that blow only");
                dwarf.tryAttack(pig);
                check(Tensura.aura(dwarf) == 1850, "not every blow is such a blow");
                FakeTensura.POWER.put(mage.getUuid(), new double[]{4000, 2000, 4000, 2000});
                mage.train();
                check(mage.caster.thrift == 0.5 && mage.caster.quick == 20, "an elf's mana manipulation halves the price of her spells and chant annulment hastens them");
                dwarf.discard();
            } finally {
                Tensura.pretend(null, null, null, null);
            }
            mage.discard();
            ctx.complete();
        });
    }

    // The wild creatures of 1.8.0: every kind has its model, pictures, sounds and Tensura files, and every skill of every kind
    // warns before it lands, does what it is for to an enemy that stands still, and spares its own kind standing beside it.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 600)
    public void wildCreaturesHaveSkills(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            zavi.livingworld.WildEntity.Kind[] all = zavi.livingworld.WildEntity.Kind.values();
            check(all.length >= 15, "there should be at least fifteen wild creatures, not " + all.length);
            int weak = 0, strong = 0, fliers = 0, speakers = 0;
            for (zavi.livingworld.WildEntity.Kind k : all) {
                weak += k.tier == 0 ? 1 : 0;
                strong += k.tier == 2 ? 1 : 0;
                fliers += k.fly ? 1 : 0;
                speakers += k.voice ? 1 : 0;
                check(zavi.livingworld.WildEntity.TYPES.get(k) != null && k.skills.length >= 2 && k.knows.length >= 1, k.id + " is not whole");
                for (String file : new String[]{"/assets/living_world/wild/" + k.id + ".json", "/assets/living_world/textures/entity/wild/" + k.id + ".png",
                        "/data/living_world/entity_existence/" + k.id + ".json", "/data/living_world/loot_table/entities/" + k.id + ".json",
                        "/assets/living_world/models/item/" + k.id + "_spawn_egg.json"}) {
                    check(LivingWorld.class.getResource(file) != null, k.id + " has no " + file);
                }
                for (String moment : new String[]{"idle", "hurt", "death", "skill"}) {
                    check(zavi.livingworld.Sounds.effect("wild_" + k.id + "_" + moment) != null, k.id + " has no " + moment + " sound");
                }
                if (k.voice) {
                    for (String moment : new String[]{"alert", "skill", "death"}) {
                        check(zavi.livingworld.Sounds.voice("wild_" + k.id, moment) != null
                                && LivingWorld.class.getResource("/assets/living_world/sounds/voice/wild_" + k.id + "/" + moment + ".ogg") != null, k.id + " has no line for " + moment);
                    }
                }
                check(Registries.ITEM.containsId(LivingWorld.id(k.id + "_spawn_egg")), k.id + " has no spawn egg");
                if (k.raises != null) {
                    check(zavi.livingworld.WildEntity.Kind.of(k.raises).id.equals(k.raises), k.id + " raises something unknown");
                }
            }
            check(weak >= 4 && strong >= 4 && fliers >= 3 && speakers >= 5, "weak " + weak + ", strong " + strong + ", fliers " + fliers + ", speakers " + speakers);
            java.util.Set<zavi.livingworld.WildEntity.Skill> used = java.util.EnumSet.noneOf(zavi.livingworld.WildEntity.Skill.class);
            StringBuilder wrong = new StringBuilder();
            for (zavi.livingworld.WildEntity.Kind k : all) {
                for (zavi.livingworld.WildEntity.Skill skill : k.skills) {
                    used.add(skill);
                    zavi.livingworld.WildEntity e = ctx.spawnEntity(zavi.livingworld.WildEntity.TYPES.get(k), 2, 1, 2);
                    e.setAiDisabled(true);
                    zavi.livingworld.WildEntity friend = ctx.spawnEntity(zavi.livingworld.WildEntity.TYPES.get(k), 4, 1, 4);
                    friend.setAiDisabled(true);
                    MobEntity golem = ctx.spawnEntity(EntityType.IRON_GOLEM, 3, 1, 6);
                    golem.setAiDisabled(true);
                    Vec3d look = e.getEyePos().subtract(golem.getEyePos());   // the golem looks straight at it (a gaze only catches one who does)
                    golem.setYaw((float) (Math.atan2(look.z, look.x) * 180 / Math.PI) - 90);
                    golem.setPitch((float) (-Math.atan2(look.y, Math.sqrt(look.x * look.x + look.z * look.z)) * 180 / Math.PI));
                    golem.setHeadYaw(golem.getYaw());
                    e.setTarget(golem);
                    float before = golem.getHealth(), friendBefore = friend.getHealth();
                    Vec3d stood = e.getPos();
                    e.cast(skill, golem);
                    check(e.lastCast == skill && e.stance() != zavi.livingworld.WildEntity.NONE, k.id + " does not show that it is doing something");
                    float atOnce = golem.getHealth();
                    boolean leapt = false, tugged = false;
                    for (int t = 0; t < 110; t++) {
                        golem.timeUntilRegen = 0;
                        e.tickForTest();
                        leapt |= e.getVelocity().y > 0.3;
                        tugged |= golem.getVelocity().horizontalLengthSquared() > 0.01;
                    }
                    String what = k.id + " " + skill;
                    if (atOnce < before) {
                        wrong.append(what).append(" lands with no warning; ");
                    }
                    switch (skill) {
                        case POUNCE -> {
                            if (!leapt) {
                                wrong.append(what).append(" never left the ground; ");
                            }
                        }
                        case HOWL -> {
                            if (!friend.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.SPEED)) {
                                wrong.append(what).append(" did nothing for its pack; ");
                            }
                        }
                        case CURSE -> {
                            if (!golem.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.WEAKNESS)) {
                                wrong.append(what).append(" weakened nobody; ");
                            }
                        }
                        case RAISE -> {
                            if (world.getEntitiesByClass(zavi.livingworld.WildEntity.class, e.getBoundingBox().expand(8), r -> r.getCommandTags().contains(zavi.livingworld.WildEntity.RAISED)
                                    && r.kind().id.equals(k.raises)).size() != 2) {
                                wrong.append(what).append(" did not call up two of its servants; ");
                            }
                        }
                        case LURE -> {
                            if (!tugged) {
                                wrong.append(what).append(" drew nobody in; ");
                            }
                        }
                        default -> {
                            if (golem.getHealth() >= before) {
                                wrong.append(what).append(" never hurt its enemy; ");
                            }
                        }
                    }
                    if (skill == zavi.livingworld.WildEntity.Skill.GAZE && !golem.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.BLINDNESS)) {
                        wrong.append(what).append(" did not blind one who looked; ");
                    }
                    if (skill == zavi.livingworld.WildEntity.Skill.BURROW && (e.stance() == zavi.livingworld.WildEntity.BURROWED || e.squaredDistanceTo(golem) > 4 + k.width * k.width)) {
                        wrong.append(what).append(" did not come up under its enemy; ");
                    }
                    if ((skill == zavi.livingworld.WildEntity.Skill.CHARGE || skill == zavi.livingworld.WildEntity.Skill.DIVE) && e.getPos().squaredDistanceTo(stood) < 4) {
                        wrong.append(what).append(" did not move; ");
                    }
                    if (friend.getHealth() < friendBefore) {
                        wrong.append(what).append(" hurt its own kind; ");
                    }
                    if (e.marked() != 0) {
                        wrong.append(what).append(" left something hanging; ");
                    }
                    world.getEntitiesByClass(zavi.livingworld.WildEntity.class, golem.getBoundingBox().expand(30), w -> true).forEach(net.minecraft.entity.Entity::discard);
                    world.getEntitiesByClass(net.minecraft.entity.LightningEntity.class, golem.getBoundingBox().expand(30), w -> true).forEach(net.minecraft.entity.Entity::discard);
                    golem.discard();
                }
            }
            check(wrong.length() == 0, wrong.toString());
            check(used.size() == zavi.livingworld.WildEntity.Skill.values().length, "a skill nobody has: " + used);
            // A gaze does nothing to one who looks away.
            zavi.livingworld.WildEntity gazer = ctx.spawnEntity(zavi.livingworld.WildEntity.TYPES.get(zavi.livingworld.WildEntity.Kind.GAZER), 2, 1, 2);
            gazer.setAiDisabled(true);
            MobEntity golem = ctx.spawnEntity(EntityType.IRON_GOLEM, 3, 1, 6);
            golem.setAiDisabled(true);
            Vec3d away = golem.getEyePos().subtract(gazer.getEyePos());
            golem.setYaw((float) (Math.atan2(away.z, away.x) * 180 / Math.PI) - 90);
            golem.setHeadYaw(golem.getYaw());
            gazer.cast(zavi.livingworld.WildEntity.Skill.GAZE, golem);
            for (int t = 0; t < 40; t++) {
                gazer.tickForTest();
            }
            check(!golem.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.BLINDNESS), "a gaze caught one who was looking away");
            gazer.discard();
            // What a sorcerer calls up leaves nothing; a burrowed creature cannot be struck.
            zavi.livingworld.WildEntity worm = ctx.spawnEntity(zavi.livingworld.WildEntity.TYPES.get(zavi.livingworld.WildEntity.Kind.CRAWLER), 2, 1, 2);
            worm.setAiDisabled(true);
            worm.cast(zavi.livingworld.WildEntity.Skill.BURROW, golem);
            check(worm.stance() == zavi.livingworld.WildEntity.BURROWED && !worm.damage(world.getDamageSources().generic(), 10), "a burrowed creature was struck");
            worm.discard();
            // Beside Tensura: a skill is paid for in magicules, and a creature without them only bites; the soul-eaters' blows reach the soul.
            String fake = FakeTensura.class.getName();
            Tensura.pretend(fake, fake + "$Energy", fake + "$Area", fake + "$Skills");
            Tensura.harm = fake;
            try {
                for (zavi.livingworld.WildEntity.Kind k : new zavi.livingworld.WildEntity.Kind[]{zavi.livingworld.WildEntity.Kind.SOUL_STAG, zavi.livingworld.WildEntity.Kind.RIME_DRAKE}) {
                    FakeTensura.SOUL.remove(golem.getUuid());
                    zavi.livingworld.WildEntity striker = ctx.spawnEntity(zavi.livingworld.WildEntity.TYPES.get(k), 2, 1, 2);
                    striker.setAiDisabled(true);
                    golem.setHealth(golem.getMaxHealth());
                    striker.cast(k.soul ? zavi.livingworld.WildEntity.Skill.NOVA : zavi.livingworld.WildEntity.Skill.TAIL, golem);
                    for (int t = 0; t < 60; t++) {
                        golem.timeUntilRegen = 0;
                        striker.tickForTest();
                    }
                    Float took = FakeTensura.SOUL.get(golem.getUuid());
                    check(k.soul ? took != null && striker.soulStruck > 0 : took == null, k.id + " and the soul: " + took);
                    striker.discard();
                }
                check(zavi.livingworld.WildEntity.Kind.WISP.cost() < zavi.livingworld.WildEntity.Kind.GAZER.cost() && zavi.livingworld.WildEntity.Kind.GAZER.cost() < zavi.livingworld.WildEntity.Kind.RIME_DRAKE.cost(),
                        "a stronger creature's skill should cost more magicules");
            } finally {
                Tensura.pretend(null, null, null, null);
                Tensura.harm = "io.github.manasmods.tensura.damage.TensuraDamageHelper";
            }
            golem.discard();
            ctx.complete();
        });
    }

    // The villains of the halls: every one of the twelve, every one of its moves, lands on an enemy that stands still for it,
    // spares another villain standing beside, and each speaks when it should.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 600)
    public void villainsFightAndSpeak(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            zavi.livingworld.VillainEntity.Who[] all = zavi.livingworld.VillainEntity.Who.values();
            check(all.length == 12, "there should be twelve villains");
            for (zavi.livingworld.VillainEntity.Who w : all) {
                check(w.moves.length == 3 && w.knows.length == 3, w.id + " has not three moves and three skills");
                for (String moment : zavi.livingworld.VillainEntity.MOMENTS) {
                    check(zavi.livingworld.Sounds.voice(w.voice(), moment) != null, w.id + " has no voice for " + moment);
                    check(LivingWorld.class.getResource("/assets/living_world/sounds/voice/" + w.voice() + "/" + moment + ".ogg") != null, w.id + "'s line for " + moment + " has no file");
                }
                check(LivingWorld.class.getResource("/assets/living_world/textures/entity/villain_" + w.id + ".png") != null, w.id + " has no picture");
            }
            StringBuilder wrong = new StringBuilder();
            for (zavi.livingworld.VillainEntity.Who w : all) {
                for (zavi.livingworld.VillainEntity.Move move : w.moves) {
                    zavi.livingworld.VillainEntity v = ctx.spawnEntity(LivingWorld.VILLAIN, 2, 1, 2);
                    v.become(w, 30);
                    v.setAiDisabled(true);
                    zavi.livingworld.VillainEntity friend = ctx.spawnEntity(LivingWorld.VILLAIN, 3, 1, 4);
                    friend.become(w, 30);
                    friend.setAiDisabled(true);
                    MobEntity golem = ctx.spawnEntity(EntityType.IRON_GOLEM, 3, 1, 6);
                    golem.setAiDisabled(true);
                    float before = golem.getHealth(), friendBefore = friend.getHealth();
                    v.cast(move, golem);
                    check(v.stance() == zavi.livingworld.VillainEntity.CAST, w.id + " does not show that it is casting");
                    float atOnce = golem.getHealth();
                    for (int t = 0; t < 90; t++) {
                        golem.timeUntilRegen = 0;
                        v.tickForTest();
                        for (zavi.livingworld.VillainEntity ghost : world.getEntitiesByClass(zavi.livingworld.VillainEntity.class, v.getBoundingBox().expand(20), zavi.livingworld.VillainEntity::phantom)) {
                            ghost.tickForTest();
                        }
                    }
                    if (move != zavi.livingworld.VillainEntity.Move.BOLTS && move != zavi.livingworld.VillainEntity.Move.BLINK && atOnce < before) {
                        wrong.append(w.id).append(' ').append(move).append(" lands with no warning; ");
                    }
                    if (golem.getHealth() >= before) {
                        wrong.append(w.id).append(' ').append(move).append(" never hurt its enemy; ");
                    }
                    if (friend.getHealth() < friendBefore) {
                        wrong.append(w.id).append(' ').append(move).append(" hurt another villain; ");
                    }
                    world.getEntitiesByClass(zavi.livingworld.VillainEntity.class, v.getBoundingBox().expand(24), e -> true).forEach(net.minecraft.entity.Entity::discard);
                    golem.discard();
                }
            }
            check(wrong.length() == 0, wrong.toString());
            // Each one's great skill: it too lands on its enemy, after a warning, and spares a villain beside.
            for (zavi.livingworld.VillainEntity.Who w : all) {
                check(zavi.livingworld.Sounds.effect("ult_" + w.id) != null && LivingWorld.class.getResource("/assets/living_world/sounds/sfx/ult_" + w.id + ".ogg") != null, w.id + "'s great skill has no sound");
                zavi.livingworld.VillainEntity v = ctx.spawnEntity(LivingWorld.VILLAIN, 2, 1, 2);
                v.become(w, 30);
                v.setAiDisabled(true);
                zavi.livingworld.VillainEntity friend = ctx.spawnEntity(LivingWorld.VILLAIN, 3, 1, 4);
                friend.become(w, 30);
                friend.setAiDisabled(true);
                MobEntity golem = ctx.spawnEntity(EntityType.IRON_GOLEM, 3, 1, 6);
                golem.setAiDisabled(true);
                float before = golem.getHealth(), friendBefore = friend.getHealth(), least = before;
                v.great(golem);
                float atOnce = golem.getHealth();
                for (int t = 0; t < 170; t++) {
                    golem.timeUntilRegen = 0;
                    least = Math.min(least, golem.getHealth());
                    golem.setHealth(golem.getMaxHealth());   // (it must live to the end of the skill)
                    v.tickForTest();
                    for (zavi.livingworld.VillainEntity ghost : world.getEntitiesByClass(zavi.livingworld.VillainEntity.class, golem.getBoundingBox().expand(24), zavi.livingworld.VillainEntity::phantom)) {
                        ghost.tickForTest();
                    }
                    least = Math.min(least, golem.getHealth());
                }
                if (atOnce < before || least >= before) {
                    wrong.append(w.id).append("'s great skill ").append(atOnce < before ? "lands with no warning; " : "never hurt its enemy; ");
                }
                if (friend.getHealth() < friendBefore) {
                    wrong.append(w.id).append("'s great skill hurt another villain; ");
                }
                world.getEntitiesByClass(zavi.livingworld.VillainEntity.class, golem.getBoundingBox().expand(30), e -> true).forEach(net.minecraft.entity.Entity::discard);
                golem.discard();
            }
            check(wrong.length() == 0, wrong.toString());
            // It speaks when first struck, at half its health and when it dies; no blow takes more than a twelfth of it; an illusion is gone at a touch.
            zavi.livingworld.VillainEntity v = ctx.spawnEntity(LivingWorld.VILLAIN, 4, 1, 4);
            v.become(zavi.livingworld.VillainEntity.Who.COUNT, 10);
            v.setAiDisabled(true);
            MobEntity golem = ctx.spawnEntity(EntityType.IRON_GOLEM, 5, 1, 6);
            golem.setAiDisabled(true);
            v.damage(world.getDamageSources().generic(), 5);
            check(v.said.equals("enter") && v.getHealth() < v.getMaxHealth(), "a villain struck for the first time said: " + v.said);
            v.timeUntilRegen = 0;
            float was = v.getHealth();
            v.damage(world.getDamageSources().generic(), 100000);
            check(Math.abs(was - v.getHealth() - v.getMaxHealth() * zavi.livingworld.VillainEntity.HIT_CAP) < 0.01, "one great blow took " + (was - v.getHealth()) + " of a villain's " + v.getMaxHealth());
            for (int i = 0; i < 8 && !v.said.equals("half"); i++) {
                v.timeUntilRegen = 0;
                v.damage(world.getDamageSources().generic(), 100000);
            }
            check(v.said.equals("half") && v.isAlive() && v.getHealth() < v.getMaxHealth() / 2, "a villain at half its health said: " + v.said);
            v.timeUntilRegen = 0;
            check(!v.damage(world.getDamageSources().inWall(), 50) && !v.damage(world.getDamageSources().fall(), 50), "a villain can be hurt by a wall or a fall");
            // Nobody tricks it: left unable to reach its enemy, it goes to them.
            golem.refreshPositionAndAngles(v.getX() + 9, v.getY(), v.getZ(), 0, 0);
            for (int i = 0; i < 6 && v.freed == 0; i++) {
                v.watch(golem);
            }
            check(v.freed == 1 && v.squaredDistanceTo(golem) < 16, "a villain that could not reach its enemy stayed where it was, " + Math.sqrt(v.squaredDistanceTo(golem)) + " away");
            // It rises to meet a challenger far above it, and not one below.
            check(zavi.livingworld.VillainEntity.risen(100000, 50000) == 1 && Math.abs(zavi.livingworld.VillainEntity.risen(100000, 1000000) - Math.pow(10, 0.6)) < 0.001
                    && zavi.livingworld.VillainEntity.risen(100000, 1e12) == 10 && zavi.livingworld.VillainEntity.risen(0, 1e9) == 1, "a villain does not rise as it should");
            // Beside Tensura, the Count's blows reach the soul; the Warlord's do not.
            String fake = FakeTensura.class.getName();
            Tensura.pretend(fake, fake + "$Energy", fake + "$Area", fake + "$Skills");
            Tensura.harm = fake;
            try {
                FakeTensura.EP.put(golem.getUuid(), 5000.0);
                for (zavi.livingworld.VillainEntity.Who w : new zavi.livingworld.VillainEntity.Who[]{zavi.livingworld.VillainEntity.Who.WARLORD, zavi.livingworld.VillainEntity.Who.COUNT}) {
                    FakeTensura.SOUL.remove(golem.getUuid());
                    zavi.livingworld.VillainEntity striker = ctx.spawnEntity(LivingWorld.VILLAIN, 2, 1, 2);
                    striker.become(w, 10);
                    striker.setAiDisabled(true);
                    golem.refreshPositionAndAngles(striker.getX() + 1, striker.getY(), striker.getZ() + 3, 0, 0);
                    golem.setHealth(golem.getMaxHealth());
                    striker.cast(zavi.livingworld.VillainEntity.Move.BOLTS, golem);
                    for (int t = 0; t < 40; t++) {
                        golem.timeUntilRegen = 0;
                        striker.tickForTest();
                    }
                    Float took = FakeTensura.SOUL.get(golem.getUuid());
                    check(w.soul ? took != null && took >= 30 && striker.soulStruck > 0 : took == null, w.id + " and the soul: " + took);
                    striker.discard();
                }
            } finally {
                Tensura.pretend(null, null, null, null);
                Tensura.harm = "io.github.manasmods.tensura.damage.TensuraDamageHelper";
                FakeTensura.EP.remove(golem.getUuid());
            }
            v.timeUntilRegen = 0;
            v.damage(world.getDamageSources().genericKill(), 9999);
            check(v.said.equals("death") && !v.isAlive(), "a dying villain said: " + v.said);
            zavi.livingworld.VillainEntity caster = ctx.spawnEntity(LivingWorld.VILLAIN, 2, 1, 2);
            caster.become(zavi.livingworld.VillainEntity.Who.MIRROR, 10);
            caster.setAiDisabled(true);
            caster.cast(zavi.livingworld.VillainEntity.Move.DECOYS, golem);
            java.util.List<zavi.livingworld.VillainEntity> ghosts = world.getEntitiesByClass(zavi.livingworld.VillainEntity.class, golem.getBoundingBox().expand(12), zavi.livingworld.VillainEntity::phantom);
            check(!ghosts.isEmpty(), "the Mirror Lord made no illusions");
            ghosts.get(0).damage(world.getDamageSources().mobAttack(golem), 1);
            check(ghosts.get(0).isRemoved(), "an illusion survived a touch");
            world.getEntitiesByClass(zavi.livingworld.VillainEntity.class, golem.getBoundingBox().expand(24), e -> true).forEach(net.minecraft.entity.Entity::discard);
            golem.discard();
            ctx.complete();
        });
    }

    // Monster territories: where they lie is fixed by the world, a pack and its leader stand on their ground, the leader's death
    // empties it, a successor or a neighbour takes it, and a pack left alone grows.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 200)
    public void territoriesLiveAndChange(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            MinecraftServer server = world.getServer();
            WorldState state = WorldState.of(server);
            // Where: the same every time, inside its cell, about as often as the setting says, and by the country.
            int some = 0;
            for (int cx = -20; cx < 20; cx++) {
                for (int cz = -20; cz < 20; cz++) {
                    int[] a = Ecology.candidate(1234L, cx, cz, 0.4), b = Ecology.candidate(1234L, cx, cz, 0.4);
                    check((a == null) == (b == null) && (a == null || java.util.Arrays.equals(a, b)), "a cell's territory is not the same twice");
                    if (a != null) {
                        some++;
                        check(Math.floorDiv(a[0], Ecology.CELL) == cx && Math.floorDiv(a[1], Ecology.CELL) == cz && a[2] >= 0 && a[2] <= 2, "a territory lies outside its cell");
                    }
                    check(Ecology.candidate(1234L, cx, cz, 0) == null, "territories with the chance at nothing");
                }
            }
            check(some > 520 && some < 760, "four cells in ten should hold a territory: " + some + " of 1600");
            check(Ecology.kindFor("swamp", 0) == Ecology.Kind.SERPENTS && Ecology.kindFor("deep_ocean", 1) == null && Ecology.kindFor("river", 0) == null
                    && Ecology.kindFor("dark_forest", 1) == Ecology.Kind.SPIDERS && Ecology.kindFor("snowy_taiga", 0) == Ecology.Kind.WOLVES && Ecology.kindFor("some_mods_land", 0) != null, "the wrong pack for the country");
            BlockPos here = ctx.getAbsolutePos(new BlockPos(4, 1, 4));
            Ecology.Territory old = state.territories.get(Ecology.cellOf(here.getX(), here.getZ()));
            if (old != null) {
                Ecology.vanish(world, old);
            }
            Ecology.Territory t = Ecology.make(state, here, Ecology.Kind.SPIDERS, 1);
            Ecology.Territory far = null;
            try {
                check(t.pack == 6 && t.radius() == 52 && !t.name.isEmpty() && Ecology.at(state, here.add(30, 0, 0)) == t && Ecology.at(state, here.add(80, 0, 0)) != t, "a great brood: " + t.pack + ", " + t.radius());
                // In the flesh: the pack and its leader, who is bigger, tougher and named.
                Ecology.appear(world, state, t);
                check(t.bodies.size() == 6 && t.leaderBody != null && t.built, "six and a leader should stand there: " + t.bodies.size());
                MobEntity leader = (MobEntity) world.getEntity(t.leaderBody);
                check(leader != null && leader.getCustomName() != null && leader.getCustomName().getString().contains(t.name) && leader.getCustomName().getString().contains("Great Spider Brood"), "the leader has no name");
                check(Math.abs(leader.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_SCALE) - 1.4) < 0.01, "the leader is no bigger");
                MobEntity plain = EntityType.SPIDER.create(world);
                check(Math.abs(leader.getMaxHealth() - plain.getMaxHealth() * 3) < 0.01 && leader.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE)
                        == plain.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE) + 5, "a great leader has three times the health and five more to its blow: " + leader.getMaxHealth());
                check(Travel.live(leader.getUuid()), "the pack is not counted among those in the flesh");
                // Put away and brought back: the same number, the leader's wounds kept.
                leader.setHealth(leader.getMaxHealth() / 2);
                Ecology.tickForTest(world, state, t);
                Ecology.vanish(world, t);
                check(!t.shown && t.bodies.isEmpty() && leader.isRemoved() && Math.abs(t.health - 0.5) < 0.02, "the pack was not put away whole: " + t.health);
                Ecology.appear(world, state, t);
                leader = (MobEntity) world.getEntity(t.leaderBody);
                check(t.bodies.size() == 6 && Math.abs(leader.getHealth() - leader.getMaxHealth() / 2) < 1, "the leader forgot its wounds: " + leader.getHealth());
                // One of the pack dies: one fewer, for good.
                MobEntity one = null;
                for (UUID id : t.bodies) {
                    if (world.getEntity(id) instanceof MobEntity m) {
                        one = m;
                        break;
                    }
                }
                check(one != null, "none of the pack could be found");
                one.damage(world.getDamageSources().genericKill(), 9999);
                check(t.pack == 5 && t.bodies.size() == 5, "a dead spider is still counted: " + t.pack);
                // The leader dies by a player's hand: the ground is leaderless, half the pack is gone, the world hears of it.
                ServerPlayerEntity hunter = someone(ctx, "Hunter", 4, 4);
                String name = t.name;
                leader.damage(world.getDamageSources().playerAttack(hunter), 99999);
                check(t.leaderless && t.leaderBody == null && t.pack == 2 && t.bodies.size() == 2 && t.stage == 0 && t.until > state.day, "the leader's death changed nothing: " + t.pack + ", " + t.stage);
                check(state.news.stream().anyMatch(n -> n.contains(name) && n.contains("is dead") && n.contains("Hunter")), "nobody heard of the leader's death");
                Ecology.vanish(world, t);
                Ecology.appear(world, state, t);
                check(t.leaderBody == null && t.bodies.size() == 2, "a leaderless ground has a leader");
                // Days pass. Before its time nothing; then a young leader of the same kind (no neighbour is near).
                Ecology.day(server, state, world.getRandom());
                check(t.leaderless, "a successor came at once");
                t.until = state.day;
                Ecology.day(server, state, world.getRandom());
                check(!t.leaderless && t.kind == Ecology.Kind.SPIDERS && t.stage == 0 && t.pack >= 3 && !t.name.isEmpty() && !t.shown, "no young leader rose: " + t.kind + ", " + t.pack);
                // Left alone it grows: great after the set days, ancient after as many again, and then no further.
                int days = LivingWorld.settings().territoryGrowDays;
                for (int i = 0; i < days; i++) {
                    Ecology.day(server, state, world.getRandom());
                }
                check(t.stage == 1 && t.pack >= 5, "not great after " + days + " days: " + t.stage + ", " + t.pack);
                for (int i = 0; i < days * 3; i++) {
                    Ecology.day(server, state, world.getRandom());
                }
                check(t.stage == 2 && t.pack == 9 && t.radius() == 64, "not ancient: " + t.stage + ", " + t.pack);
                Ecology.appear(world, state, t);
                leader = (MobEntity) world.getEntity(t.leaderBody);
                check(leader.getCustomName().getString().contains("Ancient") && Math.abs(leader.getMaxHealth() - plain.getMaxHealth() * 4.5) < 0.01, "an ancient leader is no stronger: " + leader.getMaxHealth());
                Ecology.vanish(world, t);
                // A strong neighbour of another kind sometimes takes an empty ground, and sometimes the old kind keeps it.
                far = Ecology.make(state, here.add(500, 0, 0), Ecology.Kind.WOLVES, 2);
                boolean taken = false, kept = false;
                for (int i = 0; i < 60 && !(taken && kept); i++) {
                    t.kind = Ecology.Kind.SPIDERS;
                    t.leaderless = true;
                    Ecology.succeed(world, state, t, world.getRandom());
                    check(!t.leaderless && t.stage == 0, "the ground stayed empty");
                    taken |= t.kind == Ecology.Kind.WOLVES;
                    kept |= t.kind == Ecology.Kind.SPIDERS;
                }
                check(taken && kept, "a neighbour should sometimes move in and sometimes not: " + taken + ", " + kept);
                // Kept with the world.
                t.kind = Ecology.Kind.SERPENTS;
                t.stage = 2;
                t.pack = 7;
                t.age = 3;
                t.health = 0.4;
                WorldState again = WorldState.readForTest(state.writeNbt(new NbtCompound(), server.getRegistryManager()), server.getRegistryManager());
                Ecology.Territory back = again.territories.get(t.cell);
                check(back != null && back.kind == Ecology.Kind.SERPENTS && back.stage == 2 && back.pack == 7 && back.age == 3 && back.x == t.x && back.z == t.z && back.name.equals(t.name)
                        && Math.abs(back.health - 0.4) < 0.001 && !back.leaderless && back.built && again.territories.size() == state.territories.size(), "a territory was not kept with the world");
                check(WorldState.readForTest(new NbtCompound(), server.getRegistryManager()).territories.isEmpty(), "an older save should load with no territories");
            } finally {
                Ecology.vanish(world, t);
                state.territories.remove(t.cell);
                if (far != null) {
                    state.territories.remove(far.cell);
                }
            }
            ctx.complete();
        });
    }

    /** Whether somebody could walk from a floor's way in to its way on (the stone itself is touched from beside it). */
    private static boolean walkable(ServerWorld lab, Labyrinth.Spec spec, BlockPos[] found) {
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        queue.add(spec.arrival());
        seen.add(spec.arrival());
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            for (net.minecraft.util.math.Direction d : net.minecraft.util.math.Direction.Type.HORIZONTAL) {
                BlockPos n = p.offset(d);
                if (lab.getBlockState(n).isOf(LivingWorld.LABYRINTH_DESCENT)) {
                    found[0] = n;
                    return true;
                }
                if (seen.size() < 20000 && lab.getBlockState(n).isAir() && lab.getBlockState(n.up()).isAir() && seen.add(n)) {
                    queue.add(n);
                }
            }
        }
        return false;
    }

    // The Labyrinth: its own dimension, floors that are mazes one can walk through, creatures as strong as the floor is deep, a warden's
    // hall every tenth floor whose way on is sealed until the warden is dead, floors built afresh, vaults, and all of it kept.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 400)
    public void labyrinthHasAHundredFloors(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        MinecraftServer server = world.getServer();
        ServerWorld lab = world;   // (the test server has no dimensions but the plain game's: the floors are built in its overworld, high in the air)
        WorldState state = WorldState.of(server);
        Labyrinth.Data data = state.labyrinth;
        int[] floors = {1, 10, 55, 100};
        for (int f : floors) {   // creatures only live where the world is awake
            Labyrinth.Spec spec = Labyrinth.floor(f);
            for (int cx = spec.ox() >> 4; cx <= (spec.ox() + spec.size()) >> 4; cx++) {
                for (int cz = spec.oz() >> 4; cz <= (spec.oz() + spec.size()) >> 4; cz++) {
                    lab.setChunkForced(cx, cz, true);
                }
            }
        }
        ctx.runAtTick(10, () -> named(() -> {
            Labyrinth.pretend(world.getRegistryKey());
            try {
                // What is where.
                check(!Labyrinth.floor(9).boss() && Labyrinth.floor(10).boss() && !Labyrinth.floor(10).last() && Labyrinth.floor(100).boss() && Labyrinth.floor(100).last(), "the wardens' halls are every tenth floor");
                check(Labyrinth.floor(1).cells() == 7 && Labyrinth.floor(55).cells() == 11 && Labyrinth.floor(90).cells() == 13 && Labyrinth.floor(10).size() == Labyrinth.HALL, "floors do not grow with depth");
                for (int f : floors) {
                    Labyrinth.Spec at = Labyrinth.at(data, Labyrinth.floor(f).arrival());
                    check(at != null && at.index() == f && at.lane() == 0, "floor " + f + " is not found from where one arrives on it");
                }
                check(Labyrinth.at(data, new BlockPos(0, 64, 0)) == null && Labyrinth.at(data, new BlockPos(101 * 1024, 64, 0)) == null, "there is a floor 0 or 101");
                Labyrinth.Run run = new Labyrinth.Run();
                check(Labyrinth.mayStart(run, 1) && !Labyrinth.mayStart(run, 11) && !Labyrinth.mayStart(run, 5), "a newcomer may start anywhere but the top");
                run.checkpoint = 20;
                check(Labyrinth.mayStart(run, 11) && Labyrinth.mayStart(run, 21) && !Labyrinth.mayStart(run, 31) && !Labyrinth.mayStart(run, 12), "a checkpoint opens the wrong floors");
                // A maze floor: closed all round, a way out where one arrives, a way on that can be walked to, creatures and chests.
                for (int f : new int[]{1, 55}) {
                    Labyrinth.Spec spec = Labyrinth.floor(f);
                    Labyrinth.build(lab, data, spec);
                    BlockPos a = spec.arrival();
                    check(lab.getBlockState(a).isAir() && lab.getBlockState(a.up()).isAir() && !lab.getBlockState(a.down()).isAir(), "floor " + f + ": nowhere to stand on arriving");
                    check(lab.getBlockState(new BlockPos(spec.ox() + 1, 64, spec.oz() + 1)).isOf(LivingWorld.LABYRINTH_RETURN), "floor " + f + ": no way out where one arrives");
                    for (int i = 0; i < spec.size(); i++) {
                        for (int y = 64; y < 69; y++) {
                            check(!lab.getBlockState(new BlockPos(spec.ox() + i, y, spec.oz())).isAir() && !lab.getBlockState(new BlockPos(spec.ox(), y, spec.oz() + i)).isAir()
                                    && !lab.getBlockState(new BlockPos(spec.ox() + i, y, spec.oz() + spec.size() - 1)).isAir() && !lab.getBlockState(new BlockPos(spec.ox() + spec.size() - 1, y, spec.oz() + i)).isAir(),
                                    "floor " + f + " has a hole in its outer wall");
                        }
                        check(!lab.getBlockState(new BlockPos(spec.ox() + i, 69, spec.oz() + i)).isAir(), "floor " + f + " has no roof");
                    }
                    BlockPos[] way = new BlockPos[1];
                    check(walkable(lab, spec, way), "floor " + f + ": the way on cannot be walked to");
                    check(Math.abs(way[0].getX() - a.getX()) + Math.abs(way[0].getZ() - a.getZ()) >= 4, "floor " + f + ": the way on is where the way in is");   // (it is the furthest cell to walk to, which can still be a wall away)
                    check(!Labyrinth.SPAWNED.isEmpty(), "floor " + f + " is empty of creatures");
                    int chests = 0;
                    for (BlockPos p : BlockPos.iterate(spec.ox(), 64, spec.oz(), spec.ox() + spec.size(), 64, spec.oz() + spec.size())) {
                        if (lab.getBlockState(p).isOf(Blocks.CHEST)) {
                            chests++;
                            check(lab.getBlockEntity(p) instanceof net.minecraft.block.entity.ChestBlockEntity c && !c.isEmpty(), "floor " + f + ": an empty chest");
                        }
                    }
                    check(chests == Labyrinth.chests, "floor " + f + ": " + chests + " chests stand where " + Labyrinth.chests + " were put");
                    for (MobEntity m : Labyrinth.SPAWNED) {
                        check(m.isAlive() && m.getCommandTags().contains("lw_floor") && m.getCommandTags().contains("lw_d" + f) && lab.getBlockState(m.getBlockPos()).isAir()
                                && Labyrinth.at(data, m.getBlockPos()).index() == f, "floor " + f + ": a creature is not where or what it should be");
                        MobEntity plain = (MobEntity) m.getType().create(lab);
                        check(Math.abs(m.getMaxHealth() - plain.getMaxHealth() * (1 + f * 0.04)) < 0.01, "floor " + f + ": a creature's health is " + m.getMaxHealth() + ", its kind's " + plain.getMaxHealth());
                    }
                    // The same floor built again is the same floor; built afresh, the old creatures are gone.
                    java.util.List<MobEntity> before = new java.util.ArrayList<>(Labyrinth.SPAWNED);
                    data.floors.get(spec.key()).epoch++;
                    Labyrinth.build(lab, data, spec);
                    check(before.stream().allMatch(net.minecraft.entity.Entity::isRemoved), "floor " + f + ": creatures of the old floor walk the new");
                    check(Labyrinth.SPAWNED.stream().allMatch(m -> m.getCommandTags().contains("lw_e" + data.floors.get(spec.key()).epoch)), "floor " + f + ": the new creatures are not marked as the new floor's");
                    BlockPos[] again = new BlockPos[1];
                    check(walkable(lab, spec, again), "floor " + f + " built afresh cannot be walked");
                }
                // A straggler from a floor since rebuilt is not let back in.
                MobEntity stray = EntityType.ZOMBIE.create(lab);
                stray.refreshPositionAndAngles(Labyrinth.floor(1).arrival(), 0, 0);
                stray.addCommandTag("lw_floor");
                stray.addCommandTag("lw_e0");
                Labyrinth.loaded(stray, lab);
                check(stray.isRemoved(), "a creature of an older floor was let back in");
                // A warden's hall: sealed while the warden lives, open and paid when it is dead.
                Labyrinth.Spec tenth = Labyrinth.floor(10);
                Labyrinth.build(lab, data, tenth);
                check(Labyrinth.SPAWNED.size() == 1 && Labyrinth.SPAWNED.get(0).getCommandTags().contains("lw_warden") && Labyrinth.SPAWNED.get(0) instanceof zavi.livingworld.VillainEntity, "the tenth floor has no villain");
                zavi.livingworld.VillainEntity warden = (zavi.livingworld.VillainEntity) Labyrinth.SPAWNED.get(0);
                int builtAs = data.floors.get(tenth.key()).epoch;
                check(warden.who() == Labyrinth.villains(lab.getSeed(), tenth, builtAs).get(0) && warden.getName().getString().equals(warden.who().name + ", " + warden.who().title),
                        "the hall's villain is not the one drawn for it: " + warden.getName().getString());
                check(Math.abs(warden.getMaxHealth() - 460) < 0.01 && warden.depth() == 10 && Math.abs(warden.getAttributeBaseValue(net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE) - 14) < 0.01,
                        "a tenth-floor villain's health is " + warden.getMaxHealth());
                // Who holds a hall changes from one building of it to the next, and all twelve get their turn somewhere.
                java.util.Set<zavi.livingworld.VillainEntity.Who> seen = new java.util.HashSet<>(), inOne = new java.util.HashSet<>();
                for (int e = 0; e < 12; e++) {
                    inOne.add(Labyrinth.villains(lab.getSeed(), tenth, e).get(0));
                    for (int f = 10; f <= 100; f += 10) {
                        seen.addAll(Labyrinth.villains(lab.getSeed(), Labyrinth.floor(f), e));
                    }
                }
                check(inOne.size() >= 4 && seen.size() == zavi.livingworld.VillainEntity.Who.values().length, "the halls' villains do not change: " + inOne.size() + " in one hall, " + seen.size() + " in all");
                java.util.List<zavi.livingworld.VillainEntity.Who> trio = Labyrinth.villains(lab.getSeed(), Labyrinth.floor(100), 0);
                check(trio.size() == 3 && new java.util.HashSet<>(trio).size() == 3, "the last hall's three are not three different villains");
                check(Labyrinth.guarded(lab, tenth) && !data.floors.get(tenth.key()).cleared, "the tenth floor is not guarded");
                BlockPos hoard = new BlockPos(tenth.ox() + 16, 64, tenth.oz() + 16);
                check(lab.getBlockState(new BlockPos(tenth.ox() + 16, 64, tenth.oz() + 1)).isOf(LivingWorld.LABYRINTH_DESCENT) && lab.getBlockState(hoard).isAir(), "the hall has no way on, or its hoard lies out already");
                warden.damage(lab.getDamageSources().genericKill(), 99999);
                check(!Labyrinth.guarded(lab, tenth) && data.floors.get(tenth.key()).cleared, "the warden's death opened nothing");
                check(lab.getBlockEntity(hoard) instanceof net.minecraft.block.entity.ChestBlockEntity c && !c.isEmpty(), "the warden left no hoard");
                // The last hall has three, and all three must fall.
                Labyrinth.Spec last = Labyrinth.floor(100);
                Labyrinth.build(lab, data, last);
                check(Labyrinth.SPAWNED.size() == 3, "the hundredth floor should have three wardens: " + Labyrinth.SPAWNED.size());
                java.util.List<MobEntity> three = new java.util.ArrayList<>(Labyrinth.SPAWNED);
                three.get(0).damage(lab.getDamageSources().genericKill(), 99999);
                three.get(1).damage(lab.getDamageSources().genericKill(), 99999);
                check(Labyrinth.guarded(lab, last) && !data.floors.get(last.key()).cleared, "the last hall opened with a warden still alive: guarded " + Labyrinth.guarded(lab, last) + ", cleared " + data.floors.get(last.key()).cleared + ", third alive " + three.get(2).isAlive() + " removed " + three.get(2).getRemovalReason() + " at " + three.get(2).getBlockPos().toShortString() + " tags " + three.get(2).getCommandTags() + " box " + last.box());
                three.get(2).damage(lab.getDamageSources().genericKill(), 99999);
                check(data.floors.get(last.key()).cleared, "the last hall did not open");
                // A vault: three floors of its own, the third its keeper's.
                Labyrinth.Door door = new Labyrinth.Door();
                door.lane = 4321;
                door.level = 16;
                door.name = "The Test Vault";
                data.doors.put(77L, door);
                Labyrinth.Spec v1 = Labyrinth.dungeon(door, 1), v3 = Labyrinth.dungeon(door, 3);
                check(!v1.boss() && v1.depth() == 18 && v3.boss() && v3.last() && v3.depth() == 22 && Labyrinth.at(data, v3.arrival()).lane() == 4321 && Labyrinth.at(data, v1.arrival()).index() == 1, "a vault's floors are wrong");
                check(Labyrinth.at(data, new BlockPos(1024, 64, 999 * 1024)) == null, "a floor where there is no vault");
                // Kept with the world.
                Labyrinth.Run mine = new Labyrinth.Run();
                mine.deepest = 37;
                mine.checkpoint = 30;
                mine.back = new BlockPos(5, 70, -9).asLong();
                mine.backWorld = "minecraft:overworld";
                UUID id = UUID.randomUUID();
                data.runs.put(id, mine);
                data.record = Math.max(data.record, 37);
                WorldState again = WorldState.readForTest(state.writeNbt(new NbtCompound(), server.getRegistryManager()), server.getRegistryManager());
                Labyrinth.Run back = again.labyrinth.runs.get(id);
                check(back != null && back.deepest == 37 && back.checkpoint == 30 && back.back == mine.back && back.backWorld.equals("minecraft:overworld"), "a player's place in the Labyrinth was not kept");
                check(again.labyrinth.doors.get(77L) != null && again.labyrinth.doors.get(77L).lane == 4321 && again.labyrinth.doors.get(77L).level == 16 && again.labyrinth.record == data.record
                        && again.labyrinth.floors.get(last.key()).cleared && again.labyrinth.floors.get(Labyrinth.floor(1).key()).epoch == data.floors.get(Labyrinth.floor(1).key()).epoch, "the Labyrinth was not kept with the world");
                data.runs.remove(id);
                data.doors.remove(77L);
                // In the Overworld: the gate's shrine and a vault's ruin, each with its stone, and every stone has its picture.
                BlockPos here = ctx.getAbsolutePos(new BlockPos(4, 1, 4));
                Worldgen.raise(world, "gate", here.getX(), here.getY(), here.getZ());
                check(world.getBlockState(here.up()).isOf(LivingWorld.LABYRINTH_GATE), "the shrine has no gate");
                Worldgen.raise(world, "dungeon", here.getX(), here.getY(), here.getZ());
                check(world.getBlockState(here.north(2)).isOf(LivingWorld.DUNGEON_DOOR), "the ruin has no door");
                for (String name : new String[]{"labyrinth_gate", "dungeon_door", "labyrinth_descent", "labyrinth_return"}) {
                    check(LivingWorld.class.getResource("/assets/living_world/textures/block/" + name + ".png") != null, name + " has no picture");
                }
            } finally {
                Labyrinth.pretend(null);
                for (int f : floors) {
                    Labyrinth.Spec spec = Labyrinth.floor(f);
                    for (net.minecraft.entity.Entity e : lab.getEntitiesByClass(net.minecraft.entity.Entity.class, spec.box(), e -> true)) {
                        e.discard();
                    }
                    for (int cx = spec.ox() >> 4; cx <= (spec.ox() + spec.size()) >> 4; cx++) {
                        for (int cz = spec.oz() >> 4; cz <= (spec.oz() + spec.size()) >> 4; cz++) {
                            lab.setChunkForced(cx, cz, false);
                        }
                    }
                }
            }
            ctx.complete();
        }));
    }

    // The legends: one of each, kept by the world, never slain, each with a test to set and a boon to give once.
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 400)
    public void legendsAreOneOfEach(TestContext ctx) {
        named(() -> {
            ServerWorld world = ctx.getWorld();
            MinecraftServer server = world.getServer();
            WorldState state = WorldState.of(server);
            String fake = FakeTensura.class.getName();
            var ATTACK = net.minecraft.entity.attribute.EntityAttributes.GENERIC_ATTACK_DAMAGE;
            Runnable reset = () -> {
                for (Legends.Legend l : Legends.Legend.values()) {
                    Legends.State st = Legends.of(state, l);
                    Legends.vanish(world, st);
                    st.where = Legends.State.UNSEEN;
                    st.place = st.spot = st.until = 0;
                    st.party = 0;
                    st.health = 1;
                    st.rumoured = false;
                    st.met.clear();
                    st.boon.clear();
                    st.deed.clear();
                }
            };
            reset.run();
            try {
                check(WorldState.readForTest(new NbtCompound(), server.getRegistryManager()).legends.length == Legends.Legend.values().length
                        && WorldState.readForTest(new NbtCompound(), server.getRegistryManager()).legends[0].where == Legends.State.UNSEEN, "a world from before the legends loads, with nobody seen yet");
                // Each turns up where it belongs.
                int tx = 300008 + world.getRandom().nextInt(20000) * 512;
                Roads.Place town = Roads.know(state, Roads.kind("town"), tx, 120008, true), citadel = Roads.know(state, Roads.kind("citadel"), tx, 120608, true);
                Roads.know(state, Roads.kind("grove"), tx, 121208, true);
                Roads.know(state, Roads.kind("hold"), tx, 121808, true);
                Roads.Road r = Roads.join(state, town, citadel);
                BlockPos drum = new BlockPos(tx + 40, 64, 120300);
                state.camp(drum).strength = 8;
                net.minecraft.util.math.random.Random dice = net.minecraft.util.math.random.Random.create(7);
                for (Legends.Legend l : Legends.Legend.values()) {
                    Legends.enter(server, state, l, Legends.of(state, l), dice);
                    Legends.State st = Legends.of(state, l);
                    check(st.where == Legends.State.AT_PLACE, l + " should have turned up somewhere");
                    if (l.home != null) {
                        check(state.places.get(st.place).kind == Roads.kind(l.home), l + " keeps its house in a " + l.home);
                    } else if (l == Legends.Legend.ORC_LORD) {
                        check(state.campIfKnown(st.place) != null && state.campIfKnown(st.place).status == WorldState.Camp.ACTIVE, "the Horde's lord is in a living war camp");
                    } else {
                        check(state.places.containsKey(st.place), l + " is at a place the world knows");
                    }
                }
                check(Legends.of(state, Legends.Legend.SAGE).rumoured && state.news.stream().anyMatch(n -> n.contains("Mother Yewen")), "the news speaks of them");
                // A wanderer takes a road and comes to its other end.
                Legends.State saint = Legends.of(state, Legends.Legend.SAINT);
                saint.place = town.key();
                Travel.Party walk = Legends.depart(world, state, Legends.Legend.SAINT, saint, town, dice);
                check(walk != null && walk.kind == Travel.Kind.LEGEND && saint.where == Legends.State.ON_ROAD && saint.party == walk.id && state.road(walk.road) == r, "the sword saint sets out along the road");
                int seconds = 0;
                while (!walk.done && seconds++ < 2000) {
                    Travel.second(world, state, walk);
                }
                check(walk.done && saint.where == Legends.State.AT_PLACE && saint.place == citadel.key() && saint.until > state.day, "and rests at the place it leads to (after " + seconds + " s)");
                // In the flesh: named, as strong as she is, and as hurt as she was last seen.
                BlockPos spot = ctx.getAbsolutePos(new BlockPos(3, 2, 3));
                saint.spot = spot.asLong();
                Legends.appear(world, state, Legends.Legend.SAINT, saint, Legends.anchor(state, Legends.Legend.SAINT, saint));
                FolkEntity ishara = (FolkEntity) world.getEntity(saint.body);
                check(ishara != null && ishara.getType() == LivingWorld.LEGEND && ishara.getName().getString().equals("Ishara of the Still Blade") && ishara.look() == FolkEntity.Look.SWORD_SAINT
                        && ishara.getMaxHealth() == 600 && ishara.getAttributeValue(ATTACK) == 34 && Travel.live(ishara.getUuid()), "the sword saint stands there as herself");
                ishara.setHealth(300);
                Legends.second(world, state, Legends.Legend.SAINT);   // (nobody the world counts as a player is near: she is taken out again)
                check(saint.body == null && !ishara.isAlive() && Math.abs(saint.health - 0.5f) < 0.01f, "unwatched she is gone from the world, and her wounds are remembered");
                Legends.appear(world, state, Legends.Legend.SAINT, saint, Legends.anchor(state, Legends.Legend.SAINT, saint));
                ishara = (FolkEntity) world.getEntity(saint.body);
                check(ishara.getHealth() == 300, "she comes back as hurt as she was");
                ishara.setHealth(600);
                // Her lesson: twelve clean blows earn her boon, once.
                ServerPlayerEntity p = someone(ctx, "pupil", 3, 6);   // (behind her: she turns blows from the front aside)
                Tensura.pretend(fake, fake + "$Energy", fake + "$Area", fake + "$Skills");
                try {
                    FakeTensura.POWER.put(p.getUuid(), new double[]{100, 100, 1000, 1000});
                    ishara.interactMob(p, net.minecraft.util.Hand.MAIN_HAND);
                    check(saint.met.contains(p.getUuid()) && ishara.getTarget() == null, "she greets whoever speaks to her, and remembers them");
                    p.setSneaking(true);
                    ishara.interactMob(p, net.minecraft.util.Hand.MAIN_HAND);
                    p.setSneaking(false);
                    check(ishara.getTarget() == p, "asked, she gives a lesson");
                    p.setHealth(7);
                    check(!ishara.tryAttack(p) && ishara.getTarget() == null && p.isAlive() && !saint.boon.contains(p.getUuid()), "she ends the lesson rather than strike a pupil down");
                    p.setHealth(20);
                    p.setSneaking(true);
                    ishara.interactMob(p, net.minecraft.util.Hand.MAIN_HAND);
                    p.setSneaking(false);
                    for (int i = 0; i < Legends.SAINT_BLOWS; i++) {
                        check(!saint.boon.contains(p.getUuid()), "the boon is not given before the last blow");
                        ishara.timeUntilRegen = 0;
                    ishara.ready();
                        ishara.damage(world.getDamageSources().playerAttack(p), 5);
                    }
                    int gold = p.getInventory().count(Tensura.coin(2));
                    check(saint.boon.contains(p.getUuid()) && Tensura.knows(p, "heavy_slash") && gold == 15 && ishara.getTarget() == null && ishara.getHealth() == 600 && Tensura.magicule(p) == 1000,
                            "twelve clean blows: she teaches one of Tensura's own skills, pays in gold, makes her pupil whole, and is none the worse");
                    p.setSneaking(true);
                    ishara.interactMob(p, net.minecraft.util.Hand.MAIN_HAND);
                    p.setSneaking(false);
                    for (int i = 0; i < Legends.SAINT_BLOWS; i++) {
                        ishara.timeUntilRegen = 0;
                    ishara.ready();
                        ishara.damage(world.getDamageSources().playerAttack(p), 5);
                    }
                    check(p.getInventory().count(Tensura.coin(2)) == gold && !Tensura.knows(p, "aura_sword"), "a boon is given once");
                } finally {
                    Tensura.pretend(null, null, null, null);
                }
                // Nobody kills a legend: bested, she withdraws, and comes back.
                ishara.timeUntilRegen = 0;
                    ishara.ready();
                check(!ishara.damage(world.getDamageSources().generic(), 100000) && !ishara.isAlive() && saint.where == Legends.State.AWAY && saint.body == null
                        && saint.until == state.day + LivingWorld.settings().legendsReturnDays, "a blow that would kill her sends her from the world for some days instead");
                saint.until = state.day;
                Legends.day(server, state, dice);
                check(saint.where == Legends.State.UNSEEN && saint.health == 1, "and she walks the world again");
                // The hero: fight beside him.
                Legends.State hero = Legends.of(state, Legends.Legend.HERO);
                hero.spot = spot.asLong();
                hero.where = Legends.State.AT_PLACE;
                Legends.appear(world, state, Legends.Legend.HERO, hero, Legends.anchor(state, Legends.Legend.HERO, hero));
                check(((FolkEntity) world.getEntity(hero.body)).getMaxHealth() == 800, "the hero is hardier than the others");
                for (int i = 0; i < Legends.HERO_KILLS; i++) {
                    check(!hero.boon.contains(p.getUuid()), "the hero's boon waits for the last of them");
                    LivingEntity zombie = ctx.spawnMob(EntityType.ZOMBIE, 5, 2, 5);
                    zombie.damage(world.getDamageSources().playerAttack(p), 1000);
                }
                check(hero.boon.contains(p.getUuid()) && p.getInventory().count(Items.ENCHANTED_GOLDEN_APPLE) == 1, "five slain at his side earn the hero's boon (goods, where there is no Tensura)");
                Legends.vanish(world, hero);
                // The sage: three crystals (amethyst, where there is no Tensura).
                Legends.State sage = Legends.of(state, Legends.Legend.SAGE);
                sage.spot = spot.asLong();
                Legends.appear(world, state, Legends.Legend.SAGE, sage, Legends.anchor(state, Legends.Legend.SAGE, sage));
                FolkEntity yewen = (FolkEntity) world.getEntity(sage.body);
                p.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new ItemStack(Items.AMETHYST_SHARD, 2));
                yewen.interactMob(p, net.minecraft.util.Hand.MAIN_HAND);
                check(!sage.boon.contains(p.getUuid()) && p.getMainHandStack().getCount() == 2, "two crystals are not three");
                p.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new ItemStack(Items.AMETHYST_SHARD, 4));
                yewen.interactMob(p, net.minecraft.util.Hand.MAIN_HAND);
                check(sage.boon.contains(p.getUuid()) && p.getMainHandStack().getCount() == 1 && yewen.look().casts(), "three crystals earn the sage's boon");
                Legends.vanish(world, sage);
                // The master smith: the metal and the gold in, his work out.
                Legends.State smith = Legends.of(state, Legends.Legend.SMITH);
                smith.spot = spot.asLong();
                Legends.appear(world, state, Legends.Legend.SMITH, smith, Legends.anchor(state, Legends.Legend.SMITH, smith));
                FolkEntity durgan = (FolkEntity) world.getEntity(smith.body);
                var first = durgan.getOffers().get(0);
                check(durgan.getOffers().size() == 4 && first.getOriginalFirstBuyItem().isOf(Items.DIAMOND) && first.getOriginalFirstBuyItem().getCount() == 3 && first.getSecondBuyItem().isPresent()
                        && first.getSellItem().isOf(Items.DIAMOND_SWORD) && first.getSellItem().hasEnchantments() && first.getSellItem().getName().getString().startsWith("Emberhand's") && first.getMaxUses() == 1,
                        "the master smith forges four works, each from metal and gold, enchanted and named for him");
                Legends.vanish(world, smith);
                // The sovereign: his marked ground harms the one he fights and nobody else.
                Legends.State lord = Legends.of(state, Legends.Legend.SOVEREIGN);
                lord.spot = spot.asLong();
                lord.where = Legends.State.AT_PLACE;
                Legends.appear(world, state, Legends.Legend.SOVEREIGN, lord, Legends.anchor(state, Legends.Legend.SOVEREIGN, lord));
                FolkEntity vhal = (FolkEntity) world.getEntity(lord.body);
                check(vhal.getMaxHealth() == 1000 && vhal.getAttributeValue(ATTACK) == 40, "the sovereign is the strongest of them");
                LivingEntity golem = ctx.spawnMob(EntityType.IRON_GOLEM, 3, 2, 6);
                FolkEntity bystander = FolkEntity.make(world, FolkEntity.Look.HUMAN_FARMER, FolkEntity.Job.FARMER, Faction.BRIGHTMOOR);
                bystander.refreshPositionAndAngles(golem.getX(), golem.getY(), golem.getZ(), 0, 0);
                world.spawnEntity(bystander);
                vhal.setTarget(golem);
                boolean marked = false;
                for (int i = 0; i < 400 && golem.getHealth() == golem.getMaxHealth(); i++) {
                    vhal.mind().tick(vhal);
                    marked |= vhal.mind().move() == Legends.Mind.ORBS;
                }
                check(marked && golem.getHealth() < golem.getMaxHealth() && bystander.getHealth() == bystander.getMaxHealth(), "his ground is marked first, then bursts under his enemy and spares a bystander");
                bystander.discard();
                golem.discard();
                Legends.vanish(world, lord);
                // The Horde's lord: slain, the camps are thrown into disarray.
                Legends.State maw = Legends.of(state, Legends.Legend.ORC_LORD);
                maw.place = drum.asLong();
                maw.where = Legends.State.AT_PLACE;
                maw.spot = spot.asLong();
                Legends.appear(world, state, Legends.Legend.ORC_LORD, maw, Legends.anchor(state, Legends.Legend.ORC_LORD, maw));
                RaiderEntity gorzhul = (RaiderEntity) world.getEntity(maw.body);
                check(gorzhul != null && gorzhul.lord() && gorzhul.getMaxHealth() == 660 && gorzhul.getName().getString().equals("Gorzhul the Maw") && gorzhul.getHeight() > 3.9f, "the Horde's lord is a chief half as big again");
                int before = state.standing(p, Faction.IRONHOLD);
                gorzhul.damage(world.getDamageSources().playerAttack(p), 100000);
                check(maw.where == Legends.State.AWAY && maw.until == state.day + 2L * LivingWorld.settings().legendsReturnDays && state.camp(drum).strength == 5 && maw.boon.contains(p.getUuid())
                        && state.standing(p, Faction.IRONHOLD) >= before + 8, "his fall weakens every camp, and every nation thinks better of whoever did it: alive " + gorzhul.isAlive() + ", where " + maw.where + ", until " + (maw.until - state.day)
                                + ", camp " + state.camp(drum).strength + ", boon " + maw.boon.contains(p.getUuid()) + ", standing " + before + " to " + state.standing(p, Faction.IRONHOLD));
                // All of it is kept with the world.
                WorldState again = WorldState.readForTest(state.writeNbt(new NbtCompound(), server.getRegistryManager()), server.getRegistryManager());
                Legends.State kept = Legends.of(again, Legends.Legend.ORC_LORD), keptSage = Legends.of(again, Legends.Legend.SAGE);
                check(kept.where == Legends.State.AWAY && kept.until == maw.until && kept.boon.contains(p.getUuid()) && keptSage.boon.contains(p.getUuid()) && keptSage.met.contains(p.getUuid())
                        && Legends.of(again, Legends.Legend.HERO).deed.get(p.getUuid()) == Legends.HERO_KILLS && keptSage.rumoured, "the legends, and what each player is to them, survive a restart");
                Legends.report(p, false);
                Legends.report(p, true);
            } finally {
                reset.run();
            }
            ctx.complete();
        });
    }

    /** A new world's memory (the test rewrites it as 1.0.0 would have saved it). */
    private static final class WorldState5 {
        final WorldState state = WorldState.readForTest(new NbtCompound(), null);
    }
}
