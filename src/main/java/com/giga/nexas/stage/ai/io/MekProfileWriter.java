package com.giga.nexas.stage.ai.io;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.io.BinaryWriter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;

/**
 * Edit one CPU table while retaining all unrelated MEK bytes. The event array
 * is variable length. Only the CPU count and the two following section offsets
 * need to move. A round-trip over the whole MEK would normalize legacy strings.
 */
public final class MekProfileWriter {
    private static final byte[] EMPTY = new byte[0];

    private MekProfileWriter() {}

    public static byte[] writeLast(byte[] original, Mek mek, List<Mek.MekAiInfo> previous, int slot)
            throws IOException {
        if (previous.size() < slot || previous.size() > slot + 1 || mek.getMekAiInfoList().size() != slot + 1) {
            throw new IOException("Not a trailing AI profile in " + mek.getFileName());
        }
        byte[] old = previous.size() == slot ? EMPTY : encode(previous.get(slot));
        byte[] next = encode(mek.getMekAiInfoList().get(slot));
        return splice(original, mek, mek.getMekHead().getSequence5() - old.length, old, next, slot + 1);
    }

    public static byte[] removeLast(byte[] original, Mek mek, int slot, String expected) throws IOException {
        var tables = mek.getMekAiInfoList();
        if (tables.size() != slot + 1 || !expected.equals(tables.get(slot).getAiTypeEnglish())) {
            throw new IOException("Unexpected trailing AI in " + mek.getFileName());
        }
        byte[] old = encode(tables.get(slot));
        return splice(original, mek, mek.getMekHead().getSequence5() - old.length, old, EMPTY, slot);
    }

    public static byte[] replaceDefault(byte[] original, Mek mek, Mek.MekAiInfo replacement) throws IOException {
        var tables = mek.getMekAiInfoList();
        if (tables.isEmpty() || !"DEFAULT".equals(tables.get(0).getAiTypeEnglish())
                || !"DEFAULT".equals(replacement.getAiTypeEnglish())) {
            throw new IOException("Unexpected default AI in " + mek.getFileName());
        }
        return splice(original, mek, mek.getMekHead().getSequence4() + Integer.BYTES,
                encode(tables.get(0)), encode(replacement), tables.size());
    }

    private static byte[] splice(byte[] original, Mek mek, int start, byte[] old, byte[] next, int count)
            throws IOException {
        var head = mek.getMekHead();
        int end = Math.addExact(start, old.length);
        if (start < head.getSequence4() + Integer.BYTES || end > head.getSequence5()
                || !Arrays.equals(original, start, end, old, 0, old.length)) {
            throw new IOException("AI table does not match the original bytes in " + mek.getFileName());
        }
        int delta = next.length - old.length;
        var updated = ByteBuffer.allocate(Math.addExact(original.length, delta)).order(ByteOrder.LITTLE_ENDIAN);
        updated.put(original, 0, start).put(next).put(original, end, original.length - end);
        updated.putInt(4 * Integer.BYTES, head.getSequence5() + delta);
        updated.putInt(5 * Integer.BYTES, head.getSequence6() + delta);
        updated.putInt(head.getSequence4(), count);
        return updated.array();
    }

    private static byte[] encode(Mek.MekAiInfo table) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var writer = new BinaryWriter(bytes, "windows-31j")) {
            writer.writeNullTerminatedString(table.getAiTypeJapanese());
            writer.setCharset("UTF-8");
            writer.writeNullTerminatedString(table.getAiTypeEnglish());
            writer.writeInt(table.getCpuEventList().size());
            for (var event : table.getCpuEventList()) {
                writer.writeShort(event.getType());
                event.writeInfo(writer);
            }
        }
        return bytes.toByteArray();
    }
}
