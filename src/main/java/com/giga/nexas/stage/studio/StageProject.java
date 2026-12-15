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
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Enter a project name.");
        stages = List.copyOf(stages);
    }

    public static StageProject example() throws IOException {
        try (var in = StageProject.class.getResourceAsStream("/stage/overdrive.json")) {
            if (in == null) throw new IOException("Cannot find the OVERDRIVE sample project.");
            return JSON.readValue(in, StageProject.class).checked();
        }
    }

    public static StageProject read(Path path) throws IOException {
        if (Files.size(path) > 4 * 1024 * 1024) throw new IOException("This file is too large. Choose a JSON stage project.");
        var root = JSON.readTree(path.toFile());
        // Before enemy attack was editable the game used the unmodified base value.
        for (var stage : root.path("stages")) {
            if (stage instanceof com.fasterxml.jackson.databind.node.ObjectNode row && !row.has("enemyAttackPercent")) {
                row.put("enemyAttackPercent", 100);
            }
        }
        return JSON.treeToValue(root, StageProject.class).checked();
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
            if (!equals(read(temp))) throw new IOException("The saved project did not match the original.");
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
