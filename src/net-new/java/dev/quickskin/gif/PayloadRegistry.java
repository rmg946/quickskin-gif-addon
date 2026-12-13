package dev.quickskin.gif;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/** Minecraft 26.1 and newer: serverboundPlay / clientboundPlay. */
final class PayloadRegistry {
    private PayloadRegistry() {}

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(GifChunk.TYPE, GifChunk.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GifChunk.TYPE, GifChunk.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GifClear.TYPE, GifClear.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GifClear.TYPE, GifClear.CODEC);
    }
}
