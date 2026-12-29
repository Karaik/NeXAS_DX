package com.giga.nexas.transfer.bfe2bsdx.genha;

import com.giga.nexas.dto.bsdx.Bsdx;
import com.giga.nexas.dto.bsdx.grp.groupmap.WazaGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;
import com.giga.nexas.transfer.util.InitializerRadialLines;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 把 johalon BsdxMechMods v2.0.0 的ゲンハ装入已有八机包，不导入其余角色和关卡。 */
public final class GenhaV2 {
    private static final String ENCODING = "windows-31j";
    private static final int ACTION = 122;
    private record Tail(int group, String name, int first, int count) {}

    // 从 Genha.waz 递归核过的三段新增动作。前面的透动作在 v2 也有修改，但本次不取。
    private static final List<Tail> TAILS = List.of(new Tail(2, "Tama02", 115, 9),
            new Tail(4, "Tama04", 192, 12), new Tail(6, "Laser", 205, 3));
    private final Map<Integer, Integer> starts = new LinkedHashMap<>();
    private final BsdxBinService io = new BsdxBinService();
    private final Path donor, out;
    private final GenhaV2Media.Mapping media;

    private GenhaV2(Path donor, Path out, GenhaV2Media.Mapping media) {
        this.donor = donor;
        this.out = out;
        this.media = media;
    }

    public static void install(Path donor, Path out, TsukuyomiBsdxBaselineBundle groups) throws IOException {
        var media = GenhaV2Media.register(donor, out, groups.getSpriteGroupGrp(), groups.getSeGroupGrp(),
                groups.getBatVoiceGrp());
        var step = new GenhaV2(donor, out, media);
        step.installActor(groups.getWazaGroupGrp());
        step.write("SpriteGroup.grp", groups.getSpriteGroupGrp());
        step.write("SeGroup.grp", groups.getSeGroupGrp());
        step.write("WazaGroup.grp", groups.getWazaGroupGrp());
        // BatVoice 由外层登记 TOORU2 后统一写出。
    }

    private void installActor(WazaGroupGrp groups) throws IOException {
        var source = read(donor, "WazaGroup.grp", WazaGroupGrp.class).getWazaList();
        var target = groups.getWazaList();
        var mek = read(donor, "Genha.mek", Mek.class);
        var main = read(donor, "Genha.waz", Waz.class);
        var old = read(out, "Genha.mek", Mek.class);
        var basic = mek.getMekBasicInfo();
        require(basic.getWazFileSequence() == 110 && basic.getSpmFileSequence() == 134
                && "Genha".equalsIgnoreCase(source.get(110).getWazaDisplayName())
                && "Genha".equalsIgnoreCase(target.get(ACTION).getWazaDisplayName())
                && old.getMekBasicInfo().getWazFileSequence() == ACTION
                && main.getSkillList().size() == 37 && source.get(110).getParam() == 37
                && target.get(ACTION).getParam() == 37, "unexpected Genha registration");
        basic.setWazFileSequence(ACTION);
        basic.setSpmFileSequence(GenhaV2Media.BODY);

        // 先解析三条表尾，再改引用。Tama04 中会派生跨组的 Laser 和 Tama02。
        for (var tail : TAILS) {
            int g = tail.group();
            require(tail.name().equalsIgnoreCase(source.get(g).getWazaDisplayName())
                    && tail.name().equalsIgnoreCase(target.get(g).getWazaDisplayName())
                    && source.get(g).getParam() == tail.first() + tail.count(), "unexpected " + tail.name());
            starts.put(g, target.get(g).getParam());
        }
        for (var tail : TAILS) {
            int g = tail.group();
            String filename = tail.name() + ".waz";
            Waz assembled = read(out, filename, Waz.class);
            var input = read(donor, filename, Waz.class).getSkillList();
            require(input.size() == tail.first() + tail.count()
                    && assembled.getSkillList().size() == starts.get(g), "table size " + filename);
            for (var skill : input.subList(tail.first(), input.size())) {
                rebind(skill);
                assembled.getSkillList().add(skill);
            }
            target.get(g).setParam(assembled.getSkillList().size());
            write(filename, assembled);
        }

        for (var skill : main.getSkillList()) rebind(skill);
        reorderWeapons(mek, main, old);
        rebindVoiceAndMaterials(mek);
        InitializerRadialLines.addMissing("Genha.waz", main);
        write("Genha.mek", mek);
        write("Genha.waz", main);
    }

    /** 供体把ワイヤーマイン排在 FC 之前，DX 旧配装和录像里它在第 22 槽。 */
    static int equipment(int donorRow) {
        if (donorRow < 0 || donorRow >= 25) throw new IllegalArgumentException("Genha slot " + donorRow);
        if (donorRow == 17) return 22;
        return donorRow >= 18 && donorRow <= 22 ? donorRow - 1 : donorRow;
    }

    private static void reorderWeapons(Mek mek, Waz main, Mek old) throws IOException {
        var weapons = new LinkedHashMap<Integer, Mek.MekWeaponInfo>();
        var material = mek.getMekMaterialBlock();
        var preloads = new ArrayList<>(material.getTrailingEntries());
        var skills = new ArrayList<>(main.getSkillList());
        require(mek.getMekWeaponInfoMap().size() == 25 && preloads.size() == 25, "weapon or preload count");
        for (int i = 0; i < 25; i++) {
            int dest = equipment(i);
            var weapon = mek.getMekWeaponInfoMap().get(i);
            var previous = old.getMekWeaponInfoMap().get(dest);
            var skill = main.getSkillList().get(12 + i);
            String code = i == 24 ? "INITIALIZER" : String.format(Locale.ROOT, "GENHA%02d", dest);
            require(weapon.getWazSequence() == 12 + i && code.equals(skill.getSkillNameEnglish())
                    && previous.getWeaponName().equals(weapon.getWeaponName())
                    && weapon.getWeaponName().equals(skill.getSkillNameJapanese())
                    && previous.getWeaponCategory().equals(weapon.getWeaponCategory()), "slot " + i);
            skills.set(12 + dest, skill);
            preloads.set(dest, material.getTrailingEntries().get(i));
            weapon.setWazSequence(12 + dest);
            weapons.put(dest, weapon);
        }
        // MEK 写出次序由 LinkedHashMap 确定，物理索引与映射的键必须一致。
        var ordered = new LinkedHashMap<Integer, Mek.MekWeaponInfo>();
        for (int i = 0; i < 25; i++) ordered.put(i, weapons.get(i));
        mek.setMekWeaponInfoMap(ordered);
        main.setSkillList(skills);
        material.setTrailingEntries(preloads);
        var entries = new ArrayList<>(material.getRegularEntries());
        entries.addAll(preloads);
        material.setEntries(entries);
        for (var ai : mek.getMekAiInfoList()) for (var event : ai.getCpuEventList()) {
            if (event instanceof CCpuEventAttack attack) {
                attack.setMekWeaponInfoMapNo(equipment(attack.getMekWeaponInfoMapNo()));
            }
        }
    }

    private void rebindVoiceAndMaterials(Mek mek) throws IOException {
        var info = mek.getMekVoiceInfo();
        require(info.getVersion() == 6 && info.getTable().get(10).get(0).size() == 4, "Sora voice bank");
        info.setVersion(GenhaV2Media.VOICE);
        for (var row : info.getTable()) for (var choices : row) for (var call : choices) {
            require(call.getVoiceType() == -1, "unexpected voice group override");
            call.setGroupId(media.voice(call.getGroupId()));
        }
        for (var entry : mek.getMekMaterialBlock().getEntries()) {
            var sprites = entry.getSpriteGroups();
            var sounds = entry.getSeGroups();
            var voices = entry.getVoiceGroups();
            require(sprites.size() == 138 && sounds.size() == 38 && voices.size() == 30, "material shape");
            while (sprites.size() < 161) sprites.add(new int[0]);
            while (sounds.size() < 82) sounds.add(new int[0]);
            while (voices.size() < 50) voices.add(new int[0]);
            sprites.set(media.sprite(134), sprites.set(134, new int[0]));
            sounds.set(37, Arrays.stream(sounds.get(37)).map(n -> media.se(37, n)).toArray());
            voices.set(GenhaV2Media.VOICE, Arrays.stream(voices.set(6, new int[0])).map(media::voice).toArray());
        }
    }

    private void rebind(Waz.Skill skill) throws IOException {
        for (var phase : skill.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection()) {
            for (var event : unit.getSkillInfoObjectList()) bindEvent(event);
        }
    }

    private void bindEvent(SkillInfoObject event) throws IOException {
        if (event instanceof CEventWazaSelect ref) {
            int group = ref.getWazFileNo(), source = ref.getWazSequenceNo();
            if (group == 110) {
                ref.setWazFileNo(ACTION);
                if (source >= 12) ref.setWazSequenceNo(12 + equipment(source - 12));
                return;
            }
            // 原生公用特效和 Laser 67 的引用保留。禁止把透在 v2 中的私有动作接进来。
            if (group == 0 && (source == 98 || source == 104) || group == 6 && source == 67) return;
            for (var tail : TAILS) if (group == tail.group()) {
                int offset = source - tail.first();
                require(offset >= 0 && offset < tail.count(), "foreign projectile " + group + "/" + source);
                ref.setWazSequenceNo(starts.get(group) + offset);
                return;
            }
            throw new IOException("Unexpected Genha action reference " + group + "/" + source);
        } else if (event instanceof CEventEffect effect) {
            for (var part : effect.getCeventEffectUnitList()) bindEvent(part.getData());
        } else if (event instanceof CEventHit hit) {
            // Hit[16] is a nested action, even for an ordinary punch. Leaving
            // donor Tama02:115 here would launch a DX rocket on contact.
            for (var part : hit.getCeventHitUnitList()) bindEvent(part.getData());
        } else if (event instanceof CEventStatus status) {
            // Hit can also contain a status effect with its own WazaSelect.
            for (var part : status.getCeventStatusUnitList()) bindEvent(part.getData());
        } else if (event instanceof CEventSprite sprite) {
            sprite.setSpmFileSequence(media.sprite(sprite.getSpmFileSequence()));
        } else if (event instanceof CEventSe se) {
            for (byte[] bytes : se.getByteDataList()) {
                var b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                b.putInt(4, media.se(b.getInt(0), b.getInt(4)));
            }
        } else if (event instanceof CEventVoice voice) {
            for (byte[] bytes : voice.getByteDataList()) {
                var b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                require(b.getInt(0) == 6, "foreign voice group");
                b.putInt(0, GenhaV2Media.VOICE);
                b.putInt(4, media.voice(b.getInt(4)));
            }
        }
    }

    private <T> T read(Path path, String name, Class<T> type) throws IOException {
        return type.cast(io.parse(path.resolve(name).toString(), ENCODING).getData());
    }

    private void write(String name, Bsdx dto) throws IOException {
        io.generate(out.resolve(name).toString(), dto, ENCODING);
    }

    private static void require(boolean valid, String reason) throws IOException {
        if (!valid) throw new IOException("Genha v2.0.0: " + reason);
    }
}
