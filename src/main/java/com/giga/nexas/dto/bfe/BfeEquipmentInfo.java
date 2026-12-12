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

@Getter
@Setter
public final class BfeEquipmentInfo extends Bfe {
    private static final int WIDTH = 240;
    private List<String> descriptions = new ArrayList<>();
    private List<byte[]> tails = new ArrayList<>();

    public static BfeEquipmentInfo read(Path path) throws IOException {
        return read(path, JAPANESE);
    }

    public static BfeEquipmentInfo read(Path path, Charset encoding) throws IOException {
        return parse(Files.readAllBytes(path), encoding);
    }

    public static BfeEquipmentInfo parse(byte[] data, Charset encoding) throws IOException {
        BfeEquipmentInfo result = new BfeEquipmentInfo();
        result.load("dat", data, encoding);
        return result;
    }

    @Override
    protected void readData(BinaryReader in) throws IOException {
        require(in.remaining() > 0 && in.remaining() % WIDTH == 0, "Invalid EquipmentInfo.DAT size");
        while (in.hasRemaining()) {
            Text row = fixedString(in, WIDTH);
            descriptions.add(row.value());
            tails.add(row.tail());
        }
    }

    @Override
    protected void writeData(BinaryWriter out) throws IOException {
        require(!descriptions.isEmpty() && descriptions.size() == tails.size(), "Invalid equipment rows");
        for (int i = 0; i < descriptions.size(); i++) fixedString(out, WIDTH, descriptions.get(i), tails.get(i));
    }
}
