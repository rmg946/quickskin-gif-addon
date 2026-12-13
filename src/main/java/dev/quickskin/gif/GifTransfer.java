package dev.quickskin.gif;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Splits a GIF into packet-sized chunks and rebuilds it, rejecting anything out of line. Pure JDK. */
public final class GifTransfer {
    /** A client-to-server custom payload is capped at 32767 bytes: 30000 of data leaves room for the header. */
    public static final int CHUNK_BYTES = 30_000;
    /** Largest GIF shared with other players (the local limit, GifFrames.MAX_BYTES, is bigger). */
    public static final int MAX_NET_BYTES = 1 << 20;
    public static final int MAX_CHUNKS = (MAX_NET_BYTES + CHUNK_BYTES - 1) / CHUNK_BYTES;

    private GifTransfer() {}

    public static List<byte[]> split(byte[] data) {
        if (data.length == 0 || data.length > MAX_NET_BYTES) throw new IllegalArgumentException("size");
        List<byte[]> parts = new ArrayList<>();
        for (int off = 0; off < data.length; off += CHUNK_BYTES) {
            parts.add(java.util.Arrays.copyOfRange(data, off, Math.min(data.length, off + CHUNK_BYTES)));
        }
        return parts;
    }

    /** Receives the chunks of one GIF, in order. One instance per sender. */
    public static final class Assembler {
        private ByteArrayOutputStream buf;
        private int total;
        private int next;

        /** Returns the whole GIF when its last chunk arrives, else null. Throws on a bad chunk and resets. */
        public byte[] accept(int index, int total, byte[] data) {
            try {
                if (index < 0 || total < 1 || total > MAX_CHUNKS || data.length > CHUNK_BYTES) {
                    throw new IllegalArgumentException("chunk");
                }
                if (index == 0) { // a new upload starts, dropping any half-received one
                    buf = new ByteArrayOutputStream();
                    this.total = total;
                    next = 0;
                } else if (buf == null || total != this.total || index != next) {
                    throw new IllegalArgumentException("order");
                }
                if (buf.size() + data.length > MAX_NET_BYTES) throw new IllegalArgumentException("size");
                buf.write(data, 0, data.length);
                next++;
                if (next < this.total) return null;
                byte[] out = buf.toByteArray();
                buf = null;
                return out;
            } catch (IllegalArgumentException e) {
                buf = null;
                throw e;
            }
        }
    }
}
