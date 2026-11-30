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
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(source.getAttacker() instanceof ServerPlayerEntity killer) || entity.getWorld().isClient()) {
                return;
            }
            Config c = config;
            int tokens = 0;
            if (isBoss(entity)) {
                tokens = c.bossTokens;
            } else if (entity instanceof Monster && entity.getRandom().nextDouble() < c.dropChance) {
                tokens = 1;
            }
            if (tokens <= 0) {
                return;
            }
            entity.dropStack(Tokens.create(tokens));
            if (c.announceDrops) {
                killer.sendMessage(Text.literal("✦ " + (tokens == 1 ? "A Psycho Token" : tokens + " Psycho Tokens") + " dropped!").formatted(Formatting.GREEN), false);
            }
        });

        // Using a token (right-click with it in hand) opens the shop; using
        // a Psycho Warp opens the list of places to go.
        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack held = player.getStackInHand(hand);
            boolean token = Tokens.isToken(held), warp = Warp.isWarp(held);
            if (!token && !warp) {
                return TypedActionResult.pass(held);
            }
            if (!world.isClient() && player instanceof ServerPlayerEntity sp) {
                if (token) {
                    openShop(sp);
                } else {
                    openWarp(sp);
                }
            }
            return TypedActionResult.success(held);
        });

        // Nothing hurts a player in the three seconds after a warp.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !(entity instanceof ServerPlayerEntity sp && Warp.isSafe(sp)));

        // A token on the ground gets a rainbow beam.
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> Beams.track(entity));
        ServerTickEvents.END_SERVER_TICK.register(Beams::tick);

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
                        .then(CommandManager.literal("givewarp").requires(s -> s.hasPermissionLevel(2))
                                .then(CommandManager.argument("player", EntityArgumentType.player())
                                        .then(CommandManager.argument("amount", IntegerArgumentType.integer(1, 64))
                                                .executes(ctx -> {
                                                    ServerPlayerEntity p = EntityArgumentType.getPlayer(ctx, "player");
                                                    int n = IntegerArgumentType.getInteger(ctx, "amount");
                                                    p.getInventory().offerOrDrop(Warp.create(n));
                                                    ctx.getSource().sendFeedback(() -> Text.literal("Gave " + n + " Psycho Warp" + (n == 1 ? "" : "s") + " to " + p.getName().getString()), true);
                                                    return n;
                                                }))))
                        .then(CommandManager.literal("reload").requires(s -> s.hasPermissionLevel(2))
                                .executes(ctx -> {
                                    config = Config.load();
                                    ctx.getSource().sendFeedback(() -> Text.literal("Psycho Tokens settings reloaded: drop chance "
                                            + Math.round(config.dropChance * 1000) / 10.0 + "%, " + config.shop.size() + " shop offers."), true);
                                    return 1;
                                }))));
    }

    private static boolean isBoss(LivingEntity entity) {
        return entity instanceof WitherEntity || entity instanceof EnderDragonEntity || entity instanceof WardenEntity || entity instanceof ElderGuardianEntity;
    }

    public static void openWarp(ServerPlayerEntity player) {
        java.util.List<ServerPlayerEntity> others = new java.util.ArrayList<>();
        if (player.getServer() != null) {
            for (ServerPlayerEntity other : player.getServer().getPlayerManager().getPlayerList()) {
                if (other != player && !other.isSpectator()) {
                    others.add(other);
                }
            }
        }
        player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                (syncId, inventory, p) -> new WarpHandler(syncId, inventory, others), Text.literal("Psycho Warp: where to?")));
    }

    public static void openShop(ServerPlayerEntity player) {
        Config c = config;
        player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                (syncId, inventory, p) -> new ShopHandler(syncId, inventory, c), Text.literal(c.shopTitle)));
    }
}
