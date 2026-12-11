package com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.function.IntUnaryOperator;
import java.util.stream.Stream;

/** Clock and heat edits for an already copied, character-private action. */
public final class PrivateWeaponAction {
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final Waz.Skill.SkillPhase activePhase;

    private PrivateWeaponAction(Waz.Skill.SkillPhase activePhase) {
        this.activePhase = activePhase;
    }

    /** Make the private copy directly executable from every ground/air entry, with a finite ordinary exit. */
    public static PrivateWeaponAction begin(Waz.Skill target, int cancelFrame, int endFrame) {
        if (target.getSkillSuffixList().isEmpty()) target.getSkillSuffixList().add(new Waz.Skill.SkillSuffix());
        for (var entry : target.getSkillSuffixList()) {
            entry.setInt1(0);
            entry.setInt2(0);
        }
        for (var phase : target.getPhasesInfo()) phase.setSkillUnitCollection(new ArrayList<>());
        var action = new PrivateWeaponAction(target.getPhasesInfo().get(0));
        action.add(21, magnitude(2, 0, 0, 50));
        for (int slot : List.of(24, 27, 28)) action.add(slot, constant(0, 0, 100));
        action.add(47, constant(cancelFrame, endFrame, 1));
        var end = new CEventChange(34);
        end.setFlag(1);
        end.setInt1(0);
        end.setBsdxInfoCollectionList1(new ArrayList<>(List.of(term(0, List.of(0), List.of(), List.of()))));
        end.setBsdxInfoCollectionList2(new ArrayList<>(List.of(term(16, List.of(0, 2), List.of(), List.of()))));
        action.add(71, frames(end, endFrame, endFrame));
        return action;
    }

    /** A genuine donor SPM frame carries the attack shapes as well as the visible pose. */
    public void pose(Waz.Skill donor, int phase, int donorFrame, int start, int end) {
        add(0, frames(copy(at(donor, phase, 0, donorFrame, CEventSprite.class), CEventSprite.class), start, end));
    }

    public void strike(Waz.Skill donor, int phase, int donorFrame, int start, int end, int power) {
        var hit = copy(at(donor, phase, 41, donorFrame, CEventHit.class), CEventHit.class);
        ProtectedCharacterEdits.attack(hit, start, end, power).run();
        hit.setHitCount(1);
        // DX reads the final binary field as cancel flags on collision. Allow normal followups.
        hit.setSelfStunFrame(1);
        hit.setInt13(0); // DX CEventHit +60, attacker stop duration.
        hit.setInt16(0); // Attacker hit stop.
        add(41, hit);
    }

    public void step(int start, int end, int speed) {
        var direction = new CEventTerm(10);
        direction.setBsdxInfoCollectionList(new ArrayList<>(List.of(facing())));
        add(15, frames(direction, start, end));
        add(18, magnitude(3, start, end, speed));
        add(18, magnitude(3, end + 1, end + 1, 0));
    }

    public void sound(Waz.Skill donor, int phase, int donorFrame, int frame) {
        var sounds = events(donor, phase, 52, donorFrame, CEventSe.class);
        if (sounds.isEmpty()) throw new IllegalStateException("Missing SE in " + donor.getSkillNameJapanese());
        for (var sound : sounds) add(52, frames(copy(sound, CEventSe.class), frame, frame));
    }

    /** Emit one real, detached projectile from a low offset along the shooter's facing. */
    public CEventEffect shot(Waz.Skill donor, int phase, int donorFrame, int barrel, int frame, int speed, int side) {
        var effect = projectile(donor, phase, donorFrame, barrel, frame);
        effectTerm(effect, 7, position(0));
        effectTerm(effect, 8, facing());
        effectValue(effect, 9, side < 0 ? -90 : 90);
        effectValue(effect, 10, Math.abs(side));
        effectValue(effect, 11, 12);
        effectTerm(effect, 28, facing());
        effectValue(effect, 29, 0);
        effectValue(effect, 31, speed);
        effectValue(effect, 32, 0);
        effectValue(effect, 33, 0);
        effectValue(effect, 34, 0);
        return effect;
    }

    public void bomb(Waz.Skill donor, int frame, int height) {
        var effect = projectile(donor, 0, 10, 0, frame);
        effectTerm(effect, 7, position(1));
        effectValue(effect, 9, 0);
        effectValue(effect, 10, 0);
        effectValue(effect, 11, height);
        effectValue(effect, 31, 0);
        effectValue(effect, 32, -16);
        effectValue(effect, 33, 50);
    }

    /** Release one projectile with its donor's muzzle, launch vector and ballistics. */
    public CEventEffect projectile(Waz.Skill donor, int phase, int donorFrame, int barrel, int frame) {
        var candidates = events(donor, phase, 48, donorFrame, CEventEffect.class).stream()
                .filter(effect -> Integer.valueOf(1).equals(effect.getInt1())).toList();
        var effect = copy(candidates.get(barrel), CEventEffect.class);
        frames(effect, frame, frame);
        for (var child : effect.getCeventEffectUnitList()) if (child.getData() != null) frames(child.getData(), 0, 0);
        effectValue(effect, 4, 1);
        effectValue(effect, 6, 0);
        add(48, effect);
        return effect;
    }

    private void add(int slot, SkillInfoObject event) {
        var units = activePhase.getSkillUnitCollection();
        var unit = units.stream().filter(u -> u.getUnitQuantity() == slot).findFirst().orElseGet(() -> {
            var created = new SkillUnit(slot, "");
            units.add(created);
            units.sort(Comparator.comparing(SkillUnit::getUnitQuantity));
            return created;
        });
        event.setSlotNum(slot);
        unit.getSkillInfoObjectList().add(event);
        unit.getSkillInfoObjectList().sort(Comparator.comparing(SkillInfoObject::getStartFrame));
    }

    private static <T extends SkillInfoObject> List<T> events(Waz.Skill donor, int phase, int slot,
                                                              int frame, Class<T> type) {
        return donor.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == slot).flatMap(u -> u.getSkillInfoObjectList().stream())
                .filter(type::isInstance).map(type::cast)
                .filter(e -> e.getStartFrame() <= frame && e.getEndFrame() >= frame).toList();
    }

    private static <T extends SkillInfoObject> T at(Waz.Skill donor, int phase, int slot, int frame, Class<T> type) {
        var matches = events(donor, phase, slot, frame, type);
        if (matches.size() != 1) throw new IllegalStateException("Ambiguous donor " + donor.getSkillNameJapanese()
                + " phase " + phase + " slot " + slot + " frame " + frame);
        return matches.get(0);
    }

    private static BsdxInfoCollection term(int root, List<Integer> types, List<Integer> params, List<Integer> objects) {
        var result = new BsdxInfoCollection();
        result.setInt1(root); result.setInt2(0);
        result.setTypeList(new ArrayList<>(types));
        result.setParamList(new ArrayList<>(params));
        result.setIntList3(new ArrayList<>(objects));
        return result;
    }

    private static BsdxInfoCollection facing() { return term(18, List.of(3, 0), List.of(0, 0), List.of(0, 0)); }
    private static BsdxInfoCollection position(int object) { return term(20, List.of(1), List.of(), List.of(object, 0)); }

    private static <T extends SkillInfoObject> T frames(T event, int start, int end) {
        event.setStartFrame(start);
        event.setEndFrame(end);
        return event;
    }

    private static CEventVal constant(int start, int end, int value) {
        var event = new CEventVal(0);
        event.setInt1(0); event.setInt2(value); event.setInt3(0); event.setInt4(value);
        return frames(event, start, end);
    }

    private static CEventValRandom magnitude(int type, int start, int end, int value) {
        var event = new CEventValRandom(type);
        event.setInt1(0); event.setInt2(value); event.setInt3(0);
        event.setInt4(0); event.setInt5(value); event.setInt6(0);
        return frames(event, start, end);
    }

    private static void effectValue(CEventEffect effect, int slot, int value) {
        int type = CEventEffect.CEVENT_EFFECT_TYPES[slot].getType();
        effectParameter(effect, slot, magnitude(type, 0, 0, value));
    }

    private static void effectTerm(CEventEffect effect, int slot, BsdxInfoCollection expression) {
        var value = new CEventTerm(CEventEffect.CEVENT_EFFECT_TYPES[slot].getType());
        value.setBsdxInfoCollectionList(new ArrayList<>(List.of(expression)));
        effectParameter(effect, slot, frames(value, 0, 0));
    }

    private static void effectParameter(CEventEffect effect, int slot, SkillInfoObject data) {
        var list = effect.getCeventEffectUnitList();
        var parameter = list.stream().filter(p -> p.getUnitSlotNum() == slot).findFirst().orElseGet(() -> {
            var created = new CEventEffect.CEventEffectUnit();
            created.setCeventEffectUnitQuantity(slot);
            created.setUnitSlotNum(slot);
            list.add(created);
            list.sort(Comparator.comparing(CEventEffect.CEventEffectUnit::getUnitSlotNum));
            return created;
        });
        parameter.setBuffer(1);
        data.setSlotNum(data.getTypeId());
        parameter.setData(data);
    }

    private static <T> T copy(T source, Class<T> type) {
        try {
            return JSON.readValue(JSON.writeValueAsBytes(source), type);
        } catch (IOException error) {
            throw new IllegalStateException("Unable to copy private weapon resource", error);
        }
    }

    public static void retimePhase(Waz.Skill skill, int phase, int numerator, int denominator) {
        if (numerator <= 0 || denominator <= 0) throw new IllegalArgumentException("Positive frame ratio required");
        retimePhase(skill, phase, f -> Math.toIntExact((long) f * numerator / denominator));
    }

    /** Phase indices are zero-based. Different original cues keep their order on the new clock. */
    public static void retimePhase(Waz.Skill skill, int phase, IntUnaryOperator newFrame) {
        var events = new ArrayList<SkillInfoObject>();
        for (var unit : skill.getPhasesInfo().get(phase).getSkillUnitCollection()) {
            events.addAll(unit.getSkillInfoObjectList());
            events.addAll(unit.getSkillInfoUnknownList());
        }
        var starts = new TreeMap<Integer, Integer>();
        for (var event : events) if (event.getStartFrame() >= 0) starts.put(event.getStartFrame(), 0);
        int previous = -1;
        for (var entry : starts.entrySet()) {
            previous = Math.max(previous + 1, newFrame.applyAsInt(entry.getKey()));
            entry.setValue(previous);
        }
        IntUnaryOperator at = frame -> {
            var anchor = starts.floorEntry(frame);
            return Math.max(anchor == null ? 0 : anchor.getValue(), newFrame.applyAsInt(frame));
        };
        IntUnaryOperator through = frame -> {
            var anchor = starts.floorEntry(frame);
            return Math.max(anchor == null ? 0 : anchor.getValue(), at.applyAsInt(Math.addExact(frame, 1)) - 1);
        };
        for (var event : events) retimeEvent(event, 0, 0, at, through);
    }

    private static void retimeEvent(SkillInfoObject event, int origin, int newOrigin,
                                    IntUnaryOperator at, IntUnaryOperator through) {
        if (event == null || event.getStartFrame() < 0 || event.getEndFrame() < event.getStartFrame()) return;
        int start = Math.addExact(origin, event.getStartFrame());
        int end = Math.addExact(origin, event.getEndFrame());
        int newStart = at.applyAsInt(start);
        int newEnd = start == end ? newStart : Math.max(newStart, through.applyAsInt(end));
        event.setStartFrame(newStart - newOrigin);
        event.setEndFrame(newEnd - newOrigin);
        // Embedded parameter curves use elapsed time in their parent. A referenced projectile,
        // hit reaction and its own playback duration have independent clocks.
        parameters(event).forEach(parameter -> retimeEvent(parameter, start, newStart, at, through));
    }

    private static Stream<SkillInfoObject> parameters(SkillInfoObject event) {
        if (event instanceof CEventEffect e) return e.getCeventEffectUnitList().stream().map(CEventEffect.CEventEffectUnit::getData);
        if (event instanceof CEventHit e) return e.getCeventHitUnitList().stream().map(CEventHit.CEventHitUnit::getData);
        if (event instanceof CEventCharge e) return e.getCeventChargeUnitList().stream().map(CEventCharge.CEventChargeUnit::getData);
        if (event instanceof CEventHeight e) return e.getCeventHeightUnitList().stream().map(CEventHeight.CEventHeightUnit::getData);
        if (event instanceof CEventEscape e) return e.getCeventEscapeUnitList().stream().map(CEventEscape.CEventEscapeUnit::getData);
        if (event instanceof CEventCamera e) return e.getCeventCameraUnitList().stream().map(CEventCamera.CEventCameraUnit::getData);
        if (event instanceof CEventCpuButton e) return e.getCeventCpuButtonUnitList().stream().map(CEventCpuButton.CEventCpuButtonUnit::getData);
        if (event instanceof CEventScreenEffect e) return e.getCeventScreenEffectUnitList().stream().map(CEventScreenEffect.CEventScreenEffectUnit::getData);
        if (event instanceof CEventScreenLine e) return e.getCeventScreenLineUnitList().stream().map(CEventScreenLine.CEventScreenLineUnit::getData);
        if (event instanceof CEventRadialLine e) return e.getCeventRadialLineUnitList().stream().map(CEventRadialLine.CEventRadialLineUnit::getData);
        return Stream.empty();
    }

    /** DX slot 40 contributes a raw heat delta to this actor's root. Only inspect this private graph. */
    public static void clearActionHeat(Waz.Skill skill) {
        for (var phase : skill.getPhasesInfo()) for (var unit : phase.getSkillUnitCollection()) {
            if (!Integer.valueOf(40).equals(unit.getUnitQuantity())) continue;
            for (var event : unit.getSkillInfoObjectList()) {
                if (event instanceof CEventVal value && Integer.valueOf(0).equals(value.getTypeId())
                        && Integer.valueOf(0).equals(value.getInt1()) && Integer.valueOf(0).equals(value.getInt3())
                        && value.getInt2() >= 0 && value.getInt4() >= 0) {
                    value.setInt2(0);
                    value.setInt4(0);
                }
            }
        }
    }
}
