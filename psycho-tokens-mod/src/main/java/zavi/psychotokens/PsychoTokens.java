package zavi.psychotokens;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.mob.ElderGuardianEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.TypedActionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Psycho Tokens: monsters killed by players occasionally drop a token, and
 * using a token opens a shop where tokens buy items. Everything happens on
 * the server, so it works for players who have not installed anything.
 */
public class PsychoTokens implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("psychotokens");
    private static volatile Config config = new Config();

    public static Config config() {
        return config;
    }

    /** Replaces the settings in use (for the tests). */
    public static void setConfig(Config c) {
        config = c;
    }

    @Override
    public void onInitialize() {
        config = Config.load();
        LOG.info("Psycho Tokens ready: drop chance {}%, {} shop offers (settings in {})",
                Math.round(config.dropChance * 1000) / 10.0, config.shop.size(), Config.path());

        // A monster killed by a player may drop a token; a boss always does.
        ServerLivingEntityEvents.AFTER_DEATH.register(PsychoTokens::onDeath);

        // Using a token (right-click with it in hand) opens the shop; using
        // a warp uses it (or, for Psycho Death, opens the list to choose from).
        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack held = player.getStackInHand(hand);
            if (zavi.psychotokens.pets.PetGacha.isCapsule(held)) { // a pet capsule opens the pet gacha
                if (!world.isClient() && player instanceof ServerPlayerEntity sp) {
                    if (zavi.psychotokens.pets.PetNet.hasScreen(sp)) {
                        zavi.psychotokens.pets.PetNet.open(sp);
                    } else if (!sp.getItemCooldownManager().isCoolingDown(held.getItem())) { // a game without the mod: one pull, read out in chat
                        sp.getItemCooldownManager().set(held.getItem(), 20);
                        zavi.psychotokens.pets.PetCommands.pullInChat(sp, 1);
                    }
                }
                return TypedActionResult.success(held);
            }
            boolean token = Tokens.isToken(held);
            Warp.Kind warp = Warp.kindOf(held);
            if (!token && warp == null) {
                return TypedActionResult.pass(held);
            }
            if (!world.isClient() && player instanceof ServerPlayerEntity sp) {
                if (token) {
                    openShop(sp);
                } else {
                    useWarp(sp, warp);
                }
            }
            return TypedActionResult.success(held);
        });

        // Where a player dies is saved as a death point for Psycho Death.
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity sp) {
                Deaths.record(sp);
                zavi.psychotokens.pets.PetGraves.onDeath(sp);
            }
        });

        // Nothing hurts a player in the five seconds after a Psycho Death.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !(entity instanceof ServerPlayerEntity sp && Warp.isSafe(sp)));

        // Games that have the mod say they can take this, and draw the beam themselves.
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playS2C().register(BeamPayload.ID, BeamPayload.CODEC);

        // A token on the ground gets a rainbow beam.
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> Beams.track(entity));
        ServerTickEvents.END_SERVER_TICK.register(Beams::tick);

        // Psycho Portals and Psycho Summons run by the clock.
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> Portals.onLoad(entity));
        ServerTickEvents.END_SERVER_TICK.register(Portals::tick);
        ServerTickEvents.END_SERVER_TICK.register(Summons::tick);
        ServerTickEvents.END_SERVER_TICK.register(DeathNote::tick);
        ServerTickEvents.END_SERVER_TICK.register(Invasions::tick);

        // Psycho Pets: the screen's messages, the pet at each player's side, and clicking on it.
        zavi.psychotokens.pets.PetNet.register();
        ServerTickEvents.END_SERVER_TICK.register(zavi.psychotokens.pets.PetCompanions::tick);
        // Back from the dead, or back on the server: told where the pet is waiting.
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> zavi.psychotokens.pets.PetGraves.remind(now));
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> zavi.psychotokens.pets.PetGraves.remind(handler.player)));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(zavi.psychotokens.pets.PetCompanions::stopAll);
        net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
                !world.isClient() && hand == net.minecraft.util.Hand.MAIN_HAND && player instanceof ServerPlayerEntity sp
                        && zavi.psychotokens.pets.PetCompanions.touched(sp, entity, false) ? net.minecraft.util.ActionResult.SUCCESS : net.minecraft.util.ActionResult.PASS);
        net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
                !world.isClient() && player instanceof ServerPlayerEntity sp
                        && zavi.psychotokens.pets.PetCompanions.touched(sp, entity, true) ? net.minecraft.util.ActionResult.SUCCESS : net.minecraft.util.ActionResult.PASS);

        // Bosses named in the settings grow with the Tensura power of whoever fights them.
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> BossScaling.track(entity));
        ServerTickEvents.END_SERVER_TICK.register(BossScaling::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(BossScaling::stopAll);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(Invasions::stopAll);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(DeathNote::stopAll);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(Portals::closeAll);

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                CommandManager.literal("psychotokens")
                        .then(CommandManager.literal("shop")
                                .executes(ctx -> {
                                    ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                                    if (Tokens.count(p) < 1 && !ctx.getSource().hasPermissionLevel(2)) {
                                        ctx.getSource().sendError(Text.literal("You need a Psycho Token to open the shop. Monsters drop them now and then."));
                                        return 0;
                                    }
                                    openShop(p);
                                    return 1;
                                }))
                        .then(CommandManager.literal("balance")
                                .executes(ctx -> {
                                    int have = Tokens.count(ctx.getSource().getPlayerOrThrow());
                                    ctx.getSource().sendFeedback(() -> Text.literal("You have " + have + " Psycho Token" + (have == 1 ? "" : "s") + ".").formatted(Formatting.GREEN), false);
                                    return have;
                                }))
                        .then(CommandManager.literal("give").requires(s -> s.hasPermissionLevel(2))
                                .then(CommandManager.argument("player", EntityArgumentType.player())
                                        .then(CommandManager.argument("amount", IntegerArgumentType.integer(1, 640))
                                                .executes(ctx -> {
                                                    ServerPlayerEntity p = EntityArgumentType.getPlayer(ctx, "player");
                                                    int n = IntegerArgumentType.getInteger(ctx, "amount");
                                                    Tokens.give(p, n);
                                                    ctx.getSource().sendFeedback(() -> Text.literal("Gave " + n + " Psycho Token" + (n == 1 ? "" : "s") + " to " + p.getName().getString()), true);
                                                    return n;
                                                }))))
                        .then(giveWarp("givedeath", Warp.Kind.DEATH))
                        .then(giveWarp("givehome", Warp.Kind.HOME))
                        .then(giveWarp("giveportal", Warp.Kind.PORTAL))
                        .then(giveWarp("givesummon", Warp.Kind.SUMMON))
                        .then(CommandManager.literal("givenote").requires(s -> s.hasPermissionLevel(2))
                                .then(CommandManager.argument("player", EntityArgumentType.player())
                                        .then(CommandManager.argument("amount", IntegerArgumentType.integer(1, 16))
                                                .executes(ctx -> {
                                                    ServerPlayerEntity p = EntityArgumentType.getPlayer(ctx, "player");
                                                    int n = IntegerArgumentType.getInteger(ctx, "amount");
                                                    for (int i = 0; i < n; i++) {
                                                        p.getInventory().offerOrDrop(DeathNote.create(1));
                                                    }
                                                    ctx.getSource().sendFeedback(() -> Text.literal("Gave " + n + " Psycho Death Note to " + p.getName().getString()), true);
                                                    return n;
                                                }))))
                        .then(CommandManager.literal("yes").executes(ctx -> Summons.answer(ctx.getSource().getPlayerOrThrow(), true) ? 1 : 0))
                        .then(CommandManager.literal("no").executes(ctx -> Summons.answer(ctx.getSource().getPlayerOrThrow(), false) ? 1 : 0))
                        // The name from before there were two warps; older launchers still use it.
                        .then(giveWarp("givewarp", Warp.Kind.DEATH))
                        .then(zavi.psychotokens.pets.PetCommands.pets())
                        .then(zavi.psychotokens.pets.PetCommands.giveCapsule())
                        .then(CommandManager.literal("invade").requires(s -> s.hasPermissionLevel(2))
                                .executes(ctx -> invade(ctx.getSource(), ctx.getSource().getPlayerOrThrow()))
                                .then(CommandManager.argument("player", EntityArgumentType.player())
                                        .executes(ctx -> invade(ctx.getSource(), EntityArgumentType.getPlayer(ctx, "player")))))
                        .then(CommandManager.literal("debug").requires(s -> s.hasPermissionLevel(2))
                                .executes(ctx -> {
                                    ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                                    boolean on = watching.add(p.getUuid());
                                    if (!on) {
                                        watching.remove(p.getUuid());
                                    }
                                    ctx.getSource().sendFeedback(() -> Text.literal(on
                                            ? "Psycho Tokens debug ON (drop chance " + percent(config.dropChance) + "%). Kill something nearby and each death will say why it did or did not drop a token. Run it again to turn it off."
                                            : "Psycho Tokens debug off."), false);
                                    return 1;
                                }))
                        .then(CommandManager.literal("reload").requires(s -> s.hasPermissionLevel(2))
                                .executes(ctx -> {
                                    config = Config.load();
                                    ctx.getSource().sendFeedback(() -> Text.literal("Psycho Tokens settings reloaded: drop chance "
                                            + Math.round(config.dropChance * 1000) / 10.0 + "%, " + config.shop.size() + " shop offers."), true);
                                    return 1;
                                }))));
    }

    private static int invade(net.minecraft.server.command.ServerCommandSource source, ServerPlayerEntity player) {
        if (!Invasions.start(player)) {
            source.sendError(Text.literal("The Psychos cannot visit " + player.getName().getString() + " just now (they are already there, or the player is dead or a spectator)."));
            return 0;
        }
        source.sendFeedback(() -> Text.literal("The Psychos are visiting " + player.getName().getString() + "."), true);
        return 1;
    }

    /** Operators watching why kills do or do not drop tokens (/psychotokens debug). */
    private static final java.util.Set<java.util.UUID> watching = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * The player a kill counts for. Usually whoever dealt the last blow;
     * failing that, the player who last hurt it, which is how the game
     * itself decides on experience and player-only loot. That covers a mob
     * finished off by fire, a fall, a pet or a spell that names no attacker.
     */
    static ServerPlayerEntity killerOf(LivingEntity entity, net.minecraft.entity.damage.DamageSource source) {
        if (source.getAttacker() instanceof ServerPlayerEntity player) {
            return player;
        }
        if (source.getSource() instanceof ServerPlayerEntity player) {
            return player;
        }
        return entity.getPrimeAdversary() instanceof ServerPlayerEntity player ? player : null;
    }

    /** Whether a list from the settings names this kind of mob, by its mod ("tensura") or in full ("tensura:goblin"). */
    static boolean listed(java.util.List<String> list, LivingEntity entity) {
        net.minecraft.util.Identifier id = net.minecraft.registry.Registries.ENTITY_TYPE.getId(entity.getType());
        for (String entry : list) {
            String e = entry == null ? "" : entry.trim().toLowerCase(java.util.Locale.ROOT);
            if (!e.isEmpty() && (e.equals(id.getNamespace()) || e.equals(id.toString()))) {
                return true;
            }
        }
        return false;
    }

    /** A mob that belongs to somebody (a pet, a subordinate) is never a monster to farm. */
    static boolean isTamed(LivingEntity entity) {
        return entity instanceof net.minecraft.entity.Tameable pet && pet.getOwnerUuid() != null;
    }

    /**
     * Whether something counts as a monster: the game's own, those other
     * mods file under the same heading, and the mobs of the mods named in
     * the settings (alsoDropFrom).
     */
    static boolean isMonster(LivingEntity entity, Config c) {
        if (isTamed(entity)) {
            return false;
        }
        return entity instanceof Monster || entity.getType().getSpawnGroup() == net.minecraft.entity.SpawnGroup.MONSTER
                || (entity instanceof net.minecraft.entity.mob.MobEntity && listed(c.alsoDropFrom, entity));
    }

    /** Something died: a monster killed by a player may drop a token; a boss always does. Returns how many dropped. */
    public static int onDeath(LivingEntity entity, net.minecraft.entity.damage.DamageSource source) {
        if (entity.getWorld().isClient() || entity instanceof ServerPlayerEntity) {
            return 0;
        }
        Config c = config;
        ServerPlayerEntity killer = killerOf(entity, source);
        boolean boss = !isTamed(entity) && (isBoss(entity) || listed(c.bossMobs, entity)), monster = isMonster(entity, c);
        double chance = dropChance(c, entity.getWorld().getRegistryKey().getValue());
        int tokens = 0;
        String why;
        if (killer == null) {
            why = "no player is credited with the kill (cause: " + source.getName() + ")";
        } else if (boss) {
            tokens = c.bossTokens;
            why = "a boss, killed by " + killer.getGameProfile().getName();
        } else if (!monster) {
            why = isTamed(entity) ? "it belongs to somebody (tamed)"
                    : "not counted as a monster (" + net.minecraft.registry.Registries.ENTITY_TYPE.getId(entity.getType()) + ", filed under "
                    + entity.getType().getSpawnGroup().getName() + "); add it to alsoDropFrom in the settings to change that";
        } else if (entity.getRandom().nextDouble() < chance) {
            tokens = 1;
            why = "killed by " + killer.getGameProfile().getName() + ", chance " + percent(chance) + "%";
        } else {
            why = "killed by " + killer.getGameProfile().getName() + ", but the " + percent(chance) + "% chance did not come up";
        }
        boolean dropped = tokens > 0 && entity.dropStack(Tokens.create(tokens)) != null;
        if (dropped && c.announceDrops) {
            killer.sendMessage(Text.literal("✦ " + (tokens == 1 ? "A Psycho Token" : tokens + " Psycho Tokens") + " dropped!").formatted(Formatting.GREEN), false);
        }
        if (!watching.isEmpty() && entity.getServer() != null) {
            String line = "[Psycho] " + entity.getType().getName().getString() + " died: " + why + " → "
                    + (tokens <= 0 ? "nothing" : dropped ? tokens + " token" + (tokens == 1 ? "" : "s") : "the drop was stopped (another mod, or the mob drops no loot)");
            for (java.util.UUID id : watching) {
                ServerPlayerEntity op = entity.getServer().getPlayerManager().getPlayer(id);
                if (op != null && op.getWorld() == entity.getWorld() && op.squaredDistanceTo(entity) < 64 * 64) {
                    op.sendMessage(Text.literal(line).formatted(Formatting.GRAY), false);
                }
            }
        }
        return dropped ? tokens : 0;
    }

    /** The chance of a token from a monster killed in a dimension: the one set for it (dropChanceIn), else the usual. */
    public static double dropChance(Config c, net.minecraft.util.Identifier dimension) {
        for (java.util.Map.Entry<String, Double> e : c.dropChanceIn.entrySet()) {
            if (e.getKey() != null && e.getValue() != null && e.getKey().trim().equalsIgnoreCase(dimension.toString())) {
                return e.getValue();
            }
        }
        return c.dropChance;
    }

    private static double percent(double chance) {
        return Math.round(chance * 1000) / 10.0;
    }

    private static boolean isBoss(LivingEntity entity) {
        return entity instanceof WitherEntity || entity instanceof EnderDragonEntity || entity instanceof WardenEntity || entity instanceof ElderGuardianEntity;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.server.command.ServerCommandSource> giveWarp(String name, Warp.Kind kind) {
        return CommandManager.literal(name).requires(s -> s.hasPermissionLevel(2))
                .then(CommandManager.argument("player", EntityArgumentType.player())
                        .then(CommandManager.argument("amount", IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> {
                                    ServerPlayerEntity p = EntityArgumentType.getPlayer(ctx, "player");
                                    int n = IntegerArgumentType.getInteger(ctx, "amount");
                                    p.getInventory().offerOrDrop(Warp.create(kind, n));
                                    ctx.getSource().sendFeedback(() -> Text.literal("Gave " + n + " " + kind.title + " to " + p.getName().getString()), true);
                                    return n;
                                })));
    }

    /** How long after using a warp another cannot be used, so holding the button down does not burn through a stack. */
    public static final int USE_GAP_TICKS = 30;

    /**
     * A warp was right-clicked. Psycho Home, Portal and Summon have nothing
     * to choose, so they act at once. Psycho Death opens the list of death
     * points to pick from. Returns whether a warp was used up.
     */
    public static boolean useWarp(ServerPlayerEntity player, Warp.Kind kind) {
        var cooldowns = player.getItemCooldownManager();
        if (cooldowns.isCoolingDown(net.minecraft.item.Items.ECHO_SHARD)) {
            return false;
        }
        if (kind == Warp.Kind.DEATH) {
            java.util.List<Deaths.Point> points = Deaths.list(player);
            player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                    (syncId, inventory, p) -> new DeathHandler(syncId, inventory, points), Text.literal("Psycho Death: which death point?")));
            return false;
        }
        boolean used = switch (kind) {
            case HOME -> Warp.toHome(player);
            case PORTAL -> Portals.open(player);
            case SUMMON -> Summons.cast(player, Summons.others(player)) > 0;
            default -> false;
        };
        // Also after a refusal, so the reason is not repeated down the chat while the button is held.
        cooldowns.set(net.minecraft.item.Items.ECHO_SHARD, used ? USE_GAP_TICKS : 10);
        return used;
    }

    public static void openShop(ServerPlayerEntity player) {
        Config c = config;
        player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                (syncId, inventory, p) -> new ShopHandler(syncId, inventory, c), Text.literal(c.shopTitle)));
    }
}
