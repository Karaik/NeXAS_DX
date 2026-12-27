package com.giga.nexas.service.engine.adapter;

import com.giga.nexas.dto.clarias.Clarias;
import com.giga.nexas.dto.clarias.dat.Dat;
import com.giga.nexas.dto.clarias.grp.Grp;
import com.giga.nexas.dto.clarias.mek.Mek;
import com.giga.nexas.service.ClariasBinService;
import com.giga.nexas.service.engine.BinaryEngineAdapter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

public class ClariasBinaryEngineAdapter implements BinaryEngineAdapter {
    private static final Map<String, Class<? extends Clarias>> TYPES = Map.of(
            "dat", Dat.class,
            "grp", Grp.class,
            "mek", Mek.class);
    private final ClariasBinService service = new ClariasBinService();

    @Override public Set<String> supportedParseExtensions() {
        return service.getParserMap().keySet();
    }

    @Override public Set<String> supportedGenerateExtensions() {
        return TYPES.keySet();
    }

    @Override public Path parse(Path input, Path output, String charset) throws IOException {
        return WorkspaceFiles.json(input, output, service.parse(input.toString(), charset).getData());
    }

    @Override public Path generate(Path json, Path output, String charset) throws IOException {
        String name = WorkspaceFiles.binaryName(json);
        var data = WorkspaceFiles.read(json, name, TYPES, Clarias::getExtensionName);
        return WorkspaceFiles.publish(json, output, name, false, path -> service.generate(path.toString(), data, charset));
    }
}
