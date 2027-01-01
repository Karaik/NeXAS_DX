package com.giga.nexas.transfer.bfe2bsdx.mechmods;

import com.giga.nexas.dto.bsdx.Bsdx;
import com.giga.nexas.service.BsdxBinService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** 只从已校验的本地转换结果读取。写入位置限于流水线本次新建的 assets。 */
record V3Files(Path input, Path output, Path tooru, BsdxBinService codec) {
    private static final String ENCODING = "windows-31j";

    V3Files(Path input, Path output, Path tooru) throws IOException {
        this(input.toRealPath(), output.toRealPath(), tooru.toRealPath(), new BsdxBinService());
        check(this.output.startsWith(Path.of("target").toRealPath()) && !this.output.startsWith(this.input)
                && !this.input.startsWith(this.output) && !this.output.startsWith(this.tooru), "overlapping directories");
    }

    <T> T read(String file, Class<T> type) throws IOException {
        return parse(input.resolve(file), type);
    }

    <T> T inherited(String file, Class<T> type) throws IOException {
        Path current = output.resolve(file);
        return parse(Files.exists(current) ? current : tooru.resolve(file), type);
    }

    private <T> T parse(Path path, Class<T> type) throws IOException {
        check(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS), "missing " + path.getFileName());
        return type.cast(codec.parse(path.toString(), ENCODING).getData());
    }

    void write(String file, Bsdx model) throws IOException {
        codec.generate(output.resolve(file).toString(), model, ENCODING);
    }

    void media(String from, String to) throws IOException {
        check(simple(from) && simple(to) && Files.isRegularFile(input.resolve(from), LinkOption.NOFOLLOW_LINKS),
                "bad media reference " + from);
        Files.copy(input.resolve(from), output.resolve(to));
    }

    private static boolean simple(String name) {
        return name.matches("[a-zA-Z0-9_]+\\.(png|ogg)");
    }

    static void check(boolean valid, String reason) throws IOException {
        if (!valid) throw new IOException("BsdxMechMods v3 · " + reason);
    }
}
