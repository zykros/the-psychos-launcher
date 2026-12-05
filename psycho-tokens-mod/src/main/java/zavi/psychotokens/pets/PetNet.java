package zavi.psychotokens.pets;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import zavi.psychotokens.PsychoTokens;
import zavi.psychotokens.Tokens;

import java.util.List;

/**
 * What passes between the server and the pet screen in a player's game
 * (the gacha and the collection). The screen only ever asks; everything is
 * decided, paid for and checked here on the server.
 */
public final class PetNet {
    // What the screen can ask for.
    public static final int OPEN = 0, PULL_ONE = 1, PULL_TEN = 2, CHOOSE = 3, TOGGLE_PICKUP = 4, STORAGE = 5;

    /** From the player's game: a request and, for choosing a pet, which one ("" puts the pet away). */
    public record Ask(int what, String which) implements CustomPayload {
        public static final Id<Ask> ID = new Id<>(Identifier.of("psychotokens", "pet_ask"));
        public static final PacketCodec<RegistryByteBuf, Ask> CODEC = PacketCodec.tuple(PacketCodecs.VAR_INT, Ask::what, PacketCodecs.STRING, Ask::which, Ask::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    /** To the player's game: everything the screen shows, as JSON text, and what a pull just gave. */
    public record Tell(String json) implements CustomPayload {
        public static final Id<Tell> ID = new Id<>(Identifier.of("psychotokens", "pet_tell"));
        public static final PacketCodec<RegistryByteBuf, Tell> CODEC = PacketCodec.tuple(PacketCodecs.STRING, Tell::json, Tell::new);

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    private PetNet() {}

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Ask.ID, Ask.CODEC);
        PayloadTypeRegistry.playS2C().register(Tell.ID, Tell.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Ask.ID, (ask, context) -> context.server().execute(() -> handle(context.player(), ask)));
    }

    /** Whether this player's game has the pet screen. */
    public static boolean hasScreen(ServerPlayerEntity player) {
        return ServerPlayNetworking.canSend(player, Tell.ID);
    }

    /** Opens the pet screen for a player (or, without the mod, tells them in chat what they have). */
    public static void open(ServerPlayerEntity player) {
        if (hasScreen(player)) {
            tell(player, true, null, null);
        } else {
            PetCommands.chatSummary(player);
        }
    }

    static void handle(ServerPlayerEntity player, Ask ask) {
        PetBag.Of bag = PetBag.of(player);
        switch (ask.what()) {
            case OPEN -> tell(player, true, null, null);
            case PULL_ONE, PULL_TEN -> {
                int pulls = ask.what() == PULL_TEN ? 10 : 1;
                if (!PetGacha.pay(player, pulls)) {
                    tell(player, false, null, "You need " + pulls * PsychoTokens.config().gachaPrice + " Psycho Tokens (or " + pulls + (pulls == 1 ? " capsule" : " capsules") + ") for that.");
                    return;
                }
                List<PetGacha.Pull> got = PetGacha.roll(player, pulls, player.getRandom());
                PetCompanions.refresh(player);
                PetCommands.announce(player, got);
                tell(player, false, got, null);
            }
            case CHOOSE -> {
                String which = ask.which() == null ? "" : ask.which();
                if (bag.waiting()) {
                    tell(player, false, null, PetGraves.locked(bag));
                    return;
                }
                if (which.isEmpty() || (bag.owned.containsKey(which) && Pets.byId(which) != null)) {
                    bag.active = which;
                    PetBag.changed(player);
                    PetCompanions.refresh(player);
                }
                tell(player, false, null, null);
            }
            case TOGGLE_PICKUP -> {
                bag.pickup = !bag.pickup;
                PetBag.changed(player);
                tell(player, false, null, null);
            }
            case STORAGE -> {
                if (bag.waiting()) {
                    tell(player, false, null, PetGraves.locked(bag));
                } else {
                    PetStorageHandler.open(player, 0);
                }
            }
            default -> {}
        }
    }

    /** Sends the screen its numbers, and the results of a pull if there was one. */
    static void tell(ServerPlayerEntity player, boolean open, List<PetGacha.Pull> pulls, String problem) {
        if (!hasScreen(player)) {
            return;
        }
        PetBag.Of bag = PetBag.of(player);
        JsonObject o = new JsonObject();
        o.addProperty("open", open);
        o.addProperty("tokens", Tokens.count(player));
        o.addProperty("capsules", PetGacha.capsules(player));
        o.addProperty("price", PsychoTokens.config().gachaPrice);
        o.addProperty("active", bag.active);
        o.addProperty("pickup", bag.pickup);
        o.addProperty("level", bag.level);
        o.addProperty("progress", bag.progress);
        o.addProperty("needed", bag.needed());
        o.addProperty("capacity", bag.capacity());
        o.addProperty("used", bag.used());
        o.addProperty("waiting", bag.waiting() ? PetGraves.where(bag) : "");
        o.addProperty("pity", PetGacha.PITY - bag.sinceBest);
        zavi.psychotokens.Config c = PsychoTokens.config();
        JsonArray odds = new JsonArray(); // common, rare, epic, legendary, mythic
        odds.add(1 - c.petChanceRare - c.petChanceEpic - c.petChanceLegendary - c.petChanceMythic);
        odds.add(c.petChanceRare);
        odds.add(c.petChanceEpic);
        odds.add(c.petChanceLegendary);
        odds.add(c.petChanceMythic);
        o.add("odds", odds);
        JsonObject owned = new JsonObject();
        bag.owned.forEach(owned::addProperty);
        o.add("owned", owned);
        if (pulls != null) {
            JsonArray results = new JsonArray();
            for (PetGacha.Pull pull : pulls) {
                JsonObject r = new JsonObject();
                r.addProperty("id", pull.pet().id());
                r.addProperty("isNew", pull.isNew());
                r.addProperty("gain", pull.storageGain());
                results.add(r);
            }
            o.add("pulls", results);
        }
        if (problem != null) {
            o.addProperty("problem", problem);
        }
        ServerPlayNetworking.send(player, new Tell(o.toString()));
    }
}
