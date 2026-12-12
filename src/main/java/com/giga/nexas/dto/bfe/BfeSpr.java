package com.giga.nexas.dto.bfe;

import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;
import lombok.Getter;
import lombok.Setter;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/** PS2 index. Animation records live in the separate MZX companion. */
@Getter
@Setter
public final class BfeSpr extends Bfe {
    private static final int SLOT_COUNT = 512;
    private List<String> images = new ArrayList<>();
    private int frameCount;
    private List<Integer> patternCounts = new ArrayList<>();

    public static BfeSpr parse(byte[] data, Charset encoding) throws IOException {
        BfeSpr result = new BfeSpr();
        result.load("spr", data, encoding);
        return result;
    }

    @Override
    protected void readData(BinaryReader in) {
        int count = u16(in);
        require(count <= in.remaining() - SLOT_COUNT - 2, "Not a PS2 sprite index");
        for (int i = 0; i < count; i++) {
            String image = in.readNullTerminatedString();
            require(!image.contains("\ufffd"), "Bad sprite name encoding");
            images.add(image);
        }
        frameCount = u16(in);
        for (int i = 0; i < SLOT_COUNT; i++) patternCounts.add(u8(in));
    }

    @Override
    protected void writeData(BinaryWriter out) throws IOException {
        u16(out, images.size());
        for (String image : images) {
            require(image.indexOf(0) < 0 && out.getCharset().newEncoder().canEncode(image), "Invalid sprite name");
            out.writeNullTerminatedString(image);
        }
        u16(out, frameCount);
        require(patternCounts.size() == SLOT_COUNT, "Missing sprite slots");
        for (int count : patternCounts) u8(out, count);
    }
}
