package com.giga.nexas.transfer.bfe2bsdx.voice;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bfe.BfeVoiceBank;
import com.giga.nexas.dto.bfe.BfeWaz;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.Mek.MekVoiceInfo;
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
import java.util.Set;
import java.util.TreeSet;

/** 给独立的透副本重建语音。原版机体和 ProgramMaterial 的组数由合包阶段统一补齐。 */
public final class TooruVoiceInstaller {
    private static final String CODE = "TOORU";
    private static final int VOICE_SLOT = 53;
    private static final List<Integer> ATTACK = List.of(0, 1, 2, 3);
    private static final List<Integer> COUNTER = List.of(6, 7);
    private static final List<Integer> SUPER = List.of(8, 9);
    // 20 选机、21 初始化器、22 锁定、23 增援。提取方法见 tools/bfe_source/run.py dialogue voices。
    private static final List<String> STORY = List.of("500008", "604020", "633004", "743018");
    private static final List<String> STORY_RESERVE = List.of("630062", "538030", "646022", "674000");

    private TooruVoiceInstaller() {}

    public static List<Path> install(Mek mek, Waz waz, BatVoiceGrp voices, Path bfeInputs, Path audioDir) throws IOException {
        var source = BfeWaz.read(bfeInputs.resolve("waz/TOORU.WAZ"));
        var files = register(voices, bfeInputs, audioDir);
        int group = groupIndex(voices, CODE);
        var block = mek.getMekMaterialBlock();
        for (var entry : block.getEntries()) {
            // v1.1.0 的 2、7、8、9 行还预载着模板甲的声音。
            var groups = entry.getVoiceGroups();
            groups.clear();
            for (int i = 0; i < voices.getVoiceList().size(); i++) groups.add(new int[0]);
        }
        installNativeVoices(mek, voices, group);
        for (var weapon : mek.getMekWeaponInfoMap().entrySet()) {
            int row = weapon.getKey();
            var skill = waz.getSkillList().get(weapon.getValue().getWazSequence());
            for (var phase : skill.getPhasesInfo()) {
                phase.getSkillUnitCollection().removeIf(unit -> unit.getUnitQuantity() == VOICE_SLOT);
            }
            Set<Integer> ids = new TreeSet<>();
            if (row < 63) {
                // 发行版每件常规武装只保留 BFE 的 Lv3。
                var action = source.getActions().get(row * 3 + 2);
                installAttack(skill, group, row, action, ids);
            } else if (row == 65) {
                // 原盘 191..212 没有独立喊招事件，标记导弹仅在可选等级发射时触发。
                add(skill, 0, eventFrame(skill, 0, 1), group, ATTACK, 30, ids);
            } else if (weapon.getValue().getWeaponCategory() == 1) {
                // 所有 FC 共用超技发动语音。只放在入口，后续连段、循环不重入。
                add(skill, 0, 0, group, SUPER, 100, ids);
            } else if (row == 87) {
                add(skill, 0, 0, group, List.of(21), 100, ids);
            }
            block.getTrailingEntries().get(row).getVoiceGroups().set(group, toArray(ids));
        }
        return files;
    }

    /** 0～19 为战斗语音，20～23 为剧情短句。只有这一组参与演出。 */
    public static List<Path> register(BatVoiceGrp voices, Path bfeInputs, Path audioDir) throws IOException {
        return registerGroup(voices, bfeInputs, audioDir, CODE, "相馬　透", 20, STORY);
    }

    /** 单独登记机械声和原来配给它的剧情短句。由最终合包调用，不占用后续机体的组号。 */
    public static List<Path> registerReserve(BatVoiceGrp voices, Path bfeInputs, Path audioDir) throws IOException {
        return registerGroup(voices, bfeInputs, audioDir, "TOORU2", "相馬　透（予備）", 9, STORY_RESERVE);
    }

    private static List<Path> registerGroup(BatVoiceGrp voices, Path bfeInputs, Path audioDir, String code,
                                            String name, int battleCount, List<String> story) throws IOException {
        var index = new ObjectMapper().readTree(bfeInputs.resolve("voice-index.json").toFile());
        var audio = new HashMap<String, String>();
        for (var clip : index.required("clips")) {
            audio.put(clip.required("alias").asText(), clip.required("audio").asText());
        }
        var character = new BatVoiceGrp.BatVoiceGroup();
        character.setExistFlag(1);
        character.setCharacterName(name);
        character.setCharacterCodeName(code);
        var files = new LinkedHashSet<Path>();
        // 原盘两张表按事件分类排序。第 7 类登场使用 09，第 9 类 KO 使用 08。
        registerBattle(character, files, audioDir, bfeInputs.resolve("dat/" + code + ".DAT"), audio, battleCount);
        registerStory(character, files, audioDir, story);

        int group = groupIndex(voices, code);
        if (group == voices.getVoiceList().size()) voices.getVoiceList().add(character);
        else voices.getVoiceList().set(group, character);
        return List.copyOf(files);
    }

    private static void registerBattle(BatVoiceGrp.BatVoiceGroup character, Set<Path> files, Path audioDir,
                                       Path table, java.util.Map<String, String> audio, int expected) throws IOException {
        int start = files.size();
        for (var alias : BfeVoiceBank.read(table).getSlots()) {
            if (alias.isEmpty()) continue;
            var file = audio.get(alias);
            if (file == null) throw new IOException("Missing Tooru voice mapping " + alias);
            addClip(character, files, audioDir.resolve(file), alias, alias.replace(".wav", ""));
        }
        if (files.size() - start != expected) throw new IOException("Unexpected Tooru voice count in " + table);
    }

    private static void registerStory(BatVoiceGrp.BatVoiceGroup character, Set<Path> files, Path audioDir,
                                      List<String> story) throws IOException {
        for (String id : story) {
            String name = "TooruStory" + id;
            addClip(character, files, audioDir.resolve("story").resolve(name + ".ogg"), name, name);
        }
    }

    private static void addClip(BatVoiceGrp.BatVoiceGroup character, Set<Path> files, Path file,
                                String alias, String codeName) throws IOException {
        if (!Files.isRegularFile(file) || !files.add(file)) throw new IOException("Missing or repeated Tooru clip " + file);
        var voice = new BatVoiceGrp.BatVoice();
        voice.setExistFlag(1);
        voice.setVoice(alias);
        voice.setVoiceCodeName(codeName);
        voice.setVoiceFileName(file.getFileName().toString().replace(".ogg", ""));
        character.getVoices().add(voice);
    }

    private static int groupIndex(BatVoiceGrp voices, String code) {
        var groups = voices.getVoiceList();
        for (int i = 0; i < groups.size(); i++) {
            if (code.equalsIgnoreCase(groups.get(i).getCharacterCodeName())) return i;
        }
        return groups.size();
    }

    private static void installNativeVoices(Mek mek, BatVoiceGrp voices, int group) {
        var info = new MekVoiceInfo();
        info.setVersion(group);
        info.setBuiltinEmotionCount(voices.getVoiceTypeList().size());
        String[] names = {"HAPPY", "DEFAULT", "ANGLY"};
        String[] labels = {"楽しみ", "通常", "怒り"};
        for (int i = 0; i < names.length; i++) {
            var slot = new MekVoiceInfo.VoiceSlot();
            slot.setName(names[i]);
            slot.setToken(labels[i]);
            info.getVoiceSlots().add(slot);
        }
        Set<Integer> loaded = new TreeSet<>();
        for (var type : voices.getVoiceTypeList()) {
            List<Integer> ids = switch (type.getVoiceTypeCodeName()) {
                case "DAM_S" -> List.of(10, 11);
                case "DAM_L", "WEEKPOINT" -> List.of(12, 13);
                case "WAKEUP" -> List.of(14, 15);
                case "KO" -> List.of(18, 19);
                case "ESCAPE" -> List.of(4, 5);
                case "COUNTER" -> COUNTER;
                case "ENTER" -> List.of(16, 17);
                case "LOCKON" -> List.of(22);
                case "REINFORCE" -> List.of(16, 17, 23);
                // 61B640 根据连段伤害指定序号 0..3，65C03E 直接使用查表结果。按档位用四条攻击语音。
                case "COMBOEND" -> ATTACK;
                default -> List.of();
            };
            var row = new ArrayList<List<MekVoiceInfo.Entry>>();
            for (int i = 0; i < names.length; i++) {
                // 7A90CE/7A90F6 仅在正常选机确认时按 [6][0] 选一条。战斗同槽共享入场短句。
                var choices = i == 0 && "ENTER".equals(type.getVoiceTypeCodeName()) ? List.of(20) : ids;
                loaded.addAll(choices);
                var cell = new ArrayList<MekVoiceInfo.Entry>();
                for (int id : choices) {
                    var entry = new MekVoiceInfo.Entry();
                    entry.setVoiceType(-1);
                    entry.setGroupId(id);
                    entry.setWeight(100 / choices.size() + (cell.size() < 100 % choices.size() ? 1 : 0));
                    cell.add(entry);
                }
                row.add(cell);
            }
            info.getTable().add(row);
        }
        mek.setMekVoiceInfo(info);
        var regular = mek.getMekMaterialBlock().getRegularEntries();
        for (int slot = 0; slot < names.length; slot++) {
            regular.get(7 + slot).getVoiceGroups().set(group, toArray(loaded));
        }
    }

    private static void installAttack(Waz.Skill skill, int group, int row, BfeWaz.Action source, Set<Integer> used) {
        for (int phase = 0; phase < source.getPhases().size(); phase++) {
            var events = source.getPhases().get(phase).getEvents();
            for (int i = 0; i < events.size(); i++) {
                var voice = events.get(i).getVoice();
                if (voice == null) continue;
                // 重力场地面 T1 与 T2 相距仅 18 帧，短于首句的 48 帧。空地均走 T2。
                if (row == 62 && phase == 1) continue;
                List<Integer> ids = attackIds(row, voice);
                if (ids.isEmpty()) continue;
                // 直拳、加特林炮原 T0 在发行版拆成地面/空中两条分支，T0 只做跳转。
                // 摇摆钢丝同样有第二套动作，T4 对应 T1。两条路径互斥。
                var targets = switch (row) {
                    case 1, 35 -> List.of(1, 2);
                    case 28 -> List.of(1, 4);
                    default -> List.of(phase);
                };
                for (int turn : targets) {
                    add(skill, turn, eventFrame(skill, turn, i), group, ids, voice.getProbability(), used);
                }
            }
        }
    }

    private static List<Integer> attackIds(int row, BfeWaz.Voice voice) {
        int category = voice.getCategory(), choice = voice.getChoice();
        if (category == 0 && choice >= 0 && choice < 4) return List.of(choice);
        // 七个指定值均没有可直接索引的文件。以下为 DX 适配，不推断 PS2 对指定号 4/5 的解释。
        if (category == 0 && choice == 4 && (row == 23 || row == 24)) return ATTACK;
        if (category == 11 && choice == 5 && row == 46) return ATTACK;
        if (category == 11 && choice == 5 && (row == 56 || row == 57)) return COUNTER;
        if (category == 11 && choice == 3 && row == 16) return List.of();
        if (category == 10 && choice == 5 && row == 20) return List.of();
        throw new IllegalArgumentException("Tooru row " + row + " unknown voice " + category + "/" + choice);
    }

    private static int eventFrame(Waz.Skill skill, int turn, int event) {
        if (event == 0) return 0;
        // 源事件 1 从第二个动画开始。同一动画的各图案在 DX 中各占一条精灵事件。
        var sprites = skill.getPhasesInfo().get(turn).getSkillUnitCollection().stream()
                .filter(unit -> unit.getUnitQuantity() == 0).findFirst().orElseThrow().getSkillInfoObjectList();
        var first = (CEventSprite) sprites.get(0);
        for (var obj : sprites) {
            var sprite = (CEventSprite) obj;
            if (!first.getActionGroupNumber().equals(sprite.getActionGroupNumber())) return sprite.getStartFrame();
        }
        // DD 导弹 T1 两个事件合在同一动画的连续图案中。
        return sprites.get(event).getStartFrame();
    }

    private static void add(Waz.Skill skill, int turn, int frame, int group, List<Integer> ids,
                            int probability, Set<Integer> used) {
        var voice = new CEventVoice(24);
        voice.setSlotNum(VOICE_SLOT);
        voice.setStartFrame(frame);
        voice.setEndFrame(frame);
        voice.setInt1(0);
        voice.setInt2(0);
        voice.setInt3(SUPER.equals(ids) || ids.contains(21) ? 3 : 8);
        voice.setResult(ids.size());
        for (int i = 0; i < ids.size(); i++) {
            int weight = probability / ids.size() + (i < probability % ids.size() ? 1 : 0);
            voice.getByteDataList().add(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(group).putInt(ids.get(i)).putInt(weight).array());
        }
        used.addAll(ids);
        var unit = new SkillUnit(VOICE_SLOT, "ボイス");
        unit.getSkillInfoObjectList().add(voice);
        skill.getPhasesInfo().get(turn).getSkillUnitCollection().add(unit);
    }

    private static int[] toArray(Set<Integer> values) {
        return values.stream().mapToInt(Integer::intValue).toArray();
    }
}
