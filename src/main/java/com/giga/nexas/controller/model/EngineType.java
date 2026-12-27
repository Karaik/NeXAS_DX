package com.giga.nexas.controller.model;

import com.giga.nexas.service.BfeBinService;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

import static com.giga.nexas.controller.consts.MainConst.*;

/**
 * 引擎类型及其支持的扩展名定义。
 */
public enum EngineType {

    BSDX("BALDR SKY DIVEX",
            "windows-31j",
            Set.of("waz", "mek", "spm", "grp", "bin", "dat"),
            Set.of("waz", "mek", "spm", "grp", "bin", "dat")),

    BHE("BALDR HEART EXE",
            "windows-31j",
            Set.of("waz", "mek", "spm", "grp"),
            Set.of("spm", "grp")),

    BFE("BALDR FORCE EXE",
            "windows-31j",
            Set.of(WAZ_EXT, DAT_EXT, SPR_EXT, CPU_EXT, GRP_EXT, MZX_EXT),
            Set.of(WAZ_EXT, DAT_EXT, SPR_EXT, CPU_EXT, GRP_EXT, MZX_EXT)),

    CLARIAS("CLARIAS",
            "windows-31j",
            Set.of("dat", "mek", "grp"),
            Set.of("dat", "mek", "grp")),

    KINGDOM("KINGDOM",
            "windows-31j",
            Set.of("tfn"),
            Set.of());

    private final String displayName;
    private final String defaultCharset;
    private final Set<String> parseExtensions;
    private final Set<String> generateExtensions;

    EngineType(String displayName,
               String defaultCharset,
               Set<String> parseExtensions,
               Set<String> generateExtensions) {
        this.displayName = displayName;
        this.defaultCharset = defaultCharset;
        this.parseExtensions = parseExtensions;
        this.generateExtensions = generateExtensions;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDefaultCharset() {
        return defaultCharset;
    }

    public Set<String> getParseExtensions() {
        return parseExtensions;
    }

    public Set<String> getGenerateExtensions() {
        return generateExtensions;
    }

    /** A BIN symbol table has its own parser and no matching generator. */
    public boolean supports(WorkspaceCategory category, BranchActionType action, Path file) {
        if (category == null || action == null || file == null) return false;
        String ext = category.getExtension();
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (this == BFE && !BfeBinService.supportsName(name)) return false;
        if (action == BranchActionType.PARSE) {
            return category.isCanParse() && parseExtensions.contains(ext) && name.endsWith("." + ext);
        }
        return category.isCanGenerate() && generateExtensions.contains(ext) && name.endsWith("." + ext + ".json")
                && !(this == BSDX && name.equals("__global.bin.json"));
    }

    @Override
    public String toString() {
        return displayName;
    }
}

