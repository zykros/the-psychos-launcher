package zavi.psychotokens.test;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import zavi.psychotokens.Config;
import zavi.psychotokens.PsychoTokens;
import zavi.psychotokens.ShopHandler;
import zavi.psychotokens.Tokens;

import java.util.ArrayList;

/** Tests that run inside a real (headless) Minecraft server. */
public class PsychoTokensTests implements FabricGameTest {
    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new GameTestException(what);
        }
    }

    private static int count(ServerPlayerEntity p, Item item) {
        int n = 0;
        for (int i = 0; i < p.getInventory().size(); i++) {
            ItemStack s = p.getInventory().getStack(i);
            if (s.isOf(item) && !Tokens.isToken(s)) {
                n += s.getCount();
            }
        }
        return n;
    }

    private static Config shopConfig() {
        Config c = new Config();
        c.shop = new ArrayList<>();
        c.shop.add(new Config.Offer("minecraft:diamond", 4, 3));
        c.shop.add(new Config.Offer("nosuchmod:nothing", 1, 1)); // skipped: slot 1 gets the next real offer
        c.shop.add(new Config.Offer("minecraft:cooked_beef", 200, 1)); // more than one stack
        c.shop.add(new Config.Offer("minecraft:elytra", 1, 30));
        return c;
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void tokensAreRecognised(TestContext ctx) {
        ItemStack token = Tokens.create(3);
        check(Tokens.isToken(token) && token.getCount() == 3, "a made token should be a token");
        check(!Tokens.isToken(new ItemStack(Items.GOLD_NUGGET, 3)), "a plain gold nugget is not a token");
        check(!Tokens.isToken(ItemStack.EMPTY), "nothing is not a token");
        check(token.getName().getString().equals("Psycho Token"), "name: " + token.getName().getString());
        var model = token.get(net.minecraft.component.DataComponentTypes.CUSTOM_MODEL_DATA);
        check(model != null && model.value() == Tokens.MODEL, "the token should carry its picture number");
        // A token from before it had a picture is still a token.
        ItemStack old = Tokens.create(1);
        old.remove(net.minecraft.component.DataComponentTypes.CUSTOM_MODEL_DATA);
        check(Tokens.isToken(old), "an older token without a picture should still count");

        ServerPlayerEntity p = FakePlayer.get(ctx.getWorld());
        p.getInventory().clear();
        Tokens.give(p, 70); // more than one stack
        p.getInventory().offerOrDrop(new ItemStack(Items.GOLD_NUGGET, 10));
        check(Tokens.count(p) == 70, "balance " + Tokens.count(p));
        check(!Tokens.take(p, 71) && Tokens.count(p) == 70, "taking more than there is takes nothing");
        check(Tokens.take(p, 66) && Tokens.count(p) == 4, "balance after spending 66: " + Tokens.count(p));
        check(count(p, Items.GOLD_NUGGET) == 10, "plain nuggets must not be spent as tokens");
        p.getInventory().clear();
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void buyingFromTheShop(TestContext ctx) {
        ServerPlayerEntity p = FakePlayer.get(ctx.getWorld());
        p.getInventory().clear();
        Tokens.give(p, 5);
        ShopHandler shop = new ShopHandler(1, p.getInventory(), shopConfig());

        check(shop.getSlot(0).getStack().isOf(Items.DIAMOND), "first offer shown");
        check(shop.getSlot(1).getStack().isOf(Items.COOKED_BEEF), "an unknown item is skipped, not shown as a gap");
        check(shop.getSlot(2).getStack().isOf(Items.ELYTRA), "third offer shown");

        shop.onSlotClick(0, 0, SlotActionType.PICKUP, p); // 4 diamonds for 3 tokens
        check(count(p, Items.DIAMOND) == 4 && Tokens.count(p) == 2, "after buying: " + count(p, Items.DIAMOND) + " diamonds, " + Tokens.count(p) + " tokens");
        check(shop.getCursorStack().isEmpty(), "nothing should be picked up out of the shop");
        check(shop.getSlot(0).getStack().isOf(Items.DIAMOND), "the offer stays on the shelf");

        shop.onSlotClick(0, 0, SlotActionType.PICKUP, p); // cannot afford a second time
        check(count(p, Items.DIAMOND) == 4 && Tokens.count(p) == 2, "a purchase that cannot be afforded changes nothing");

        shop.onSlotClick(2, 0, SlotActionType.PICKUP, p); // elytra costs 30
        check(count(p, Items.ELYTRA) == 0 && Tokens.count(p) == 2, "the elytra is out of reach");

        shop.onSlotClick(1, 0, SlotActionType.QUICK_MOVE, p); // shift-click buys too: 200 beef for 1
        check(count(p, Items.COOKED_BEEF) == 200 && Tokens.count(p) == 1, "bulk purchase: " + count(p, Items.COOKED_BEEF) + " beef, " + Tokens.count(p) + " tokens");

        shop.onSlotClick(49, 0, SlotActionType.PICKUP, p); // the balance display and the border are not for sale
        shop.onSlotClick(45, 0, SlotActionType.PICKUP, p);
        check(shop.getCursorStack().isEmpty() && Tokens.count(p) == 1, "the bottom row cannot be taken");
        p.getInventory().clear();
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void theShopCannotBeRobbedOrStuffed(TestContext ctx) {
        ServerPlayerEntity p = FakePlayer.get(ctx.getWorld());
        p.getInventory().clear();
        p.getInventory().setStack(0, new ItemStack(Items.DIRT, 32)); // hotbar slot 0
        ShopHandler shop = new ShopHandler(1, p.getInventory(), shopConfig());
        int playerSlot = -1;
        for (int i = 54; i < shop.slots.size(); i++) {
            if (shop.getSlot(i).getStack().isOf(Items.DIRT)) {
                playerSlot = i;
            }
        }
        check(playerSlot >= 54, "the player's dirt should be visible below the shop");

        // Every kind of click on a shop slot, with no tokens: nothing may leave.
        for (SlotActionType type : SlotActionType.values()) {
            for (int button = 0; button < 2; button++) {
                shop.onSlotClick(0, button, type, p);
                shop.onSlotClick(2, button, type, p);
            }
        }
        check(count(p, Items.DIAMOND) == 0 && count(p, Items.ELYTRA) == 0, "items left the shop without being paid for");
        check(shop.getCursorStack().isEmpty(), "something is on the cursor");
        check(shop.getSlot(0).getStack().isOf(Items.DIAMOND) && shop.getSlot(2).getStack().isOf(Items.ELYTRA), "the shelves changed");

        // Shift-clicking the player's own items must not push them into the shop.
        shop.onSlotClick(playerSlot, 0, SlotActionType.QUICK_MOVE, p);
        check(count(p, Items.DIRT) == 32, "the player's dirt went somewhere: " + count(p, Items.DIRT));
        // Picking up their own item and clicking a shop slot must not leave it there.
        shop.onSlotClick(playerSlot, 0, SlotActionType.PICKUP, p);
        check(shop.getCursorStack().isOf(Items.DIRT), "the player can still pick up their own items");
        shop.onSlotClick(5, 0, SlotActionType.PICKUP, p);
        check(shop.getCursorStack().isOf(Items.DIRT) && shop.getSlot(5).getStack().isEmpty(), "an item was put into the shop");
        shop.onSlotClick(playerSlot, 0, SlotActionType.PICKUP, p); // put it back
        check(count(p, Items.DIRT) == 32 && shop.getCursorStack().isEmpty(), "the player's item was lost");
        p.getInventory().clear();
        ctx.complete();
    }

    private static int tokensOnGround(TestContext ctx) {
        Box area = new Box(ctx.getAbsolutePos(BlockPos.ORIGIN)).expand(12);
        int n = 0;
        for (ItemEntity e : ctx.getWorld().getEntitiesByClass(ItemEntity.class, area, e -> Tokens.isToken(e.getStack()))) {
            n += e.getStack().getCount();
            e.discard();
        }
        return n;
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "drops")
    public void monstersDropTokens(TestContext ctx) {
        Config before = PsychoTokens.config();
        try {
            ServerPlayerEntity p = FakePlayer.get(ctx.getWorld());
            Config c = shopConfig();
            c.announceDrops = true;
            tokensOnGround(ctx);

            c.dropChance = 1.0;
            PsychoTokens.setConfig(c);
            ZombieEntity zombie = ctx.spawnMob(EntityType.ZOMBIE, 2, 2, 2);
            zombie.damage(ctx.getWorld().getDamageSources().playerAttack(p), 10000f);
            check(zombie.isDead(), "the zombie should be dead");
            check(tokensOnGround(ctx) == 1, "a monster killed by a player should drop a token when the chance is 100%");

            CowEntity cow = ctx.spawnMob(EntityType.COW, 2, 2, 2);
            cow.damage(ctx.getWorld().getDamageSources().playerAttack(p), 10000f);
            check(tokensOnGround(ctx) == 0, "animals do not drop tokens");

            ZombieEntity unlucky = ctx.spawnMob(EntityType.ZOMBIE, 2, 2, 2);
            unlucky.damage(ctx.getWorld().getDamageSources().generic(), 10000f);
            check(tokensOnGround(ctx) == 0, "a monster that was not killed by a player drops nothing");

            c.dropChance = 0.0;
            ZombieEntity none = ctx.spawnMob(EntityType.ZOMBIE, 2, 2, 2);
            none.damage(ctx.getWorld().getDamageSources().playerAttack(p), 10000f);
            check(tokensOnGround(ctx) == 0, "no drops when the chance is 0");
        } finally {
            PsychoTokens.setConfig(before);
        }
        ctx.complete();
    }
}
