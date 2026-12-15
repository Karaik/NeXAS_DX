package com.giga.nexas.dto.bfe;

import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;
import lombok.Getter;
import lombok.Setter;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The action table and Tama.dat use the same record grammar. */
@Getter
@Setter
public final class BfeWaz extends Bfe {
    private List<Action> actions = new ArrayList<>();

    public static BfeWaz read(Path path) throws IOException {
        return read(path, JAPANESE);
    }

    public static BfeWaz read(Path path, Charset encoding) throws IOException {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        require(name.endsWith(".waz") || name.equals("tama.dat"), "Not a BFE action table: " + name);
        return parse(Files.readAllBytes(path), name.endsWith(".dat") ? "dat" : "waz", encoding);
    }

    public static BfeWaz parse(byte[] data, String extension, Charset encoding) throws IOException {
        BfeWaz waz = new BfeWaz();
        waz.load(extension, data, encoding);
        return waz;
    }

    @Override
    protected void readData(BinaryReader in) throws IOException {
        int count = u16(in);
        for (int i = 0; i < count; i++) {
            Action action = new Action();
            action.read(in);
            actions.add(action);
        }
    }

    @Override
    protected void writeData(BinaryWriter out) throws IOException {
        u16(out, actions.size());
        for (Action action : actions) action.write(out);
    }

    public record Loop(int end, int start, int count) {}

    @Getter
    @Setter
    public static final class Action {
        private String name;
        private byte[] nameTail;
        private int group, kind, heat, maxHits, actionCounter, experience;
        private short shortField50;
        private int aiDistance, aiHeight, rangeBits, heightBits;
        private byte[] algorithmList;
        private List<Loop> loops = new ArrayList<>();
        private byte byteField107;
        private List<Phase> phases = new ArrayList<>();

        private void read(BinaryReader in) throws IOException {
            Text text = fixedString(in, 40);
            name = text.value();
            nameTail = text.tail();
            group = u8(in);
            kind = u8(in);
            heat = u16(in);
            maxHits = u16(in);
            actionCounter = u16(in);
            experience = u16(in);
            shortField50 = in.readShort();
            aiDistance = in.readInt();
            aiHeight = in.readInt();
            rangeBits = u8(in);
            heightBits = u8(in);
            algorithmList = in.readBytes(32);
            for (int j = 0; j < 4; j++) loops.add(new Loop(u8(in), u8(in), u8(in)));
            int count = u8(in);
            byteField107 = in.readByte();
            for (int j = 0; j < count; j++) {
                Phase phase = new Phase();
                phase.read(in);
                phases.add(phase);
            }
        }

        private void write(BinaryWriter out) throws IOException {
            fixedString(out, 40, name, nameTail);
            u8(out, group);
            u8(out, kind);
            u16(out, heat);
            u16(out, maxHits);
            u16(out, actionCounter);
            u16(out, experience);
            out.writeShort(shortField50);
            out.writeInt(aiDistance);
            out.writeInt(aiHeight);
            u8(out, rangeBits);
            u8(out, heightBits);
            bytes(out, algorithmList, 32);
            require(loops.size() == 4, "Expected four loop slots");
            for (Loop loop : loops) {
                u8(out, loop.end());
                u8(out, loop.start());
                u8(out, loop.count());
            }
            u8(out, phases.size());
            out.writeByte(byteField107);
            for (Phase phase : phases) phase.write(out);
        }
    }

    @Getter
    @Setter
    public static final class Phase {
        private int flags;
        private byte[] touch;
        private byte smokeSpeed, byteField9;
        private int goAir, goEnd, goAnimationEnd;
        private byte[] otherTransitions;
        private short[] transitionParameters;
        private short[] speed, movementDirection, spriteDirection, jump, screenZoom, camera;
        private int hitFlags, element, damageType;
        private byte byteField153;
        private short power, minimumPower, comboCorrection;
        private int hitWait, hitScale, mechHits, projectileHits;
        private short shakeScale, explosionTimer, hitSound;
        private int koVoiceRate;
        private byte byteField171;
        private short[] mechEffect, projectileEffect, hitZoom, mechReaction, projectileReaction, effect, landingEffect;
        private short shortField238, tama;
        private int fireType, rangeType;
        private short fireSound;
        private short[] fireParameters, shake, blink, lockTargets;
        private byte[] tail;
        private List<Event> events = new ArrayList<>();

        private void read(BinaryReader in) {
            flags = u8(in);
            touch = in.readBytes(7);
            smokeSpeed = in.readByte();
            byteField9 = in.readByte();
            goAir = in.readByte();
            goEnd = in.readByte();
            goAnimationEnd = in.readByte();
            otherTransitions = in.readBytes(13);
            transitionParameters = shorts(in, 6);
            speed = shorts(in, 9);
            movementDirection = shorts(in, 12);
            spriteDirection = shorts(in, 12);
            jump = shorts(in, 12);
            screenZoom = shorts(in, 7);
            camera = shorts(in, 4);
            hitFlags = u8(in);
            element = u8(in);
            damageType = u8(in);
            byteField153 = in.readByte();
            power = in.readShort();
            minimumPower = in.readShort();
            comboCorrection = in.readShort();
            hitWait = u8(in);
            hitScale = u8(in);
            mechHits = u8(in);
            projectileHits = u8(in);
            shakeScale = in.readShort();
            explosionTimer = in.readShort();
            hitSound = in.readShort();
            koVoiceRate = u8(in);
            byteField171 = in.readByte();
            mechEffect = shorts(in, 3);
            projectileEffect = shorts(in, 3);
            hitZoom = shorts(in, 7);
            mechReaction = shorts(in, 7);
            projectileReaction = shorts(in, 7);
            effect = shorts(in, 3);
            landingEffect = shorts(in, 3);
            shortField238 = in.readShort();
            tama = in.readShort();
            fireType = u8(in);
            rangeType = u8(in);
            fireSound = in.readShort();
            fireParameters = shorts(in, 39);
            shake = shorts(in, 2);
            blink = shorts(in, 8);
            lockTargets = shorts(in, 24);
            int count = u8(in);
            tail = in.readBytes(3);
            for (int i = 0; i < count; i++) {
                Event event = new Event();
                event.read(in);
                events.add(event);
            }
        }

        private void write(BinaryWriter out) throws IOException {
            u8(out, flags);
            bytes(out, touch, 7);
            out.writeByte(smokeSpeed);
            out.writeByte(byteField9);
            i8(out, goAir);
            i8(out, goEnd);
            i8(out, goAnimationEnd);
            bytes(out, otherTransitions, 13);
            shorts(out, transitionParameters, 6);
            shorts(out, speed, 9);
            shorts(out, movementDirection, 12);
            shorts(out, spriteDirection, 12);
            shorts(out, jump, 12);
            shorts(out, screenZoom, 7);
            shorts(out, camera, 4);
            u8(out, hitFlags);
            u8(out, element);
            u8(out, damageType);
            out.writeByte(byteField153);
            out.writeShort(power);
            out.writeShort(minimumPower);
            out.writeShort(comboCorrection);
            u8(out, hitWait);
            u8(out, hitScale);
            u8(out, mechHits);
            u8(out, projectileHits);
            out.writeShort(shakeScale);
            out.writeShort(explosionTimer);
            out.writeShort(hitSound);
            u8(out, koVoiceRate);
            out.writeByte(byteField171);
            shorts(out, mechEffect, 3);
            shorts(out, projectileEffect, 3);
            shorts(out, hitZoom, 7);
            shorts(out, mechReaction, 7);
            shorts(out, projectileReaction, 7);
            shorts(out, effect, 3);
            shorts(out, landingEffect, 3);
            out.writeShort(shortField238);
            out.writeShort(tama);
            u8(out, fireType);
            u8(out, rangeType);
            out.writeShort(fireSound);
            shorts(out, fireParameters, 39);
            shorts(out, shake, 2);
            shorts(out, blink, 8);
            shorts(out, lockTargets, 24);
            u8(out, events.size());
            bytes(out, tail, 3);
            for (Event event : events) event.write(out);
        }
    }

    @Getter
    @Setter
    public static final class Event {
        private short waitMin, waitMax, animation, dashAnimation;
        private int flags, animationType, fixedDirection;
        private byte byteField11;
        private int attackRectangles;
        private byte armorRate, byteField17;
        private short attribute, attributeValue, playSound;
        private byte soundLoop, byteField25;
        private short stopSound;
        private Voice voice;
        private int inactiveProbability;
        private byte byteField31;
        private short[] zoom;
        private short shortField46;

        private void read(BinaryReader in) {
            waitMin = in.readShort();
            waitMax = in.readShort();
            animation = in.readShort();
            dashAnimation = in.readShort();
            flags = u8(in);
            animationType = u8(in);
            fixedDirection = u8(in);
            byteField11 = in.readByte();
            attackRectangles = in.readInt();
            armorRate = in.readByte();
            byteField17 = in.readByte();
            attribute = in.readShort();
            attributeValue = in.readShort();
            playSound = in.readShort();
            soundLoop = in.readByte();
            byteField25 = in.readByte();
            stopSound = in.readShort();
            int category = in.readByte();
            int choice = in.readByte();
            int probability = u8(in);
            if (category == -1 && choice == -1) {
                inactiveProbability = probability;
            } else {
                voice = new Voice();
                voice.category = category;
                voice.choice = choice;
                voice.probability = probability;
            }
            byteField31 = in.readByte();
            zoom = shorts(in, 7);
            shortField46 = in.readShort();
        }

        private void write(BinaryWriter out) throws IOException {
            out.writeShort(waitMin);
            out.writeShort(waitMax);
            out.writeShort(animation);
            out.writeShort(dashAnimation);
            u8(out, flags);
            u8(out, animationType);
            u8(out, fixedDirection);
            out.writeByte(byteField11);
            out.writeInt(attackRectangles);
            out.writeByte(armorRate);
            out.writeByte(byteField17);
            out.writeShort(attribute);
            out.writeShort(attributeValue);
            out.writeShort(playSound);
            out.writeByte(soundLoop);
            out.writeByte(byteField25);
            out.writeShort(stopSound);
            i8(out, voice == null ? -1 : voice.category);
            i8(out, voice == null ? -1 : voice.choice);
            u8(out, voice == null ? inactiveProbability : voice.probability);
            out.writeByte(byteField31);
            shorts(out, zoom, 7);
            out.writeShort(shortField46);
        }
    }

    @Getter
    @Setter
    public static final class Voice {
        private int category, choice, probability;
    }
}
