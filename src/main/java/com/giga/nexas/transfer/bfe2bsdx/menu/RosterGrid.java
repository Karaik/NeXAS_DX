package com.giga.nexas.transfer.bfe2bsdx.menu;

import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** 组合版单屏选人。命令号 767 之后由多个界面分时复用，不改全局 Button.dat 和原分派表。 */
public final class RosterGrid {
    private static final int FIRST = 697;
    private static final int STRIDE = 12;
    private static final int ROUTE_BASE = 657;
    private static final int FIRST_EXTRA = FIRST + BfeRoster.VANILLA_PLAYERS;
    private static final int EXTRA_INDEX = FIRST_EXTRA - ROUTE_BASE;
    private static final int GRID = 0x1521ca;
    private static final int LOOKUP = 0x3a811d;
    private static final int ACTIVE = 0x3d9352; // 原版 .text 对齐区，止于 Cool Gain 的 0x3d9360 之前
    private static final int HELPER = GRID + 41;
    private static final HexFormat HEX = HexFormat.of();
    private static final byte[] STOCK_GRID = HEX.parseHex(
            "8b156c6dcb008d0cff8b44ca148986a00000008d8f47fdffffb867666666f7e9c1fa028bcac1e91f03ca6bc9358bbe9c00000083c141898ea4000000");
    // movzx eax, byte ptr [eax + commandTable]。EAX 由原版检查为 0..216。
    private static final byte[] DISPATCH = HEX.parseHex("0fb680f4a97a00");

    private RosterGrid() {}

    public static void expand(byte[] exe, int oldCount, int count) {
        if (oldCount < BfeRoster.VANILLA_PLAYERS || count <= oldCount || count > 90) {
            throw new IllegalArgumentException("Expected 71 to 90 player choices");
        }
        // 构造器按 DAT 行计数，激活/刷新两次遍历使用全局按钮表的字节位移。
        limit(exe, 0x14f21f, 0, oldCount, count);
        limit(exe, 0x14e35c, FIRST, oldCount, count);
        limit(exe, 0x14e5ad, FIRST, oldCount, count);

        boolean stock = oldCount == BfeRoster.VANILLA_PLAYERS;
        replace(exe, GRID, stock ? STOCK_GRID : geometry(oldCount), geometry(count));
        // 所有偏移均在同一 .text 节内。实参和返回表下标由 EAX 传递，ESI 中的真实命令号保持不变。
        var dispatch = buffer(7).put((byte) 0x2c).put((byte) EXTRA_INDEX) // sub al, EXTRA_INDEX
                .put((byte) 0xe8).putInt(HELPER - (LOOKUP + 7)).array();
        replace(exe, LOOKUP, stock ? DISPATCH : dispatch, dispatch);
        // cmp [当前选机菜单],0 / je return / mov al,697-767 / ret
        // 仅在选机对象存活时借用 697 的处理分支；否则保留原本的命令类别。
        var active = buffer(12).put(HEX.parseHex("833d3486be00007402b0"))
                .put((byte) (FIRST - FIRST_EXTRA)).put((byte) 0xc3).array();
        replace(exe, ACTIVE, stock ? new byte[active.length] : active, active);
    }

    private static byte[] geometry(int count) {
        var b = buffer(STOCK_GRID.length);
        // 原来 X 取自 Button.dat，后续 20 个按钮在其他菜单使用不同坐标。
        // 此处仅重排选机实例。i = command - 697，横向 310+50*(i%10)，纵向 60+41*(i/10)。
        b.put(HEX.parseHex("8d87")).putInt(-FIRST)                 // lea eax,[edi-FIRST]
                .put(HEX.parseHex("996a0a59f7f1"))                 // cdq / push 10 / pop ecx / div ecx
                .put(HEX.parseHex("6bd23281c2")).putInt(310)       // imul edx,50 / add edx,310
                .put(HEX.parseHex("8996a0000000"))                  // button.x
                .put(HEX.parseHex("6bc02983c03c8986a4000000"))      // imul eax,41 / add eax,60 / button.y
                .put(HEX.parseHex("eb13"));                         // 跳过 19 字节的命令分类函数
        if (GRID + b.position() != HELPER) throw new IllegalStateException("Roster command layout");
        // AL 已减去第 71 格的偏移。无符号比较同时排除它之前和末格之后的命令。
        b.put((byte) 0x3c).put((byte) (count - BfeRoster.VANILLA_PLAYERS - 1))
                .put(HEX.parseHex("7705e8")).putInt(ACTIVE - (HELPER + 9))
                .put((byte) 0x04).put((byte) EXTRA_INDEX).put(DISPATCH).put((byte) 0xc3);
        return b.array();
    }

    private static ByteBuffer buffer(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static void limit(byte[] exe, int offset, int first, int oldCount, int count) {
        replace(exe, offset, buffer(4).putInt((first + oldCount - 1) * STRIDE).array(),
                buffer(4).putInt((first + count - 1) * STRIDE).array());
    }

    private static void replace(byte[] exe, int offset, byte[] before, byte[] after) {
        if (before.length != after.length || offset + before.length > exe.length ||
                !Arrays.equals(exe, offset, offset + before.length, before, 0, before.length)) {
            throw new IllegalStateException("Unexpected selector instructions at " + Integer.toHexString(offset));
        }
        System.arraycopy(after, 0, exe, offset, after.length);
    }

    /** 9 行共用原 530×382 底板。只改变格底和选中标记，不动贴图采样范围和详情区。 */
    public static void writePanel(BsdxBinService io, Path output) throws IOException {
        String name = "SelectMekaMenu.spm";
        var src = Path.of("src/main/resources/game/bsdx/spm").resolve(name);
        var panel = (Spm) io.parse(src.toString(), "windows-31j").getData();
        for (int animation : List.of(6, 10)) {
            int index = panel.getAnimData().get(animation).getPatData().get(0).getPageNo().get(0);
            var page = panel.getPageData().get(index);
            if (page.getPageWidth() != 48 || page.getPageHeight() != 48 || page.getChipData().size() != 1) {
                throw new IOException("Unexpected selection panel artwork");
            }
            var box = new Spm.SPMRect();
            box.setLeft(-19);
            box.setRight(19);
            box.setTop(-19);
            box.setBottom(19);
            page.setPageWidth(38);
            page.setPageHeight(38);
            page.setPageRect(box);
            page.getChipData().get(0).setDstRect(box);
        }
        io.generate(output.resolve(name).toString(), panel, "windows-31j");
    }
}
