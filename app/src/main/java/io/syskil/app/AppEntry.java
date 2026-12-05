package io.syskil.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** One installed app as shown in the picker. */
public final class AppEntry {

    public final String pkg;
    public final String label;
    public final int uid;
    public final boolean system;
    public final Drawable icon;

    AppEntry(String pkg, String label, int uid, boolean system, Drawable icon) {
        this.pkg = pkg;
        this.label = label;
        this.uid = uid;
        this.system = system;
        this.icon = icon;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AppEntry e && e.pkg.equals(pkg);
    }

    @Override
    public int hashCode() {
        return pkg.hashCode();
    }

    /**
     * Lists app packages. Syskil itself and its own process are excluded so a
     * user cannot lock themselves out of the manager.
     */
    public static List<AppEntry> load(Context ctx, boolean includeSystem) {
        PackageManager pm = ctx.getPackageManager();
        List<AppEntry> out = new ArrayList<>();
        String self = ctx.getPackageName();
        for (PackageInfo pi : pm.getInstalledPackages(0)) {
            ApplicationInfo ai = pi.applicationInfo;
            if (ai == null || ai.packageName.equals(self)) continue;
            boolean system = (ai.flags & (ApplicationInfo.FLAG_SYSTEM
                    | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            if (system && !includeSystem) continue;
            String label;
            try {
                label = pm.getApplicationLabel(ai).toString();
            } catch (Throwable t) {
                label = ai.packageName;
            }
            Drawable icon = null;
            try {
                icon = pm.getApplicationIcon(ai);
            } catch (Throwable ignored) {
            }
            out.add(new AppEntry(ai.packageName, label, ai.uid, system, icon));
        }
        Collections.sort(out, (a, b) ->
                a.label.toLowerCase(Locale.ROOT).compareTo(b.label.toLowerCase(Locale.ROOT)));
        return out;
    }

    public boolean matches(String query) {
        if (query == null || query.isEmpty()) return true;
        String q = query.toLowerCase(Locale.ROOT).trim();
        return label.toLowerCase(Locale.ROOT).contains(q)
                || pkg.toLowerCase(Locale.ROOT).contains(q);
    }
}
