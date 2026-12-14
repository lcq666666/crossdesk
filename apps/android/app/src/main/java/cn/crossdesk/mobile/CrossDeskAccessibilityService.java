package cn.crossdesk.mobile;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Optional accessibility service that forwards external keyboard shortcuts directly to the active
 * CrossDesk remote desktop session before the Android tablet OS intercepts Esc, Win, Alt+Tab, or
 * overview switching keys.
 */
public final class CrossDeskAccessibilityService extends AccessibilityService {
    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) info = new AccessibilityServiceInfo();
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        info.notificationTimeout = 50;
        setServiceInfo(info);
        RemoteAccessibilityCapture.INSTANCE.setServiceConnected(true);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return;
        }
        CharSequence pkg = event.getPackageName();
        if (pkg != null && !getPackageName().contentEquals(pkg)) {
            RemoteAccessibilityCapture.INSTANCE.resetTracking();
        }
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        return RemoteAccessibilityCapture.INSTANCE.onKeyEvent(event);
    }

    @Override
    public void onInterrupt() {
        RemoteAccessibilityCapture.INSTANCE.setServiceConnected(false);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        RemoteAccessibilityCapture.INSTANCE.setServiceConnected(false);
        return super.onUnbind(intent);
    }
}
