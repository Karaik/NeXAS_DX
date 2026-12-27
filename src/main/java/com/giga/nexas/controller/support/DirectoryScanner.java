package com.giga.nexas.controller.support;

import com.giga.nexas.controller.model.EngineType;
import com.giga.nexas.controller.model.WorkspaceCategory;
import com.giga.nexas.service.BfeBinService;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;

/** One level only. Reuse the directory walk's attributes and classify each file once. */
public class DirectoryScanner {
    private static final class Group {
        private final List<Path> binary = new ArrayList<>();
        private final List<Path> json = new ArrayList<>();
    }

    public List<WorkspaceCategory> scan(Path root, EngineType engine) throws IOException {
        if (!Files.isDirectory(root)) throw new NotDirectoryException(root.toString());
        var groups = new TreeMap<String, Group>();
        Files.walkFileTree(root, Set.of(), 1, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Scan cancelled");
                if (!attrs.isRegularFile()) return FileVisitResult.CONTINUE;
                String name = file.getFileName().toString();
                boolean json = name.regionMatches(true, name.length() - 5, ".json", 0, 5);
                int end = json ? name.length() - 5 : name.length();
                int dot = name.lastIndexOf('.', end - 1);
                if (dot <= 0 || dot + 1 == end) return FileVisitResult.CONTINUE;
                String ext = name.substring(dot + 1, end).toLowerCase(Locale.ROOT);
                if (!engine.getParseExtensions().contains(ext)) return FileVisitResult.CONTINUE;
                if (engine == EngineType.BFE && !BfeBinService.supportsName(name)) return FileVisitResult.CONTINUE;
                var group = groups.computeIfAbsent(ext, ignored -> new Group());
                (json ? group.json : group.binary).add(file);
                return FileVisitResult.CONTINUE;
            }
        });
        var result = new ArrayList<WorkspaceCategory>(groups.size());
        groups.forEach((ext, group) -> {
            group.binary.sort(Comparator.naturalOrder());
            group.json.sort(Comparator.naturalOrder());
            result.add(WorkspaceCategory.builder().id(ext).title(ext.toUpperCase(Locale.ROOT) + " files")
                    .extension(ext).binaryFiles(List.copyOf(group.binary)).jsonFiles(List.copyOf(group.json))
                    .canParse(engine.getParseExtensions().contains(ext))
                    .canGenerate(engine.getGenerateExtensions().contains(ext)).build());
        });
        return List.copyOf(result);
    }
}
