package com.giga.nexas.stage.compiler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.stage.model.HellStage.Enemy;
import com.giga.nexas.stage.model.HellStage.Wave;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageMaps;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static com.giga.nexas.stage.compiler.NativeStageScript.format;
import static com.giga.nexas.stage.compiler.NativeStageScript.parse;
import static org.junit.jupiter.api.Assertions.*;

class NativeStageScriptTest {
    private static final HellStage ORIGINAL = new HellStage(3, "反撃", "援軍を警戒せよ。@n全機撃破で勝利。", 101,
            4, 1744, 1900, 48, 60, List.of(new Enemy(103, -120, 10, 630, 150)),
            List.of(new Wave(1, 180, List.of(new Enemy(105, 0, 0, 350, 60), new Enemy(108, 0, 0, 430, 80)))));

    @Test
    void allSampleStagesRoundTripIncludingWhitespaceAndComments() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        var rows = mapper.readTree(Path.of("src/main/resources/stage/overdrive.json").toFile()).required("stages");
        assertFalse(rows.isEmpty());
        for (var row : rows) {
            HellStage original = mapper.treeToValue(row, HellStage.class);
            String text = format(original);
            String pasted = text.replace("syscall ", "\t").replace(")\n", "); // note\n").replace("\n", "\r\n");
            assertEquals(original, parse(original, pasted));
            assertEquals(text, format(parse(original, text)));
        }
    }

    @Test
    void nativeMapArgumentAcceptsMappedArenasAndRejectsUnboundGroups() throws IOException {
        String source = format(ORIGINAL);
        for (var map : StageMaps.all()) {
            int id = map.id();
            HellStage result = parse(ORIGINAL, source.replace("LoadMap(4,", "LoadMap(" + id + ","));
            assertEquals(id, result.mapId());
            assertEquals(result, parse(result, format(result)));
        }
        for (int id : List.of(71, 371, 372, 444, 482, 508)) {
            String invalid = source.replace("LoadMap(4,", "LoadMap(" + id + ",");
            assertThrows(IOException.class, () -> parse(ORIGINAL, invalid));
        }
    }

    @Test
    void changedNativeArgumentsReachTheExportedBin(@TempDir Path temp) throws Exception {
        String text = format(ORIGINAL)
                .replace("LoadMap(4,", "LoadMap(53,")
                .replace("1744, 2300", "2112, 2400")
                .replace("103, 10, 1624, 1910", "106, 10, 2223, 1952")
                .replace("SetMekEnergy(0, 60)", "SetMekEnergy(0, 80)")
                .replace("SetMekEnergy(1, 150)", "SetMekEnergy(1, 160)")
                .replace("SetMekHealthHellDefault(1, 630)", "SetMekHealthHellDefault(1, 700)")
                .replace("100, 2, 105, 10", "100, 2, 110, 10")
                .replace("SetMekHealthByLevelATimes10(100, 350)", "SetMekHealthByLevelATimes10(100, 380)")
                .replace("SetMekEnergy(100, 60)", "SetMekEnergy(100, 100)")
                .replace("1, 180, 100", "0, 120, 100")
                .replace("99, 0, 101", "99, 300, 101")
                .replace("BGMPlay(48,", "BGMPlay(66,");
        HellStage result = parse(ORIGINAL, text);
        HellStage expected = new HellStage(ORIGINAL.slot(), ORIGINAL.title(), ORIGINAL.description(), ORIGINAL.level(),
                53, 2112, 2000, 66, 80, List.of(new Enemy(106, 111, -48, 700, 160)),
                List.of(new Wave(0, 120, List.of(new Enemy(110, 0, 0, 380, 100))),
                        new Wave(99, 300, List.of(new Enemy(108, 0, 0, 430, 80)))));
        assertEquals(expected, result);
        var compiler = new HellStageCompiler();
        Path stock = Path.of("src/main/resources/game/bsdx");
        compiler.compile(stock, temp, List.of(result));
        assertEquals(List.of(expected), compiler.readBack(stock, temp, List.of(ORIGINAL.slot())));
    }

    @Test
    void allowsAChangedUnitCountAndNoReserves() throws IOException {
        var result = parse(ORIGINAL, """
                entry 1002
                LoadMap(4, 0, 1)
                InitDeployMek(0, 1, -1, 16, 1744, 2300, 1000, 180)
                InitDeployMek(1, 2, 103, 10, 1624, 1910, 3000, 0)
                InitDeployMek(2, 2, 104, 10, 1864, 1890, 3000, 0)
                SetMekEnergy(0, 60)
                SetMekHealthHellDefault(1, 630)
                SetMekEnergy(1, 150)
                SetMekHealthHellDefault(2, 620)
                SetMekEnergy(2, 120)
                BGMPlay(48, 100, 0, 100, 0)
                """);
        assertEquals(List.of(ORIGINAL.opening().get(0), new Enemy(104, 120, -10, 620, 120)), result.opening());
        assertTrue(result.waves().isEmpty());
        assertEquals(result, parse(result, format(result)));
    }

    @Test
    void rejectsAnyEditThatWouldBeLostOnVisualRecompile() {
        String source = format(ORIGINAL);
        for (String invalid : List.of(
                source.replace("entry 1002", "entry 1003"),
                source.replace("LoadMap(4, 0, 1)", "LoadMap(4, 1, 1)"),
                source.replace("103, 10,", "103, 9,"),
                source.replace("3000, 0)", "3000, 90)"),
                source.replace("99, 0, 101", "99, 0, 100"),
                source.replace("1, 180, 100", "99, 0, 100"),
                source.replace("SetMekEnergy(100,", "SetMekEnergy(101,"),
                source.replace("BGMPlay(48, 100,", "BGMPlay(48, 50,"),
                source.replace("BGMPlay(48,", "BGMPlay(no,"),
                source.replace("SetMekEnergy(1, 150)", "SetMekEnergy(1)"),
                source.replace("2300,", "-2147483648,"),
                source + "syscall SetMekBuff(1, 3, 25)\n",
                source + "syscall Unknown(1)\n")) {
            IOException problem = assertThrows(IOException.class, () -> parse(ORIGINAL, invalid), invalid);
            assertTrue(problem.getMessage().startsWith("Line "), problem.getMessage());
        }
        assertThrows(IOException.class, () -> parse(ORIGINAL, source.replace("SetMekEnergy(0, 60)", "SetMekEnergy(0, 210)")));
        assertThrows(IOException.class, () -> parse(ORIGINAL, source.substring(0, source.lastIndexOf("syscall"))));
        assertEquals(source, format(ORIGINAL));
    }
}
