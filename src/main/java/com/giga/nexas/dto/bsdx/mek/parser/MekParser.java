package com.giga.nexas.dto.bsdx.mek.parser;

import com.giga.nexas.dto.bsdx.BsdxParser;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.checker.MekChecker;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEvent;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventMove;
import com.giga.nexas.exception.OperationException;
import com.giga.nexas.io.BinaryReader;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * @Author 这位同学(Karaik)
 *
 * 另外感谢（排名不分先后）
 * @；）
 * @蓝色幻想
 * @柚木式子
 * 对逆向做出的贡献
 */
public class MekParser implements BsdxParser<Mek> {
    // Empty groups are the norm in BSDX materials. A zero-length array has no mutable elements.
    private static final int[] NO_GROUP_VALUES = new int[0];

    @Override
    public String supportExtension() {
        return "mek";
    }

    @Override
    public Mek parse(byte[] bytes, String filename, String charset) {
        var head = readHeader(bytes, bytes == null ? 0 : bytes.length);
        var mek = new Mek();
        mek.setMekHead(head);
        mek.setFileName(filename);
        mek.getMekBlocks().calculateBlockSizes(head);
        try {
            // Keep each variable-length section bounded. Fixed pairs and the final material block
            // can be read in place without exposing the next section to a string or count reader.
            parseMekInfo(mek.getMekBasicInfo(), basicBlock(bytes, head), charset);
            parseMekPairBlock(mek, bytes, head.getSequence2());
            parseMekWeaponInfo(mek, Arrays.copyOfRange(bytes, head.getSequence3(), head.getSequence4()), charset);
            parseMekAiInfoBlock(mek, Arrays.copyOfRange(bytes, head.getSequence4(), head.getSequence5()), charset);
            parseVoiceInfo(mek, Arrays.copyOfRange(bytes, head.getSequence5(), head.getSequence6()), charset);
            parseMekMaterialBlock(mek, bytes, head.getSequence6());
        } catch (IndexOutOfBoundsException error) {
            throw truncated(filename, error);
        }
        return mek;
    }

    /** Catalog lookup for an already decoded PAC member. No weapons, AI, voices or materials are constructed. */
    public Mek.MekBasicInfo readBasicInfo(byte[] bytes, String charset) {
        var head = readHeader(bytes, bytes == null ? 0 : bytes.length);
        return basicInfo(basicBlock(bytes, head), charset);
    }

    /** Flat resource folders need only the header and first block, even for large material tables. */
    public Mek.MekBasicInfo readBasicInfo(Path path, String charset) throws IOException {
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            byte[] header = new byte[MekChecker.HEADER_BYTES];
            file.readFully(header);
            var head = readHeader(header, file.length());
            byte[] block = new byte[head.getSequence2() - head.getSequence1()];
            file.readFully(block);
            return basicInfo(block, charset);
        }
    }

    private static byte[] basicBlock(byte[] bytes, Mek.MekHead head) {
        return Arrays.copyOfRange(bytes, head.getSequence1(), head.getSequence2());
    }

    private static Mek.MekBasicInfo basicInfo(byte[] block, String charset) {
        var info = new Mek.MekBasicInfo();
        try {
            parseMekInfo(info, block, charset);
        } catch (IndexOutOfBoundsException error) {
            throw truncated("basic information", error);
        }
        return info;
    }

    private static OperationException truncated(String section, IndexOutOfBoundsException cause) {
        var error = new OperationException(500, "Truncated BSDX MEK data · " + section);
        error.initCause(cause);
        return error;
    }

    private static Mek.MekHead readHeader(byte[] bytes, long length) {
        if (bytes == null || bytes.length < MekChecker.HEADER_BYTES) {
            throw new OperationException(500, "Truncated BSDX MEK header.");
        }
        var head = new Mek.MekHead();
        var reader = new BinaryReader(bytes);
        head.setSequence1(reader.readInt());
        head.setSequence2(reader.readInt());
        head.setSequence3(reader.readInt());
        head.setSequence4(reader.readInt());
        head.setSequence5(reader.readInt());
        head.setSequence6(reader.readInt());
        if (!MekChecker.hasValidLayout(head, length)) {
            throw new OperationException(500, "Invalid BSDX MEK section offsets.");
        }
        return head;
    }

    /** Bound every count by the minimum size of one element, without multiplying untrusted integers. */
    private static int readCount(BinaryReader reader, int minimumBytes, String label) {
        int count = reader.readInt();
        if (count < 0 || count > reader.remaining() / minimumBytes) {
            throw new OperationException(500, "Invalid MEK " + label + " count · " + count);
        }
        return count;
    }

    private static void requireEnd(BinaryReader reader, String label) {
        if (reader.hasRemaining()) throw new OperationException(500, "Unexpected bytes in MEK " + label + ".");
    }

    private static void parseMekInfo(Mek.MekBasicInfo mekInfo, byte[] bytes, String charset) {
        BinaryReader reader = new BinaryReader(bytes, charset);
        mekInfo.setMekName(reader.readNullTerminatedString());

        reader.setCharset("UTF-8");
        mekInfo.setMekNameEnglish(reader.readNullTerminatedString());

        reader.setCharset(charset);
        mekInfo.setPilotNameKanji(reader.readNullTerminatedString());

        reader.setCharset("UTF-8");
        mekInfo.setPilotNameRoma(reader.readNullTerminatedString());

        // 机体描述
        reader.setCharset(charset);
        mekInfo.setMekDescription(reader.readNullTerminatedString());

        mekInfo.setWazFileSequence(reader.readInt());
        mekInfo.setSpmFileSequence(reader.readInt());
        mekInfo.setMekType(reader.readInt());
        mekInfo.setHealthRecovery(reader.readInt());
        mekInfo.setForceOnKill(reader.readInt());
        mekInfo.setBaseHealth(reader.readInt());
        mekInfo.setEnergyIncreaseLevel1(reader.readInt());
        mekInfo.setEnergyIncreaseLevel2(reader.readInt());
        mekInfo.setBoosterLevel(reader.readInt());
        mekInfo.setBoosterIncreaseLevel(reader.readInt());
        mekInfo.setPermanentArmor(reader.readInt());
        mekInfo.setComboImpactFactor(reader.readInt());
        mekInfo.setFightingAbility(reader.readInt());
        mekInfo.setShootingAbility(reader.readInt());
        mekInfo.setDurability(reader.readInt());
        mekInfo.setMobility(reader.readInt());
        mekInfo.setPhysicsWeight(reader.readInt());
        mekInfo.setWalkingSpeed(reader.readInt());
        mekInfo.setNormalDashSpeed(reader.readInt());
        mekInfo.setSearchDashSpeed(reader.readInt());
        mekInfo.setBoostDashSpeed(reader.readInt());
        mekInfo.setAutoHoverHeight(reader.readInt());
        requireEnd(reader, "basic information");
    }

    /**
     * 14*8
     */
    private static void parseMekPairBlock(Mek mek, byte[] bytes, int start) {
        Mek.MekPairBlock mekPairBlock = mek.getMekPairBlock();
        BinaryReader reader = new BinaryReader(bytes);
        reader.seek(start);

        List<Mek.MekPairBlock.Pair> unkPair = mekPairBlock.getUnkPair();
        for (int i = 0; i < 14; i++) {
            Mek.MekPairBlock.Pair pair = new Mek.MekPairBlock.Pair();
            pair.setInt1(reader.readInt());
            pair.setInt2(reader.readInt());
            unkPair.add(pair);
        }
    }

    /**
     * 解析武装信息块
     */
    private static void parseMekWeaponInfo(Mek mek, byte[] bytes, String charset) {
        Map<Integer, Mek.MekWeaponInfo> mekWeaponInfoMap = mek.getMekWeaponInfoMap();
        BinaryReader reader = new BinaryReader(bytes, charset);

        // This is a file record count, not the equipment menu capacity. Original files can exceed 153.
        int weaponCount = readCount(reader, Integer.BYTES, "weapon");
        for (int i = 0; i < weaponCount; i++) {

            // 起始符
            int flag = reader.readInt();
            if (flag != 1) {
                continue;
            }

            Mek.MekWeaponInfo mekWeaponInfo = new Mek.MekWeaponInfo();
            // 记录绝对偏移
            mekWeaponInfo.setOffset(mek.getMekHead().getSequence3() + reader.getPosition());

            reader.setCharset(charset);
            mekWeaponInfo.setWeaponName(reader.readNullTerminatedString());
            mekWeaponInfo.setWeaponSequence(reader.readNullTerminatedString());
            mekWeaponInfo.setWeaponDescription(reader.readNullTerminatedString());

            mekWeaponInfo.setSwitchToMekNo(reader.readInt());
            mekWeaponInfo.setWazSequence(reader.readInt());
            mekWeaponInfo.setForceCrashAmount(reader.readInt());
            mekWeaponInfo.setHeatMaxConsumption(reader.readInt());
            mekWeaponInfo.setHeatMinConsumption(reader.readInt());
            mekWeaponInfo.setUpgradeExp(reader.readInt());
            mekWeaponInfo.setStartPointWhenDemonstrate(reader.readInt());
            mekWeaponInfo.setWeaponCategory(reader.readInt());
            mekWeaponInfo.setWeaponType(reader.readInt());
            mekWeaponInfo.setMeleeSkillFlag(reader.readInt());
            mekWeaponInfo.setColdWeaponSkillFlag(reader.readInt());
            mekWeaponInfo.setMissileSkillFlag(reader.readInt());
            mekWeaponInfo.setBulletCategorySkillFlag(reader.readInt());
            mekWeaponInfo.setOpticalWeaponSkillFlag(reader.readInt());
            mekWeaponInfo.setDroneSkillFlag(reader.readInt());
            mekWeaponInfo.setExplosiveSkillFlag(reader.readInt());
            mekWeaponInfo.setDefensiveWeaponSkillFlag(reader.readInt());
            mekWeaponInfo.setWeaponIdentifier(reader.readInt());
            mekWeaponInfo.setWeaponUnknownProperty19(reader.readInt());

            mekWeaponInfoMap.put(i, mekWeaponInfo);
        }
        requireEnd(reader, "weapons");
    }

    /**
     * ai信息块
     */
    private static void parseMekAiInfoBlock(Mek mek, byte[] bytes, String charset) {
        List<Mek.MekAiInfo> aiInfoList = mek.getMekAiInfoList();
        BinaryReader reader = new BinaryReader(bytes, charset);

        int aiCount = readCount(reader, 2 + Integer.BYTES, "AI profile");
        for (int i = 0; i < aiCount; i++) {
            Mek.MekAiInfo mekAiInfo = new Mek.MekAiInfo();
            mekAiInfo.setAiTypeJapanese(reader.readNullTerminatedString());
            mekAiInfo.setAiTypeEnglish(reader.readNullTerminatedString());
            int actionCount = readCount(reader, Short.BYTES, "AI event");
            for (int j = 0; j < actionCount; j++) {
                short type = reader.readShort();

                CCpuEvent event;
                if (type == 1) {
                    event = new CCpuEventMove();
                    event.readInfo(reader);
                } else if (type == 2) {
                    event = new CCpuEventAttack();
                    event.readInfo(reader);
                } else {
                    throw new OperationException(500, "Unknown MEK AI event type · " + type);
                }

                event.setType(type);
                mekAiInfo.getCpuEventList().add(event);
            }
            aiInfoList.add(mekAiInfo);
        }
        requireEnd(reader, "AI profiles");
    }

    private static void parseVoiceInfo(Mek mek, byte[] bytes, String charset) {
        Mek.MekVoiceInfo mekVoiceInfo = mek.getMekVoiceInfo();
        BinaryReader reader = new BinaryReader(bytes, charset);

        mekVoiceInfo.setVersion(reader.readInt());

        int emotionCount = readCount(reader, 2, "emotion");
        for (int i = 0; i < emotionCount; i++) {
            Mek.MekVoiceInfo.Emotion emotion = new Mek.MekVoiceInfo.Emotion();
            emotion.setName(reader.readNullTerminatedString());
            emotion.setToken(reader.readNullTerminatedString());
            mekVoiceInfo.getEmotions().add(emotion);
        }

        int voiceSlotCount = readCount(reader, 2, "voice slot");
        for (int i = 0; i < voiceSlotCount; i++) {
            Mek.MekVoiceInfo.VoiceSlot voiceSlot = new Mek.MekVoiceInfo.VoiceSlot();
            voiceSlot.setName(reader.readNullTerminatedString());
            voiceSlot.setToken(reader.readNullTerminatedString());
            mekVoiceInfo.getVoiceSlots().add(voiceSlot);
        }

        // 按列数 voiceSlotCount 连续读到区块结束
        // 每个单元：int32 n，然后 (int1,int2,int3) * n
        final List<List<List<Mek.MekVoiceInfo.Entry>>> table = mekVoiceInfo.getTable();
        int rows = 0;
        // A no-voice unit legitimately has zero slots and no rows. Trailing bytes with zero slots
        // would otherwise keep allocating empty rows without ever advancing the cursor.
        if (voiceSlotCount == 0) requireEnd(reader, "empty voice table");
        while (reader.hasRemaining()) {
            if (voiceSlotCount > reader.remaining() / Integer.BYTES) {
                throw new OperationException(500, "Truncated MEK voice row.");
            }
            List<List<Mek.MekVoiceInfo.Entry>> row = new ArrayList<>(voiceSlotCount);
            for (int c = 0; c < voiceSlotCount; c++) {
                int n = readCount(reader, 3 * Integer.BYTES, "voice entry");
                List<Mek.MekVoiceInfo.Entry> cell = new ArrayList<>(n);
                for (int k = 0; k < n; k++) {
                    Mek.MekVoiceInfo.Entry entry = new Mek.MekVoiceInfo.Entry();
                    entry.setVoiceType(reader.readInt());
                    entry.setGroupId(reader.readInt());
                    entry.setWeight(reader.readInt());
                    cell.add(entry);
                }
                row.add(cell);
            }
            table.add(row);
            rows++;
        }

        // 推导内建情绪行数（文件未显式存储）
        mekVoiceInfo.builtinEmotionCount = rows - emotionCount;
    }

    private static void parseMekMaterialBlock(Mek mek, byte[] bytes, int blockStart) {
        var reader = new BinaryReader(bytes);
        reader.seek(blockStart);
        List<Mek.MekMaterialBlock.PluginEntry> all = new ArrayList<>();
        for (int i = 0; i < 7; i++) all.add(readPluginEntry(reader, blockStart));

        // Each entry contains three group counts, even when every group is empty.
        int extra = readCount(reader, 3 * Integer.BYTES, "additional material");
        for (int i = 0; i < extra; i++) all.add(readPluginEntry(reader, blockStart));
        int regular = all.size();
        while (reader.hasRemaining()) all.add(readPluginEntry(reader, blockStart));

        var out = mek.getMekMaterialBlock();
        out.setExtraRegularCount(extra);
        out.setRegularCount(regular);
        out.setEntries(all);
        // Keep independently editable list structures, not views backed by the full list.
        out.setRegularEntries(new ArrayList<>(all.subList(0, regular)));
        out.setTrailingEntries(new ArrayList<>(all.subList(regular, all.size())));
    }

    private static Mek.MekMaterialBlock.PluginEntry readPluginEntry(BinaryReader reader, int blockStart) {
        int start = reader.getPosition();
        var entry = new Mek.MekMaterialBlock.PluginEntry();
        entry.setSpriteGroups(readGroups(reader, "sprite group"));
        entry.setSeGroups(readGroups(reader, "sound group"));
        entry.setVoiceGroups(readGroups(reader, "voice group"));
        // Plugin offsets are relative to the material block. Weapon offsets remain file-absolute.
        entry.setOffset(start - blockStart);
        entry.setLength(reader.getPosition() - start);
        return entry;
    }

    private static List<int[]> readGroups(BinaryReader reader, String label) {
        int count = readCount(reader, Integer.BYTES, label);
        List<int[]> groups = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int length = readCount(reader, Integer.BYTES, "material index");
            int[] values = length == 0 ? NO_GROUP_VALUES : new int[length];
            for (int j = 0; j < length; j++) values[j] = reader.readInt();
            groups.add(values);
        }
        return groups;
    }
}
