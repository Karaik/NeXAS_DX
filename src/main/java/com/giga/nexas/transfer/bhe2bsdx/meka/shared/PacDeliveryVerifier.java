package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import com.giga.nexas.util.PacUtil;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

/** 模式 4 逐项解压比对，其他模式仍通过原生工具解包验证。 */
public final class PacDeliveryVerifier {
    private PacDeliveryVerifier() { }

    @FunctionalInterface
    interface Producer { String run() throws IOException; }

    public static String pack(Path source, String mode) throws IOException {
        return pack(source, () -> PacUtil.pack(source.toString(), mode, source.getParent()));
    }

    static String pack(Path source, Producer producer) throws IOException {
        Path fresh = source.resolveSibling(source.getFileName() + ".pacNew");
        for (int attempt = 1; ; attempt++) {
            if (Files.exists(fresh, LinkOption.NOFOLLOW_LINKS)) throw new IOException("拒绝复用旧 pacNew: " + fresh);
            String log = producer.run();
            if (!Files.isRegularFile(fresh, LinkOption.NOFOLLOW_LINKS)) throw new IOException("未生成 pacNew: " + fresh);
            try {
                verify(source, fresh);
                return log;
            } catch (Mode4Archive.TruncatedDirectory truncated) {
                // 同一批文件重复调用 NexasPack 时偶发目录位流提前结束。只重做本次新产生的临时包。
                // 名称、成员长度、解压内容或来源文件不同均直接失败。
                if (attempt >= 3) throw truncated;
                System.err.println("NexasPack 目录截断，重新封包并完整验证: " + fresh);
                Files.delete(fresh);
            }
        }
    }

    public static void verify(Path source, Path pac) throws IOException {
        if (Mode4Archive.verifyIfSupported(source, pac)) return;
        Path workspace = Files.createTempDirectory(source.toAbsolutePath().normalize().getParent(), ".pac-verification-");
        try {
            Path copy = workspace.resolve("delivery.pac");
            Files.copy(pac, copy);
            PacUtil.unpack(copy.toString(), workspace.getParent());
            Path unpacked = workspace.resolve("delivery");
            if (!Files.isDirectory(unpacked)) throw new IllegalStateException("PAC 解包未生成目录: " + unpacked);
            Map<String, String> expected = manifest(source), actual = manifest(unpacked);
            if (!expected.equals(actual)) {
                throw new IllegalStateException("PAC 路径/内容与最终输出不一致; expected=" + expected.keySet() + "; actual=" + actual.keySet());
            }
        } finally {
            // 仅清理本函数创建、位于本次输出父目录内的唯一临时目录。
            try (var paths = Files.walk(workspace)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static Map<String, String> manifest(Path root) throws IOException {
        Map<String, String> result = new TreeMap<>();
        try (var paths = Files.walk(root)) {
            for (Path path : paths.filter(Files::isRegularFile).sorted().toList()) {
                String relative = root.relativize(path).toString().replace('\\', '/');
                try {
                    MessageDigest digest = MessageDigest.getInstance("SHA-256");
                    try (var input = Files.newInputStream(path)) {
                        byte[] buffer = new byte[64 * 1024];
                        for (int count; (count = input.read(buffer)) >= 0;) if (count > 0) digest.update(buffer, 0, count);
                    }
                    result.put(relative, HexFormat.of().formatHex(digest.digest()));
                } catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 不可用", e); }
            }
        }
        return result;
    }
}
