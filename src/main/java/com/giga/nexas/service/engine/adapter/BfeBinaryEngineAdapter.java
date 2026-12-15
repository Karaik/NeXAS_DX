package com.giga.nexas.service.engine.adapter;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bfe.Bfe;
import com.giga.nexas.service.BfeBinService;
import com.giga.nexas.service.engine.BinaryEngineAdapter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

public final class BfeBinaryEngineAdapter implements BinaryEngineAdapter {
    private final BfeBinService service = new BfeBinService();
    private final ObjectMapper mapper = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    @Override
    public Set<String> supportedParseExtensions() {
        return BfeBinService.supportedExtensions();
    }

    @Override
    public Set<String> supportedGenerateExtensions() {
        return BfeBinService.supportedExtensions();
    }

    @Override
    public Path parse(Path inputFile, Path outputDir, String charset) throws IOException {
        Bfe payload = service.parse(inputFile.toString(), charset).getData();
        Files.createDirectories(outputDir);
        Path json = outputDir.resolve(inputFile.getFileName() + ".json");
        String text = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(payload);
        Files.writeString(json, text.replace("\r\n", "\n").replace("\n", "\r\n") + "\r\n");
        return json;
    }

    @Override
    public Path generate(Path jsonFile, Path outputDir, String charset) throws IOException {
        String name = jsonFile.getFileName().toString();
        if (!name.toLowerCase(Locale.ROOT).endsWith(".json")) throw new IOException("Expected BFE JSON");
        String binaryName = name.substring(0, name.length() - 5);
        Path target = outputDir.resolve(binaryName);
        if (Files.exists(target) && Files.isSameFile(outputDir, jsonFile.toAbsolutePath().getParent())) {
            target = outputDir.resolve("generated").resolve(binaryName);
        }
        Bfe payload = mapper.readValue(jsonFile.toFile(), service.payloadType(target));
        Files.createDirectories(target.toAbsolutePath().getParent());
        service.generate(target.toString(), payload, charset);
        return target;
    }
}
