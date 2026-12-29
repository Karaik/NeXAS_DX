package com.giga.nexas.stage.compiler;

import com.giga.nexas.dto.bsdx.bin.Bin;
import com.giga.nexas.dto.bsdx.bin.generator.BinGenerator;
import com.giga.nexas.dto.bsdx.bin.parser.BinParser;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.dat.generator.DatGenerator;
import com.giga.nexas.dto.bsdx.dat.parser.DatParser;
import com.giga.nexas.stage.campaign.NightmareStages;
import com.giga.nexas.stage.campaign.bhe.BheMirrors;
import com.giga.nexas.stage.campaign.dx.DxNightmares;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageFormat;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.giga.nexas.stage.compiler.HellDispatch.FIRST_SCRIPT;
import static com.giga.nexas.stage.compiler.HellStageRules.*;
import static com.giga.nexas.util.ParserUtil.*;

/**
 * 原版索引由 HellConfig 第 n 行、Hell.bin 第 9 入口及相应的子脚本共同构成。
 * 编译时只重定向项目中列出的槽位，保留原分支、其它关卡及菜单资源。
 * 读取和写入只使用 BSDX 底层编解码器，不需要 JavaFX 或旧编辑器会话。
 */
public final class HellStageCompiler {
    // 6FF190/6FF220 原生全局表到第 139 关为止。特典版的更高行号只汇总
    // 每台机体各自保存的两个 256 项向量，绝不扩写旧全局变量的相邻区域。
    public static final int LEGACY_APPENDED_STAGES = 80 + 0x3B - SLOT_COUNT;
    public static final int MAX_APPENDED_STAGES = StageFormat.APPENDED_CAPACITY;
    private static final String MENU = "HellConfig.dat";
    private static final String DISPATCH = "Hell.bin";
    private static final int TITLE = 0;
    private static final int LEVEL = 1;
    private static final int MAP = 2;
    private static final int TYPES = 3;
    private static final int COUNTS = TYPES + SUMMARY_SIZE;
    private static final int SHOP = COUNTS + SUMMARY_SIZE;
    private static final int DESCRIPTION = 22;

    /** 收集所有可以在编辑期发现的问题。空列表表示通过。 */
    public List<String> validate(List<HellStage> stages) {
        return HellStageRules.validate(stages, SLOT_COUNT);
    }

    /** 工程可在导出时选择追加或覆盖。保存时允许追加模式的全部编号。 */
    public List<String> validateProject(List<HellStage> stages) {
        return HellStageRules.validate(stages);
    }

    /** 追加到原版末尾时使用连续项目编号，保留原版 100 关的成绩索引。 */
    public List<String> validateAppended(List<HellStage> stages) {
        List<String> errors = new ArrayList<>(validateProject(stages));
        if (stages != null && !stages.isEmpty()) {
            if (stages.size() > MAX_APPENDED_STAGES) {
                errors.add("Player history supports up to " + MAX_APPENDED_STAGES + " additional stages.");
            }
            if (stages.stream().anyMatch(stage -> stage != null && stage.slot() > stages.size())) {
                errors.add("Use consecutive slots starting at 1. Choose Project → Renumber in List Order to fix gaps.");
            }
        }
        return List.copyOf(errors);
    }

    /**
     * 从 bsdxRoot/bin/Hell.bin 和 bsdxRoot/dat/HellConfig.dat 读入原版基线。
     * 输出平铺在单独的 outputDir，返回封包所需的所有关卡文件，不修改原件。
     */
    public List<Path> compile(Path bsdxRoot, Path outputDir, List<HellStage> stages) throws IOException {
        return build(bsdxRoot, outputDir, stages, false);
    }

    /**
     * 将项目第 1～n 关登记为原版第 101～100+n 关，保留原版全部关卡和对应成绩索引。
     * BSDX 按选关表行数滚动，扩展版上限取自每台玩家机体的 256 项成绩向量。
     */
    public List<Path> compileAppended(Path bsdxRoot, Path outputDir, List<HellStage> stages) throws IOException {
        return build(bsdxRoot, outputDir, stages, true);
    }

    private List<Path> build(Path bsdxRoot, Path outputDir, List<HellStage> stages, boolean append) throws IOException {
        List<String> errors = append ? validateAppended(stages) : validate(stages);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join(System.lineSeparator(), errors));
        }
        Dat menu = loadMenu(bsdxRoot.resolve("dat").resolve(MENU), false);
        Bin dispatch = loadScript(bsdxRoot.resolve("bin").resolve(DISPATCH));
        if (append) {
            HellDispatch.extend(dispatch, stages.size());
            for (int i = 0; i < stages.size(); i++) {
                menu.getData().add(null);
                dispatch.getStringTable().add(null);
            }
        } else {
            HellDispatch.verify(dispatch, SLOT_COUNT);
        }
        List<Path> output = new ArrayList<>();
        output.add(outputDir.resolve(MENU));
        output.add(outputDir.resolve(DISPATCH));
        for (HellStage stage : stages) {
            int row = stage.slot() - 1;
            int targetRow = append ? SLOT_COUNT + row : row;
            // 101..156 号工程项沿用原版 1..56 的对话框样式。
            menu.getData().set(targetRow, rowFor(stage, menu.getData().get(row % SLOT_COUNT), append));
            dispatch.getStringTable().set(FIRST_SCRIPT + targetRow, scriptName(stage.slot()));
            output.add(outputDir.resolve(scriptName(stage.slot()) + ".bin"));
        }
        for (Path destination : output) {
            if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Choose a new folder. This file already exists · " + destination);
            }
        }
        Files.createDirectories(outputDir);
        // 全部文件通过回读后才交给调用方封包。每次编译使用独立临时目录。
        Path work = Files.createTempDirectory(outputDir, ".hell-");
        try {
            new DatGenerator().generate(work.resolve(MENU).toString(), menu, CHARSET.name());
            BinGenerator generator = new BinGenerator();
            generator.generate(work.resolve(DISPATCH).toString(), dispatch, CHARSET.name());
            for (HellStage stage : stages) {
                Path target = work.resolve(scriptName(stage.slot()) + ".bin");
                generator.generate(target.toString(), scriptFor(bsdxRoot, stage, append), CHARSET.name());
            }
            List<Integer> slots = stages.stream().map(HellStage::slot).toList();
            if (!stages.equals(read(bsdxRoot, work, slots, append))) {
                throw new IOException("The compiled stages differ from the project.");
            }
            for (Path destination : output) {
                Files.move(work.resolve(destination.getFileName()), destination);
            }
        } finally {
            for (Path destination : output) {
                Files.deleteIfExists(work.resolve(destination.getFileName()));
            }
            Files.deleteIfExists(work);
        }
        return List.copyOf(output);
    }

    /** 从编译后的原生 DAT 和 BIN 重建指定关卡，按传入的槽位顺序返回。 */
    public List<HellStage> readBack(Path bsdxRoot, Path outputDir, List<Integer> slots) throws IOException {
        return read(bsdxRoot, outputDir, slots, false);
    }

    /** 将追加区的原生行号还原为项目关卡号，传入与返回都使用 1～n。 */
    public List<HellStage> readBackAppended(Path bsdxRoot, Path outputDir, List<Integer> slots) throws IOException {
        return read(bsdxRoot, outputDir, slots, true);
    }

    private List<HellStage> read(Path bsdxRoot, Path outputDir, List<Integer> slots, boolean append) throws IOException {
        Dat original = loadMenu(bsdxRoot.resolve("dat").resolve(MENU), false);
        Bin source = loadScript(bsdxRoot.resolve("bin").resolve(DISPATCH));
        Dat menu = loadMenu(outputDir.resolve(MENU), append);
        Bin dispatch = loadScript(outputDir.resolve(DISPATCH));
        int count = menu.getData().size();
        HellDispatch.verify(dispatch, count);
        if (append) {
            if (slots.size() != count - SLOT_COUNT || slots.stream().distinct().count() != slots.size()) {
                throw new IOException("The number of appended scripts does not match the stage menu.");
            }
            HellDispatch.extend(source, count - SLOT_COUNT);
            for (int n = 1; n <= count - SLOT_COUNT; n++) {
                if (!dispatch.getStringTable().get(FIRST_SCRIPT + SLOT_COUNT + n - 1).equals(scriptName(n))) {
                    throw new IOException("Stage " + n + " has an invalid script entry in the appended section.");
                }
            }
        }
        HellScriptReader.compareCode(dispatch.getInstructions(), source.getInstructions());
        if (!dispatch.getStringTable().subList(0, FIRST_SCRIPT).equals(source.getStringTable().subList(0, FIRST_SCRIPT))) {
            throw new IOException("The shared strings in Hell.bin changed.");
        }
        for (int row = 0; row < SLOT_COUNT; row++) {
            String name = dispatch.getStringTable().get(FIRST_SCRIPT + row);
            if ((append || !name.equals(scriptName(row + 1)))
                    && (!name.equals(source.getStringTable().get(FIRST_SCRIPT + row))
                    || !menu.getData().get(row).equals(original.getData().get(row)))) {
                throw new IOException("Unedited stage " + (row + 1) + " changed.");
            }
        }
        List<HellStage> stages = new ArrayList<>();
        for (Integer slot : slots) {
            if (slot == null || slot < 1 || slot > (append ? count - SLOT_COUNT : SLOT_COUNT)) {
                throw new IllegalArgumentException("Unknown stage slot " + slot);
            }
            int index = (append ? SLOT_COUNT : 0) + slot - 1;
            String name = dispatch.getStringTable().get(FIRST_SCRIPT + index);
            // CallScript 与原版保持一致，使用不含 .bin 的名称，不接受外部路径。
            if (!name.equals(scriptName(slot))) {
                throw new IOException("Stage " + slot + " has no entry for " + scriptName(slot));
            }
            List<Object> row = menu.getData().get(index);
            Bin script = loadScript(outputDir.resolve(name + ".bin"));
            HellStage stage;
            try {
                var preset = append ? NightmareStages.template(slot) : null;
                if (preset != null && (DxNightmares.matches(preset) || BheMirrors.matches(preset))
                        && row.equals(rowFor(preset, original.getData().get(slot - 1), true))
                        && isOriginalScene(bsdxRoot, script, preset)) {
                    stage = preset;
                } else {
                    stage = HellScriptReader.read(script, slot, (String) row.get(TITLE),
                            (String) row.get(DESCRIPTION), (Integer) row.get(LEVEL), append);
                }
            } catch (IOException e) {
                throw new IOException(name + ".bin " + e.getMessage(), e);
            }
            if (!row.equals(rowFor(stage, original.getData().get((slot - 1) % SLOT_COUNT), append))) {
                throw new IOException("Stage " + slot + " has different menu and deployment data.");
            }
            stages.add(stage);
        }
        return List.copyOf(stages);
    }

    private static Bin scriptFor(Path base, HellStage stage, boolean appended) throws IOException {
        if (appended && DxNightmares.matches(stage)) return DxNightmares.emit(base, stage);
        return new HellScriptEmitter().emit(stage, appended);
    }

    private static boolean isOriginalScene(Path base, Bin actual, HellStage preset) throws IOException {
        var expected = scriptFor(base, preset, true);
        try {
            HellScriptReader.compareScript(actual, expected);
            return true;
        } catch (IOException changed) {
            // A user may have changed the formation without touching its menu.
            // Accept it only if the regular reader can reproduce every instruction.
            return false;
        }
    }

    private static List<Object> rowFor(HellStage stage, List<Object> original, boolean appended) {
        if (appended && DxNightmares.matches(stage)) return DxNightmares.menu(stage, original);
        List<Object> row = new ArrayList<>(original);
        row.set(TITLE, stage.title());
        row.set(LEVEL, stage.level());
        row.set(MAP, stage.mapId());
        // 与原版 1～4 关相同，不引用亚季商店商品。保留现有头像和气泡样式。
        row.set(SHOP, -1);
        row.set(DESCRIPTION, stage.description());
        for (int i = 0; i < SUMMARY_SIZE; i++) {
            row.set(TYPES + i, HellScriptEmitter.UNSPECIFIED);
            row.set(COUNTS + i, 0);
        }
        // 1.08 的 53D0C0 只为 Meka.dat 中的机体预读名称。若在预览里直接
        // 使用剧情变体，53FBC0 会解引用空资料，旧档记住该行时甚至进不了选关。
        // 仅合并预览的同名项。LoadMek、登场和 AI 仍由原始 ID 生成。
        Map<Integer, Integer> preview = new LinkedHashMap<>();
        stage.roster().forEach((id, count) -> {
            int visible = switch (id) {
                case 10, 20, 23, 49 -> id - 1; // Sora2 / Neunzehn2 / Chris2 / Zako208a2
                default -> id;
            };
            preview.merge(visible, count, Integer::sum);
        });
        int i = 0;
        for (Map.Entry<Integer, Integer> entry : preview.entrySet()) {
            row.set(TYPES + i, entry.getKey());
            row.set(COUNTS + i, entry.getValue());
            i++;
        }
        return row;
    }

    private static String scriptName(int slot) {
        return String.format(Locale.ROOT, "HellEX%03d", slot);
    }

    /** 按原生的选关表行数识别导出模式，不依赖文件日期、命名或工程副本。 */
    public boolean isAppended(Path folder) throws IOException {
        return parseMenu(folder.resolve(MENU)).getData().size() > SLOT_COUNT;
    }

    /** 工坊与 Hell Script 共用实际的 23 列菜单校验。行数取决于调用方的追加或覆盖模式。 */
    public static Dat parseMenu(Path path) throws IOException {
        return parseMenu(path, CHARSET.name());
    }

    /** The resource editor may read a translated menu. The stage compiler always uses the stock encoding. */
    public static Dat parseMenu(Path path, String charset) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int columns = DESCRIPTION + 1;
        if (bytes.length < Integer.BYTES * (columns + 1) || header.getInt() != columns) {
            throw new IOException("Expected 23 columns in the Hell stage menu · " + path);
        }
        for (int i = 0; i < columns; i++) {
            int type = header.getInt();
            boolean text = i == TITLE || i == DESCRIPTION;
            if (text ? type != DAT_COLUMN_TYPE_STRING : type != DAT_COLUMN_TYPE_INT_NEW && type != DAT_COLUMN_TYPE_DATA) {
                throw new IOException("Stage menu column " + (i + 1) + " has an invalid type · " + path);
            }
        }
        return new DatParser().parse(bytes, MENU, charset);
    }

    /** 对旧编辑器生成的覆盖层也核对每个关卡分支的实际调用目标。 */
    public static void verifyDispatch(Bin dispatch, int count) throws IOException {
        HellDispatch.verify(dispatch, count);
    }

    private static Dat loadMenu(Path path, boolean append) throws IOException {
        Dat menu = parseMenu(path);
        int rows = menu.getData().size();
        if (append ? rows <= SLOT_COUNT || rows > SLOT_COUNT + MAX_APPENDED_STAGES : rows != SLOT_COUNT) {
            throw new IOException("The stage count does not match the export mode · " + path);
        }
        return menu;
    }

    private static Bin loadScript(Path path) throws IOException {
        return new BinParser().parse(Files.readAllBytes(path), path.getFileName().toString(), CHARSET.name());
    }
}
