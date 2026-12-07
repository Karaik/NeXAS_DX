package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;

import static com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouSnowMoonSingleTargetFixer.*;
import static com.giga.nexas.transfer.bhe2bsdx.meka.sou.SouSnowMoonTargetCapture.reference;

/** Upgrade the previously released, Sou-owned halves as a single transaction on private resources. */
final class SouSnowMoonAdaptiveRelease {
    private static final String PREFIX = "DX_SOU_SNOW_ADAPT_";
    private static final int CONDITIONS_PER_CHARGE = 5;

    private SouSnowMoonAdaptiveRelease() { }

    record Original(CEventChange guard, int phase, Waz.Skill left, Waz.Skill right, int animation,
                    int budget, SouSnowMoonTargetScout.Range range) { }

    static boolean installed(Waz main, List<Integer> callers, Waz host, int hostGroup, int sourceEnd, Spm geometry) {
        boolean any = host.getSkillList().stream().anyMatch(skill -> skill != null && skill.getSkillNameEnglish() != null
                && (skill.getSkillNameEnglish().startsWith("DX_SOU_SNOW_ROUTER_") || skill.getSkillNameEnglish().startsWith(PREFIX)));
        if (!any) return false;
        for (int id : callers) verify(main.getSkillList().get(id), host, hostGroup, sourceEnd, geometry);
        return true;
    }

    static Spm install(Waz main, List<Integer> callers, Waz host, int group, int sourceEnd, Spm geometry) {
        var nextMain = new ArrayList<>(main.getSkillList());
        var nextHost = new ArrayList<>(host.getSkillList());
        Spm shapes = copy(geometry, Spm.class);
        Map<List<Integer>, Integer> sharedClips = new HashMap<>();
        Set<String> names = new HashSet<>();
        for (var skill : nextHost) if (skill != null) names.add(skill.getSkillNameEnglish());
        for (int id : callers) {
            var caller = copy(nextMain.get(id), Waz.Skill.class);
            var originalGuards = slot(caller, 1, 71).getSkillInfoObjectList();
            var routes = new ArrayList<Original>();
            int floor = 0;
            for (var event : originalGuards) {
                var guard = (CEventChange) event;
                int phase = destination(guard);
                var left = target(host, effect(caller, phase, 0), group, sourceEnd);
                var right = target(host, effect(caller, phase, 1), group, sourceEnd);
                checkPair(left, right);
                int animation = wholeAnimation(shapes, left);
                var source = page(shapes, animation);
                if (source.getHitFlag() != 15 || source.getHitRects().size() != 4) throw invalid("雪月花の元判定が4矩形ではありません");
                int radius = -source.getHitRects().get(0).getUnk1();
                int inscribed = source.getHitRects().get(3).getHitRect().getRight();
                int value = budget(effect(caller, phase, 0));
                if (value != budget(effect(caller, phase, 1)) || radius <= 0 || inscribed <= 0)
                    throw invalid("雪月花の左右の予算または範囲が一致しません");
                routes.add(new Original(guard, phase, left, right, animation, value, new SouSnowMoonTargetScout.Range(radius, inscribed, floor)));
                var condition = guard.getBsdxInfoCollectionList1().get(0);
                if (!condition.getTypeList().equals(List.of(0))) {
                    if (!condition.getTypeList().equals(List.of(2, 0, 0, 2)) || condition.getParamList().size() != 1)
                        throw invalid("雪月花の蓄力閾値を特定できません");
                    floor = Math.addExact(condition.getParamList().get(0), 1);
                }
            }
            if (routes.isEmpty()) throw invalid("雪月花の解放予算がありません");
            int count = routes.size();
            // The station is positioned when charging begins. Every later release uses that same divider
            // with its own charged outer rectangles; its range certificate also uses the actual charged radius.
            int cutoff = page(shapes, routes.get(0).animation()).getHitRects().get(3).getHitRect().getBottom();
            if (cutoff <= 0) throw invalid("雪月花の捕捉軸が不正です");
            var ranges = routes.stream().map(Original::range).toList();
            int lifetime = Math.max(180, 2 * routes.get(count - 1).budget() + 120);
            var scout = new SouSnowMoonTargetScout(nextHost, caller.getSkillNameEnglish(), ranges, effect(caller, routes.get(0).phase(), 0), lifetime, ownerAction(caller, id, host, group, sourceEnd));
            int before = nextHost.size();
            var finder = scout.install(effect(caller, 0, 2).getStartFrame(), cutoff);
            for (int i = before;i < nextHost.size();i++) if (!names.add(nextHost.get(i).getSkillNameEnglish()))
                throw invalid("雪月花の捕捉器名が既存技能と重複しています");
            slot(caller, 0, 48).getSkillInfoObjectList().add(finder);
            var gates = new ArrayList<SkillInfoObject>();
            for (int i = 0;i < count;i++) {
                var r = routes.get(i);
                gates.add(guard(r.guard(), r.phase(), SouSnowMoonTargetScout.accepts(SouSnowMoonTargetScout.ORIGINAL, i, count)));
                for (int layout : List.of(SouSnowMoonTargetScout.UPPER, SouSnowMoonTargetScout.LOWER)) {
                    int line = layout == SouSnowMoonTargetScout.UPPER ? -cutoff : cutoff;
                    int first = receiver(nextHost, names, r.left(), shape(shapes, sharedClips, r.animation(), line, false), layout, false);
                    int second = receiver(nextHost, names, r.right(), shape(shapes, sharedClips, r.animation(), line, true), layout, true);
                    int phase = variant(caller, r.phase(), List.of(first, second));
                    gates.add(guard(r.guard(), phase, SouSnowMoonTargetScout.accepts(layout, i, count)));
                }
                int single = receiver(nextHost, names, r.left(), r.animation(), 0, false);
                int fallback = variant(caller, r.phase(), List.of(single));
                gates.add(guard(r.guard(), fallback, SouSnowMoonTargetScout.missingLast()));
                var unqualified = new ArrayList<BsdxInfoCollection>();
                for (int layout : List.of(SouSnowMoonTargetScout.ORIGINAL, SouSnowMoonTargetScout.UPPER, SouSnowMoonTargetScout.LOWER)) {
                    var value = SouSnowMoonTargetScout.accepts(layout, i, count);
                    value.setInt2(1);
                    unqualified.add(value);
                }
                gates.add(guard(r.guard(), fallback, unqualified.toArray(BsdxInfoCollection[]::new)));
            }
            replace(caller, 1, 71, gates);
            nextMain.set(id, caller);
        }
        main.setSkillList(nextMain);
        host.setSkillList(nextHost);
        return shapes;
    }

    private static List<Integer> ownerAction(Waz.Skill caller, int id, Waz host, int group, int floor) {
        var preparation = target(host, effect(caller, 0, 2), group, floor);
        var owner = slot(preparation, 0, 71).getSkillInfoObjectList().stream().map(CEventChange.class::cast)
                .flatMap(event -> event.getBsdxInfoCollectionList1().stream())
                .filter(term -> term.getTypeList().equals(List.of(2, 1, 13)) && term.getIntList3().equals(List.of(2, 0))
                        && term.getInt2() == 1)
                .map(BsdxInfoCollection::getParamList).toList();
        if (owner.size() != 1 || owner.get(0).size() != 2 || owner.get(0).get(1) != id)
            throw invalid("雪月花の準備場から所有者の技を確認できません");
        return List.copyOf(owner.get(0));
    }

    static boolean upgradeObserverCleanup(Waz main, List<Integer> callers, Waz host, int group, int floor) {
        var updated = new ArrayList<>(host.getSkillList());
        boolean changed = false;
        for (int id : callers) {
            var caller = main.getSkillList().get(id);
            var owner = ownerAction(caller, id, host, group, floor);
            var observed = new HashSet<String>();
            Set<String> names = Set.of("DX_SOU_SNOW_SCOUT_" + caller.getSkillNameEnglish(),
                    "DX_SOU_SNOW_UPPER_STATION_" + caller.getSkillNameEnglish(),
                    "DX_SOU_SNOW_LOWER_STATION_" + caller.getSkillNameEnglish(),
                    SouSnowMoonTargetScout.routerName(caller.getSkillNameEnglish()));
            for (int i = floor; i < updated.size(); i++) {
                var old = updated.get(i);
                if (old == null || old.getSkillNameEnglish() == null || !names.contains(old.getSkillNameEnglish())) continue;
                if (!observed.add(old.getSkillNameEnglish())) throw invalid("雪月花の無傷捕捉器が重複しています");
                if (!SouSnowMoonTargetScout.hasOwnerEnd(old, owner)) {
                    var copy = copy(old, Waz.Skill.class);
                    SouSnowMoonTargetScout.addOwnerEnd(copy, owner);
                    updated.set(i, copy);
                    changed = true;
                }
            }
            if (observed.size() != names.size()) throw invalid("雪月花の無傷捕捉器がありません");
        }
        if (changed) host.setSkillList(updated);
        return changed;
    }
    private static CEventChange guard(CEventChange original, int phase, BsdxInfoCollection... extra) {
        var result = copy(original, CEventChange.class);
        result.getBsdxInfoCollectionList1().addAll(List.of(extra));
        result.setFlag(result.getBsdxInfoCollectionList1().size());
        result.getBsdxInfoCollectionList2().get(0).setParamList(new ArrayList<>(List.of(phase)));
        return result;
    }

    private static int destination(CEventChange c) {
        var to = c.getBsdxInfoCollectionList2();
        if (to.size() != 1 || !to.get(0).getTypeList().equals(List.of(0, 1)) || to.get(0).getParamList().size() != 1)
            throw invalid("雪月花の解放先を特定できません");
        return to.get(0).getParamList().get(0);
    }

    private static Waz.Skill target(Waz host, CEventEffect e, int group, int floor) {
        var r = reference(e);
        int i = r.getWazSequenceNo();
        if (r.getWazFileNo() != group || i < floor || i >= host.getSkillList().size()) throw invalid("雪月花の私有参照が範囲外です");
        return host.getSkillList().get(i);
    }

    private static int budget(CEventEffect e) {
        return e.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 36).map(u -> ((CEventVal)u.getData()).getInt4())
                .findFirst().orElseThrow(() -> invalid("雪月花の解放予算がありません"));
    }

    private static void checkPair(Waz.Skill left, Waz.Skill right) {
        if (left == null || right == null || !left.getSkillNameEnglish().startsWith("DX_SOU_SNOW_MOON_AREA")
                || !(left.getSkillNameEnglish()+"_RIGHT").equals(right.getSkillNameEnglish())
                || !SouSnowMoonTargetCapture.endsAfterCapture(left) || !SouSnowMoonTargetCapture.endsAfterCapture(right))
            throw invalid("雪月花の左右の有限捕捉経路が不正です");
    }

    private static CEventSprite firstSprite(Waz.Skill s, int phase) {
        return (CEventSprite)slot(s, phase, 0).getSkillInfoObjectList().get(0);
    }

    private static int wholeAnimation(Spm shapes, Waz.Skill left) {
        String name = shapes.getAnimData().get(firstSprite(left, 1).getActionGroupNumber()).getAnimName();
        if (name == null || !name.matches("SNOW_AREA_[0-9]+_LEFT")) throw invalid("雪月花のV5左判定名が不正です");
        int id = Integer.parseInt(name.substring("SNOW_AREA_".length(), name.length()-"_LEFT".length()));
        if (id >= shapes.getAnimData().size()) throw invalid("雪月花の元判定がありません");
        return id;
    }

    private static Spm.SPMPageData page(Spm shapes, int animation) {
        var pattern = shapes.getAnimData().get(animation).getPatData();
        if (pattern.size() != 1) throw invalid("雪月花の判定パターンが不正です");
        return shapes.getPageData().get(pattern.get(0).getPageNo().get(0));
    }

    private static int shape(Spm shapes, Map<List<Integer>, Integer> cache, int original, int line, boolean top) {
        var key = List.of(original, line, top ? 1 : 0);
        return cache.computeIfAbsent(key, unused -> {
            var output = copy(page(shapes, original), Spm.SPMPageData.class);
            var clipped = new ArrayList<Spm.SPMHitArea>();
            int flags = 0;
            for (int i = 0;i < output.getHitRects().size();i++) {
                var area = output.getHitRects().get(i);
                var rect = area.getHitRect();
                if (top) rect.setBottom(Math.min(line, rect.getBottom()));
                else rect.setTop(Math.max(line, rect.getTop()));
                if (rect.getTop() < rect.getBottom()) {
                    clipped.add(area);
                    flags |= 1 << i;
                }
            }
            output.setHitFlag((long)flags);
            output.setHitRects(clipped);
            var anim = copy(shapes.getAnimData().get(original), Spm.SPMAnimData.class);
            anim.setAnimName("SNOW_ADAPT_"+original+"_"+line+(top ? "_TOP" : "_BOTTOM"));
            anim.getPatData().get(0).getPageNo().set(0, shapes.getPageData().size());
            shapes.getPageData().add(output);
            shapes.setNumPageData(shapes.getPageData().size());
            int result = shapes.getAnimData().size();
            shapes.getAnimData().add(anim);
            shapes.setNumAnimData(shapes.getAnimData().size());
            return result;
        });
    }

    private static String receiverName(Waz.Skill base, int layout, boolean right) {
        return PREFIX+base.getSkillNameEnglish()+"_"+layout+(right ? "_TOP" : "_BOTTOM");
    }

    private static int receiver(List<Waz.Skill> host, Set<String> names, Waz.Skill base, int animation, int layout, boolean right) {
        var result = copy(base, Waz.Skill.class);
        result.setSkillNameEnglish(receiverName(base, layout, right));
        result.setSkillNameJapanese(base.getSkillNameJapanese()+"・捕捉"+layout+(right ? "上" : "下"));
        if (!names.add(result.getSkillNameEnglish()))throw invalid("雪月花の再配置名が重複しました");
        firstSprite(result, 1).setActionGroupNumber(animation);
        firstSprite(result, 2).setActionGroupNumber(animation);
        int id = host.size();
        host.add(result);
        return id;
    }

    private static int variant(Waz.Skill main, int original, List<Integer> refs) {
        int phase = main.getPhasesInfo().size();
        main.getPhasesInfo().add(copy(main.getPhasesInfo().get(original), Waz.Skill.SkillPhase.class));
        main.getSkillSuffixList().add(suffix(phase));
        main.setPhaseQuantity(main.getPhasesInfo().size());
        var shots = new ArrayList<CEventEffect>();
        for (int i = 0;i < refs.size();i++) {
            var shot = effect(main, phase, i);
            reference(shot).setWazSequenceNo(refs.get(i));
            shots.add(shot);
        }
        replace(main, phase, 48, shots);
        return phase;
    }

    private static void verify(Waz.Skill main, Waz host, int group, int floor, Spm geometry) {
        String scoutName = SouSnowMoonTargetScout.routerName(main.getSkillNameEnglish());
        long scouts = slot(main, 0, 48).getSkillInfoObjectList().stream().map(CEventEffect.class::cast)
                .map(SouSnowMoonTargetCapture::reference).filter(r -> r.getWazFileNo() == group && r.getWazSequenceNo() >= floor && r.getWazSequenceNo()<host.getSkillList().size())
                .filter(r -> scoutName.equals(host.getSkillList().get(r.getWazSequenceNo()).getSkillNameEnglish())).count();
        var gates = slot(main, 1, 71).getSkillInfoObjectList();
        if (scouts != 1 || gates.isEmpty() || gates.size()%CONDITIONS_PER_CHARGE != 0) throw invalid("雪月花の捕捉経路が部分的に導入されています");
        int count = gates.size()/CONDITIONS_PER_CHARGE;
        var leaves = new HashSet<Integer>();
        for (int i = 0;i < count;i++) {
            int base = CONDITIONS_PER_CHARGE*i;
            int first = destination((CEventChange)gates.get(base));
            var left = target(host, effect(main, first, 0), group, floor);
            var right = target(host, effect(main, first, 1), group, floor);
            checkPair(left, right);
            int original = wholeAnimation(geometry, left), value = budget(effect(main, first, 0));
            for (int mode = 0;mode < 4;mode++) {
                var rule = (CEventChange)gates.get(base+mode);
                int phase = destination(rule);
                if (!leaves.add(phase))throw invalid("雪月花の解放経路が重複しています");
                var guards = rule.getBsdxInfoCollectionList1();
                var expected = mode == 3 ? SouSnowMoonTargetScout.missingLast() : SouSnowMoonTargetScout.accepts(mode + 1, i, count);
                var actual = guards.get(guards.size() - 1);
                if (!actual.getTypeList().equals(expected.getTypeList()) || !actual.getParamList().equals(expected.getParamList())
                        || !actual.getIntList3().equals(expected.getIntList3()) || actual.getInt2() != 0) throw invalid("雪月花の捕捉条件が一致しません");
                int n = mode == 3 ? 1 : 2;
                if (slot(main, phase, 48).getSkillInfoObjectList().size() != n) throw invalid("雪月花の排他的な発射数が不正です");
                for (int s = 0;s<n;s++) {
                    var shot = effect(main, phase, s);
                    var receiver = target(host, shot, group, floor);
                    String name = mode == 0 ? (s == 0 ? left : right).getSkillNameEnglish() : receiverName(s == 0 ? left : right, mode == 3 ? 0 : mode + 1, s != 0);
                    if (!name.equals(receiver.getSkillNameEnglish()) || budget(shot) != value || !SouSnowMoonTargetCapture.endsAfterCapture(receiver))
                        throw invalid("雪月花の解放予算・終了が一致しません");
                    if (mode == 3 && firstSprite(receiver, 1).getActionGroupNumber() != original) throw invalid("雪月花の単体全域判定が一致しません");
                }
            }
            if (destination((CEventChange)gates.get(base + 3)) != destination((CEventChange)gates.get(base + 4))) throw invalid("雪月花の無証拠時の解放先が不正です");
        }
    }
}
