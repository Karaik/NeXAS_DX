package com.giga.nexas.stage.studio;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.compiler.HellStageCompiler;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/** 关卡的可读工程文件。游戏脚本、PAC 和图片不进 JSON。 */
public record StageProject(String name, List<HellStage> stages) {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public StageProject {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("请输入工程名称");
        stages = List.copyOf(stages);
    }

    public static StageProject example() throws IOException {
        try (var in = StageProject.class.getResourceAsStream("/stage/overdrive.json")) {
            if (in == null) throw new IOException("找不到示例工程 overdrive.json");
            return JSON.readValue(in, StageProject.class).checked();
        }
    }

    public static StageProject read(Path path) throws IOException {
        if (Files.size(path) > 4 * 1024 * 1024) throw new IOException("关卡工程过大，请选择 JSON 工程");
        return JSON.readValue(path.toFile(), StageProject.class).checked();
    }

    public StageProject checked() {
        var issues = new HellStageCompiler().validate(stages);
        if (!issues.isEmpty()) throw new IllegalArgumentException(String.join("\n", issues));
        return this;
    }

    public void save(Path path) throws IOException {
        String text = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(checked());
        Path target = path.toAbsolutePath().normalize();
        Path temp = Files.createTempFile(target.getParent(), ".stage-", ".json");
        try {
            Files.writeString(temp, text.replace("\r\n", "\n").replace("\n", "\r\n") + "\r\n");
            if (!equals(read(temp))) throw new IOException("工程写回核对失败");
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
