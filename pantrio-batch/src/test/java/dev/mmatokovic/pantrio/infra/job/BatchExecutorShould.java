package dev.mmatokovic.pantrio.infra.job;

import org.junit.jupiter.api.Test;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class BatchExecutorShould {

    @Test
    void close_waitForAlreadyAcceptedWork() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var completed = new AtomicBoolean();

        try (var executor = (SimpleAsyncTaskExecutor) BatchConfig.batchTaskExecutor(); var shutdown = Executors.newSingleThreadExecutor()) {
            executor.execute(() -> {
                entered.countDown();
                try {
                    release.await();
                    completed.set(true);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });

            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                var close = shutdown.submit(executor::close);
                await().atMost(Duration.ofSeconds(5)).until(() -> !executor.isActive());
                assertThat(close.isDone()).isFalse();
                release.countDown();
                close.get(5, TimeUnit.SECONDS);
                assertThat(completed).isTrue();
            } finally {
                release.countDown();
            }
        }
    }
}
