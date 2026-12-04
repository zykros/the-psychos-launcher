package zavi.skillextras;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What the server and a player's game say to each other during a possession battle. */
public final class DuelNet {
    private DuelNet() {}

    /** Server to player: how the battle stands. "end" is a PossessionDuel.End by its place; 0 is "still going". */
    public record State(int mobId, Component mobName, float will, float foeWill, int chance, int seconds, int turns, Component first, Component second,
                        int end) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(SkillExtras.id("duel_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, s) -> {
            buf.writeVarInt(s.mobId);
            ComponentSerialization.STREAM_CODEC.encode(buf, s.mobName);
            buf.writeFloat(s.will);
            buf.writeFloat(s.foeWill);
            buf.writeVarInt(s.chance);
            buf.writeVarInt(s.seconds);
            buf.writeVarInt(s.turns);
            ComponentSerialization.STREAM_CODEC.encode(buf, s.first);
            ComponentSerialization.STREAM_CODEC.encode(buf, s.second);
            buf.writeVarInt(s.end);
        }, buf -> new State(buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readFloat(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt()));

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    /** Player to server: the move chosen, a PossessionDuel.Move by its place. */
    public record Act(int move) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(SkillExtras.id("duel_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.of((buf, a) -> buf.writeVarInt(a.move), buf -> new Act(buf.readVarInt()));

        @Override
        public Type<Act> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(State.TYPE, State.CODEC);
        PayloadTypeRegistry.playC2S().register(Act.TYPE, Act.CODEC);
    }
}
