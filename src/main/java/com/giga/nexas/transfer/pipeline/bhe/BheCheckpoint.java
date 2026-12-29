package com.giga.nexas.transfer.pipeline.bhe;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.transfer.bhe2bsdx.meka.BheActor;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.projectile.model.BheCommonProjectileAppendPlan;
import com.giga.nexas.transfer.bhe2bsdx.meka.shared.AssetDeliveryValidationContext;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.*;
import com.giga.nexas.transfer.pipeline.build.ManagedPlayableBuild;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** 只保存指定角色之前的一个交接点。放在受管批次内，永远不进入 PAC。 */
final class BheCheckpoint {
    // 快照仅保存 DTO 字段，排除 isEmpty() 等计算属性，避免把它们误当成可写数据。
    private static final ObjectMapper JSON = new ObjectMapper()
            .setVisibility(PropertyAccessor.ALL, JsonAutoDetect.Visibility.NONE)
            .setVisibility(PropertyAccessor.FIELD, JsonAutoDetect.Visibility.ANY)
            .setVisibility(PropertyAccessor.CREATOR, JsonAutoDetect.Visibility.ANY)
            .disable(JsonGenerator.Feature.AUTO_CLOSE_TARGET);
    private record Key(String nextActor, String inputs) {}
    private record State(TsukuyomiBsdxBaselineBundle baseline, BheCommonProjectileAppendPlan projectiles,
                         Map<Integer, Integer> voices, Set<String> meks, Set<String> actions,
                         Dat meka, Dat pilot, Dat menu, Spm pilotImages, Spm menuImages) {}

    private BheCheckpoint() {}

    /**
     * 只复用同一上一批签收的文件。首次指定角色或先决条件有变时照常跑前缀。
     * 整条链只保留一个续跑点，下一批通过受管回收替换旧副本。
     */
    static TsukuyomiGraftResult loadPrevious(Path run, Path assets, String actor, String inputs) throws IOException {
        Path latest = run.getParent().resolve("latest.json");
        if (Files.notExists(latest)) return null;
        Path previous = Path.of(JSON.readTree(latest.toFile()).required("buildRoot").asText()).toRealPath();
        if (!previous.getParent().equals(run.getParent())) throw new IOException("Unexpected prior build path");
        Path zip = previous.resolve("resume.zip");
        if (Files.notExists(zip)) return null;
        ManagedPlayableBuild.noAliases(zip);
        var owner = JSON.readTree(previous.resolve(ManagedPlayableBuild.MARKER_NAME).toFile());
        var inventory = previous.resolve(".bhe-playable-files.json");
        if (!owner.required("state").asText().equals("COMPLETE")
                || !ManagedPlayableBuild.sha256(inventory).equals(owner.required("inventorySha256").asText())
                || !ManagedPlayableBuild.sha256(latest).equals(owner.required("receiptSha256").asText()))
            throw new IOException("Unverified checkpoint owner: " + previous);
        for (var row : JSON.readTree(inventory.toFile())) {
            if (!row.required("path").asText().equals("resume.zip")) continue;
            if (!ManagedPlayableBuild.sha256(zip).equals(row.required("sha256").asText()))
                throw new IOException("Changed checkpoint: " + zip);
            if (!matches(zip, actor, inputs)) return null;
            Path copy = Files.copy(zip, run.resolve("resume.zip"));
            if (!ManagedPlayableBuild.sha256(copy).equals(row.required("sha256").asText()))
                throw new IOException("Checkpoint changed during copy");
            return restore(copy, assets, run.resolve("resume.exe"));
        }
        throw new IOException("Unlisted checkpoint " + zip);
    }

    static String inputs(String actor, Path jinki) throws IOException {
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        var later = BheActor.ORDER.subList(BheActor.ORDER.indexOf(actor), BheActor.ORDER.size());
        var buffer = new byte[64 * 1024];
        for (var root : new Path[]{jinki, Path.of("target/classes/com/giga/nexas"),
                Path.of("src/main/resources/game/bhe"), Path.of("src/main/resources/game/bsdx")}) {
            try (var files = Files.walk(root)) {
                for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                    Path relative = root.relativize(file);
                    // 调整当前角色或其后继的类和原始资源时，前序角色的交接点仍然有效。
                    if (belongsToLaterActor(relative, later)) continue;
                    digest.update(relative.toString().getBytes(StandardCharsets.UTF_8));
                    digest.update((byte) 0);
                    digest.update(ManagedPlayableBuild.sha256(file, buffer).getBytes(StandardCharsets.US_ASCII));
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    // 角色可以继续拆分子包，例如 sou/targeting。只依据已知角色目录判断，避免忽略同名文件。
    static boolean belongsToLaterActor(Path relative, java.util.List<String> later) {
        Path parent = relative.getParent();
        if (parent == null) return false;
        for (Path component : parent) {
            if (later.contains(component.toString().toUpperCase(Locale.ROOT))) return true;
        }
        return false;
    }

    static void save(Path path, String actor, String inputs, TsukuyomiGraftResult previous) throws IOException {
        var assets = previous.getImportedAssetSet();
        var context = assets.getValidationContext();
        var state = new State(previous.getBsdxBaseline(), previous.getCommonProjectileAppendPlan(),
                previous.getCumulativeSourceBatVoiceGroupIndexToTargetIndex(), context.mekFiles(), context.fullWazFiles(),
                previous.getPatchedMekaDat(), previous.getPatchedMekaPilotDat(), previous.getPatchedSelectMekaMenuDat(),
                previous.getPatchedMekaPilotSpm(), previous.getPatchedSelectMekaMenuMekaSpm());
        try (var zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)))) {
            zip.setLevel(1);
            zip.putNextEntry(new ZipEntry("key.json"));
            JSON.writeValue(zip, new Key(actor, inputs));
            zip.putNextEntry(new ZipEntry("state.json"));
            JSON.writeValue(zip, state);
            zip.putNextEntry(new ZipEntry("stage.exe"));
            Files.copy(previous.getExePatchPlan().getOutputExePath(), zip);
            try (var paths = Files.list(assets.getOutputRootDir())) {
                for (Path file : paths.sorted().toList()) {
                    if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unexpected asset " + file);
                    zip.putNextEntry(new ZipEntry("assets/" + file.getFileName()));
                    Files.copy(file, zip);
                }
            }
        }
    }

    static boolean matches(Path path, String actor, String inputs) throws IOException {
        try (var zip = new ZipFile(path.toFile());
             var in = zip.getInputStream(zip.getEntry("key.json"))) {
            return new Key(actor, inputs).equals(JSON.readValue(in, Key.class));
        }
    }

    static TsukuyomiGraftResult restore(Path path, Path directory, Path exe) throws IOException {
        try (var zip = new ZipFile(path.toFile())) {
            State state;
            try (var in = zip.getInputStream(zip.getEntry("state.json"))) {
                state = JSON.readValue(in, State.class);
            }
            try (var in = zip.getInputStream(zip.getEntry("stage.exe"))) {
                Files.copy(in, exe);
            }
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (!entry.getName().startsWith("assets/")) continue;
                String name = entry.getName().substring("assets/".length());
                Path file = directory.resolve(name);
                if (!directory.equals(file.getParent()) || !file.normalize().equals(file) || entry.isDirectory())
                    throw new IOException("Invalid checkpoint asset: " + name);
                try (var in = zip.getInputStream(entry)) {
                    Files.copy(in, file);
                }
            }
            var result = new TsukuyomiGraftResult();
            var assets = new TsukuyomiImportedAssetSet();
            assets.setOutputRootDir(directory);
            assets.setValidationContext(new AssetDeliveryValidationContext(state.baseline(), state.meks(), state.actions()));
            var program = new TsukuyomiExePatchPlan();
            program.setOutputExePath(exe);
            result.setExePatchPlan(program);
            result.setImportedAssetSet(assets);
            result.setBsdxBaseline(state.baseline());
            result.setCommonProjectileAppendPlan(state.projectiles());
            result.setCumulativeSourceBatVoiceGroupIndexToTargetIndex(state.voices());
            result.setPatchedMekaDat(state.meka());
            result.setPatchedMekaPilotDat(state.pilot());
            result.setPatchedSelectMekaMenuDat(state.menu());
            result.setPatchedMekaPilotSpm(state.pilotImages());
            result.setPatchedSelectMekaMenuMekaSpm(state.menuImages());
            return result;
        }
    }
}
