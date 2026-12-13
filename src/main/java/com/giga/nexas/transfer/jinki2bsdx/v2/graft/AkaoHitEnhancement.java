package com.giga.nexas.transfer.jinki2bsdx.v2.graft;

import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.parser.WazParser;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.io.BinaryWriter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** 赤緒主动作的六个命中字段，供 V2 重绑和既有成品增量共用。 */
public final class AkaoHitEnhancement {
    private AkaoHitEnhancement() {}

    private enum Field { MIN_DAMAGE, SELF_STUN_FRAME }

    // DX_MOD_PAC 71fa9bb4 的原版 / 强化版 Masa.waz 差分。两者各自的资源号均不移植。
    // 技能与阶段下标从 0 开始。幻刃閃 P1、基本攻击力及取消条件保持原样。
    private static final List<Change> CHANGES = List.of(
            new Change(14, "ハンマーブロウ", "HUNMER_BLOW", 2, Field.MIN_DAMAGE, 20, 150),
            new Change(14, "ハンマーブロウ", "HUNMER_BLOW", 5, Field.MIN_DAMAGE, 20, 150),
            new Change(18, "ファントム", "FANNTOM", 3, Field.SELF_STUN_FRAME, 0, 1),
            new Change(19, "空中ファントム", "FANTTOM_AIR", 1, Field.MIN_DAMAGE, 30, 75),
            new Change(20, "ファントムエッジ", "FANTTOM_EGGE", 2, Field.MIN_DAMAGE, 20, 60),
            new Change(21, "幻刃閃", "GENZINSEN", 2, Field.MIN_DAMAGE, 20, 125)
    );

    /** 先核对六处身份和原值，再改动目标副本。已强化的字段再次转换时原样保留。 */
    static List<CEventHit> apply(Waz target) {
        List<CEventHit> hits = CHANGES.stream().map(change -> change.locate(target)).toList();
        List<CEventHit> changed = new ArrayList<>();
        for (int i = 0; i < CHANGES.size(); i++) {
            Change change = CHANGES.get(i);
            CEventHit hit = hits.get(i);
            if (change.read(hit) == change.after) {
                continue;
            }
            switch (change.field) {
                case MIN_DAMAGE -> hit.setMinDamage(change.after);
                case SELF_STUN_FRAME -> hit.setSelfStunFrame(change.after);
            }
            changed.add(hit);
        }
        return changed;
    }

    /**
     * 已有成品仅重编码命中的事件。使用解析器记录的事件位置和 CEventHit 自身的序列化，
     * 避免依赖参考包的绝对偏移，也不重写其余动作或重绑过的引用。
     */
    public static void applyToCopy(byte[] bytes) throws IOException {
        Waz target = new WazParser().parse(bytes, "akao", "windows-31j");
        for (CEventHit hit : apply(target)) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (BinaryWriter writer = new BinaryWriter(buffer)) {
                hit.writeInfo(writer);
            }
            byte[] updated = buffer.toByteArray();
            int offset = hit.getOffset();
            int differences = 0;
            for (int i = 0; i < updated.length; i++) {
                if (bytes[offset + i] != updated[i]) {
                    differences++;
                }
            }
            // 六组原值和目标值均在 0..255 内，每次只允许一个小端整数的低字节不同。
            if (differences != 1) {
                throw new IOException("赤緒命中事件回写出现非预期差异，offset=" + offset);
            }
            System.arraycopy(updated, 0, bytes, offset, updated.length);
        }
    }

    private record Change(int skill, String japanese, String english, int phase, Field field, int before, int after) {
        private int read(CEventHit hit) {
            return switch (field) {
                case MIN_DAMAGE -> hit.getMinDamage();
                case SELF_STUN_FRAME -> hit.getSelfStunFrame();
            };
        }

        /** unit 列表省略空槽，按原生槽号 41 定位，不能用列表中的相对位置。 */
        private CEventHit locate(Waz target) {
            if (skill >= target.getSkillList().size()) {
                throw new IllegalStateException("赤緒缺少技能 #" + skill + " " + japanese);
            }
            Waz.Skill action = target.getSkillList().get(skill);
            if (!japanese.equals(action.getSkillNameJapanese()) || !english.equals(action.getSkillNameEnglish())) {
                throw new IllegalStateException("赤緒技能身份不匹配，预期 #" + skill + " " + japanese);
            }
            if (phase >= action.getPhasesInfo().size()) {
                throw new IllegalStateException(japanese + " 缺少 P" + phase);
            }
            var events = action.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                    .filter(unit -> unit.getUnitQuantity() == 41)
                    .flatMap(unit -> unit.getSkillInfoObjectList().stream())
                    .toList();
            if (events.size() != 1 || !(events.get(0) instanceof CEventHit hit)) {
                throw new IllegalStateException(japanese + " P" + phase + " 应有唯一命中事件");
            }
            int value = read(hit);
            if (value != before && value != after) {
                throw new IllegalStateException(japanese + " P" + phase + " " + field + " 原值异常 " + value);
            }
            return hit;
        }
    }
}
