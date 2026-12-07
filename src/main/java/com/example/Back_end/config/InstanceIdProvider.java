package com.example.Back_end.config;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class InstanceIdProvider {
    private final String instanceId;

    public InstanceIdProvider(@Value("${app.instance-id:}") String configuredId) {
        this.instanceId = configuredId == null || configuredId.isBlank()
                ? UUID.randomUUID().toString()
                : configuredId.trim();
    }

    public String getInstanceId() {
        return instanceId;
    }
}
