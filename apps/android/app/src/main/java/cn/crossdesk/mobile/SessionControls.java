package cn.crossdesk.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.function.IntConsumer;
import static cn.crossdesk.mobile.MobileUi.*;

/**
 * UU-Remote inspired right-edge vertical dock + dark translucent slide-out drawer,
 * sharing the docked keyboard, virtual mouse bar, waiting overlay, and privacy notice.
 */
@android.annotation.SuppressLint("ViewConstructor")
final class SessionControls extends FrameLayout {
    interface Actions {
        void disconnect(); void display(); void clipboard(); void key(int code);
        void chord(int code, int[] modifiers); void shortcut(int code); void text(String value); void mute(); void mouse();
        /** Toggles the virtual mouse bar and saves the choice for later sessions. */
        void virtualMouse();
        boolean autoRotate();
        void setAutoRotate(boolean enabled);
        default boolean layoutTextEnabled() { return false; }
        default boolean textEdit(int deletions, String value) { return false; }
        void videoSettings(int field, int value);
        void retryVideoSettings();
        default void displayResolution(RemoteDisplayResolutions.Mode mode) { }
        void sendFile(); void saveFile(File file); void secureAttention();
        default void releasePhysicalKeys() { }
        default void toggleMicrophone() { }
        default void togglePrivacy() { }
        default void enterPictureInPicture() { }
        default void showDesktop() { }
        default void showAllWindows() { }
        default void openTerminal() { }
        default void runSystemShortcut(String actionId) { }
        default float wheelSensitivity() { return 1.0f; }
        default void setWheelSensitivity(float value) { }
        default float pointerSensitivity() { return 1.0f; }
        default void setPointerSensitivity(float value) { }
        default boolean naturalScroll() { return false; }
        default void setNaturalScroll(boolean enabled) { }
        default boolean captureHardwareMouse() { return true; }
        default void setCaptureHardwareMouse(boolean enabled) { }
        default void menuOpenChanged(boolean open) { }
        default boolean directPhysicalKeyboard() { return true; }
        default void setDirectPhysicalKeyboard(boolean enabled) { }
        default boolean sideSpecificModifiers() { return true; }
        default void setSideSpecificModifiers(boolean enabled) { }
        default boolean autoPopupKeyboard() { return true; }
        default void setAutoPopupKeyboard(boolean enabled) { }
        default boolean autoUnlockWindows() { return true; }
        default void setAutoUnlockWindows(boolean enabled) { }
        default String windowsUnlockSummary() { return ""; }
        default boolean hasSavedWindowsUnlock() { return false; }
        default void configureWindowsUnlock() { }
        default void forgetWindowsUnlock() { }
        default boolean hasPendingWindowsUnlock() { return false; }
        default boolean rightCtrlAsWin() { return false; }
        default void setRightCtrlAsWin(boolean enabled) { }
        default boolean altCapsAsAltTab() { return false; }
        default void setAltCapsAsAltTab(boolean enabled) { }
        default boolean mouseBarFollowsPointer() { return false; }
        default void setMouseBarFollowsPointer(boolean enabled) { }
        default boolean fixedPicture() { return true; }
        default void setFixedPicture(boolean enabled) { }
        default void keyboardOpenChanged(boolean open) { }
        default boolean supportsMicrophone() { return false; }
        default boolean microphoneSharing() { return false; }
        default boolean microphonePending() { return false; }
        default boolean autoMicrophone() { return false; }
        default void setAutoMicrophone(boolean enabled) { }
        default boolean accessibilityCapture() { return false; }
        default void setAccessibilityCapture(boolean enabled) { }
        default boolean accessibilityServiceEnabled() { return false; }
        default void openAccessibilitySettings() { }
        default boolean accessibilitySwitchRemap() { return true; }
        default void setAccessibilitySwitchRemap(boolean enabled) { }
    }

    private final MobileUi ui;
    private final Actions actions;
    private final LinearLayout dock;
    private final FrameLayout dockHandle;
    private boolean dockCollapsed;
    private final LinearLayout waiting;
    private View shield;
    private LinearLayout menu;
    private final RemoteKeyboard keyboard;
    private final IntConsumer keyboardInsetChanged;
    private VirtualMouseBar mouseBar;
    private boolean mouseVisible = true, pictureInPicture;
    private ScrollView menuScroll;
    private final ViewTreeObserver.OnGlobalLayoutListener legacyKeyboardLayout = this::legacyKeyboardLayout;

    private void legacyKeyboardLayout() {
        if (android.os.Build.VERSION.SDK_INT >= 30) return;
        android.graphics.Rect visible = new android.graphics.Rect();
        getWindowVisibleDisplayFrame(visible);
        int height = Math.max(0, getRootView().getHeight() - visible.bottom);
        keyboardInsets(height, height > ui.dp(80), 0);
    }

    private TextView videoFeedback, resolutionButton, resolutionFeedback;
    private TextView trafficSummaryValue, peripheralDiagLabel;
    private String lastPeripheralDiag = L10n.tr("等待外设输入…");
    private RemoteDisplayResolutions resolutions = new RemoteDisplayResolutions();
    private int resolutionDisplay;
    private android.app.AlertDialog resolutionDialog;
    private RemotePrivacyScreen privacy = new RemotePrivacyScreen();
    private final LinearLayout privacyNotice;
    private final TextView privacyNoticeText;
    private TextView viewOnlyNotice;
    private int videoBottom;
    private View privacyButton;
    private MobileUi.Icon privacyIcon;
    private TextView privacyFeedback, privacyCaption;
    private TextView windowsUnlockSummaryLabel, windowsUnlockConfigButton, windowsUnlockForgetButton;
    private TextView sendLabel, receiveLabel, transferButton;
    private SessionFileList fileList;
    private String menuPage = "controls";
    private RemoteNetworkStatistics.Snapshot network = new RemoteNetworkStatistics().snapshot(0);
    private RemoteVideoSettings settings = new RemoteVideoSettings(1);
    private final java.util.List<SettingRow> settingRows = new java.util.ArrayList<>();
    private TextView[][] trafficCells;
    private LinearLayout[] trafficRows;
    private static final int CONNECTION_MODE = 4, LOCAL_ENDPOINT = 5, REMOTE_ENDPOINT = 6, ENCRYPTION = 7;
    private TextView[] networkDetails;
    private boolean endpointsExpanded;
    private View encryptionLock, encryptionOpen;
    private boolean muted, relative = true, secureAttentionVisible;

    private GradientDrawable sessionStatusBackground() {
        return ui.background(0xB0202024, 14);
    }

    SessionControls(Context context, MobileUi ui, IntConsumer keyboardInsetChanged, Actions actions) {
        super(context);
        this.ui = ui;
        this.actions = actions;
        this.keyboardInsetChanged = keyboardInsetChanged;

        keyboard = new RemoteKeyboard(context, ui, actions, () -> {
            requestLayout();
            positionMouse();
            notifyKeyboardChanged();
        });
        addView(keyboard, new LayoutParams(-1, ui.dp(44), Gravity.BOTTOM));

        waiting = ui.column();
        waiting.setMinimumWidth(ui.dp(200));
        waiting.setGravity(Gravity.CENTER);
        waiting.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20));
        waiting.setBackground(sessionStatusBackground());
        ProgressBar progress = new ProgressBar(context);
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        waiting.addView(progress, ui.size(28, 28));
        ui.gap(waiting, 12);
        TextView message = ui.text(L10n.tr("等待远端画面…"), 14, false);
        message.setTextColor(Color.WHITE);
        message.setGravity(Gravity.CENTER);
        waiting.addView(message);
        addView(waiting, new LayoutParams(-2, -2, Gravity.CENTER));
        privacyNotice = ui.row();
        GradientDrawable noticeBackground = ui.background(0xF224262B, 14);
        noticeBackground.setStroke(ui.dp(1), 0xFF46494F);
        privacyNotice.setBackground(noticeBackground);
        privacyNotice.setPadding(ui.dp(14), 0, 0, 0);
        privacyNotice.setClickable(true);
        privacyNotice.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        privacyNoticeText = ui.text("", 14, false);
        privacyNotice.addView(ui.icon("eye", 0xFFFFC56D), ui.size(20, 20));
        privacyNoticeText.setTextColor(Color.WHITE);
        privacyNoticeText.setPadding(ui.dp(10), ui.dp(9), 0, ui.dp(9));
        privacyNoticeText.setMaxWidth(ui.dp(420));
        privacyNoticeText.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        privacyNotice.addView(privacyNoticeText, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton dismissNotice = new ImageButton(context, null, android.R.attr.borderlessButtonStyle);
        dismissNotice.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
        dismissNotice.setColorFilter(0xFFD4D6DA);
        dismissNotice.setScaleType(ImageView.ScaleType.FIT_CENTER);
        dismissNotice.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        dismissNotice.setContentDescription(L10n.tr("知道了"));
        dismissNotice.setOnClickListener(v -> privacyNotice.setVisibility(GONE));
        privacyNotice.addView(dismissNotice, ui.size(48, 48));
        LayoutParams noticeLayout = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        noticeLayout.setMargins(ui.dp(12), 0, ui.dp(12), 0);
        privacyNotice.setVisibility(GONE);
        addView(privacyNotice, noticeLayout);
        // Right-edge UU-style persistent vertical dock bar
        dock = ui.column();
        dock.setGravity(Gravity.CENTER_HORIZONTAL);
        dock.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8));
        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setColor(DARK_DOCK);
        float r = ui.dp(14);
        dockBg.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r});
        dockBg.setStroke(ui.dp(1), DARK_LINE);
        dock.setBackground(dockBg);
        dock.setElevation(ui.dp(8));

        dock.addView(dockItem("sliders", L10n.tr("操作"), () -> {
            if (menu == null) openMenu("controls"); else closeMenu();
        }));
        dock.addView(dockItem("keyboard", L10n.tr("键盘"), () -> {
            if (menu != null) closeMenu();
            toggleKeyboard();
        }));
        dock.addView(dockItem("desktop", L10n.tr("显示桌面"), actions::showDesktop));
        dock.addView(dockItem("windows_overview", L10n.tr("展示所有窗口"), actions::showAllWindows));

        TextView collapseBtn = ui.text("›", 15, true);
        collapseBtn.setTextColor(DARK_MUTED);
        collapseBtn.setGravity(Gravity.CENTER);
        collapseBtn.setPadding(0, ui.dp(4), 0, ui.dp(2));
        collapseBtn.setContentDescription(L10n.tr("收起侧边栏"));
        collapseBtn.setOnClickListener(v -> setDockCollapsed(true));
        dock.addView(collapseBtn, ui.size(44, 28));
        addView(dock, new LayoutParams(ui.dp(56), -2, Gravity.END | Gravity.CENTER_VERTICAL));

        // Slim handle shown when right dock is collapsed
        dockHandle = new FrameLayout(context);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(DARK_DOCK);
        float hr = ui.dp(10);
        handleBg.setCornerRadii(new float[]{hr, hr, 0, 0, 0, 0, hr, hr});
        handleBg.setStroke(ui.dp(1), DARK_LINE);
        dockHandle.setBackground(handleBg);
        dockHandle.setElevation(ui.dp(7));
        TextView expandArrow = ui.text("‹", 16, true);
        expandArrow.setTextColor(Color.WHITE);
        expandArrow.setGravity(Gravity.CENTER);
        dockHandle.addView(expandArrow, new LayoutParams(-1, -1));
        dockHandle.setContentDescription(L10n.tr("展开侧边栏"));
        dockHandle.setOnClickListener(v -> setDockCollapsed(false));
        dockHandle.setVisibility(GONE);
        addView(dockHandle, new LayoutParams(ui.dp(22), ui.dp(64), Gravity.END | Gravity.CENTER_VERTICAL));
    }

    private View dockItem(String iconName, String label, Runnable onClick) {
        LinearLayout box = ui.column();
        box.setGravity(Gravity.CENTER);
        box.setPadding(ui.dp(2), ui.dp(7), ui.dp(2), ui.dp(7));
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(label);
        box.addView(ui.icon(iconName, Color.WHITE), ui.size(20, 20));
        ui.gap(box, 3);
        TextView text = ui.text(label, 9, false);
        text.setTextColor(0xFFE5E7EB);
        text.setGravity(Gravity.CENTER);
        text.setMaxLines(2);
        text.setAutoSizeTextTypeUniformWithConfiguration(7, 9, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        box.addView(text, ui.size(-1, -2));
        box.setOnClickListener(v -> onClick.run());
        return box;
    }

    private void setDockCollapsed(boolean collapsed) {
        dockCollapsed = collapsed;
        if (collapsed && menu != null) closeMenu();
        updateDockVisibility();
        positionMouse();
    }

    private void updateDockVisibility() {
        boolean visible = !pictureInPicture;
        dock.setVisibility(visible && !dockCollapsed ? VISIBLE : GONE);
        dockHandle.setVisibility(visible && dockCollapsed ? VISIBLE : GONE);
    }

    void setPeripheralDiagnostic(String message) {
        if (message == null || message.isEmpty()) return;
        lastPeripheralDiag = message;
        if (peripheralDiagLabel != null) peripheralDiagLabel.setText(message);
    }

    void setRelative(boolean value) {
        relative = value;
        if (menu != null && menuPage.equals("controls")) openMenu("controls");
    }

    void setHostPlatform(String platform) {
        keyboard.setPlatform(platform);
        boolean visible = "windows".equals(platform);
        if (secureAttentionVisible == visible) return;
        secureAttentionVisible = visible;
        if (menu != null && (menuPage.equals("controls") || menuPage.equals("security"))) openMenu(menuPage);
    }

    private NativeSession gameSession;
    private RemoteVideoView gameVideo;
    private GamePadView gamePad;
    private boolean gameActive;
    private static final int EDIT_GAME_CONTROLS = 14;
    private static final int PIN_POINTER = 16;
    private static final int INVERT_WHEEL = 17;
    boolean gameModeActive() { return gameActive; }
    boolean toggleGameMouse() {
        return gameActive && gamePad.toggleGameMouse();
    }
    private boolean acceptsGameInput() {
        return gameActive && !pictureInPicture && !keyboard.isOpen()
                && menu == null && waiting.getVisibility() == GONE;
    }
    private SharedPreferences inputDefaults;

    boolean isGameActive() { return gameActive; }
    boolean isKeyboardOpen() { return keyboard.isOpen(); }

    void openKeyboardIfClosed() {
        if (!keyboard.isOpen()) {
            if (menu != null) closeMenu();
            keyboard.bringToFront();
            keyboard.open();
        }
    }

    void attachGamePad(NativeSession session, RemoteVideoView video, SharedPreferences defaults) {
        gameSession = session;
        gameVideo = video;
        inputDefaults = defaults;
        if (!session.isViewOnly() && defaults.getBoolean("gameMode", false)) setGameActive(true);
        refreshTouchCapability();
        video.setStreamFrameRate(settings.applied.frameRate);
    }

    private void toggleNativeTouch() {
        inputDefaults.edit().putBoolean("nativeTouch", !gameVideo.nativeTouchEnabled()).apply();
        refreshTouchCapability();
    }

    void refreshTouchCapability() {
        if (gameVideo == null) return;
        gameVideo.setNativeTouch(!gameSession.isViewOnly() && inputDefaults.getBoolean("nativeTouch", false));
        positionMouse();
        if (menu != null && menuPage.equals("controls")) openMenu("controls");
    }
    void showViewOnlyNotice() {
        hideViewOnlyNotice();
        TextView notice = ui.text(L10n.tr("当前处于仅观看模式"), 20, false);
        notice.setGravity(Gravity.CENTER);
        notice.setTextColor(Color.WHITE);
        notice.setBackground(sessionStatusBackground());
        notice.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12));
        LayoutParams layout = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        layout.setMargins(ui.dp(16), ui.dp(64), ui.dp(16), 0);
        addView(notice, layout);
        viewOnlyNotice = notice;
        notice.postDelayed(this::hideViewOnlyNotice, 3000);
    }

    private void hideViewOnlyNotice() {
        if (viewOnlyNotice == null) return;
        removeView(viewOnlyNotice);
        viewOnlyNotice = null;
    }
    private void toggleViewOnly() {
        if (gameSession == null) return;
        boolean enable = !gameSession.isViewOnly();
        actions.releasePhysicalKeys();
        if (enable) closeMenu();
        closeKeyboard();
        cancelMouseInput();
        gameSession.setViewOnly(enable);
        if (!enable) hideViewOnlyNotice();
        gameVideo.updateGestureExclusion();
        setGameActive(!enable && inputDefaults.getBoolean("gameMode", false));
        refreshTouchCapability();
    }

    private void toggleGame() {
        closeKeyboard();
        cancelMouseInput();
        setGameActive(!gameActive);
        inputDefaults.edit().putBoolean("gameMode", gameActive).apply();
        refreshTouchCapability();
    }

    private void setGameActive(boolean active) {
        if (active != gameActive) actions.releasePhysicalKeys();
        gameActive = active;
        gameVideo.setGameMode(gameActive);
        if (gamePad == null) {
            gamePad = new GamePadView(getContext(), gameSession, gameVideo, this::acceptsGameInput);
            addView(gamePad, 0, new LayoutParams(-1, -1));
        }
        if (!active) gamePad.setEditing(false);
        gamePad.setVisibility(gameActive && waiting.getVisibility() == GONE ? VISIBLE : GONE);
    }

    void attachMouseBar(FrameLayout safeArea, int controlsIndex, VirtualMouseBar bar) {
        mouseBar = bar;
        safeArea.addView(bar, controlsIndex, new FrameLayout.LayoutParams(
                ui.dp(VirtualMouseBar.WIDTH_DP), ui.dp(VirtualMouseBar.HEIGHT_DP), Gravity.TOP | Gravity.LEFT));
        drag(bar.dragHandle, bar);
        bar.setVisibility(GONE);
    }

    void cancelMouseInput() {
        if (gameVideo != null) gameVideo.releaseMouse();
        if (mouseBar != null) mouseBar.cancelInput();
        if (gameActive && gamePad != null) gamePad.release();
    }

    void setPictureInPicture(boolean value) {
        pictureInPicture = value;
        if (value) {
            cancelMouseInput();
            closeMenu();
            closeKeyboard();
        }
        setVisibility(value ? GONE : VISIBLE);
        updateDockVisibility();
        positionMouse();
    }

    private void toggleMouse() {
        cancelMouseInput();
        actions.virtualMouse();
        if (menu != null && menuPage.equals("controls")) openMenu("controls");
    }

    void setVirtualMouseVisible(boolean value) {
        if (mouseVisible == value) return;
        mouseVisible = value;
        positionMouse();
        if (menu != null && menuPage.equals("controls")) openMenu("controls");
    }

    private void positionMouse() {
        if (mouseBar == null) return;
        boolean visible = gameSession != null && !gameSession.isViewOnly() &&
                VirtualMousePreference.shown(mouseVisible, gameActive, pictureInPicture, waiting.getVisibility() != GONE);
        if (!visible) {
            if (mouseBar.getVisibility() == VISIBLE) cancelMouseInput();
            mouseBar.setVisibility(GONE);
            if (gameVideo != null) gameVideo.positionMouseBar(null, 0, 0);
            return;
        }
        float height = ui.dp(gameVideo.mouseBarHeightDp());
        float maxY = getHeight() - height - ui.dp(8);
        int rightReserve = dockCollapsed ? ui.dp(28) : ui.dp(64);
        if (gameVideo != null) {
            gameVideo.positionMouseBar(mouseBar, Math.max(0, getWidth() - ui.dp(VirtualMouseBar.WIDTH_DP) - rightReserve), maxY);
        }
        mouseBar.setVisibility(menu == null ? VISIBLE : INVISIBLE);
    }

    void refreshMicrophone() {
        if (menu != null && (menuPage.equals("controls") || menuPage.equals("peripherals"))) openMenu(menuPage);
    }

    void refreshPeripheralsPage() {
        if (menu != null && (menuPage.equals("controls") || menuPage.equals("peripherals"))) openMenu(menuPage);
    }

    void setMuted(boolean value) {
        muted = value;
        if (menu != null && menuPage.equals("controls")) openMenu("controls");
    }
    boolean acceptsTouchpadScroll() { return menu == null && waiting.getVisibility() == GONE; }

    boolean acceptsRemappedMouseButton() {
        return acceptsTouchpadScroll() && !keyboard.isOpen() && (!gameActive || gameVideo.gameMouseCaptured());
    }

    boolean menuOpen() { return menu != null; }
    private void notifyKeyboardChanged() {
        actions.keyboardOpenChanged(keyboard.isOpen());
    }

    void dismissPanelOnBack() {
        if (menuOpen()) {
            if (!"controls".equals(menuPage)) openMenu("controls");
            else closeMenu();
        } else if (gameActive && gameVideo != null && gameVideo.gameMouseCaptured()) {
            gameVideo.releaseMouse();
        } else {
            closeKeyboard();
        }
    }

    void videoSize(int width, int height) {
        waiting.setVisibility(GONE);
        if (gameActive && gamePad != null) gamePad.setVisibility(VISIBLE);
        positionMouse();
    }

    void resetVideoStatistics() {
        statistics(new RemoteNetworkStatistics.Snapshot(
                network.report, 0, 0, 0, Double.NaN, network.rtt, network.remoteEncoder, network.localDecoder,
                network.host, network.captureMethod, network.totalBytes));
    }

    void statistics(RemoteNetworkStatistics.Snapshot value) {
        network = value;
        if (trafficSummaryValue != null) {
            String rttText = Double.isFinite(network.rtt) && network.rtt >= 0 ? " · " + Math.round(network.rtt) + "ms" : "";
            trafficSummaryValue.setText(RemoteNetworkStatistics.bytes(network.totalBytes) + rttText);
        }
        renderNetwork();
    }

    void videoSettings(RemoteVideoSettings value) {
        settings = value;
        if (gameVideo != null) gameVideo.setStreamFrameRate(value.applied.frameRate);
        renderVideoSettings();
    }

    void displayResolutions(RemoteDisplayResolutions value, int display) {
        resolutions = value;
        resolutionDisplay = display;
        renderResolutions();
    }

    void privacyScreen(RemotePrivacyScreen value) {
        privacy = value;
        renderPrivacy();
    }

    void videoBottomChanged(int bottom) {
        if (bottom == videoBottom) return;
        videoBottom = bottom;
        positionPrivacyNotice();
    }

    private void positionPrivacyNotice() {
        if (privacyNotice.getVisibility() != VISIBLE || privacyNotice.getHeight() == 0) return;
        int gap = ui.dp(12);
        int limit = keyboard.isOpen() ? keyboard.getTop() : getHeight();
        int lowestTop = limit - privacyNotice.getHeight() - gap;
        float y = videoBottom > 0 ? Math.min(videoBottom + gap, lowestTop) : lowestTop;
        y = aboveOverlappingControl(y, mouseBar, gap);
        privacyNotice.setY(Math.max(0, y));
    }

    private float aboveOverlappingControl(float y, View control, int gap) {
        if (control != null && control.getVisibility() == VISIBLE &&
                privacyNotice.getRight() > control.getX() && privacyNotice.getLeft() < control.getX() + control.getWidth() &&
                y + privacyNotice.getHeight() > control.getY() && y < control.getY() + control.getHeight()) {
            return control.getY() - privacyNotice.getHeight() - gap;
        }
        return y;
    }
    void filesChanged() {
        if (gameSession == null) return;
        if (fileList != null) fileList.notifyDataSetChanged();
        if (transferButton == null) return;
        SessionFiles files = gameSession.files;
        transferLabel(sendLabel, files.sendStatus());
        transferLabel(receiveLabel, files.receiveStatus());
        SessionFiles.Transfer only = files.size() == 1 ? files.get(0) : null;
        String title = files.size() == 0 ? "" : L10n.tr("文件传输") + " (" + files.size() + ")";
        if (only != null && only.canSave())
            title = L10n.tr(only.state == SessionFiles.State.SAVE_FAILED ? "重试" : "保存收到的文件");
        transferLabel(transferButton, title);
    }

    private void showTransfers() {
        if (gameSession == null) return;
        SessionFiles files = gameSession.files;
        if (files.size() == 1 && files.get(0).canSave()) actions.saveFile(files.get(0).file);
        else if (files.size() > 0) openMenu("files");
    }

    private void transferLabel(TextView label, String status) {
        if (label == null) return;
        if (!status.contentEquals(label.getText())) label.setText(status);
        label.setVisibility(status.isEmpty() ? GONE : VISIBLE);
    }

    private void closeMenu() {
        closeMenuViews();
        actions.menuOpenChanged(false);
        positionMouse();
    }

    private void closeMenuViews() {
        if (resolutionDialog != null) { resolutionDialog.dismiss(); resolutionDialog = null; }
        resolutionButton = resolutionFeedback = null;
        if (menu != null) { removeView(menu); menu = null; menuScroll = null; }
        if (shield != null) { removeView(shield); shield = null; }
        videoFeedback = sendLabel = receiveLabel = transferButton = null;
        fileList = null;
        privacyFeedback = privacyCaption = null;
        privacyButton = null;
        privacyIcon = null;
        windowsUnlockSummaryLabel = windowsUnlockConfigButton = windowsUnlockForgetButton = null;
        trafficSummaryValue = peripheralDiagLabel = null;
        trafficCells = null;
        trafficRows = null;
        networkDetails = null;
        encryptionLock = encryptionOpen = null;
        settingRows.clear();
    }

    private void openMenu(String page) {
        cancelMouseInput();
        closeMenuViews();
        menuPage = page;
        if (dockCollapsed) { dockCollapsed = false; updateDockVisibility(); }

        shield = new View(getContext()) {
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN && mouseBar != null && mouseBar.isShown()) {
                    float x = event.getX() - mouseBar.getTranslationX();
                    float y = event.getY() - mouseBar.getTranslationY();
                    if (x >= 0 && y >= 0 && x < mouseBar.getWidth() && y < mouseBar.getHeight()) return false;
                }
                return super.dispatchTouchEvent(event);
            }
        };
        shield.setOnClickListener(v -> closeMenu());
        addView(shield, new LayoutParams(-1, -1));

        menu = ui.column();
        menu.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        GradientDrawable drawerBg = ui.background(DARK_DRAWER, 16);
        drawerBg.setStroke(ui.dp(1), DARK_LINE);
        menu.setBackground(drawerBg);
        menu.setElevation(ui.dp(14));
        menu.setClickable(true);
        menu.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        if (!page.equals("controls")) {
            LinearLayout header = ui.row();
            TextView backBtn = ui.text("‹", 24, true);
            backBtn.setTextColor(Color.WHITE);
            backBtn.setGravity(Gravity.CENTER);
            backBtn.setOnClickListener(v -> openMenu("controls"));
            header.addView(backBtn, ui.size(34, 34));
            String pageTitle = switch (page) {
                case "video" -> L10n.tr("显示");
                case "security" -> L10n.tr("安全");
                case "peripherals" -> L10n.tr("外设");
                case "more" -> L10n.tr("更多");
                case "files" -> L10n.tr("文件传输");
                case "system_ops" -> L10n.tr("系统快捷操作");
                default -> L10n.tr("网络状态");
            };
            TextView title = ui.text(pageTitle, 15, true);
            title.setTextColor(Color.WHITE);
            header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            TextView closeBtn = ui.text("✕", 16, false);
            closeBtn.setTextColor(DARK_MUTED);
            closeBtn.setGravity(Gravity.CENTER);
            closeBtn.setOnClickListener(v -> closeMenu());
            header.addView(closeBtn, ui.size(34, 34));
            menu.addView(header);
            ui.gap(menu, 8);
        }

        if (page.equals("video")) {
            videoFeedback = ui.text("", 12, false);
            videoFeedback.setOnClickListener(v -> actions.retryVideoSettings());
            videoFeedback.setPadding(0, 0, 0, ui.dp(8));
            menu.addView(videoFeedback);
        }

        if (page.equals("files") && gameSession != null) {
            ListView list = new ListView(getContext());
            list.setDivider(new android.graphics.drawable.ColorDrawable(DARK_LINE));
            list.setDividerHeight(1);
            list.setItemsCanFocus(true);
            fileList = new SessionFileList(ui, gameSession.files, actions::saveFile,
                    gameSession.isViewOnly() ? null : gameSession::retryFile);
            list.setAdapter(fileList);
            menu.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            ScrollView scroll = new ScrollView(getContext());
            menuScroll = scroll;
            scroll.setVerticalScrollBarEnabled(false);
            menu.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            LinearLayout body = ui.column();
            scroll.addView(body);

            switch (page) {
                case "controls": buildControlsPage(body); break;
                case "video": buildVideoPage(body); break;
                case "security": buildSecurityPage(body); break;
                case "peripherals": buildPeripheralsPage(body); break;
                case "more": buildMorePage(body); break;
                case "system_ops": buildSystemOpsPage(body); break;
                case "network": networkPage(body); break;
            }
        }

        addView(menu, new LayoutParams(panelWidth(getWidth()), panelHeight(getHeight())));
        dock.bringToFront();
        positionMouse();
        actions.menuOpenChanged(true);
    }

    private LinearLayout darkCard(LinearLayout parent) {
        LinearLayout card = ui.column();
        card.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
        card.setBackground(ui.background(DARK_CARD, 14));
        parent.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    private View darkTile(String iconName, String title, boolean active, int iconColor, Runnable onClick) {
        LinearLayout tile = ui.column();
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8));
        tile.setBackground(ui.background(active ? BLUE : DARK_CARD, 12));
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setContentDescription(title);
        tile.addView(ui.icon(iconName, active ? Color.WHITE : iconColor), ui.size(20, 20));
        ui.gap(tile, 5);
        TextView label = ui.text(title, 10, false);
        label.setTextColor(Color.WHITE);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setAutoSizeTextTypeUniformWithConfiguration(8, 10, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        tile.addView(label);
        tile.setOnClickListener(v -> onClick.run());
        return tile;
    }

    private View darkQuickPill(String iconName, String title, int bgColor, int iconColor, Runnable onClick) {
        LinearLayout pill = ui.row();
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        pill.setBackground(ui.background(bgColor, 12));
        pill.setClickable(true);
        pill.setFocusable(true);
        pill.setContentDescription(title);
        pill.addView(ui.icon(iconName, iconColor), ui.size(16, 16));
        ui.gap(pill, 0);
        View spacer = new View(getContext());
        pill.addView(spacer, new LinearLayout.LayoutParams(ui.dp(6), 1));
        TextView label = ui.text(title, 11, true);
        label.setTextColor(Color.WHITE);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        pill.addView(label);
        pill.setOnClickListener(v -> onClick.run());
        return pill;
    }

    private void addDarkSwitchRow(LinearLayout parent, String title, String subtitle, boolean checked, java.util.function.Consumer<Boolean> onChanged) {
        LinearLayout row = ui.row();
        row.setPadding(0, ui.dp(4), 0, ui.dp(4));
        LinearLayout texts = ui.column();
        TextView label = ui.text(title, 14, false);
        label.setTextColor(Color.WHITE);
        texts.addView(label);
        if (subtitle != null && !subtitle.isEmpty()) {
            ui.gap(texts, 3);
            TextView sub = ui.text(subtitle, 11, false);
            sub.setTextColor(DARK_MUTED);
            texts.addView(sub);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(getContext());
        toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener((b, isChecked) -> onChanged.accept(isChecked));
        row.addView(toggle);
        parent.addView(row);
    }

    private void addNavRow(LinearLayout parent, String iconName, String title, String detail, Runnable onClick) {
        LinearLayout card = darkCard(parent);
        card.setPadding(ui.dp(12), ui.dp(11), ui.dp(12), ui.dp(11));
        LinearLayout row = ui.row();
        row.addView(ui.icon(iconName, 0xFFE5E7EB), ui.size(18, 18));
        View gap = new View(getContext());
        row.addView(gap, ui.size(10, 1));
        TextView label = ui.text(title, 14, false);
        label.setTextColor(Color.WHITE);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        if (detail != null && !detail.isEmpty()) {
            TextView val = ui.text(detail, 12, false);
            val.setTextColor(DARK_MUTED);
            row.addView(val);
            row.addView(new View(getContext()), ui.size(6, 1));
        }
        row.addView(ui.icon("chevron_right", DARK_MUTED), ui.size(16, 16));
        card.addView(row);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> onClick.run());
    }

    private void buildControlsPage(LinearLayout body) {
        boolean viewOnly = gameSession != null && gameSession.isViewOnly();

        // Top traffic status row
        LinearLayout trafficHeader = ui.row();
        trafficHeader.setPadding(ui.dp(4), ui.dp(2), ui.dp(4), ui.dp(8));
        TextView trafficTitle = ui.text(L10n.tr("本次连接已使用数据流量"), 12, false);
        trafficTitle.setTextColor(DARK_MUTED);
        trafficHeader.addView(trafficTitle, new LinearLayout.LayoutParams(0, -2, 1));
        String rttText = Double.isFinite(network.rtt) && network.rtt >= 0 ? " · " + Math.round(network.rtt) + "ms" : "";
        trafficSummaryValue = ui.text(RemoteNetworkStatistics.bytes(network.totalBytes) + rttText, 12, true);
        trafficSummaryValue.setTextColor(Color.WHITE);
        trafficHeader.addView(trafficSummaryValue);
        trafficHeader.setOnClickListener(v -> openMenu("network"));
        body.addView(trafficHeader);

        // Top 5 quick tiles
        LinearLayout tiles = ui.row();
        View[] quickTiles = new View[]{
                darkTile("power", L10n.tr("退出远控"), false, Color.WHITE, () -> { closeMenu(); closeKeyboard(); actions.disconnect(); }),
                darkTile("rotate", L10n.tr("旋转屏幕"), actions.autoRotate(), Color.WHITE, () -> {
                    actions.setAutoRotate(!actions.autoRotate());
                    openMenu("controls");
                }),
                darkTile("audio", L10n.tr("声音"), !muted, Color.WHITE, actions::mute),
                darkTile("monitor_eye", L10n.tr("仅观看"), viewOnly, Color.WHITE, this::toggleViewOnly),
                darkTile("pip", L10n.tr("小窗模式"), false, Color.WHITE, () -> {
                    closeMenu();
                    actions.enterPictureInPicture();
                })
        };
        for (int i = 0; i < quickTiles.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ui.dp(60), 1);
            if (i > 0) lp.leftMargin = ui.dp(6);
            tiles.addView(quickTiles[i], lp);
        }
        body.addView(tiles);
        if (!viewOnly) {
            ui.gap(body, 6);
            LinearLayout quickExtras = ui.row();
            boolean micReady = actions.supportsMicrophone();
            boolean micSharing = actions.microphoneSharing();
            boolean micPending = actions.microphonePending();
            String micTitle = !micReady ? L10n.tr("麦克风（未就绪）")
                    : micSharing ? L10n.tr("共享麦克风中")
                    : micPending ? L10n.tr("麦克风连接中…")
                    : L10n.tr("共享麦克风");
            int micBg = micSharing ? BLUE : (micPending ? 0xFF254B7A : DARK_CARD);
            int micIcon = !micReady ? DARK_MUTED : Color.WHITE;
            View micPill = darkQuickPill("microphone", micTitle, micBg, micIcon, actions::toggleMicrophone);

            boolean a11yPref = actions.accessibilityCapture();
            boolean a11ySvc = actions.accessibilityServiceEnabled();
            boolean a11yActive = a11yPref && a11ySvc;
            String a11yTitle = a11yActive ? L10n.tr("无障碍独占 · 开")
                    : a11yPref ? L10n.tr("无障碍 · 待授权")
                    : L10n.tr("无障碍独占");
            int a11yBg = a11yActive ? BLUE : (a11yPref ? 0xFF7A4B12 : DARK_CARD);
            View a11yPill = darkQuickPill("shield", a11yTitle, a11yBg, Color.WHITE, () -> {
                if (!actions.accessibilityServiceEnabled()) {
                    actions.setAccessibilityCapture(true);
                    actions.openAccessibilitySettings();
                } else {
                    actions.setAccessibilityCapture(!actions.accessibilityCapture());
                }
            });

            quickExtras.addView(micPill, new LinearLayout.LayoutParams(0, ui.dp(40), 1));
            LinearLayout.LayoutParams a11yLp = new LinearLayout.LayoutParams(0, ui.dp(40), 1);
            a11yLp.leftMargin = ui.dp(6);
            quickExtras.addView(a11yPill, a11yLp);
            body.addView(quickExtras);
        }
        ui.gap(body, 10);

        // "操作" section card
        TextView opHeader = ui.text(L10n.tr("操作"), 12, false);
        opHeader.setTextColor(DARK_MUTED);
        opHeader.setPadding(ui.dp(4), 0, 0, ui.dp(6));
        body.addView(opHeader);

        LinearLayout opCard = darkCard(body);
        if (!viewOnly) {
            addDarkSwitchRow(opCard, L10n.tr("启用按键映射"), "", gameActive, checked -> {
                if (checked != gameActive) toggleGame();
            });
            ui.gap(opCard, 8);
            SegmentedControl modeSwitch = new SegmentedControl(ui,
                    new String[]{L10n.tr("屏幕触控"), L10n.tr("鼠标指针")},
                    relative ? 1 : 0, true, index -> {
                        boolean wantRelative = index == 1;
                        if (wantRelative != relative) actions.mouse();
                    }).darkStyle(ui);
            modeSwitch.enableSliding();
            opCard.addView(modeSwitch);
            if (!gameActive && gameSession != null && gameSession.supportsNativeTouch()) {
                ui.gap(opCard, 8);
                addDarkSwitchRow(opCard, L10n.tr("平板触控模式"),
                        L10n.tr("支持多点触控，建议玩触屏版游戏或直接点触应用时开启"),
                        gameVideo != null && gameVideo.nativeTouchEnabled(),
                        checked -> {
                            if (gameVideo != null && checked != gameVideo.nativeTouchEnabled()) toggleNativeTouch();
                        });
            }
            ui.gap(opCard, 4);
            addDarkSwitchRow(opCard, L10n.tr("虚拟鼠标"), "", mouseVisible, checked -> {
                if (checked != mouseVisible) toggleMouse();
            });
        } else {
            TextView vo = ui.text(L10n.tr("当前处于仅观看模式，可随时点击上方关闭仅观看"), 12, false);
            vo.setTextColor(DARK_MUTED);
            opCard.addView(vo);
        }

        ui.gap(body, 10);
        addNavRow(body, "display", L10n.tr("显示"), "", () -> openMenu("video"));
        ui.gap(body, 8);
        if (!viewOnly) {
            addNavRow(body, "shield", L10n.tr("安全"), "", () -> openMenu("security"));
            ui.gap(body, 8);
            addNavRow(body, "usb", L10n.tr("外设"), "", () -> openMenu("peripherals"));
            ui.gap(body, 8);
        }
        addNavRow(body, "grid", L10n.tr("更多"), "", () -> openMenu("more"));
        if (!viewOnly) {
            ui.gap(body, 8);
            addNavRow(body, "shortcuts", L10n.tr("系统快捷操作"), "", () -> openMenu("system_ops"));
        }
    }

    private void buildVideoPage(LinearLayout body) {
        LinearLayout card = darkCard(body);
        TextView monitorBtn = ui.action(L10n.tr("切换远端显示器"), Color.WHITE, actions::display);
        monitorBtn.setBackground(ui.background(DARK_WELL, 10));
        monitorBtn.setMinHeight(ui.dp(38));
        card.addView(monitorBtn, ui.size(-1, 38));
        ui.gap(card, 12);

        TextView resolutionTitle = ui.text(L10n.tr("被控端分辨率"), 12, false);
        resolutionTitle.setTextColor(DARK_MUTED);
        card.addView(resolutionTitle);
        ui.gap(card, 5);
        resolutionButton = ui.action("", Color.WHITE, this::chooseResolution);
        resolutionButton.setTextSize(13);
        resolutionButton.setBackground(ui.background(DARK_WELL, 8));
        card.addView(resolutionButton, ui.size(-1, 36));
        resolutionFeedback = ui.text("", 12, false);
        resolutionFeedback.setTextColor(DARK_MUTED);
        card.addView(resolutionFeedback);
        ui.gap(card, 10);
        renderResolutions();

        settingRows.add(new SettingRow(card, 0, L10n.tr("画面质量"),
                new String[]{L10n.tr("低"), L10n.tr("中"), L10n.tr("高")}, new int[]{0, 1, 2}));
        ui.gap(card, 12);
        settingRows.add(new SettingRow(card, 1, L10n.tr("画面采集帧率"),
                new String[]{"30 fps", "60 fps", "120 fps", "144 fps"}, new int[]{30, 60, 120, 144}));
        ui.gap(card, 12);
        settingRows.add(new SettingRow(card, 2, L10n.tr("画面偏好"),
                RemoteVideoSettings.preferences(), new int[]{0, 1, 2}));
        renderVideoSettings();
        ui.gap(card, 10);
        addDarkSwitchRow(card, L10n.tr("光标贴边保持画面原位"), "",
                actions.fixedPicture(), actions::setFixedPicture);
    }

    private void buildSecurityPage(LinearLayout body) {
        LinearLayout card = darkCard(body);
        if (privacy.desktopAvailable) {
            LinearLayout privacyRow = ui.row();
            privacyRow.setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(10));
            privacyRow.setBackground(ui.background(DARK_WELL, 10));
            privacyIcon = ui.icon("eye", Color.WHITE);
            privacyRow.addView(privacyIcon, ui.size(20, 20));
            privacyRow.addView(new View(getContext()), ui.size(10, 1));
            privacyCaption = ui.text(L10n.tr("隐私屏"), 14, true);
            privacyCaption.setTextColor(Color.WHITE);
            privacyRow.addView(privacyCaption, new LinearLayout.LayoutParams(0, -2, 1));
            privacyRow.setClickable(true);
            privacyRow.setFocusable(true);
            privacyRow.setOnClickListener(v -> actions.togglePrivacy());
            privacyButton = privacyRow;
            card.addView(privacyRow);

            privacyFeedback = ui.text("", 11, false);
            privacyFeedback.setTextColor(DARK_MUTED);
            privacyFeedback.setPadding(0, ui.dp(6), 0, 0);
            card.addView(privacyFeedback);
            renderPrivacy();
            ui.gap(card, 10);
        }
        addDarkSwitchRow(card, L10n.tr("Windows 锁屏自动解锁"),
                L10n.tr("连接已锁屏 Windows 电脑时自动解锁（支持 PIN 自动键入或账户密码直解）"),
                actions.autoUnlockWindows(), actions::setAutoUnlockWindows);
        ui.gap(card, 8);
        windowsUnlockSummaryLabel = ui.text("", 11, false);
        windowsUnlockSummaryLabel.setTextColor(DARK_MUTED);
        card.addView(windowsUnlockSummaryLabel);
        ui.gap(card, 8);
        LinearLayout unlockActions = ui.row();
        windowsUnlockConfigButton = ui.action("", Color.WHITE, () -> {
            closeMenu();
            actions.configureWindowsUnlock();
        });
        windowsUnlockConfigButton.setBackground(ui.background(DARK_WELL, 10));
        windowsUnlockConfigButton.setMinHeight(ui.dp(36));
        unlockActions.addView(windowsUnlockConfigButton, new LinearLayout.LayoutParams(0, ui.dp(36), 1));
        windowsUnlockForgetButton = ui.action(L10n.tr("清除解锁凭据"), 0xFFFF8A80, () -> {
            actions.forgetWindowsUnlock();
            refreshSecurityPage();
        });
        windowsUnlockForgetButton.setBackground(ui.background(DARK_WELL, 10));
        windowsUnlockForgetButton.setMinHeight(ui.dp(36));
        LinearLayout.LayoutParams forgetLp = new LinearLayout.LayoutParams(0, ui.dp(36), 1);
        forgetLp.leftMargin = ui.dp(8);
        unlockActions.addView(windowsUnlockForgetButton, forgetLp);
        card.addView(unlockActions);
        refreshSecurityPage();
        if (secureAttentionVisible) {
            ui.gap(card, 10);
            TextView sasBtn = ui.action("Ctrl+Alt+Del", Color.WHITE, () -> { closeMenu(); actions.secureAttention(); });
            sasBtn.setBackground(ui.background(DARK_WELL, 10));
            sasBtn.setMinHeight(ui.dp(38));
            card.addView(sasBtn, ui.size(-1, 38));
        }
    }

    void refreshSecurityPage() {
        if (windowsUnlockSummaryLabel == null || !"security".equals(menuPage)) return;
        String summary = actions.windowsUnlockSummary();
        windowsUnlockSummaryLabel.setText(summary);
        windowsUnlockSummaryLabel.setVisibility(summary.isEmpty() ? GONE : VISIBLE);
        if (windowsUnlockConfigButton != null) {
            windowsUnlockConfigButton.setText(L10n.tr(actions.hasPendingWindowsUnlock() || privacy.isLockedStage()
                    ? "解锁远程电脑" : "设置解锁方式"));
        }
        if (windowsUnlockForgetButton != null) {
            windowsUnlockForgetButton.setVisibility(actions.hasSavedWindowsUnlock() ? VISIBLE : GONE);
        }
    }

    private void buildPeripheralsPage(LinearLayout body) {
        LinearLayout mouseCard = darkCard(body);
        TextView wheelTitle = ui.text(L10n.tr("外接鼠标滚轮灵敏度"), 13, false);
        wheelTitle.setTextColor(DARK_MUTED);
        mouseCard.addView(wheelTitle);
        ui.gap(mouseCard, 6);
        float[] scales = new float[]{0.5f, 1.0f, 1.5f, 2.0f};
        float currentScale = actions.wheelSensitivity();
        int selectedIdx = 1;
        float bestDiff = Float.MAX_VALUE;
        for (int i = 0; i < scales.length; i++) {
            float diff = Math.abs(scales[i] - currentScale);
            if (diff < bestDiff) { bestDiff = diff; selectedIdx = i; }
        }
        SegmentedControl sensPicker = new SegmentedControl(ui,
                new String[]{"0.5×", "1.0×", "1.5×", "2.0×"}, selectedIdx, true,
                idx -> actions.setWheelSensitivity(scales[idx])).darkStyle(ui);
        sensPicker.enableSliding();
        mouseCard.addView(sensPicker);
        ui.gap(mouseCard, 10);
        addDarkSwitchRow(mouseCard, L10n.tr("自然滚动（反转滚轮方向）"), "",
                actions.naturalScroll(), actions::setNaturalScroll);
        ui.gap(mouseCard, 6);
        addDarkSwitchRow(mouseCard, L10n.tr("独占捕获外接鼠标（直通 PC）"),
                L10n.tr("屏蔽平板系统指针与无障碍滚轮拦截，鼠标移动与滚轮直接透传给电脑"),
                actions.captureHardwareMouse(), actions::setCaptureHardwareMouse);
        ui.gap(mouseCard, 10);
        TextView ptrTitle = ui.text(L10n.tr("直通指针移动灵敏度"), 13, false);
        ptrTitle.setTextColor(DARK_MUTED);
        mouseCard.addView(ptrTitle);
        ui.gap(mouseCard, 6);
        float currentPtr = actions.pointerSensitivity();
        int ptrIdx = 1;
        float bestPtrDiff = Float.MAX_VALUE;
        for (int i = 0; i < scales.length; i++) {
            float diff = Math.abs(scales[i] - currentPtr);
            if (diff < bestPtrDiff) { bestPtrDiff = diff; ptrIdx = i; }
        }
        SegmentedControl ptrPicker = new SegmentedControl(ui,
                new String[]{"0.5×", "1.0×", "1.5×", "2.0×"}, ptrIdx, true,
                idx -> actions.setPointerSensitivity(scales[idx])).darkStyle(ui);
        ptrPicker.enableSliding();
        mouseCard.addView(ptrPicker);

        ui.gap(body, 10);
        LinearLayout kbCard = darkCard(body);
        addDarkSwitchRow(kbCard, L10n.tr("外接物理键盘直通远端"),
                L10n.tr("绕过手机输入法直接下发硬件键码；用手机输入中文时可临时关闭"),
                actions.directPhysicalKeyboard(), actions::setDirectPhysicalKeyboard);
        ui.gap(kbCard, 6);
        addDarkSwitchRow(kbCard, L10n.tr("点击远端输入框自动弹键盘"),
                L10n.tr("检测到文本输入光标时自动弹起软键盘或激活物理键盘"),
                actions.autoPopupKeyboard(), actions::setAutoPopupKeyboard);
        ui.gap(kbCard, 6);
        addDarkSwitchRow(kbCard, L10n.tr("区分左右修饰键 (Shift/Ctrl/Alt/Win)"), "",
                actions.sideSpecificModifiers(), actions::setSideSpecificModifiers);
        ui.gap(kbCard, 6);
        addDarkSwitchRow(kbCard, L10n.tr("右 Ctrl → 远端 Win"), "",
                actions.rightCtrlAsWin(), actions::setRightCtrlAsWin);
        ui.gap(kbCard, 6);
        addDarkSwitchRow(kbCard, L10n.tr("Alt+Caps Lock → 远端 Alt+Tab"), "",
                actions.altCapsAsAltTab(), actions::setAltCapsAsAltTab);
        ui.gap(kbCard, 6);
        addDarkSwitchRow(kbCard, L10n.tr("全屏无障碍键鼠独占模式"),
                L10n.tr("优先接管 Esc / Win / Ctrl+Win / Alt+Tab / 切换键直达远端电脑，防止被平板系统拦截"),
                actions.accessibilityCapture(), checked -> {
                    actions.setAccessibilityCapture(checked);
                    if (checked && !actions.accessibilityServiceEnabled()) actions.openAccessibilitySettings();
                });
        if (actions.accessibilityServiceEnabled()) {
            TextView a11yOk = ui.text(L10n.tr("✓ 系统无障碍服务已连接（全屏交互期间生效）"), 11, false);
            a11yOk.setTextColor(GREEN);
            a11yOk.setPadding(0, ui.dp(2), 0, ui.dp(4));
            kbCard.addView(a11yOk);
            addDarkSwitchRow(kbCard, L10n.tr("任务切换键映射为远端切屏"),
                    L10n.tr("将键盘「任务切换」键转为远端 Win+Tab / 窗口切换"),
                    actions.accessibilitySwitchRemap(), actions::setAccessibilitySwitchRemap);
        } else {
            TextView a11ySetup = ui.action(L10n.tr("系统无障碍服务未开启 · 前往系统无障碍授权 ›"), 0xFFFBBF24,
                    actions::openAccessibilitySettings);
            a11ySetup.setTextSize(12);
            a11ySetup.setMinHeight(ui.dp(34));
            a11ySetup.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            a11ySetup.setBackground(ui.background(DARK_WELL, 8));
            a11ySetup.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
            ui.gap(kbCard, 4);
            kbCard.addView(a11ySetup, ui.size(-1, -2));
        }

        ui.gap(body, 10);
        LinearLayout audioCard = darkCard(body);
        TextView audioTitle = ui.text(L10n.tr("麦克风与语音输入"), 13, false);
        audioTitle.setTextColor(DARK_MUTED);
        audioCard.addView(audioTitle);
        ui.gap(audioCard, 6);
        boolean micReady = actions.supportsMicrophone();
        boolean micSharing = actions.microphoneSharing();
        boolean micPending = actions.microphonePending();
        String micBtnLabel = !micReady ? L10n.tr("共享本机麦克风（被控端未就绪）")
                : micSharing ? L10n.tr("正在共享麦克风 · 点击停止")
                : micPending ? L10n.tr("正在连接麦克风 · 点击取消")
                : L10n.tr("开启本机麦克风共享");
        TextView micBtn = ui.action(micBtnLabel, Color.WHITE, actions::toggleMicrophone);
        micBtn.setTextSize(13);
        micBtn.setBackground(ui.background(micSharing ? BLUE : (micPending ? 0xFF254B7A : DARK_WELL), 10));
        audioCard.addView(micBtn, ui.size(-1, 40));
        ui.gap(audioCard, 6);
        addDarkSwitchRow(audioCard, L10n.tr("连接后自动开启麦克风"),
                L10n.tr("连接电脑后自动开启麦克风，配合电脑端 VB-CABLE 支持 Ctrl+Win 等语音快捷键"),
                actions.autoMicrophone(), actions::setAutoMicrophone);

        ui.gap(body, 10);
        LinearLayout diagCard = darkCard(body);
        TextView diagTitle = ui.text(L10n.tr("外设实时探测"), 12, false);
        diagTitle.setTextColor(DARK_MUTED);
        diagCard.addView(diagTitle);
        ui.gap(diagCard, 4);
        peripheralDiagLabel = ui.text(lastPeripheralDiag, 12, false);
        peripheralDiagLabel.setTextColor(0xFF8BE9FD);
        diagCard.addView(peripheralDiagLabel);
    }

    private void buildMorePage(LinearLayout body) {
        LinearLayout card = darkCard(body);
        boolean viewOnly = gameSession != null && gameSession.isViewOnly();
        if (!viewOnly) {
            TextView sendFile = ui.action(L10n.tr("发送文件"), Color.WHITE, () -> { closeMenu(); actions.sendFile(); });
            sendFile.setBackground(ui.background(DARK_WELL, 10));
            card.addView(sendFile, ui.size(-1, 40));
            ui.gap(card, 8);
            sendLabel = ui.text("", 11, false);
            sendLabel.setTextColor(DARK_MUTED);
            sendLabel.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            card.addView(sendLabel);
            receiveLabel = ui.text("", 11, false);
            receiveLabel.setTextColor(DARK_MUTED);
            receiveLabel.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            card.addView(receiveLabel);
            transferButton = ui.action("", Color.WHITE, this::showTransfers);
            transferButton.setBackground(ui.background(BLUE, 10));
            transferButton.setTextSize(13);
            card.addView(transferButton, ui.size(-1, 40));
            filesChanged();
            ui.gap(card, 8);

            TextView clipBtn = ui.action(L10n.tr("剪贴板"), Color.WHITE, () -> { closeMenu(); actions.clipboard(); });
            clipBtn.setBackground(ui.background(DARK_WELL, 10));
            card.addView(clipBtn, ui.size(-1, 40));
            ui.gap(card, 8);

            addDarkSwitchRow(card, L10n.tr("虚拟鼠标按键跟随指针"), "",
                    actions.mouseBarFollowsPointer(), actions::setMouseBarFollowsPointer);
            ui.gap(card, 8);
        }
        TextView netBtn = ui.action(L10n.tr("详细网络状态"), Color.WHITE, () -> openMenu("network"));
        netBtn.setBackground(ui.background(DARK_WELL, 10));
        card.addView(netBtn, ui.size(-1, 40));
    }

    private void buildSystemOpsPage(LinearLayout body) {
        LinearLayout card = darkCard(body);
        String[][] ops = {
                {"show_desktop", L10n.tr("显示桌面 (Win+D)")},
                {"all_windows", L10n.tr("展示所有窗口 (Win+Tab)")},
                {"terminal", L10n.tr("打开终端 (PowerShell)")},
                {"explorer", L10n.tr("文件资源管理器 (Win+E)")},
                {"taskmgr", L10n.tr("任务管理器 (Ctrl+Shift+Esc)")},
                {"alt_tab", L10n.tr("切换窗口 (Alt+Tab)")},
                {"lock", L10n.tr("锁定电脑 (Win+L)")}
        };
        for (int i = 0; i < ops.length; i++) {
            final String id = ops[i][0];
            TextView btn = ui.action(ops[i][1], Color.WHITE, () -> {
                closeMenu();
                if ("show_desktop".equals(id)) actions.showDesktop();
                else if ("all_windows".equals(id)) actions.showAllWindows();
                else if ("terminal".equals(id)) actions.openTerminal();
                else actions.runSystemShortcut(id);
            });
            btn.setTextSize(14);
            btn.setBackground(ui.background(DARK_WELL, 10));
            card.addView(btn, ui.size(-1, 40));
            if (i + 1 < ops.length) ui.gap(card, 8);
        }
    }

    private void renderPrivacy() {
        boolean showPrivacy = privacy.desktopAvailable && (gameSession == null || !gameSession.isViewOnly());
        if (menu != null && menuPage.equals("security") && (privacyButton != null) != showPrivacy) {
            openMenu("security");
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        privacy.tick(now);
        String warning = privacy.sessionWarning(now);
        if (!TextUtils.equals(privacyNoticeText.getText(), warning)) {
            privacyNotice.setVisibility(warning.isEmpty() ? GONE : VISIBLE);
            privacyNoticeText.setText(warning);
        }
        if (privacyFeedback != null) {
            String feedback = privacy.feedback(now);
            if (!TextUtils.equals(privacyFeedback.getText(), feedback)) privacyFeedback.setText(feedback);
            privacyFeedback.setVisibility(feedback.isEmpty() ? GONE : VISIBLE);
        }
        if (privacyButton == null) return;
        boolean enabled = privacy.enabled(now);
        String action = privacy.active() ? L10n.tr("关闭隐私屏") : L10n.tr("开启隐私屏");
        privacyIcon.setName(enabled ? "eye_off" : "eye");
        privacyCaption.setText(privacy.buttonTitle(now));
        privacyButton.setBackground(ui.background(enabled ? BLUE : DARK_WELL, 10));
        privacyButton.setContentDescription(action + "，" + privacy.status(now));
        privacyButton.setEnabled(privacy.canToggle(now));
        privacyButton.setAlpha(privacyButton.isEnabled() ? 1f : .45f);
    }

    private final class SettingRow {
        final int field; final int[] values; final SegmentedControl group;
        SettingRow(LinearLayout body, int field, String title, String[] labels, int[] values) {
            this.field = field; this.values = values;
            TextView label = ui.text(title, 12, false);
            label.setTextColor(DARK_MUTED);
            body.addView(label);
            ui.gap(body, 5);
            group = new SegmentedControl(ui, labels, selectionIndex(), settings.supported,
                    index -> actions.videoSettings(field, values[index])).darkStyle(ui);
            group.setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));
            body.addView(group);
            for (int i = 0; i < labels.length; i++) {
                TextView button = (TextView) group.getChildAt(i);
                button.setTextSize(12);
                button.setMinHeight(ui.dp(28));
                button.setSingleLine();
                button.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
                button.setContentDescription(title + "，" + labels[i]);
                button.setLayoutParams(new LinearLayout.LayoutParams(0, ui.dp(28), 1));
            }
        }
        int selectionIndex() {
            if (!settings.pending && settings.appliedRequestId < 0) return -1;
            int selected = field == 0 ? settings.selection.quality : field == 1 ? settings.selection.frameRate : settings.selection.preference;
            for (int i = 0; i < values.length; i++) if (values[i] == selected) return i;
            return 0;
        }
        void render() {
            group.setSelection(selectionIndex());
            group.setOptionsEnabled(settings.supported);
            if (field == 1) for (int i = 0; i < values.length; i++)
                group.getChildAt(i).setVisibility(values[i] <= 60 || settings.highFrameRate ? VISIBLE : GONE);
        }
    }

    private void renderResolutions() {
        if (resolutionButton == null) return;
        RemoteDisplayResolutions.Display display = resolutions.display(resolutionDisplay);
        boolean enabled = (gameSession == null || !gameSession.isViewOnly()) && display != null && !display.modes.isEmpty() && !resolutions.pending;
        resolutionButton.setText(display == null ? L10n.tr("设备不支持") : display.current.label() + " ▾");
        resolutionButton.setEnabled(enabled);
        resolutionButton.setAlpha(enabled ? 1f : .45f);
        String feedback = resolutions.feedback();
        resolutionFeedback.setText(feedback);
        resolutionFeedback.setVisibility(feedback.isEmpty() ? GONE : VISIBLE);
    }

    private void chooseResolution() {
        RemoteDisplayResolutions.Display display = resolutions.display(resolutionDisplay);
        if (display == null || resolutions.pending || display.modes.isEmpty()) return;
        String[] labels = new String[display.modes.size()];
        int selected = -1;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = display.modes.get(i).label();
            if (display.current.same(display.modes.get(i))) selected = i;
        }
        resolutionDialog = new android.app.AlertDialog.Builder(getContext()).setTitle(L10n.tr("被控端分辨率"))
            .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                dialog.dismiss(); resolutionDialog = null;
                RemoteDisplayResolutions.Display current = resolutions.display(resolutionDisplay);
                if (current != null && current.id == display.id && current.key.equals(display.key))
                    actions.displayResolution(display.modes.get(index));
            }).setNegativeButton(L10n.tr("取消"), null).show();
    }

    private void renderVideoSettings() {
        if (videoFeedback != null) {
            String feedback = settings.feedback();
            videoFeedback.setText(feedback);
            videoFeedback.setEnabled(settings.failed);
            videoFeedback.setTextColor(settings.failed ? BLUE : DARK_MUTED);
            videoFeedback.setVisibility(feedback.isEmpty() ? GONE : VISIBLE);
        }
        for (SettingRow row : settingRows) row.render();
    }

    private void networkPage(LinearLayout body) {
        endpointsExpanded = false;
        trafficCells = new TextView[4][3];
        trafficRows = new LinearLayout[4];
        String[] names = {L10n.tr("视频"), L10n.tr("音频"), L10n.tr("数据"), L10n.tr("合计")};
        LinearLayout heading = trafficRow(body, "", new TextView[3], false);
        ((TextView) heading.getChildAt(1)).setText(L10n.tr("接收"));
        ((TextView) heading.getChildAt(2)).setText(L10n.tr("发送"));
        ((TextView) heading.getChildAt(3)).setText(L10n.tr("丢包率"));
        for (int i = 0; i < heading.getChildCount(); i++) ((TextView) heading.getChildAt(i)).setTextColor(DARK_MUTED);
        for (int i = 0; i < 4; i++) trafficRows[i] = trafficRow(body, names[i], trafficCells[i], i == 3);
        ui.gap(body, 10);
        View div = new View(getContext());
        div.setBackgroundColor(DARK_LINE);
        body.addView(div, new LinearLayout.LayoutParams(-1, ui.dp(.5f)));
        ui.gap(body, 10);
        String[] titles = {L10n.tr("帧率"), L10n.tr("分辨率"), L10n.tr("画面延时"), L10n.tr("连接延时（RTT）"),
                L10n.tr("连接方式"), L10n.tr("本端地址"), L10n.tr("对端地址"), L10n.tr("媒体加密"),
                L10n.tr("控制端"), L10n.tr("被控端"), L10n.tr("采集方式"),
                L10n.tr("被控端编码器"), L10n.tr("控制端解码器")};
        networkDetails = new TextView[titles.length];
        for (int i = 0; i < titles.length; i++) {
            LinearLayout row = ui.row();
            boolean longValue = i >= LOCAL_ENDPOINT && i != ENCRYPTION;
            TextView title = ui.text(titles[i], 12, false);
            title.setTextColor(DARK_MUTED);
            row.addView(title, longValue ? new LinearLayout.LayoutParams(-2, -2) : new LinearLayout.LayoutParams(0, -2, 1));
            if (i == ENCRYPTION) {
                encryptionLock = ui.icon("lock", GREEN);
                encryptionOpen = ui.icon("unlock", DARK_MUTED);
                for (View icon : new View[]{encryptionLock, encryptionOpen}) {
                    LinearLayout.LayoutParams p = ui.size(14, 14);
                    p.rightMargin = ui.dp(4);
                    row.addView(icon, p);
                }
            }
            TextView value = ui.text("—", 12, false);
            value.setTextColor(Color.WHITE);
            value.setFontFeatureSettings("tnum");
            if (longValue) {
                value.setGravity(Gravity.END);
                value.setSingleLine();
                value.setEllipsize(TextUtils.TruncateAt.MARQUEE);
                value.setMarqueeRepeatLimit(-1);
                value.setSelected(true);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
                p.leftMargin = ui.dp(8);
                row.addView(value, p);
            } else row.addView(value);
            if (i == CONNECTION_MODE) row.setOnClickListener(v -> { endpointsExpanded = !endpointsExpanded; renderNetwork(); });
            networkDetails[i] = value;
            LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) layout.topMargin = ui.dp(7);
            body.addView(row, layout);
        }
        renderNetwork();
    }

    private LinearLayout trafficRow(LinearLayout body, String title, TextView[] cells, boolean total) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(4), ui.dp(5), ui.dp(4), ui.dp(5));
        body.addView(row);
        if (total) row.setBackground(ui.background(0x282E7ADB, 5));
        TextView label = ui.text(title, 11, total);
        label.setTextColor(Color.WHITE);
        row.addView(label, ui.size(28, -2));
        for (int i = 0; i < 3; i++) {
            TextView cell = ui.text("—", 11, total);
            cell.setTextColor(Color.WHITE);
            cell.setGravity(Gravity.END);
            cell.setSingleLine();
            cell.setFontFeatureSettings("tnum");
            cell.setAutoSizeTextTypeUniformWithConfiguration(8, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            LinearLayout.LayoutParams p = i == 2 ? ui.size(46, 16) : new LinearLayout.LayoutParams(0, ui.dp(16), 1);
            p.leftMargin = ui.dp(4);
            row.addView(cell, p);
            cells[i] = cell;
        }
        return row;
    }

    private void renderNetwork() {
        if (trafficCells == null) return;
        String[] names = {L10n.tr("视频"), L10n.tr("音频"), L10n.tr("数据"), L10n.tr("合计")};
        for (int i = 0; i < 4; i++) {
            RemoteNetworkStatistics.Traffic traffic = network.report == null ? null : network.report.traffic[i];
            String in = RemoteNetworkStatistics.bitrate(traffic == null ? -1 : traffic.inbound);
            String out = RemoteNetworkStatistics.bitrate(traffic == null ? -1 : traffic.outbound);
            String loss = RemoteNetworkStatistics.loss(traffic == null ? Double.NaN : traffic.loss);
            trafficCells[i][0].setText(in);
            trafficCells[i][1].setText(out);
            trafficCells[i][2].setText(loss);
            trafficRows[i].setContentDescription(L10n.format("{0}，接收 {1}，发送 {2}，丢包率 {3}", names[i], in, out, loss));
        }
        boolean direct = network.report != null && network.report.mode == 0
                && !network.report.localEndpoint.isEmpty() && !network.report.remoteEndpoint.isEmpty();
        if (!direct) endpointsExpanded = false;
        View modeRow = (View) networkDetails[CONNECTION_MODE].getParent();
        modeRow.setClickable(direct);
        modeRow.setFocusable(direct);
        String mode = network.mode();
        if (direct) mode += endpointsExpanded ? "  ▾" : "  ▸";
        String[] values = {network.fps + " FPS", network.resolution(), RemoteNetworkStatistics.latency(network.latency),
                RemoteNetworkStatistics.latency(network.rtt), mode, direct ? network.report.localEndpoint : "",
                direct ? network.report.remoteEndpoint : "",
                network.report == null ? "—" : network.report.srtp ? L10n.tr("SRTP 已启用") : L10n.tr("未启用"),
                "Android / " + BuildConfig.VERSION_NAME, network.host,
                network.captureMethod.isEmpty() ? "—" : network.captureMethod,
                network.remoteEncoder.isEmpty() ? "—" : network.remoteEncoder,
                network.localDecoder.isEmpty() ? "—" : network.localDecoder};
        for (int i = LOCAL_ENDPOINT; i <= REMOTE_ENDPOINT; i++)
            ((View) networkDetails[i].getParent()).setVisibility(endpointsExpanded ? VISIBLE : GONE);
        for (int i = 0; i < values.length; i++)
            if (!TextUtils.equals(networkDetails[i].getText(), values[i])) networkDetails[i].setText(values[i]);
        networkDetails[CONNECTION_MODE].setTextColor(direct ? 0xFF7CB7FF : Color.WHITE);
        networkDetails[ENCRYPTION].setTextColor(network.report != null && network.report.srtp ? GREEN : DARK_MUTED);
        encryptionLock.setVisibility(network.report != null && network.report.srtp ? VISIBLE : GONE);
        encryptionOpen.setVisibility(network.report != null && !network.report.srtp ? VISIBLE : GONE);
    }

    private int panelWidth(int width) {
        int available = Math.max(ui.dp(240), width - ui.dp(74));
        return Math.min(ui.dp(344), available);
    }

    private int panelHeight(int height) {
        return Math.max(ui.dp(220), Math.min(height - ui.dp(16), ui.dp(620)));
    }

    private void positionMenu() {
        if (menu == null) return;
        float dockLeft = dock.getVisibility() == VISIBLE ? dock.getLeft() : getWidth() - ui.dp(24);
        float x = Math.max(ui.dp(8), dockLeft - menu.getWidth() - ui.dp(8));
        float y = Math.max(ui.dp(8), (getHeight() - menu.getHeight()) / 2f);
        menu.setX(x);
        menu.setY(y);
    }

    boolean closeKeyboard() {
        boolean closed = keyboard.close();
        if (closed) actions.keyboardOpenChanged(false);
        return closed;
    }

    void resetKeyboardContext() { keyboard.resetContext(); }

    void keyboardInsets(int height, boolean visible, int navigation) { keyboard.updateInsets(height, visible, navigation); }

    private void toggleKeyboard() {
        keyboard.bringToFront();
        keyboard.toggle();
        actions.keyboardOpenChanged(keyboard.isOpen());
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void drag(View handle, View target) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            float startX, startY;
            boolean moved;
            int pointer = -1;

            @Override public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        pointer = event.getPointerId(0);
                        startX = event.getRawX();
                        startY = event.getRawY();
                        moved = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        int index = event.findPointerIndex(pointer);
                        if (index >= 0) {
                            float rawX = event.getRawX() + (event.getX(index) - event.getX());
                            float rawY = event.getRawY() + (event.getY(index) - event.getY());
                            float dx = rawX - startX, dy = rawY - startY;
                            if (moved || Math.hypot(dx, dy) > ui.dp(4)) {
                                if (gameVideo != null) gameVideo.dragMouseGrip(dx, dy);
                                startX = rawX;
                                startY = rawY;
                                moved = true;
                                positionPrivacyNotice();
                            }
                        }
                        break;
                    case MotionEvent.ACTION_POINTER_UP:
                    case MotionEvent.ACTION_UP:
                        if (event.getPointerId(event.getActionIndex()) != pointer) break;
                    case MotionEvent.ACTION_CANCEL:
                        pointer = -1;
                        break;
                }
                return true;
            }
        });
    }

    void constrainPanels() {
        cancelMouseInput();
        if (menu != null || keyboard.isOpen()) requestLayout();
        positionMouse();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        boolean resized = false;
        if (menu != null) {
            ViewGroup.LayoutParams p = menu.getLayoutParams();
            p.width = panelWidth(getMeasuredWidth());
            p.height = panelHeight(getMeasuredHeight());
            resized = true;
        }
        if (keyboard.isOpen()) {
            LayoutParams p = (LayoutParams) keyboard.getLayoutParams();
            int height = keyboard.preferredHeight(), inset = keyboard.bottomInset();
            if (p.height != height || p.bottomMargin != inset) {
                p.height = height;
                p.bottomMargin = inset;
                resized = true;
            }
        }
        if (resized) super.onMeasure(widthSpec, heightSpec);
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        keyboardInsetChanged.accept(keyboard.isOpen() ? getHeight() - keyboard.getTop() : 0);
        positionMenu();
        positionMouse();
        positionPrivacyNotice();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (android.os.Build.VERSION.SDK_INT < 30) getViewTreeObserver().addOnGlobalLayoutListener(legacyKeyboardLayout);
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnGlobalLayoutListener(legacyKeyboardLayout);
        cancelMouseInput();
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        post(this::constrainPanels);
    }
}
