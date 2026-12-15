package com.giga.nexas.dto.bfe;

import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;
import lombok.Getter;
import lombok.Setter;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** TOORU.DAT and TOORU2.DAT store aliases in category * 4 + choice order. */
@Getter
@Setter
public final class BfeVoiceBank extends Bfe {
    private static final int WIDTH = 32;
    private static final int SLOTS = 12 * 4;
    private List<String> slots = new ArrayList<>();
    private List<byte[]> tails = new ArrayList<>();

    public static BfeVoiceBank read(Path path) throws IOException {
        return parse(Files.readAllBytes(path), JAPANESE);
    }

    public static BfeVoiceBank parse(byte[] data, Charset encoding) throws IOException {
        BfeVoiceBank result = new BfeVoiceBank();
        result.load("dat", data, encoding);
        return result;
    }

    @Override
    protected void readData(BinaryReader in) throws IOException {
        require(in.remaining() == WIDTH * SLOTS, "Expected 48 BFE voice slots");
        for (int i = 0; i < SLOTS; i++) {
            Text row = fixedString(in, WIDTH);
            slots.add(row.value());
            tails.add(row.tail());
        }
    }

    @Override
    protected void writeData(BinaryWriter out) throws IOException {
        require(slots.size() == SLOTS && tails.size() == SLOTS, "Expected 48 BFE voice slots");
        for (int i = 0; i < SLOTS; i++) fixedString(out, WIDTH, slots.get(i), tails.get(i));
    }
}
