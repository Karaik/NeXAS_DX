package com.giga.nexas.transfer.pipeline.build;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** 清单仍按路径稳定排序。工作线程只读文件，主线程按提交顺序回填 SHA-256。 */
final class InventoryDigests implements AutoCloseable {
    private static final int READERS = 4;
    private static final int QUEUE_LIMIT = READERS * 8;
    private final ExecutorService pool = Executors.newFixedThreadPool(READERS);
    private final ThreadLocal<byte[]> buffer = ThreadLocal.withInitial(() -> new byte[1024 * 1024]);
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private record Pending(Map<String, String> row, Future<String> hash) {}

    void add(Path file, Map<String, String> row) throws IOException {
        if (pending.size() >= QUEUE_LIMIT) finishOne();
        pending.addLast(new Pending(row, pool.submit(() -> {
            // 校验紧邻读取，避免排队期间路径被重定向。
            ManagedPlayableBuild.noAliases(file);
            return ManagedPlayableBuild.sha256(file, buffer.get());
        })));
    }

    private void finishOne() throws IOException {
        var job = pending.removeFirst();
        try {
            job.row().put("sha256", job.hash().get());
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException io) throw io;
            throw new IOException("读取构建清单失败", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("构建清单已中断", e);
        }
    }

    @Override public void close() throws IOException {
        try {
            while (!pending.isEmpty()) finishOne();
        } finally {
            pool.shutdownNow();
            // 回收旧目录之前必须确认读者全部退出，异常路径也一样。
            boolean interrupted = Thread.interrupted();
            while (!pool.isTerminated()) {
                try {
                    pool.awaitTermination(1, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (interrupted) Thread.currentThread().interrupt();
        }
    }
}
