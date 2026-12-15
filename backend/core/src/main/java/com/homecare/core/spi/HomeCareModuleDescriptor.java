package com.homecare.core.spi;

public interface HomeCareModuleDescriptor {
    String id();
    String name();
    String owner();
    String branch();
    String apiPrefix();
    String mode();
    String summary();
}
