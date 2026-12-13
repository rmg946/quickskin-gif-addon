package dev.quickskin.gif;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.UUID;

/**
 * One chunk of a player's GIF. Sent to the server by the owner (the server ignores owner and uses the
 * sender), then relayed to the other players with the owner filled in.
 */
public record GifChunk(UUID owner, int index, int total, byte[] data) implements CustomPacketPayload {
    public static final Type<GifChunk> TYPE = new Type<>(Identifier.fromNamespaceAndPath("quickskin_gif", "chunk"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GifChunk> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, GifChunk::owner,
            ByteBufCodecs.VAR_INT, GifChunk::index,
            ByteBufCodecs.VAR_INT, GifChunk::total,
            ByteBufCodecs.byteArray(GifTransfer.CHUNK_BYTES), GifChunk::data,
            GifChunk::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
