package com.giga.nexas.stage.ai;

import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.io.BinaryWriter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 地獄追加关卡专用 AI。LoadMek 和 EraseMek 的第三个参数必须与 SetMekAi 的表号一致。
 * DX 在装卸机体时逐条遍历该表的攻击动作，加载与释放相应素材，单改出场后的表号会漏装。
 */
public final class HellPilotAi {
    private static final String PROFILE = "HELL_EX";
    private static final String CHARSET = "windows-31j";

    // 文件名来自发布版 MekaGroup。保留 DEFAULT、PARTNER、WARP、NONE 等旧表的顺序。
    enum Pilot {
        TOORU(BfeRoster.TOORU, 2), AKAO(103, 1), TSUKUYOMI(104, 2), YURI(105, 2), FREJA(106, 1),
        NAGI(107, 2), MISAKI(108, 3), NAOTO(109, 2), KATOU(110, 2), WILHELM(111, 2),
        MOTOKI(112, 2), SOU(113, 3), GENHA(BfeRoster.GENHA, 2), YAGISAWA(BfeRoster.YAGISAWA, 2), BACHELOR(BfeRoster.BACHELOR, 2),
        QUWON(BfeRoster.QUWON, 2), AYANE(BfeRoster.AYANE, 2), TUKINA(BfeRoster.TUKINA, 2), LEVIATHAN(BfeRoster.LEVIATHAN, 2), LEVIATHAN2(BfeRoster.LEVIATHAN2, 2);

        final int id;
        final int index;

        Pilot(int id, int index) {
            this.id = id;
            this.index = index;
        }
    }

    private static final Map<Integer, Pilot> PILOTS;
    static {
        var pilots = new LinkedHashMap<Integer, Pilot>();
        for (Pilot pilot : Pilot.values()) pilots.put(pilot.id, pilot);
        PILOTS = Collections.unmodifiableMap(pilots);
    }

    private HellPilotAi() {}

    public static Set<Integer> mekaIds() {
        return PILOTS.keySet();
    }

    public static boolean supports(int mekaId) {
        return PILOTS.containsKey(mekaId);
    }

    public static String fileName(int mekaId) {
        return pilot(mekaId).name().toLowerCase(Locale.ROOT) + ".mek";
    }

    public static int profileIndex(int mekaId) {
        return pilot(mekaId).index;
    }

    private static Pilot pilot(int id) {
        var pilot = PILOTS.get(id);
        if (pilot == null) throw new IllegalArgumentException("No Hell AI profile for unit ID " + id);
        return pilot;
    }

    /** 向已加载的 MEK 添加专用表。重复运行只更新自己的末表，不改装备及其它 AI。 */
    public static int apply(int mekaId, Mek mek) {
        Pilot pilot = pilot(mekaId);
        var tables = new ArrayList<>(mek.getMekAiInfoList());
        if (tables.size() == pilot.index + 1 && PROFILE.equals(tables.get(pilot.index).getAiTypeEnglish())) {
            tables.remove(pilot.index);
        }
        if (tables.size() != pilot.index || tables.stream().anyMatch(t -> PROFILE.equals(t.getAiTypeEnglish()))) {
            throw new IllegalArgumentException(fileName(mekaId) + " · AI table does not match the required profile slot " + pilot.index);
        }
        var profile = new Mek.MekAiInfo();
        profile.setAiTypeJapanese("地獄");
        profile.setAiTypeEnglish(PROFILE);
        profile.setCpuEventList(HellPilotTactics.build(pilot, mek));
        tables.add(profile);
        mek.setMekAiInfoList(tables);
        return pilot.index;
    }

    /**
     * 只改 MEK 序列 5、6，AI 表数量及新表所在的尾段。
     * 保留发行包中原有字符串编码、稀疏行、装备、语音和素材的每一个字节。
     */
    public static byte[] patch(int mekaId, byte[] original) throws IOException {
        var mek = new MekParser().parse(original, fileName(mekaId), CHARSET);
        var legacy = mek.getMekAiInfoList();
        var head = mek.getMekHead();
        int slot = apply(mekaId, mek);
        byte[] appended = encode(mek.getMekAiInfoList().get(slot));
        int replaced = legacy.size() > slot ? encode(legacy.get(slot)).length : 0;
        int delta = appended.length - replaced;
        int start = head.getSequence5() - replaced;
        var output = ByteBuffer.allocate(Math.addExact(original.length, delta)).order(ByteOrder.LITTLE_ENDIAN);
        output.put(original, 0, start);
        output.put(appended);
        output.put(original, head.getSequence5(), original.length - head.getSequence5());
        output.putInt(4 * Integer.BYTES, head.getSequence5() + delta);
        output.putInt(5 * Integer.BYTES, head.getSequence6() + delta);
        output.putInt(head.getSequence4(), mek.getMekAiInfoList().size());
        return output.array();
    }

    private static byte[] encode(Mek.MekAiInfo table) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var writer = new BinaryWriter(bytes, CHARSET)) {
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
