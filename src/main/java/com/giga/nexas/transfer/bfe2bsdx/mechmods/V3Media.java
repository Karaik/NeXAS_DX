package com.giga.nexas.transfer.bfe2bsdx.mechmods;

import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SeGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SpriteGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiBsdxBaselineBundle;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static com.giga.nexas.transfer.bfe2bsdx.mechmods.V3Files.check;

/** 按图集名、音效名和说话人重绑事件及 MEK 预载。保留游戏原有的空声组和已有角色。 */
final class V3Media {
    private static final int SE = 37, SORA = 6;
    private final Map<Integer, Integer> sprites = new HashMap<>();
    private final Map<V3Pilot, Map<Integer, Integer>> voices = new HashMap<>();
    private final int[] effects;
    private final int spriteCount;
    private final int voiceCount;

    V3Media(V3Files files, TsukuyomiBsdxBaselineBundle target) throws IOException {
        var sg = files.read("SpriteGroup.grp", SpriteGroupGrp.class).getSpriteList();
        var bv = files.read("BatVoice.grp", BatVoiceGrp.class);
        var dst = target.getSpriteGroupGrp().getSpriteList();
        var banks = target.getBatVoiceGrp().getVoiceList();
        check(dst.size() == 166 && banks.size() == 55 && bv.getVoiceTypeList().equals(
                target.getBatVoiceGrp().getVoiceTypeList()), "expected the four PS2 guests and TOORU2");
        for (var pilot : V3Pilot.values()) {
            if (pilot == V3Pilot.REIKA) continue;
            sheet(files, sg, dst, pilot, false);
            sheet(files, sg, dst, pilot, true);
            if (pilot != V3Pilot.TOORU) registerVoices(bv, banks, pilot);
        }
        // Both PS2 forms have identical 368 pages and 512 animation slots. Share the bitmap atlas
        // while keeping separate actor SPM names and preload indices.
        check("Leviathan.spm".equalsIgnoreCase(dst.get(V3Pilot.REIKA.body).getSpriteFileName()), "Reika body");
        files.write("Leviathan.spm", files.inherited("Leviathan2.spm", Spm.class));
        spriteCount = dst.size();
        voiceCount = banks.size();
        effects = sounds(files.read("SeGroup.grp", SeGroupGrp.class), target.getSeGroupGrp());
    }

    private void sheet(V3Files files, List<SpriteGroupGrp.SpriteGroupEntry> from,
                       List<SpriteGroupGrp.SpriteGroupEntry> to, V3Pilot actor, boolean effect) throws IOException {
        String suffix = effect ? "_Eft" : "";
        String original = actor.source + suffix + ".spm";
        String output = actor.file + suffix + ".spm";
        int slot = effect ? actor.effect : actor.body;
        int source = -1;
        for (int i = 0; i < from.size(); i++) {
            if (original.equalsIgnoreCase(from.get(i).getSpriteFileName())) {
                check(source < 0, "ambiguous sprite " + original);
                source = i;
            }
        }
        check(source >= 0 && sprites.putIfAbsent(source, slot) == null, "unregistered " + original);
        if (actor == V3Pilot.RENN && effect) {
            // 133 是ゲンハ特效，134 是原包空组。憐需要独立的光束与传送特效，
            // 不能替换玲佳和其他 PS2 机体共用的 TrioEft。
            var entry = from.get(source);
            check(to.get(slot).getExistFlag() == 0, "sprite slot " + slot);
            entry.setSpriteFileName(output);
            entry.setSpriteCodeName("LEVIATHAN2_EFT");
            to.set(slot, entry);
        } else {
            check(output.equalsIgnoreCase(to.get(slot).getSpriteFileName()), "occupied " + output);
        }

        // Battle, select and HUD sprites are separate resources. Only the battle pages belong here.
        var spm = files.read(original, Spm.class);
        String prefix = (actor.source + suffix + "_").toLowerCase(Locale.ROOT);
        for (var image : spm.getImageData()) {
            String name = image.getImageName();
            check(name.toLowerCase(Locale.ROOT).startsWith(prefix), "unexpected atlas " + name);
            String replacement = actor.file.toLowerCase(Locale.ROOT) + name.substring(actor.source.length());
            files.media(name, replacement);
            image.setImageName(replacement);
        }
        files.write(output, spm);
    }

    /** V3 uses Sora's bank. Keep each pilot's existing voice and story choices by filename. */
    private void registerVoices(BatVoiceGrp from, List<BatVoiceGrp.BatVoiceGroup> banks, V3Pilot actor)
            throws IOException {
        var calls = from.getVoiceList().get(SORA).getVoices();
        var installed = banks.get(actor.voice);
        check(actor.file.equalsIgnoreCase(installed.getCharacterCodeName()), "voice bank " + actor.voice);
        var ids = new HashMap<Integer, Integer>();
        voices.put(actor, ids);
        for (int n = 0; n < installed.getVoices().size(); n++) {
            String name = installed.getVoices().get(n).getVoiceFileName();
            if (actor == V3Pilot.RENN) {
                if (name.startsWith("RennStory")) continue;
                check(name.endsWith("_v1"), "unexpected voice " + name);
                name = name.substring(0, name.length() - 3);
            }
            int source = -1;
            for (int i = 0; i < calls.size(); i++) {
                if (name.equalsIgnoreCase(calls.get(i).getVoiceFileName())) source = i;
            }
            check(source >= 0 && ids.putIfAbsent(source, n) == null, "unresolved voice " + name);
        }
        check(ids.size() == (actor == V3Pilot.RENN ? 10 : 21), "voice count " + actor);
    }

    private static int[] sounds(SeGroupGrp from, SeGroupGrp to) throws IOException {
        var donor = from.getSeList().get(SE).getSeItems();
        var actual = to.getSeList().get(SE).getSeItems();
        var ids = new int[donor.size()];
        for (int i = 0; i < ids.length; i++) {
            String name = donor.get(i).getSeFileName();
            // The common prefix is identical. Some later names already exist as BFE3_, BFE4_ or BFE5_.
            if (i < 168) {
                check(Objects.equals(name, actual.get(i).getSeFileName()), "sound prefix " + i);
                ids[i] = i;
                continue;
            }
            int found = -1;
            for (int j = 0; j < actual.size(); j++) {
                String dest = actual.get(j).getSeFileName();
                if (name.equalsIgnoreCase(dest)) {
                    found = j;
                    break;
                }
                if (found < 0 && dest != null && dest.replaceFirst("^BFE[3456]_", "BFE_").equalsIgnoreCase(name)) {
                    found = j;
                }
            }
            check(found >= 0, "unresolved SE 37/" + i + " " + name);
            ids[i] = found;
        }
        return ids;
    }

    int sprite(V3Pilot owner, int id) {
        int mapped = sprites.getOrDefault(id, id);
        return owner == V3Pilot.REIKA && mapped == V3Pilot.RENN.body ? owner.body : mapped;
    }

    int sound(int group, int id) {
        return group == SE && id >= 0 ? effects[id] : id;
    }

    int voice(V3Pilot pilot, int group, int id) {
        var mapped = group == SORA && pilot != null ? voices.getOrDefault(pilot, Map.of()).get(id) : null;
        if (mapped == null) throw new IllegalArgumentException("Unbound " + pilot + " voice " + group + "/" + id);
        return mapped;
    }

    void rebind(V3Pilot pilot, Mek mek, Mek previous) throws IOException {
        // Preserve the installed ENTER, reinforcement, LOCKON and four indexed COMBOEND choices.
        // Tooru is voiced locally after these bindings. Its upstream MEK has no voice data.
        var info = previous.getMekVoiceInfo();
        check(info.getVersion() == pilot.voice && info.getTable().get(10).get(0).size() == 4,
                "invalid COMBOEND table for " + pilot.file);
        mek.setMekVoiceInfo(info);
        int row = 0;
        var regular = previous.getMekMaterialBlock().getRegularEntries();
        check(mek.getMekMaterialBlock().getRegularEntries().size() == regular.size(), "regular row count");
        for (var entry : mek.getMekMaterialBlock().getEntries()) {
            var old = entry.getSpriteGroups();
            var bound = empty(spriteCount);
            for (int i = 0; i < old.size(); i++) {
                if (old.get(i).length == 0) continue;
                int dest = sprite(pilot, i);
                check(bound.get(dest).length == 0 && (i < 133 || dest == pilot.body || dest == pilot.effect),
                        "foreign preload " + pilot.file + "/" + i);
                bound.set(dest, old.get(i));
            }
            entry.setSpriteGroups(bound);
            var se = entry.getSeGroups();
            se.set(SE, Arrays.stream(se.get(SE)).map(i -> sound(SE, i)).sorted().distinct().toArray());
            var clips = entry.getVoiceGroups();
            var binding = empty(voiceCount);
            if (row < regular.size()) {
                binding.set(pilot.voice, regular.get(row).getVoiceGroups().get(pilot.voice));
            } else if (pilot != V3Pilot.TOORU && pilot != V3Pilot.REIKA) {
                binding.set(pilot.voice, Arrays.stream(clips.get(SORA))
                        .map(i -> voice(pilot, SORA, i)).sorted().distinct().toArray());
            }
            entry.setVoiceGroups(binding);
            row++;
        }
    }

    private static List<int[]> empty(int count) {
        var slots = new ArrayList<int[]>(count);
        for (int i = 0; i < count; i++) slots.add(new int[0]);
        return slots;
    }
}
