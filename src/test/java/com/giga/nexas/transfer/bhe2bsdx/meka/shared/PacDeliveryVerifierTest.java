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

    @Test void onlyTruncatedNativeDirectoriesAreRetried() throws Exception {
        Path assets = Files.createDirectory(temp.resolve("stage"));
        Files.writeString(assets.resolve("file.dat"), "test");
        Path pac = temp.resolve("stage.pacNew");
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        PacDeliveryVerifier.pack(assets, () -> {
            if (calls.incrementAndGet() == 1) {
                var invalid = java.nio.ByteBuffer.allocate(18).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                // 反相后的连续分支位在叶节点前结束，模拟目录位流提前耗尽。
                invalid.putInt(0x00434150).putInt(1).putInt(4).putShort((short) 0).putInt(2);
                Files.write(pac, invalid.array());
                return "short";
            }
            return PacUtil.pack(assets.toString(), "4", temp);
        });
        assertEquals(2, calls.get());
        var good = Files.readAllBytes(pac);
        assertThrows(IOException.class, () -> PacDeliveryVerifier.pack(assets, () -> "stale"));
        assertArrayEquals(good, Files.readAllBytes(pac));
        Files.delete(pac);
        Files.writeString(assets.resolve("file.dat"), "oops");
        calls.set(0);
        assertThrows(IOException.class, () -> PacDeliveryVerifier.pack(assets, () -> {
            calls.incrementAndGet();
            Files.write(pac, good);
            return "mismatch";
        }));
        assertEquals(1, calls.get());
    }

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
