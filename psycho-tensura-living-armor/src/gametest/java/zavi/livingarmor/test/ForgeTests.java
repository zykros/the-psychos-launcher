package zavi.livingarmor.test;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import zavi.livingarmor.Config;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Stats;
import zavi.livingarmor.legion.Workshop;

import static zavi.livingarmor.test.Kit.*;
import static zavi.livingarmor.test.OrderTests.owner;

/** The workshop: repairs take material and magicules, a new piece destroys the old, and nothing is made from nothing. */
public class ForgeTests implements FabricGameTest {
    private static int count(ServerPlayer p, Item item) {
        int count = 0;
        Inventory pack = p.getInventory();
        for (int i = 0; i < pack.getContainerSize(); i++) {
            if (pack.getItem(i).is(item)) {
                count += pack.getItem(i).getCount();
            }
        }
        return count;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void repairs(GameTestHelper ctx) {
        Config.Forge n = Config.get().forge;
        ServerPlayer p = owner(ctx, "Smith", 50, Stage.ENCHANTED, 6000, 14000);
        Construct c = OrderTests.raise(p, IRON, Items.BOW);
        ConstructEntity body = Legion.body(c.id);
        p.getInventory().clearContent();
        ItemStack chest = body.getItemBySlot(EquipmentSlot.CHEST);
        int most = chest.getMaxDamage();

        check("whole".equals(Workshop.forge(p, c.id, Workshop.REPAIR, 1, -1)), "a whole piece needs no repair");
        chest.setDamageValue(most - 10);
        check("no_material".equals(Workshop.forge(p, c.id, Workshop.REPAIR, 1, -1)) && chest.getDamageValue() == most - 10, "without iron, an iron chestplate is not repaired");
        p.getInventory().add(new ItemStack(Items.DIAMOND, 3));
        check("no_material".equals(Workshop.forge(p, c.id, Workshop.REPAIR, 1, -1)), "diamonds do not repair iron");
        p.getInventory().add(new ItemStack(Items.IRON_INGOT, 3));

        double had = T.magicule(p);
        int quarter = (int) Math.ceil(most * n.repairPercentPerMaterial / 100.0);
        Workshop.Repair plan = Workshop.repair(p.getInventory(), chest);
        check(plan != null && plan.restored() == quarter && !plan.same(), "one ingot is a quarter of its durability: " + plan);
        check(Workshop.forge(p, c.id, Workshop.REPAIR, 1, -1) == null, "repaired with an ingot");
        check(chest.getDamageValue() == most - 10 - quarter, "by a quarter: " + chest.getDamageValue());
        check(count(p, Items.IRON_INGOT) == 2, "which is used up");
        check(near(had - T.magicule(p), quarter * n.repairMagiculePerPoint), "and magicules with it: " + (had - T.magicule(p)));
        check(c.gear[1].getDamageValue() == chest.getDamageValue(), "the record knows");

        // never past whole, and never for nothing
        chest.setDamageValue(5);
        had = T.magicule(p);
        check(Workshop.forge(p, c.id, Workshop.REPAIR, 1, -1) == null && chest.getDamageValue() == 0, "a small repair restores only what was worn");
        check(near(had - T.magicule(p), 5 * n.repairMagiculePerPoint) && count(p, Items.IRON_INGOT) == 1, "and still takes an ingot");
        chest.setDamageValue(50);
        T.existence(p).setMagicule(2);
        check("no_magicules".equals(Workshop.forge(p, c.id, Workshop.REPAIR, 1, -1)) && chest.getDamageValue() == 50 && count(p, Items.IRON_INGOT) == 1,
                "without magicules nothing is repaired and nothing is taken");
        T.existence(p).setMagicule(10000);

        // a bow has no repair material: another bow is given up for it
        ItemStack bow = body.getMainHandItem();
        bow.setDamageValue(300);
        check("no_material".equals(Workshop.forge(p, c.id, Workshop.REPAIR, 4, -1)), "a bow is not repaired with iron");
        ItemStack spare = new ItemStack(Items.BOW);
        spare.setDamageValue(spare.getMaxDamage() - 100);
        p.getInventory().add(spare);
        check(Workshop.forge(p, c.id, Workshop.REPAIR, 4, -1) == null, "repaired with another bow");
        int expected = 100 + (int) Math.ceil(bow.getMaxDamage() * n.sameItemBonusPercent / 100.0);
        check(bow.getDamageValue() == 300 - expected && count(p, Items.BOW) == 0, "by what the other had left and a little more, and the other is gone: " + bow.getDamageValue());

        // an enchanted piece costs more to repair
        ItemStack plain = new ItemStack(Items.IRON_HELMET), fine = new ItemStack(Items.IRON_HELMET);
        plain.setDamageValue(100);
        fine.setDamageValue(100);
        fine.enchant(ctx.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION), 4);
        check(Workshop.repair(p.getInventory(), fine).magicules() > Workshop.repair(p.getInventory(), plain).magicules() * 1.3, "an enchanted piece takes more magicules");

        // mending the body
        body.setHealth(body.getMaxHealth() - 10);
        had = T.magicule(p);
        check(Workshop.forge(p, c.id, Workshop.MEND, -1, -1) == null && near(body.getHealth(), body.getMaxHealth()), "its body is mended");
        check(near(had - T.magicule(p), Workshop.mend(body.getMaxHealth() - 10, body.getMaxHealth(), Stage.ENCHANTED)) && had - T.magicule(p) > 20, "for magicules: " + (had - T.magicule(p)));
        check("whole".equals(Workshop.forge(p, c.id, Workshop.MEND, -1, -1)), "a whole body needs none");

        // who, where and when
        ServerPlayer other = owner(ctx, "Thief", 51, Stage.ENCHANTED, 6000, 14000);
        other.getInventory().add(new ItemStack(Items.IRON_INGOT, 3));
        chest.setDamageValue(50);
        check("nothing".equals(Workshop.forge(other, c.id, Workshop.REPAIR, 1, -1)), "nobody works on another's construct");
        body.teleportTo(p.getX() + 30, p.getY(), p.getZ());
        check("far".equals(Workshop.forge(p, c.id, Workshop.REPAIR, 1, -1)), "nor on one that is far off");
        body.teleportTo(p.getX() + 1, p.getY(), p.getZ());
        c.lastFight = ctx.getLevel().getGameTime();
        check("fighting".equals(Workshop.forge(p, c.id, Workshop.REPAIR, 1, -1)), "nor in the middle of a fight");
        c.lastFight = 0;
        check("nothing".equals(Workshop.forge(p, c.id, 9, 1, -1)) && "nothing".equals(Workshop.forge(p, c.id, Workshop.REPAIR, 9, -1)), "and a request for nonsense is refused");
        ctx.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void newPieces(GameTestHelper ctx) {
        ServerPlayer p = owner(ctx, "Outfitter", 52, Stage.ENCHANTED, 6000, 14000);
        Construct c = OrderTests.raise(p, IRON, null);
        ConstructEntity body = Legion.body(c.id);
        p.getInventory().clearContent();
        c.proficiency = 350;
        c.kills = 12;
        body.restat();
        body.setHealth(body.getMaxHealth() / 2);
        Stats before = Stats.of(c, Stage.ENCHANTED);
        double invested = c.invested;

        p.getInventory().setItem(3, new ItemStack(Items.DIAMOND_CHESTPLATE));
        p.getInventory().setItem(4, new ItemStack(Items.DIAMOND_SWORD));
        p.getInventory().setItem(5, new ItemStack(Items.DIAMOND_BOOTS, 1));
        check("no_fit".equals(Workshop.forge(p, c.id, Workshop.REPLACE, 0, 3)), "a chestplate does not go on the head");
        check("no_fit".equals(Workshop.forge(p, c.id, Workshop.REPLACE, 1, 4)), "nor a sword on the chest");
        check("no_fit".equals(Workshop.forge(p, c.id, Workshop.REPLACE, 1, 8)), "nor nothing at all");
        check("no_fit".equals(Workshop.forge(p, c.id, Workshop.REPLACE, 1, 38)), "nor what the owner is wearing");
        check(p.getInventory().getItem(3).is(Items.DIAMOND_CHESTPLATE) && body.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "and nothing has moved");

        double had = T.magicule(p);
        check(Workshop.forge(p, c.id, Workshop.REPLACE, 1, 3) == null, "given a diamond chestplate");
        check(body.getItemBySlot(EquipmentSlot.CHEST).is(Items.DIAMOND_CHESTPLATE) && c.gear[1].is(Items.DIAMOND_CHESTPLATE), "it wears it");
        check(p.getInventory().getItem(3).isEmpty() && count(p, Items.DIAMOND_CHESTPLATE) == 0 && count(p, Items.IRON_CHESTPLATE) == 0,
                "the new piece has left the pack and the old one has not come back");
        check(ctx.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, body.getBoundingBox().inflate(6)).isEmpty(), "nor fallen on the ground");
        Stats after = Stats.of(c, Stage.ENCHANTED);
        check(after.health() > before.health() && near(body.getMaxHealth(), after.health()), "it is the sturdier for it: " + body.getMaxHealth());
        check(near(body.getHealth() / body.getMaxHealth(), 0.5), "and as hurt as it was, in proportion: " + body.getHealth());
        check(had - T.magicule(p) > 10 && near(c.invested, invested + had - T.magicule(p)), "it cost magicules: " + (had - T.magicule(p)));
        check(c.proficiency == 350 && c.kills == 12 && c.rank() == 3, "what it has learnt stays with it");

        check(Workshop.forge(p, c.id, Workshop.REPLACE, 4, 4) == null && body.getMainHandItem().is(Items.DIAMOND_SWORD), "an unarmed construct is given a sword");
        check(Stats.of(c, Stage.ENCHANTED).blow() > after.blow() + 5, "and strikes the harder for it");

        // a piece too great for the command that is left
        ServerPlayer small = owner(ctx, "Squire", 53, Stage.LIVING, 600, 100000);
        Construct mine = OrderTests.raise(small, LEATHER, null);
        small.getInventory().clearContent();
        ItemStack great = new ItemStack(Items.NETHERITE_CHESTPLATE);
        var enchantments = ctx.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        great.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION), 4);
        great.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 3);
        great.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.THORNS), 3);
        for (int i = 0; i < 30; i++) {
            great.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.MENDING), 1);
        }
        small.getInventory().setItem(0, great);
        Stats would = Workshop.swap(T.maxMagicule(small), Stage.LIVING, mine.gear, mine.role, 0, mine.invested, 1, great, 0, false).after();
        if (would.capacity() - Stats.of(mine, Stage.LIVING).capacity() > Legion.capacity(small, Stage.LIVING) - Legion.used(small.getServer(), small.getUUID(), Stage.LIVING)) {
            check("no_capacity".equals(Workshop.forge(small, mine.id, Workshop.REPLACE, 1, 0)) && small.getInventory().getItem(0) == great,
                    "a piece that would take more command than is free is refused, and stays in the pack");
        }

        // a dormant one is always at hand
        c.lastFight = -100000;
        check(zavi.livingarmor.legion.Orders.give(p, java.util.List.of(c.id), zavi.livingarmor.legion.Orders.Command.REST, null, null, 0).obeyed() == 1, "put to rest");
        check(Workshop.forge(p, c.id, Workshop.REPLACE, 3, 5) == null && c.gear[3].is(Items.DIAMOND_BOOTS) && count(p, Items.DIAMOND_BOOTS) == 0, "a dormant construct can be given new boots");
        ctx.succeed();
    }
}
