package dev.quickskin.gif;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/** Minecraft 1.21.11: Fabric API still names the registries playC2S / playS2C. */
final class PayloadRegistry {
    private PayloadRegistry() {}

    static void register() {
        PayloadTypeRegistry.playC2S().register(GifChunk.TYPE, GifChunk.CODEC);
        PayloadTypeRegistry.playS2C().register(GifChunk.TYPE, GifChunk.CODEC);
        PayloadTypeRegistry.playC2S().register(GifClear.TYPE, GifClear.CODEC);
        PayloadTypeRegistry.playS2C().register(GifClear.TYPE, GifClear.CODEC);
    }
}
