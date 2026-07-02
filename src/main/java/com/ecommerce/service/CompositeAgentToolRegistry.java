package com.ecommerce.service;

import com.ecommerce.model.AgentToolDescriptor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

@Service
public class CompositeAgentToolRegistry {

    private final List<AgentToolRegistry> registries;

    public CompositeAgentToolRegistry(List<AgentToolRegistry> registries) {
        this.registries = registries;
    }

    public List<AgentToolDescriptor> listTools() {
        return registries.stream()
                .flatMap(registry -> registry.listTools().stream())
                .sorted(Comparator
                        .comparing(AgentToolDescriptor::getProvider)
                        .thenComparing(AgentToolDescriptor::getName))
                .toList();
    }
}
