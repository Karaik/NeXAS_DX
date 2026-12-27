package com.giga.nexas.service.engine.adapter;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.giga.nexas.dto.bfe.Bfe;
import com.giga.nexas.service.BfeBinService;
import com.giga.nexas.service.engine.BinaryEngineAdapter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

public final class BfeBinaryEngineAdapter implements BinaryEngineAdapter {
    private final BfeBinService service = new BfeBinService();
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    // Format directly into the staging file. Preserve BFE's CRLF layout
    // without holding three complete copies of a sprite or voice export.
    private static final ObjectWriter EXPORT = JSON.writer(
            new DefaultPrettyPrinter().withObjectIndenter(new DefaultIndenter("  ", "\r\n")))
            .without(JsonGenerator.Feature.AUTO_CLOSE_TARGET);

    @Override public Set<String> supportedParseExtensions() {
        return BfeBinService.supportedExtensions();
    }

    @Override public Set<String> supportedGenerateExtensions() {
        return BfeBinService.supportedExtensions();
    }

    @Override public Path parse(Path input, Path output, String charset) throws IOException {
        Bfe payload = service.parse(input.toString(), charset).getData();
        return WorkspaceFiles.publish(input, output, input.getFileName() + ".json", true, path -> {
            try (var writer = Files.newBufferedWriter(path)) {
                EXPORT.writeValue(writer, payload);
                writer.write("\r\n");
            }
        });
    }

    @Override public Path generate(Path json, Path output, String charset) throws IOException {
        String name = WorkspaceFiles.binaryName(json);
        Bfe data = JSON.readValue(json.toFile(), service.payloadType(output.resolve(name)));
        return WorkspaceFiles.publish(json, output, name, false, path -> service.generate(path.toString(), data, charset));
    }
}
