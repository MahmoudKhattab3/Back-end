package com.example.Back_end.service;

import java.time.Duration;
import java.util.Optional;

public interface DistributedLock {
    Optional<Lease> tryAcquire(String jobName, Duration leaseDuration);

    interface Lease extends AutoCloseable {
        @Override
        void close();
    }
}
