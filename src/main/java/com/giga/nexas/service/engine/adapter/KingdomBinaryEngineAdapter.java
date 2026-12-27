package com.giga.nexas.service.engine.adapter;

import com.giga.nexas.service.KingdomBinService;
import com.giga.nexas.service.engine.BinaryEngineAdapter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;

/** TFN exposes a reader only. A JSON export is not a writable font format. */
public class KingdomBinaryEngineAdapter implements BinaryEngineAdapter {
    private final KingdomBinService service = new KingdomBinService();

    @Override public Set<String> supportedParseExtensions() {
        return service.getParserMap().keySet();
    }

    @Override public Set<String> supportedGenerateExtensions() {
        return Set.of();
    }

    @Override public Path parse(Path input, Path output, String charset) throws IOException {
        return WorkspaceFiles.json(input, output, service.parse(input.toString(), charset).getData());
    }

    @Override public Path generate(Path json, Path output, String charset) throws IOException {
        throw new IOException("KINGDOM fonts support parsing only.");
    }
}
