package com.giga.nexas.transfer.bhe2bsdx.meka.sou.snowmoon;

import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static com.giga.nexas.transfer.bhe2bsdx.meka.sou.snowmoon.SouSnowMoonSingleTargetFixer.*;

/**
 * Preserve the released V5 capture graphs and upgrade their charge branches to use certified targets.
 * Each surviving ordinary attack follows a real enemy touched by its own controller.
 */
final class SouSnowMoonTargetCapture {
    private static final String RIGHT = "_RIGHT";
    private static final int IMPACT = 1;
    private static final int LAST_CONTACT = 4;
    private static final int FIRST_CAPTURE = 4;
    private static final int FIRST_HOLD = 6;
    private static final int HIT_POSITION = 9;
    private static final int TOUCH_POSITION = 11;

    private SouSnowMoonTargetCapture() { }

    static Spm install(Waz main, List<Integer> callers, Waz host, int hostGroup, int sourceEnd,
                       Spm geometry, Waz.Skill publicIce, CEventSprite contactSprite) {
        if (SouSnowMoonAdaptiveRelease.installed(main, callers, host, hostGroup, sourceEnd, geometry)) {
            return SouSnowMoonAdaptiveRelease.upgradeObserverCleanup(main, callers, host, hostGroup, sourceEnd) ? geometry : null;
        }
        var stagedMain = new Waz();
        var stagedHost = new Waz();
        stagedMain.setSkillList(main.getSkillList());
        stagedHost.setSkillList(host.getSkillList());
        Spm halves = installHalves(stagedMain, callers, stagedHost, hostGroup, sourceEnd, geometry, publicIce, contactSprite);
        Spm result = SouSnowMoonAdaptiveRelease.install(stagedMain, callers, stagedHost, hostGroup, sourceEnd,
                halves == null ? geometry : halves);
        main.setSkillList(stagedMain.getSkillList());
        host.setSkillList(stagedHost.getSkillList());
        return result;
    }

    static Spm installHalves(Waz main, List<Integer> callers, Waz host, int hostGroup, int sourceEnd,
                       Spm geometry, Waz.Skill publicIce, CEventSprite contactSprite) {
        List<Route> routes = new ArrayList<>();
        Set<Integer> releases = new HashSet<>();
        int paired = 0;
        for (int caller : callers) {
            Waz.Skill skill = main.getSkillList().get(caller);
            for (SkillInfoObject item : slot(skill, 1, 71).getSkillInfoObjectList()) {
                var turn = ((CEventChange) item).getBsdxInfoCollectionList2().get(0);
                if (!turn.getTypeList().equals(List.of(0, 1)) || turn.getParamList().size() != 1)
                    throw invalid("雪月花の予算ルーターに解放先がありません");
                int phase = turn.getParamList().get(0);
                List<SkillInfoObject> shots = slot(skill, phase, 48).getSkillInfoObjectList();
                if (shots.size() != 1 && shots.size() != 2) throw invalid("雪月花の解放発射数が不明です");
                CEventWazaSelect ref = reference((CEventEffect) shots.get(0));
                int index = ref.getWazSequenceNo();
                if (ref.getWazFileNo() != hostGroup || index < sourceEnd || index >= host.getSkillList().size()
                        || !releases.add(index)) throw invalid("雪月花の私有解放先が不正です");
                Waz.Skill left = host.getSkillList().get(index);
                String name = left.getSkillNameEnglish();
                if (name == null || !name.startsWith("DX_SOU_SNOW_MOON_AREA") || name.contains("PREPARE"))
                    throw invalid("雪月花の準備領域と解放領域を識別できません");
                if (shots.size() == 2) {
                    var second = reference((CEventEffect) shots.get(1));
                    int right = second.getWazSequenceNo();
                    if (second.getWazFileNo() != hostGroup || right < sourceEnd || right >= host.getSkillList().size()
                            || !(left.getSkillNameEnglish() + RIGHT).equals(host.getSkillList().get(right).getSkillNameEnglish())
                            || !endsAfterCapture(left) || !endsAfterCapture(host.getSkillList().get(right)))
                        throw invalid("雪月花の左右の捕捉経路が一致しません");
                    paired++;
                } else if (left.getPhaseQuantity() != 4) {
                    throw invalid("雪月花の解放経路が部分的に変更されています");
                }
                routes.add(new Route(caller, phase, index));
            }
        }
        if (routes.isEmpty()) throw invalid("雪月花の解放経路がありません");
        if (paired == routes.size()) return null;
        if (paired != 0) throw invalid("雪月花の旧経路と捕捉済み経路が混在しています");

        List<Waz.Skill> newMain = new ArrayList<>(main.getSkillList());
        for (int index : callers) newMain.set(index, copy(newMain.get(index), Waz.Skill.class));
        List<Waz.Skill> newHost = new ArrayList<>(host.getSkillList());
        Set<String> names = new HashSet<>();
        for (Waz.Skill s : newHost) if (s != null) names.add(s.getSkillNameEnglish());
        Spm newGeometry = copy(geometry, Spm.class);
        Map<Integer, Halves> animations = new TreeMap<>();
        for (Route route : routes) {
            var original = spriteAt(newHost.get(route.release()), 1);
            animations.put(original.getActionGroupNumber(), null);
        }
        animations.replaceAll((index, unused) -> splitAnimation(newGeometry, index));
        for (Route route : routes) {
            Waz.Skill original = host.getSkillList().get(route.release());
            Halves halves = animations.get(spriteAt(original, 1).getActionGroupNumber());
            Waz.Skill left = controller(original, publicIce, contactSprite, halves.left(), false);
            Waz.Skill right = controller(original, publicIce, contactSprite, halves.right(), true);
            if (!names.add(right.getSkillNameEnglish())) throw invalid("雪月花の右側解放名が既存技能と重複しています");
            Waz.Skill caller = newMain.get(route.caller());
            CEventEffect originalShot = effect(caller, route.phase(), 0);
            CEventEffect rightShot = copy(originalShot, CEventEffect.class);
            reference(rightShot).setWazSequenceNo(newHost.size());
            replace(caller, route.phase(), 48, List.of(originalShot, rightShot));
            newHost.set(route.release(), left);
            newHost.add(right);
        }
        main.setSkillList(newMain);
        host.setSkillList(newHost);
        return newGeometry;
    }

    static boolean endsAfterCapture(Waz.Skill receiver) {
        if (receiver.getPhasesInfo().size() < FIRST_HOLD + 2) return false;
        // An older experimental NEXT here re-entered capture and repeated the terminal hit.
        return slot(receiver, 3, 71).getSkillInfoObjectList().stream()
                .flatMap(event -> ((CEventChange) event).getBsdxInfoCollectionList2().stream())
                .anyMatch(turn -> turn.getInt1() == 16 && turn.getTypeList().equals(List.of(0, 2)));
    }

    static CEventWazaSelect reference(CEventEffect shot) {
        return shot.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3)
                .map(u -> (CEventWazaSelect) u.getData()).findFirst().orElseThrow(() -> invalid("発射先がありません"));
    }

    private static CEventSprite spriteAt(Waz.Skill skill, int phase) {
        return (CEventSprite) slot(skill, phase, 0).getSkillInfoObjectList().get(0);
    }

    private static CEventSprite display(CEventSprite original, int start, int end) {
        CEventSprite sprite = copy(original, CEventSprite.class);
        sprite.setStartFrame(start);
        sprite.setEndFrame(end);
        return sprite;
    }

    private static Halves splitAnimation(Spm spm, int index) {
        var original = spm.getAnimData().get(index);
        var page = spm.getPageData().get(original.getPatData().get(0).getPageNo().get(0));
        int left = spm.getAnimData().size();
        for (boolean right : List.of(false, true)) {
            var half = copy(page, Spm.SPMPageData.class);
            for (var area : half.getHitRects()) {
                var rect = area.getHitRect();
                if (rect.getLeft() >= 0 || rect.getRight() <= 0) throw invalid("元の解放矩形が中心を跨いでいません");
                if (right) rect.setLeft(0); else rect.setRight(-1);
            }
            var anim = copy(original, Spm.SPMAnimData.class);
            anim.setAnimName("SNOW_AREA_" + index + (right ? "_RIGHT" : "_LEFT"));
            anim.getPatData().get(0).getPageNo().set(0, spm.getPageData().size());
            spm.getPageData().add(half);
            spm.getAnimData().add(anim);
        }
        spm.setNumPageData(spm.getPageData().size());
        spm.setNumAnimData(spm.getAnimData().size());
        return new Halves(left, left + 1);
    }

    private static Waz.Skill controller(Waz.Skill original, Waz.Skill publicIce, CEventSprite contactSprite,
                                        int halfAnimation, boolean right) {
        Waz.Skill skill = copy(original, Waz.Skill.class);
        if (right) {
            skill.setSkillNameEnglish(original.getSkillNameEnglish() + RIGHT);
            skill.setSkillNameJapanese(original.getSkillNameJapanese() + "右");
        }
        for (int i = 0; i < 2; i++) append(skill, blankPhase());
        for (int i = 1; i <= 2; i++) append(skill, copy(original.getPhasesInfo().get(i), Waz.Skill.SkillPhase.class));
        for (int i = 0; i < 2; i++) {
            int opening = 1 + i, capture = FIRST_CAPTURE + i, hold = FIRST_HOLD + i;
            buildOpening(skill, opening, capture, contactSprite, halfAnimation, right);
            buildCapture(skill, capture, hold, contactSprite);
            buildHold(skill, hold, spriteAt(publicIce, opening));
        }
        replace(skill, 3, 0, List.of(display(spriteAt(publicIce, 1), 0, 0)));
        replace(skill, 3, 14, List.of(move(false)));
        replace(skill, 3, 51, List.of(touch(false)));
        // NEXT from the formerly final phase would enter the new capture phases and deal damage repeatedly.
        for (var event : slot(skill, 3, 71).getSkillInfoObjectList()) {
            var turn = ((CEventChange) event).getBsdxInfoCollectionList2().get(0);
            if (turn.getTypeList().equals(List.of(0, 0))) turn.setTypeList(new ArrayList<>(List.of(0, 2)));
        }
        return skill;
    }

    private static void buildOpening(Waz.Skill skill, int opening, int capture, CEventSprite contactSprite,
                                     int animation, boolean right) {
        CEventSprite area = spriteAt(skill, opening);
        area.setActionGroupNumber(animation);
        replace(skill, opening, 0, List.of(area, display(contactSprite, IMPACT, LAST_CONTACT)));
        var hit = slot(skill, opening, 41);
        replace(skill, opening, 41, List.of(hit.getSkillInfoObjectList().get(0)));
        hit.getSkillInfoUnknownList().clear();
        replace(skill, opening, 11, List.of(position(IMPACT, IMPACT, 1, HIT_POSITION)));
        // Each additional update spent accepting a real touch reduces the retained hold budget by one.
        CEventVal decrement = (CEventVal) slot(skill, opening, 35).getSkillInfoObjectList().get(0);
        List<CEventVal> spent = new ArrayList<>();
        for (int frame = IMPACT + 1; frame <= LAST_CONTACT; frame++) {
            var value = copy(decrement, CEventVal.class);
            value.setStartFrame(frame); value.setEndFrame(frame);
            spent.add(value);
        }
        replace(skill, opening, 35, spent);
        slot(skill, opening, 35).getSkillInfoUnknownList().clear();
        replace(skill, opening, 51, List.of(touch(true)));
        var contact = change(IMPACT, LAST_CONTACT, capture, predicate(List.of(2, 7, 1), List.of(), List.of(0, 0)));
        contact.setFlag(2); contact.setInt1(1);
        contact.getBsdxInfoCollectionList1().add(predicate(List.of(2, 7, 9), List.of(), List.of(0, 0)));
        CEventChange timeout = change(LAST_CONTACT, LAST_CONTACT, 0, predicate(List.of(0), List.of(), List.of()));
        var end = timeout.getBsdxInfoCollectionList2().get(0);
        end.setTypeList(new ArrayList<>(List.of(0, 2))); end.setParamList(new ArrayList<>());
        replace(skill, opening, 71, List.of(contact, timeout));
        slot(skill, opening, 71).getSkillInfoUnknownList().clear();
        clear(skill, opening, 50);
        if (right) {
            clear(skill, opening, 48);
            clear(skill, opening, 52);
        }
    }

    private static void buildCapture(Waz.Skill skill, int capture, int hold, CEventSprite contactSprite) {
        replace(skill, capture, 0, List.of(display(contactSprite, 0, 1)));
        replace(skill, capture, 14, List.of(move(true)));
        for (int n : List.of(18, 19, 21)) {
            var stop = new CEventValRandom(n == 21 ? 2 : 3);
            stop.setStartFrame(0); stop.setEndFrame(1);
            stop.setInt1(0); stop.setInt2(0); stop.setInt3(0); stop.setInt4(0); stop.setInt5(0); stop.setInt6(0);
            replace(skill, capture, n, List.of(stop));
        }
        replace(skill, capture, 51, List.of(touch(false)));
        replace(skill, capture, 71, List.of(change(0, 0, hold, predicate(List.of(0), List.of(), List.of()))));
    }

    private static void buildHold(Waz.Skill skill, int hold, CEventSprite local) {
        var hit = slot(skill, hold, 41);
        replace(skill, hold, 41, List.of(hit.getSkillInfoObjectList().get(1)));
        replace(skill, hold, 0, List.of(display(local, 0, 0)));
        clear(skill, hold, 48); clear(skill, hold, 52);
        // The opening and capture have already advanced the original hold clock by two updates.
        for (SkillUnit unit : skill.getPhasesInfo().get(hold).getSkillUnitCollection()) {
            for (var event : unit.getSkillInfoObjectList()) rebase(event);
            for (var loop : unit.getSkillInfoUnknownList()) rebase(loop);
        }
        replace(skill, hold, 14, List.of(move(false)));
        slot(skill, hold, 14).setSkillInfoUnknownList(new ArrayList<>(List.of(loop(0, 1))));
        replace(skill, hold, 51, List.of(touch(false)));
    }

    private static void rebase(SkillInfoObject event) {
        int elapsed = IMPACT + 1;
        event.setStartFrame(Math.max(0, event.getStartFrame() - elapsed));
        event.setEndFrame(Math.max(0, event.getEndFrame() - elapsed));
    }

    private static CEventTouch touch(boolean enemyMecha) {
        var touch = new CEventTouch(22);
        touch.setStartFrame(0); touch.setEndFrame(90);
        byte[] flags = new byte[56];
        if (enemyMecha) flags[0] = 1;
        touch.setByteData1(flags);
        return touch;
    }

    private static CEventTerm position(int start, int end, int mode, int object) {
        var term = new CEventTerm(5);
        term.setStartFrame(start); term.setEndFrame(end);
        term.setBsdxInfoCollectionList(new ArrayList<>(List.of(positionTerm(mode, object))));
        return term;
    }

    private static BsdxInfoCollection positionTerm(int mode, int object) {
        var selection = predicate(List.of(mode), List.of(), object < 0 ? List.of() : List.of(object, 0));
        selection.setInt1(20);
        return selection;
    }

    private static CEventMove move(boolean capture) {
        var move = new CEventMove(7);
        move.setStartFrame(0); move.setEndFrame(1); move.setInt1(capture ? 1 : 0);
        move.setBsdxInfoCollectionList1(new ArrayList<>(List.of(positionTerm(3, 0))));
        move.setBsdxInfoCollectionList2(new ArrayList<>(List.of(capture ? positionTerm(1, TOUCH_POSITION) : positionTerm(0, -1))));
        return move;
    }

    private static void append(Waz.Skill skill, Waz.Skill.SkillPhase phase) {
        skill.getSkillSuffixList().add(suffix(skill.getPhasesInfo().size()));
        skill.getPhasesInfo().add(phase);
        skill.setPhaseQuantity(skill.getPhasesInfo().size());
    }

    private record Route(int caller, int phase, int release) { }
    private record Halves(int left, int right) { }
}
