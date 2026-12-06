package zavi.livingarmor.test;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.legion.Stats;
import zavi.livingarmor.net.Sync;

import java.util.List;
import java.util.UUID;

import static zavi.livingarmor.test.Kit.*;
import static zavi.livingarmor.test.LegionTests.forget;
import static zavi.livingarmor.test.LegionTests.pack;

/** An owner's orders, and what a player's game may and may not ask for. */
public class OrderTests implements FabricGameTest {
    static ServerPlayer owner(GameTestHelper ctx, String name, int id, Stage stage, double aura, double magicule) {
        ServerPlayer p = armor(ctx, name, id, 4, 4, stage);
        ctx.getLevel().addFreshEntity(p);
        Legion.STAND_INS.put(p.getUUID(), p);
        forget(p);
        energy(p, aura, magicule);
        return p;
    }

    static Construct raise(ServerPlayer p, net.minecraft.world.item.Item[] suit, net.minecraft.world.item.Item weapon) {
        List<Construct> had = List.copyOf(Legion.state(p.getServer()).of(p.getUUID()));
        check(Legion.raise(p, pack(p, suit, weapon, null)) == Legion.Raised.OK, "raised");
        for (Construct one : Legion.state(p.getServer()).of(p.getUUID())) {
            if (!had.contains(one)) {
                return one;
            }
        }
        throw new net.minecraft.gametest.framework.GameTestAssertException("the new construct is not in the legion");
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void orders(GameTestHelper ctx) {
        ServerPlayer p = owner(ctx, "Captain", 20, Stage.ENCHANTED, 6000, 14000);
        Construct a = raise(p, IRON, Items.IRON_SWORD);
        a.born = 1;
        Construct b = raise(p, IRON, null);
        b.born = 2;
        ConstructEntity bodyA = Legion.body(a.id), bodyB = Legion.body(b.id);
        check(a.move == Construct.Move.FOLLOW && a.stance == Construct.Stance.AGGRESSIVE, "a new construct follows and fights");

        BlockPos spot = ctx.absolutePos(new BlockPos(2, 2, 2));
        Orders.Answer all = Orders.give(p, List.of(), Orders.Command.HOLD, null, spot, 0);
        check(all.obeyed() == 2 && a.move == Construct.Move.HOLD && spot.equals(a.anchor) && spot.equals(b.anchor), "with nobody named, an order is for all: " + all);
        Orders.give(p, List.of(a.id), Orders.Command.FOLLOW, null, null, 0);
        check(a.move == Construct.Move.FOLLOW && a.anchor == null && b.move == Construct.Move.HOLD, "one named, only that one obeys");
        Orders.give(p, List.of(b.id), Orders.Command.GUARD, null, null, 99);
        check(b.move == Construct.Move.GUARD && b.radius == 32 && bodyB.blockPosition().equals(b.anchor), "guard with no spot guards where it stands, and no wider than allowed: " + b.radius);
        Orders.give(p, List.of(a.id), Orders.Command.PASSIVE, null, null, 0);
        check(a.stance == Construct.Stance.PASSIVE && a.move == Construct.Move.FOLLOW, "whom it fights and where it goes are separate orders");
        check(bodyA.stance() == Construct.Stance.PASSIVE, "and the players' games are told: " + bodyA.stance());

        Zombie zombie = ctx.spawn(EntityType.ZOMBIE, 6, 2, 6);
        zombie.setNoAi(true);
        check(Orders.give(p, List.of(a.id), Orders.Command.FOCUS, p, null, 0).obeyed() == 0, "it cannot be set on its owner");
        check(Orders.give(p, List.of(a.id), Orders.Command.FOCUS, bodyB, null, 0).obeyed() == 0, "nor on its fellow");
        check(Orders.give(p, List.of(a.id), Orders.Command.FOCUS, zombie, null, 0).obeyed() == 1, "it can be set on a zombie");
        check(zombie.getUUID().equals(a.focus) && bodyA.getTarget() == zombie && a.stance == Construct.Stance.DEFENSIVE, "which wakes a passive one enough to fight it");
        Orders.give(p, List.of(a.id), Orders.Command.RETREAT, null, null, 0);
        check(a.move == Construct.Move.RETREAT && a.focus == null && bodyA.getTarget() == null, "retreat drops the fight");
        Orders.give(p, List.of(a.id), Orders.Command.RESERVE, null, null, 0);
        check(a.held, "held in reserve");
        Orders.give(p, List.of(a.id), Orders.Command.FORWARD, null, null, 0);
        check(!a.held, "and sent forward");

        // a villager to assist
        var villager = ctx.spawn(EntityType.VILLAGER, 2, 2, 6);
        check(Orders.give(p, List.of(a.id), Orders.Command.ASSIST, villager, null, 0).obeyed() == 1 && villager.getUUID().equals(a.ward) && a.move == Construct.Move.ASSIST, "it can be told to assist a villager");
        check(Orders.give(p, List.of(a.id), Orders.Command.ASSIST, zombie, null, 0).obeyed() == 0, "but not a zombie");
        check(!zavi.livingarmor.legion.Targeting.may(bodyA, villager, true), "and will not be set on the one it guards");

        // someone else's construct, and ids that are nobody's
        ServerPlayer other = owner(ctx, "Rival", 21, Stage.ENCHANTED, 6000, 14000);
        Construct theirs = raise(other, IRON, null);
        Orders.Answer forged = Orders.give(p, List.of(theirs.id, UUID.randomUUID()), Orders.Command.RELEASE, null, null, 0);
        check(forged.obeyed() == 0 && Legion.state(p.getServer()).get(theirs.id) == theirs, "a game that names another player's construct is told there is nothing to order");
        check(!Orders.rename(p, theirs.id, "Mine now") && theirs.name.isEmpty(), "and cannot rename it");
        check(Orders.Command.of(999) == null && Orders.Command.of(-1) == null, "an order number that does not exist is no order");
        check(Orders.give(player(ctx, "Human", 22, 5, 5), List.of(a.id), Orders.Command.RELEASE, null, null, 0).obeyed() == 0, "nor can someone who is no Living Armor order anything");

        // names
        check(Orders.rename(p, a.id, "  Sir §cClank\u0007 of the Very Long Name That Goes On And On  ") && a.name.length() <= 32 && !a.name.contains("§") && a.name.startsWith("Sir cClank"), "a name is cut to length and cleaned: '" + a.name + "'");
        check(bodyA.getCustomName().getString().equals(a.name), "and shown on its body");
        check(Orders.nameSquad(p, 3, "Royal Guard") && !Orders.nameSquad(p, 9, "x"), "squads 1 to 8 can be named");
        Orders.give(p, List.of(a.id, b.id), Orders.Command.SQUAD, null, null, 3);
        check(a.squad == 3 && b.squad == 3, "and constructs put in them");

        // out of earshot
        Orders.give(p, List.of(), Orders.Command.FOLLOW, null, null, 0);
        bodyB.teleportTo(bodyB.getX() + 60, bodyB.getY(), bodyB.getZ());
        Orders.Answer far = Orders.give(p, List.of(), Orders.Command.HOLD, null, null, 0);
        check(far.obeyed() == 1 && b.move == Construct.Move.FOLLOW && a.move == Construct.Move.HOLD, "one 60 blocks off does not hear an Enchanted Armor (range 24): " + far);
        check(Orders.give(p, List.of(b.id), Orders.Command.RECALL, null, null, 0).obeyed() == 0, "nor can it be recalled before the Dread Armor");

        // what is told to the game
        Sync sync = Sync.of(p);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), ctx.getLevel().registryAccess());
        Sync.CODEC.encode(buf, sync);
        Sync back = Sync.CODEC.decode(buf);
        check(back.entries().size() == 2 && back.serving() == 2 && back.most() == 3 && back.capacity() == 6 && back.squads().get(3).equals("Royal Guard"), "the legion is told to its owner's game whole: " + back.serving() + "/" + back.most());
        Sync.Entry first = back.entries().get(0);
        check(first.id().equals(a.id) && first.name().equals(a.name) && first.gear()[1].is(Items.IRON_CHESTPLATE) && first.gear()[4].is(Items.IRON_SWORD) && first.hears() && first.squad() == 3,
                "each construct with its equipment and standing");
        check(!back.entries().get(1).hears(), "and whether it can hear");
        check(buf.readableBytes() == 0, "nothing left over in the message");

        villager.discard();
        zombie.discard();
        forget(p);
        forget(other);
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void recallAndDormancy(GameTestHelper ctx) {
        ServerPlayer p = owner(ctx, "Warden", 23, Stage.DREAD, 40000, 100000);
        Construct a = raise(p, DIAMOND, Items.DIAMOND_SWORD);
        ConstructEntity body = Legion.body(a.id);
        Stats stats = Stats.of(a, Stage.DREAD);
        Config.Legion n = Config.get().legion;

        // recall
        body.teleportTo(body.getX() + 30, body.getY(), body.getZ());
        Orders.give(p, List.of(a.id), Orders.Command.HOLD, null, null, 0);
        body.store();
        double before = T.magicule(p);
        check(Orders.give(p, List.of(a.id), Orders.Command.RECALL, null, null, 0).obeyed() == 1, "a Dread Armor can recall");
        ConstructEntity back = Legion.body(a.id);
        check(back != null && back != body && back.distanceTo(p) < 8 && body.isRemoved(), "which brings it to its owner's side: " + (back == null ? null : back.distanceTo(p)));
        double cost = before - T.magicule(p);
        check(cost > zavi.livingarmor.legion.Economy.recall(100000, 15, stats, 25) && cost < zavi.livingarmor.legion.Economy.recall(100000, 15, stats, 36), "for magicules by the distance and its strength: " + cost);
        check(a.move == Construct.Move.FOLLOW, "and it follows again");
        T.existence(p).setMagicule(5);
        check(Orders.give(p, List.of(a.id), Orders.Command.RECALL, null, null, 0).obeyed() == 0, "not without the magicules");
        T.existence(p).setMagicule(100000);

        // dormancy
        a.lastFight = p.level().getGameTime();
        check(Orders.give(p, List.of(a.id), Orders.Command.REST, null, null, 0).obeyed() == 0 && a.life == Construct.Life.ACTIVE, "one that has just fought cannot be put away");
        a.lastFight = p.level().getGameTime() - 400;
        back.setHealth(back.getMaxHealth() / 2);
        float health = back.getHealth();
        double used = Legion.used(p.getServer(), p.getUUID(), Stage.DREAD);
        check(Orders.give(p, List.of(a.id), Orders.Command.REST, null, null, 0).obeyed() == 1 && a.life == Construct.Life.DORMANT, "later it can");
        check(Legion.body(a.id) == null && back.isRemoved(), "its body leaves the world");
        check(Legion.used(p.getServer(), p.getUUID(), Stage.DREAD) == used - stats.capacity() && Legion.serving(p.getServer(), p.getUUID()) == 0, "and it takes up no command");
        double resting = T.magicule(p);
        Legion.second(p);
        Legion.second(p);
        check(T.magicule(p) == resting, "nor any upkeep");
        check(Legion.body(a.id) == null && near(a.health, health), "and it neither returns nor mends while it sleeps: " + a.health);
        check(Orders.give(p, List.of(a.id), Orders.Command.FOLLOW, null, null, 0).obeyed() == 0, "a dormant construct takes no orders");

        check(Orders.give(p, List.of(a.id), Orders.Command.WAKE, null, null, 0).obeyed() == 1, "waking it");
        check(near(resting - T.magicule(p), a.invested * n.wakeCostShare), "costs a share of what raising it did: " + (resting - T.magicule(p)));
        Legion.second(p);
        check(a.life == Construct.Life.DORMANT && Legion.body(a.id) == null, "and is not at once");
        check(Orders.give(p, List.of(a.id), Orders.Command.WAKE, null, null, 0).obeyed() == 0, "nor paid for twice");
        a.wakeAt = p.level().getGameTime() - 1;
        Legion.second(p);
        Legion.second(p);
        ConstructEntity woken = Legion.body(a.id);
        check(a.life == Construct.Life.ACTIVE && woken != null && near(woken.getHealth(), health), "when its time is up it stands again, as hurt as it lay down: " + (woken == null ? null : woken.getHealth()));

        // the owner cannot pay: reserves drain, then it sleeps
        T.existence(p).setMagicule(1);
        double reserve = a.reserve;
        Legion.second(p);
        check(a.reserve < reserve, "an owner who cannot pay the upkeep has it taken from the construct's own reserve");
        a.reserve = 0.01;
        Legion.second(p);
        check(a.reserve == 0 && a.move == Construct.Move.RETREAT && a.emptySince > 0, "one that runs dry retreats");
        a.emptySince = p.level().getGameTime() - (long) (n.starvedDormantSeconds * 20) - 1;
        Legion.second(p);
        check(a.life == Construct.Life.DORMANT, "and in time falls dormant");

        // release
        T.existence(p).setMagicule(100000);
        check(Orders.give(p, List.of(a.id), Orders.Command.RELEASE, null, null, 0).obeyed() == 1 && Legion.state(p.getServer()).get(a.id) == null, "a released construct is gone");
        check(p.getInventory().isEmpty(), "and its equipment does not come back");

        // someone who stops being a Living Armor
        Construct c = raise(p, IRON, null);
        io.github.manasmods.manascore.race.api.RaceAPI.getRaceFrom(p).setRace(io.github.manasmods.manascore.race.api.RaceAPI.getRaceRegistry().get(net.minecraft.resources.ResourceLocation.parse("tensura:human")), false);
        Legion.second(p);
        check(c.life == Construct.Life.DORMANT && Legion.body(c.id) == null, "what it raised sleeps when it is no longer a Living Armor");
        check(Orders.give(p, List.of(c.id), Orders.Command.WAKE, null, null, 0).obeyed() == 0, "and cannot be woken by a human");
        forget(p);
        ctx.succeed();
    }
}
