package com.homecare.core.spi;

import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

@Component
public class ModuleRegistry {
    private final List<ModuleInfo> modules;

    public ModuleRegistry(List<HomeCareModuleDescriptor> descriptors) {
        modules = descriptors.stream()
                .sorted(Comparator.comparing(HomeCareModuleDescriptor::id))
                .map(d -> new ModuleInfo(d.id(), d.name(), d.owner(), d.branch(), d.apiPrefix(), d.mode(), d.summary()))
                .toList();
    }

    public List<ModuleInfo> modules() {
        return modules;
    }

    public record ModuleInfo(String id, String name, String owner, String branch,
                             String apiPrefix, String mode, String summary) {}
}
