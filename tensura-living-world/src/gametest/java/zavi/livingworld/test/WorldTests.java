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
import zavi.livingworld.Faction;
import zavi.livingworld.FolkEntity;
import zavi.livingworld.Guild;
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
                    "a lost caravan is felt");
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

    /** A new world's memory (the test rewrites it as 1.0.0 would have saved it). */
    private static final class WorldState5 {
        final WorldState state = WorldState.readForTest(new NbtCompound(), null);
    }
}
