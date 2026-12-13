package dev.quickskin.gif;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.UUID;

/** The owner no longer wears a GIF skin. Same direction rules as {@link GifChunk}. */
public record GifClear(UUID owner) implements CustomPacketPayload {
    public static final Type<GifClear> TYPE = new Type<>(Identifier.fromNamespaceAndPath("quickskin_gif", "clear"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GifClear> CODEC =
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, GifClear::owner, GifClear::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
