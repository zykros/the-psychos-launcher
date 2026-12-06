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
import zavi.psychotokens.Deaths;
import zavi.psychotokens.PsychoTokens;
import zavi.psychotokens.ShopHandler;
import zavi.psychotokens.Tokens;
import zavi.psychotokens.Warp;

import java.util.ArrayList;

/** Tests that run inside a real (headless) Minecraft server. */
public class PsychoTokensTests implements FabricGameTest {
    /** Runs part of a test, turning an unexpected error into a failure that says where it came from. */
    private static void named(Runnable part) {
        try {
            part.run();
        } catch (GameTestException e) {
            throw e;
        } catch (RuntimeException e) {
            StringBuilder where = new StringBuilder(e.toString());
            for (int i = 0; i < Math.min(5, e.getStackTrace().length); i++) {
                where.append(" < ").append(e.getStackTrace()[i]);
            }
            throw new GameTestException(where.toString());
        }
    }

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

            // Hurt by a player, then finished off by something else (fire, a fall, a spell
            // that names nobody): the game still counts it as the player's kill, and so do we.
            ZombieEntity finished = ctx.spawnMob(EntityType.ZOMBIE, 2, 2, 2);
            finished.damage(ctx.getWorld().getDamageSources().playerAttack(p), 1f);
            check(!finished.isDead(), "one point of damage should not kill a zombie");
            finished.damage(ctx.getWorld().getDamageSources().magic(), 10000f);
            check(finished.isDead() && tokensOnGround(ctx) == 1, "a monster a player hurt and something else finished should still drop a token");

            // An arrow shot by a player counts as that player's kill.
            ZombieEntity shot = ctx.spawnMob(EntityType.ZOMBIE, 2, 2, 2);
            var arrow = new net.minecraft.entity.projectile.ArrowEntity(EntityType.ARROW, ctx.getWorld());
            shot.damage(ctx.getWorld().getDamageSources().arrow(arrow, p), 10000f);
            check(tokensOnGround(ctx) == 1, "a monster shot by a player should drop a token");

            // A monster from the game's "monster" heading that is not of the usual kind (as other mods' mobs can be).
            var ghast = ctx.spawnMob(EntityType.GHAST, 2, 2, 2);
            ghast.damage(ctx.getWorld().getDamageSources().playerAttack(p), 10000f);
            check(tokensOnGround(ctx) == 1, "anything under the monster heading should drop a token");

            c.dropChance = 0.0;
            ZombieEntity none = ctx.spawnMob(EntityType.ZOMBIE, 2, 2, 2);
            none.damage(ctx.getWorld().getDamageSources().playerAttack(p), 10000f);
            check(tokensOnGround(ctx) == 0, "no drops when the chance is 0");
        } finally {
            PsychoTokens.setConfig(before);
        }
        ctx.complete();
    }

    // Mobs of a mod named in the settings count as monsters (Tensura's are not the game's kind of
    // monster, and the real mod cannot be run here); a tamed one never does.
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "drops")
    public void mobsNamedInTheSettingsDropTokens(TestContext ctx) {
        Config before = PsychoTokens.config();
        try {
            ServerPlayerEntity p = FakePlayer.get(ctx.getWorld());
            Config c = shopConfig();
            c.dropChance = 1.0;
            PsychoTokens.setConfig(c);
            tokensOnGround(ctx);

            var wolf = ctx.spawnMob(EntityType.WOLF, 2, 2, 2);
            wolf.damage(ctx.getWorld().getDamageSources().playerAttack(p), 10000f);
            check(tokensOnGround(ctx) == 0, "a wolf is not a monster and is on no list");

            c.alsoDropFrom.add("minecraft:wolf");
            var listed = ctx.spawnMob(EntityType.WOLF, 2, 2, 2);
            listed.damage(ctx.getWorld().getDamageSources().playerAttack(p), 10000f);
            check(tokensOnGround(ctx) == 1, "a kind named in alsoDropFrom should drop a token");

            var pet = ctx.spawnMob(EntityType.WOLF, 2, 2, 2);
            pet.setOwnerUuid(java.util.UUID.randomUUID());
            pet.setTamed(true, false);
            pet.damage(ctx.getWorld().getDamageSources().playerAttack(p), 10000f);
            check(pet.isDead() && tokensOnGround(ctx) == 0, "somebody's pet must never drop a token");

            c.alsoDropFrom.clear();
            c.alsoDropFrom.add("Minecraft"); // a whole mod, however it is typed
            var cow = ctx.spawnMob(EntityType.COW, 2, 2, 2);
            cow.damage(ctx.getWorld().getDamageSources().playerAttack(p), 10000f);
            check(tokensOnGround(ctx) == 1, "naming a whole mod should count all its mobs");

            c.alsoDropFrom.clear();
            c.dropChance = 0.0;
            c.bossMobs.add("minecraft:cow");
            c.bossTokens = 3;
            var bossCow = ctx.spawnMob(EntityType.COW, 2, 2, 2);
            bossCow.damage(ctx.getWorld().getDamageSources().playerAttack(p), 10000f);
            check(tokensOnGround(ctx) == 3, "a kind named in bossMobs should always drop the boss amount");
        } finally {
            PsychoTokens.setConfig(before);
        }
        ctx.complete();
    }

    // Bosses grow with the Tensura power of the players fighting them. Tensura cannot be run here, so
    // it is asked through a stand-in with the same names; the numbers are passed in, never set on the
    // settings the other tests share.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void bossesGrowWithTensuraPower(TestContext ctx) {
        named(() -> {
            ServerPlayerEntity p = FakePlayer.get(ctx.getWorld());
            String fake = FakeTensuraStorages.class.getName();
            check(zavi.psychotokens.Tensura.ep(p) == 0, "without Tensura on the server, everybody's EP is 0");
            check(zavi.psychotokens.Tensura.ep("no.such.Mod", p) == 0, "a missing mod means 0");
            var zombie = ctx.spawnMob(EntityType.ZOMBIE, 2, 2, 2);
            check(zavi.psychotokens.Tensura.ep(fake, zombie) == 0, "somebody Tensura knows nothing of has 0");
            FakeTensuraStorages.EP.put(zombie.getUuid(), 123456.0);
            check(zavi.psychotokens.Tensura.ep(fake, zombie) == 123456.0, "the EP Tensura gives should be read: " + zavi.psychotokens.Tensura.ep(fake, zombie));
            FakeTensuraStorages.EP.remove(zombie.getUuid());

            var none = zavi.psychotokens.BossScaling.factorsFor(10000, 10000, 0.5, 0.25, 8);
            check(none.health() == 1 && none.damage() == 1, "at the starting EP a boss is its ordinary self");
            check(zavi.psychotokens.BossScaling.factorsFor(0, 10000, 0.5, 0.25, 8).health() == 1, "and under it, or with no Tensura");
            var twice = zavi.psychotokens.BossScaling.factorsFor(40000, 10000, 0.5, 0.25, 8);
            check(Math.abs(twice.health() - 2.0) < 1e-9 && Math.abs(twice.damage() - 1.5) < 1e-9, "two doublings: twice the health, half as much damage again, not " + twice);
            var capped = zavi.psychotokens.BossScaling.factorsFor(1e15, 10000, 0.5, 0.25, 8);
            check(capped.health() == 8 && capped.damage() == 8, "never past the most allowed: " + capped);

            // A grown boss has more health, keeps the share it had left, and hits harder.
            float ordinary = zombie.getMaxHealth();
            zombie.setHealth(ordinary / 2);
            zavi.psychotokens.BossScaling.apply(zombie, 3, 2);
            check(Math.abs(zombie.getMaxHealth() - ordinary * 3) < 0.01 && Math.abs(zombie.getHealth() - ordinary * 1.5f) < 0.01,
                    "three times the health, still half full: " + zombie.getHealth() + "/" + zombie.getMaxHealth());
            var cow = ctx.spawnMob(EntityType.COW, 4, 2, 4);
            float had = cow.getHealth();
            cow.damage(ctx.getWorld().getDamageSources().mobAttack(zombie), 2f);
            check(Math.abs((had - cow.getHealth()) - 4f) < 0.01, "a hit of 2 from a boss grown to twice the damage should do 4, not " + (had - cow.getHealth()));
            var other = ctx.spawnMob(EntityType.COW, 4, 2, 2);
            other.damage(ctx.getWorld().getDamageSources().mobAttack(cow), 2f);
            check(Math.abs((other.getMaxHealth() - other.getHealth()) - 2f) < 0.01, "anything else hits as it always did");

            // Growing again swaps the old boost for the new one rather than stacking them, and going
            // back to normal takes it all away.
            zavi.psychotokens.BossScaling.apply(zombie, 4, 2);
            check(Math.abs(zombie.getMaxHealth() - ordinary * 4) < 0.01 && Math.abs(zombie.getHealth() - ordinary * 2f) < 0.01, "four times, not three times four: " + zombie.getMaxHealth());
            zavi.psychotokens.BossScaling.apply(zombie, 1, 1);
            check(Math.abs(zombie.getMaxHealth() - ordinary) < 0.01 && Math.abs(zombie.getHealth() - ordinary / 2) < 0.01, "back to its ordinary self: " + zombie.getHealth() + "/" + zombie.getMaxHealth());
            var third = ctx.spawnMob(EntityType.COW, 2, 2, 4);
            third.damage(ctx.getWorld().getDamageSources().mobAttack(zombie), 2f);
            check(Math.abs((third.getMaxHealth() - third.getHealth()) - 2f) < 0.01, "and hitting as it always did");

            // Second by second: it grows for the strongest player near, never shrinks while anybody is
            // still there, and is itself again once everybody has been gone for half a minute.
            var two = new zavi.psychotokens.BossScaling.Factors(2, 1.5);
            check(zavi.psychotokens.BossScaling.seeForTest(zombie, true, two) && Math.abs(zombie.getMaxHealth() - ordinary * 2) < 0.01, "a strong player comes near: it grows");
            check(!zavi.psychotokens.BossScaling.seeForTest(zombie, true, two), "and is not told to grow again every second");
            check(!zavi.psychotokens.BossScaling.seeForTest(zombie, true, new zavi.psychotokens.BossScaling.Factors(1, 1)) && Math.abs(zombie.getMaxHealth() - ordinary * 2) < 0.01,
                    "a weaker player left alone with it does not make it shrink mid-fight");
            for (int second = 1; second < 30; second++) {
                zavi.psychotokens.BossScaling.seeForTest(zombie, false, two);
            }
            check(Math.abs(zombie.getMaxHealth() - ordinary * 2) < 0.01, "29 seconds alone: still grown");
            zavi.psychotokens.BossScaling.seeForTest(zombie, false, two);
            check(Math.abs(zombie.getMaxHealth() - ordinary) < 0.01 && zavi.psychotokens.BossScaling.healthFactor(zombie) == 1, "half a minute alone: its ordinary self again");
            zombie.discard();
        });
        ctx.complete();
    }

    private static final Warp.Kind DEATH = Warp.Kind.DEATH, HOME = Warp.Kind.HOME;

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void theShopSellsTheTwoWarps(TestContext ctx) {
        // A settings file from before 1.2.2 ends up selling only the two warps, 1 token each.
        Config old = new Config();
        old.shop = new ArrayList<>();
        old.shop.add(new Config.Offer("minecraft:diamond", 4, 3));
        check(Config.upgradeForTest(old) && old.shop.size() == 7 && zavi.psychotokens.DeathNote.SHOP_ID.equals(old.shop.get(4).item) && old.shop.get(4).price == 3
                        && DEATH.shopId().equals(old.shop.get(0).item) && old.shop.get(0).price == 1 && old.shop.get(0).count == 1
                        && HOME.shopId().equals(old.shop.get(1).item) && old.shop.get(1).price == 1
                        && Warp.Kind.SUMMON.shopId().equals(old.shop.get(2).item) && old.shop.get(2).price == 5
                        && Warp.Kind.PORTAL.shopId().equals(old.shop.get(3).item) && old.shop.get(3).price == 10,
                "an old settings file should end up selling the four warps at their prices");
        old.shop.add(new Config.Offer("minecraft:emerald", 1, 1));
        check(!Config.upgradeForTest(old) && old.shop.size() == 8, "and only once: offers added afterwards stay");
        old.shop.remove(7);

        // A 1.2.2 file: the single warp goes, the two new ones come, the host's own offers stay.
        Config last = new Config();
        last.configVersion = 3;
        last.shop = new ArrayList<>();
        last.shop.add(new Config.Offer(Warp.OLD_SHOP_ID, 1, 5));
        last.shop.add(new Config.Offer("minecraft:elytra", 1, 30));
        check(Config.upgradeForTest(last) && last.shop.size() == 8 && DEATH.shopId().equals(last.shop.get(0).item)
                        && HOME.shopId().equals(last.shop.get(1).item) && Warp.Kind.SUMMON.shopId().equals(last.shop.get(2).item)
                        && Warp.Kind.PORTAL.shopId().equals(last.shop.get(3).item) && "minecraft:elytra".equals(last.shop.get(4).item),
                "a 1.2.2 file should swap the warp for the new ones and keep the rest");

        // A 1.3/1.4 file: the host's own prices and extra offers stay, and the two new warps follow the old two.
        Config recent = new Config();
        recent.configVersion = 4;
        recent.shop = new ArrayList<>();
        recent.shop.add(new Config.Offer(DEATH.shopId(), 1, 3));
        recent.shop.add(new Config.Offer("minecraft:diamond", 4, 3));
        recent.shop.add(new Config.Offer(HOME.shopId(), 1, 2));
        check(Config.upgradeForTest(recent) && recent.shop.size() == 8 && zavi.psychotokens.DeathNote.SHOP_ID.equals(recent.shop.get(5).item) && recent.shop.get(0).price == 3 && recent.shop.get(2).price == 2
                        && Warp.Kind.SUMMON.shopId().equals(recent.shop.get(3).item) && recent.shop.get(3).price == 5
                        && Warp.Kind.PORTAL.shopId().equals(recent.shop.get(4).item) && recent.shop.get(4).price == 10,
                "a 1.4 file should gain Psycho Summon for 5 and Psycho Portal for 10 after the warps it has");

        // A file from 1.5.0 that lacks the settings added since gets them written in, at their usual
        // values, and nothing the host set is changed. (This is the owner's own file.)
        String file = "{\"dropChance\": 1, \"bossTokens\": 5, \"announceDrops\": true, \"deathPointsKept\": 5, \"shopTitle\": \"Psycho Shop\", \"configVersion\": 5,"
                + " \"shop\": [{\"item\": \"psychotokens:psycho_death\", \"count\": 1, \"price\": 1}, {\"item\": \"psychotokens:psycho_home\", \"count\": 1, \"price\": 1},"
                + " {\"item\": \"psychotokens:psycho_summon\", \"count\": 1, \"price\": 7}, {\"item\": \"psychotokens:psycho_portal\", \"count\": 1, \"price\": 10}]}";
        String written = Config.rewrittenForTest(file);
        check(written != null, "a file lacking newer settings should be rewritten with them");
        var json = com.google.gson.JsonParser.parseString(written).getAsJsonObject();
        check(json.has("alsoDropFrom") && json.getAsJsonArray("alsoDropFrom").size() == 4 && json.getAsJsonArray("alsoDropFrom").get(0).getAsString().equals("tensura")
                        && written.contains("\"iceandfire:sea_serpent\"") && written.contains("\"iceandfire:deathworm\"") && written.contains("\"iceandfire:cockatrice\""),
                "alsoDropFrom should be written in, naming Tensura and Ice and Fire's animal-filed monsters: " + written);
        check(json.has("bossMobs") && json.getAsJsonArray("bossMobs").size() == 9 && written.contains("\"bosses_of_mass_destruction:lich\"") && written.contains("\"bosses_of_mass_destruction:void_blossom\"") && written.contains("\"iceandfire:hydra\"") && written.contains("\"iceandfire:gorgon\"") && written.contains("\"iceandfire:fire_dragon\"")
                        && written.contains("\"iceandfire:ice_dragon\"") && written.contains("\"iceandfire:lightning_dragon\""),
                "bossMobs should be written in, naming Ice and Fire's dragons, hydra and gorgon and the four Bosses of Mass Destruction: " + written);
        check(json.getAsJsonArray("scaledBosses").size() == 2 && json.getAsJsonArray("scaledBosses").get(1).getAsString().equals("minecraft:wither") && json.getAsJsonObject("dropChanceIn").get("minecraft:the_nether").getAsDouble() == 0.04 && json.getAsJsonArray("scaledBosses").get(0).getAsString().equals("bosses_of_mass_destruction")
                        && json.get("bossScalingStartEP").getAsDouble() == 10000 && json.get("bossScalingHealth").getAsDouble() == 0.5
                        && json.get("bossScalingDamage").getAsDouble() == 0.25 && json.get("bossScalingMost").getAsDouble() == 8,
                "the boss scaling settings should be written in: " + written);
        // (That file is from 1.5: it also gains the Psycho Death Note, at the end of the shop.)
        check(json.get("dropChance").getAsDouble() == 1.0 && json.getAsJsonArray("shop").size() == 7
                        && json.getAsJsonArray("shop").get(2).getAsJsonObject().get("price").getAsInt() == 7 && json.get("configVersion").getAsInt() == 11
                        && json.getAsJsonArray("shop").get(4).getAsJsonObject().get("item").getAsString().equals(zavi.psychotokens.DeathNote.SHOP_ID),
                "the host's own values must be kept: " + written);

        // A 1.5.x file that already has both lists (the owner's, after 1.5.5): Ice and Fire's are added
        // once, what the host listed stays, and nothing is listed twice.
        String listed = file.replace("\"configVersion\": 5,", "\"configVersion\": 5, \"alsoDropFrom\": [\"tensura\", \"IceAndFire:Deathworm\"], \"bossMobs\": [\"tensura:orc_disaster\"],");
        String relisted = Config.rewrittenForTest(listed);
        check(relisted != null, "a version 5 file should gain the Ice and Fire entries");
        var again = com.google.gson.JsonParser.parseString(relisted).getAsJsonObject();
        check(again.getAsJsonArray("alsoDropFrom").size() == 4 && again.getAsJsonArray("alsoDropFrom").get(1).getAsString().equals("IceAndFire:Deathworm")
                        && again.getAsJsonArray("bossMobs").size() == 10 && again.getAsJsonArray("bossMobs").get(0).getAsString().equals("tensura:orc_disaster")
                        && again.get("configVersion").getAsInt() == 11,
                "the host's entries stay and nothing is doubled: " + relisted);
        // A 1.6.0 file (version 6) whose host took a dragon off the list: hydra and gorgon are added, the dragon is not put back.
        String sixth = file.replace("\"configVersion\": 5,", "\"configVersion\": 6, \"alsoDropFrom\": [\"tensura\"], \"bossMobs\": [\"iceandfire:ice_dragon\"],");
        var seventh = com.google.gson.JsonParser.parseString(Config.rewrittenForTest(sixth)).getAsJsonObject();
        check(seventh.getAsJsonArray("bossMobs").size() == 7 && seventh.getAsJsonArray("alsoDropFrom").size() == 1 && seventh.get("configVersion").getAsInt() == 11
                        && seventh.getAsJsonArray("shop").size() == 7,
                "a 1.6.0 file should gain only the hydra, the gorgon and the four Bosses of Mass Destruction: " + seventh);
        // The owner's file today (version 8, mod 1.8.0): the four bosses are added, the shop is not touched.
        String eighth = written.replace("\"configVersion\": 11", "\"configVersion\": 8").replace("\"bosses_of_mass_destruction:gauntlet\",", "").replace("\"bosses_of_mass_destruction:lich\",", "");
        var ninth = com.google.gson.JsonParser.parseString(Config.rewrittenForTest(eighth)).getAsJsonObject();
        check(ninth.getAsJsonArray("bossMobs").size() == 9 && ninth.getAsJsonArray("shop").size() == 7 && ninth.get("configVersion").getAsInt() == 11,
                "a 1.8.0 file should gain the Bosses of Mass Destruction it lacks and nothing else: " + ninth);
        // The owner's file after 1.9.0 (version 9), with a boss taken off the list since: the wither joins
        // the bosses that grow, the boss taken off is not put back.
        String nine = written.replace("\"configVersion\": 11", "\"configVersion\": 9").replace("\"bosses_of_mass_destruction:gauntlet\",", "").replace(",\n    \"minecraft:wither\"", "");
        check(!nine.contains("minecraft:wither"), "the test's own file should have no wither in it: " + nine);
        var tenth = com.google.gson.JsonParser.parseString(Config.rewrittenForTest(nine)).getAsJsonObject();
        check(tenth.getAsJsonArray("bossMobs").size() == 8 && tenth.getAsJsonArray("scaledBosses").size() == 2 && tenth.get("configVersion").getAsInt() == 11,
                "a 1.9.0 file should gain only the wither among the bosses that grow: " + tenth);
        // A different chance where the settings name the dimension, the usual one everywhere else.
        Config where = new Config();
        where.dropChance = 0.02;
        check(PsychoTokens.dropChance(where, net.minecraft.util.Identifier.of("minecraft", "the_nether")) == 0.04, "the Nether starts at twice the usual chance");
        check(PsychoTokens.dropChance(where, net.minecraft.util.Identifier.of("minecraft", "overworld")) == 0.02, "the overworld keeps the usual chance");
        where.dropChanceIn.put(" Minecraft:The_End ", 0.5);
        check(PsychoTokens.dropChance(where, net.minecraft.util.Identifier.of("minecraft", "the_end")) == 0.5, "a dimension is found however it is typed");
        String trimmed = relisted.replace("\"iceandfire:fire_dragon\",", "");
        check(Config.rewrittenForTest(trimmed) == null, "an entry the host removes afterwards is not put back");
        check(Config.rewrittenForTest(written) == null, "a file that has every setting is left alone");

        ServerPlayerEntity p = FakePlayer.get(ctx.getWorld());
        p.getInventory().clear();
        Tokens.give(p, 2);
        ShopHandler shop = new ShopHandler(1, p.getInventory(), old);
        check(Warp.kindOf(shop.getSlot(0).getStack()) == DEATH && Warp.kindOf(shop.getSlot(1).getStack()) == HOME, "both warps should be on the shelf");
        shop.onSlotClick(0, 0, SlotActionType.PICKUP, p);
        shop.onSlotClick(1, 0, SlotActionType.PICKUP, p);
        check(Warp.count(p, DEATH) == 1 && Warp.count(p, HOME) == 1 && Tokens.count(p) == 0,
                "bought: " + Warp.count(p, DEATH) + " death, " + Warp.count(p, HOME) + " home, " + Tokens.count(p) + " tokens left");
        shop.onSlotClick(0, 0, SlotActionType.PICKUP, p);
        check(Warp.count(p, DEATH) == 1, "a second one cannot be afforded");

        check(!Warp.isWarp(new ItemStack(Items.ECHO_SHARD)) && !Tokens.isToken(Warp.create(DEATH, 1)), "a plain echo shard is not a warp, and a warp is not a token");
        check(Warp.create(DEATH, 1).getName().getString().equals("Psycho Death") && Warp.create(HOME, 1).getName().getString().equals("Psycho Home"), "names");
        // A Psycho Warp from before 1.3.0 still being carried works as a Psycho Death.
        ItemStack before = new ItemStack(Items.ECHO_SHARD);
        var tag = new net.minecraft.nbt.NbtCompound();
        tag.putBoolean("psycho_warp", true);
        before.set(net.minecraft.component.DataComponentTypes.CUSTOM_DATA, net.minecraft.component.type.NbtComponent.of(tag));
        check(Warp.kindOf(before) == DEATH, "an old Psycho Warp should count as a Psycho Death");
        p.getInventory().clear();
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 300)
    public void psychoDeathWarpsToSavedDeathPoints(TestContext ctx) {
        ServerPlayerEntity p = FakePlayer.get(ctx.getWorld(), new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000d1"), "Dier"));
        ServerPlayerEntity other = FakePlayer.get(ctx.getWorld(), new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000aa"), "Other"));
        p.getInventory().clear();
        p.setLastDeathPos(java.util.Optional.empty());
        Deaths.clear(p);
        Config before = PsychoTokens.config();
        Config c = new Config();
        c.deathPointsKept = 3;
        PsychoTokens.setConfig(c);
        try {
            p.getInventory().offerOrDrop(Warp.create(DEATH, 4));
            check(Deaths.list(p).isEmpty(), "nobody has died yet");
            var empty = new zavi.psychotokens.DeathHandler(1, p.getInventory(), Deaths.list(p));
            check(empty.getSlot(4).getStack().isOf(Items.BARRIER), "with no death points the menu says so");
            empty.onSlotClick(4, 0, SlotActionType.PICKUP, p);
            check(Warp.count(p, DEATH) == 4, "and nothing is used up");

            // Someone who died before the mod kept a list still has the game's own last death.
            BlockPos first = ctx.getAbsolutePos(new BlockPos(1, 2, 1));
            p.setLastDeathPos(java.util.Optional.of(net.minecraft.util.math.GlobalPos.create(ctx.getWorld().getRegistryKey(), first)));
            check(Deaths.list(p).size() == 1 && Deaths.list(p).get(0).pos().equals(first), "the game's last death should be offered");

            // Four deaths with three kept: the newest three, newest first.
            BlockPos[] died = new BlockPos[4];
            for (int i = 0; i < 4; i++) {
                died[i] = ctx.getAbsolutePos(new BlockPos(1 + i, 2, 3));
                p.teleport(ctx.getWorld(), died[i].getX() + 0.5, died[i].getY(), died[i].getZ() + 0.5, 0, 0);
                // The same thing the game does when a player dies.
                net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(p, ctx.getWorld().getDamageSources().generic());
            }
            var points = Deaths.list(p);
            check(points.size() == 3 && points.get(0).pos().equals(died[3]) && points.get(1).pos().equals(died[2]) && points.get(2).pos().equals(died[1]),
                    "the three newest death points should be kept, newest first: " + points);
            check(Deaths.list(other).isEmpty(), "death points belong to the player who died");
            check(Deaths.survivesSaving(p), "death points should survive a restart");

            // The window: a skull for each, which cannot be taken.
            var menu = new zavi.psychotokens.DeathHandler(1, p.getInventory(), points);
            check(menu.getSlot(0).getStack().isOf(Items.SKELETON_SKULL) && menu.getSlot(2).getStack().isOf(Items.SKELETON_SKULL) && menu.getSlot(3).getStack().isEmpty(),
                    "the menu should show the three death points");
            for (SlotActionType type : SlotActionType.values()) {
                menu.onSlotClick(5, 0, type, p); // an empty menu slot
            }
            check(menu.getCursorStack().isEmpty() && menu.getSlot(0).getStack().isOf(Items.SKELETON_SKULL) && Warp.count(p, DEATH) == 4, "the menu cannot be taken apart");

            // Right-clicking a Psycho Death uses nothing by itself: it is for choosing.
            check(!PsychoTokens.useWarp(p, DEATH) && Warp.count(p, DEATH) == 4, "Psycho Death must not be used up by the right-click alone");

            // Picking an older one warps there, uses one up and protects for five seconds.
            check(!Warp.isSafe(p), "not protected before warping");
            menu.onSlotClick(2, 0, SlotActionType.PICKUP, p);
            check(Warp.count(p, DEATH) == 3 && !p.getBlockPos().equals(died[1]) && p.getBlockPos().getManhattanDistance(died[1]) <= 4,
                    "should be beside the oldest kept death point (not on it), at " + p.getBlockPos() + " for " + died[1]);
            check(Warp.isSafe(p), "safe after arriving");
            // (A simulated player cannot be hurt at all, so the rule itself is
            // asked: "may this player be damaged?")
            var mayHurt = net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.invoker();
            check(!mayHurt.allowDamage(p, ctx.getWorld().getDamageSources().generic(), 6f)
                    && !mayHurt.allowDamage(p, ctx.getWorld().getDamageSources().lava(), 6f), "nothing should hurt in the safe time");
            check(mayHurt.allowDamage(other, ctx.getWorld().getDamageSources().generic(), 6f), "someone who did not warp is not protected");

            // A Psycho Home is no use for this.
            p.getInventory().clear();
            p.getInventory().offerOrDrop(Warp.create(HOME, 1));
            check(!Warp.toDeath(p, points.get(0)) && Warp.count(p, HOME) == 1, "a Psycho Home must not be spent on a death warp");

            int warpedAt = ctx.getWorld().getServer().getTicks();
            ctx.waitAndRun(80, () -> {
                check(Warp.isSafe(p), "still safe four seconds in");
                check(ctx.getWorld().getServer().getTicks() - warpedAt >= 80, "time passed");
                ctx.waitAndRun(Warp.SAFE_TICKS - 80 + 5, () -> {
                    check(!Warp.isSafe(p), "the safe time should be over after five seconds");
                    check(mayHurt.allowDamage(p, ctx.getWorld().getDamageSources().generic(), 2f), "and damage works again");
                    p.getInventory().clear();
                    Deaths.clear(p);
                    ctx.complete();
                });
            });
        } finally {
            PsychoTokens.setConfig(before);
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void psychoDeathLandsBesideTheGraveNotOnIt(TestContext ctx) {
        var world = ctx.getWorld();
        ServerPlayerEntity p = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000d7"), "Griever"));
        p.getInventory().clear();
        p.setLastDeathPos(java.util.Optional.empty());
        Deaths.clear(p);

        // A floor, and on it a block standing for the grave, with lava on one side and a wall on another.
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                world.setBlockState(ctx.getAbsolutePos(new BlockPos(x, 1, z)), net.minecraft.block.Blocks.STONE.getDefaultState());
            }
        }
        BlockPos grave = ctx.getAbsolutePos(new BlockPos(4, 2, 4));
        world.setBlockState(grave, net.minecraft.block.Blocks.CHEST.getDefaultState());
        world.setBlockState(grave.east(), net.minecraft.block.Blocks.LAVA.getDefaultState());
        world.setBlockState(grave.west(), net.minecraft.block.Blocks.STONE.getDefaultState());
        world.setBlockState(grave.west().up(), net.minecraft.block.Blocks.STONE.getDefaultState());

        var land = zavi.psychotokens.Graves.beside(world, grave, 0f);
        BlockPos feet = BlockPos.ofFloored(land.pos());
        check(!feet.equals(grave), "the landing must not be on the grave itself");
        check(Math.abs(feet.getX() - grave.getX()) <= 2 && Math.abs(feet.getZ() - grave.getZ()) <= 2 && feet.getY() == grave.getY(), "it should be within two blocks, on the floor: " + feet);
        check(world.getBlockState(feet).isAir() && world.getBlockState(feet.up()).isAir() && world.getBlockState(feet.down()).isOf(net.minecraft.block.Blocks.STONE),
                "it should be clear standing room on solid ground, not the lava or the wall: " + feet);
        // Looking at the grave: the way the player faces points from the landing towards it.
        double fx = -Math.sin(Math.toRadians(land.yaw())), fz = Math.cos(Math.toRadians(land.yaw()));
        double tx = grave.getX() + 0.5 - land.pos().x, tz = grave.getZ() + 0.5 - land.pos().z, len = Math.sqrt(tx * tx + tz * tz);
        check((fx * tx + fz * tz) / len > 0.95 && land.pitch() > 0, "the player should face the grave and look down at it: yaw " + land.yaw() + " pitch " + land.pitch());

        // The warp itself uses that landing.
        p.teleport(world, grave.getX() + 0.5, grave.getY() + 4, grave.getZ() + 0.5, 0, 0);
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(p, world.getDamageSources().generic());
        var point = new Deaths.Point(world.getRegistryKey(), grave, 0);
        p.getInventory().offerOrDrop(Warp.create(DEATH, 1));
        check(Warp.toDeath(p, point) && Warp.count(p, DEATH) == 0, "the warp should go and be used up");
        check(p.getBlockPos().equals(feet), "the player should land beside the grave, at " + p.getBlockPos() + " not " + feet);

        // With nowhere to stand around it (a grave hanging in the air), the spot itself, as before.
        BlockPos floating = ctx.getAbsolutePos(new BlockPos(1, 7, 1)); // five blocks above the floor, clear of the wall
        var onIt = zavi.psychotokens.Graves.beside(world, floating, 33f);
        check(BlockPos.ofFloored(onIt.pos()).equals(floating) && onIt.yaw() == 33f, "with no ground near, the place itself is used");

        // Asking Universal Graves (here a stand-in with the same names) for the grave near a death.
        String manager = FakeGraveManager.class.getName();
        java.util.UUID me = p.getUuid(), other = java.util.UUID.randomUUID();
        var here = world.getRegistryKey();
        FakeGraveManager.INSTANCE = null;
        check(zavi.psychotokens.Graves.graveNear(manager, me, here, grave) == null, "no grave manager yet: no grave");
        check(zavi.psychotokens.Graves.graveNear("no.such.Mod", me, here, grave) == null, "without Universal Graves: no grave");
        FakeGraveManager.INSTANCE = new FakeGraveManager();
        check(zavi.psychotokens.Graves.graveNear(manager, me, here, grave) == null, "a player with no graves has none");
        FakeGraveManager.INSTANCE.add(me, here.getValue(), grave.add(300, 0, 0), false);            // another death's, far away
        FakeGraveManager.INSTANCE.add(me, here.getValue(), grave.add(1, 0, 0), true);               // already collected
        FakeGraveManager.INSTANCE.add(me, net.minecraft.util.Identifier.of("minecraft", "the_nether"), grave, false); // another dimension
        FakeGraveManager.INSTANCE.add(other, here.getValue(), grave.add(2, 0, 0), false);           // somebody else's
        check(zavi.psychotokens.Graves.graveNear(manager, me, here, grave) == null, "far, collected, elsewhere or another player's graves do not count");
        FakeGraveManager.INSTANCE.add(me, here.getValue(), grave.add(9, -3, 2), false);
        FakeGraveManager.INSTANCE.add(me, here.getValue(), grave.add(4, 1, 0), false);
        check(grave.add(4, 1, 0).equals(zavi.psychotokens.Graves.graveNear(manager, me, here, grave)), "the nearest of the player's own graves is the one");
        FakeGraveManager.INSTANCE = null;

        p.getInventory().clear();
        Deaths.clear(p);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void psychoHomeWarpsToTheSavedSpawn(TestContext ctx) {
        ServerPlayerEntity p = FakePlayer.get(ctx.getWorld(), new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000b1"), "Homer"));
        p.getInventory().clear();
        p.getInventory().offerOrDrop(Warp.create(HOME, 2));
        BlockPos start = ctx.getAbsolutePos(new BlockPos(1, 2, 1));
        p.teleport(ctx.getWorld(), start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);

        // No home saved: right-clicking says so and nothing is used up.
        p.setSpawnPoint(ctx.getWorld().getRegistryKey(), null, 0, false, false);
        check(!PsychoTokens.useWarp(p, HOME) && Warp.count(p, HOME) == 2 && p.getBlockPos().equals(start), "no home: nothing happens and the warp is kept");
        p.getItemCooldownManager().remove(Items.ECHO_SHARD);

        // A home whose bed is gone is no home either.
        BlockPos bed = ctx.getAbsolutePos(new BlockPos(4, 2, 4));
        p.setSpawnPoint(ctx.getWorld().getRegistryKey(), bed, 0, false, false);
        check(Warp.home(p) == null && !Warp.toHome(p) && Warp.count(p, HOME) == 2, "a missing bed: nothing happens and the warp is kept");

        // A real bed makes a home.
        ctx.getWorld().setBlockState(bed.down(), net.minecraft.block.Blocks.STONE.getDefaultState());
        ctx.getWorld().setBlockState(bed.down().north(), net.minecraft.block.Blocks.STONE.getDefaultState());
        ctx.getWorld().setBlockState(bed.down().south(), net.minecraft.block.Blocks.STONE.getDefaultState());
        ctx.getWorld().setBlockState(bed.down().east(), net.minecraft.block.Blocks.STONE.getDefaultState());
        ctx.getWorld().setBlockState(bed.down().west(), net.minecraft.block.Blocks.STONE.getDefaultState());
        ctx.getWorld().setBlockState(bed, net.minecraft.block.Blocks.RED_BED.getDefaultState());
        check(Warp.home(p) != null, "a bed should make a home");
        // Right-clicking goes straight home, with no window, and uses one up.
        check(PsychoTokens.useWarp(p, HOME) && Warp.count(p, HOME) == 1, "warping home uses one up: " + Warp.count(p, HOME) + " left");
        check(p.currentScreenHandler == p.playerScreenHandler, "no window should open for Psycho Home");
        // Holding the button down does not burn a second one.
        p.teleport(ctx.getWorld(), start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);
        check(!PsychoTokens.useWarp(p, HOME) && Warp.count(p, HOME) == 1 && p.getBlockPos().equals(start), "a second use straight after must wait");
        p.getItemCooldownManager().remove(Items.ECHO_SHARD);
        check(PsychoTokens.useWarp(p, HOME) && Warp.count(p, HOME) == 0, "and works again after the wait");
        p.getItemCooldownManager().remove(Items.ECHO_SHARD);
        p.getInventory().offerOrDrop(Warp.create(HOME, 1));
        check(p.getBlockPos().getManhattanDistance(bed) <= 3 && !p.getBlockPos().equals(start), "should be beside the bed, at " + p.getBlockPos() + " (bed " + bed + ")");
        check(!Warp.isSafe(p), "Psycho Home does not protect");

        // A Psycho Death is no use for this.
        p.getInventory().clear();
        p.getInventory().offerOrDrop(Warp.create(DEATH, 1));
        check(!Warp.toHome(p) && Warp.count(p, DEATH) == 1, "a Psycho Death must not be spent on a home warp");
        p.getInventory().clear();
        p.setSpawnPoint(ctx.getWorld().getRegistryKey(), null, 0, false, false);
        ctx.complete();
    }

    private static void bedAt(TestContext ctx, BlockPos bed) {
        for (BlockPos p : new BlockPos[] {bed.down(), bed.down().north(), bed.down().south(), bed.down().east(), bed.down().west()}) {
            ctx.getWorld().setBlockState(p, net.minecraft.block.Blocks.STONE.getDefaultState());
        }
        ctx.getWorld().setBlockState(bed, net.minecraft.block.Blocks.RED_BED.getDefaultState());
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 200)
    public void psychoPortalJoinsHereAndHome(TestContext ctx) {
        var world = ctx.getWorld();
        ServerPlayerEntity p = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000c1"), "Opener"));
        ServerPlayerEntity friend = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000c2"), "Friend"));
        p.getInventory().clear();
        zavi.psychotokens.Portals.closeAll(world.getServer());
        p.getInventory().offerOrDrop(Warp.create(Warp.Kind.PORTAL, 2));
        // The portal is opened inside the test's own area, which is kept loaded as a spot with a real
        // player on it would be; home is well away from it.
        BlockPos start = ctx.getAbsolutePos(new BlockPos(3, 2, 3));
        BlockPos bed = start.add(40, 0, 0);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                world.setBlockState(start.add(dx, -1, dz), net.minecraft.block.Blocks.STONE.getDefaultState());
            }
        }
        p.teleport(world, start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);

        // No home: no portal, and the item is kept.
        p.setSpawnPoint(world.getRegistryKey(), null, 0, false, false);
        check(!zavi.psychotokens.Portals.open(p) && Warp.count(p, Warp.Kind.PORTAL) == 2, "no home: no portal, and it is kept");
        bedAt(ctx, bed);
        p.setSpawnPoint(world.getRegistryKey(), bed, 0, false, false);

        // Standing at home: no portal either.
        p.teleport(world, bed.getX() + 2.5, bed.getY(), bed.getZ() + 0.5, 0, 0);
        check(!zavi.psychotokens.Portals.open(p) && Warp.count(p, Warp.Kind.PORTAL) == 2, "at home: no portal, and it is kept");
        p.teleport(world, start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);

        p.getItemCooldownManager().remove(Items.ECHO_SHARD);
        check(PsychoTokens.useWarp(p, Warp.Kind.PORTAL) && Warp.count(p, Warp.Kind.PORTAL) == 1, "right-clicking opens the portal at once and uses one up");
        check(p.currentScreenHandler == p.playerScreenHandler, "no window should open for Psycho Portal");
        p.getItemCooldownManager().remove(Items.ECHO_SHARD);
        check(zavi.psychotokens.Portals.ticksLeft(p) > 5 * 60 * 20 - 5, "it should be open for five minutes, has " + zavi.psychotokens.Portals.ticksLeft(p) + " ticks");
        check(!zavi.psychotokens.Portals.open(p) && Warp.count(p, Warp.Kind.PORTAL) == 1, "one portal each at a time");
        check(!zavi.psychotokens.Portals.step(p) && p.getBlockPos().equals(start), "the opener is not swept through just for standing where it opened");

        // A friend walks in at the far end and comes out at home; then back again.
        friend.teleport(world, start.getX() + 0.5 + 6, start.getY(), start.getZ() + 0.5, 0, 0);
        check(!zavi.psychotokens.Portals.step(friend), "standing well clear does nothing");
        friend.teleport(world, start.getX() + 0.5 + 0.6, start.getY(), start.getZ() + 0.5, 0, 0);
        check(zavi.psychotokens.Portals.step(friend) && friend.getBlockPos().getManhattanDistance(bed) <= 3, "walking in should come out at home, at " + friend.getBlockPos());
        BlockPos homeSide = friend.getBlockPos();
        check(!zavi.psychotokens.Portals.step(friend) && friend.getBlockPos().equals(homeSide), "no bouncing straight back");
        friend.teleport(world, friend.getX() + 5, friend.getY(), friend.getZ(), 0, 0); // step away...
        zavi.psychotokens.Portals.step(friend);
        friend.teleport(world, homeSide.getX() + 0.5, homeSide.getY(), homeSide.getZ() + 0.5, 0, 0); // ...and walk back in
        check(zavi.psychotokens.Portals.step(friend) && friend.getBlockPos().equals(start), "and back through to where it was opened, at " + friend.getBlockPos());
        // The opener can use it too, once they have stepped off the spot.
        p.teleport(world, start.getX() + 5.5, start.getY(), start.getZ() + 0.5, 0, 0);
        zavi.psychotokens.Portals.step(p);
        p.teleport(world, start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);
        check(zavi.psychotokens.Portals.step(p) && p.getBlockPos().getManhattanDistance(bed) <= 3, "the opener goes through as well");

        ctx.waitAndRun(10, () -> {
            // The giant head stands at the end where it was opened (that part of the world is loaded), mouth still shut.
            var head = zavi.psychotokens.Portals.head(p, 0);
            check(head != null && !head.isRemoved() && head.getType() == EntityType.ITEM_DISPLAY, "the giant head should stand where the portal was opened");
            check(zavi.psychotokens.Portals.showing(p, 0) == Warp.Kind.PORTAL.model, "the mouth starts shut");
        });
        ctx.waitAndRun(zavi.psychotokens.Portals.MOUTH_TICKS + 5, () -> {
            var head = zavi.psychotokens.Portals.head(p, 0);
            check(head != null && !head.isRemoved() && zavi.psychotokens.Portals.showing(p, 0) == zavi.psychotokens.Portals.OPEN_MOUTH_MODEL,
                    "the mouth should open on the abyss a moment after the portal appears");
            var stack = ((net.minecraft.entity.decoration.DisplayEntity.ItemDisplayEntity) head).getStackReference(0).get();
            var model = stack.get(net.minecraft.component.DataComponentTypes.CUSTOM_MODEL_DATA);
            check(model != null && model.value() == zavi.psychotokens.Portals.OPEN_MOUTH_MODEL, "the head itself should carry the open-mouth picture");
            // Closing takes the heads away and the way with them.
            zavi.psychotokens.Portals.closeAll(world.getServer());
            check(head.isRemoved() && zavi.psychotokens.Portals.ticksLeft(p) == -1, "closing removes the head");
            friend.teleport(world, start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);
            check(!zavi.psychotokens.Portals.step(friend), "a closed portal leads nowhere");
            p.getInventory().clear();
            p.setSpawnPoint(world.getRegistryKey(), null, 0, false, false);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void psychoSummonAsksAndOnlyMovesThoseWhoSayYes(TestContext ctx) {
        var world = ctx.getWorld();
        ServerPlayerEntity p = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000e1"), "Caller"));
        ServerPlayerEntity yes = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000e2"), "Yes"));
        ServerPlayerEntity no = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000e3"), "No"));
        ServerPlayerEntity silent = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000e4"), "Silent"));
        BlockPos here = ctx.getAbsolutePos(new BlockPos(2, 2, 2)), away = ctx.getAbsolutePos(new BlockPos(6, 2, 6));
        p.getInventory().clear();
        p.teleport(world, here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 0, 0);
        for (ServerPlayerEntity other : java.util.List.of(yes, no, silent)) {
            other.teleport(world, away.getX() + 0.5, away.getY(), away.getZ() + 0.5, 0, 0);
            zavi.psychotokens.Summons.forget(other);
        }
        p.getInventory().offerOrDrop(Warp.create(Warp.Kind.SUMMON, 2));

        check(zavi.psychotokens.Summons.cast(p, java.util.List.of()) == 0 && Warp.count(p, Warp.Kind.SUMMON) == 2, "nobody to summon: nothing is used up");
        // Right-clicking casts at once, with no window (here nobody else is online, so it only says so).
        p.getItemCooldownManager().remove(Items.ECHO_SHARD);
        check(!PsychoTokens.useWarp(p, Warp.Kind.SUMMON) && Warp.count(p, Warp.Kind.SUMMON) == 2 && p.currentScreenHandler == p.playerScreenHandler,
                "right-clicking with nobody online uses nothing and opens no window");
        p.getItemCooldownManager().remove(Items.ECHO_SHARD);
        check(!zavi.psychotokens.Summons.answer(yes, true) && yes.getBlockPos().equals(away), "there is nothing to answer before a summon");

        check(zavi.psychotokens.Summons.cast(p, java.util.List.of(yes, no, silent)) == 3 && Warp.count(p, Warp.Kind.SUMMON) == 1, "summoning uses one up");
        check(yes.getBlockPos().equals(away) && no.getBlockPos().equals(away), "nobody is moved before answering");
        check(zavi.psychotokens.Summons.isWaiting(yes) && zavi.psychotokens.Summons.isWaiting(no), "each has a summon to answer");

        p.teleport(world, here.getX() + 3.5, here.getY(), here.getZ() + 0.5, 0, 0); // the summoner wanders off
        check(zavi.psychotokens.Summons.answer(yes, true) && yes.getBlockPos().equals(here), "yes: taken to where the summon was made, at " + yes.getBlockPos());
        check(Warp.isSafe(yes), "and safe on arrival");
        check(!zavi.psychotokens.Summons.answer(yes, true), "one answer each");
        check(zavi.psychotokens.Summons.answer(no, false) && no.getBlockPos().equals(away) && !zavi.psychotokens.Summons.isWaiting(no), "no: stays put");
        check(!zavi.psychotokens.Summons.answer(no, true) && no.getBlockPos().equals(away), "no cannot be turned into yes afterwards");
        check(silent.getBlockPos().equals(away) && zavi.psychotokens.Summons.isWaiting(silent), "someone who does not answer is left alone");
        zavi.psychotokens.Summons.forget(silent);
        p.getInventory().clear();
        ctx.complete();
    }

    private static ItemStack noteWith(String... pages) {
        ItemStack note = zavi.psychotokens.DeathNote.create(1);
        var list = new ArrayList<net.minecraft.text.RawFilteredPair<String>>();
        for (String page : pages) {
            list.add(net.minecraft.text.RawFilteredPair.of(page));
        }
        note.set(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT, new net.minecraft.component.type.WritableBookContentComponent(list));
        return note;
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 260)
    public void theDeathNoteEatsWhoeverWritesInIt(TestContext ctx) {
        named(() -> {
        var world = ctx.getWorld();
        ServerPlayerEntity p = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000f1"), "Kira"));
        ServerPlayerEntity bystander = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000f2"), "L"));
        zavi.psychotokens.DeathNote.stopAll(world.getServer());
        BlockPos here = ctx.getAbsolutePos(new BlockPos(4, 2, 4));
        p.getInventory().clear();
        p.clearStatusEffects();
        p.teleport(world, here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 0, 0);

        // The note: a book to write in, that no recipe takes and the shop sells one at a time.
        ItemStack blank = zavi.psychotokens.DeathNote.create(1);
        check(zavi.psychotokens.DeathNote.isNote(blank) && blank.isOf(Items.WRITABLE_BOOK) && blank.getName().getString().equals("Psycho Death Note"), "a made note is a note, and a book to write in");
        check(!zavi.psychotokens.DeathNote.isNote(new ItemStack(Items.WRITABLE_BOOK)) && !Tokens.isToken(blank) && !Warp.isWarp(blank), "a plain book and quill is not a note");
        check(zavi.psychotokens.DeathNote.written(blank) == null, "a new note is blank");
        check(zavi.psychotokens.NoCrafting.blocks(blank), "a note must not be an ingredient");
        Config c = new Config();
        c.shop = new ArrayList<>();
        c.shop.add(new Config.Offer(zavi.psychotokens.DeathNote.SHOP_ID, 5, 3));
        Tokens.give(p, 3);
        ShopHandler shop = new ShopHandler(1, p.getInventory(), c);
        shop.onSlotClick(0, 0, SlotActionType.PICKUP, p);
        check(Tokens.count(p) == 0 && count(p, Items.WRITABLE_BOOK) == 1, "the shop sells one note for 3 tokens");

        // Holding a blank one does nothing.
        check(!zavi.psychotokens.DeathNote.check(p) && !zavi.psychotokens.DeathNote.isHappeningTo(p) && count(p, Items.WRITABLE_BOOK) == 1, "a blank note does nothing");

        // What counts as writing: the first line of writing, tidied.
        check("Light Yagami".equals(zavi.psychotokens.DeathNote.written(noteWith("", "  \n  Light Yagami \nand more"))), "the first written line is the name");
        check(zavi.psychotokens.DeathNote.written(noteWith("", "   \n ")) == null, "blank pages are not writing");
        check(zavi.psychotokens.DeathNote.written(noteWith("x".repeat(80))).length() == 32, "a long scrawl is cut short");
        ItemStack signed = noteWith().withItem(Items.WRITTEN_BOOK);
        signed.remove(net.minecraft.component.DataComponentTypes.WRITABLE_BOOK_CONTENT);
        signed.set(net.minecraft.component.DataComponentTypes.WRITTEN_BOOK_CONTENT, new net.minecraft.component.type.WrittenBookContentComponent(
                net.minecraft.text.RawFilteredPair.of("L"), "Kira", 0, java.util.List.of(), true));
        check(zavi.psychotokens.DeathNote.isNote(signed) && "L".equals(zavi.psychotokens.DeathNote.written(signed)), "a note that was signed instead still counts, by its title");

        // Who it falls on: the writer, unless the roll comes up (one in ten) and the name is an online player's.
        var online = java.util.List.of(p, bystander);
        check(zavi.psychotokens.DeathNote.victim(p, "L", online, 0.5, 0.1) == p, "nine times in ten it falls on the writer");
        check(zavi.psychotokens.DeathNote.victim(p, " l ", online, 0.05, 0.1) == bystander, "one time in ten it falls on the player named, however the name is typed");
        check(zavi.psychotokens.DeathNote.victim(p, "Nobody", online, 0.05, 0.1) == p, "a name that is no online player's falls on the writer even then");
        check(zavi.psychotokens.DeathNote.victim(p, "Kira", online, 0.05, 0.1) == p, "writing your own name gets you, as ever");
        check(zavi.psychotokens.DeathNote.victim(p, "L", online, 0.0, 0.0) == p, "with the chance set to nothing it never works");
        check(zavi.psychotokens.DeathNote.victim(p, "L", java.util.List.of(p), 0.05, 0.1) == p, "a named player who is not online is safe");
        // When it works, it is the named player it happens to, and they know who wrote it.
        zavi.psychotokens.DeathNote.start(bystander, p, "L");
        check(zavi.psychotokens.DeathNote.isHappeningTo(bystander) && !zavi.psychotokens.DeathNote.isHappeningTo(p) && zavi.psychotokens.DeathNote.writerFor(bystander) == p,
                "when it works it happens to the player named");
        check(zavi.psychotokens.DeathNote.victim(p, "L", online, 0.05, 0.1) == p, "someone it is already happening to cannot be named again meanwhile");
        zavi.psychotokens.DeathNote.stopAll(world.getServer());
        Config noLuck = new Config(); // the rest of this test is the usual way: no chance of it working
        noLuck.deathNoteKillChance = 0;
        Config beforeNote = PsychoTokens.config();
        PsychoTokens.setConfig(noLuck);

        // Writing a name springs it on the writer, and the note is gone.
        p.getInventory().clear();
        p.getInventory().offerOrDrop(noteWith("L"));
        check(zavi.psychotokens.DeathNote.check(p) && zavi.psychotokens.DeathNote.isHappeningTo(p), "writing a name should spring the note");
        check(count(p, Items.WRITABLE_BOOK) == 0, "the note is used up");
        check(!zavi.psychotokens.DeathNote.isHappeningTo(bystander), "it happens to the writer, not to anyone else");
        var noteEntities = new java.util.HashSet<net.minecraft.entity.Entity>(); // (other tests' Psychos may be near: count only this one's)

        ctx.waitAndRun(10, () -> named(() -> {
            // Pinned: carried off the spot, they are put back.
            p.teleport(world, here.getX() + 3.5, here.getY(), here.getZ() + 0.5, 0, 0);
        }));
        ctx.waitAndRun(14, () -> named(() -> {
            check(p.getBlockPos().equals(here), "the writer should be held where they stood, at " + p.getBlockPos());
            check(p.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.SLOWNESS), "and slowed to a stop");
        }));
        ctx.waitAndRun(zavi.psychotokens.DeathNote.SWARM_TICKS, () -> named(() -> {
            check(zavi.psychotokens.DeathNote.babiesAround(p) == zavi.psychotokens.DeathNote.BABIES, "all the little ones should be there: " + zavi.psychotokens.DeathNote.babiesAround(p));
            check(zavi.psychotokens.DeathNote.giantOver(p) == null, "the big one has not come yet");
            noteEntities.addAll(zavi.psychotokens.DeathNote.entitiesOf(p));
            var near = world.getEntitiesByClass(net.minecraft.entity.decoration.DisplayEntity.ItemDisplayEntity.class, new Box(here).expand(2.2), e -> true);
            check(near.size() >= zavi.psychotokens.DeathNote.BABIES, "they should have closed in around the writer: " + near.size() + " within reach");
        }));
        ctx.waitAndRun(zavi.psychotokens.DeathNote.MOUTH_OPENS + 5, () -> named(() -> {
            var giant = zavi.psychotokens.DeathNote.giantOver(p);
            check(giant != null && !giant.isRemoved(), "the big one should have come");
            check(giant.getY() > here.getY() + 2 && giant.squaredDistanceTo(p) > 4, "it is still on its way, in front and above");
            var stack = ((net.minecraft.entity.decoration.DisplayEntity.ItemDisplayEntity) giant).getStackReference(0).get();
            var model = stack.get(net.minecraft.component.DataComponentTypes.CUSTOM_MODEL_DATA);
            check(model != null && model.value() == zavi.psychotokens.Portals.OPEN_MOUTH_MODEL, "with its mouth open");
            check(!zavi.psychotokens.DeathNote.ate(p), "not eaten yet");
            noteEntities.addAll(zavi.psychotokens.DeathNote.entitiesOf(p));
        }));
        ctx.waitAndRun(zavi.psychotokens.DeathNote.EATEN + 5, () -> named(() -> {
            // (A simulated player cannot die, so the moment itself is what is checked.)
            check(zavi.psychotokens.DeathNote.ate(p), "the writer should have been eaten");
            check(zavi.psychotokens.DeathNote.babiesAround(p) == 0, "the little ones scatter");
            var giant = zavi.psychotokens.DeathNote.giantOver(p);
            check(giant != null && Math.abs(giant.getX() - (here.getX() + 0.5)) < 0.5 && Math.abs(giant.getZ() - (here.getZ() + 0.5)) < 0.5, "the big one is on top of the writer");
        }));
        ctx.waitAndRun(zavi.psychotokens.DeathNote.OVER + 8, () -> named(() -> {
            check(!zavi.psychotokens.DeathNote.isHappeningTo(p), "it should be over");
            long left = noteEntities.stream().filter(e -> !e.isRemoved()).count();
            check(noteEntities.size() == zavi.psychotokens.DeathNote.BABIES + 1 && left == 0, "nothing should be left behind: " + left + " of " + noteEntities.size());
            check(!p.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.SLOWNESS), "and the writer is let go");
            PsychoTokens.setConfig(beforeNote);
            p.getInventory().clear();
            ctx.complete();
        }));
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 700)
    public void thePsychosVisitAndGoHomeAgain(TestContext ctx) {
        named(() -> {
        var world = ctx.getWorld();
        var Visits = new Object() { // (only to keep the lines below short)
            int out(ServerPlayerEntity who) { return zavi.psychotokens.Invasions.minisOut(who); }
        };
        ServerPlayerEntity p = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000a7"), "Host"));
        zavi.psychotokens.Invasions.stopAll(world.getServer());
        // On the world's own flat ground (the bottom of the test's area), so the little ones have ground wherever they wander.
        BlockPos here = ctx.getAbsolutePos(new BlockPos(4, 0, 4));
        check(world.getBlockState(here).isAir() && !world.getBlockState(here.down()).isAir(), "the test should stand on the world's ground");
        p.getInventory().clear();
        p.clearStatusEffects();
        p.setHealth(p.getMaxHealth());
        p.teleport(world, here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 0, 0);
        // How often: never when the gap is 0, otherwise between half and one and a half times it.
        var random = world.getRandom();
        check(zavi.psychotokens.Invasions.nextDelay(0, random) == -1, "a gap of 0 means never");
        for (int i = 0; i < 50; i++) {
            int ticks = zavi.psychotokens.Invasions.nextDelay(30, random);
            check(ticks >= 30 * 1200 / 2 && ticks <= 30 * 1200 * 3 / 2, "a 30 minute gap should come out at 15 to 45 minutes, got " + ticks / 1200.0);
        }

        final int stay = 120; // six seconds out and about (a real visit picks 3 to 10 at random)
        check(zavi.psychotokens.Invasions.SHORTEST == 60 && zavi.psychotokens.Invasions.LONGEST == 200, "visits last 3 to 10 seconds");
        // (Six little ones and three tokens are asked for outright: other tests change the shared settings while this runs.)
        check(zavi.psychotokens.Invasions.start(p, stay, 6, 3) && zavi.psychotokens.Invasions.isVisiting(p), "a visit should start");
        check(!zavi.psychotokens.Invasions.start(p), "one visit at a time");
        int allOut = zavi.psychotokens.Invasions.FIRST_OUT + 6 * zavi.psychotokens.Invasions.EVERY;
        int goHome = zavi.psychotokens.Invasions.FIRST_OUT + stay;
        java.util.List<net.minecraft.util.math.Vec3d> earlier = new ArrayList<>();
        var mine = new java.util.HashSet<net.minecraft.entity.Entity>(); // (other tests' Psychos may be near: count only this visit's)
        net.minecraft.util.math.Vec3d[] door = new net.minecraft.util.math.Vec3d[1];

        ctx.waitAndRun(zavi.psychotokens.Invasions.MOUTH_OPENS + 2, () -> named(() -> {
            var head = zavi.psychotokens.Invasions.headFor(p);
            check(head != null && !head.isRemoved(), "the big head should have appeared");
            double away = Math.sqrt(head.squaredDistanceTo(p));
            check(away > 3 && away < 10, "a few blocks from the player, not on top of them: " + away);
            var model = ((net.minecraft.entity.decoration.DisplayEntity.ItemDisplayEntity) head).getStackReference(0).get().get(net.minecraft.component.DataComponentTypes.CUSTOM_MODEL_DATA);
            check(model != null && model.value() == zavi.psychotokens.Portals.OPEN_MOUTH_MODEL, "with its mouth open");
            check(Visits.out(p) == 0, "nobody is out yet");
            door[0] = head.getPos();
            for (ItemEntity old : world.getEntitiesByClass(ItemEntity.class, new Box(BlockPos.ofFloored(door[0])).expand(3), e -> Tokens.isToken(e.getStack()))) {
                old.discard(); // (so the tokens counted at the end are this visit's)
            }
        }));
        ctx.waitAndRun(allOut + 8, () -> named(() -> {
            check(Visits.out(p) == 6, "all the little ones should be out: " + Visits.out(p));
            earlier.addAll(zavi.psychotokens.Invasions.miniPositions(p));
            mine.addAll(zavi.psychotokens.Invasions.entitiesOf(p));
        }));
        ctx.waitAndRun(allOut + 70, () -> named(() -> {
            var now = zavi.psychotokens.Invasions.miniPositions(p);
            check(now.size() == 6, "still all there");
            int moved = 0, near = 0;
            for (int i = 0; i < 6; i++) {
                moved += now.get(i).distanceTo(earlier.get(i)) > 0.5 ? 1 : 0;
                near += now.get(i).distanceTo(p.getPos()) < 8 ? 1 : 0;
                check(now.get(i).y >= here.getY() - 0.01 && now.get(i).y <= here.getY() + 3, "they keep to the ground (or what other tests built on it): " + now.get(i));
            }
            check(moved >= 4, "they should be wandering about, " + moved + " of 6 moved");
            check(near == 6, "around the player: " + near + " of 6 within reach");
            // Harmless: the player is where they were, unhurt, with nothing done to them.
            check(p.getBlockPos().equals(here) && p.getHealth() == p.getMaxHealth() && p.getStatusEffects().isEmpty(), "the player must be left alone");
        }));
        ctx.waitAndRun(goHome + 110, () -> named(() -> {
            check(!zavi.psychotokens.Invasions.isVisiting(p), "they should have gone home and the head closed");
            long left = mine.stream().filter(e -> !e.isRemoved()).count();
            check(mine.size() == 7 && left == 0, "nothing should be left behind: " + left + " of " + mine.size());
            // Where the head stood: the tokens they left, as many as the settings say.
            int tokens = 0;
            for (ItemEntity e : world.getEntitiesByClass(ItemEntity.class, new Box(BlockPos.ofFloored(door[0])).expand(3), e -> Tokens.isToken(e.getStack()))) {
                tokens += e.getStack().getCount();
                e.discard();
            }
            check(tokens == 3, "they should leave their 3 tokens here, left " + tokens);
            // A player who walks off mid-visit: they hurry home, it ends early, and nothing is left for nobody.
            check(zavi.psychotokens.Invasions.start(p, 200, 6, 3), "another visit can start afterwards");
        }));
        ctx.waitAndRun(goHome + 110 + allOut + 10, () -> named(() -> {
            check(Visits.out(p) == 6, "out again: " + Visits.out(p) + ", visiting " + zavi.psychotokens.Invasions.isVisiting(p) + ", head " + zavi.psychotokens.Invasions.headFor(p));
            mine.clear();
            mine.addAll(zavi.psychotokens.Invasions.entitiesOf(p));
            door[0] = zavi.psychotokens.Invasions.headFor(p).getPos();
            p.teleport(world, here.getX() + 60.5, here.getY(), here.getZ() + 0.5, 0, 0);
        }));
        ctx.waitAndRun(goHome + 110 + allOut + 10 + 110, () -> named(() -> {
            check(!zavi.psychotokens.Invasions.isVisiting(p), "with the player gone they should go home early");
            long left = mine.stream().filter(e -> !e.isRemoved()).count();
            check(left == 0, "and leave nothing behind: " + left);
            var tokens = world.getEntitiesByClass(ItemEntity.class, new Box(BlockPos.ofFloored(door[0])).expand(3), e -> Tokens.isToken(e.getStack()));
            check(tokens.isEmpty(), "no tokens are left for a player who walked off");
            ctx.complete();
        }));
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void thePetGachaAndItsStorage(TestContext ctx) {
        named(() -> {
        var world = ctx.getWorld();
        ServerPlayerEntity p = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000b7"), "Collector"));
        p.getInventory().clear();
        zavi.psychotokens.pets.PetBag.clear(p);
        var all = zavi.psychotokens.pets.Pets.all();

        // The roster: a hundred pets, each its own picture, in the five kinds.
        check(all.size() == 100, "there should be a hundred pets, there are " + all.size());
        var models = new java.util.HashSet<Integer>();
        var names = new java.util.HashSet<String>();
        int[] kinds = new int[5];
        for (var pet : all) {
            models.add(pet.model());
            names.add(pet.name());
            kinds[pet.rarity().ordinal()]++;
            check(zavi.psychotokens.pets.Pets.of(pet.icon(0)) == pet, pet.id() + " should be known from its item");
            check(PsychoTokensTests.class.getResource("/assets/psychotokens/textures/item/pet/" + pet.id() + ".png") != null, pet.id() + " has no picture");
            check(java.util.Set.of("hop", "waddle", "float", "roll", "wiggle", "flutter").contains(pet.moves()), pet.id() + " moves in an unknown way: " + pet.moves());
            check(PsychoTokensTests.class.getResource("/assets/psychotokens/sounds/pet_" + pet.voice() + "_happy1.ogg") != null, pet.id() + " has no voice: " + pet.voice());
        }
        check(models.size() == 100 && names.size() == 100 && models.stream().allMatch(m -> m > 8000 && m <= 8100), "each pet needs its own name and picture number");
        check(kinds[0] == 50 && kinds[1] == 30 && kinds[2] == 15 && kinds[3] == 4 && kinds[4] == 1, "50 common, 30 rare, 15 epic, 4 legendary, 1 mythic: " + java.util.Arrays.toString(kinds));
        var flat = zavi.psychotokens.pets.Pets.byId("petanko");
        check(flat != null && flat.rarity() == zavi.psychotokens.pets.Pets.Rarity.MYTHIC && flat.moves().equals("flutter"), "the flat cat is the one mythic pet");
        check(zavi.psychotokens.pets.Pets.of(new ItemStack(Items.SLIME_BALL)) == null, "a plain slime ball is not a pet");

        // The capsule: its own item, sold by the shop, no use in recipes.
        ItemStack capsule = zavi.psychotokens.pets.PetGacha.capsule(1);
        check(zavi.psychotokens.pets.PetGacha.isCapsule(capsule) && !zavi.psychotokens.pets.PetGacha.isCapsule(new ItemStack(Items.SLIME_BALL))
                && zavi.psychotokens.pets.Pets.of(capsule) == null, "a capsule is a capsule, and not a pet or a slime ball");
        check(zavi.psychotokens.NoCrafting.blocks(capsule) && zavi.psychotokens.NoCrafting.blocks(flat.icon(0)), "capsules and pets must not be ingredients");
        Config shopFor = new Config();
        shopFor.shop = new ArrayList<>();
        shopFor.shop.add(new Config.Offer(zavi.psychotokens.pets.PetGacha.SHOP_ID, 1, 5));
        shopFor.shop.add(new Config.Offer(zavi.psychotokens.pets.PetGacha.SHOP_ID, 10, 50));
        Tokens.give(p, 60);
        ShopHandler shop = new ShopHandler(1, p.getInventory(), shopFor);
        shop.onSlotClick(0, 0, SlotActionType.PICKUP, p);
        shop.onSlotClick(1, 0, SlotActionType.PICKUP, p);
        check(Tokens.count(p) == 5 && zavi.psychotokens.pets.PetGacha.capsules(p) == 11, "the shop sells one capsule for 5 and ten for 50: "
                + Tokens.count(p) + " tokens, " + zavi.psychotokens.pets.PetGacha.capsules(p) + " capsules");

        // Paying: capsules first, then five tokens a pull; nothing is taken when it is not enough.
        p.getInventory().clear();
        check(!zavi.psychotokens.pets.PetGacha.pay(p, 1), "nothing to pay with");
        Tokens.give(p, 12);
        p.getInventory().offerOrDrop(zavi.psychotokens.pets.PetGacha.capsule(1));
        check(!zavi.psychotokens.pets.PetGacha.pay(p, 10) && Tokens.count(p) == 12 && zavi.psychotokens.pets.PetGacha.capsules(p) == 1, "ten pulls cannot be afforded: nothing is taken");
        check(zavi.psychotokens.pets.PetGacha.pay(p, 3) && Tokens.count(p) == 2 && zavi.psychotokens.pets.PetGacha.capsules(p) == 0, "three pulls: the capsule and ten tokens, left "
                + Tokens.count(p) + " tokens");

        // How rare: by the chances in the settings.
        Config odds = new Config();
        check(zavi.psychotokens.pets.PetGacha.rarityFor(0.0005, odds) == zavi.psychotokens.pets.Pets.Rarity.MYTHIC
                && zavi.psychotokens.pets.PetGacha.rarityFor(0.005, odds) == zavi.psychotokens.pets.Pets.Rarity.LEGENDARY
                && zavi.psychotokens.pets.PetGacha.rarityFor(0.05, odds) == zavi.psychotokens.pets.Pets.Rarity.EPIC
                && zavi.psychotokens.pets.PetGacha.rarityFor(0.2, odds) == zavi.psychotokens.pets.Pets.Rarity.RARE
                && zavi.psychotokens.pets.PetGacha.rarityFor(0.5, odds) == zavi.psychotokens.pets.Pets.Rarity.COMMON, "the chances should fall the way the settings say");

        // Ten pulls with no luck at all still include one Rare; a single pull does not.
        Config noLuck = new Config();
        noLuck.petChanceRare = noLuck.petChanceEpic = noLuck.petChanceLegendary = noLuck.petChanceMythic = 0;
        var bag = zavi.psychotokens.pets.PetBag.of(p);
        var ten = zavi.psychotokens.pets.PetGacha.roll(p, 10, world.getRandom(), noLuck);
        check(ten.size() == 10 && ten.stream().filter(x -> x.pet().rarity() == zavi.psychotokens.pets.Pets.Rarity.RARE).count() == 1
                && ten.stream().filter(x -> x.pet().rarity() == zavi.psychotokens.pets.Pets.Rarity.COMMON).count() == 9, "ten unlucky pulls should be nine Common and one Rare");
        check(zavi.psychotokens.pets.PetGacha.roll(p, 1, world.getRandom(), noLuck).get(0).pet().rarity() == zavi.psychotokens.pets.Pets.Rarity.COMMON, "one unlucky pull is Common");
        check(!bag.active.isEmpty() && bag.owned.containsKey(bag.active), "the first pet pulled comes straight out");
        // A long run without a Legendary ends in one.
        bag.sinceBest = zavi.psychotokens.pets.PetGacha.PITY - 1;
        check(zavi.psychotokens.pets.PetGacha.roll(p, 1, world.getRandom(), noLuck).get(0).pet().rarity() == zavi.psychotokens.pets.Pets.Rarity.LEGENDARY && bag.sinceBest == 0,
                "the pull after a long dry run should be Legendary");

        // Pulling a pet again grows the storage, each level needing more than the last, rarer pets counting for more.
        zavi.psychotokens.pets.PetBag.clear(p);
        var fresh = zavi.psychotokens.pets.PetBag.of(p);
        var common = zavi.psychotokens.pets.Pets.byId("acornip");
        check(zavi.psychotokens.pets.PetGacha.give(fresh, common).isNew() && fresh.level == 1 && fresh.capacity() == 9, "a first pet is new and the storage starts at nine slots");
        check(!zavi.psychotokens.pets.PetGacha.give(fresh, common).isNew() && fresh.level == 2 && fresh.capacity() == 18 && fresh.needed() == 2, "one duplicate: level 2, and the next needs 2");
        zavi.psychotokens.pets.PetGacha.give(fresh, common);
        check(fresh.level == 2 && fresh.progress == 1, "one more is not enough for level 3");
        zavi.psychotokens.pets.PetGacha.give(fresh, common);
        check(fresh.level == 3 && fresh.needed() == 3 && fresh.owned.get("acornip") == 4, "a second more is: level 3");
        zavi.psychotokens.pets.PetGacha.give(fresh, flat);
        check(zavi.psychotokens.pets.PetGacha.give(fresh, flat).storageGain() == 16 && fresh.level == 6, "a second flat cat is worth 16: level " + fresh.level);
        fresh.addProgress(100000);
        check(fresh.level == zavi.psychotokens.pets.PetBag.TOP_LEVEL && fresh.capacity() == 270 && fresh.needed() == 0, "and it stops at level 30, 270 slots");

        // The storage: only as many slots as the level gives, stacks topped up first, and all of it kept through a restart.
        zavi.psychotokens.pets.PetBag.clear(p);
        var small = zavi.psychotokens.pets.PetBag.of(p);
        small.owned.put("acornip", 1);
        small.active = "acornip";
        check(small.store(new ItemStack(Items.COBBLESTONE, 64)) == 64 && small.store(new ItemStack(Items.COBBLESTONE, 10)) == 10 && small.used() == 2, "items go in");
        check(small.store(new ItemStack(Items.COBBLESTONE, 60)) == 60 && small.used() == 3 && small.storage.get(1).getCount() == 64, "a part stack is topped up before a new slot is used");
        for (int i = 0; i < 6; i++) {
            small.store(new ItemStack(Items.DIAMOND_SWORD));
        }
        ItemStack over = new ItemStack(Items.DIAMOND_SWORD);
        check(small.used() == 9 && small.store(over) == 0 && !over.isEmpty() && !small.hasRoomFor(over), "nine slots at level 1 and no more");
        check(small.hasRoomFor(new ItemStack(Items.COBBLESTONE)), "but there is still room on the part stack of cobblestone");
        zavi.psychotokens.pets.PetBag.changed(p);
        var back = zavi.psychotokens.pets.PetBag.afterRestart(p);
        check(back != null && back.active.equals("acornip") && back.owned.get("acornip") == 1 && back.level == 1 && back.storage.get(0).isOf(Items.COBBLESTONE)
                && back.storage.get(0).getCount() == 64 && back.storage.get(8).isOf(Items.DIAMOND_SWORD), "pets and storage should survive a restart");

        // The storage window: nine slots open, the rest locked; nothing comes out of a locked slot or a button, and nothing goes in.
        p.getInventory().clear();
        p.getInventory().offerOrDrop(new ItemStack(Items.EMERALD, 5));
        var window = new zavi.psychotokens.pets.PetStorageHandler(1, p.getInventory(), p, 0);
        check(window.getSlot(0).getStack().isOf(Items.COBBLESTONE) && window.getSlot(9).getStack().isOf(Items.GRAY_STAINED_GLASS_PANE), "open slots show what is stored, the rest are locked");
        for (SlotActionType type : SlotActionType.values()) {
            for (int slot : new int[] {9, 30, 44, 45, 47, 49, 51, 53}) {
                window.onSlotClick(slot, 0, type, p);
            }
        }
        check(window.getCursorStack().isEmpty() && count(p, Items.GRAY_STAINED_GLASS_PANE) == 0 && count(p, Items.CHEST) == 0 && count(p, Items.HOPPER) == 0
                && count(p, Items.ARROW) == 0, "locked slots and buttons cannot be taken");
        check(small.pickup, "the fetching button was clicked twice among all that (a click and a shift-click), so fetching is back on");
        window.onSlotClick(47, 0, SlotActionType.PICKUP, p);
        check(!small.pickup, "one more click on the fetching button turns fetching off");
        window.onSlotClick(47, 0, SlotActionType.PICKUP, p);
        window.onSlotClick(0, 0, SlotActionType.QUICK_MOVE, p); // shift-click the cobblestone out
        check(count(p, Items.COBBLESTONE) == 64 && small.storage.get(0).isEmpty(), "shift-click takes a stack out");
        int emeraldSlot = -1;
        for (int i = 54; i < window.slots.size(); i++) {
            if (window.getSlot(i).getStack().isOf(Items.EMERALD)) {
                emeraldSlot = i;
            }
        }
        window.onSlotClick(emeraldSlot, 0, SlotActionType.QUICK_MOVE, p); // and the emeralds in
        check(count(p, Items.EMERALD) == 0 && small.storage.get(0).isOf(Items.EMERALD) && small.storage.get(0).getCount() == 5, "shift-click puts a stack in, into an open slot");
        check(small.storage.get(9).isEmpty() && small.storage.get(20).isEmpty(), "and never into a locked one");

        p.getInventory().clear();
        zavi.psychotokens.pets.PetBag.clear(p);
        ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 400)
    public void aPetFollowsFetchesAndWarns(TestContext ctx) {
        named(() -> {
        var world = ctx.getWorld();
        var Pet = new Object() { // (only to keep the lines below short)
            int state(ServerPlayerEntity who) { return zavi.psychotokens.pets.PetCompanions.stateOf(who); }
            net.minecraft.util.math.Vec3d at(ServerPlayerEntity who) { return zavi.psychotokens.pets.PetCompanions.positionOf(who); }
        };
        ServerPlayerEntity p = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000b8"), "Walker"));
        ServerPlayerEntity stranger = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000b9"), "Stranger"));
        BlockPos here = ctx.getAbsolutePos(new BlockPos(4, 0, 4)); // on the world's own ground
        p.getInventory().clear();
        p.teleport(world, here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 0, 0);
        zavi.psychotokens.pets.PetBag.clear(p);
        var bag = zavi.psychotokens.pets.PetBag.of(p);
        bag.owned.put("acornip", 1);
        bag.owned.put("breezle", 1);

        zavi.psychotokens.pets.PetCompanions.refresh(p);
        check(zavi.psychotokens.pets.PetCompanions.petOf(p) == null, "no pet is out until one is chosen");
        bag.active = "acornip";
        zavi.psychotokens.pets.PetCompanions.refresh(p);
        check(zavi.psychotokens.pets.PetCompanions.petOf(p) == zavi.psychotokens.pets.Pets.byId("acornip"), "the chosen pet comes out");
        var mine = new java.util.HashSet<net.minecraft.entity.Entity>();

        ctx.waitAndRun(5, () -> named(() -> {
            var body = zavi.psychotokens.pets.PetCompanions.bodyOf(p);
            var touch = zavi.psychotokens.pets.PetCompanions.touchOf(p);
            check(body != null && !body.isRemoved() && body.getType() == EntityType.ITEM_DISPLAY && touch != null && touch.getType() == EntityType.INTERACTION,
                    "the pet should be a picture in the world with a touch box around it");
            mine.add(body);
            mine.add(touch);
            var shown = ((net.minecraft.entity.decoration.DisplayEntity.ItemDisplayEntity) body).getStackReference(0).get();
            check(zavi.psychotokens.pets.Pets.of(shown) == zavi.psychotokens.pets.Pets.byId("acornip"), "showing the pet it is");
            check(Pet.at(p).distanceTo(p.getPos()) < 4 && Pet.at(p).distanceTo(p.getPos()) > 0.5, "beside the player, not on top of them: " + Pet.at(p).distanceTo(p.getPos()));
            check(Math.abs(Pet.at(p).y - here.getY()) < 0.01, "standing on the ground");
            // Nothing in the world can hurt it or push it.
            check(!body.damage(world.getDamageSources().generic(), 100f) && !touch.damage(world.getDamageSources().generic(), 100f) && !body.isRemoved(), "a pet cannot be hurt");
            // Its owner pets it (a left click): it is happy. A stranger can too.
            check(zavi.psychotokens.pets.PetCompanions.touched(p, touch, true) && Pet.state(p) == zavi.psychotokens.pets.Pets.HAPPY, "a pat makes it happy");
            check(zavi.psychotokens.pets.PetCompanions.touched(stranger, touch, false) && stranger.currentScreenHandler == stranger.playerScreenHandler,
                    "a stranger's click makes it happy too, and opens nothing");
            check(!zavi.psychotokens.pets.PetCompanions.touched(p, p, false), "clicking something that is not a pet is none of its business");
            // Its owner's right click is the way into the storage. (A simulated player cannot be shown a window, so only that the click is taken is checked.)
            check(zavi.psychotokens.pets.PetCompanions.touched(p, touch, false), "its owner's click is taken");
            // The player walks off: it follows.
            p.teleport(world, here.getX() + 9.5, here.getY(), here.getZ() + 0.5, 0, 0);
        }));
        ctx.waitAndRun(45, () -> named(() -> {
            check(Pet.at(p).distanceTo(p.getPos()) < 4, "the pet should have caught up, it is " + Pet.at(p).distanceTo(p.getPos()) + " away");
            // Something lying near the player, and room in the storage: it goes and fetches it.
            // (Towards this test's own ground: a neighbouring test that finishes sweeps its own plot clean, items and all.)
            ItemEntity dropped = new ItemEntity(world, p.getX() - 4, here.getY(), p.getZ() + 3, new ItemStack(Items.GOLD_INGOT, 7), 0, 0, 0);
            dropped.setPickupDelay(0);
            world.spawnEntity(dropped);
        }));
        ctx.waitAndRun(120, () -> named(() -> {
            check(bag.storage.get(0).isOf(Items.GOLD_INGOT) && bag.storage.get(0).getCount() == 7, "the pet should have fetched the gold into the storage: " + bag.storage.get(0));
            var left = world.getEntitiesByClass(ItemEntity.class, new Box(p.getBlockPos()).expand(8), e -> e.getStack().isOf(Items.GOLD_INGOT));
            check(left.isEmpty(), "and it is no longer on the ground");
            // With fetching turned off, things are left where they lie.
            bag.pickup = false;
            ItemEntity left2 = new ItemEntity(world, p.getX() - 3, here.getY(), p.getZ() - 3, new ItemStack(Items.IRON_INGOT, 2), 0, 0, 0);
            left2.setPickupDelay(0);
            world.spawnEntity(left2);
        }));
        ctx.waitAndRun(190, () -> named(() -> {
            var still = world.getEntitiesByClass(ItemEntity.class, new Box(p.getBlockPos()).expand(8), e -> e.getStack().isOf(Items.IRON_INGOT));
            check(still.size() == 1 && bag.used() == 1, "with fetching off the iron stays on the ground");
            still.forEach(net.minecraft.entity.Entity::discard);
            // A monster comes near: the pet calls out, and its touch box gets out of the way of the fight.
            ZombieEntity zombie = EntityType.ZOMBIE.create(world);
            zombie.refreshPositionAndAngles(p.getX() - 3, here.getY(), p.getZ(), 0, 0);
            zombie.setAiDisabled(true);
            world.spawnEntity(zombie);
            mine.add(zombie);
        }));
        ctx.waitAndRun(225, () -> named(() -> {
            check(Pet.state(p) == zavi.psychotokens.pets.Pets.ALERT || zavi.psychotokens.pets.PetCompanions.touchOf(p) == null, "the pet should have noticed the zombie");
            check(zavi.psychotokens.pets.PetCompanions.touchOf(p) == null, "its touch box should be out of the way while a monster is close");
            mine.stream().filter(e -> e instanceof ZombieEntity).forEach(net.minecraft.entity.Entity::discard);
            // Another pet is chosen: the first goes, the second comes; this one floats.
            bag.active = "breezle";
            zavi.psychotokens.pets.PetCompanions.refresh(p);
            check(zavi.psychotokens.pets.PetCompanions.petOf(p) == zavi.psychotokens.pets.Pets.byId("breezle"), "one pet at a time: the new one takes the old one's place");
        }));
        ctx.waitAndRun(260, () -> named(() -> {
            check(Pet.at(p).y > here.getY() + 0.5, "a floating pet hovers off the ground: " + (Pet.at(p).y - here.getY()));
            mine.add(zavi.psychotokens.pets.PetCompanions.bodyOf(p));
            // Put away: nothing is left in the world.
            bag.active = "";
            zavi.psychotokens.pets.PetCompanions.refresh(p);
            check(zavi.psychotokens.pets.PetCompanions.petOf(p) == null, "put away");
            long left = mine.stream().filter(e -> !(e instanceof ZombieEntity) && e != null && !e.isRemoved()).count();
            check(left == 0, "nothing of the pets should be left in the world: " + left);
            zavi.psychotokens.pets.PetBag.clear(p);
            ctx.complete();
        }));
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void aPetWaitsAtTheGrave(TestContext ctx) {
        named(() -> {
        var world = ctx.getWorld();
        ServerPlayerEntity p = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000c1"), "Mourned"));
        ServerPlayerEntity stranger = FakePlayer.get(world, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-0000000000c2"), "Passerby"));
        BlockPos here = ctx.getAbsolutePos(new BlockPos(2, 0, 2)); // on the world's own ground
        BlockPos grave = ctx.getAbsolutePos(new BlockPos(5, 0, 5));
        p.teleport(world, here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 0, 0);
        zavi.psychotokens.pets.PetBag.clear(p);
        zavi.psychotokens.pets.PetBag.clear(stranger);
        var bag = zavi.psychotokens.pets.PetBag.of(p);

        // Somebody with no pets: dying changes nothing.
        zavi.psychotokens.pets.PetGraves.onDeath(p);
        check(!bag.waiting(), "without a pet there is nothing to leave behind");

        bag.owned.put("acornip", 1);
        bag.active = "acornip";
        bag.storage.set(0, new ItemStack(Items.DIAMOND, 5));
        zavi.psychotokens.pets.PetCompanions.refresh(p);
        check(zavi.psychotokens.pets.PetCompanions.petOf(p) != null, "the pet is out");
        var followed = zavi.psychotokens.pets.PetCompanions.bodyOf(p);

        zavi.psychotokens.pets.PetGraves.onDeath(p);
        check(bag.waiting() && bag.waitPet.equals("acornip"), "after a death the pet waits");
        check(zavi.psychotokens.pets.PetCompanions.petOf(p) == null && (followed == null || followed.isRemoved()), "and no longer follows");
        check(bag.storage.get(0).isOf(Items.DIAMOND) && bag.storage.get(0).getCount() == 5, "the storage keeps what was in it");
        var saved = zavi.psychotokens.pets.PetBag.afterRestart(p);
        check(saved.waiting() && saved.waitPet.equals("acornip") && saved.waitOwner.equals("Mourned") && Math.abs(saved.waitX - bag.waitX) < 0.001
                && saved.storage.get(0).getCount() == 5, "a restart keeps the pet waiting and the storage whole");
        check(zavi.psychotokens.pets.PetGraves.locked(bag).contains("Acornip") || zavi.psychotokens.pets.PetGraves.locked(bag).contains("waiting"), "the player is told where it waits");
        // Choosing another pet or putting it away is not a way round it.
        zavi.psychotokens.pets.PetCompanions.refresh(p);
        check(zavi.psychotokens.pets.PetCompanions.petOf(p) == null, "a waiting pet does not come out again by itself");
        // Dying again before fetching it leaves it at the first grave.
        double firstX = bag.waitX;
        p.teleport(world, here.getX() + 3.5, here.getY(), here.getZ() + 0.5, 0, 0);
        zavi.psychotokens.pets.PetGraves.onDeath(p);
        check(bag.waitX == firstX, "a second death does not move the waiting pet");

        ctx.waitAndRun(50, () -> named(() -> {
            // The graves mod has made a grave a little way off: the pet is found beside it.
            String real = zavi.psychotokens.pets.PetGraves.graveManager;
            if (FakeGraveManager.INSTANCE == null) {
                FakeGraveManager.INSTANCE = new FakeGraveManager();
            }
            FakeGraveManager.INSTANCE.add(p.getUuid(), world.getRegistryKey().getValue(), grave, false);
            zavi.psychotokens.pets.PetGraves.graveManager = FakeGraveManager.class.getName();
            zavi.psychotokens.pets.PetGraves.step(p);
            zavi.psychotokens.pets.PetGraves.graveManager = real;
            var shown = zavi.psychotokens.pets.PetGraves.shownFor(p);
            check(shown != null && shown[0].getType() == EntityType.ITEM_DISPLAY && shown[1].getType() == EntityType.INTERACTION && shown[2].getType() == EntityType.TEXT_DISPLAY,
                    "the waiting pet is a picture, a touch box and a sign");
            double off = Math.sqrt(shown[0].squaredDistanceTo(grave.getX() + 0.5, shown[0].getY(), grave.getZ() + 0.5));
            check(bag.waitSettled && off > 0.9 && off < 3 && Math.abs(shown[0].getY() - grave.getY()) < 0.01, "beside the grave, not on it: " + off + " away at height " + shown[0].getY());
            var picture = ((net.minecraft.entity.decoration.DisplayEntity.ItemDisplayEntity) shown[0]).getStackReference(0).get();
            check(zavi.psychotokens.pets.Pets.of(picture) == zavi.psychotokens.pets.Pets.byId("acornip") && zavi.psychotokens.pets.Pets.stateOf(picture) == zavi.psychotokens.pets.Pets.ASLEEP,
                    "it is the pet that was out, asleep");
            // A stranger's click does nothing for them.
            check(zavi.psychotokens.pets.PetCompanions.touched(stranger, shown[1], false) && bag.waiting() && !shown[0].isRemoved(), "a stranger cannot take somebody's waiting pet");
            check(zavi.psychotokens.pets.PetCompanions.touched(stranger, shown[1], true) && bag.waiting(), "nor by hitting it");
            // Its owner's click: the pet follows again and the storage is open, with everything in it.
            check(zavi.psychotokens.pets.PetCompanions.touched(p, shown[1], false), "the owner's click is taken");
            check(!bag.waiting() && shown[0].isRemoved() && shown[1].isRemoved() && shown[2].isRemoved() && zavi.psychotokens.pets.PetGraves.shownFor(p) == null,
                    "the owner's click ends the wait and clears the grave");
            check(zavi.psychotokens.pets.PetCompanions.petOf(p) == zavi.psychotokens.pets.Pets.byId("acornip"), "and the pet is back at their side");
            check(bag.storage.get(0).isOf(Items.DIAMOND) && bag.storage.get(0).getCount() == 5, "with the storage as it was left");
            check(!zavi.psychotokens.pets.PetBag.afterRestart(p).waiting(), "and that is saved");
            // An operator's recall, for a pet that cannot be reached; and with no pet out, the first owned keeps watch.
            check(!zavi.psychotokens.pets.PetGraves.recall(p), "there is nothing to recall when no pet waits");
            bag.active = "";
            zavi.psychotokens.pets.PetCompanions.refresh(p);
            zavi.psychotokens.pets.PetGraves.onDeath(p);
            check(bag.waiting() && bag.waitPet.equals("acornip"), "with no pet out the storage is locked all the same");
            check(zavi.psychotokens.pets.PetGraves.recall(p) && !bag.waiting(), "a recall unlocks it");
            zavi.psychotokens.pets.PetBag.clear(p);
            ctx.complete();
        }));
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
        // Someone without the mod is sent the beam as dust; drawing it must not fail.
        ServerPlayerEntity viewer = FakePlayer.get(ctx.getWorld());
        check(!zavi.psychotokens.Beams.drawsItsOwn(viewer), "a player without the mod should be sent the beam");
        for (int tick = 0; tick < 24; tick += 4) {
            zavi.psychotokens.Beams.draw(ctx.getWorld(), viewer, token, tick);
        }
        check(zavi.psychotokens.Beams.START >= 0.75, "the beam must start above the token, not over it");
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
        ItemStack shard = new ItemStack(Items.ECHO_SHARD), warp = Warp.create(DEATH, 1), home = Warp.create(HOME, 1);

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
        check(crafted(ctx, grid(home, new ItemStack(Items.COMPASS))).isEmpty(), "nor must Psycho Home");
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
        check(shards.test(shard) && !shards.test(warp) && !shards.test(home), "a warp should not count as an echo shard ingredient");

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
