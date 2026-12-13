package dev.quickskin.gif;

import javax.imageio.*;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;

/** Run: java -ea -cp out dev.quickskin.gif.GifFramesCheck */
public final class GifFramesCheck {
    public static void main(String[] args) throws Exception {
        byte[] gif = gif(new int[]{0xFFFF0000, 0xFF00FF00, 0xFF0000FF}, new int[]{5, 10, 20}, 32);
        List<GifFrames.Frame> f = GifFrames.decode(gif);
        check(f.size() == 3, "3 frames");
        check(f.get(0).argb().length == 64 * 64, "scaled to 64x64");
        check(f.get(0).argb()[0] == 0xFFFF0000, "frame 0 red");
        check(f.get(1).argb()[64 * 64 - 1] == 0xFF00FF00, "frame 1 green");
        check(f.get(2).argb()[100] == 0xFF0000FF, "frame 2 blue");
        check(f.get(0).delayMs() == 50, "5cs=50ms");
        check(f.get(1).delayMs() == 100, "10cs=100ms");
        check(f.get(2).delayMs() == 200, "20cs=200ms");
        check(GifFrames.frameAt(f, 0) == 0 && GifFrames.frameAt(f, 49) == 0, "t<50 -> 0");
        check(GifFrames.frameAt(f, 50) == 1 && GifFrames.frameAt(f, 149) == 1, "50..149 -> 1");
        check(GifFrames.frameAt(f, 150) == 2 && GifFrames.frameAt(f, 349) == 2, "150..349 -> 2");
        check(GifFrames.frameAt(f, 350) == 0 && GifFrames.frameAt(f, -1) == 2, "loops both ways");

        byte[] zero = gif(new int[]{0xFF000000}, new int[]{0}, 8);
        check(GifFrames.decode(zero).get(0).delayMs() == 100, "0 delay becomes 100 ms");

        expectFail(new byte[]{'P', 'N', 'G', 0, 0, 0}, "non-GIF rejected");
        expectFail(new byte[(8 << 20) + 1], "oversized rejected");
        System.out.println("OK");
    }

    private static byte[] gif(int[] colors, int[] delaysCs, int size) throws Exception {
        ImageWriter w = ImageIO.getImageWritersByFormatName("gif").next();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bos)) {
            w.setOutput(out);
            w.prepareWriteSequence(null);
            for (int i = 0; i < colors.length; i++) {
                BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) img.setRGB(x, y, colors[i]);
                ImageWriteParam p = w.getDefaultWriteParam();
                IIOMetadata m = w.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(img), p);
                String fmt = m.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) m.getAsTree(fmt);
                IIOMetadataNode gce = (IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0);
                gce.setAttribute("delayTime", Integer.toString(delaysCs[i]));
                gce.setAttribute("disposalMethod", "none");
                m.setFromTree(fmt, root);
                w.writeToSequence(new IIOImage(img, null, m), p);
            }
            w.endWriteSequence();
        }
        return bos.toByteArray();
    }

    private static void expectFail(byte[] b, String what) {
        try { GifFrames.decode(b); } catch (java.io.IOException e) { return; }
        throw new AssertionError(what);
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
