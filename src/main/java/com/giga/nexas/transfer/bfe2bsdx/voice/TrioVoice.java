package com.giga.nexas.transfer.bfe2bsdx.voice;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.mek.Mek.MekVoiceInfo;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSprite;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVoice;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Rebuild the three independent player banks, native voice rows and equipment preload lists. */
public final class TrioVoice {
    private static final int SLOT = 53;
    private static final int GROUP_COUNT = 45;
    private static final List<String> NAMES = List.of("Genha", "Yagisawa", "Bachelor");
    private static final List<Profile> PROFILES = List.of(
            new Profile("ゲンハ", "BGH", 20, "", Set.of()),
            new Profile("八木澤 宗次", "BYS", 15, "", Set.of()),
            new Profile("バチェラ", "BBC", 22, "BACHELOR2.DAT", Set.of(3, 11)));

    record Profile(String label, String prefix, int count, String alternate, Set<Integer> categories,
                   String speaker, Set<Integer> silent) {
        Profile(String label, String prefix, int count, String alternate, Set<Integer> categories) {
            this(label, prefix, count, alternate, categories, "", Set.of());
        }
    }

    @FunctionalInterface
    interface Calls {
        void install(int row, boolean fc, Waz.Skill skill, int group, Bank bank, Set<Integer> used);
    }

    private TrioVoice() {}

    public static void install(BatVoiceGrp table, Mek mek, Waz waz, String name, Path media, Path output)
            throws IOException {
        int index = NAMES.indexOf(name);
        int group = table.getVoiceList().size();
        require(index >= 0 && group == 42 + index && "TOORU".equals(table.getVoiceList().get(41).getCharacterCodeName()),
                "expected Tooru and ordered trio groups before " + name);
        installBank(table, mek, waz, name, media, output, GROUP_COUNT, PROFILES.get(index),
                (row, fc, skill, id, bank, used) -> {
                    if (fc) {
                        // The merged ring-bit equipment came from BACHELOR_BOSS.DAT (= BACHELOR2.DAT).
                        add(skill, 0, 0, id, bank.ids(index == 2 && row >= 18 ? 15 : 3), 100, true, used);
                    } else {
                        normal(index, row, skill, id, bank, used);
                    }
                });
    }

    static void installBank(BatVoiceGrp table, Mek mek, Waz waz, String name, Path media, Path output,
                            int groupCount, Profile profile, Calls calls) throws IOException {
        installBank(table, mek, waz, name, load(media.resolve(name), output, name, profile), output,
                groupCount, profile, calls);
    }

    static void installBank(BatVoiceGrp table, Mek mek, Waz waz, String name, Bank bank, Path output,
                            int groupCount, Profile profile, Calls calls) throws IOException {
        int group = table.getVoiceList().size();
        require("ENTER".equals(table.getVoiceTypeList().get(6).getVoiceTypeCodeName()), "selection voice row moved");
        var material = mek.getMekMaterialBlock();
        require(material.getRegularEntries().size() == 10
                && material.getTrailingEntries().size() == mek.getMekWeaponInfoMap().size(), "material count " + name);
        for (var entry : material.getEntries()) {
            var groups = entry.getVoiceGroups();
            require(groups.size() == groupCount, "expected " + groupCount + " material groups for " + name);
            for (int i = 0; i < groups.size(); i++) groups.set(i, new int[0]);
        }
        nativeVoices(table, mek, group, bank);
        // The first twelve movement and damage skills also descend from Tooru.
        for (var skill : waz.getSkillList()) {
            for (var phase : skill.getPhasesInfo()) {
                phase.getSkillUnitCollection().removeIf(u -> u.getUnitQuantity() == SLOT);
            }
        }
        for (var item : mek.getMekWeaponInfoMap().entrySet()) {
            int row = item.getKey();
            var weapon = item.getValue();
            var skill = waz.getSkillList().get(weapon.getWazSequence());
            Set<Integer> used = new TreeSet<>();
            boolean initializer = "INITIALIZER".equals(skill.getSkillNameEnglish());
            require(initializer || String.format(Locale.ROOT, "%s%03d", profile.prefix(), row)
                    .equals(skill.getSkillNameEnglish()), "unexpected equipment mapping " + name + "/" + row);
            if (initializer) {
                if (!bank.ids(2).isEmpty()) add(skill, 0, 0, group, bank.ids(2), 100, true, used);
            } else {
                calls.install(row, weapon.getWeaponCategory() == 1, skill, group, bank, used);
            }
            material.getTrailingEntries().get(row).getVoiceGroups().set(group, array(used));
        }
        Files.createDirectories(output);
        for (Path source : bank.audio) Files.copy(source, output.resolve(source.getFileName()));
        table.getVoiceList().add(bank.character);
    }

    static final class Bank {
        final BatVoiceGrp.BatVoiceGroup character = new BatVoiceGrp.BatVoiceGroup();
        final Map<Integer, List<Integer>> categories = new HashMap<>();
        // DX 专用行不写回 PS2 的 DAT 类别，避免连段收尾台词串到普通攻击或初始化器。
        final Map<String, List<Integer>> storyRows = new HashMap<>();
        final Set<Path> audio = new LinkedHashSet<>();

        List<Integer> ids(int category) {
            return categories.get(category);
        }
    }

    static Bank load(Path directory, Path output, String name, Profile profile) throws IOException {
        var data = new ObjectMapper().readTree(directory.resolve("media.json").toFile());
        require(name.equals(data.required("role").asText()), "wrong media for " + name);
        String code = name.toUpperCase(Locale.ROOT);
        String speaker = profile.speaker().isEmpty() ? name : profile.speaker();
        require(speaker.equals(data.path("speaker").asText(name)), "wrong voice actor for " + name);
        Bank bank = new Bank();
        bank.character.setExistFlag(1);
        bank.character.setCharacterName(profile.label());
        bank.character.setCharacterCodeName(code);
        for (var clip : data.required("clips")) {
            if (clip.required("variant").asInt() != 1) continue;
            String table = clip.required("bank").asText();
            int category = clip.required("category").asInt();
            require(category >= 0 && category < 12, "invalid category for " + name);
            if (!table.isEmpty() && profile.alternate().equals(table)) {
                if (!profile.categories().contains(category)) continue;
                category += 12;
            } else {
                require(table.equals(code + ".DAT"), "unexpected voice bank " + table);
            }
            String alias = clip.required("alias").asText();
            String audio = clip.required("audio").asText();
            require(alias.matches(speaker + "[0-9]{4}\\.wav") && audio.equals(alias.replace(".wav", "_v1.ogg")),
                    "unexpected voice name " + audio);
            Path file = directory.resolve(audio);
            require(Files.isRegularFile(file) && bank.audio.add(file) && Files.notExists(output.resolve(audio)),
                    "missing or conflicting voice " + audio);
            var ids = bank.categories.computeIfAbsent(category, k -> new ArrayList<>());
            require(ids.size() == clip.required("choice").asInt(), "non-contiguous choices " + alias);
            ids.add(bank.character.getVoices().size());
            var voice = new BatVoiceGrp.BatVoice();
            voice.setExistFlag(1);
            voice.setVoice(alias);
            voice.setVoiceCodeName(alias.replace(".wav", ""));
            voice.setVoiceFileName(audio.replace(".ogg", ""));
            bank.character.getVoices().add(voice);
        }
        require(bank.audio.size() == profile.count(), "voice count " + name);
        for (int category : profile.silent()) {
            require(bank.categories.putIfAbsent(category, List.of()) == null, "unexpected call for " + name);
        }
        for (int category : List.of(0, 1, 2, 3, 4, 5, 6, 7, 9)) {
            require(bank.categories.containsKey(category), "missing voice category " + category + " for " + name);
        }
        return bank;
    }

    private static void nativeVoices(BatVoiceGrp table, Mek mek, int group, Bank bank) throws IOException {
        var info = new MekVoiceInfo();
        info.setVersion(group);
        info.setBuiltinEmotionCount(table.getVoiceTypeList().size());
        String[] names = {"HAPPY", "DEFAULT", "ANGLY"};
        String[] labels = {"楽しみ", "通常", "怒り"};
        for (int i = 0; i < names.length; i++) {
            var slot = new MekVoiceInfo.VoiceSlot();
            slot.setName(names[i]);
            slot.setToken(labels[i]);
            info.getVoiceSlots().add(slot);
        }
        // DX indexes COMBOEND by damage tier (0..3). The first trio splits
        // attacks across DAT categories 0 and 11. Quwon's 11 is an FC instead.
        var combo = new ArrayList<>(bank.storyRows.getOrDefault("COMBOEND", bank.ids(0)));
        if (!combo.isEmpty() && combo.size() < 4) {
            // Ayane and Reika have two and three attack calls. Cycle them through all tiers.
            if (bank.categories.containsKey(11)) {
                combo.addAll(bank.ids(11));
            } else {
                var attacks = bank.ids(0);
                while (combo.size() < 4) combo.add(attacks.get(combo.size() % attacks.size()));
            }
        }
        require(combo.size() == 4, "expected four combo calls for " + bank.character.getCharacterCodeName());
        require("COMBOEND".equals(table.getVoiceTypeList().get(10).getVoiceTypeCodeName()),
                "combo ending voice row moved");
        Set<Integer> loaded = new TreeSet<>();
        for (var type : table.getVoiceTypeList()) {
            List<Integer> ids = switch (type.getVoiceTypeCodeName()) {
                case "DAM_S" -> bank.ids(4);
                case "DAM_L", "WEEKPOINT" -> bank.ids(5);
                case "WAKEUP" -> bank.ids(6);
                case "KO" -> bank.ids(9);
                case "ESCAPE" -> bank.storyRows.getOrDefault("ESCAPE", bank.ids(1));
                case "COUNTER" -> bank.ids(2);
                case "LOCKON" -> bank.storyRows.getOrDefault("LOCKON", bank.ids(2));
                // DX also plays ENTER[0] on selection confirmation.
                case "ENTER" -> bank.ids(7);
                case "REINFORCE" -> bank.categories.getOrDefault(12 + 7, bank.ids(7));
                case "COMBOEND" -> combo;
                default -> List.of();
            };
            loaded.addAll(ids);
            var row = new ArrayList<List<MekVoiceInfo.Entry>>();
            for (int i = 0; i < names.length; i++) {
                var cell = new ArrayList<MekVoiceInfo.Entry>();
                for (int id : ids) {
                    var entry = new MekVoiceInfo.Entry();
                    entry.setVoiceType(-1);
                    entry.setGroupId(id);
                    entry.setWeight(weight(100, ids.size(), cell.size()));
                    cell.add(entry);
                }
                row.add(cell);
            }
            info.getTable().add(row);
        }
        mek.setMekVoiceInfo(info);
        for (int i = 7; i < 10; i++) {
            mek.getMekMaterialBlock().getRegularEntries().get(i).getVoiceGroups().set(group, array(loaded));
        }
    }

    /** SLPM-65904 voice_kind, voice_no and voice_rate mapped to the merged equipment rows.
     * The auxiliary MOGI and BOSS rows start at 25 and 18, respectively. */
    private static void normal(int index, int row, Waz.Skill skill, int group, Bank bank, Set<Integer> used) {
        List<Integer> attack = bank.ids(0);
        switch (index) {
            case 0 -> {
                switch (row) {
                    case 3 -> {
                        add(skill, 0, 0, group, attack, 20, false, used);
                        add(skill, 2, 0, group, attack, 20, false, used);
                    }
                    case 4 -> add(skill, 2, 0, group, attack, 20, false, used);
                    case 8, 9 -> add(skill, 0, 0, group, attack, 100, false, used);
                    case 15 -> add(skill, 1, 0, group, bank.ids(11), 20, false, used);
                    case 16 -> add(skill, 0, 0, group, List.of(bank.ids(6).get(2)), 40, false, used);
                    default -> add(skill, 1, 0, group, attack, 20, false, used);
                }
            }
            case 1 -> {
                switch (row) {
                    case 0 -> {
                        // 短打 starts on the second animation. The preceding animation spans two sprite patterns.
                        add(skill, 0, frame(skill, 116), group, attack, 30, false, used);
                    }
                    case 4, 5, 15 -> { } // No voice event in these source actions.
                    case 7 -> add(skill, 0, 0, group, attack, 50, false, used);
                    case 16 -> add(skill, 1, 0, group, bank.ids(11), 50, false, used);
                    default -> {
                        int chance = switch (row) {
                            case 1, 9 -> 40;
                            case 2, 11, 13, 25, 26, 27 -> 60;
                            case 3, 20, 21, 28 -> 50;
                            case 12 -> 80;
                            default -> 70;
                        };
                        add(skill, 1, 0, group, attack, chance, false, used);
                        if (row == 14) add(skill, 2, 0, group, attack, 70, false, used);
                    }
                }
            }
            case 2 -> {
                switch (row) {
                    case 0, 1 -> add(skill, 0, 0, group, attack, 20, false, used);
                    case 2 -> add(skill, 0, 0, group, attack, 30, false, used);
                    case 3 -> add(skill, 0, 0, group, attack, 50, false, used);
                    case 4, 20 -> { } // No voice event in these source actions.
                    case 5, 6, 7 -> add(skill, 1, 0, group, attack, 20, false, used);
                    case 16 -> add(skill, 0, 0, group, List.of(bank.ids(2).get(1)), 100, false, used);
                    case 18, 19 -> {
                        add(skill, 0, 0, group, attack, 50, false, used);
                        add(skill, 1, 0, group, attack, 40, false, used);
                    }
                    default -> add(skill, 1, 0, group, bank.ids(row >= 18 ? 23 : 11), 20, false, used);
                }
            }
            default -> throw new IllegalArgumentException("Unexpected voice group " + group);
        }
    }

    static int frame(Waz.Skill skill, int animation) {
        return skill.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == 0).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(CEventSprite.class::cast).filter(s -> s.getActionGroupNumber() == animation)
                .findFirst().orElseThrow().getStartFrame();
    }

    static void add(Waz.Skill skill, int phase, int frame, int group, List<Integer> ids, int chance,
                    boolean priority, Set<Integer> used) {
        var voice = new CEventVoice(24);
        voice.setSlotNum(SLOT);
        voice.setStartFrame(frame);
        voice.setEndFrame(frame);
        voice.setInt1(0);
        voice.setInt2(0);
        voice.setInt3(priority ? 3 : 8);
        voice.setResult(ids.size());
        for (int i = 0; i < ids.size(); i++) {
            voice.getByteDataList().add(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(group).putInt(ids.get(i)).putInt(weight(chance, ids.size(), i)).array());
        }
        used.addAll(ids);
        var unit = new SkillUnit(SLOT, "ボイス");
        unit.getSkillInfoObjectList().add(voice);
        skill.getPhasesInfo().get(phase).getSkillUnitCollection().add(unit);
    }

    private static int weight(int chance, int count, int i) {
        return chance / count + (i < chance % count ? 1 : 0);
    }

    private static int[] array(Set<Integer> values) {
        return values.stream().mapToInt(Integer::intValue).toArray();
    }

    private static void require(boolean valid, String reason) throws IOException {
        if (!valid) throw new IOException("Trio voice - " + reason);
    }
}
