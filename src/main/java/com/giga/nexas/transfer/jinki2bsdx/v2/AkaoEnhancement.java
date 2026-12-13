package com.giga.nexas.transfer.jinki2bsdx.v2;

import com.giga.nexas.transfer.jinki2bsdx.v2.graft.AkaoHitEnhancement;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;

/** 从已完成索引重绑的成品生成赤緒强化版覆盖，保留原包的全部资源映射。 */
public final class AkaoEnhancement {
    private AkaoEnhancement() {}

    /**
     * 两个目录都直接对应资源根。成品中的两个名字应指向同一份动作数据，
     * 先核对两份输入与输出位置，再为两个名字发布完全相同的增量。
     */
    public static void install(Path tooruBaseline, Path output) throws IOException {
        byte[] bytes = Files.readAllBytes(tooruBaseline.resolve("Akao.waz"));
        if (!Arrays.equals(bytes, Files.readAllBytes(tooruBaseline.resolve("赤緒.waz")))) {
            throw new IOException("成品 Akao.waz 与 赤緒.waz 不一致，无法共用强化结果");
        }
        List<Path> targets = List.of(output.resolve("Akao.waz"), output.resolve("赤緒.waz"));
        for (Path target : targets) {
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new FileAlreadyExistsException(target.toString());
            }
        }
        AkaoHitEnhancement.applyToCopy(bytes);
        Files.createDirectories(output);
        for (Path target : targets) {
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
        }
    }
}
