package zavi.livingworld.test;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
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
import zavi.livingworld.Tensura;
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

    /** A new world's memory (the test rewrites it as 1.0.0 would have saved it). */
    private static final class WorldState5 {
        final WorldState state = WorldState.readForTest(new NbtCompound(), null);
    }
}
