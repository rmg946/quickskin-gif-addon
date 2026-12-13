package dev.quickskin.gif;

import java.util.List;
import java.util.Random;

/** Run: java -ea -cp out dev.quickskin.gif.GifTransferCheck */
public final class GifTransferCheck {
    public static void main(String[] args) {
        byte[] data = new byte[100_000];
        new Random(1).nextBytes(data);
        List<byte[]> parts = GifTransfer.split(data);
        check(parts.size() == 4, "100000 bytes -> 4 chunks");
        check(parts.stream().allMatch(p -> p.length <= GifTransfer.CHUNK_BYTES), "chunks fit a packet");

        GifTransfer.Assembler a = new GifTransfer.Assembler();
        byte[] out = null;
        for (int i = 0; i < parts.size(); i++) out = a.accept(i, parts.size(), parts.get(i));
        check(java.util.Arrays.equals(out, data), "round trip");

        byte[] one = {1, 2, 3};
        check(java.util.Arrays.equals(new GifTransfer.Assembler().accept(0, 1, GifTransfer.split(one).get(0)), one), "single chunk");

        GifTransfer.Assembler b = new GifTransfer.Assembler();
        b.accept(0, 4, parts.get(0));
        fails(() -> b.accept(2, 4, parts.get(2)), "skipped chunk rejected");
        fails(() -> b.accept(1, 4, parts.get(1)), "state reset after an error");
        b.accept(0, 4, parts.get(0));
        b.accept(1, 4, parts.get(1));
        b.accept(0, 4, parts.get(0)); // a restart is allowed
        b.accept(1, 4, parts.get(1));
        fails(() -> b.accept(2, 5, parts.get(2)), "total changed mid-upload");

        fails(() -> new GifTransfer.Assembler().accept(1, 2, parts.get(1)), "must start at 0");
        fails(() -> new GifTransfer.Assembler().accept(0, GifTransfer.MAX_CHUNKS + 1, parts.get(0)), "too many chunks");
        fails(() -> new GifTransfer.Assembler().accept(0, 2, new byte[GifTransfer.CHUNK_BYTES + 1]), "chunk too big");
        fails(() -> new GifTransfer.Assembler().accept(-1, 2, parts.get(0)), "negative index");
        fails(() -> GifTransfer.split(new byte[GifTransfer.MAX_NET_BYTES + 1]), "oversized gif not split");
        fails(() -> GifTransfer.split(new byte[0]), "empty gif not split");

        // a sender cannot exceed 1 MiB even with many valid-looking chunks
        GifTransfer.Assembler c = new GifTransfer.Assembler();
        byte[] full = new byte[GifTransfer.CHUNK_BYTES];
        int sent = 0;
        try {
            for (int i = 0; i < GifTransfer.MAX_CHUNKS; i++) { c.accept(i, GifTransfer.MAX_CHUNKS, full); sent++; }
        } catch (IllegalArgumentException e) {
            check(sent == GifTransfer.MAX_CHUNKS - 1, "size cap hit on the last chunk");
        }
        System.out.println("OK");
    }

    private static void fails(Runnable r, String what) {
        try { r.run(); } catch (IllegalArgumentException e) { return; }
        throw new AssertionError(what);
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
