package zavi.livingarmor.net;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.legion.Legion;

/**
 * What a player's game and the server say to each other. A game only
 * ever asks: it names slots, constructs and choices, and the server
 * decides (see Legion, Orders, Links).
 */
public final class Net {
    private Net() {}

    /** Player to server: raise a construct from these six inventory slots (helmet, chestplate, leggings, boots, weapon, off hand; -1 for none). */
    public record Raise(int[] slots) implements CustomPacketPayload {
        public static final Type<Raise> TYPE = new Type<>(LivingArmor.id("raise"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Raise> CODEC = StreamCodec.of((buf, r) -> {
            for (int i = 0; i < 6; i++) {
                buf.writeVarInt(i < r.slots.length ? r.slots[i] + 1 : 0);
            }
        }, buf -> {
            int[] slots = new int[6];
            for (int i = 0; i < 6; i++) {
                slots[i] = buf.readVarInt() - 1;
            }
            return new Raise(slots);
        });

        @Override
        public Type<Raise> type() {
            return TYPE;
        }
    }

    /** Server to player, on joining: the server's settings, so the screens reckon with the same numbers. */
    public record Settings(String json) implements CustomPacketPayload {
        public static final Type<Settings> TYPE = new Type<>(LivingArmor.id("settings"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Settings> CODEC = StreamCodec.of((buf, s) -> buf.writeUtf(s.json, 262144), buf -> new Settings(buf.readUtf(262144)));

        @Override
        public Type<Settings> type() {
            return TYPE;
        }
    }

    /** Sends to a player whose game has the mod; says nothing to one that does not (or to a stand-in in a test). */
    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, payload.type())) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Settings.TYPE, Settings.CODEC);
        PayloadTypeRegistry.playC2S().register(Raise.TYPE, Raise.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Raise.TYPE, (payload, context) -> context.server().execute(() -> {
            ServerPlayer player = context.player();
            Legion.Raised answer = Legion.raise(player, payload.slots());
            player.displayClientMessage(answer.say(), true);
        }));
    }
}
