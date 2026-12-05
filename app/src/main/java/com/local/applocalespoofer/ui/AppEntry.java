package com.local.applocalespoofer.ui;

import android.graphics.drawable.Drawable;

public final class AppEntry {
    public final String packageName;
    public final String label;
    public final boolean isSystemApp;
    public Drawable icon;

    public AppEntry(String packageName, String label, boolean isSystemApp) {
        this.packageName = packageName;
        this.label = label;
        this.isSystemApp = isSystemApp;
    }
}
