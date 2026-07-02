package com.ecommerce.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentToolDescriptor {
    private String name;
    private String description;
    private String provider;
    private String transport;
    private boolean enabled;
    private List<String> inputHints;
}
