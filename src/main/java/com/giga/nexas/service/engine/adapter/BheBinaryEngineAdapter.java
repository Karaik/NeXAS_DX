package com.giga.nexas.service.engine.adapter;

import com.giga.nexas.dto.bhe.Bhe;
import com.giga.nexas.dto.bhe.grp.Grp;
import com.giga.nexas.dto.bhe.map.MapData;
import com.giga.nexas.dto.bhe.spm.Spm;
import com.giga.nexas.dto.bhe.spm.parser.SpmParser;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.engine.BinaryEngineAdapter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

public class BheBinaryEngineAdapter implements BinaryEngineAdapter {
    private static final Map<String, Class<? extends Bhe>> TYPES = Map.of(
            "grp", Grp.class,
            "map", MapData.class,
            "spm", Spm.class);
    private final BheBinService service = new BheBinService();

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
        var data = WorkspaceFiles.read(json, name, TYPES, Bhe::getExtensionName);
        return WorkspaceFiles.publish(json, output, name, false, path -> service.generate(path.toString(), data, charset));
    }
}
