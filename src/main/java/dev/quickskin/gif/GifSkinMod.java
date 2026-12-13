package dev.quickskin.gif;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Common side: registers the packets and, on a server, relays each player's GIF to the other players that
 * have this addon. The server keeps one GIF (at most 1 MiB) per online player, in memory only.
 * No client class is used here: a dedicated server loads this class too.
 */
public final class GifSkinMod implements ModInitializer {
    // shortcut: a player may finish at most one upload per 2 s, a flat limit instead of a token bucket.
    private static final long MIN_UPLOAD_INTERVAL_MS = 2_000;

    private static final Map<UUID, byte[]> STORED = new ConcurrentHashMap<>();
    private static final Map<UUID, GifTransfer.Assembler> UPLOADS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_UPLOAD = new ConcurrentHashMap<>();

    @Override
    public void onInitialize() {
        PayloadRegistry.register(); // the registry names depend on the Minecraft version, see src/net-*

        ServerPlayNetworking.registerGlobalReceiver(GifChunk.TYPE,
                (chunk, ctx) -> onChunk(ctx.player(), ctx.server(), chunk));
        ServerPlayNetworking.registerGlobalReceiver(GifClear.TYPE,
                (clear, ctx) -> onClear(ctx.player(), ctx.server()));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer joined = handler.getPlayer();
            STORED.forEach((owner, bytes) -> {
                if (!owner.equals(joined.getUUID())) send(joined, owner, bytes);
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUUID();
            UPLOADS.remove(id);
            LAST_UPLOAD.remove(id);
            if (STORED.remove(id) != null) broadcastClear(server, id, null);
        });
    }

    private static void onChunk(ServerPlayer player, MinecraftServer server, GifChunk chunk) {
        UUID id = player.getUUID(); // never the owner field: a player can only upload for themselves
        GifTransfer.Assembler assembler = UPLOADS.computeIfAbsent(id, k -> new GifTransfer.Assembler());
        byte[] done;
        try {
            done = assembler.accept(chunk.index(), chunk.total(), chunk.data());
        } catch (IllegalArgumentException bad) {
            UPLOADS.remove(id);
            return;
        }
        if (done == null) return;
        UPLOADS.remove(id);
        long now = System.currentTimeMillis();
        Long last = LAST_UPLOAD.put(id, now);
        if (last != null && now - last < MIN_UPLOAD_INTERVAL_MS) return;
        STORED.put(id, done);
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other != player) send(other, id, done);
        }
    }

    private static void onClear(ServerPlayer player, MinecraftServer server) {
        UUID id = player.getUUID();
        UPLOADS.remove(id);
        if (STORED.remove(id) != null) broadcastClear(server, id, player);
    }

    private static void broadcastClear(MinecraftServer server, UUID owner, ServerPlayer except) {
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other != except && ServerPlayNetworking.canSend(other, GifClear.TYPE)) {
                ServerPlayNetworking.send(other, new GifClear(owner));
            }
        }
    }

    private static void send(ServerPlayer to, UUID owner, byte[] gif) {
        if (!ServerPlayNetworking.canSend(to, GifChunk.TYPE)) return; // this player has no addon
        List<byte[]> parts = GifTransfer.split(gif);
        for (int i = 0; i < parts.size(); i++) {
            ServerPlayNetworking.send(to, new GifChunk(owner, i, parts.size(), parts.get(i)));
        }
    }
}
