package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import com.giga.nexas.util.PacUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PacDeliveryVerifierTest {
    @TempDir Path temp;

    @Test void verifiesNativeModeFourMembersWhenNoUnpackWorkspaceIsAvailable() throws Exception {
        var parent = Files.createDirectory(temp.resolve("check"));
        var source = Files.createDirectory(parent.resolve("assets"));
        var alias = Files.writeString(source.resolve("赤緒.waz"), "a".repeat(150000));
        var small = Files.writeString(source.resolve("Akao.waz"), "123");
        PacUtil.pack(source.toString(), "4", temp);
        var pac = parent.resolve("assets.pacNew");
        // 工作目录不能再创建副本或另一个原生工具目录。
        Files.writeString(parent.resolve(".nexas-tools"), "occupied");
        PacDeliveryVerifier.verify(source, pac);
        Files.writeString(small, "321");
        assertThrows(IOException.class, () -> PacDeliveryVerifier.verify(source, pac));
        Files.writeString(small, "123");
        Files.writeString(alias, "b".repeat(150000));
        assertThrows(IOException.class, () -> PacDeliveryVerifier.verify(source, pac));
        Files.writeString(alias, "a".repeat(150000));
        var extra = Files.writeString(source.resolve("extra.bin"), "added");
        assertThrows(IOException.class, () -> PacDeliveryVerifier.verify(source, pac));
        Files.delete(extra);
        Files.delete(alias);
        assertThrows(IOException.class, () -> PacDeliveryVerifier.verify(source, pac));
        Files.writeString(alias, "a".repeat(150000));
        byte[] damaged = Files.readAllBytes(pac);
        damaged[damaged.length - 1] = (byte) 0xff;
        Files.write(pac, damaged);
        assertThrows(IOException.class, () -> PacDeliveryVerifier.verify(source, pac));
    }
}
