package zavi.livingarmor.test;

import io.github.manasmods.manascore.network.api.util.Changeable;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Attached;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.legion.Stats;
import zavi.livingarmor.link.Link;
import zavi.livingarmor.link.Links;
import zavi.livingarmor.race.Deeds;

import java.util.List;

import static zavi.livingarmor.test.Kit.*;
import static zavi.livingarmor.test.OrderTests.owner;
import static zavi.livingarmor.test.OrderTests.raise;

/** Being worn: a Living Armor on somebody, a construct on somebody, and every way it ends. */
public class WornTests implements FabricGameTest {
    private static Zombie zombie(GameTestHelper ctx, int x, int z) {
        Zombie zombie = ctx.spawnWithNoFreeWill(EntityType.ZOMBIE, x, 2, z);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        return zombie;
    }

    private static float blow(net.minecraft.world.entity.LivingEntity on, DamageSource source, float amount) {
        Changeable<Float> blow = Changeable.of(amount);
        Links.hurt(on, source, blow);
        return blow.get();
    }

    private static void free(ServerPlayer armor, String after) {
        check(Links.ofArmor(armor.getUUID()) == null && !Attached.is(armor), after + ": the wearing is over");
        check(armor.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, after + ": it has its own game mode back");
        check(armor.getCamera() == armor, after + ": and its own eyes");
        check(armor.getTags().stream().noneMatch(tag -> tag.startsWith("psycho_living_armor_worn_")), after + ": and no mark of having been worn is left on it");
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void wornByAnother(GameTestHelper ctx) {
        MinecraftServer server = ctx.getLevel().getServer();
        Config.Worn n = Config.get().worn;
        DamageSource plain = ctx.getLevel().damageSources().generic();
        ServerPlayer armor = owner(ctx, "Plate", 30, Stage.LIVING, 600, 1200);
        Zombie wearer = zombie(ctx, 2, 2);
        ServerPlayer human = player(ctx, "Bystander", 31, 5, 5);

        check("not_armor".equals(Links.cannot(human, wearer)), "only a Living Armor can be worn");
        check("no_body".equals(Links.cannot(armor, wearer)), "and not one without a piece of armor on");
        wear(armor, IRON);
        check("nobody".equals(Links.cannot(armor, armor)), "nor by itself");
        Zombie far = zombie(ctx, 6, 6);
        far.teleportTo(armor.getX() + 30, armor.getY(), armor.getZ());
        check("far".equals(Links.cannot(armor, far)), "nor by someone far off");
        far.discard();

        check(Links.attach(armor, wearer) == null, "a Living Armor is put on");
        Link link = Links.of(wearer);
        check(link != null && link.armor == armor && Links.ofArmor(armor.getUUID()) == link && Attached.is(armor), "and both know of it");
        check(armor.isSpectator() && armor.getCamera() == wearer, "the armor is out of the world, looking from its wearer");
        check(wearer.getAttribute(Attributes.ARMOR).getModifier(Links.mark(Stage.LIVING)) != null, "and every game is told what the wearer has on");
        check(armor.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE) && wearer.getItemBySlot(EquipmentSlot.HEAD).is(Items.LEATHER_HELMET), "neither's things have moved");

        // the sums of a blow
        float health = armor.getHealth();
        double magicules = T.magicule(armor);
        float landed = blow(wearer, plain, 10f);
        check(near(landed, (10 - 1.5) * (1 - 0.075)), "of a blow of 10, the armor takes 15% and its iron lessens the rest by 7.5%: " + landed);
        check(near(armor.getHealth(), health - 1.5), "what it took has cost it health: " + armor.getHealth());
        check(near(T.magicule(armor), magicules - 1.5 * 1200 * n.interceptCostPercent / 100), "and magicules: " + T.magicule(armor));
        check(armor.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 1, "and wear on its pieces");
        check(near(Deeds.of(armor, Deeds.INTERCEPTED), 1.5), "and is counted towards its evolution");
        check(near(blow(wearer, ctx.getLevel().damageSources().fellOutOfWorld(), 10f), 10), "what nothing can stop, it does not take");

        // through the game's own blow
        health = armor.getHealth();
        wearer.hurt(plain, 4f);
        check(near(armor.getHealth(), health - 0.6), "a real blow on the wearer reaches the armor: " + armor.getHealth());

        // one armor a wearer, and no chains
        ServerPlayer second = owner(ctx, "Second", 32, Stage.LIVING, 600, 1200);
        wear(second, IRON);
        check("taken".equals(Links.cannot(second, wearer)), "a wearer has room for one armor");
        Zombie other = zombie(ctx, 3, 5);
        check("you_worn".equals(Links.cannot(armor, other)), "a worn armor cannot be put on another");
        check("they_worn".equals(Links.cannot(second, armor)), "nor can a worn armor wear one");

        // called off: it steps out where its wearer stands
        wearer.teleportTo(wearer.getX() + 2, wearer.getY(), wearer.getZ() + 1);
        Links.end(link, Links.End.ORDERED);
        free(armor, "called off");
        check(armor.distanceToSqr(wearer) < 0.01, "it steps out where its wearer stands");
        check(wearer.getAttribute(Attributes.ARMOR).getModifier(Links.mark(Stage.LIVING)) == null && Links.of(wearer) == null, "and the wearer is bare of it");

        // stepping out by itself (the game's own sneak hands it its eyes back)
        check(Links.attach(armor, wearer) == null, "on again");
        armor.setCamera(armor);
        Links.tick(server);
        free(armor, "stepped out");

        // out of magicules
        check(Links.attach(armor, wearer) == null, "on again");
        T.existence(armor).setMagicule(3);
        Links.End end = Links.second(Links.of(wearer), server);
        check(end == Links.End.NO_MAGICULES, "an armor that cannot pay for the second falls away: " + end);
        Links.end(Links.of(wearer), end);
        free(armor, "starved");
        T.existence(armor).setMagicule(1200);

        // taking all it can
        check(Links.attach(armor, wearer) == null, "on again");
        float floor = armor.getMaxHealth() * (float) n.breakBelowPercent / 100;
        armor.setHealth(floor + 0.5f);
        landed = blow(wearer, plain, 20f);
        check(near(armor.getHealth(), floor), "an armor is never taken under its breaking point by what it takes for another: " + armor.getHealth());
        check(near(landed, (20 - 0.5) * (1 - 0.075)), "the rest of the blow goes to the wearer: " + landed);
        Links.tick(server);
        free(armor, "broken");
        check("resting".equals(Links.cannot(armor, wearer)), "a broken armor must gather itself before it is worn again");
        armor.setHealth(armor.getMaxHealth());

        // the wearer's death, and the wearer's vanishing
        check(Links.attach(second, wearer) == null, "the other armor is put on");
        wearer.kill();
        free(second, "the wearer died");
        check(Links.attach(second, other) == null, "on another");
        other.discard();
        Links.tick(server);
        free(second, "the wearer vanished");

        // leaving the server, and coming back after a server that stopped badly
        Zombie third = zombie(ctx, 2, 5);
        check(Links.attach(second, third) == null, "on a third");
        Links.left(second);
        free(second, "the armor left");
        second.addTag("psycho_living_armor_worn_survival");
        second.setGameMode(GameType.SPECTATOR);
        Links.joined(second);
        free(second, "back after a crash");
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void askingAndArts(GameTestHelper ctx) {
        MinecraftServer server = ctx.getLevel().getServer();
        Config.Worn n = Config.get().worn;
        DamageSource plain = ctx.getLevel().damageSources().generic();
        ServerPlayer armor = owner(ctx, "Mail", 33, Stage.ENCHANTED, 6000, 14000);
        wear(armor, IRON);
        ServerPlayer friend = player(ctx, "Friend", 34, 3, 3);
        ctx.getLevel().addFreshEntity(friend);
        energy(friend, 500, 1000);

        check(!Links.answer(friend, true), "nobody can say yes to what was not asked");
        Zombie mob = zombie(ctx, 6, 6);
        check("not_player".equals(Links.ask(armor, mob)), "only a player can be asked");
        mob.discard();
        check(Links.ask(armor, friend) == null && Links.of(friend) == null, "asking puts nothing on anybody");
        check(Links.answer(friend, false) && Links.of(friend) == null, "nor does a no");
        check(!Links.answer(friend, true), "and a no cannot be turned into a yes");
        check(Links.ask(armor, friend) == null && Links.answer(friend, true), "asked again, and yes");
        Link link = Links.of(friend);
        check(link != null && link.armor == armor, "it is worn");
        check(near(Links.share(link, 0), 0.20), "an Enchanted Armor takes a fifth");

        // barrier
        double magicules = T.magicule(armor);
        check(Links.act(armor, Links.BARRIER) == null, "it raises a barrier");
        check(near(T.magicule(armor), magicules - 14000 * n.barrierCostPercent / 100), "for a share of its magicules");
        check(friend.getAttribute(Attributes.ARMOR).getModifier(Links.BARRIER_MARK) != null, "which every game is told of");
        float health = armor.getHealth();
        check(near(blow(friend, plain, 5f), 0) && near(armor.getHealth(), health), "a blow smaller than the barrier is stopped whole, at no cost to either");
        check("cooling".equals(Links.act(armor, Links.BARRIER)), "it cannot be raised again at once");
        link.barrier = 2;
        float landed = blow(friend, plain, 12f);
        check(near(armor.getHealth(), health - 2), "what breaks through is shared as ever: " + armor.getHealth());
        check(link.barrier == 0 && friend.getAttribute(Attributes.ARMOR).getModifier(Links.BARRIER_MARK) == null, "and the barrier is gone");
        check(landed < 8 && landed > 6, "the wearer takes the rest, lessened: " + landed);

        // emergency guard
        armor.setHealth(armor.getMaxHealth());
        health = armor.getHealth();
        check(Links.act(armor, Links.GUARD) == null, "it throws itself in the way");
        blow(friend, plain, 10f);
        check(near(armor.getHealth(), health - 8), "and takes four fifths of the next blow: " + armor.getHealth());

        // transfer
        T.existence(friend).setMagicule(100);
        magicules = T.magicule(armor);
        check(Links.act(armor, Links.TRANSFER) == null, "it gives magicules");
        check(near(T.magicule(friend), 100 + 14000 * n.transferPercent / 100) && near(T.magicule(armor), magicules - 14000 * n.transferPercent / 100), "from itself to its wearer: " + T.magicule(friend));
        link.ready[Links.TRANSFER] = 0;
        Links.act(armor, Links.TRANSFER);
        check(T.magicule(friend) <= 1000, "never past the wearer's greatest: " + T.magicule(friend));
        link.ready[Links.TRANSFER] = 0;
        check("full".equals(Links.act(armor, Links.TRANSFER)), "and not at all to a full wearer");

        // warning
        check(Links.act(armor, Links.WARN) == null && link.ready[Links.WARN] <= ctx.getLevel().getGameTime() + 20, "with no foe about, a warning costs nothing");
        link.ready[Links.WARN] = 0;
        Zombie foe = zombie(ctx, 5, 3);
        magicules = T.magicule(armor);
        check(Links.act(armor, Links.WARN) == null && foe.hasEffect(MobEffects.GLOWING), "a foe near the wearer is shown up");
        check(T.magicule(armor) < magicules, "for a little");

        // its own constructs may not turn on its wearer
        check(Links.wears(armor.getUUID(), friend) && Links.wearerOf(armor.getUUID()) == friend, "its legion knows whom it is on");

        // either may end it
        check(Links.takeOff(friend, Links.End.WEARER_LEFT), "the wearer takes it off");
        check(armor.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && Links.of(friend) == null, "and it is off");
        check(Links.attach(armor, friend) == null && Links.act(armor, Links.LEAVE) == null && Links.of(friend) == null, "or the armor steps out");
        check("not_worn".equals(Links.act(armor, Links.BARRIER)), "an armor that is not worn has none of these arts");
        foe.discard();
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void wornConstruct(GameTestHelper ctx) {
        MinecraftServer server = ctx.getLevel().getServer();
        Config.Worn n = Config.get().worn;
        DamageSource plain = ctx.getLevel().damageSources().generic();
        ServerPlayer p = owner(ctx, "Smith", 35, Stage.DREAD, 40000, 100000);
        wear(p, IRON);
        Construct c = raise(p, IRON, Items.IRON_SWORD);
        ServerPlayer friend = player(ctx, "Squire", 36, 3, 3);
        ctx.getLevel().addFreshEntity(friend);
        Stats stats = Stats.of(c, Stage.DREAD);

        check("nobody".equals(Links.cannot(c, p)), "an owner does not wear its own construct");
        check(Orders.give(p, List.of(c.id), Orders.Command.ATTACH, friend, null, 0).obeyed() == 1 && Links.of(friend) == null, "ordered onto somebody, a construct is only offered");
        check(Links.answer(friend, true), "who says yes");
        Link link = Links.of(friend);
        check(link != null && link.construct == c && c.life == Construct.Life.ATTACHED && friend.getUUID().equals(c.wearer), "and wears it");
        check(Legion.body(c.id) == null, "it no longer walks about by itself");
        check(friend.getAttribute(Attributes.ARMOR).getModifier(Links.CONSTRUCT_MARK) != null, "every game is told");
        check(friend.getInventory().isEmpty() && friend.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "none of its equipment has become the wearer's");
        check(near(Legion.used(server, p.getUUID(), Stage.DREAD), stats.capacity()), "it still counts against its owner's command");
        ServerPlayer rival = owner(ctx, "Rival", 37, Stage.LIVING, 600, 1200);
        wear(rival, IRON);
        check("taken".equals(Links.cannot(rival, friend)), "someone wearing a construct has no room for a Living Armor");

        double health = c.health, reserve = c.reserve;
        float landed = blow(friend, plain, 10f);
        check(near(c.health, health - 1.5) && near(c.reserve, reserve - 1.5 * n.constructReservePerDamage), "a worn construct takes its share on its own health and reserve: " + c.health + " " + c.reserve);
        check(c.gear[1].getDamageValue() == 1, "and its pieces wear");
        check(landed < 8.5 && landed > 7.5, "the wearer takes the rest, lessened by its iron: " + landed);
        reserve = c.reserve;
        check(Links.second(link, server) == null && near(c.reserve, reserve - stats.reserve() * n.constructReservePercent / 100), "each second costs it some of its reserve: " + c.reserve);

        // called away
        check(Orders.give(p, List.of(c.id), Orders.Command.DETACH, null, null, 0).obeyed() == 1, "its owner calls it away");
        check(Links.of(friend) == null && c.life == Construct.Life.ACTIVE && c.wearer == null, "and it is off");
        check(Legion.body(c.id) != null && Legion.body(c.id).distanceToSqr(friend) < 36, "and stands beside whoever wore it");
        check(near(Legion.body(c.id).getHealth(), c.health), "as hurt as it was");

        // a defensive one leaves before it is destroyed
        check(Links.attach(server, c, friend) == null, "on again");
        c.stance = Construct.Stance.DEFENSIVE;
        c.health = stats.health() * 0.2 + 1;
        blow(friend, plain, 10f);
        Links.tick(server);
        check(Links.of(friend) == null && c.life == Construct.Life.ACTIVE && Legion.state(server).get(c.id) == c, "a defensive construct leaves when badly hurt");

        // out of reserve
        check(Links.attach(server, c, friend) == null, "on again");
        c.reserve = 1.1;
        Links.End end = Links.second(Links.of(friend), server);
        check(end == Links.End.NO_MAGICULES, "one with an empty reserve falls away: " + end);
        Links.end(Links.of(friend), end);
        check(c.life == Construct.Life.ACTIVE, "and is itself again");
        check("no_magicules".equals(Links.cannot(c, friend)), "and cannot be worn until it is filled");
        c.reserve = stats.reserve();

        // an aggressive one stays to the end
        check(Links.attach(server, c, friend) == null, "on again");
        c.stance = Construct.Stance.AGGRESSIVE;
        c.health = 1;
        landed = blow(friend, plain, 20f);
        check(landed > 17 && landed < 19, "it can take no more than it has: " + landed);
        Links.tick(server);
        check(Links.of(friend) == null && Legion.state(server).get(c.id) == null, "worn to destruction, it is no more");
        check(friend.getInventory().isEmpty(), "and nothing it wore is left to anybody");
        check(ctx.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, friend.getBoundingBox().inflate(8)).isEmpty(), "nor lying about");

        // no wearing is kept by a save
        Construct saved = new Construct();
        saved.owner = p.getUUID();
        saved.life = Construct.Life.ATTACHED;
        saved.wearer = friend.getUUID();
        Construct back = Construct.load(saved.save(server.registryAccess()), server.registryAccess());
        check(back.life == Construct.Life.ACTIVE && back.wearer == null, "a construct saved as worn comes back as itself");
        ctx.succeed();
    }
}
