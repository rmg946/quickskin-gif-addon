package dev.quickskin.gif;

import org.w3c.dom.NodeList;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Decodes an animated GIF into 64x64 skin frames. Pure JDK: no Minecraft class, so it is unit-testable. */
public final class GifFrames {
    public static final int SIZE = 64;
    public static final int MAX_BYTES = 8 << 20;
    static final int MAX_FRAMES = 256;
    static final int MAX_CANVAS_PIXELS = 4_000_000;

    /** One skin frame: SIZE*SIZE ARGB pixels shown for delayMs. */
    public record Frame(int[] argb, int delayMs) {}

    private GifFrames() {}

    public static List<Frame> decode(byte[] gif) throws IOException {
        if (gif.length > MAX_BYTES) throw new IOException("GIF larger than 8 MiB");
        if (gif.length < 6 || gif[0] != 'G' || gif[1] != 'I' || gif[2] != 'F') {
            throw new IOException("Not a GIF");
        }
        ImageReader reader = ImageIO.getImageReadersByFormatName("gif").next();
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(gif))) {
            reader.setInput(in, false, false);
            IIOMetadataNode stream = (IIOMetadataNode) reader.getStreamMetadata()
                    .getAsTree("javax_imageio_gif_stream_1.0");
            IIOMetadataNode screen = (IIOMetadataNode) child(stream, "LogicalScreenDescriptor");
            int w = Integer.parseInt(screen.getAttribute("logicalScreenWidth"));
            int h = Integer.parseInt(screen.getAttribute("logicalScreenHeight"));
            if (w <= 0 || h <= 0 || (long) w * h > MAX_CANVAS_PIXELS) throw new IOException("Bad GIF canvas");

            BufferedImage canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            List<Frame> frames = new ArrayList<>();
            for (int i = 0; ; i++) {
                BufferedImage img;
                try {
                    img = reader.read(i);
                } catch (IndexOutOfBoundsException end) {
                    break;
                }
                if (i >= MAX_FRAMES) throw new IOException("More than " + MAX_FRAMES + " frames");
                IIOMetadataNode meta = (IIOMetadataNode) reader.getImageMetadata(i)
                        .getAsTree("javax_imageio_gif_image_1.0");
                IIOMetadataNode desc = (IIOMetadataNode) child(meta, "ImageDescriptor");
                IIOMetadataNode gce = (IIOMetadataNode) child(meta, "GraphicControlExtension");
                int x = Integer.parseInt(desc.getAttribute("imageLeftPosition"));
                int y = Integer.parseInt(desc.getAttribute("imageTopPosition"));
                String disposal = gce.getAttribute("disposalMethod");
                // Browsers show a delay under 20 ms as 100 ms; 0 would spin the animation.
                int delayMs = Integer.parseInt(gce.getAttribute("delayTime")) * 10;
                if (delayMs < 20) delayMs = 100;

                BufferedImage before = "restoreToPrevious".equals(disposal) ? copy(canvas) : null;
                Graphics2D g = canvas.createGraphics();
                g.drawImage(img, x, y, null);
                g.dispose();
                frames.add(new Frame(scale(canvas), delayMs));

                if ("restoreToBackgroundColor".equals(disposal)) {
                    for (int yy = y; yy < Math.min(h, y + img.getHeight()); yy++) {
                        for (int xx = x; xx < Math.min(w, x + img.getWidth()); xx++) canvas.setRGB(xx, yy, 0);
                    }
                } else if (before != null) {
                    canvas = before;
                }
            }
            if (frames.isEmpty()) throw new IOException("GIF has no frame");
            return frames;
        } finally {
            reader.dispose();
        }
    }

    /** Index of the frame shown timeMs after the start; the animation loops. */
    public static int frameAt(List<Frame> frames, long timeMs) {
        long total = 0;
        for (Frame f : frames) total += f.delayMs();
        long t = Math.floorMod(timeMs, total);
        for (int i = 0; i < frames.size(); i++) {
            t -= frames.get(i).delayMs();
            if (t < 0) return i;
        }
        return frames.size() - 1;
    }

    private static org.w3c.dom.Node child(IIOMetadataNode parent, String name) throws IOException {
        NodeList nodes = parent.getElementsByTagName(name);
        if (nodes.getLength() == 0) throw new IOException("GIF metadata missing " + name);
        return nodes.item(0);
    }

    private static BufferedImage copy(BufferedImage src) {
        BufferedImage c = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        c.getRaster().setRect(src.getRaster());
        return c;
    }

    /** Nearest neighbour keeps pixel art crisp. */
    private static int[] scale(BufferedImage src) {
        int[] out = new int[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                out[y * SIZE + x] = src.getRGB(x * src.getWidth() / SIZE, y * src.getHeight() / SIZE);
            }
        }
        return out;
    }
}
