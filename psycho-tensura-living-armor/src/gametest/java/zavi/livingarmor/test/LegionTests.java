package zavi.livingarmor.test;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.LegionState;
import zavi.livingarmor.legion.Stats;
import zavi.livingarmor.legion.Targeting;
import zavi.livingarmor.race.Deeds;

import java.util.List;

import static zavi.livingarmor.test.Kit.*;

/** Raising, keeping and losing animated armor, beside the real Tensura. */
public class LegionTests implements FabricGameTest {
    /** Puts a suit and a weapon in a player's pack, from slot 9 on, and says which slots. */
    static int[] pack(ServerPlayer p, Item[] suit, Item weapon, Item off) {
        int[] slots = {9, 10, 11, 12, weapon == null ? -1 : 13, off == null ? -1 : 14};
        for (int i = 0; i < 4; i++) {
            p.getInventory().setItem(9 + i, new ItemStack(suit[i]));
        }
        if (weapon != null) {
            p.getInventory().setItem(13, new ItemStack(weapon));
        }
        if (off != null) {
            p.getInventory().setItem(14, new ItemStack(off));
        }
        return slots;
    }

    static ItemStack[] gear(Item[] suit, Item weapon, Item off) {
        return new ItemStack[]{new ItemStack(suit[0]), new ItemStack(suit[1]), new ItemStack(suit[2]), new ItemStack(suit[3]),
                weapon == null ? ItemStack.EMPTY : new ItemStack(weapon), off == null ? ItemStack.EMPTY : new ItemStack(off)};
    }

    static void forget(ServerPlayer p) {
        LegionState state = Legion.state(p.getServer());
        for (Construct c : List.copyOf(state.of(p.getUUID()))) {
            ConstructEntity body = Legion.body(c.id);
            if (body != null) {
                body.discard();
            }
            state.remove(c.id);
        }
        state.formation(p.getUUID(), "none");
    }

    /** Better armor is a stronger construct, and a dearer one, read from the items and not from a list of materials. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void strengthFromEquipment(GameTestHelper ctx) {
        Stats leather = Stats.of(gear(LEATHER, null, null), Stage.LIVING, Construct.Role.NONE, 0);
        Stats iron = Stats.of(gear(IRON, Items.IRON_SWORD, null), Stage.LIVING, Construct.Role.NONE, 0);
        Stats diamond = Stats.of(gear(DIAMOND, Items.DIAMOND_SWORD, null), Stage.LIVING, Construct.Role.NONE, 0);
        Stats netherite = Stats.of(gear(NETHERITE, Items.NETHERITE_SWORD, Items.SHIELD), Stage.LIVING, Construct.Role.NONE, 0);
        check(iron.armor() == 15 && diamond.armor() == 20 && diamond.toughness() == 8 && near(netherite.knockback(), 0.4), "armor numbers are the items' own: " + iron + diamond + netherite);
        check(near(iron.weapon(), 5) && near(netherite.weapon(), 7), "and so is a weapon's: " + iron.weapon() + " " + netherite.weapon());
        check(leather.health() < iron.health() && iron.health() < diamond.health() && diamond.health() < netherite.health(), "health rises with the set");
        check(leather.ep() < iron.ep() && iron.ep() < diamond.ep() && diamond.ep() < netherite.ep(), "and EP");
        check(leather.create() < iron.create() && iron.create() < diamond.create() && diamond.create() < netherite.create(), "and what raising costs");
        check(iron.capacity() == 1 && diamond.capacity() == 2.5 && netherite.capacity() >= 3, "iron takes about 1 command, diamond about 2, netherite 3 or more: "
                + iron.capacity() + " " + diamond.capacity() + " " + netherite.capacity());
        check(iron.upkeep() < diamond.upkeep(), "and upkeep follows");
        check(netherite.speed() < leather.speed(), "heavy armor walks slower");

        // prices are a share of the owner: filling a whole command costs the same part of oneself at every stage
        double young = zavi.livingarmor.legion.Economy.upkeep(1200, 2, iron) / 1200, old = zavi.livingarmor.legion.Economy.upkeep(550000, 72, iron) * 72 / 550000;
        check(young > 0.0005 && young < 0.002, "an iron construct costs a first-stage spirit about a thousandth of itself a second: " + young);
        check(old > 0.0009 && old < 0.0013, "and seventy-two of them cost a Sovereign about as much of itself: " + old);
        check(zavi.livingarmor.legion.Economy.create(550000, 72, netherite) > zavi.livingarmor.legion.Economy.create(550000, 72, iron) * 2.5, "a netherite construct is far dearer to raise than an iron one");

        // enchantments count for something; wear counts against
        ItemStack[] enchanted = gear(DIAMOND, Items.DIAMOND_SWORD, null);
        var protection = ctx.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION);
        for (int i = 0; i < 4; i++) {
            enchanted[i].enchant(protection, 4);
        }
        Stats better = Stats.of(enchanted, Stage.LIVING, Construct.Role.NONE, 0);
        check(better.enchants() == 16 && better.strength() > diamond.strength() && better.capacity() > diamond.capacity(), "four Protection IV pieces make it stronger and dearer: " + better);
        ItemStack[] worn = gear(DIAMOND, Items.DIAMOND_SWORD, null);
        for (int i = 0; i < 4; i++) {
            worn[i].setDamageValue(worn[i].getMaxDamage() * 9 / 10);
        }
        check(Stats.of(worn, Stage.LIVING, Construct.Role.NONE, 0).health() < diamond.health() * 0.7, "a nearly broken set is a frailer construct");
        check(Stats.of(gear(IRON, Items.IRON_SWORD, null), Stage.SOVEREIGN, Construct.Role.NONE, 0).health() > iron.health() * 1.4, "a Sovereign's constructs are hardier than a first-stage spirit's from the same armor");

        // a piece of Tensura's own gear, if it reads as armor at all
        var hat = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.parse("tensura:pure_magisteel_helmet"));
        if (hat.isPresent()) {
            ItemStack stack = new ItemStack(hat.get());
            check(Legion.fits(stack, 0), "Tensura's magisteel helmet is a helmet to us");
            check(zavi.livingarmor.Gear.armor(stack, EquipmentSlot.HEAD) > 0, "with armor points of its own: " + zavi.livingarmor.Gear.armor(stack, EquipmentSlot.HEAD));
        }
        ctx.succeed();
    }

    /** Raising takes exactly the named items and the magicules, once, and refuses everything that is not a fair ask. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void raising(GameTestHelper ctx) {
        ServerPlayer p = armor(ctx, "Raiser", 10, 4, 4, Stage.LIVING);
        ctx.getLevel().addFreshEntity(p);
        Legion.STAND_INS.put(p.getUUID(), p);
        forget(p);
        energy(p, 600, 1200);
        wear(p, IRON);
        int[] slots = pack(p, IRON, Items.IRON_SWORD, null);
        p.getInventory().setItem(20, new ItemStack(Items.DIAMOND, 7));

        ServerPlayer human = player(ctx, "Human", 11, 5, 5);
        int[] same = pack(human, IRON, Items.IRON_SWORD, null);
        check(Legion.raise(human, same) == Legion.Raised.NOT_A_LIVING_ARMOR, "someone who is no Living Armor raises nothing");
        check(human.getInventory().getItem(9).is(Items.IRON_HELMET), "and keeps their armor");

        check(Legion.raise(p, new int[]{9, 10, 11, -1, 13, -1}) == Legion.Raised.NOT_A_FULL_SET, "three pieces are not a set");
        check(Legion.raise(p, new int[]{9, 10, 11, 11, 13, -1}) == Legion.Raised.NOT_A_FULL_SET, "nor is one slot named twice");
        check(Legion.raise(p, new int[]{10, 9, 11, 12, 13, -1}) == Legion.Raised.NOT_A_FULL_SET, "nor a chestplate for a helmet");
        check(Legion.raise(p, new int[]{9, 10, 11, 12, 13, 999}) == Legion.Raised.NOT_A_FULL_SET, "nor a slot that does not exist");
        check(Legion.raise(p, new int[]{9, 10, 11, 20, 13, -1}) == Legion.Raised.NOT_A_FULL_SET, "nor diamonds for boots");
        check(Legion.raise(p, new int[]{9, 10, 11, 12}) == Legion.Raised.NOT_A_FULL_SET, "nor a short list");
        check(Legion.state(p.getServer()).of(p.getUUID()).isEmpty() && p.getInventory().getItem(9).is(Items.IRON_HELMET) && near(T.magicule(p), 1200), "none of which took anything");

        T.existence(p).setMagicule(50);
        check(Legion.raise(p, slots) == Legion.Raised.NO_MAGICULES, "nor can it be raised without the magicules");
        check(p.getInventory().getItem(10).is(Items.IRON_CHESTPLATE), "and the armor stays in the pack");
        T.existence(p).setMagicule(1200);

        Stats expect = Stats.of(gear(IRON, Items.IRON_SWORD, null), Stage.LIVING, Construct.Role.NONE, 0);
        check(Legion.raise(p, slots) == Legion.Raised.OK, "a full iron set and a sword make a construct");
        for (int slot = 9; slot <= 13; slot++) {
            check(p.getInventory().getItem(slot).isEmpty(), "the items have left the pack: slot " + slot);
        }
        check(p.getInventory().getItem(20).getCount() == 7 && p.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "nothing else has, least of all what it wears itself");
        double price = zavi.livingarmor.legion.Economy.create(1200, 2, expect);
        check(price > 200 && price < 400, "raising an armed iron construct, half its command, costs a first-stage spirit about a quarter of itself: " + price);
        check(near(T.magicule(p), 1200 - price), "and the magicules are paid: " + T.magicule(p));
        List<Construct> mine = Legion.state(p.getServer()).of(p.getUUID());
        check(mine.size() == 1, "there is one record");
        Construct c = mine.get(0);
        check(c.gear[1].is(Items.IRON_CHESTPLATE) && c.gear[4].is(Items.IRON_SWORD) && c.gear[5].isEmpty() && c.owner.equals(p.getUUID()), "holding the equipment, under its owner's name");
        ConstructEntity body = Legion.body(c.id);
        check(body != null && body.isAlive() && body.getUUID().equals(c.id), "and a body in the world with the record's own id");
        check(body.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && body.getMainHandItem().is(Items.IRON_SWORD), "wearing it");
        check(near(body.getMaxHealth(), expect.health()) && near(body.getHealth(), expect.health()), "with the health the sums gave: " + body.getMaxHealth() + " for " + expect.health());
        check(p.getUUID().equals(body.getOwnerUUID()) && body.getOwner() == p, "it knows its owner");
        check(p.getUUID().equals(T.existence(body).getSummoner()), "and Tensura is told who summoned it");
        check(io.github.manasmods.tensura.util.SubordinateHelper.isAlly(p, body), "so Tensura counts it its owner's ally");
        check(Deeds.of(p, Deeds.COMMANDED) == 1, "raising one counts towards the Enchanted Armor");

        // a first-stage spirit commands one construct
        pack(p, IRON, null, null);
        T.existence(p).setMagicule(1200);
        check(Legion.raise(p, new int[]{9, 10, 11, 12, -1, -1}) == Legion.Raised.TOO_MANY, "a first-stage spirit cannot have a second");
        check(p.getInventory().getItem(9).is(Items.IRON_HELMET), "and keeps that armor");

        // an Enchanted Armor commands three, within its capacity of six
        become(p, Stage.ENCHANTED);
        energy(p, 6000, 14000);
        pack(p, IRON, null, null);
        check(Legion.raise(p, new int[]{9, 10, 11, 12, -1, -1}) == Legion.Raised.OK, "an Enchanted Armor can");
        pack(p, NETHERITE, Items.NETHERITE_SWORD, Items.SHIELD);
        Stats heavy = Stats.of(gear(NETHERITE, Items.NETHERITE_SWORD, Items.SHIELD), Stage.ENCHANTED, Construct.Role.NONE, 0);
        double used = Legion.used(p.getServer(), p.getUUID(), Stage.ENCHANTED);
        check(used + heavy.capacity() > 6 == (Legion.raise(p, new int[]{9, 10, 11, 12, 13, 14}) == Legion.Raised.NO_CAPACITY), "a third is weighed against its command capacity: used " + used + ", wants " + heavy.capacity());
        forget(p);
        ctx.succeed();
    }

    /** A fallen construct is gone with everything it wore; its record survives being unloaded and a restart. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void deathAndMemory(GameTestHelper ctx) {
        ServerPlayer p = armor(ctx, "Keeper", 12, 4, 4, Stage.ENCHANTED);
        ctx.getLevel().addFreshEntity(p);
        Legion.STAND_INS.put(p.getUUID(), p);
        forget(p);
        energy(p, 6000, 14000);
        check(Legion.raise(p, pack(p, DIAMOND, Items.DIAMOND_SWORD, Items.SHIELD)) == Legion.Raised.OK, "raised");
        Construct c = Legion.state(p.getServer()).of(p.getUUID()).get(0);
        ConstructEntity body = Legion.body(c.id);
        c.name = "Old Faithful";
        c.kills = 7;
        c.proficiency = 120;

        // its owner cannot hurt it, nor can its fellows
        float whole = body.getHealth();
        body.hurt(ctx.getLevel().damageSources().playerAttack(p), 5);
        check(body.getHealth() == whole, "its owner's blows do it no harm");

        // a blow wears its armor as it would a player's
        body.hurt(ctx.getLevel().damageSources().generic(), 8);
        check(body.getHealth() < whole, "a stranger's blow does");
        body.invulnerableTime = 0;
        Zombie zombie = ctx.spawn(EntityType.ZOMBIE, 2, 2, 2);
        body.hurt(ctx.getLevel().damageSources().mobAttack(zombie), 8);
        check(body.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() > 0, "and wears its armor: " + body.getItemBySlot(EquipmentSlot.CHEST).getDamageValue());

        // unloaded: the body goes, the record has everything
        float health = body.getHealth();
        int wear = body.getItemBySlot(EquipmentSlot.CHEST).getDamageValue();
        body.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
        check(Legion.body(c.id) == null, "its body is gone with its chunk");
        check(near(c.health, health) && c.gear[1].getDamageValue() == wear && c.gear[4].is(Items.DIAMOND_SWORD), "and the record kept its health and its worn armor");
        check(Legion.state(p.getServer()).get(c.id) == c, "the record itself stays");

        // a restart: written out and read back
        CompoundTag written = Legion.state(p.getServer()).save(new CompoundTag(), ctx.getLevel().registryAccess());
        LegionState read = LegionState.load(written, ctx.getLevel().registryAccess());
        Construct again = read.get(c.id);
        check(again != null && again.name.equals("Old Faithful") && again.kills == 7 && again.proficiency == 120 && again.owner.equals(p.getUUID()), "a restart keeps the record");
        check(again.gear[1].is(Items.DIAMOND_CHESTPLATE) && again.gear[1].getDamageValue() == wear && again.gear[5].is(Items.SHIELD) && near(again.health, health), "with its equipment as it was");
        check(again.veteran() && again.rank() == 2, "and what it had learnt");

        // its owner near: it has a body again, the same one
        Legion.second(p);
        ConstructEntity back = Legion.body(c.id);
        check(back != null && back != body && back.getUUID().equals(c.id), "with its owner near it stands again");
        check(near(back.getHealth(), health) && back.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == wear, "no healthier and no newer than it left: " + back.getHealth() + " for " + health + " of " + back.getMaxHealth() + ", wear " + back.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() + " for " + wear);
        check(back.getCustomName() != null && back.getCustomName().getString().equals("Old Faithful"), "under its name");
        check(ctx.getLevel().getEntities(zavi.livingarmor.Early.CONSTRUCT, e -> e.getUUID().equals(c.id)).size() == 1, "and there is only the one of it");
        double before = T.magicule(p);
        Legion.second(p);
        check(T.magicule(p) < before, "keeping it costs its owner magicules every second");
        check(Legion.body(c.id) == back, "and a second look makes no second body");

        // death
        int drops = ctx.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, back.getBoundingBox().inflate(8)).size();
        back.invulnerableTime = 0;
        back.hurt(ctx.getLevel().damageSources().mobAttack(zombie), 100000);
        check(!back.isAlive(), "it can be killed");
        check(Legion.state(p.getServer()).get(c.id) == null && Legion.body(c.id) == null, "and then its record is gone");
        ctx.runAfterDelay(25, () -> {
            check(ctx.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, back.getBoundingBox().inflate(8)).size() == drops, "nothing it wore is dropped");
            check(back.isRemoved(), "its body is gone");
            Legion.second(p);
            check(Legion.state(p.getServer()).of(p.getUUID()).isEmpty() && Legion.body(c.id) == null, "and it does not come back");
            zombie.discard();
            ctx.succeed();
        });
    }

    /** It fights monsters and those who threaten its owner, and nobody else. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400)
    public void fighting(GameTestHelper ctx) {
        ServerPlayer p = armor(ctx, "Marshal", 13, 4, 4, Stage.ENCHANTED);
        ctx.getLevel().addFreshEntity(p);
        Legion.STAND_INS.put(p.getUUID(), p);
        forget(p);
        energy(p, 6000, 14000);
        check(Legion.raise(p, pack(p, DIAMOND, Items.DIAMOND_SWORD, null)) == Legion.Raised.OK, "raised");
        check(Legion.raise(p, pack(p, IRON, Items.IRON_SWORD, null)) == Legion.Raised.OK, "and a second");
        List<Construct> mine = Legion.state(p.getServer()).of(p.getUUID());
        ConstructEntity first = Legion.body(mine.get(0).id), second = Legion.body(mine.get(1).id);
        Cow cow = ctx.spawn(EntityType.COW, 6, 2, 6);
        Zombie zombie = ctx.spawn(EntityType.ZOMBIE, 1, 2, 6);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        ServerPlayer friend = player(ctx, "Friend", 14, 6, 2);
        ctx.getLevel().addFreshEntity(friend);

        check(!Targeting.may(first, p, true), "never its owner, whatever it is told");
        check(!Targeting.may(first, second, true) && first.isAlliedTo(second), "never another of its owner's constructs");
        check(Targeting.may(first, zombie, false) && Targeting.hostile(zombie), "a zombie is fair game");
        check(!Targeting.hostile(cow), "a cow is no foe");
        check(!Targeting.may(first, friend, false), "nor is a player who has done nothing");
        check(Targeting.pick(first, first.post(), null) == zombie, "left to itself it takes up the zombie: " + Targeting.pick(first, first.post(), null));

        mine.get(0).stance = Construct.Stance.DEFENSIVE;
        check(Targeting.pick(first, first.post(), null) == null, "on the defensive it leaves a zombie that threatens nobody");
        zombie.setTarget(p);
        check(Targeting.pick(first, first.post(), null) == zombie, "until the zombie goes for its owner");
        mine.get(0).stance = Construct.Stance.PASSIVE;
        check(Targeting.pick(first, first.post(), null) == null, "passive, it takes up nobody");
        mine.get(0).stance = Construct.Stance.AGGRESSIVE;

        // and it does kill it, which is counted
        ctx.succeedWhen(() -> {
            check(!zombie.isAlive(), "the constructs fell the zombie: zombie " + zombie.getHealth() + " at " + zombie.position() + ", first at " + first.position() + " alive " + first.isAlive() + " after " + first.getTarget() + " noAi " + first.isNoAi() + " nav " + first.getNavigation().isDone() + " dmg " + first.getAttributeValue(Attributes.ATTACK_DAMAGE));
            check(cow.isAlive() && cow.getHealth() == cow.getMaxHealth(), "and leave the cow alone");
            check(mine.get(0).kills + mine.get(1).kills == 1, "one of them is credited: " + mine.get(0).kills + "+" + mine.get(1).kills);
            check(Deeds.of(p, Deeds.CONSTRUCT_KILLS) == 1, "and so is their owner");
            cow.discard();
            friend.discard();
            forget(p);
        });
    }
}
