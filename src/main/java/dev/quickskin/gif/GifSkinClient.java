package dev.quickskin.gif;

import com.mojang.blaze3d.platform.NativeImage;
import com.quickskin.mod.client.compat.CpmModelWorkflow;
import com.quickskin.mod.client.gui.util.SkinImporter;
import com.quickskin.mod.client.services.LocalAssetManager;
import com.quickskin.mod.client.services.PlayerAppearanceService;
import com.quickskin.mod.common.data.AssetMetadata;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A GIF imported in Quick Skin's menu becomes a normal skin tile (its first frame, imported by Quick Skin
 * itself). The GIF is kept in config/quickskin-gif/HASH.gif, and wherever Quick Skin asks for that skin's
 * texture (list, preview, the player) it gets an animated texture instead. The skin is worn right after the
 * import through Quick Skin's own apply, so the server gets the skin change. When the server also runs this
 * addon, the GIF itself is sent too (GifChunk) and every player with the addon sees the animation.
 */
public final class GifSkinClient implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("quickskin_gif");
    private static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("quickskin-gif");
    private static final Pattern SAFE = Pattern.compile("[\\w-]{1,128}");
    // shortcut: 16 animated skins kept at once, raise it if someone has more.
    private static final int MAX_GIFS = 16;

    private static final class Active {
        final Identifier id;
        final List<GifFrames.Frame> frames;
        final DynamicTexture texture =
                new DynamicTexture(() -> "quickskin_gif", new NativeImage(GifFrames.SIZE, GifFrames.SIZE, false));
        final long start = System.currentTimeMillis();
        int shown = -1;

        Active(String path, List<GifFrames.Frame> frames) {
            this.id = Identifier.fromNamespaceAndPath("quickskin_gif", path);
            this.frames = frames;
        }
    }

    private static final Map<String, Active> ACTIVE = new ConcurrentHashMap<>();

    // Other players' GIFs, received from the server. shortcut: a clear arriving while a GIF is still being
    // decoded is not tracked, so that GIF can show until the owner's next change.
    private static final int MAX_REMOTE = 32;
    private static final Map<UUID, Active> REMOTE = new ConcurrentHashMap<>();
    private static final Map<UUID, GifTransfer.Assembler> INCOMING = new ConcurrentHashMap<>();
    /** Hash of the GIF this client last announced on the current connection, null for none. */
    private static String shared;
    private static int ticks;

    /** Animated texture for the skin with this Quick Skin hash, or null when it is not a GIF skin. */
    public static Identifier textureFor(String hash) {
        Active a = hash == null ? null : ACTIVE.get(hash);
        return a == null ? null : a.id;
    }

    /** Animated texture of another player's shared GIF, or null. */
    public static Identifier remoteTexture(UUID player) {
        Active a = player == null ? null : REMOTE.get(player);
        return a == null ? null : a.id;
    }

    public static boolean isGif(Path p) {
        return p != null && p.getFileName() != null
                && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gif");
    }

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            ACTIVE.values().forEach(GifSkinClient::tick);
            REMOTE.values().forEach(GifSkinClient::tick);
            if (++ticks % 20 == 0) syncOwn(mc);
        });
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> CompletableFuture.runAsync(GifSkinClient::preload));

        ClientPlayNetworking.registerGlobalReceiver(GifChunk.TYPE, (chunk, ctx) -> onRemoteChunk(chunk));
        ClientPlayNetworking.registerGlobalReceiver(GifClear.TYPE, (clear, ctx) -> dropRemote(clear.owner()));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> shared = null);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> {
            shared = null;
            INCOMING.clear();
            new java.util.ArrayList<>(REMOTE.keySet()).forEach(GifSkinClient::dropRemote);
        }));
    }

    /**
     * Once a second: if the skin worn now is one of our GIFs and the server has not been told, send it; if a
     * GIF was announced and another skin is worn now, tell the server to drop it.
     */
    private static void syncOwn(Minecraft mc) {
        if (mc.player == null || !ClientPlayNetworking.canSend(GifChunk.TYPE)) return; // server without the addon
        var look = PlayerAppearanceService.getInstance().getAppearance(mc.player.getUUID());
        String skinId = look == null ? null : look.getSkinId();
        String hash = skinId != null && skinId.startsWith("local_skin:") ? skinId.substring("local_skin:".length()) : null;
        if (hash != null && !ACTIVE.containsKey(hash)) hash = null;
        if (Objects.equals(hash, shared)) return;
        shared = hash;
        if (hash == null) {
            ClientPlayNetworking.send(new GifClear(mc.player.getUUID()));
        } else {
            upload(mc, hash);
        }
    }

    private static void upload(Minecraft mc, String hash) {
        if (!SAFE.matcher(hash).matches()) return;
        UUID me = mc.player.getUUID();
        CompletableFuture.supplyAsync(() -> {
            try {
                Path f = DIR.resolve(hash + ".gif");
                if (Files.size(f) > GifTransfer.MAX_NET_BYTES) {
                    LOG.info("GIF skin {} is over 1 MiB: not shared, others see its first frame", hash);
                    return null;
                }
                return Files.readAllBytes(f);
            } catch (IOException e) {
                return null;
            }
        }).thenAccept(bytes -> {
            if (bytes == null) return;
            mc.execute(() -> {
                if (!hash.equals(shared) || !ClientPlayNetworking.canSend(GifChunk.TYPE)) return; // changed meanwhile
                List<byte[]> parts = GifTransfer.split(bytes);
                for (int i = 0; i < parts.size(); i++) {
                    ClientPlayNetworking.send(new GifChunk(me, i, parts.size(), parts.get(i)));
                }
            });
        });
    }

    private static void onRemoteChunk(GifChunk chunk) {
        Minecraft mc = Minecraft.getInstance();
        UUID owner = chunk.owner();
        if (mc.player != null && owner.equals(mc.player.getUUID())) return; // our own GIF is already local
        if (!INCOMING.containsKey(owner) && INCOMING.size() >= MAX_REMOTE) return;
        byte[] done;
        try {
            done = INCOMING.computeIfAbsent(owner, k -> new GifTransfer.Assembler())
                    .accept(chunk.index(), chunk.total(), chunk.data());
        } catch (IllegalArgumentException bad) {
            INCOMING.remove(owner);
            return;
        }
        if (done == null) return;
        INCOMING.remove(owner);
        CompletableFuture.supplyAsync(() -> {
            try {
                return GifFrames.decode(done);
            } catch (IOException | RuntimeException e) {
                LOG.info("Ignoring a GIF skin from {}: {}", owner, e.getMessage());
                return null;
            }
        }).thenAccept(frames -> {
            if (frames != null) mc.execute(() -> registerRemote(owner, frames));
        });
    }

    private static void registerRemote(UUID owner, List<GifFrames.Frame> frames) {
        if (!REMOTE.containsKey(owner) && REMOTE.size() >= MAX_REMOTE) return;
        Active a = new Active("player/" + owner, frames);
        Minecraft.getInstance().getTextureManager().register(a.id, a.texture); // closes a previous one
        REMOTE.put(owner, a);
    }

    private static void dropRemote(UUID owner) {
        INCOMING.remove(owner);
        Active a = REMOTE.remove(owner);
        if (a != null) Minecraft.getInstance().getTextureManager().release(a.id);
    }

    /** Imports a GIF through Quick Skin's own importer, using its first frame as the skin tile. */
    public static AssetMetadata importGif(Path gif) {
        Path tmp = null;
        try {
            if (Files.size(gif) > GifFrames.MAX_BYTES) throw new IOException("GIF larger than 8 MiB");
            byte[] bytes = Files.readAllBytes(gif);
            List<GifFrames.Frame> frames = GifFrames.decode(bytes);

            String base = gif.getFileName().toString().replaceAll("(?i)\\.gif$", "").replaceAll("[^\\w-]", "_");
            tmp = Files.createTempDirectory("quickskin-gif");
            Path png = tmp.resolve((base.isEmpty() ? "gif_skin" : base) + ".png");
            ImageIO.write(firstFrame(frames.get(0)), "png", png.toFile());

            AssetMetadata meta = SkinImporter.importSkin(png);
            if (meta == null) return null;
            String hash = meta.hash();
            if (SAFE.matcher(hash).matches()) {
                Files.createDirectories(DIR);
                Files.write(DIR.resolve(hash + ".gif"), bytes);
            }
            Minecraft.getInstance().execute(() -> {
                register(hash, frames);
                wear(hash);
            });
            return meta;
        } catch (IOException | RuntimeException e) {
            LOG.warn("Unable to import GIF skin {}", gif, e);
            return null;
        } finally {
            if (tmp != null) deleteQuietly(tmp);
        }
    }

    /**
     * Wears the imported skin the way the menu's Apply does: saved as the active skin, and in a world
     * applied to the player, which makes Quick Skin send the skin change to the server.
     */
    private static void wear(String hash) {
        Minecraft mc = Minecraft.getInstance();
        CpmModelWorkflow.activateSkin(hash);
        if (mc.player != null) {
            String model = LocalAssetManager.getInstance().getSkinModelPreference(hash);
            PlayerAppearanceService.getInstance().applySkin(mc.player.getUUID(), "local_skin:" + hash, model);
        }
    }

    private static void preload() {
        if (!Files.isDirectory(DIR)) return;
        try (Stream<Path> files = Files.list(DIR)) {
            files.filter(GifSkinClient::isGif).limit(MAX_GIFS).forEach(f -> {
                String hash = f.getFileName().toString().replaceAll("(?i)\\.gif$", "");
                try {
                    if (Files.size(f) > GifFrames.MAX_BYTES) return;
                    List<GifFrames.Frame> frames = GifFrames.decode(Files.readAllBytes(f));
                    Minecraft.getInstance().execute(() -> register(hash, frames));
                } catch (IOException | RuntimeException e) {
                    LOG.warn("Unable to load GIF skin {}", f, e);
                }
            });
        } catch (IOException e) {
            LOG.warn("Unable to list {}", DIR, e);
        }
    }

    private static void register(String hash, List<GifFrames.Frame> frames) {
        if (!ACTIVE.containsKey(hash) && ACTIVE.size() >= MAX_GIFS) return;
        Active a = new Active("skin/" + hash.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_"), frames);
        Minecraft.getInstance().getTextureManager().register(a.id, a.texture);
        ACTIVE.put(hash, a);
    }

    private static void tick(Active a) {
        int i = GifFrames.frameAt(a.frames, System.currentTimeMillis() - a.start);
        if (i == a.shown) return;
        NativeImage px = a.texture.getPixels();
        int[] argb = a.frames.get(i).argb();
        for (int y = 0; y < GifFrames.SIZE; y++) {
            for (int x = 0; x < GifFrames.SIZE; x++) {
                px.setPixel(x, y, argb[y * GifFrames.SIZE + x]); // 26.x setPixel takes ARGB
            }
        }
        a.texture.upload();
        a.shown = i;
    }

    private static BufferedImage firstFrame(GifFrames.Frame f) {
        BufferedImage img = new BufferedImage(GifFrames.SIZE, GifFrames.SIZE, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, GifFrames.SIZE, GifFrames.SIZE, f.argb(), 0, GifFrames.SIZE);
        return img;
    }

    private static void deleteQuietly(Path dir) {
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // temp files, the OS cleans them
        }
    }
}
