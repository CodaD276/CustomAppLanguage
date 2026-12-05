package com.local.applocalespoofer.core;

public final class ModuleStatus {
    private ModuleStatus() {}

    /**
     * Hooked by LocaleSpoofHook inside our own process to return true when LSPosed is active.
     */
    public static boolean isSelfHookActive() {
        return false;
    }
}
