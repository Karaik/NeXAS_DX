package com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.Mek.MekMaterialBlock.PluginEntry;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static com.giga.nexas.transfer.bhe2bsdx.meka.sou.targeting.SouLockSampling.*;

/** 「固定ロック」在 BHE 切换锁定模式，DX 没有该开关。用蒼自己的照准记录本次目标并追击。 */
public final class SouFeiLockOn {
    private SouFeiLockOn() {}

    public static void install(Mek mek, Waz waz) {
        if (mek == null || waz == null) return;
        int lock = weapon(mek, "SP_LOCK");
        int missile = weapon(mek, "L_MISSILE");
        int index = mek.getMekWeaponInfoMap().get(lock).getWazSequence();
        var action = waz.getSkillList().get(index);
        if (!"SP_LOCK".equals(action.getSkillNameEnglish()) || action.getPhasesInfo().size() != 3)
            throw new IllegalStateException("Unexpected Sou FEI lock action");

        // BHE 第 38 轨原本在开启姿势的第 10 帧写锁定状态。转换后条件被摊平成两条无条件分支。
        // 仅取开启姿势，保留其图像、语音、音效和第 18 帧的退出。照准沿用既有的独立寿命。
        var dispatch = unit(action.getPhasesInfo().get(0), 71).getSkillInfoObjectList();
        var activation = action.getPhasesInfo().get(1);
        var effects = unit(activation, 48).getSkillInfoObjectList();
        var launch = SouLockOnMissileFixer.copySight(waz, mek.getMekBasicInfo().getWazFileSequence(), 10);
        if (effects.isEmpty()) {
            if (dispatch.size() != 2 || !routesTo(dispatch.get(0), List.of(0, 0), List.of())
                    || !routesTo(dispatch.get(1), List.of(0, 1), List.of(2)))
                throw new IllegalStateException("Unexpected Sou FEI lock switch");
            dispatch.clear();
            dispatch.add(change(0, 0, 1, unconditional()));
            effects.add(launch);
        } else if (effects.size() != 1 || dispatch.size() != 1
                || !routesTo(dispatch.get(0), List.of(0, 1), List.of(1))
                || !SouLockOnMissileFixer.sameSight(effects.get(0), launch)) {
            throw new IllegalStateException("Unexpected Sou FEI sight");
        }
        // DX 只预载当前装备。玩家不能再单独装备锁定导弹，须把照准、弹体和声音随 FEI 一起带入。
        var block = mek.getMekMaterialBlock();
        var base = block.getTrailingEntries().get(lock);
        var extra = block.getTrailingEntries().get(missile);
        var preload = new PluginEntry();
        preload.setLength(0);
        preload.setOffset(0);
        preload.setSpriteGroups(merge(base.getSpriteGroups(), extra.getSpriteGroups()));
        preload.setVoiceGroups(merge(base.getVoiceGroups(), extra.getVoiceGroups()));
        preload.setSeGroups(merge(base.getSeGroups(), extra.getSeGroups()));
        block.getTrailingEntries().set(lock, preload);
        block.getEntries().set(block.getRegularCount() + lock, preload);
    }

    private static int weapon(Mek mek, String code) {
        return mek.getMekWeaponInfoMap().entrySet().stream()
                .filter(row -> code.equals(row.getValue().getWeaponSequence()))
                .map(Map.Entry::getKey).findFirst().orElseThrow(() -> new IllegalStateException("Missing Sou " + code));
    }

    private static boolean routesTo(Object event, List<Integer> path, List<Integer> arguments) {
        if (!(event instanceof CEventChange change) || change.getBsdxInfoCollectionList2().size() != 1) return false;
        var target = change.getBsdxInfoCollectionList2().get(0);
        return path.equals(target.getTypeList()) && arguments.equals(target.getParamList());
    }

    private static List<int[]> merge(List<int[]> target, List<int[]> source) {
        if (target.size() != source.size()) throw new IllegalStateException("Incompatible Sou preload groups");
        var result = new ArrayList<int[]>(target.size());
        for (int i = 0; i < target.size(); i++) {
            result.add(IntStream.concat(Arrays.stream(target.get(i)), Arrays.stream(source.get(i)))
                    .distinct().toArray());
        }
        return result;
    }
}
