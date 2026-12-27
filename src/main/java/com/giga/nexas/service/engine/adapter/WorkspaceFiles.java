package com.giga.nexas.service.engine.adapter;

import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/** One output policy shared by all Workspace entry points, including Run all. */
final class WorkspaceFiles {
    private WorkspaceFiles() {}

    // Reuse the codec for the whole process. Bind the real DTO once, without
    // building a throwaway second copy of a multi-megabyte JSON document.
    private static final ObjectMapper JSON = new ObjectMapper()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    @FunctionalInterface
    interface Writer {
        void write(Path path) throws IOException;
    }

    static String binaryName(Path json) throws IOException {
        String name = json.getFileName().toString();
        int end = name.length() - 5;
        int dot = name.lastIndexOf('.', end - 1);
        if (dot <= 0 || dot + 1 >= end || !name.regionMatches(true, end, ".json", 0, 5)) {
            throw new IOException("Keep the full binary name before .json · " + name);
        }
        return name.substring(0, end);
    }

    static <T> T read(Path file, String name, Map<String, Class<? extends T>> types,
                      Function<T, String> extension) throws IOException {
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        var type = types.get(ext);
        if (type == null) throw new IOException("Generation is unavailable for " + name);
        var payload = JSON.readValue(file.toFile(), type);
        if (payload == null || !ext.equalsIgnoreCase(extension.apply(payload))) {
            throw new IOException("The JSON extensionName must match " + name);
        }
        return payload;
    }

    static Path json(Path file, Path output, Object data) throws IOException {
        return publish(file, output, file.getFileName() + ".json", true,
                path -> {
                    try (var writer = Files.newBufferedWriter(path)) {
                        JSONUtil.toJsonStr(data, writer);
                    }
                });
    }

    static Path publish(Path input, Path output, String name, boolean parse, Writer writer) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new IOException("Conversion cancelled");
        if (!Files.isDirectory(output)) Files.createDirectories(output);
        Path parent = input.toAbsolutePath().normalize().getParent();
        Path target = output.resolve(name);
        boolean local = Files.isSameFile(output, parent);
        if (local && Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            // A paired file may contain edits. The other half of Run all still
            // needs to read it, regardless of which conversion runs first.
            var dedicated = output.resolve(parse ? "parsed" : "generated");
            if (!Files.isDirectory(dedicated)) Files.createDirectories(dedicated);
            if (Files.isSymbolicLink(dedicated) || !output.toRealPath().equals(dedicated.toRealPath().getParent())) {
                throw new IOException("The output subdirectory must stay inside " + output);
            }
            target = dedicated.resolve(name);
            local = false;
        }
        if (Files.isSymbolicLink(target) || Files.exists(target) && Files.isSameFile(input, target)) {
            throw new IOException("Refusing to overwrite an input or linked file · " + target);
        }

        // Some generators choose a format from the exact base name. A sibling
        // staging folder keeps the name intact and failed writes out of view.
        Path staging = Files.createTempDirectory(target.getParent(), ".nexas-");
        Path staged = staging.resolve(name);
        try {
            writer.write(staged);
            if (Thread.currentThread().isInterrupted()) throw new IOException("Conversion cancelled");
            if (local) return Files.move(staged, target);
            try {
                return Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                return Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(staged);
            Files.deleteIfExists(staging);
        }
    }
}
