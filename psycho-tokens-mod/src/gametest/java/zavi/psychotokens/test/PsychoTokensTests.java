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
import zavi.psychotokens.Warp;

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

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void theShopSellsTheWarp(TestContext ctx) {
        // A settings file from an older version is cleared down to the warp alone, once.
        Config old = new Config();
        old.shop = new ArrayList<>();
        old.shop.add(new Config.Offer("minecraft:diamond", 4, 3));
        check(Config.upgradeForTest(old) && old.shop.size() == 1 && Warp.SHOP_ID.equals(old.shop.get(0).item) && old.shop.get(0).price == 5,
                "an older settings file should end up selling only the warp, for 5 tokens");
        old.shop.add(new Config.Offer("minecraft:emerald", 1, 1));
        check(!Config.upgradeForTest(old) && old.shop.size() == 2, "and only once: offers added afterwards stay");
        old.shop.remove(1);

        // A price the host set for the warp is kept.
        Config priced = new Config();
        priced.configVersion = 2;
        priced.shop = new ArrayList<>();
        priced.shop.add(new Config.Offer("minecraft:elytra", 1, 30));
        priced.shop.add(new Config.Offer(Warp.SHOP_ID, 2, 9));
        priced.shop.add(new Config.Offer("minecraft:diamond", 4, 3));
        check(Config.upgradeForTest(priced) && priced.shop.size() == 1 && priced.shop.get(0).price == 9 && priced.shop.get(0).count == 2,
                "the host's own warp price should survive");

        ServerPlayerEntity p = FakePlayer.get(ctx.getWorld());
        p.getInventory().clear();
        Tokens.give(p, 7);
        ShopHandler shop = new ShopHandler(1, p.getInventory(), old);
        check(Warp.isWarp(shop.getSlot(0).getStack()), "the warp should be on the shelf");
        shop.onSlotClick(0, 0, SlotActionType.PICKUP, p);
        check(Warp.count(p) == 1 && Tokens.count(p) == 2, "bought: " + Warp.count(p) + " warps, " + Tokens.count(p) + " tokens left");
        shop.onSlotClick(0, 0, SlotActionType.PICKUP, p);
        check(Warp.count(p) == 1 && Tokens.count(p) == 2, "a second warp cannot be afforded");
        check(!Warp.isWarp(new ItemStack(Items.ECHO_SHARD)) && !Tokens.isToken(Warp.create(1)), "a plain echo shard is not a warp, and a warp is not a token");
        p.getInventory().clear();
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 200)
    public void warpingUsesItUpAndProtects(TestContext ctx) {
        ServerPlayerEntity p = FakePlayer.get(ctx.getWorld());
        ServerPlayerEntity other = FakePlayer.get(ctx.getWorld(), new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000aa"), "Other"));
        p.getInventory().clear();
        p.setHealth(p.getMaxHealth());
        p.setLastDeathPos(java.util.Optional.empty());

        check(!Warp.toGrave(p), "there is no warp to use yet");
        p.getInventory().offerOrDrop(Warp.create(3));
        check(!Warp.toGrave(p) && Warp.count(p) == 3, "no grave: nothing happens and the warp is kept");
        check(!Warp.toPlayer(p, p) && !Warp.toPlayer(p, null) && Warp.count(p) == 3, "no warping to yourself or to nobody");

        BlockPos died = ctx.getAbsolutePos(new BlockPos(3, 2, 3));
        p.setLastDeathPos(java.util.Optional.of(net.minecraft.util.math.GlobalPos.create(ctx.getWorld().getRegistryKey(), died)));
        check(Warp.grave(p).isPresent(), "the grave should be known");
        check(Warp.toGrave(p) && Warp.count(p) == 2, "warping to the grave uses one warp up");
        check(Warp.isSafe(p), "safe after arriving");
        // (A simulated player cannot be hurt at all, so the rule itself is
        // asked: "may this player be damaged?")
        var mayHurt = net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.invoker();
        check(!mayHurt.allowDamage(p, ctx.getWorld().getDamageSources().generic(), 6f)
                && !mayHurt.allowDamage(p, ctx.getWorld().getDamageSources().lava(), 6f), "nothing should hurt in the safe time");
        check(mayHurt.allowDamage(other, ctx.getWorld().getDamageSources().generic(), 6f), "someone who did not warp is not protected");

        check(Warp.toPlayer(p, other) && Warp.count(p) == 1, "warping to a player uses one up");

        // The window: one head for the other player, and the grave.
        zavi.psychotokens.WarpHandler menu = new zavi.psychotokens.WarpHandler(1, p.getInventory(), java.util.List.of(other));
        check(menu.getSlot(0).getStack().isOf(Items.PLAYER_HEAD) && menu.getSlot(22).getStack().isOf(Items.SKELETON_SKULL), "the menu should show the player and the grave");
        for (SlotActionType type : SlotActionType.values()) {
            menu.onSlotClick(9, 0, type, p); // an empty menu slot
        }
        check(menu.getCursorStack().isEmpty() && menu.getSlot(0).getStack().isOf(Items.PLAYER_HEAD), "the menu cannot be taken apart");
        menu.onSlotClick(22, 0, SlotActionType.PICKUP, p); // the grave
        check(Warp.count(p) == 0, "picking the grave in the menu warps: " + Warp.count(p) + " left");

        ctx.waitAndRun(Warp.SAFE_TICKS + 5, () -> {
            check(!Warp.isSafe(p), "the safe time should be over after three seconds");
            check(mayHurt.allowDamage(p, ctx.getWorld().getDamageSources().generic(), 2f), "and damage works again");
            p.getInventory().clear();
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void tokensOnTheGroundGetABeam(TestContext ctx) {
        BlockPos at = ctx.getAbsolutePos(new BlockPos(2, 2, 2));
        ItemEntity token = new ItemEntity(ctx.getWorld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Tokens.create(1));
        ItemEntity nugget = new ItemEntity(ctx.getWorld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, new ItemStack(Items.GOLD_NUGGET));
        ctx.getWorld().spawnEntity(token);
        ctx.getWorld().spawnEntity(nugget);
        check(zavi.psychotokens.Beams.isTracked(token) && token.isGlowing(), "a token on the ground should be lit up");
        check(!zavi.psychotokens.Beams.isTracked(nugget) && !nugget.isGlowing(), "a plain nugget should not");
        for (int i = 0; i < 6; i++) {
            zavi.psychotokens.Beams.tick(ctx.getWorld().getServer()); // drawing it must not fail
        }
        token.discard();
        zavi.psychotokens.Beams.tick(ctx.getWorld().getServer());
        zavi.psychotokens.Beams.tick(ctx.getWorld().getServer());
        zavi.psychotokens.Beams.tick(ctx.getWorld().getServer());
        check(!zavi.psychotokens.Beams.isTracked(token), "a token that is picked up or gone loses its beam");
        nugget.discard();
        ctx.complete();
    }

    private static ItemStack crafted(TestContext ctx, ItemStack... grid) {
        var stacks = new ArrayList<ItemStack>();
        for (int i = 0; i < 9; i++) {
            stacks.add(i < grid.length ? grid[i].copyWithCount(1) : ItemStack.EMPTY);
        }
        var input = net.minecraft.recipe.input.CraftingRecipeInput.create(3, 3, stacks);
        var world = ctx.getWorld();
        return world.getRecipeManager().getFirstMatch(net.minecraft.recipe.RecipeType.CRAFTING, input, world)
                .map(r -> r.value().craft(input, world.getRegistryManager())).orElse(ItemStack.EMPTY);
    }

    private static ItemStack[] grid(ItemStack eight, ItemStack middle) {
        ItemStack[] g = new ItemStack[9];
        java.util.Arrays.fill(g, eight);
        g[4] = middle;
        return g;
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void tokensAndWarpsCannotBeCraftedAway(TestContext ctx) {
        ItemStack nugget = new ItemStack(Items.GOLD_NUGGET), token = Tokens.create(1);
        ItemStack shard = new ItemStack(Items.ECHO_SHARD), warp = Warp.create(1);

        // The ordinary items still craft as they always did.
        check(crafted(ctx, grid(nugget, nugget)).isOf(Items.GOLD_INGOT), "nine plain nuggets should still make an ingot");
        check(crafted(ctx, grid(nugget, new ItemStack(Items.CARROT))).isOf(Items.GOLDEN_CARROT), "plain nuggets should still make a golden carrot");
        check(crafted(ctx, grid(shard, new ItemStack(Items.COMPASS))).isOf(Items.RECOVERY_COMPASS), "plain echo shards should still make a recovery compass");

        // Tokens and warps do not, alone or mixed in with the real thing.
        check(crafted(ctx, grid(token, token)).isEmpty(), "nine tokens must not make an ingot");
        check(crafted(ctx, grid(nugget, token)).isEmpty(), "one token among nuggets must not be used up");
        check(crafted(ctx, grid(token, new ItemStack(Items.CARROT))).isEmpty(), "tokens must not make a golden carrot");
        check(crafted(ctx, grid(token, new ItemStack(Items.MELON_SLICE))).isEmpty(), "tokens must not make a glistering melon");
        check(crafted(ctx, grid(warp, new ItemStack(Items.COMPASS))).isEmpty(), "warps must not make a recovery compass");
        check(crafted(ctx, grid(shard, new ItemStack(Items.COMPASS))[0], warp).isEmpty(), "a warp is not an ingredient of anything");

        var world = ctx.getWorld();
        var tokens = new ArrayList<ItemStack>();
        for (int i = 0; i < 9; i++) {
            tokens.add(Tokens.create(1));
        }
        var input = net.minecraft.recipe.input.CraftingRecipeInput.create(3, 3, tokens);
        check(world.getRecipeManager().getAllMatches(net.minecraft.recipe.RecipeType.CRAFTING, input, world).isEmpty(), "no recipe at all should match tokens");

        var nuggets = net.minecraft.recipe.Ingredient.ofItems(Items.GOLD_NUGGET);
        check(nuggets.test(nugget) && !nuggets.test(token), "a token should not count as a gold nugget ingredient");
        var shards = net.minecraft.recipe.Ingredient.ofItems(Items.ECHO_SHARD);
        check(shards.test(shard) && !shards.test(warp), "a warp should not count as an echo shard ingredient");

        // And at a real crafting table: the result slot stays empty.
        ServerPlayerEntity p = FakePlayer.get(world);
        p.getInventory().clear();
        var table = new net.minecraft.screen.CraftingScreenHandler(1, p.getInventory(),
                net.minecraft.screen.ScreenHandlerContext.create(world, ctx.getAbsolutePos(new BlockPos(1, 2, 1))));
        for (int slot = 1; slot <= 9; slot++) {
            table.getSlot(slot).setStack(new ItemStack(Items.GOLD_NUGGET));
        }
        table.onContentChanged(null);
        check(table.getSlot(0).getStack().isOf(Items.GOLD_INGOT), "the table should offer an ingot for nuggets, got " + table.getSlot(0).getStack());
        for (int slot = 1; slot <= 9; slot++) {
            table.getSlot(slot).setStack(Tokens.create(1));
        }
        table.onContentChanged(null);
        check(table.getSlot(0).getStack().isEmpty(), "the table must offer nothing for tokens, got " + table.getSlot(0).getStack());
        ctx.complete();
    }
}
