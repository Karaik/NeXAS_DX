package com.giga.nexas.transfer.bhe2bsdx.meka.motoki;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction;

import java.io.IOException;
import java.util.*;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** 岩永礎の地上集中爆撃。ルーターと専用実行技能の番号を保ち、入力直後に発射する。 */
public final class MotokiFlightBombVariant {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private static final String NAME = "集中爆撃・直撃";
    private static final String ROUTER = "DX_FOCUSED_BOMB_RETURN";
    private static final String EXECUTION_NAME = "集中爆撃・直撃：制御";
    private static final String EXECUTION = "DX_FOCUSED_BOMB_EXECUTION";
    private static final String DESCRIPTION = "地上から正面に機関弾を放つと同時に、照準中の敵へ二発の焼夷弾を落とす。離陸せず、発射直後から次の武装を使える。";

    private MotokiFlightBombVariant() { }

    public static Mek.MekWeaponInfo append(Mek mek, Waz waz) {
        if (mek == null || waz == null || mek.getMekBasicInfo() == null
                || mek.getMekWeaponInfoMap() == null || waz.getSkillList() == null
                || mek.getMekBasicInfo().getWazFileSequence() == null
                || mek.getMekBasicInfo().getWazFileSequence() < 0) throw invalid("目标已重绑MEK/WAZ缺失");
        // 包括通用append在内的一切可失败操作只作用于独立副本。
        Mek stagedMek = copy(mek, Mek.class);
        Waz stagedWaz = copy(waz, Waz.class);
        Existing existing = removeExisting(stagedMek, stagedWaz);
        int weaponIndex = stagedMek.getMekWeaponInfoMap().size();
        int routerIndex = stagedWaz.getSkillList().size();
        var bomb = donor(stagedWaz, "飛行形態：集中爆撃", "0023");
        var gunpod = skill(stagedWaz, "ガンポッド", "GATRING04", 3);
        var bombWeapon = weapon(stagedMek, stagedWaz, bomb, "飛行形態：集中爆撃", "0020");
        var gunpodWeapon = weapon(stagedMek, stagedWaz, gunpod, "ガンポッド", "0006");
        int group = stagedMek.getMekBasicInfo().getWazFileSequence();
        Waz.Skill execution = execution(bomb, gunpod);
        CharacterWeaponVariants.append(stagedMek, stagedWaz, bombWeapon, bomb,
                NAME, ROUTER, 3, DESCRIPTION, route -> {
                    route.getPhasesInfo().get(0).setSkillUnitCollection(new ArrayList<>());
                    route.setSkillSuffixList(executableSuffixes(1));
                    setEvents(route, 71, jump(templateChange(bomb), 0, 0,
                            always(), term(16, List.of(1), List.of(group, routerIndex + 1), List.of(), List.of())));
                }, gunpodWeapon);
        var addedMaterial = stagedMek.getMekMaterialBlock().getTrailingEntries().get(weaponIndex);
        addedMaterial.setSpriteGroups(distinctGroups(addedMaterial.getSpriteGroups()));
        addedMaterial.setSeGroups(distinctGroups(addedMaterial.getSeGroups()));
        addedMaterial.setVoiceGroups(distinctGroups(addedMaterial.getVoiceGroups()));
        stagedMek.getMekMaterialBlock().getEntries().set(
                stagedMek.getMekMaterialBlock().getRegularEntries().size() + weaponIndex, addedMaterial);
        stagedWaz.getSkillList().add(execution);
        if (existing.present) return mek.getMekWeaponInfoMap().get(weaponIndex);

        // 预先构造全部提交视图；此后仅赋值，原武装、技能、AI和Material行保留原对象。
        Mek.MekWeaponInfo added = stagedMek.getMekWeaponInfoMap().get(weaponIndex);
        Map<Integer, Mek.MekWeaponInfo> weapons = new LinkedHashMap<>(mek.getMekWeaponInfoMap());
        weapons.put(weaponIndex, added);
        List<Waz.Skill> skills = new ArrayList<>(waz.getSkillList());
        skills.add(stagedWaz.getSkillList().get(routerIndex)); skills.add(execution);
        var block = mek.getMekMaterialBlock();
        List<Mek.MekMaterialBlock.PluginEntry> regular = new ArrayList<>(block.getRegularEntries());
        List<Mek.MekMaterialBlock.PluginEntry> trailing = new ArrayList<>(block.getTrailingEntries());
        trailing.add(stagedMek.getMekMaterialBlock().getTrailingEntries().get(weaponIndex));
        List<Mek.MekMaterialBlock.PluginEntry> entries = new ArrayList<>(regular); entries.addAll(trailing);
        mek.setMekWeaponInfoMap(weapons);
        waz.setSkillList(skills);
        block.setRegularEntries(regular); block.setTrailingEntries(trailing); block.setEntries(entries);
        return added;
    }

    private static Existing removeExisting(Mek mek, Waz waz) {
        var weapons = mek.getMekWeaponInfoMap().values().stream().filter(Objects::nonNull)
                .filter(w -> NAME.equals(w.getWeaponName()) || EXECUTION_NAME.equals(w.getWeaponName())).toList();
        var routes = waz.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> NAME.equals(s.getSkillNameJapanese()) || ROUTER.equals(s.getSkillNameEnglish())).toList();
        var executions = waz.getSkillList().stream().filter(Objects::nonNull)
                .filter(s -> EXECUTION_NAME.equals(s.getSkillNameJapanese()) || EXECUTION.equals(s.getSkillNameEnglish())).toList();
        if (weapons.isEmpty() && routes.isEmpty() && executions.isEmpty()) return new Existing(false);
        int row = mek.getMekWeaponInfoMap().size() - 1;
        int routeIndex = waz.getSkillList().size() - 2;
        if (weapons.size() != 1 || routes.size() != 1 || executions.size() != 1 || row < 0 || routeIndex < 0
                || !NAME.equals(weapons.get(0).getWeaponName())
                || mek.getMekWeaponInfoMap().get(row) != weapons.get(0)
                || !Integer.valueOf(routeIndex).equals(weapons.get(0).getWazSequence())
                || waz.getSkillList().get(routeIndex) != routes.get(0)
                || waz.getSkillList().get(routeIndex + 1) != executions.get(0)
                || !NAME.equals(routes.get(0).getSkillNameJapanese()) || !ROUTER.equals(routes.get(0).getSkillNameEnglish())
                || !EXECUTION_NAME.equals(executions.get(0).getSkillNameJapanese()) || !EXECUTION.equals(executions.get(0).getSkillNameEnglish()))
            throw invalid("路由与执行技能必须完整、双名唯一并按顺序位于本角色尾部");
        var block = mek.getMekMaterialBlock();
        if (block == null || block.getTrailingEntries() == null || block.getRegularEntries() == null
                || block.getEntries() == null || block.getTrailingEntries().size() != row + 1)
            throw invalid("既有变体Material布局不完整");
        mek.getMekWeaponInfoMap().remove(row);
        waz.getSkillList().subList(routeIndex, routeIndex + 2).clear();
        block.getTrailingEntries().remove(row);
        block.getEntries().remove(block.getRegularEntries().size() + row);
        return new Existing(true);
    }

    private static Waz.Skill donor(Waz waz, String japanese, String english) {
        return skill(waz, japanese, english, 1);
    }

    private static Waz.Skill execution(Waz.Skill bomb, Waz.Skill gunpod) {
        var result = copy(bomb, Waz.Skill.class);
        result.setSkillNameJapanese(EXECUTION_NAME);
        result.setSkillNameEnglish(EXECUTION);
        var action = PrivateWeaponAction.begin(result, 1, 8);
        action.pose(gunpod, 1, 0, 0, 3);
        action.pose(gunpod, 1, 2, 4, 8);
        action.shot(gunpod, 1, 0, 0, 0, 54, 0);
        action.bomb(bomb, 0, 18);
        action.bomb(bomb, 0, 36);
        action.sound(bomb, 0, 9, 0);
        return result;
    }

    private static List<Waz.Skill.SkillSuffix> executableSuffixes(int blocks) {
        List<Waz.Skill.SkillSuffix> suffixes = new ArrayList<>();
        for (int block = 0; block < blocks; block++) {
            var suffix = new Waz.Skill.SkillSuffix(); suffix.setInt1(block); suffix.setInt2(0);
            suffixes.add(suffix);
        }
        return suffixes;
    }
    private static CEventChange jump(CEventChange source, int start, int end, BsdxInfoCollection condition, BsdxInfoCollection destination) {
        CEventChange result = copy(source, CEventChange.class);
        result.setStartFrame(start); result.setEndFrame(end); result.setFlag(1); result.setInt1(0);
        result.setBsdxInfoCollectionList1(new ArrayList<>(List.of(condition)));
        result.setBsdxInfoCollectionList2(new ArrayList<>(List.of(destination)));
        return result;
    }
    private static BsdxInfoCollection always() { return term(0, List.of(0), List.of(), List.of(), List.of()); }
    private static BsdxInfoCollection term(int root, List<Integer> types, List<Integer> params, List<Integer> aux3, List<Integer> aux4) {
        var value = new BsdxInfoCollection(); value.setInt1(root); value.setInt2(0);
        value.setTypeList(new ArrayList<>(types)); value.setParamList(new ArrayList<>(params));
        value.setIntList3(new ArrayList<>(aux3)); value.setIntList4(new ArrayList<>(aux4)); return value;
    }

    private static CEventChange templateChange(Waz.Skill skill) { return (CEventChange) unit(skill, 71).getSkillInfoObjectList().get(0); }
    private static SkillUnit unit(Waz.Skill skill, int slot) {
        var unit = rawUnit(skill, slot);
        if (!unit.getSkillInfoUnknownList().isEmpty()) throw invalid("供体slot" + slot + " 带未知载荷");
        return unit;
    }
    private static SkillUnit rawUnit(Waz.Skill skill, int slot) {
        var units = skill.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .filter(Objects::nonNull).filter(value -> Integer.valueOf(slot).equals(value.getUnitQuantity())).toList();
        if (units.size() != 1 || units.get(0).getSkillInfoObjectList() == null
                || units.get(0).getSkillInfoUnknownList() == null)
            throw invalid("供体slot" + slot + " 缺失、重复或载荷为空");
        return units.get(0);
    }
    private static void setEvents(Waz.Skill skill, int slot, SkillInfoObject... events) {
        var units = skill.getPhasesInfo().get(0).getSkillUnitCollection();
        var matches = units.stream().filter(value -> Integer.valueOf(slot).equals(value.getUnitQuantity())).toList();
        if (matches.size() > 1) throw invalid("副本slot" + slot + " 重复");
        SkillUnit unit;
        if (matches.isEmpty()) {
            unit = new SkillUnit(slot, null); units.add(unit);
        } else unit = unit(skill, slot);
        for (var event : events) event.setSlotNum(slot);
        unit.setSkillInfoObjectList(new ArrayList<>(Arrays.asList(events)));
        if (unit.getSkillInfoObjectList().isEmpty() && unit.getSkillInfoUnknownList().isEmpty()) units.remove(unit);
        units.sort(Comparator.comparing(SkillUnit::getUnitQuantity));
    }

    private static List<int[]> distinctGroups(List<int[]> groups) {
        List<int[]> result = new ArrayList<>();
        for (int[] group : groups) result.add(Arrays.stream(group).distinct().toArray());
        return result;
    }
    private static <T> T copy(T source, Class<T> type) {
        try { return JSON.readValue(JSON.writeValueAsBytes(source), type); }
        catch (IOException error) { throw new IllegalStateException("Motoki飞行变体DTO深复制失败", error); }
    }

    private static IllegalStateException invalid(String message) { return new IllegalStateException("Motoki飞行变体输入版本不符: " + message); }
    private record Existing(boolean present) { }
}
