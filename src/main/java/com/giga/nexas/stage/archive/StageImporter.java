package com.giga.nexas.stage.archive;

import com.giga.nexas.stage.compiler.HellStageCompiler;
import com.giga.nexas.stage.game.GameLibrary;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.PacIndex;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** 从本编辑器的 05 恢复可编辑阵容。只读关卡表、分派脚本和 HellEX，不提取整个 PAC。 */
public final class StageImporter {
    private static final Pattern NAME = Pattern.compile("HellEX([0-9]{3})\\.bin", Pattern.CASE_INSENSITIVE);

    public record Result(StageProject project, boolean append) {}
    private StageImporter() {}

    public static Result read(GameLibrary game, Path pac, Path scratch) throws IOException {
        var index = PacIndex.open(pac);
        List<Integer> slots = new ArrayList<>();
        for (String filename : index.names()) {
            var match = NAME.matcher(filename);
            if (match.matches()) slots.add(Integer.valueOf(match.group(1)));
        }
        if (slots.isEmpty() || !index.contains("Hell.bin") || !index.contains("HellConfig.dat")) {
            throw new IOException("No HellEX stages found. Choose a 05ModBfe.pac exported by Stage Studio.");
        }
        slots.sort(Integer::compare);
        Path work = Files.createTempDirectory(scratch, ".stage-import-");
        try {
            var base = StageExporter.original(game, work);
            var loose = Files.createDirectory(work.resolve("stages"));
            for (String name : List.of("Hell.bin", "HellConfig.dat")) {
                Files.write(loose.resolve(name), index.read(name));
            }
            for (int id : slots) {
                String filename = String.format(Locale.ROOT, "HellEX%03d.bin", id);
                Files.write(loose.resolve(filename), index.read(filename));
            }
            var compiler = new HellStageCompiler();
            boolean append = compiler.isAppended(loose);
            var rows = append ? compiler.readBackAppended(base, loose, slots) : compiler.readBack(base, loose, slots);
            if (append && !compiler.validateAppended(rows).isEmpty()) throw new IOException("Appended stage slots must be consecutive.");
            return new Result(new StageProject("Imported Stages", rows, append).checked(), append);
        } finally {
            StageExporter.release(work);
        }
    }
}
