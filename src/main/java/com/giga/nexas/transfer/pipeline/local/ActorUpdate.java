package com.giga.nexas.transfer.pipeline.local;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/** 只接受已重绑的单机体变更。影响其他文件引用的表结构由完整流水线更新。 */
public final class ActorUpdate {
    private ActorUpdate() {}

    public static void validate(String actor) throws IOException {
        if (!actor.matches("[a-z0-9]+")) throw new IllegalArgumentException(actor);
        Path root = Path.of("target/bhe-init-build/local").resolve(actor).toAbsolutePath();
        var service = new BsdxBinService();
        for (String extension : new String[]{"waz", "mek", "spm"}) {
            if (extension.equals("spm") && actor.equals("akao")) continue;
            String name = actor + "." + extension;
            Path original = root.resolve("original").resolve(name);
            Path edit = root.resolve("edit").resolve(name);
            if (!original.toRealPath().equals(original) || !edit.toRealPath().equals(edit))
                throw new IOException("Unexpected redirect in " + name);
            if (Files.mismatch(original, edit) == -1) continue;
            Object before = service.parse(original.toString(), "windows-31j").getData();
            Object after = service.parse(edit.toString(), "windows-31j").getData();
            switch (extension) {
                case "waz" -> checkActions((Waz) before, (Waz) after);
                case "mek" -> checkMek((Mek) before, (Mek) after);
                case "spm" -> checkSprites((Spm) before, (Spm) after);
            }
        }
    }

    private static void same(Object oldValue, Object value, String field) {
        if (!Objects.equals(oldValue, value)) throw new IllegalArgumentException(field + " 改变，需要从对应阶段重新构建");
    }

    static void checkMek(Mek before, Mek after) {
        same(before.getMekBasicInfo().getWazFileSequence(), after.getMekBasicInfo().getWazFileSequence(), "WazaGroup");
        same(before.getMekBasicInfo().getSpmFileSequence(), after.getMekBasicInfo().getSpmFileSequence(), "SpriteGroup");
        same(before.getMekVoiceInfo().getVersion(), after.getMekVoiceInfo().getVersion(), "BatVoice");
        same(before.getMekWeaponInfoMap().keySet(), after.getMekWeaponInfoMap().keySet(), "武装编号");
        before.getMekWeaponInfoMap().forEach((index, original) -> {
            var next = after.getMekWeaponInfoMap().get(index);
            if (original == null || next == null) {
                same(original, next, "空槽 " + index);
                return;
            }
            same(original.getWazSequence(), next.getWazSequence(), "动作绑定 " + index);
            same(original.getWeaponSequence(), next.getWeaponSequence(), "武装标识 " + index);
            same(original.getWeaponCategory(), next.getWeaponCategory(), "武装类别 " + index);
            same(original.getWeaponIdentifier(), next.getWeaponIdentifier(), "武装可见性 " + index);
        });
    }

    static void checkActions(Waz before, Waz after) {
        same(before.getSkillList().size(), after.getSkillList().size(), "动作数量");
        for (int i = 0; i < before.getSkillList().size(); i++) {
            var old = before.getSkillList().get(i);
            var next = after.getSkillList().get(i);
            same(old.getSkillNameEnglish(), next.getSkillNameEnglish(), "动作标识 " + i);
            same(old.getPhasesInfo().size(), next.getPhasesInfo().size(), "动作阶段 " + i);
        }
    }

    static void checkSprites(Spm before, Spm after) {
        same(before.getImageData().stream().map(Spm.SPMImageData::getImageName).toList(),
                after.getImageData().stream().map(Spm.SPMImageData::getImageName).toList(), "SPM 图片表");
        same(before.getPageData().size(), after.getPageData().size(), "SPM 页数");
        same(before.getAnimData().size(), after.getAnimData().size(), "SPM 动画数量");
        for (int i = 0; i < before.getAnimData().size(); i++) {
            var old = before.getAnimData().get(i);
            var next = after.getAnimData().get(i);
            same(old.getAnimName(), next.getAnimName(), "SPM 动画名 " + i);
            same(old.getPatData().size(), next.getPatData().size(), "SPM 动画帧数 " + i);
        }
    }
}
