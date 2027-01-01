package com.giga.nexas.transfer.bfe2bsdx.voice;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.transfer.bfe2bsdx.voice.TrioVoice.Bank;
import com.giga.nexas.transfer.bfe2bsdx.voice.TrioVoice.Profile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import static com.giga.nexas.transfer.bfe2bsdx.voice.TrioVoice.add;
import static com.giga.nexas.transfer.bfe2bsdx.voice.TrioVoice.frame;

/** Separate SLPM-65904 pilot banks for the two Leviathan forms. */
public final class LeviathanVoice {
    private static final Profile REIKA = new Profile("橘 玲佳", "BLV", 15, "", Set.of(), "Reika", Set.of());
    private static final Profile RENN = new Profile("水坂 憐", "BL2", 10, "", Set.of(), "Renn", Set.of(0, 1, 2));

    private LeviathanVoice() {}

    public static void install(BatVoiceGrp table, Mek mek, Waz waz, String name, Path media, Path output)
            throws IOException {
        var groups = table.getVoiceList();
        boolean first = "Leviathan".equals(name);
        if (!(first || "Leviathan2".equals(name)) || groups.size() != (first ? 48 : 49)
                || !"TUKINA".equals(groups.get(47).getCharacterCodeName())
                || !first && !"LEVIATHAN".equals(groups.get(48).getCharacterCodeName())) {
            throw new IOException("Expected ordered Leviathan voice groups after Tukina for " + name);
        }
        var profile = first ? REIKA : RENN;
        var bank = TrioVoice.load(media.resolve(name), output, name, profile);
        if (!first) addRennStory(bank, media.resolve(name), output);
        TrioVoice.installBank(table, mek, waz, name, bank, output, 50, profile,
                first ? LeviathanVoice::reika : LeviathanVoice::renn);
    }

    /** 玲佳的独立语音组已经由 Eight 注册。沿用原盘触发点，在 v3 的实际动画帧上发声。 */
    public static void restoreReika(Mek mek, Waz waz) {
        int group = mek.getMekVoiceInfo().getVersion();
        if (group != 48 || mek.getMekWeaponInfoMap().size() != 17) {
            throw new IllegalArgumentException("Expected Reika's existing PS2 loadout");
        }
        var entries = mek.getMekMaterialBlock().getTrailingEntries();
        for (var row : mek.getMekWeaponInfoMap().entrySet()) {
            var skill = waz.getSkillList().get(row.getValue().getWazSequence());
            var used = new java.util.TreeSet<Integer>();
            int i = row.getKey();
            if (i == 16) add(skill, 0, 0, group, List.of(4), 100, true, used);
            else if (i == 12 || i == 13) add(skill, 0, 0, group, List.of(5, 6), 100, true, used);
            else reikaAttack(i, skill, group, List.of(0, 1, 2), used);
            entries.get(i).getVoiceGroups().set(group, used.stream().mapToInt(Integer::intValue).toArray());
        }
    }

    static void addRennStory(Bank bank, Path directory, Path output) throws IOException {
        // 6 是 REN01A.BIN 中自报姓名的水坂憐。只取她本人的四条完整短句，保留原 DAT 顺序。
        var expected = Set.of("108472", "109682", "109196", "108491");
        var ids = new HashMap<String, Integer>();
        var clips = new ObjectMapper().readTree(directory.resolve("renn-story.json").toFile()).required("clips");
        if (!clips.isArray() || clips.size() != expected.size()) throw new IOException("Incomplete Renn story cues");
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        for (var clip : clips) {
            String id = clip.required("id").asText();
            String name = "RennStory" + id;
            String file = name + ".ogg";
            if (!expected.contains(id) || ids.containsKey(id) || clip.path("speaker").asInt(-1) != 6
                    || !file.equals(clip.path("audio").asText())) throw new IOException("Wrong Renn story cue " + id);
            Path source = directory.resolve(file);
            if (Files.exists(output.resolve(file)) || !bank.audio.add(source)
                    || !HexFormat.of().formatHex(sha.digest(Files.readAllBytes(source))).equals(clip.path("oggSha").asText())) {
                throw new IOException("Changed or conflicting Renn audio " + file);
            }
            var voice = new BatVoiceGrp.BatVoice();
            voice.setExistFlag(1);
            voice.setVoice(name);
            voice.setVoiceCodeName(name);
            voice.setVoiceFileName(name);
            ids.put(id, bank.character.getVoices().size());
            bank.character.getVoices().add(voice);
        }
        // 「永遠の世界」即使在预览已回待机后仍会按伤害查询第 10 行第 3 档。
        // 四档是直接下标访问，空行会崩溃。交替用「うんっ！」「うん……！」。
        int first = ids.get("108472"), second = ids.get("109682");
        bank.storyRows.put("COMBOEND", List.of(first, second, first, second));
        bank.storyRows.put("ESCAPE", List.of(ids.get("108491")));
        bank.storyRows.put("LOCKON", List.of(ids.get("109196")));
    }

    private static void reika(int row, boolean fc, Waz.Skill skill, int group, Bank bank, Set<Integer> used) {
        if (fc) {
            add(skill, 0, 0, group, bank.ids(3), 100, true, used);
            return;
        }
        reikaAttack(row, skill, group, bank.ids(0), used);
    }

    private static void reikaAttack(int row, Waz.Skill skill, int group, List<Integer> attack, Set<Integer> used) {
        // 星 and 月 call once at entry to the attack phase. The ranged actions
        // start their call on the second animation, after the charge.
        switch (row) {
            case 0, 1 -> add(skill, 2, 0, group, attack, 20, false, used);
            case 4, 10, 11, 14, 15 -> { } // No call on the original movement or trap actions.
            default -> {
                int animation = switch (row) {
                    case 2, 3 -> 116;
                    case 5 -> 122;
                    case 6 -> 126;
                    case 7 -> 130;
                    case 8 -> 136;
                    case 9 -> 142;
                    default -> throw new IllegalArgumentException("Unexpected Reika row " + row);
                };
                add(skill, 0, frame(skill, animation), group, attack, row == 8 ? 20 : 10, false, used);
            }
        }
    }

    private static void renn(int row, boolean fc, Waz.Skill skill, int group, Bank bank, Set<Integer> used) {
        // No regular attack, evade or counter aliases in LEVIATHAN2.DAT.
        // 永遠の世界 has separate wakeup and finish branches. Announce its
        // category 11 call once at FC entry so no branch adds a second voice.
        if (fc) add(skill, 0, 0, group, bank.ids(row == 12 ? 11 : 3), 100, true, used);
    }
}
