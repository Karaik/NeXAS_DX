package com.giga.nexas.transfer.jinki2bsdx.v2;

import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.generator.WazGenerator;
import com.giga.nexas.dto.bsdx.waz.parser.WazParser;
import com.giga.nexas.transfer.jinki2bsdx.model.AkaoGraftRequest;
import com.giga.nexas.transfer.jinki2bsdx.model.GrpAppendPlan;
import com.giga.nexas.transfer.jinki2bsdx.model.JinkiImportPlan;
import com.giga.nexas.transfer.jinki2bsdx.model.JinkiPackageBundle;
import com.giga.nexas.transfer.jinki2bsdx.v2.graft.RebindWazStepV2;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AkaoEnhancementTest {
    private static final Path SOURCE = Path.of("src/main/resources/game/jinki/waz/Akao.waz");
    private static final List<String> NAMES = List.of("Akao.waz", "赤緒.waz");
    private static final String CHARSET = "windows-31j";

    @TempDir
    Path temp;

    @Test
    void v2RebindChangesOnlyTheSixReferenceBytesAndKeepsSourceAndOtherActorsIntact() throws IOException {
        byte[] source = Files.readAllBytes(SOURCE);
        Waz original = new WazParser().parse(source, "akao", CHARSET);
        Waz first = rebind(original, "AKAO");
        assertArrayEquals(expected(source), encode(first, "first"));
        assertArrayEquals(source, encode(original, "source"));
        assertArrayEquals(expected(source), encode(rebind(first, "AKAO"), "second"));
        assertArrayEquals(source, encode(rebind(original, "OTHER"), "other"));
    }

    @Test
    void overlayPreservesBothInputsAndIsIdempotentInANewDirectory() throws IOException {
        byte[] source = Files.readAllBytes(SOURCE);
        Path base = baseline(source);
        Files.writeString(base.resolve("Other.waz"), "unrelated");
        Path once = temp.resolve("once");
        Path twice = temp.resolve("twice");
        AkaoEnhancement.install(base, once);
        AkaoEnhancement.install(once, twice);
        for (String name : NAMES) {
            assertArrayEquals(source, Files.readAllBytes(base.resolve(name)));
            assertArrayEquals(expected(source), Files.readAllBytes(once.resolve(name)));
            assertArrayEquals(expected(source), Files.readAllBytes(twice.resolve(name)));
        }
        try (var files = Files.list(once)) {
            assertEquals(NAMES, files.map(file -> file.getFileName().toString()).sorted().toList());
        }
        assertEquals("unrelated", Files.readString(base.resolve("Other.waz")));
    }

    @Test
    void overlayFollowsParsedOffsetsAndPreservesUnrelatedChanges() throws IOException {
        byte[] source = Files.readAllBytes(SOURCE);
        Waz shifted = new WazParser().parse(source, "akao", CHARSET);
        Waz expected = new WazParser().parse(expected(source), "akao", CHARSET);
        // 延长前一个动作的名称，使全部六个目标离开样本中的绝对位置。
        shifted.getSkillList().get(0).setSkillNameEnglish("STAND_EXTENDED");
        expected.getSkillList().get(0).setSkillNameEnglish("STAND_EXTENDED");
        Path base = baseline(encode(shifted, "shifted"));
        Path output = temp.resolve("overlay");
        AkaoEnhancement.install(base, output);
        assertArrayEquals(encode(expected, "expected"), Files.readAllBytes(output.resolve("Akao.waz")));
    }

    @Test
    void rejectsDivergingAliasesAndUnexpectedValuesBeforeWriting() throws IOException {
        byte[] source = Files.readAllBytes(SOURCE);
        Path base = baseline(source);
        Path output = temp.resolve("rejected");
        source[103726] = 90; // 幻刃閃 P2 的 PLUS 数值
        Files.write(base.resolve("赤緒.waz"), source);
        assertThrows(IOException.class, () -> AkaoEnhancement.install(base, output));
        Files.write(base.resolve("Akao.waz"), source);
        assertThrows(IllegalStateException.class, () -> AkaoEnhancement.install(base, output));
        assertFalse(Files.exists(output));
    }

    @Test
    void refusesToPatchTheSameSlotOnAnUnrecognisedAction() throws IOException {
        Waz source = new WazParser().parse(Files.readAllBytes(SOURCE), "akao", CHARSET);
        source.getSkillList().get(21).setSkillNameEnglish("OTHER");
        Path base = baseline(encode(source, "renamed"));
        Path output = temp.resolve("rejected");
        assertThrows(IllegalStateException.class, () -> AkaoEnhancement.install(base, output));
        assertFalse(Files.exists(output));
    }

    @Test
    void existingSecondAliasBlocksBothWrites() throws IOException {
        Path base = baseline(Files.readAllBytes(SOURCE));
        Path output = Files.createDirectory(temp.resolve("existing"));
        Files.writeString(output.resolve("赤緒.waz"), "existing");
        assertThrows(FileAlreadyExistsException.class, () -> AkaoEnhancement.install(base, output));
        assertFalse(Files.exists(output.resolve("Akao.waz")));
        assertEquals("existing", Files.readString(output.resolve("赤緒.waz")));
    }

    // 独立于生产代码，按参考包与仓库样本核实过的偏移构造完整二进制期望值。
    private static byte[] expected(byte[] source) {
        ByteBuffer copy = ByteBuffer.wrap(source.clone()).order(ByteOrder.LITTLE_ENDIAN);
        int[][] edits = {
                {33135, 20, 150}, {39023, 20, 150}, // ハンマーブロウ P2/P5
                {57746, 0, 1},                      // ファントム P3 selfStunFrame
                {74401, 30, 75},                    // 空中ファントム P1
                {88499, 20, 60},                    // ファントムエッジ P2
                {103726, 20, 125}                   // 幻刃閃 P2
        };
        for (int[] edit : edits) {
            assertEquals(edit[1], copy.getInt(edit[0]));
            copy.putInt(edit[0], edit[2]);
        }
        return copy.array();
    }

    /** 给原始 JINKI WAZ 的外部引用提供恒等映射，完整隔离本次动作差异。 */
    private static Waz rebind(Waz source, String actor) {
        AkaoGraftRequest request = new AkaoGraftRequest();
        request.setMekaCodeName(actor);
        JinkiPackageBundle bundle = new JinkiPackageBundle();
        bundle.getWazByFileName().put(request.getWazFileName(), source);
        JinkiImportPlan plan = new JinkiImportPlan();
        GrpAppendPlan groups = new GrpAppendPlan();
        for (int i = 0; i <= 6; i++) {
            plan.getSourceWazIndexByFileName().put("aux" + i + ".waz", i);
        }
        plan.getTargetWazIndexByFileName().putAll(plan.getSourceWazIndexByFileName());
        plan.getSourceSpriteIndexByFileName().put(request.getSpriteFileName(), 33);
        groups.setSpriteGroupIndex(33);
        groups.getSourceBatVoiceGroupIndexToTargetIndex().put(20, 20);
        Map<Integer, Integer> items = new HashMap<>();
        for (int i = 0; i <= 381; i++) {
            items.put(i, i);
        }
        for (int i = 0; i <= 37; i++) {
            groups.getSourceSeGroupIndexToTargetIndex().put(i, i);
            groups.getSourceSeItemIndexToTargetIndexByGroup().put(i, items);
        }
        return new RebindWazStepV2().rebindAkaoWaz(request, bundle, plan, groups);
    }

    private byte[] encode(Waz waz, String name) throws IOException {
        Path file = temp.resolve(name + ".waz");
        new WazGenerator().generate(file.toString(), waz, CHARSET);
        return Files.readAllBytes(file);
    }

    private Path baseline(byte[] source) throws IOException {
        Path base = Files.createDirectory(temp.resolve("baseline"));
        for (String name : NAMES) {
            Files.write(base.resolve(name), source);
        }
        return base;
    }
}
