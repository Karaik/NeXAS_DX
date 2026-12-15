package com.giga.nexas.service;

import com.giga.nexas.dto.ResponseDTO;
import com.giga.nexas.dto.bfe.Bfe;
import com.giga.nexas.dto.bfe.BfeCpu;
import com.giga.nexas.dto.bfe.BfeEquipmentInfo;
import com.giga.nexas.dto.bfe.BfeGrp;
import com.giga.nexas.dto.bfe.BfeSpr;
import com.giga.nexas.dto.bfe.BfeSpriteData;
import com.giga.nexas.dto.bfe.BfeVoiceBank;
import com.giga.nexas.dto.bfe.BfeWaz;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.giga.nexas.controller.consts.MainConst.*;

public final class BfeBinService {
    @FunctionalInterface
    private interface Parser {
        Bfe parse(byte[] bytes, Charset encoding) throws IOException;
    }

    private record Format(String extension, Class<? extends Bfe> type, Parser parser) {}

    private static final Format VOICE = new Format(DAT_EXT, BfeVoiceBank.class, BfeVoiceBank::parse);
    private static final Map<String, Format> FORMATS = Map.of(
            ".waz", new Format(WAZ_EXT, BfeWaz.class, (bytes, enc) -> BfeWaz.parse(bytes, WAZ_EXT, enc)),
            "tama.dat", new Format(DAT_EXT, BfeWaz.class, (bytes, enc) -> BfeWaz.parse(bytes, DAT_EXT, enc)),
            "equipmentinfo.dat", new Format(DAT_EXT, BfeEquipmentInfo.class, BfeEquipmentInfo::parse),
            "tooru.dat", VOICE,
            "tooru2.dat", VOICE,
            ".cpu", new Format(CPU_EXT, BfeCpu.class, BfeCpu::parse),
            "tooru.spr", new Format(SPR_EXT, BfeSpr.class, BfeSpr::parse),
            "tooru.mzx", new Format(MZX_EXT, BfeSpriteData.class, BfeSpriteData::parse),
            ".grp", new Format(GRP_EXT, BfeGrp.class, BfeGrp::parse));

    public static Set<String> supportedExtensions() {
        return FORMATS.values().stream().map(Format::extension).collect(Collectors.toUnmodifiableSet());
    }

    private static Format lookup(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        return dot <= 0 ? null : FORMATS.getOrDefault(lower, FORMATS.get(lower.substring(dot)));
    }

    public static boolean supportsName(String name) {
        return lookup(name.toLowerCase(Locale.ROOT).endsWith(".json") ?
                name.substring(0, name.length() - 5) : name) != null;
    }

    private static Format requireFormat(Path path) throws IOException {
        Format format = lookup(path.getFileName().toString());
        if (format == null) throw new IOException("Unsupported BFE file " + path.getFileName());
        return format;
    }

    public Class<? extends Bfe> payloadType(Path binary) throws IOException {
        return requireFormat(binary).type;
    }

    public ResponseDTO<Bfe> parse(String path, String charset) throws IOException {
        Path input = Path.of(path);
        Format format = requireFormat(input);
        return new ResponseDTO<>(format.parser.parse(Files.readAllBytes(input), Charset.forName(charset)), "ok");
    }

    public ResponseDTO<?> generate(String path, Bfe payload, String charset) throws IOException {
        Path target = Path.of(path);
        Format format = requireFormat(target);
        if (!format.type.isInstance(payload) || !format.extension.equalsIgnoreCase(payload.getExtensionName())) {
            throw new IOException("BFE payload does not match " + target.getFileName());
        }
        if (payload.getCharset() == null || !Charset.forName(charset).equals(Charset.forName(payload.getCharset()))) {
            throw new IOException("Choose the original BFE encoding " + payload.getCharset());
        }
        byte[] bytes = payload.toBytes();
        Files.write(target, bytes);
        return new ResponseDTO<>("ok");
    }
}
