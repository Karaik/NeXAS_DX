package com.giga.nexas.transfer.bfe2bsdx.voice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.transfer.bfe2bsdx.BfeBatch;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** SLPM-65904 特典的 DAT 每组有八槽，共十三组。保持真实的分类号，不能按透的四槽表读取。 */
public final class NekoVoice {
    private static final Map<String, TrioVoice.Profile> PROFILES = Map.of(
            "Shindou", new TrioVoice.Profile("やかま進藤", "NSD", 59, "", Set.of()),
            "Kiyoka", new TrioVoice.Profile("清香", "NKY", 32, "", Set.of()),
            "Hiyori", new TrioVoice.Profile("まじかるひよりん", "NHY", 37, "", Set.of()),
            "Fau", new TrioVoice.Profile("ファウ", "NFA", 33, "", Set.of()));

    private NekoVoice() {}

    public static void install(BatVoiceGrp table, Mek mek, Waz waz, String name, Path media, Path output, JsonNode catalog)
            throws IOException {
        var batch = BfeBatch.NEKO;
        var profile = PROFILES.get(name);
        if (profile == null || table.getVoiceList().size() != batch.voiceBase() + batch.ordinalOf(name)
                || !"TOORU2".equals(table.getVoiceList().get(50).getCharacterCodeName())) {
            throw new IOException("Unexpected PS2 player voice group " + name);
        }
        var bank = load(media.resolve(name), name, profile);
        TrioVoice.installBank(table, mek, waz, name, bank, output, batch.finalVoiceCount(), profile,
                (row, fc, skill, group, voices, used) -> {
                    JsonNode calls = catalog.required("weapons").required(row).required("calls");
                    // Multi-stage FC can carry a separate shout at impact. Do not layer
                    // several PS2 rolls in one DX frame or start a voice in a missing phase.
                    int last = -1, count = 0;
                    for (var event : calls) {
                        int phase = event.required("phase").asInt();
                        int choice = event.required("choice").asInt();
                        var ids = voices.ids(event.required("category").asInt());
                        if (phase <= last || phase >= skill.getPhaseQuantity() || ids == null || ids.isEmpty()) continue;
                        if (choice >= 0 && choice < ids.size()) ids = List.of(ids.get(choice));
                        int rate = Math.max(1, Math.min(100, event.required("rate").asInt()));
                        TrioVoice.add(skill, phase, 0, group, ids, rate, fc, used);
                        last = phase;
                        if (++count == (fc ? 2 : 1)) break;
                    }
                    if (count == 0) {
                        TrioVoice.add(skill, 0, 0, group, voices.ids(fc ? 3 : 0), fc ? 100 : 25, fc, used);
                    }
                });
    }

    private static TrioVoice.Bank load(Path folder, String name, TrioVoice.Profile profile) throws IOException {
        var data = new ObjectMapper().readTree(folder.resolve("media.json").toFile());
        var clips = data.required("clips");
        if (!name.equals(data.required("role").asText()) || !profile.label().equals(data.required("pilot").asText())
                || clips.size() != profile.count()) throw new IOException("Wrong voice manifest for " + name);
        var bank = new TrioVoice.Bank();
        bank.character.setExistFlag(1);
        bank.character.setCharacterName(profile.label());
        bank.character.setCharacterCodeName(name.toUpperCase(Locale.ROOT));
        for (var clip : clips) {
            int category = clip.required("category").asInt();
            int choice = clip.required("choice").asInt();
            String file = String.format(Locale.ROOT, "Neko_%s_%03d.ogg", name, category * 8 + choice);
            Path audio = folder.resolve(file);
            var ids = bank.categories.computeIfAbsent(category, k -> new ArrayList<>());
            if (category < 0 || category >= 13 || choice != ids.size() || choice >= 8
                    || !file.equals(clip.required("audio").asText()) || !bank.audio.add(audio)
                    || !digest(audio).equals(clip.required("oggSha").asText())) {
                throw new IOException("Invalid PS2 audio slot " + file);
            }
            ids.add(bank.character.getVoices().size());
            var entry = new BatVoiceGrp.BatVoice();
            entry.setExistFlag(1);
            entry.setVoice(clip.required("alias").asText());
            entry.setVoiceCodeName(file.substring(0, file.length() - 4));
            entry.setVoiceFileName(entry.getVoiceCodeName());
            bank.character.getVoices().add(entry);
        }
        for (int id : List.of(0, 4, 5, 6, 7, 9, 11, 12)) {
            if (bank.ids(id) == null) throw new IOException("Missing voice class " + name + "/" + id);
        }
        // No dedicated escape/initializer category on this disc. Use the same
        // pilot's recovery and special calls. DX indexes exactly four combo tiers.
        bank.categories.putIfAbsent(1, bank.ids(6));
        bank.categories.putIfAbsent(2, bank.ids(12));
        bank.categories.putIfAbsent(3, bank.ids(11));
        bank.storyRows.put("COMBOEND", List.copyOf(bank.ids(0).subList(0, 4)));
        return bank;
    }

    private static String digest(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
