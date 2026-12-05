package com.local.applocalespoofer.core;

public final class RuleConfig {
    public final String packageName;
    public final String localeTag;
    public final boolean spoofSystem;
    public final boolean spoofResources;

    public RuleConfig(String packageName, String localeTag, boolean spoofSystem, boolean spoofResources) {
        this.packageName = packageName;
        this.localeTag = localeTag;
        this.spoofSystem = spoofSystem;
        this.spoofResources = spoofResources;
    }
}
