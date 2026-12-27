package com.giga.nexas.dto.bsdx.grp.parser.impl;

import com.giga.nexas.dto.bsdx.grp.Grp;
import com.giga.nexas.dto.bsdx.grp.groupmap.MapGroupGrp;
import com.giga.nexas.dto.bsdx.grp.parser.GrpFileParser;
import com.giga.nexas.exception.OperationException;
import com.giga.nexas.io.BinaryReader;

import java.util.ArrayList;
import java.util.List;

/**
 * @Author 这位同学(Karaik)
 * @Date 2025/5/10
 * @Description
 */
public class MapGroupGrpParser implements GrpFileParser<Grp> {

    @Override
    public String getParserKey() {
        return "mapgroup";
    }

    @Override
    public Grp parse(BinaryReader reader) {
        try {
            var result = readGroups(reader);
            if (reader.hasRemaining()) throw new OperationException(500, "Unexpected bytes after the MapGroup catalog.");
            return result;
        } catch (IndexOutOfBoundsException error) {
            var failure = new OperationException(500, "Truncated MapGroup data at byte " + reader.getPosition() + ".");
            failure.initCause(error);
            throw failure;
        }
    }

    private MapGroupGrp readGroups(BinaryReader reader) {
        MapGroupGrp result = new MapGroupGrp();
        // Sparse entries have only an existence flag. Do not assume an original or expanded catalog size.
        int groupCount = readCount(reader, Integer.BYTES, "group");
        for (int gi = 0; gi < groupCount; gi++) {
            MapGroupGrp.MapGroup group = new MapGroupGrp.MapGroup();

            // 读取存在标志
            int existFlag = reader.readInt();
            group.setExistFlag(existFlag);

            if (existFlag != 0) {
                // 读取组名
                group.setGroupName(reader.readNullTerminatedString());
                // 读取组代号
                group.setGroupCodeName(reader.readNullTerminatedString());
                // 读取资源名
                group.setGroupResourceName(reader.readNullTerminatedString());
                // 未知整型1
                group.setInt1(reader.readInt());

                int itemCount = readCount(reader, 4 * Integer.BYTES, "item");
                List<MapGroupGrp.Item> items = new ArrayList<>(itemCount);
                for (int ii = 0; ii < itemCount; ii++) {
                    MapGroupGrp.Item item = new MapGroupGrp.Item();
                    item.setInt1(reader.readInt());
                    item.setInt2(reader.readInt());
                    item.setInt3(reader.readInt());
                    item.setInt4(reader.readInt());
                    items.add(item);
                }
                group.setItems(items);

                // 读取三段
                group.setArray1(readIntArraySegment(reader));
                group.setArray2(readIntArraySegment(reader));
                group.setArray3(readIntArraySegment(reader));
            }

            // 加入结果
            result.getGroupList().add(group);
        }

        return result;
    }

    private List<MapGroupGrp.IntArray> readIntArraySegment(BinaryReader reader) {
        int segCount = readCount(reader, Integer.BYTES, "segment");
        List<MapGroupGrp.IntArray> list = new ArrayList<>(segCount);
        for (int i = 0; i < segCount; i++) {
            int len = readCount(reader, Integer.BYTES, "segment value");
            MapGroupGrp.IntArray arr = new MapGroupGrp.IntArray();
            List<Integer> values = arr.getValues();
            for (int k = 0; k < len; k++) {
                values.add(reader.readInt());
            }
            list.add(arr);
        }
        return list;
    }

    /** Check the serialized lower bound before reserving list capacity. Division avoids int overflow. */
    private static int readCount(BinaryReader reader, int minimumBytes, String field) {
        int count = reader.readInt();
        if (count < 0 || count > reader.remaining() / minimumBytes) {
            throw new OperationException(500, "Invalid MapGroup " + field + " count · " + count);
        }
        return count;
    }
}
