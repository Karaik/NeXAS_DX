package com.giga.nexas.controller.support;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/**
 * 在目标旁边暂存编辑结果。单文件原子替换，多文件提交失败时按相反顺序恢复。
 * 仅清理本次创建的目录。如果恢复也失败，留下备份供用户找回。
 */
final class HellOverlayWrite implements AutoCloseable {
    private final Path directory;
    private final Path staging;
    private boolean keepBackups;
    private String newScript;

    HellOverlayWrite(Path directory) throws IOException {
        this.directory = directory;
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) {
            throw new IOException("Expected an ordinary output directory: " + directory);
        }
        staging = Files.createTempDirectory(directory, ".hell-write-");
    }

    Path stageNew(String name) {
        newScript = name;
        return stage(name);
    }

    Path stage(String name) {
        Path path = staging.resolve(name);
        if (!staging.equals(path.getParent()) || !name.equals(path.getFileName().toString())
                || name.equals(".") || name.equals("..")) {
            throw new IllegalArgumentException("Expected a flat file name: " + name);
        }
        return path;
    }

    /** 仅复制内容。Windows 默认的路径复制会把只读属性带进工作目录，导致失败后无法清理。 */
    static Path copyContents(Path source, Path target) throws IOException {
        try (var input = Files.newInputStream(source)) {
            Files.copy(input, target);
        }
        return target;
    }

    void publish(String... names) throws IOException {
        List<Output> outputs = new ArrayList<>();
        Path backup = Files.createDirectory(staging.resolve("backup"));
        // 先验证全部目标并留存旧值。子目录和链接不能被当成普通文件替换。
        for (String name : names) {
            Path source = stage(name);
            Path target = directory.resolve(name);
            if (!Files.isRegularFile(source, NOFOLLOW_LINKS) || Files.size(source) == 0) {
                throw new IOException("Missing or empty output: " + name);
            }
            Path original = null;
            if (Files.exists(target, NOFOLLOW_LINKS)) {
                if (name.equals(newScript)) throw new FileAlreadyExistsException(target.toString());
                if (!Files.isRegularFile(target, NOFOLLOW_LINKS)) {
                    throw new IOException("Expected an ordinary output file: " + target);
                }
                // 单文件使用原子改名，无须再复制一份可能很大的 PAC。
                if (names.length > 1) original = copyContents(target, backup.resolve(name));
            }
            outputs.add(new Output(source, target, original));
        }
        int completed = 0;
        try {
            for (Output file : outputs) {
                // ATOMIC_MOVE may silently replace a concurrent creator. A new stage script is never an overwrite.
                if (file.source().getFileName().toString().equals(newScript)) {
                    Files.move(file.source(), file.target());
                } else {
                    Files.move(file.source(), file.target(), ATOMIC_MOVE, REPLACE_EXISTING);
                }
                completed++;
            }
        } catch (IOException | RuntimeException failure) {
            while (completed > 0) {
                Output file = outputs.get(--completed);
                try {
                    if (file.original() == null) Files.delete(file.target());
                    else Files.move(file.original(), file.target(), ATOMIC_MOVE, REPLACE_EXISTING);
                } catch (IOException | RuntimeException rollback) {
                    keepBackups = true;
                    failure.addSuppressed(rollback);
                }
            }
            if (keepBackups) {
                throw new IOException("Could not restore every output. Recovery files are in " + backup, failure);
            }
            throw failure;
        }
    }

    @Override
    public void close() throws IOException {
        if (keepBackups) return;
        List<Path> owned;
        try (var files = Files.walk(staging)) {
            owned = files.sorted(Comparator.reverseOrder()).toList();
        }
        for (Path path : owned) Files.deleteIfExists(path);
    }

    private record Output(Path source, Path target, Path original) {}
}
