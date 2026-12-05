package zavi.psychotokens.pets;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/** The pet commands, and what is said in chat about pets. */
public final class PetCommands {
    private PetCommands() {}

    /** "/psychotokens pets ...": the screen, or by hand for a game without the mod. */
    public static LiteralArgumentBuilder<ServerCommandSource> pets() {
        return CommandManager.literal("pets")
                .executes(ctx -> {
                    PetNet.open(ctx.getSource().getPlayerOrThrow());
                    return 1;
                })
                .then(CommandManager.literal("pull").executes(ctx -> pullInChat(ctx.getSource().getPlayerOrThrow(), 1))
                        .then(CommandManager.literal("ten").executes(ctx -> pullInChat(ctx.getSource().getPlayerOrThrow(), 10))))
                .then(CommandManager.literal("storage").executes(ctx -> {
                    PetStorageHandler.open(ctx.getSource().getPlayerOrThrow(), 0);
                    return 1;
                }))
                .then(CommandManager.literal("recall").requires(s -> s.hasPermissionLevel(2))
                        .then(CommandManager.argument("player", EntityArgumentType.player()).executes(ctx -> {
                            ServerPlayerEntity p = EntityArgumentType.getPlayer(ctx, "player");
                            if (!PetGraves.recall(p)) {
                                ctx.getSource().sendError(Text.literal(p.getName().getString() + "'s pet is not waiting at a grave."));
                                return 0;
                            }
                            ctx.getSource().sendFeedback(() -> Text.literal("Brought " + p.getName().getString() + "'s pet back from the grave and unlocked their pet storage."), true);
                            return 1;
                        })))
                .then(CommandManager.literal("away").executes(ctx -> choose(ctx.getSource().getPlayerOrThrow(), "")))
                .then(CommandManager.literal("choose").then(CommandManager.argument("pet", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            ServerPlayerEntity p = ctx.getSource().getPlayer();
                            if (p != null) {
                                PetBag.of(p).owned.keySet().forEach(builder::suggest);
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> choose(ctx.getSource().getPlayerOrThrow(), StringArgumentType.getString(ctx, "pet")))));
    }

    /** "/psychotokens givecapsule <player> <amount>", for operators. */
    public static LiteralArgumentBuilder<ServerCommandSource> giveCapsule() {
        return CommandManager.literal("givecapsule").requires(s -> s.hasPermissionLevel(2))
                .then(CommandManager.argument("player", EntityArgumentType.player())
                        .then(CommandManager.argument("amount", IntegerArgumentType.integer(1, 640))
                                .executes(ctx -> {
                                    ServerPlayerEntity p = EntityArgumentType.getPlayer(ctx, "player");
                                    int n = IntegerArgumentType.getInteger(ctx, "amount");
                                    for (int left = n; left > 0; left -= 64) {
                                        p.getInventory().offerOrDrop(PetGacha.capsule(Math.min(64, left)));
                                    }
                                    ctx.getSource().sendFeedback(() -> Text.literal("Gave " + n + " Psycho Pet Capsule to " + p.getName().getString()), true);
                                    return n;
                                })));
    }

    private static int choose(ServerPlayerEntity player, String which) {
        PetBag.Of bag = PetBag.of(player);
        if (bag.waiting()) {
            PetGraves.remind(player);
            return 0;
        }
        Pets.Pet pet = Pets.byId(which.toLowerCase(java.util.Locale.ROOT));
        if (!which.isEmpty() && (pet == null || !bag.owned.containsKey(pet.id()))) {
            player.sendMessage(Text.literal("You do not have a pet called that.").formatted(Formatting.RED), false);
            return 0;
        }
        bag.active = pet == null ? "" : pet.id();
        PetBag.changed(player);
        PetCompanions.refresh(player);
        player.sendMessage(pet == null ? Text.literal("Your pet has gone to rest.").formatted(Formatting.GRAY)
                : Text.literal(pet.name() + " is with you now.").formatted(pet.rarity().colour), false);
        return 1;
    }

    /** Pulls without the screen: the results are read out in chat. */
    public static int pullInChat(ServerPlayerEntity player, int pulls) {
        if (!PetGacha.pay(player, pulls)) {
            player.sendMessage(Text.literal("You need " + pulls * zavi.psychotokens.PsychoTokens.config().gachaPrice + " Psycho Tokens (or " + pulls
                    + (pulls == 1 ? " Psycho Pet Capsule" : " Psycho Pet Capsules") + ") for that.").formatted(Formatting.RED), false);
            return 0;
        }
        List<PetGacha.Pull> got = PetGacha.roll(player, pulls, player.getRandom());
        PetCompanions.refresh(player);
        for (PetGacha.Pull pull : got) {
            player.sendMessage(Text.literal("✦ ").formatted(Formatting.LIGHT_PURPLE).append(PetGacha.describe(pull)), false);
        }
        PetCompanions.sound(player, "gacha." + soundFor(best(got).rarity()), 0.9f, 1f);
        announce(player, got);
        return got.size();
    }

    static Pets.Pet best(List<PetGacha.Pull> pulls) {
        Pets.Pet best = pulls.get(0).pet();
        for (PetGacha.Pull pull : pulls) {
            if (pull.pet().rarity().stars > best.rarity().stars) {
                best = pull.pet();
            }
        }
        return best;
    }

    static String soundFor(Pets.Rarity rarity) {
        return switch (rarity) {
            case COMMON -> "common";
            case RARE -> "rare";
            case EPIC -> "epic";
            default -> "legendary";
        };
    }

    /** Tells everyone when somebody pulls something really rare. */
    static void announce(ServerPlayerEntity player, List<PetGacha.Pull> pulls) {
        for (PetGacha.Pull pull : pulls) {
            Pets.Pet pet = pull.pet();
            if (pet.rarity().stars >= Pets.Rarity.LEGENDARY.stars) {
                player.getServer().getPlayerManager().broadcast(Text.literal("✦ ").formatted(pet.rarity().colour).append(player.getDisplayName())
                        .append(Text.literal(" pulled " + pet.rarity().starString() + " " + pet.name() + " (" + pet.rarity().title + ") from the pet gacha!").formatted(pet.rarity().colour)), false);
            }
        }
    }

    /** For a player without the mod's screen: what they have, in chat. */
    static void chatSummary(ServerPlayerEntity player) {
        PetBag.Of bag = PetBag.of(player);
        player.sendMessage(Text.literal("Psycho Pets: you have " + bag.owned.size() + " of " + Pets.all().size() + ". Storage level " + bag.level + " (" + bag.capacity() + " slots).").formatted(Formatting.LIGHT_PURPLE), false);
        if (bag.waiting()) {
            PetGraves.remind(player);
        }
        player.sendMessage(Text.literal("/psychotokens pets pull, pull ten, choose <pet>, away, storage").formatted(Formatting.GRAY), false);
    }
}
