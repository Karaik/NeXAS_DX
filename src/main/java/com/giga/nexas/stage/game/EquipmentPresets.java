package com.giga.nexas.stage.game;

import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.transfer.bfe2bsdx.runtime.WeaponBank;
import com.giga.nexas.transfer.bhe2bsdx.meka.sou.weapons.SouWeaponRoster;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

/** 1.08 Config.dat, 452F30 / 454982. All edits are saved in an independent copy. */
public final class EquipmentPresets {
    private static final int LIMIT = 8 * 1024 * 1024;
    private static final int COUNT = 127, STRIDE = 0x1080 + 4 + 2 * 512, STATS = 0x4438;
    private static final int WIDTH = 14, ROW_BYTES = WIDTH * 4;
    private static final List<Integer> AKAO_ORIGINAL = List.of(3, -1, -1, 2, 1, 0, 5, 4, 6, 8, 7, 9, 10, -1);
    // Akao's original FC slot holds a normal attack (10). Keep it in a free normal
    // slot and use Rebound Fall (17) + Initializer (21) in this optional preset.
    private static final List<Integer> AKAO = List.of(3, 10, 11, 2, 1, 0, 5, 4, 6, 8, 7, 9, 17, 21);

    private final Path source;
    private final byte[] original;
    private final int prefix, begin;
    private final ByteBuffer settings;

    private EquipmentPresets(Path source, byte[] input) throws IOException {
        this.source = source;
        original = input;
        var file = little(input);
        require(input.length >= 104 && file.getInt() == 101, "Choose a DX 1.08 Config.dat.");
        byte[] raw = null;
        int offset = 0;
        for (int i = 0; i < 12; i++) {
            // One opaque DWORD lies between the first ten chunks and chunk eleven.
            require(file.remaining() >= (i == 10 ? 12 : 8), "Truncated Config.dat.");
            if (i == 10) file.getInt();
            offset = file.position();
            int size = file.getInt(), length = file.getInt();
            require(size >= 0 && size <= LIMIT && length >= 0 && length <= file.remaining(),
                    "Invalid settings size.");
            if (length == 0) {
                require(size == 0, "Invalid empty chunk.");
            } else {
                raw = inflate(input, file.position(), length, size);
                file.position(file.position() + length);
            }
            if (i == 11) require(size >= STATS + 4 && !file.hasRemaining(), "Unexpected equipment data.");
        }
        prefix = offset;
        settings = little(raw);
        begin = settings.limit() - 4 - COUNT * STRIDE;
        require(settings.getInt(0) == 0x4cec && settings.getInt(STATS) == COUNT * 168
                        && begin >= STATS + 4 + COUNT * 168 * 5 && settings.getInt(settings.limit() - 4) == 0,
                "This tool requires a 127-unit Config.dat. Migrate older saves first.");
        for (int i = 0; i < COUNT; i++) {
            require(settings.getInt(begin + i * STRIDE + 0x1080) == 512, "Unexpected equipment record size.");
        }
    }

    public static EquipmentPresets read(Path source) throws IOException {
        return new EquipmentPresets(source, readBounded(source));
    }

    private static byte[] readBounded(Path path) throws IOException {
        try (var stream = Files.newInputStream(path)) {
            var bytes = stream.readNBytes(LIMIT + 1);
            require(bytes.length <= LIMIT, "Config.dat is too large.");
            return bytes;
        }
    }

    private static byte[] inflate(byte[] input, int offset, int length, int size) throws IOException {
        var z = new Inflater();
        try {
            z.setInput(input, offset, length);
            byte[] data = new byte[size + 1];
            int actual = z.inflate(data);
            require(z.finished() && z.getRemaining() == 0 && actual == size, "Damaged Config.dat.");
            return Arrays.copyOf(data, size);
        } catch (DataFormatException ex) {
            throw new IOException("Damaged Config.dat.", ex);
        } finally {
            z.end();
        }
    }

    private static ByteBuffer little(byte[] data) {
        return ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static void require(boolean valid, String message) throws IOException {
        if (!valid) throw new IOException(message);
    }

    public static Map<Integer, List<Integer>> recommendations(GameLibrary library) throws IOException {
        var table = little(library.mod().read("WeaponEquip.dat"));
        require(library.units().size() == COUNT && table.limit() == 60 + ROW_BYTES * COUNT
                && table.getInt() == WIDTH, "Expected the 127-unit equipment table.");
        for (int i = 0; i < WIDTH; i++) require(table.getInt() == 2, "Unexpected equipment column.");
        var result = new LinkedHashMap<Integer, List<Integer>>();
        for (int id = 103; id <= 112; id++) {
            var row = id == 103 ? AKAO : rowAt(table, 60 + ROW_BYTES * id);
            String filename = library.units().get(id) + ".mek";
            var weapons = new MekParser().parse(library.mod().read(filename), filename, "windows-31j").getMekWeaponInfoMap();
            for (int slot = 0; slot < WIDTH; slot++) {
                int index = row.get(slot);
                var weapon = weapons.get(index);
                int category = slot < 12 ? 0 : slot - 11;
                require(index >= 0 && index < library.compatibility().weaponSlots() && weapon != null && weapon.getWeaponCategory() == category
                        && (weapon.getWeaponIdentifier() & 2) == 0, "Invalid equipment for unit " + id + ", slot " + (slot + 1));
            }
            result.put(id, row);
        }
        return result;
    }

    private static List<Integer> rowAt(ByteBuffer data, int start) {
        var ids = new ArrayList<Integer>(WIDTH);
        for (int i = 0; i < WIDTH; i++) ids.add(data.getInt(start + 4 * i));
        return List.copyOf(ids);
    }

    // The active loadout is at +4. Recommended presets must never overwrite that row.
    private int address(int actor, int set) {
        return begin + actor * STRIDE + 0x7c + (set - 1) * 0xd0;
    }

    public boolean available(int actor, int set) {
        if (actor < 103 || actor > 112 || set < 1 || set > 20) return false;
        int start = address(actor, set);
        String label = "装備セット" + (char)('０' + set / 10) + (char)('０' + set % 10);
        byte[] expected = (label + "\0").getBytes(Charset.forName("windows-31j"));
        if (!Arrays.equals(settings.array(), start - 64, start - 64 + expected.length, expected, 0, expected.length)) {
            return false;
        }
        var values = rowAt(settings, start);
        if (actor == 103 && values.equals(AKAO_ORIGINAL)) return true;
        return (values.get(0) == -1 || values.get(0) == 0)
                && values.subList(1, WIDTH).stream().allMatch(id -> id == -1);
    }

    public Path writeCopy(Path folder, int set, Map<Integer, List<Integer>> selected) throws IOException {
        require(!selected.isEmpty(), "Choose at least one unit.");
        var data = little(settings.array().clone());
        for (var entry : selected.entrySet()) {
            int id = entry.getKey();
            require(available(id, set), "Unit " + id + " has a custom preset or is not supported.");
            require(entry.getValue().size() == WIDTH && entry.getValue().stream().allMatch(n -> n >= 0 && n < WeaponBank.CAPACITY),
                    "Expected fourteen usable equipment IDs.");
            data.position(address(id, set));
            entry.getValue().forEach(data::putInt);
        }
        return saveCopy(folder, data);
    }

    record SouCopy(Path config, int moved, int cleared) {}

    /** 仅限从旧版蒼的十处换位菜单迁移。保留 SET 名称、时间、其它机体和所有非配装字段。 */
    SouCopy migrateSou(Path folder) throws IOException {
        var data = little(settings.array().clone());
        int moved = 0, cleared = 0;
        for (int set = 0; set <= 20; set++) {
            // 第一行是实装栏。后面 20 行的前缀是各自的名称和元数据。
            int start = set == 0 ? begin + 113 * STRIDE + 4 : address(113, set);
            for (int i = 0; i < WIDTH; i++) {
                int offset = start + i * 4;
                int originalId = settings.getInt(offset);
                require(originalId >= -1 && originalId < WeaponBank.LEGACY, "Invalid Sou weapon in set " + set + ", slot " + (i + 1));
                int updated = SouWeaponRoster.migrateSlot(originalId);
                if (updated == originalId) continue;
                if (updated < 0) cleared++;
                else moved++;
                data.putInt(offset, updated);
            }
        }
        return new SouCopy(saveCopy(folder, data), moved, cleared);
    }

    private Path saveCopy(Path folder, ByteBuffer data) throws IOException {
        // 不需要重编号时直接保留原始压缩流，便于与玩家副本做逐字节核验。
        if (Arrays.equals(settings.array(), data.array())) return writeVerified(folder, original);
        var packed = new ByteArrayOutputStream();
        try (var z = new DeflaterOutputStream(packed)) { z.write(data.array()); }
        byte[] output = little(new byte[prefix + 8 + packed.size()]).put(original, 0, prefix)
                .putInt(data.limit()).putInt(packed.size()).put(packed.toByteArray()).array();
        require(Arrays.equals(data.array(), new EquipmentPresets(source, output).settings.array()), "Copy verification failed.");
        return writeVerified(folder, output);
    }

    private Path writeVerified(Path folder, byte[] output) throws IOException {
        require(Arrays.equals(original, readBounded(source)), "Config.dat changed. Close the game and reopen the file.");
        Files.createDirectory(folder);
        var target = folder.resolve("Config.dat");
        Files.write(target, output, StandardOpenOption.CREATE_NEW);
        require(Arrays.equals(output, readBounded(target)), "Copy readback failed.");
        return target;
    }
}
