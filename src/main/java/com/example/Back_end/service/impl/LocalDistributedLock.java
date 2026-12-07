package com.example.Back_end.service.impl;

import com.example.Back_end.service.DistributedLock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Service;

@Service
public class LocalDistributedLock implements DistributedLock {
    private record Owner(String token, long expiresAtMillis) {}
    private final ConcurrentHashMap<String, Owner> owners = new ConcurrentHashMap<>();

    @Override
    public Optional<Lease> tryAcquire(String jobName, Duration leaseDuration) {
        long now = System.currentTimeMillis();
        String token = UUID.randomUUID().toString();
        Owner owner = new Owner(token, now + Math.max(1, leaseDuration.toMillis()));
        AtomicBoolean acquired = new AtomicBoolean();
        owners.compute(jobName, (key, current) -> {
            if (current == null || current.expiresAtMillis() <= now) {
                acquired.set(true);
                return owner;
            }
            return current;
        });
        if (!acquired.get()) {
            return Optional.empty();
        }
        return Optional.of(() -> owners.remove(jobName, owner));
    }
}
