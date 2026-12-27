package com.giga.nexas.service.engine.adapter;

import com.giga.nexas.dto.bsdx.Bsdx;
import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.Grp;
import com.giga.nexas.dto.bsdx.map.MapData;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.spm.parser.SpmParser;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.service.engine.BinaryEngineAdapter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

public class BsdxBinaryEngineAdapter implements BinaryEngineAdapter {
    private static final Map<String, Class<? extends Bsdx>> TYPES = Map.of(
            "bin", Bin.class,
            "dat", Dat.class,
            "grp", Grp.class,
            "map", MapData.class,
            "mek", Mek.class,
            "spm", Spm.class,
            "waz", Waz.class);
    private final BsdxBinService service = new BsdxBinService();

    @Override public Set<String> supportedParseExtensions() {
        return service.getParserMap().keySet();
    }

    @Override public Set<String> supportedGenerateExtensions() {
        return TYPES.keySet();
    }

    @Override public Path parse(Path input, Path output, String charset) throws IOException {
        // Only round-tripping native sprites should preserve their original page-linked trailer.
        if (input.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".spm")) {
            return WorkspaceFiles.json(input, output, new SpmParser().parseForWorkspace(input, charset));
        }
        return WorkspaceFiles.json(input, output, service.parse(input.toString(), charset).getData());
    }

    @Override public Path generate(Path json, Path output, String charset) throws IOException {
        String name = WorkspaceFiles.binaryName(json);
        if ("__GLOBAL.bin".equalsIgnoreCase(name)) {
            throw new IOException("__GLOBAL.bin is a read-only symbol table.");
        }
        var data = WorkspaceFiles.read(json, name, TYPES, Bsdx::getExtensionName);
        return WorkspaceFiles.publish(json, output, name, false, path -> service.generate(path.toString(), data, charset));
    }
}
