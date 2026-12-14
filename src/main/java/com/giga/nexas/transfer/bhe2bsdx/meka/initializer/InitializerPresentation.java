package com.giga.nexas.transfer.bhe2bsdx.meka.initializer;

import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.Mek.MekMaterialBlock.PluginEntry;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSe;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSprite;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVoice;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.SpmAnimationPages;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/** 为九人的通用初始器绑定本人姿势、短句和对应的预载。蒼保留 BHE 自带的初始器。 */
public final class InitializerPresentation {
    private InitializerPresentation() {}

    // 帧号从零开始。15 帧到达爆发姿势，17 帧可取消，没接招时逐步收起并回到站立。
    private static final int[] STARTS = {0, 5, 10, 15, 21, 26, 31};
    private record Cue(String clip, int animation, String label, int... poses) {}
    private static final Map<String, Cue> CUES = Map.of(
            "tsukuyomi", new Cue("Tsukuyomi_a0116", 60, "抜刀", 0, 2, 4, 6, 4, 2),
            "yuri", new Cue("Yuri_a0116", 65, "オールレンジ", 0, 1, 2, 3, 4, 0),
            "freja", new Cue("Freja_a0403", 61, "スピア1", 0, 0, 1, 2, 1, 0),
            "nagi", new Cue("Nagi_a0201", 66, "ディフレクト", 2, 1, 0, 1, 2, 4),
            "misaki", new Cue("Misaki_a0105", 60, "H_本気", 0, 1, 2, 3, 2, 1),
            "naoto", new Cue("Naoto_b0105", 60, "クロー展開", 0, 1, 2, 4, 5, 1),
            "katou", new Cue("Katou_a2602", 62, "トンファー回転", 0, 2, 4, 6, 7, 0),
            "wilhelm", new Cue("Wilhelm_a0703", 60, "キャタピラ1", 0, 0, 1, 2, 1, 0),
            "motoki", new Cue("Motoki_a2002", 62, "VTOL1", 0, 1, 2, 3, 2, 1));

    public static void apply(String wazFile, Mek mek, Waz waz, Map<String, Spm> sprites, BatVoiceGrp voices) {
        String key = wazFile.toLowerCase(Locale.ROOT);
        if (!key.endsWith(".waz")) return;
        String actor = key.substring(0, key.length() - 4);
        Cue cue = CUES.get(actor);
        if (cue == null) return;
        var matches = mek.getMekWeaponInfoMap().entrySet().stream()
                .filter(row -> row.getValue() != null && "INITIALIZER".equals(row.getValue().getWeaponSequence()))
                .toList();
        require(matches.size() == 1, actor, "initializer row");
        var weapon = matches.get(0);
        int slot = weapon.getKey();
        Waz.Skill skill = waz.getSkillList().get(weapon.getValue().getWazSequence());
        require(weapon.getValue().getWeaponCategory() == 2 && "INITIALIZER".equals(skill.getSkillNameEnglish())
                && skill.getPhasesInfo().size() == 1, actor, "initializer action");

        var spm = sprites.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(actor + ".spm"))
                .map(Map.Entry::getValue).findFirst().orElseThrow(() -> new IllegalStateException("Missing " + actor + ".spm"));
        int spriteGroup = mek.getMekBasicInfo().getSpmFileSequence();
        int voiceGroup = mek.getMekVoiceInfo().getVersion();
        var bank = voices.getVoiceList().get(voiceGroup);
        require(actor.equalsIgnoreCase(bank.getCharacterCodeName()), actor, "pilot voice group");
        // 组号使用重绑结果，语音号按文件名解析，避免构建顺序变化后串台。
        int clip = -1;
        for (int i = 0; i < bank.getVoices().size(); i++) {
            var line = bank.getVoices().get(i);
            if (line.getExistFlag() != 0 && cue.clip.equalsIgnoreCase(line.getVoiceFileName())) {
                require(clip == -1, actor, "duplicate clip " + cue.clip);
                clip = i;
            }
        }
        require(clip >= 0, actor, "missing clip " + cue.clip);
        var phase = skill.getPhasesInfo().get(0);
        var retained = new ArrayList<>(phase.getSkillUnitCollection());
        retained.removeIf(unit -> unit.getUnitQuantity() == 0 || unit.getUnitQuantity() == 53);
        var animation = spm.getAnimData().get(cue.animation);
        require(cue.label.equals(animation.getAnimName().strip()), actor, "unexpected SPM animation");
        var frames = new SkillUnit(0, "ｽﾌﾟﾗｲﾄ");
        var images = new TreeSet<Integer>();
        for (int i = 0; i < STARTS.length; i++) {
            boolean stand = i == cue.poses.length;
            int group = stand ? 0 : cue.animation;
            int pattern = stand ? 0 : cue.poses[i];
            var pose = new CEventSprite(0x0d);
            pose.setSlotNum(0);
            pose.setStartFrame(STARTS[i]);
            pose.setEndFrame(stand ? 49 : STARTS[i + 1] - 1);
            pose.setSpmFileSequence(-1);
            pose.setActionGroupNumber(group);
            pose.setActionNumber(pattern);
            frames.getSkillInfoObjectList().add(pose);
            collectImages(spm, group, pattern, images);
        }
        require(!images.isEmpty(), actor, "empty sprite preload");
        var material = mek.getMekMaterialBlock();
        int flat = material.getRegularCount() + slot;
        var old = material.getTrailingEntries().get(slot);
        var preload = new PluginEntry();
        preload.setOffset(0);
        preload.setLength(0);
        preload.setSpriteGroups(emptyGroups(old.getSpriteGroups().size()));
        preload.setSeGroups(emptyGroups(old.getSeGroups().size()));
        preload.setVoiceGroups(emptyGroups(old.getVoiceGroups().size()));
        preload.getSpriteGroups().set(spriteGroup, images.stream().mapToInt(Integer::intValue).toArray());
        preload.getVoiceGroups().set(voiceGroup, new int[]{clip});
        // 只预载这条初始器实际使用的 SE，不再沿用第一招的音效或弹体。
        for (var unit : retained) if (unit.getUnitQuantity() == 52) {
            for (var event : unit.getSkillInfoObjectList()) for (var tuple : ((CEventSe) event).getByteDataList()) {
                var src = ByteBuffer.wrap(tuple).order(ByteOrder.LITTLE_ENDIAN);
                int group = src.getInt(), index = src.getInt();
                var ids = preload.getSeGroups();
                ids.set(group, java.util.stream.IntStream.concat(java.util.Arrays.stream(ids.get(group)),
                        java.util.stream.IntStream.of(index)).distinct().toArray());
            }
        }
        retained.add(frames);
        retained.add(voice(voiceGroup, clip));
        retained.sort(Comparator.comparingInt(SkillUnit::getUnitQuantity));
        require(flat < material.getEntries().size(), actor, "initializer material");
        // 所有引用检查通过后才更换这一个槽，保持 STAND 和模板其余事件不变。
        phase.setSkillUnitCollection(retained);
        material.getTrailingEntries().set(slot, preload);
        material.getEntries().set(flat, preload);
    }

    private static void collectImages(Spm spm, int group, int pattern, TreeSet<Integer> images) {
        var source = spm.getAnimData().get(group);
        var selected = new Spm.SPMAnimData();
        selected.setAnimRotateDirection(source.getAnimRotateDirection());
        selected.setAnimReverseDirection(source.getAnimReverseDirection());
        selected.setPatData(List.of(source.getPatData().get(pattern)));
        for (int page : SpmAnimationPages.reachablePages(spm, selected)) {
            for (var chip : spm.getPageData().get(page).getChipData()) images.add(chip.getImageNo());
        }
    }

    private static List<int[]> emptyGroups(int size) {
        List<int[]> groups = new ArrayList<>(size);
        for (int i = 0; i < size; i++) groups.add(new int[0]);
        return groups;
    }

    private static SkillUnit voice(int group, int clip) {
        // 沿用 DX 甲初始器的 3f 单次请求及优先级，只有一条候选，权重 100。
        var call = new CEventVoice(24);
        call.setSlotNum(53);
        call.setStartFrame(3);
        call.setEndFrame(3);
        call.setInt1(0);
        call.setInt2(0);
        call.setInt3(3);
        call.setResult(1);
        call.getByteDataList().add(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(group).putInt(clip).putInt(100).array());
        var unit = new SkillUnit(53, "ボイス");
        unit.getSkillInfoObjectList().add(call);
        return unit;
    }

    private static void require(boolean valid, String actor, String what) {
        if (!valid) throw new IllegalStateException("BHE initializer " + actor + " / " + what);
    }
}
