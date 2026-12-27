package com.giga.nexas.controller.support;

import com.giga.nexas.controller.model.BsdxOverlayResourceSession;
import com.giga.nexas.controller.model.HellEditorReferenceData;
import com.giga.nexas.controller.model.MapLookupEntry;
import com.giga.nexas.controller.model.MapPreviewDescriptor;
import com.giga.nexas.controller.model.MekaLookupEntry;
import com.giga.nexas.dto.bsdx.grp.groupmap.MapGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.MekaGroupGrp;
import com.giga.nexas.dto.bsdx.grp.parser.impl.MapGroupGrpParser;
import com.giga.nexas.dto.bsdx.grp.parser.impl.MekaGroupGrpParser;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.io.BinaryReader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hell 编辑器的引用数据与预览解析服务。
 *
 * <p>这一层属于编辑器引用层。
 * 它负责读取 `MekaGroup.grp`、`MapGroup.grp` 和 `.mek`，
 * 并且把 Hell 地图预览解析到 exe 当前实际使用的 `T_map*.bmp` 资源链。
 *
 * <p>输入是当前 BSDX 平铺资源目录的覆盖会话和字符集。
 * 输出是：
 * 1. 机体速查表
 * 2. 地图索引表
 * 3. 某个地图 id 对应的真实预览图路径
 */
public class HellEditorReferenceService {

    private static final String MEKA_GROUP_FILE = "MekaGroup.grp";
    private static final String MAP_GROUP_FILE = "MapGroup.grp";
    private static final String MAP_PREVIEW_PREFIX = "T_";
    private static final String MAP_PREVIEW_EXTENSION = ".bmp";

    /**
     * 加载当前会话的机体与地图引用快照。
     *
     * <p>这个方法把 `MekaGroup.grp` 与 `MapGroup.grp` 整理成
     * GUI 可直接使用的索引结构。
     * 这一段不丢失索引号和资源名信息。
     */
    public HellEditorReferenceData loadReferenceData(BsdxOverlayResourceSession session, String charset) throws Exception {
        if (session == null) {
            throw new IllegalArgumentException("BSDX overlay session is required.");
        }

        // A flat editing folder can include just one catalog. Missing map art must not hide unit names.
        List<MekaLookupEntry> mekaEntries = session.exists(MEKA_GROUP_FILE)
                ? loadMekaEntries(session, charset) : List.of();
        Map<Integer, MekaLookupEntry> mekaByIndex = new LinkedHashMap<>();
        for (MekaLookupEntry entry : mekaEntries) {
            mekaByIndex.put(entry.getMekaIndex(), entry);
        }

        List<MapLookupEntry> mapEntries = session.exists(MAP_GROUP_FILE)
                ? loadMapEntries(session, charset) : List.of();
        Map<Integer, MapLookupEntry> mapById = new LinkedHashMap<>();
        for (MapLookupEntry entry : mapEntries) {
            mapById.put(entry.getMapId(), entry);
        }

        return HellEditorReferenceData.builder()
                .mekaEntries(List.copyOf(mekaEntries))
                .mekaByIndex(Map.copyOf(mekaByIndex))
                .mapEntries(List.copyOf(mapEntries))
                .mapById(Map.copyOf(mapById))
                .build();
    }

    /**
     * 解析某个地图 id 对应的真实预览图。
     *
     * <p>这一段只复用 BSDX 原生缩略图命名规则：
     * `mapId -> MapGroup.grp.groupResourceName -> T_ + resourceName + .bmp`。
     *
     * <p>追加 BHE 地图只有在 pipeline 产出 `T_bhe_*.bmp` 后才会显示预览。
     */
    public MapPreviewDescriptor resolveMapPreview(
            BsdxOverlayResourceSession session,
            String charset,
            MapLookupEntry mapEntry
    ) {
        if (session == null || mapEntry == null) {
            return null;
        }

        String resourceName = normalizeResourceName(mapEntry.getGroupResourceName());
        if (resourceName == null) {
            return MapPreviewDescriptor.builder()
                    .mapEntry(mapEntry)
                    .statusText("Preview image name is unavailable for this map.")
                    .build();
        }

        String previewImageName = buildPreviewBitmapFileName(resourceName);
        Path previewImagePath = session.resolveReadPath(previewImageName).orElse(null);
        if (previewImagePath != null) {
            return MapPreviewDescriptor.builder()
                    .mapEntry(mapEntry)
                    .previewImageName(previewImageName)
                    .previewImagePath(previewImagePath)
                    .previewImageNames(List.of(previewImageName))
                    .statusText("Preview image resolved: " + previewImageName)
                    .build();
        }

        return MapPreviewDescriptor.builder()
                .mapEntry(mapEntry)
                .previewImageName(previewImageName)
                .previewImagePath(null)
                .previewImageNames(List.of(previewImageName))
                .statusText("Preview image not found: " + previewImageName)
                .build();
    }

    /**
     * 轻量判断某个地图是否具备可解析预览的入口资源。
     *
     * <p>这里只查真实 `T_*.bmp`，不读取 `.map`。
     */
    public boolean canResolveMapPreview(BsdxOverlayResourceSession session, MapLookupEntry mapEntry) {
        return hasPreviewBitmap(session, mapEntry);
    }

    /**
     * 判断地图是否有真实 `T_*.bmp` 缩略预览。
     */
    public boolean hasPreviewBitmap(BsdxOverlayResourceSession session, MapLookupEntry mapEntry) {
        if (session == null || mapEntry == null) {
            return false;
        }
        String resourceName = normalizeResourceName(mapEntry.getGroupResourceName());
        if (resourceName == null) {
            return false;
        }
        return session.exists(buildPreviewBitmapFileName(resourceName));
    }

    /**
     * 读取当前命中的真实预览图。
     *
     * <p>这一步和 round-trip 无关，但它保持资源命中 lossless：
     * `resolveMapPreview` 解析到哪张图，这里就直接读取哪张图，不做二次猜测。
     */
    public BufferedImage renderMapPreviewImage(
            BsdxOverlayResourceSession session,
            String charset,
            MapPreviewDescriptor descriptor
    ) throws Exception {
        if (descriptor == null || descriptor.getPreviewImagePath() == null) {
            return null;
        }
        return ImageIO.read(descriptor.getPreviewImagePath().toFile());
    }

    /**
     * 从 `MekaGroup.grp` 建立机体索引表。
     *
     * <p>机体编号来自 `MekaGroup.grp` 的下标。
     * `.mek` 只用于补充显示名，不参与编号定义。
     */
    private List<MekaLookupEntry> loadMekaEntries(BsdxOverlayResourceSession session, String charset) throws Exception {
        var mekaGroupGrp = (MekaGroupGrp) new MekaGroupGrpParser().parse(
                openGroup(session, charset, MEKA_GROUP_FILE));
        List<MekaLookupEntry> result = new ArrayList<>();
        List<MekaGroupGrp.MekaGroup> mekaList = mekaGroupGrp.getMekaList() == null ? List.of() : mekaGroupGrp.getMekaList();

        for (int mekaIndex = 0; mekaIndex < mekaList.size(); mekaIndex++) {
            MekaGroupGrp.MekaGroup group = mekaList.get(mekaIndex);
            if (group == null || group.getExistFlag() == null || group.getExistFlag() == 0) {
                continue;
            }

            String mekFileName = group.getMekaName() == null ? null : group.getMekaName() + ".mek";
            var info = tryLoadMek(session, charset, mekFileName);

            result.add(MekaLookupEntry.builder()
                    .mekaIndex(mekaIndex)
                    .mekaName(group.getMekaName())
                    .mekaCodeName(group.getMekaCodeName())
                    .mekFileName(mekFileName)
                    .displayName(info == null ? group.getMekaName() : info.getMekName())
                    .displayNameEnglish(info == null ? null : info.getMekNameEnglish())
                    .build());
        }
        return result;
    }

    /**
     * 从 `MapGroup.grp` 建立地图索引表。
     *
     * <p>地图 id 来自 `MapGroup.grp.groupList` 的下标。
     * `groupResourceName` 就是后续拼 `T_map*.bmp` 的基础资源名。
     */
    private List<MapLookupEntry> loadMapEntries(BsdxOverlayResourceSession session, String charset) throws Exception {
        var mapGroupGrp = (MapGroupGrp) new MapGroupGrpParser().parse(
                openGroup(session, charset, MAP_GROUP_FILE));
        List<MapLookupEntry> result = new ArrayList<>();
        List<MapGroupGrp.MapGroup> groups = mapGroupGrp.getGroupList() == null ? List.of() : mapGroupGrp.getGroupList();

        for (int mapId = 0; mapId < groups.size(); mapId++) {
            MapGroupGrp.MapGroup group = groups.get(mapId);
            if (group == null || group.getExistFlag() == 0) {
                continue;
            }
            result.add(MapLookupEntry.builder()
                    .mapId(mapId)
                    .groupName(group.getGroupName())
                    .groupCodeName(group.getGroupCodeName())
                    .groupResourceName(group.getGroupResourceName())
                    .build());
        }
        return result;
    }

    /**
     * 按 BSDX 地图预览的固定规则拼出 `T_map*.bmp` 文件名。
     */
    private String buildPreviewBitmapFileName(String resourceName) {
        return MAP_PREVIEW_PREFIX + resourceName + MAP_PREVIEW_EXTENSION;
    }

    /**
     * 规避 MapGroup 资源名为空时继续拼接无效文件名。
     */
    private String normalizeResourceName(String resourceName) {
        if (resourceName == null || resourceName.isBlank()) {
            return null;
        }
        return resourceName.trim();
    }

    /** Instantiate only the requested catalog parser. Opening reference data does not require the converter registry. */
    private BinaryReader openGroup(BsdxOverlayResourceSession session, String charset, String fileName) throws IOException {
        Path path = session.resolveReadPath(fileName)
                .orElseThrow(() -> new IOException("Missing " + fileName));
        return new BinaryReader(Files.readAllBytes(path), charset);
    }

    /** The optional MEK only supplies display names. Missing or damaged files keep the group name usable. */
    private Mek.MekBasicInfo tryLoadMek(BsdxOverlayResourceSession session, String charset, String fileName) {
        Path path = session.resolveReadPath(fileName).orElse(null);
        if (path == null) return null;
        try {
            return new MekParser().readBasicInfo(path, charset);
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }
}
