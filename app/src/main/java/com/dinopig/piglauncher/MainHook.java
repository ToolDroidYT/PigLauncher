package com.dinopig.piglauncher;

import java.lang.reflect.Constructor;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;
import java.util.Arrays;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

public final class MainHook extends XposedModule {

    private static final String TAG = "PigLauncher";

    static final String TARGET_PACKAGE = "com.mi.android.globallauncher";

    private static final String BUILD_CONFIG_UTILS =
            "com.miui.home.common.utils.BuildConfigUtils";

    private static final String DEVICE_CONFIGS =
            "com.miui.home.common.device.DeviceConfigs";

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!TARGET_PACKAGE.equals(param.getPackageName())) {
            return;
        }

        ClassLoader classLoader = param.getClassLoader();
        Log.i(TAG, "Initializing launcher hooks on Android API " + Build.VERSION.SDK_INT);

        SharedPreferences preferences = null;

        try {
            preferences = getRemotePreferences(FeatureKeys.GROUP);
        } catch (Exception | LinkageError error) {
            Log.w(TAG, "Remote preferences unavailable; feature switches use defaults", error);
        }

        FeatureSwitches features = new FeatureSwitches(preferences);

        Class<?> buildConfigUtilsClass = findClass(
                BUILD_CONFIG_UTILS,
                classLoader
        );

        Class<?> deviceConfigsClass = findClass(
                DEVICE_CONFIGS,
                classLoader
        );

        installSafely("Launcher identity gate", () -> {
            Method isMiuiLauncher = findMethod(buildConfigUtilsClass, "isMiuiLauncher");
            if (isMiuiLauncher != null) {
                hook(isMiuiLauncher).intercept(chain -> {
                    if (LauncherGate.isActive()) {
                        return Boolean.TRUE;
                    }
                    return chain.proceed();
                });
            }
        });

        installSafely("Default icon gate", () -> {
            Method isDefaultMiuiIcon = findMethod(deviceConfigsClass, "isDefaultMiuiIcon");
            if (isDefaultMiuiIcon != null) {
                hook(isDefaultMiuiIcon).intercept(chain -> {
                    if (features.isFolderDarkModeEnabled() && FolderDarkModeFix.isSmallFolderAppearanceActive()) {
                        return Boolean.TRUE;
                    }
                    return chain.proceed();
                });
            }
        });

        installSafely("Default folder icon gate", () -> {
            Method isUseDefaultFolderIcon = findMethod(deviceConfigsClass, "isUseDefaultFolderIcon", boolean.class);
            if (isUseDefaultFolderIcon != null) {
                hook(isUseDefaultFolderIcon).intercept(chain -> {
                    if (features.isFolderDarkModeEnabled() && FolderDarkModeFix.isSmallFolderBlurGateActive()
                            && Boolean.TRUE.equals(chain.getArg(0))) {
                        return Boolean.TRUE;
                    }
                    return chain.proceed();
                });
            }
        });

        installSafely("Folder dark mode", () -> FolderDarkModeFix.install(this, classLoader, features));
        installSafely("Advanced textures", () -> AdvancedTexturesFix.install(this, classLoader, features));
        installSafely("Folder icon size", () -> FolderAdaptIconSize.install(this, classLoader, features));
        installSafely("Predictive back", () -> PredictiveBackProgress.install(this, classLoader, features));
        installSafely("Widget animation", () -> AllWidgetAnimation.install(this, classLoader, features));
        installSafely("Hidden apps", () -> ShowAllHideApp.install(this, classLoader));
        installSafely("Hide recents clean button", () -> HideRecentsCleanButton.install(this, classLoader, features));
        installSafely("Hide status bar clock", () -> HideStatusBarClock.install(this, classLoader, features));
        Log.i(TAG, "Launcher hook initialization finished; missing members are reported above");
    }

    private static void installSafely(String feature, Runnable installer) {
        try {
            installer.run();
        } catch (Exception | LinkageError error) {
            Log.e(TAG, "Hook initialization failed: " + feature, error);
        }
    }

    static Class<?> findClass(String className, ClassLoader classLoader) {
        try {
            return Class.forName(className, false, classLoader);
        } catch (Exception | LinkageError error) {
            Log.w(TAG, "Class unavailable: " + className + " (" + error.getClass().getSimpleName() + ")");
            return null;
        }
    }

    static Method findMethod(
            Class<?> clazz,
            String methodName,
            Class<?>... parameterTypes
    ) {
        if (clazz == null) {
            return null;
        }
        try {
            return clazz.getDeclaredMethod(methodName, parameterTypes);
        } catch (Exception | LinkageError error) {
            Log.w(TAG, "Method unavailable: " + clazz.getName() + "#" + methodName
                    + Arrays.toString(parameterTypes) + " (" + error.getClass().getSimpleName() + ")");
            return null;
        }
    }

    static Constructor<?>[] findConstructors(Class<?> clazz) {
        if (clazz == null) {
            return new Constructor<?>[0];
        }
        try {
            return clazz.getDeclaredConstructors();
        } catch (Exception | LinkageError error) {
            Log.w(TAG, "Constructors unavailable: " + clazz.getName(), error);
            return new Constructor<?>[0];
        }
    }
}
