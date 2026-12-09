package com.haochat.messaging.infrastructure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Keeps the application available when Redis is already offline during startup. */
public class ResilientRedisMessageListenerContainer extends RedisMessageListenerContainer {

    private static final Logger LOGGER = LoggerFactory.getLogger(ResilientRedisMessageListenerContainer.class);
    private final AtomicBoolean recoveryRunning = new AtomicBoolean();
    private final AtomicBoolean stopRequested = new AtomicBoolean();
    private final AtomicReference<Thread> recoveryThread = new AtomicReference<>();

    @Override
    public synchronized void start() {
        stopRequested.set(false);
        try {
            super.start();
        } catch (RuntimeException exception) {
            LOGGER.warn("Realtime Redis subscription unavailable at startup; recovery will continue error={}",
                    exception.getClass().getSimpleName());
            scheduleRecovery();
        }
    }

    @Override
    public synchronized void stop() {
        stopRecovery();
        super.stop();
    }

    @Override
    public synchronized void stop(Runnable callback) {
        stopRecovery();
        super.stop(callback);
    }

    private void stopRecovery() {
        stopRequested.set(true);
        Thread thread = recoveryThread.getAndSet(null);
        if (thread != null) {
            thread.interrupt();
        }
    }

    private void scheduleRecovery() {
        if (!recoveryRunning.compareAndSet(false, true)) return;
        Thread thread = Thread.ofVirtual().name("haochat-realtime-redis-recovery").unstarted(() -> {
            try {
                while (!stopRequested.get() && !isListening()) {
                    try {
                        Thread.sleep(2_000L);
                        synchronized (this) {
                            if (isRunning()) {
                                super.stop(() -> { });
                            }
                            if (!stopRequested.get()) {
                                super.start();
                            }
                        }
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        return;
                    } catch (RuntimeException exception) {
                        LOGGER.debug("Realtime Redis subscription recovery pending error={}",
                                exception.getClass().getSimpleName());
                    }
                }
                if (isListening()) {
                    LOGGER.info("Realtime Redis subscription recovered");
                }
            } finally {
                recoveryThread.set(null);
                recoveryRunning.set(false);
            }
        });
        recoveryThread.set(thread);
        thread.start();
    }
}
