package com.giga.nexas.stage.project;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.giga.nexas.stage.compiler.HellStageCompiler;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/** 关卡的可读工程文件。游戏脚本、PAC 和图片不进 JSON。 */
public record StageProject(String name, List<HellStage> stages, boolean append) {
    public StageProject(String name, List<HellStage> stages) {
        this(name, stages, true);
    }

    public StageProject withStages(List<HellStage> rows) {
        return new StageProject(name, rows, append);
    }

    private static final int APPENDED_ROSTER = 2;
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public StageProject {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Enter a project name.");
        stages = List.copyOf(stages);
    }

    private static StageProject sample;

    public static synchronized StageProject example() throws IOException {
        if (sample != null) return sample;
        try (var in = StageProject.class.getResourceAsStream("/stage/overdrive.json")) {
            if (in == null) throw new IOException("Cannot find the OVERDRIVE sample project.");
            // Jackson hands us mutable nested lists. Freeze them before sharing the bundled example.
            var project = decode(JSON.readTree(in));
            sample = project;
            return sample;
        }
    }

    public static StageProject nightmare() throws IOException {
        try (var in = StageProject.class.getResourceAsStream("/stage/nightmare.json")) {
            if (in == null) throw new IOException("Cannot find the NIGHTMARE campaign.");
            return decode(JSON.readTree(in));
        }
    }

    public static StageProject read(Path path) throws IOException {
        if (Files.size(path) > 4 * 1024 * 1024) throw new IOException("This file is too large. Choose a JSON stage project.");
        return decode(JSON.readTree(path.toFile()));
    }

    private static StageProject decode(JsonNode tree) throws IOException {
        if (!(tree instanceof ObjectNode root)) throw new IOException("Expected a stage project object.");
        // Stage Studio 1.4 保存的无版本工程使用九个替换 ID。新版原机体也能直接参战，不能二次升级。
        var format = root.remove("rosterVersion");
        if (format != null && (!format.isInt() || format.intValue() != APPENDED_ROSTER)) {
            throw new IOException("Unsupported project roster version.");
        }
        // Old JSON has no export mode. Opening it must never inherit "replace"
        // from the previous window. PAC import has an unambiguous dispatch table.
        if (!root.has("append")) root.put("append", true);
        else if (!root.get("append").isBoolean()) throw new IOException("Expected a boolean append mode.");
        // Before enemy attack was editable the game used the unmodified base value.
        for (var stage : root.path("stages")) {
            if (format == null) {
                upgradeEnemies(stage.path("opening"));
                for (var wave : stage.path("waves")) upgradeEnemies(wave.path("enemies"));
            }
            if (stage instanceof ObjectNode row && !row.has("enemyAttackPercent")) {
                row.put("enemyAttackPercent", 100);
            }
        }
        var project = JSON.treeToValue(root, StageProject.class).checked();
        return project.withStages(project.stages().stream().map(HellStage::snapshot).toList());
    }

    private static void upgradeEnemies(JsonNode enemies) {
        for (var node : enemies) {
            if (node instanceof ObjectNode enemy && enemy.path("mekaId").isInt()) {
                enemy.put("mekaId", BfeRoster.fromReplacementRoster(enemy.get("mekaId").intValue()));
            }
        }
    }

    public StageProject checked() {
        var issues = new HellStageCompiler().validateProject(stages);
        if (!issues.isEmpty()) throw new IllegalArgumentException(String.join("\n", issues));
        return this;
    }

    public void save(Path path) throws IOException {
        ObjectNode project = JSON.valueToTree(checked());
        project.put("rosterVersion", APPENDED_ROSTER);
        String text = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(project);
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
