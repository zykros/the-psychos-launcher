package zavi.psychotokens;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * Never actually sent. A player's game that has this mod says it can
 * receive this, which is how the server knows that player draws the token
 * beam by itself and needs no particles sent.
 */
public record BeamPayload() implements CustomPayload {
    public static final BeamPayload INSTANCE = new BeamPayload();
    public static final CustomPayload.Id<BeamPayload> ID = new CustomPayload.Id<>(Identifier.of("psychotokens", "beam"));
    public static final PacketCodec<RegistryByteBuf, BeamPayload> CODEC = PacketCodec.unit(INSTANCE);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
