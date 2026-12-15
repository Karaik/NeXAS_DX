package com.giga.nexas.dto.bfe;

import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;
import lombok.Getter;
import lombok.Setter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** PS2 mech and effect MZX files carry ACT, CHP, DAT, HIT and their common filename list. */
@Getter
@Setter
public final class BfeSpriteData extends Bfe {
    private List<Pattern> patterns = new ArrayList<>();
    private List<Part> parts = new ArrayList<>();
    private List<Frame> frames = new ArrayList<>();
    private List<short[]> hitRectangles = new ArrayList<>();
    private String fileList;

    public static BfeSpriteData parse(byte[] data, Charset encoding) throws IOException {
        BfeSpriteData result = new BfeSpriteData();
        result.load("mzx", data, encoding);
        return result;
    }

    @Override
    protected void readData(BinaryReader in) {
        List<byte[]> sections = BfeArchive.split(BfeArchive.unpack(in));
        require(sections.size() == 5, "Expected five sprite sections");
        fileList = new String(sections.get(4), StandardCharsets.US_ASCII);
        validateDirectory();
        BinaryReader act = new BinaryReader(sections.get(0));
        while (act.hasRemaining()) {
            Pattern pattern = new Pattern();
            pattern.frame = u16(act);
            pattern.duration = u16(act);
            pattern.intField4 = act.readInt();
            patterns.add(pattern);
        }
        BinaryReader chp = new BinaryReader(sections.get(1));
        while (chp.hasRemaining()) {
            Part part = new Part();
            part.image = u16(chp);
            part.destination = shorts(chp, 4);
            part.source = shorts(chp, 4);
            part.flags = u16(chp);
            parts.add(part);
        }
        BinaryReader dat = new BinaryReader(sections.get(2));
        while (dat.hasRemaining()) {
            frames.add(new Frame(u16(dat), dat.readShort(), dat.readInt(), dat.readInt(), dat.readInt(),
                    dat.readInt(), dat.readInt()));
        }
        BinaryReader hit = new BinaryReader(sections.get(3));
        while (hit.hasRemaining()) hitRectangles.add(shorts(hit, 4));
        validateFrames();
    }

    public void validate(BfeSpr index) {
        validateFrames();
        require(index.getFrameCount() == frames.size(), "Frame count disagrees with SPR");
        require(index.getPatternCounts().stream().mapToInt(Integer::intValue).sum() == patterns.size(),
                "Pattern count disagrees with SPR");
        for (Part part : parts) {
            require(part.image >= 0 && part.image < index.getImages().size(), "Image outside SPR index");
        }
    }

    private void validateFrames() {
        require(frames.stream().mapToLong(Frame::partCount).sum() == parts.size(), "Invalid sprite part count");
        require(frames.stream().mapToLong(Frame::hitCount).sum() == hitRectangles.size(), "Invalid hit count");
        for (Frame frame : frames) {
            require(frame.hitCount() <= 32, "Invalid sprite hit count");
            int previous = -1;
            for (int i = 0; i < frame.hitCount(); i++) {
                int slot = frame.hitSlot(i);
                require(slot > previous && slot < 32, "Invalid hit slot");
                previous = slot;
            }
        }
        for (Pattern pattern : patterns) {
            require(pattern.frame >= 0 && pattern.frame < frames.size(), "Invalid frame reference");
        }
    }

    private void validateDirectory() {
        int dot = fileList.indexOf('.');
        require(dot > 0, "Missing sprite basename");
        String base = fileList.substring(0, dot);
        require(base.matches("[A-Za-z0-9_]+") && fileList.equals(
                base + ".act\r\n" + base + ".chp\r\n" + base + ".dat\r\n" + base + ".hit\r\n" + base + ".lst\r\n"),
                "Unsupported MZX directory");
    }

    @Override
    protected void writeData(BinaryWriter out) throws IOException {
        validateDirectory();
        validateFrames();
        List<byte[]> sections = new ArrayList<>();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (BinaryWriter section = new BinaryWriter(bytes)) {
            for (Pattern pattern : patterns) {
                u16(section, pattern.frame);
                u16(section, pattern.duration);
                section.writeInt(pattern.intField4);
            }
        }
        sections.add(bytes.toByteArray());
        bytes.reset();
        try (BinaryWriter section = new BinaryWriter(bytes)) {
            for (Part part : parts) {
                u16(section, part.image);
                shorts(section, part.destination, 4);
                shorts(section, part.source, 4);
                u16(section, part.flags);
            }
        }
        sections.add(bytes.toByteArray());
        bytes.reset();
        try (BinaryWriter section = new BinaryWriter(bytes)) {
            for (Frame frame : frames) {
                u16(section, frame.partCount);
                section.writeShort(frame.shortField2);
                section.writeInt(frame.intField4);
                section.writeInt(frame.intField8);
                section.writeInt(frame.intField12);
                section.writeInt(frame.intField16);
                section.writeInt(frame.intField20);
            }
        }
        sections.add(bytes.toByteArray());
        bytes.reset();
        try (BinaryWriter section = new BinaryWriter(bytes)) {
            for (short[] rectangle : hitRectangles) shorts(section, rectangle, 4);
        }
        sections.add(bytes.toByteArray());
        sections.add(fileList.getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(BfeArchive.pack(BfeArchive.join(sections)));
    }

    @Getter
    @Setter
    public static final class Pattern {
        private int frame, duration, intField4;
    }

    @Getter
    @Setter
    public static final class Part {
        private int image;
        private short[] destination, source;
        private int flags;
    }

    public record Frame(int partCount, short shortField2, int intField4, int intField8,
                        int intField12, int intField16, int intField20) {
        public int flip() {
            return intField8 & 0xffff;
        }

        public int hitCount() {
            return (intField8 >>> 16) & 0xff;
        }

        /** Sparse frames store five slot IDs at DAT+11. Longer tables include intervening empty boxes. */
        public int hitSlot(int index) {
            if (index < 0 || index >= hitCount()) throw new IndexOutOfBoundsException(index);
            if (hitCount() > 5) return index;
            return index == 0 ? intField8 >>> 24 : (intField12 >>> ((index - 1) * 8)) & 0xff;
        }
    }
}
