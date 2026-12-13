package com.teng.appfreezer;

import android.graphics.drawable.Drawable;

import java.util.Locale;

/** 列表中的一个应用条目。 */
public class AppEntry {

    public final String label;
    public final String pkg;
    public final Drawable icon;
    public final boolean system;
    public final String searchKey;

    /** 是否处于冻结（禁用）状态。 */
    public boolean frozen;
    /** 是否正在执行冻结/解冻操作。 */
    public boolean pending;

    public AppEntry(String label, String pkg, Drawable icon, boolean system, boolean frozen) {
        this.label = label;
        this.pkg = pkg;
        this.icon = icon;
        this.system = system;
        this.frozen = frozen;
        this.searchKey = (label + " " + pkg).toLowerCase(Locale.ROOT);
    }

    /** 复制当前状态，供 DiffUtil 保存旧快照（旧列表不能引用可变对象）。 */
    public AppEntry copy() {
        AppEntry entry = new AppEntry(label, pkg, icon, system, frozen);
        entry.pending = pending;
        return entry;
    }
}
