package io.mcsprivacy.hook;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

import org.json.JSONObject;

public class McsPrivacyModule extends XposedModule {
    private static final String TAG = "MCSPrivacyHook";
    private static final String TARGET = "com.heytap.mcs";
    private static final String MARKER = "/data/user_de/0/com.heytap.mcs/.mcs_privacy_hook";

    private String processName = "unknown";
    private boolean hooksInstalled = false;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        processName = param.getProcessName();
        log(Log.INFO, TAG, "onModuleLoaded proc=" + processName);
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        if (!TARGET.equals(param.getPackageName())) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            log(Log.INFO, TAG, "onPackageLoaded pkg=" + param.getPackageName() + " proc=" + processName);
            installHooks(param.getDefaultClassLoader());
        }
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!TARGET.equals(param.getPackageName())) {
            return;
        }
        log(Log.INFO, TAG, "onPackageReady pkg=" + param.getPackageName() + " proc=" + processName);
        installHooks(param.getClassLoader());
    }

    private synchronized void installHooks(ClassLoader cl) {
        if (hooksInstalled) {
            return;
        }
        boolean trackOk = hookTrackApi(cl);
        boolean serviceOk = hookObusService(cl, "com.heytap.mcs.biz.statistics.agent.OBusTrackApiService", true);
        boolean proxyOk = hookObusService(cl, "com.heytap.mcs.biz.statistics.agent.OBusTrackProxyApiService", false);
        if (trackOk && serviceOk && proxyOk) {
            hooksInstalled = true;
            writeMarker();
        } else {
            log(Log.ERROR, TAG, "incomplete hooks; marker not written");
        }
    }

    private boolean hookTrackApi(ClassLoader cl) {
        try {
            Class<?> trackApi = Class.forName("com.oplus.nearx.track.TrackApi", false, cl);
            Class<?> trackApiC = Class.forName("com.oplus.nearx.track.TrackApi$c", false, cl);
            Class<?> trackApiD = Class.forName("com.oplus.nearx.track.TrackApi$d", false, cl);
            hookVoid(trackApi.getDeclaredMethod("X", Application.class, trackApiC));
            hookVoid(trackApi.getDeclaredMethod("e0", String.class, String.class, JSONObject.class, trackApiD));
            hookVoid(trackApi.getDeclaredMethod("a0", String.class, String.class, trackApiD));
            log(Log.INFO, TAG, "TrackApi hooks installed");
            return true;
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "TrackApi hook failed", t);
            return false;
        }
    }

    private boolean hookObusService(ClassLoader cl, String className, boolean hookInit) {
        try {
            Class<?> cls = Class.forName(className, false, cl);
            hookVoid(cls.getDeclaredMethod("trackInsert", Context.class, JSONObject.class, String.class, String.class, boolean.class));
            hookVoid(cls.getDeclaredMethod("flush", Context.class, int.class));
            if (hookInit) {
                hookVoid(cls.getDeclaredMethod("initStaticEngine", Context.class, boolean.class));
            }
            log(Log.INFO, TAG, "hooked " + className);
            return true;
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "hook failed " + className, t);
            return false;
        }
    }

    private void hookVoid(Method method) {
        hook(method).intercept(chain -> null);
    }

    private void writeMarker() {
        try {
            String bootId = readSmallFile("/proc/sys/kernel/random/boot_id").trim();
            String content = "OK " + bootId + " " + System.currentTimeMillis() + "\n";
            File marker = new File(MARKER);
            File parent = marker.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            FileOutputStream out = new FileOutputStream(marker, false);
            try {
                out.write(content.getBytes("UTF-8"));
            } finally {
                out.close();
            }
            log(Log.INFO, TAG, "marker " + content.trim());
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "marker write failed", t);
        }
    }

    private static String readSmallFile(String path) throws Exception {
        FileInputStream in = new FileInputStream(path);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[128];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }
}
