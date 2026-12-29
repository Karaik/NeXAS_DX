package com.giga.nexas.transfer.bfe2bsdx.menu;

import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.stage.ai.HellPilotAi;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Last cumulative 05 pass. Never renumber an action or regenerate a historical MEK. */
public final class WeaponGuide {
    private static final Charset CP932 = Charset.forName("windows-31j");
    private record Entry(int slot, String code, String original, String display, String guide) {}
    private WeaponGuide() {}

    public static void install(Path directory) throws IOException {
        var table = read();
        for (int id = 104; id <= 114; id++) {
            var file = directory.resolve(HellPilotAi.fileName(id));
            byte[] original = Files.readAllBytes(file);
            byte[] result = patch(id, original, table.get(id));
            if (!Arrays.equals(original, result)) Files.write(file, result);
        }
    }

    static byte[] apply(int id, byte[] input) throws IOException {
        return patch(id, input, read().get(id));
    }

    private static Map<Integer, List<Entry>> read() throws IOException {
        var stream = WeaponGuide.class.getResourceAsStream("/stage/weapon-guide.tsv");
        if (stream == null) throw new IOException("Missing weapon-guide.tsv");
        var table = new LinkedHashMap<Integer, List<Entry>>();
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] row = line.split("\t", -1);
                if (row.length != 6 || row[5].isBlank() || line.indexOf('\0') >= 0
                        || !CP932.newEncoder().canEncode(line) || row[5].getBytes(CP932).length > 120) {
                    throw new IOException("Invalid weapon guide row · " + line);
                }
                int id = Integer.parseInt(row[0]), slot = Integer.parseInt(row[1]);
                var entries = table.computeIfAbsent(id, key -> new ArrayList<>());
                if (id < 104 || id > 114 || (!entries.isEmpty() && entries.get(entries.size() - 1).slot >= slot)) {
                    throw new IOException("Unexpected guide order · " + id + "/" + slot);
                }
                entries.add(new Entry(slot, row[2], row[3], "-".equals(row[4]) ? row[3] : row[4], row[5]));
            }
        }
        return table;
    }

    private static byte[] patch(int id, byte[] input, List<Entry> entries) throws IOException {
        if (entries == null) throw new IOException("Missing guide for unit " + id);
        var name = HellPilotAi.fileName(id);
        var mek = new MekParser().parse(input, name, CP932.name());
        var output = new ByteArrayOutputStream(input.length + 4096);
        int cursor = 0;
        for (var entry : entries) {
            var weapon = mek.getMekWeaponInfoMap().get(entry.slot);
            if (weapon == null || !entry.code.equals(weapon.getWeaponSequence())
                    || (weapon.getWeaponIdentifier() & 2) != 0
                    || !entry.original.equals(weapon.getWeaponName()) && !entry.display.equals(weapon.getWeaponName())) {
                throw new IOException("Unexpected weapon identity · " + name + "/" + entry.slot);
            }
            String text = weapon.getWeaponDescription();
            if (!text.isBlank() && !text.equals(entry.guide) && !(id == 114 && weapon.getUpgradeExp() == 0
                    && text.contains("レベル"))) {
                throw new IOException("Preserving existing weapon description · " + name + "/" + entry.slot);
            }
            // Offsets point just beyond the presence flag. Copy gaps, numeric fields,
            // hidden levels, WAZ references, AI, materials and voice blocks verbatim.
            int start = weapon.getOffset();
            byte[] source = fields(weapon.getWeaponName(), entry.code, text);
            if (start < cursor || start + source.length > mek.getMekHead().getSequence4()
                    || !Arrays.equals(input, start, start + source.length, source, 0, source.length)) {
                throw new IOException("Weapon record drift · " + name + "/" + entry.slot);
            }
            output.write(input, cursor, start - cursor);
            output.writeBytes(fields(entry.display, entry.code, entry.guide));
            cursor = start + source.length;
        }
        output.write(input, cursor, input.length - cursor);
        var result = ByteBuffer.wrap(output.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        int delta = result.capacity() - input.length;
        for (int offset = 12; offset <= 20; offset += 4) result.putInt(offset, result.getInt(offset) + delta);
        var restored = new MekParser().parse(result.array(), name, CP932.name());
        for (var entry : entries) {
            var row = restored.getMekWeaponInfoMap().get(entry.slot);
            if (!entry.guide.equals(row.getWeaponDescription()) || !entry.display.equals(row.getWeaponName())) {
                throw new IOException("Weapon guide readback failed · " + name + "/" + entry.slot);
            }
        }
        return result.array();
    }

    private static byte[] fields(String name, String code, String description) {
        return (name + "\0" + code + "\0" + description + "\0").getBytes(CP932);
    }
}
