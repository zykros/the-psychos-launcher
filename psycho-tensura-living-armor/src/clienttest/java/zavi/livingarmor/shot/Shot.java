package zavi.livingarmor.shot;

import io.github.manasmods.manascore.race.api.RaceAPI;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.client.LegionScreen;
import zavi.livingarmor.client.LegionView;
import zavi.livingarmor.client.RadialScreen;
import zavi.livingarmor.client.RaiseScreen;
import zavi.livingarmor.legion.Construct;
import zavi.livingarmor.legion.ConstructEntity;
import zavi.livingarmor.legion.Legion;
import zavi.livingarmor.legion.Orders;
import zavi.livingarmor.race.Races;

import java.util.List;

/**
 * Not part of the mod that is shipped. "gradle runClientShot" (under
 * xvfb-run where there is no screen) opens the world "shot" with the
 * real Tensura beside the mod, makes the player a Living Armor and saves
 * pictures into build/clientshot/screenshots. SHOT says which:
 * "legion" (the default) raises constructs and shows them and the
 * screens.
 */
public class Shot implements ClientModInitializer {
    private int ticks, inWorld;
    private BlockPos floor;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        ticks++;
        client.options.pauseOnLostFocus = false;
        if (client.level == null || client.player == null || client.getSingleplayerServer() == null) {
            // a world with a dimension Tensura adds asks "are you sure" once
            if (client.screen != null && ticks % 40 == 0) {
                for (var child : client.screen.children()) {
                    if (child instanceof net.minecraft.client.gui.components.Button button && button.getMessage().getString().contains("I know what")) {
                        button.onPress();
                    }
                }
            }
            if (ticks > 20 * 240) {
                client.stop();
            }
            return;
        }
        inWorld++;
        MinecraftServer server = client.getSingleplayerServer();
        if ("worn".equals(System.getenv("SHOT"))) {
            worn(client, server);
        } else if ("look".equals(System.getenv("SHOT"))) {
            look(client, server);
        } else {
            legion(client, server);
        }
    }

    private net.minecraft.world.entity.LivingEntity wearer, second;

    private static void press(int key) {
        net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(key));
    }

    private static Mob husk(MinecraftServer server, double x, double y, double z, boolean foe) {
        Mob husk = (foe ? EntityType.ZOMBIE : EntityType.HUSK).create(server.overworld());
        husk.moveTo(x, y, z, 180, 0);
        husk.setYHeadRot(180);
        husk.setYBodyRot(180);
        husk.setNoAi(true);
        husk.setPersistenceRequired();
        husk.setItemSlot(EquipmentSlot.HEAD, new ItemStack(foe ? Items.LEATHER_HELMET : Items.AIR));
        server.overworld().addFreshEntity(husk);
        return husk;
    }

    private void say(MinecraftServer server, ServerPlayer player, String when) {
        server.execute(() -> {
            zavi.livingarmor.link.Link link = zavi.livingarmor.link.Links.ofArmor(player.getUUID());
            LivingArmor.LOG.info("[shot] {}: worn {}, mode {}, camera {}, health {}/{}, magicules {}, wearer health {}, barrier {}", when, link != null,
                    player.gameMode.getGameModeForPlayer(), player.getCamera().getName().getString(), player.getHealth(), player.getMaxHealth(), Math.round(T.magicule(player)),
                    wearer == null ? -1 : wearer.getHealth(), link == null ? 0 : link.barrier);
        });
    }

    /** A Dread Armor worn by a husk (a stand-in for a player), its arts on the number keys, a construct worn by another, and stepping out. */
    private void worn(Minecraft client, MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        if (client.screen != null && inWorld < 200) {
            client.setScreen(null);
        }
        client.options.hideGui = false;
        double x = floor == null ? 0 : floor.getX() + 0.5, y = floor == null ? 0 : floor.getY() + 1, z = floor == null ? 0 : floor.getZ() + 0.5;
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 60 -> server.execute(() -> {
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(server.overworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 0f, 6f);
                become(player, Stage.DREAD);
                wear(player, NETHERITE);
                raise(player, IRON, Items.IRON_SWORD, null);
                raise(player, DIAMOND, Items.DIAMOND_AXE, null);
            });
            case 100 -> server.execute(() -> {
                wearer = husk(server, floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 3.5, false);
                second = husk(server, floor.getX() + 3.5, floor.getY() + 1, floor.getZ() + 3.5, false);
                LivingArmor.LOG.info("[shot] put on: {}", zavi.livingarmor.link.Links.attach(player, wearer));
                Construct c = Legion.state(server).of(player.getUUID()).get(0);
                ConstructEntity body = Legion.body(c.id);
                if (body != null) {
                    body.teleportTo(floor.getX() + 4.5, floor.getY() + 1, floor.getZ() + 4.5);
                }
                LivingArmor.LOG.info("[shot] construct put on: {}", zavi.livingarmor.link.Links.attach(server, c, second));
            });
            case 150 -> {
                say(server, player, "worn");
                picture(client, "worn-1-from-behind-the-wearer");
            }
            case 155 -> {
                client.player.setYRot(160);
                client.player.setXRot(12);
            }
            case 185 -> picture(client, "worn-2-turned-about-by-the-armor-s-own-mouse");
            case 190 -> press(org.lwjgl.glfw.GLFW.GLFW_KEY_1);
            case 205 -> {
                say(server, player, "after key 1 (barrier)");
                picture(client, "worn-3-barrier");
            }
            case 210 -> server.execute(() -> wearer.hurt(server.overworld().damageSources().generic(), 40f));
            case 222 -> {
                say(server, player, "after a blow of 40");
                picture(client, "worn-4-a-blow");
            }
            case 240 -> server.execute(() -> {
                husk(server, floor.getX() - 2.5, floor.getY() + 1, floor.getZ() + 6.5, true);
                husk(server, floor.getX() + 1.5, floor.getY() + 1, floor.getZ() + 8.5, true);
            });
            case 250 -> press(org.lwjgl.glfw.GLFW.GLFW_KEY_3);
            case 252 -> press(org.lwjgl.glfw.GLFW.GLFW_KEY_4);
            case 275 -> {
                say(server, player, "after keys 3 and 4 (guard, warn)");
                picture(client, "worn-5-guard-and-warning");
            }
            case 280 -> press(org.lwjgl.glfw.GLFW.GLFW_KEY_7);
            case 290 -> {
                LivingArmor.LOG.info("[shot] after key 7: screen {}", client.screen);
                client.getWindow().setWindowed(640, 480);
            }
            case 330 -> picture(client, "worn-6-small-window");
            case 335 -> client.getWindow().setWindowed(960, 600);
            case 360 -> client.options.keyShift.setDown(true);
            case 372 -> client.options.keyShift.setDown(false);
            case 400 -> {
                say(server, player, "after sneaking");
                picture(client, "worn-7-stepped-out");
            }
            case 410 -> zavi.livingarmor.client.WornView.heard(new zavi.livingarmor.link.WornState(zavi.livingarmor.link.WornState.WEARER, -1, "Old Faithful", true, 20, 20, 800, 1000,
                    31, 46, 420, 650, 9, 1.4f, 12, 2, 0, 0, new int[4], 0.15f, 0.075f));
            case 420 -> picture(client, "worn-8-the-wearer-s-plate-with-made-up-numbers");
            case 440 -> client.stop();
            default -> {
            }
        }
    }

    private static final Item[] IRON = {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS};
    private static final Item[] DIAMOND = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};
    private static final Item[] NETHERITE = {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS};
    private static final Item[] GOLD = {Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS};
    private static final Item[] LEATHER = {Items.LEATHER_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.IRON_LEGGINGS, Items.LEATHER_BOOTS};

    /** How a Living Armor player looks (an empty suit, a bare spirit), a Sovereign's Domain, and the choice between the two Ultimate Skills. */
    private void look(Minecraft client, MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        if (client.screen != null && inWorld < 290) {
            client.setScreen(null);
        }
        client.options.hideGui = inWorld < 290;
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 60 -> server.execute(() -> {
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(server.overworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 0f, 4f);
                become(player, Stage.SOVEREIGN);
                wear(player, NETHERITE);
                player.closeContainer();
            });
            case 70 -> client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
            case 120 -> picture(client, "look-1-a-sovereign-in-netherite-nobody-inside");
            case 125 -> server.execute(() -> {
                become(player, Stage.LIVING);
                wear(player, LEATHER);
                player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            });
            case 165 -> picture(client, "look-2-a-first-stage-armor-without-a-helmet");
            case 170 -> server.execute(() -> {
                become(player, Stage.LORD);
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    player.setItemSlot(slot, ItemStack.EMPTY);
                }
            });
            case 210 -> picture(client, "look-3-an-armor-lord-as-a-bare-spirit");
            case 215 -> server.execute(() -> {
                become(player, Stage.ABYSSAL);
                wear(player, DIAMOND);
                raise(player, IRON, Items.IRON_SWORD, null);
                raise(player, NETHERITE, Items.NETHERITE_SWORD, Items.SHIELD);
                List<Construct> mine = Legion.state(server).of(player.getUUID());
                for (int i = 0; i < mine.size(); i++) {
                    Orders.give(player, List.of(mine.get(i).id), Orders.Command.HOLD, null, floor.offset(-2 + i * 4, 1, -4), 0);
                    ConstructEntity body = Legion.body(mine.get(i).id);
                    if (body != null) {
                        body.teleportTo(floor.getX() - 2 + i * 4 + 0.5, floor.getY() + 1, floor.getZ() - 3.5);
                    }
                }
                husk(server, floor.getX() + 0.5, floor.getY() + 1, floor.getZ() - 7.5, true);
                player.teleportTo(server.overworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 180f, 18f);
                LivingArmor.LOG.info("[shot] domain raised: {}, magicules {}", zavi.livingarmor.skill.Domain.raise(player), Math.round(T.magicule(player)));
            });
            case 220 -> client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            case 262 -> picture(client, "look-4-an-abyssal-domain");
            case 265 -> server.execute(() -> {
                var skills = io.github.manasmods.manascore.skill.api.SkillAPI.getSkillsFrom(player);
                var armorer = zavi.livingarmor.skill.ArmorSkills.ARMORER.get();
                if (skills.getSkill(armorer).isEmpty()) {
                    io.github.manasmods.tensura.ability.SkillHelper.learnSkill(player, armorer);
                }
                skills.getSkill(armorer).ifPresent(instance -> {
                    instance.setMastery(armorer.getMaxMastery());
                    instance.markDirty();
                });
                LivingArmor.LOG.info("[shot] may ascend: {}; domain still stands: {}, magicules {}", zavi.livingarmor.skill.Ultimates.cannotAscend(player),
                        zavi.livingarmor.skill.Domain.of(player.getUUID()) != null, Math.round(T.magicule(player)));
                player.closeContainer();
            });
            case 285 -> client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            case 295 -> client.setScreen(new zavi.livingarmor.client.AscendScreen());
            case 315 -> picture(client, "look-5-the-choice");
            case 320 -> clickButton(client, "Choose");
            case 335 -> picture(client, "look-6-the-choice-press-again");
            case 340 -> clickButton(client, "Press again");
            case 365 -> {
                server.execute(() -> LivingArmor.LOG.info("[shot] chosen: {}; skills: {}", zavi.livingarmor.skill.Ultimates.chosen(player),
                        io.github.manasmods.manascore.skill.api.SkillAPI.getSkillsFrom(player).getLearnedSkills().stream()
                                .map(instance -> String.valueOf(instance.getSkill().getRegistryName())).filter(name -> name.startsWith("psycho_living_armor")).toList()));
                picture(client, "look-7-after-the-choice");
            }
            case 370 -> client.getWindow().setWindowed(640, 480);
            case 390 -> client.setScreen(new zavi.livingarmor.client.AscendScreen());
            case 410 -> picture(client, "look-8-the-choice-small-window");
            case 420 -> client.stop();
            default -> {
            }
        }
    }

    private void legion(Minecraft client, MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        if (client.screen != null && inWorld < 200) {
            client.setScreen(null);
        }
        client.options.hideGui = inWorld < 420;
        switch (inWorld) {
            case 20 -> server.execute(() -> setUp(server));
            case 60 -> server.execute(() -> {
                player.setGameMode(GameType.SURVIVAL);
                player.teleportTo(server.overworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 0f, 6f);
                become(player, Stage.DREAD);
                wear(player, IRON);
            });
            case 90 -> server.execute(() -> {
                raise(player, IRON, Items.IRON_SWORD, null);
                raise(player, DIAMOND, Items.DIAMOND_AXE, null);
                raise(player, NETHERITE, Items.NETHERITE_SWORD, Items.SHIELD);
                raise(player, GOLD, Items.BOW, null);
                raise(player, LEATHER, null, null);
                List<Construct> mine = Legion.state(server).of(player.getUUID());
                for (int i = 0; i < mine.size(); i++) {
                    Orders.give(player, List.of(mine.get(i).id), Orders.Command.HOLD, null, floor.offset(-4 + i * 2, 1, 5), 0);
                    ConstructEntity body = Legion.body(mine.get(i).id);
                    if (body != null) {
                        body.teleportTo(floor.getX() - 4 + i * 2 + 0.5, floor.getY() + 1, floor.getZ() + 5.5);
                    }
                }
                Orders.rename(player, mine.get(2).id, "Old Faithful");
                LivingArmor.LOG.info("[shot] raised {}, magicules {}", mine.size(), T.magicule(player));
            });
            case 170 -> server.execute(() -> {
                for (Construct c : Legion.state(server).of(player.getUUID())) {
                    ConstructEntity body = Legion.body(c.id);
                    if (body != null) {
                        body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, player.getEyePosition());
                        body.setYBodyRot(180);
                        body.setYHeadRot(180);
                        LivingArmor.LOG.info("[shot] {} at {} health {}/{}", c.id, body.position(), body.getHealth(), body.getMaxHealth());
                    }
                }
            });
            case 200 -> picture(client, "legion-1-five-constructs");
            case 205 -> server.execute(() -> {
                server.overworld().setDayTime(18000);
                List<Construct> mine = Legion.state(server).of(player.getUUID());
                LegionView.SELECTED.add(mine.get(1).id);
                LegionView.SELECTED.add(mine.get(2).id);
            });
            case 260 -> picture(client, "legion-2-by-night-two-selected");
            case 265 -> server.execute(() -> {
                server.overworld().setDayTime(6000);
                player.teleportTo(server.overworld(), floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 2.5, 0f, 4f);
            });
            case 320 -> picture(client, "legion-3-close");
            case 330 -> server.execute(() -> {
                // a foe for them, and the order to go for it
                Mob husk = EntityType.HUSK.create(server.overworld());
                husk.moveTo(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 9.5, 180, 0);
                husk.setPersistenceRequired();
                server.overworld().addFreshEntity(husk);
                Orders.give(player, List.of(), Orders.Command.FOLLOW, null, null, 0);
            });
            case 380 -> picture(client, "legion-4-fighting");
            case 400 -> server.execute(() -> LivingArmor.LOG.info("[shot] after the fight: {}", describe(server, player)));
            case 430 -> {
                LegionView.SELECTED.clear();
                client.setScreen(new LegionScreen());
            }
            case 470 -> {
                clickList(client, 2);
                picture(client, "screen-1-legion");
            }
            case 480 -> picture(client, "screen-2-legion-one-picked");
            case 490 -> {
                client.setScreen(null);
                server.execute(() -> {
                    // a window the server still thinks is open (Tensura's, from joining) would swallow every change to the pack
                    LivingArmor.LOG.info("[shot] the server's open window is the pack: {}", player.containerMenu == player.inventoryMenu);
                    player.closeContainer();
                    give(player, DIAMOND, Items.DIAMOND_SWORD, Items.SHIELD);
                    player.getInventory().setItem(3, new ItemStack(Items.IRON_HELMET));
                    player.getInventory().setItem(20, new ItemStack(Items.BREAD, 12));
                    LivingArmor.LOG.info("[shot] given: slot 9 {}, alive {}, mode {}", player.getInventory().getItem(9), player.isAlive(), player.gameMode.getGameModeForPlayer());
                });
            }
            case 520 -> client.setScreen(new RaiseScreen());
            case 540 -> {
                LivingArmor.LOG.info("[shot] the game's own pack: slot 9 {}, slot 3 {}, player {}", client.player.getInventory().getItem(9), client.player.getInventory().getItem(3), client.player);
                picture(client, "screen-3-raise-empty");
            }
            case 545 -> clickButton(client, "Best");
            case 560 -> picture(client, "screen-4-raise-chosen");
            case 565 -> clickButton(client, "Raise");
            case 575 -> picture(client, "screen-5-raise-confirm");
            case 580 -> clickButton(client, "Confirm");
            case 620 -> {
                picture(client, "screen-6-after-raising");
                server.execute(() -> LivingArmor.LOG.info("[shot] after raising from the screen: {}", describe(server, player)));
            }
            case 630 -> client.setScreen(new RadialScreen(-1));
            case 650 -> picture(client, "screen-7-radial");
            case 660 -> {
                client.setScreen(null);
                client.getWindow().setWindowed(640, 480);
            }
            case 700 -> client.setScreen(new LegionScreen());
            case 730 -> picture(client, "screen-8-legion-small-window");
            case 740 -> client.setScreen(new RaiseScreen());
            case 760 -> picture(client, "screen-9-raise-small-window");
            case 770 -> {
                client.setScreen(null);
                client.getWindow().setWindowed(960, 600);
                server.execute(() -> {
                    // something to work on: a worn chestplate, a hurt body, iron to mend with and a better helmet to give
                    java.util.List<Construct> mine = Legion.state(server).of(player.getUUID());
                    Construct c = mine.get(0);
                    for (Construct one : mine) {
                        if (one.gear[1].is(Items.IRON_CHESTPLATE)) {
                            c = one;
                        }
                    }
                    forged = c.id;
                    c.lastFight = 0;
                    c.proficiency = Math.max(c.proficiency, 320);
                    zavi.livingarmor.legion.ConstructEntity body = Legion.body(c.id);
                    if (body != null) {
                        body.teleportTo(player.getX() + 2, player.getY(), player.getZ());
                        net.minecraft.world.item.ItemStack chest = body.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
                        chest.setDamageValue(chest.getMaxDamage() * 7 / 10);
                        body.setHealth(body.getMaxHealth() * 0.4f);
                    }
                    player.getInventory().clearContent();
                    player.getInventory().setItem(9, new ItemStack(Items.IRON_INGOT, 6));
                    player.getInventory().setItem(10, new ItemStack(Items.DIAMOND, 4));
                    player.getInventory().setItem(11, new ItemStack(Items.NETHERITE_HELMET));
                    player.getInventory().setItem(12, new ItemStack(Items.DIAMOND_AXE));
                    T.existence(player).setMagicule(T.maxMagicule(player) * 0.8);
                    T.existence(player).markDirty();
                    LivingArmor.LOG.info("[shot] before the workshop: {}", describe(server, player));
                });
            }
            case 800 -> client.setScreen(new zavi.livingarmor.client.WorkshopScreen(forged));
            case 830 -> {
                clickAt(client, 20 + 9, 18 + 9);   // the chestplate
                picture(client, "workshop-1-a-worn-chestplate");
            }
            case 835 -> clickButton(client, "Repair");
            case 850 -> clickButton(client, "Mend body");
            case 870 -> {
                picture(client, "workshop-2-repaired-and-mended");
                server.execute(() -> LivingArmor.LOG.info("[shot] after repair and mending: {} ingots {}", describe(server, player), player.getInventory().getItem(9).getCount()));
            }
            case 875 -> clickPack(client, 11);
            case 890 -> picture(client, "workshop-3-a-new-helmet-offered");
            case 895 -> clickButton(client, "Replace");
            case 905 -> picture(client, "workshop-4-confirm");
            case 910 -> clickButton(client, "Confirm");
            case 940 -> {
                picture(client, "workshop-5-the-new-helmet-on");
                server.execute(() -> LivingArmor.LOG.info("[shot] after the new helmet: {} pack slot 11 {}", describe(server, player), player.getInventory().getItem(11)));
            }
            case 945 -> client.getWindow().setWindowed(640, 480);
            case 975 -> picture(client, "workshop-6-small-window");
            case 990 -> client.stop();
            default -> {
            }
        }
    }

    private static String describe(MinecraftServer server, ServerPlayer player) {
        StringBuilder all = new StringBuilder();
        for (Construct c : Legion.state(server).of(player.getUUID())) {
            ConstructEntity body = Legion.body(c.id);
            all.append(c.name.isEmpty() ? "construct" : c.name).append(" health ").append(Math.round(c.health)).append(" kills ").append(c.kills).append(body == null ? " (no body)" : "")
                    .append(" wear ").append(c.gear[1].getDamageValue()).append("; ");
        }
        return all + "magicules " + Math.round(T.magicule(player));
    }

    private static void clickList(Minecraft client, int row) {
        if (client.screen instanceof LegionScreen screen) {
            int w = Math.min(screen.width - 8, 420), h = Math.min(screen.height - 8, 236);
            screen.mouseClicked((screen.width - w) / 2.0 + 30, (screen.height - h) / 2.0 + 34 + row * 22 + 8, 0);
        }
    }

    private static java.util.UUID forged;

    /** Clicks a spot of the workshop screen, counted from its panel's corner. */
    private static void clickAt(Minecraft client, int x, int y) {
        if (client.screen != null) {
            client.screen.mouseClicked((client.screen.width - 252) / 2.0 + x, Math.max(2, (client.screen.height - 222) / 2.0) + y, 0);
        }
    }

    /** Clicks a slot of the pack as the workshop screen draws it. */
    private static void clickPack(Minecraft client, int slot) {
        clickAt(client, 8 + (slot % 9) * 18 + 9, (slot < 9 ? 222 - 26 : 222 - 86 + (slot / 9 - 1) * 18) + 9);
    }

    private static void clickButton(Minecraft client, String label) {
        if (client.screen == null) {
            return;
        }
        for (var child : client.screen.children()) {
            if (child instanceof net.minecraft.client.gui.components.Button button && button.getMessage().getString().startsWith(label)) {
                client.screen.mouseClicked(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0, 0);
                return;
            }
        }
        LivingArmor.LOG.info("[shot] no button '{}'", label);
    }

    static void become(ServerPlayer player, Stage stage) {
        RaceAPI.getRaceFrom(player).setRace(Races.of(stage), false);
        var n = stage.numbers();
        EnergyHelper.setMaxAura(player, n.maxAura);
        EnergyHelper.setMaxMagicule(player, n.maxMagicule);
        T.existence(player).setAura(n.maxAura);
        T.existence(player).setMagicule(n.maxMagicule);
        T.existence(player).markDirty();
        player.getInventory().clearContent();
    }

    static void wear(ServerPlayer player, Item[] suit) {
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            player.setItemSlot(slots[i], new ItemStack(suit[i]));
        }
    }

    static void give(ServerPlayer player, Item[] suit, Item weapon, Item off) {
        for (int i = 0; i < 4; i++) {
            player.getInventory().setItem(9 + i, new ItemStack(suit[i]));
        }
        player.getInventory().setItem(13, weapon == null ? ItemStack.EMPTY : new ItemStack(weapon));
        player.getInventory().setItem(14, off == null ? ItemStack.EMPTY : new ItemStack(off));
    }

    static void raise(ServerPlayer player, Item[] suit, Item weapon, Item off) {
        give(player, suit, weapon, off);
        Legion.Raised answer = Legion.raise(player, new int[]{9, 10, 11, 12, weapon == null ? -1 : 13, off == null ? -1 : 14});
        if (answer != Legion.Raised.OK) {
            LivingArmor.LOG.info("[shot] could not raise: {}", answer);
        }
    }

    private void setUp(MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().get(0);
        ServerLevel world = server.overworld();
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        world.setWeatherParameters(100000, 0, false, false);
        world.setDayTime(6000);
        player.setGameMode(GameType.CREATIVE);
        floor = new BlockPos(player.getBlockX(), 120, player.getBlockZ());
        for (int x = -40; x <= 40; x++) {
            for (int z = -40; z <= 40; z++) {
                world.setBlockAndUpdate(floor.offset(x, 0, z), ((x + z) & 1) == 0 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState());
            }
        }
        for (var e : world.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(floor).inflate(60), e -> !(e instanceof ServerPlayer))) {
            e.discard();
        }
        for (Construct c : List.copyOf(Legion.state(server).of(player.getUUID()))) {
            Orders.release(server, c);
        }
    }

    private void picture(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, name + ".png", client.getMainRenderTarget(), message -> {});
    }
}
