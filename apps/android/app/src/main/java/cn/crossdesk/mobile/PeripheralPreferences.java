package cn.crossdesk.mobile;

import android.content.SharedPreferences;

/** Persists peripheral tuning, auto-keyboard, and Windows auto-unlock preferences. */
final class PeripheralPreferences {
    static final String WHEEL_SENSITIVITY = "wheelSensitivity";
    static final String NATURAL_SCROLL = "naturalScroll";
    static final String DIRECT_PHYSICAL_KEYBOARD = "directPhysicalKeyboard";
    static final String SIDE_SPECIFIC_MODIFIERS = "sideSpecificModifiers";
    static final String AUTO_POPUP_KEYBOARD = "autoPopupKeyboard";
    static final String AUTO_UNLOCK_WINDOWS = "autoUnlockWindows";

    static float wheelSensitivity(SharedPreferences prefs) {
        return prefs == null ? 1.0f : Math.max(0.25f, Math.min(3.0f, prefs.getFloat(WHEEL_SENSITIVITY, 1.0f)));
    }

    static void setWheelSensitivity(SharedPreferences prefs, float value) {
        if (prefs != null) prefs.edit().putFloat(WHEEL_SENSITIVITY, Math.max(0.25f, Math.min(3.0f, value))).apply();
    }

    static boolean naturalScroll(SharedPreferences prefs) {
        return prefs != null && prefs.getBoolean(NATURAL_SCROLL, false);
    }

    static void setNaturalScroll(SharedPreferences prefs, boolean enabled) {
        if (prefs != null) prefs.edit().putBoolean(NATURAL_SCROLL, enabled).apply();
    }

    static boolean directPhysicalKeyboard(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(DIRECT_PHYSICAL_KEYBOARD, true);
    }

    static void setDirectPhysicalKeyboard(SharedPreferences prefs, boolean enabled) {
        if (prefs != null) prefs.edit().putBoolean(DIRECT_PHYSICAL_KEYBOARD, enabled).apply();
    }

    static boolean sideSpecificModifiers(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(SIDE_SPECIFIC_MODIFIERS, true);
    }

    static void setSideSpecificModifiers(SharedPreferences prefs, boolean enabled) {
        if (prefs != null) prefs.edit().putBoolean(SIDE_SPECIFIC_MODIFIERS, enabled).apply();
    }

    static boolean autoPopupKeyboard(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(AUTO_POPUP_KEYBOARD, true);
    }

    static void setAutoPopupKeyboard(SharedPreferences prefs, boolean enabled) {
        if (prefs != null) prefs.edit().putBoolean(AUTO_POPUP_KEYBOARD, enabled).apply();
    }

    static boolean autoUnlockWindows(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(AUTO_UNLOCK_WINDOWS, true);
    }

    static void setAutoUnlockWindows(SharedPreferences prefs, boolean enabled) {
        if (prefs != null) prefs.edit().putBoolean(AUTO_UNLOCK_WINDOWS, enabled).apply();
    }
}
