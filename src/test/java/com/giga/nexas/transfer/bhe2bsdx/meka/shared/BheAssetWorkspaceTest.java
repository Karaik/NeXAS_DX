package com.giga.nexas.transfer.bhe2bsdx.meka.shared;

import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiGraftRequest;
import com.giga.nexas.transfer.bhe2bsdx.model.tsukuyomi.TsukuyomiImportedAssetSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BheAssetWorkspaceTest {
    @TempDir Path temp;

    @Test void onlyTheOwnedTreeIsReusedAndEveryStageSeesTheLatestBytes() throws Exception {
        var seed = Files.createDirectory(temp.resolve("seed"));
        Files.writeString(seed.resolve("actor.waz"), "original");
        Files.writeString(seed.resolve("image.png"), "image");
        Files.writeString(seed.resolve("ignore.exe"), "not an asset");
        var request = new TsukuyomiGraftRequest();
        request.setJinkiGeneratedAssetDir(seed);
        request.setWorkspace(BheAssetWorkspace.create(temp.resolve("chain")));
        var first = new TsukuyomiImportedAssetSet();
        Path shared = BheAssetWorkspace.prepare(request, first, temp.resolve("stage1"));
        assertFalse(Files.exists(shared.resolve("ignore.exe")));
        Files.writeString(shared.resolve("actor.waz"), "edited");
        Files.writeString(shared.resolve("voice.ogg"), "audio");
        request.setJinkiGeneratedAssetDir(shared);
        var next = new TsukuyomiImportedAssetSet();
        assertSame(first.getOutputRootDir(), shared);
        assertEquals(shared, BheAssetWorkspace.prepare(request, next, temp.resolve("stage2")));
        assertEquals(List.of(shared.resolve("voice.ogg")), next.getCopiedAudioFiles());
        assertEquals(List.of(shared.resolve("image.png")), next.getCopiedImageFiles());
        assertEquals(List.of(shared.resolve("actor.waz")), next.getGeneratedWazFiles());
        assertEquals("edited", Files.readString(shared.resolve("actor.waz")));
        assertEquals("original", Files.readString(seed.resolve("actor.waz")));
        assertFalse(Files.exists(temp.resolve("stage2")));
        request.setJinkiGeneratedAssetDir(seed);
        assertThrows(IOException.class, () -> BheAssetWorkspace.prepare(request, next, temp.resolve("other")));
        assertThrows(IOException.class, () -> BheAssetWorkspace.create(seed));
    }

    @Test void standaloneOutputRemainsAnIndependentCopy() throws Exception {
        var source = Files.createDirectory(temp.resolve("seed"));
        var image = Files.writeString(source.resolve("a.png"), "image");
        var request = new TsukuyomiGraftRequest();
        request.setJinkiGeneratedAssetDir(source);
        var assets = new TsukuyomiImportedAssetSet();
        var copy = BheAssetWorkspace.prepare(request, assets, temp.resolve("copy"));
        assertEquals(temp.resolve("copy"), copy);
        Files.writeString(copy.resolve("a.png"), "new");
        assertEquals("image", Files.readString(image));
    }
}
