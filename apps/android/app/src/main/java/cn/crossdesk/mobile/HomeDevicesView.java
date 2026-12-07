package cn.crossdesk.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static cn.crossdesk.mobile.MobileUi.*;

/**
 * UU-Remote inspired Home shell with 3 bottom tabs ("我的设备", "远程协助", "我的")
 * and Online/Offline grouped controllable device cards.
 */
@android.annotation.SuppressLint("ViewConstructor")
final class HomeDevicesView extends LinearLayout {
    static final String TAB_DEVICES = "devices";
    static final String TAB_ASSIST = "assist";
    static final String TAB_ME = "me";

    interface Host {
        String serverKey();
        boolean hasNetworkConsent();
        int signalState();
        String signalError();
        String localIdentity();
        JSONArray recentRecords();
        boolean isDeviceOnline(String id);
        String recentFilter();
        void loadPreview(String server, String id, Consumer<Bitmap> callback);
        void openDeviceDetail(JSONObject item);
        void showDeviceActions(String server, JSONObject item);
        void connectWithId(String id);
        void showQuickConnectDialog();
        void onSignalBadgeClick();
        void openGroupFilter();
        void openAnnouncements();
        int unreadAnnouncements();
        boolean hasAppUpdate();
        void openSettings();
        void openPairingInfo();
        void openPrivacyPage();
        void openAbout();
        void copyLocalIdentity();
    }

    private final MobileUi ui;
    private final Host host;
    private String activeTab;
    private boolean onlineExpanded = true;
    private boolean offlineExpanded = true;

    private final FrameLayout bodyContainer;
    private final LinearLayout bottomBar;
    private LinearLayout devicesListContainer;
    private int deviceColumns = 1;

    private EditText assistRemoteInput;
    private String savedAssistText = "";
    private TextView signalBadgeView;
    private TextView meIdentityView;
    private TextView meAnnouncementDot;
    private TextView meUpdateDot;
    private TextView bottomMeDot;
    private final List<Runnable> previewCallbacks = new ArrayList<>();

    HomeDevicesView(Context context, MobileUi ui, Host host, String initialTab, String initialRemoteText) {
        super(context);
        this.ui = ui;
        this.host = host;
        this.activeTab = (TAB_ASSIST.equals(initialTab) || TAB_ME.equals(initialTab)) ? initialTab : TAB_DEVICES;
        this.savedAssistText = initialRemoteText == null ? "" : initialRemoteText;

        setOrientation(VERTICAL);
        setBackgroundColor(BACKGROUND);

        bodyContainer = new FrameLayout(context);
        addView(bodyContainer, new LayoutParams(-1, 0, 1));

        View topLine = new View(context);
        topLine.setBackgroundColor(LINE);
        addView(topLine, new LayoutParams(-1, Math.max(1, ui.dp(0.75f))));

        bottomBar = ui.row();
        bottomBar.setBackgroundColor(Color.WHITE);
        bottomBar.setPadding(0, ui.dp(4), 0, ui.dp(4));
        addView(bottomBar, new LayoutParams(-1, ui.dp(58)));

        renderTab();
    }

    String activeTab() {
        return activeTab;
    }

    String currentRemoteText() {
        if (assistRemoteInput != null) savedAssistText = assistRemoteInput.getText().toString();
        return savedAssistText;
    }

    EditText activeRemoteInput() {
        return assistRemoteInput;
    }

    void selectTab(String tab) {
        if (tab == null || tab.equals(activeTab)) return;
        if (assistRemoteInput != null) savedAssistText = assistRemoteInput.getText().toString();
        activeTab = tab;
        renderTab();
    }

    private void renderTab() {
        bodyContainer.removeAllViews();
        previewCallbacks.clear();
        devicesListContainer = null;
        signalBadgeView = null;
        meIdentityView = null;
        meAnnouncementDot = null;
        meUpdateDot = null;
        assistRemoteInput = null;

        if (TAB_ASSIST.equals(activeTab)) {
            bodyContainer.addView(buildAssistTab(), new FrameLayout.LayoutParams(-1, -1));
        } else if (TAB_ME.equals(activeTab)) {
            bodyContainer.addView(buildMeTab(), new FrameLayout.LayoutParams(-1, -1));
        } else {
            bodyContainer.addView(buildDevicesTab(), new FrameLayout.LayoutParams(-1, -1));
        }
        renderBottomBar();
        refreshDynamicStatus();
    }

    private void renderBottomBar() {
        bottomBar.removeAllViews();
        bottomMeDot = null;
        bottomBar.addView(bottomTabItem("devices", L10n.tr("我的设备"), TAB_DEVICES.equals(activeTab), false,
                () -> selectTab(TAB_DEVICES)), new LayoutParams(0, -1, 1));
        bottomBar.addView(bottomTabItem("assist", L10n.tr("远程协助"), TAB_ASSIST.equals(activeTab), false,
                () -> selectTab(TAB_ASSIST)), new LayoutParams(0, -1, 1));
        View meItem = bottomTabItem("user", L10n.tr("我的"), TAB_ME.equals(activeTab), true,
                () -> selectTab(TAB_ME));
        bottomBar.addView(meItem, new LayoutParams(0, -1, 1));
        renderNoticesAndUpdates(host.unreadAnnouncements(), host.hasAppUpdate());
    }

    private View bottomTabItem(String iconName, String title, boolean selected, boolean withDot, Runnable click) {
        FrameLayout wrapper = new FrameLayout(getContext());
        wrapper.setClickable(true);
        wrapper.setFocusable(true);
        wrapper.setContentDescription(title);
        wrapper.setOnClickListener(v -> click.run());

        LinearLayout inner = ui.column();
        inner.setGravity(Gravity.CENTER);
        int color = selected ? BLUE : SECONDARY;

        FrameLayout iconWrap = new FrameLayout(getContext());
        iconWrap.setClipChildren(false);
        iconWrap.addView(ui.icon(iconName, color), new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
        if (withDot) {
            TextView dot = ui.text("", 8, true);
            dot.setBackground(ui.background(RED, 4));
            dot.setVisibility(GONE);
            dot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(ui.dp(7), ui.dp(7), Gravity.TOP | Gravity.END);
            dp.topMargin = -ui.dp(1);
            dp.setMarginEnd(-ui.dp(3));
            iconWrap.addView(dot, dp);
            bottomMeDot = dot;
        }
        inner.addView(iconWrap, new LayoutParams(ui.dp(28), ui.dp(24)));
        ui.gap(inner, 3);
        TextView label = ui.text(title, 11, selected);
        label.setTextColor(color);
        inner.addView(label);
        wrapper.addView(inner, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        return wrapper;
    }

    private View buildDevicesTab() {
        LinearLayout page = ui.column();

        LinearLayout header = ui.row();
        header.setPadding(ui.dp(20), ui.dp(14), ui.dp(16), ui.dp(10));
        TextView title = ui.text(L10n.tr("可控设备"), 24, true);
        header.addView(title);
        header.addView(new View(getContext()), new LayoutParams(0, 1, 1));

        // [+ 连接] quick action pill + [全部设备] group filter pill
        LinearLayout addPill = ui.row();
        addPill.setPadding(ui.dp(10), ui.dp(7), ui.dp(12), ui.dp(7));
        addPill.setBackground(ui.background(BLUE, 18));
        addPill.addView(ui.icon("plus", Color.WHITE), ui.size(14, 14));
        addPill.addView(new View(getContext()), ui.size(4, 1));
        TextView addLabel = ui.text(L10n.tr("连接"), 12, true);
        addLabel.setTextColor(Color.WHITE);
        addPill.addView(addLabel);
        addPill.setContentDescription(L10n.tr("输入设备 ID 或 IP 连接"));
        addPill.setOnClickListener(v -> host.showQuickConnectDialog());
        header.addView(addPill);

        header.addView(new View(getContext()), ui.size(8, 1));

        String filter = host.recentFilter();
        String filterText = filter == null ? L10n.tr("全部设备")
                : (filter.isEmpty() ? L10n.tr("未分组") : filter);
        LinearLayout filterPill = ui.row();
        filterPill.setPadding(ui.dp(11), ui.dp(7), ui.dp(11), ui.dp(7));
        GradientDrawable filterBg = ui.background(Color.WHITE, 18);
        filterBg.setStroke(Math.max(1, ui.dp(0.75f)), LINE);
        filterPill.setBackground(filterBg);
        filterPill.addView(ui.icon("devices", INK), ui.size(15, 15));
        filterPill.addView(new View(getContext()), ui.size(5, 1));
        TextView filterLabel = ui.text(filterText, 12, true);
        filterLabel.setSingleLine();
        filterLabel.setMaxWidth(ui.dp(108));
        filterLabel.setEllipsize(TextUtils.TruncateAt.END);
        filterPill.addView(filterLabel);
        filterPill.setContentDescription(L10n.tr("按分组筛选设备"));
        filterPill.setOnClickListener(v -> host.openGroupFilter());
        header.addView(filterPill);

        page.addView(header);

        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        devicesListContainer = ui.column();
        devicesListContainer.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(18));
        devicesListContainer.addOnLayoutChangeListener((v, left, top, right, bottom, ol, ot, orr, ob) -> {
            int width = right - left;
            if (width <= 0) return;
            int cols = width >= ui.dp(620) ? 2 : 1;
            if (cols != deviceColumns) {
                deviceColumns = cols;
                v.post(this::refreshDevices);
            }
        });
        scroll.addView(devicesListContainer);
        page.addView(scroll, new LayoutParams(-1, 0, 1));

        refreshDevices();
        return page;
    }

    void refreshDevices() {
        if (devicesListContainer == null) return;
        devicesListContainer.removeAllViews();
        previewCallbacks.clear();

        String server = host.serverKey();
        JSONArray all = host.recentRecords();
        String filter = host.recentFilter();
        JSONArray filtered = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject item = all.optJSONObject(i);
            if (item == null) continue;
            if (filter == null) {
                filtered.put(item);
            } else {
                Set<String> groups = RecentConnections.groups(item);
                if (filter.isEmpty() ? groups.isEmpty() : groups.contains(filter)) filtered.put(item);
            }
        }

        if (all.length() == 0) {
            buildQuickConnectCard(devicesListContainer);
            ui.gap(devicesListContainer, 24);
            LinearLayout empty = ui.column();
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(ui.dp(20), ui.dp(32), ui.dp(20), ui.dp(32));
            empty.addView(ui.icon("devices", 0xFFB6B6BB), ui.size(38, 38));
            ui.gap(empty, 12);
            TextView emptyTitle = ui.text(L10n.tr("暂无已保存的可控设备"), 16, true);
            emptyTitle.setGravity(Gravity.CENTER);
            empty.addView(emptyTitle);
            ui.gap(empty, 6);
            TextView hint = ui.text(L10n.tr("输入对端设备 ID 或 IP 地址连接后，设备会自动保存在这里，支持一键进入桌面、文件传输或终端。"), 13, false);
            hint.setTextColor(SECONDARY);
            hint.setGravity(Gravity.CENTER);
            hint.setLineSpacing(ui.dp(3), 1f);
            empty.addView(hint);
            devicesListContainer.addView(empty);
            return;
        }

        if (filtered.length() == 0) {
            TextView emptyGroup = ui.text(L10n.tr("该分组暂无设备"), 14, false);
            emptyGroup.setTextColor(SECONDARY);
            emptyGroup.setGravity(Gravity.CENTER);
            emptyGroup.setPadding(0, ui.dp(40), 0, ui.dp(40));
            devicesListContainer.addView(emptyGroup);
            return;
        }

        DeviceOverviewModel.GroupedDevices grouped = DeviceOverviewModel.partition(filtered,
                id -> host.isDeviceOnline(id) || id.contains(":"));

        if (!grouped.online.isEmpty()) {
            devicesListContainer.addView(sectionToggleHeader(
                    L10n.format("在线设备 {0}", grouped.online.size()), onlineExpanded, () -> {
                        onlineExpanded = !onlineExpanded;
                        refreshDevices();
                    }));
            if (onlineExpanded) {
                renderDeviceCards(server, grouped.online, true);
            }
        }

        if (!grouped.offline.isEmpty()) {
            if (!grouped.online.isEmpty()) ui.gap(devicesListContainer, 12);
            devicesListContainer.addView(sectionToggleHeader(
                    L10n.format("离线设备 {0}", grouped.offline.size()), offlineExpanded, () -> {
                        offlineExpanded = !offlineExpanded;
                        refreshDevices();
                    }));
            if (offlineExpanded) {
                renderDeviceCards(server, grouped.offline, false);
            }
        }
    }

    private View sectionToggleHeader(String title, boolean expanded, Runnable toggle) {
        LinearLayout row = ui.row();
        row.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8));
        TextView label = ui.text(title + (expanded ? "  ⌃" : "  ⌄"), 13, false);
        label.setTextColor(SECONDARY);
        row.addView(label);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> toggle.run());
        return row;
    }

    private void renderDeviceCards(String server, List<JSONObject> items, boolean onlineSection) {
        for (int i = 0; i < items.size(); i += deviceColumns) {
            LinearLayout row = ui.row();
            row.setGravity(Gravity.TOP);
            for (int c = 0; c < deviceColumns; c++) {
                View card = (i + c < items.size())
                        ? deviceCard(server, items.get(i + c), onlineSection)
                        : new View(getContext());
                LayoutParams lp = new LayoutParams(0, -2, 1);
                if (c > 0) lp.setMarginStart(ui.dp(12));
                row.addView(card, lp);
            }
            devicesListContainer.addView(row);
            ui.gap(devicesListContainer, 10);
        }
    }

    private View deviceCard(String server, JSONObject item, boolean onlineSection) {
        String id = item.optString("id");
        String platform = item.optString("platform");
        String title = RecentConnections.displayName(item);
        boolean directIp = id.contains(":");
        boolean liveOnline = host.isDeviceOnline(id);

        LinearLayout card = ui.row();
        card.setGravity(Gravity.CENTER_VERTICAL);
        ui.card(card, 14);
        card.setPadding(ui.dp(6), ui.dp(6), ui.dp(12), ui.dp(6));

        // Left 16:9 thumbnail
        FrameLayout thumb = new FrameLayout(getContext());
        thumb.setBackground(ui.background(platformColor(platform), 10));
        thumb.setClipToOutline(true);

        TextView fallbackLabel = ui.text(platformTitle(platform), 13, true);
        fallbackLabel.setTextColor(0xCCFFFFFF);
        fallbackLabel.setGravity(Gravity.CENTER);
        thumb.addView(fallbackLabel, new FrameLayout.LayoutParams(-1, -1));

        ImageView image = new ImageView(getContext());
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setVisibility(GONE);
        image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        thumb.addView(image, new FrameLayout.LayoutParams(-1, -1));

        Runnable load = () -> {
            if (!image.isAttachedToWindow()) return;
            Object token = new Object();
            image.setTag(token);
            image.setImageDrawable(null);
            image.setVisibility(GONE);
            fallbackLabel.setVisibility(VISIBLE);
            host.loadPreview(server, id, bitmap -> {
                if (image.getTag() != token || !image.isAttachedToWindow()) {
                    if (bitmap != null) bitmap.recycle();
                    return;
                }
                if (bitmap != null) {
                    image.setImageBitmap(bitmap);
                    image.setVisibility(VISIBLE);
                    fallbackLabel.setVisibility(GONE);
                }
            });
        };
        previewCallbacks.add(load);
        image.addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { load.run(); }
            @Override public void onViewDetachedFromWindow(View v) { image.setTag(null); }
        });
        if (image.isAttachedToWindow()) load.run();

        // Top-left status badge inside thumbnail
        LinearLayout statusPill = ui.row();
        statusPill.setPadding(ui.dp(6), ui.dp(2), ui.dp(6), ui.dp(2));
        statusPill.setBackground(ui.background(0xB314161A, 10));
        View dot = new View(getContext());
        int dotColor = liveOnline ? 0xFF34C759 : directIp ? 0xFF60A5FA : 0xFF9CA3AF;
        dot.setBackground(ui.background(dotColor, 3));
        statusPill.addView(dot, ui.size(6, 6));
        statusPill.addView(new View(getContext()), ui.size(4, 1));
        TextView statusText = ui.text(
                directIp ? "IP" : (liveOnline ? L10n.tr("在线") : L10n.tr("离线")), 10, true);
        statusText.setTextColor(Color.WHITE);
        statusPill.addView(statusText);
        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        pillLp.setMargins(ui.dp(5), ui.dp(5), 0, 0);
        thumb.addView(statusPill, pillLp);

        card.addView(thumb, ui.size(126, 71));

        // Middle details column
        LinearLayout info = ui.column();
        info.setPadding(ui.dp(12), ui.dp(4), ui.dp(6), ui.dp(4));
        TextView nameView = ui.text(title, 15, true);
        nameView.setSingleLine();
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(nameView);
        ui.gap(info, 6);

        LinearLayout meta = ui.row();
        meta.addView(osBadgeView(platform, onlineSection && (liveOnline || directIp)), ui.size(18, 18));
        meta.addView(new View(getContext()), ui.size(6, 1));

        String idLabel = directIp ? id : MainActivity.formatId(id);
        TextView sub = ui.text(idLabel, 11, false);
        sub.setTextColor(SECONDARY);
        sub.setSingleLine();
        sub.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(sub, new LayoutParams(0, -2, 1));

        if (item.optBoolean("remember")) {
            View key = ui.icon("key", SECONDARY);
            key.setContentDescription(L10n.tr("已保存密码"));
            LayoutParams kp = ui.size(11, 11);
            kp.setMarginStart(ui.dp(4));
            meta.addView(key, kp);
        }
        info.addView(meta);
        card.addView(info, new LayoutParams(0, -2, 1));

        TextView chevron = ui.text("›", 20, false);
        chevron.setTextColor(0xFFA1A1AA);
        card.addView(chevron);

        String availability = directIp ? "IP" : (liveOnline ? L10n.tr("在线") : L10n.tr("离线"));
        card.setContentDescription(title + "，" + availability);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> host.openDeviceDetail(item));
        card.setOnLongClickListener(v -> {
            host.showDeviceActions(server, item);
            return true;
        });
        return card;
    }

    private View osBadgeView(String platform, boolean activeAccent) {
        if ("windows".equals(platform)) {
            int color = activeAccent ? 0xFF1D7AFC : 0xFFA1A1AA;
            return new View(getContext()) {
                private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas canvas) {
                    paint.setColor(color);
                    float s = getWidth() / 18f;
                    canvas.drawRoundRect(0, 0, getWidth(), getHeight(), 4 * s, 4 * s, paint);
                    paint.setColor(Color.WHITE);
                    canvas.drawRect(4.2f * s, 4.2f * s, 8.3f * s, 8.3f * s, paint);
                    canvas.drawRect(9.7f * s, 4.2f * s, 13.8f * s, 8.3f * s, paint);
                    canvas.drawRect(4.2f * s, 9.7f * s, 8.3f * s, 13.8f * s, paint);
                    canvas.drawRect(9.7f * s, 9.7f * s, 13.8f * s, 13.8f * s, paint);
                }
            };
        }
        int bgColor = !activeAccent ? 0xFFA1A1AA
                : "macos".equals(platform) ? 0xFF6D28D9
                : "linux".equals(platform) ? 0xFFD97706
                : 0xFF475569;
        FrameLayout badge = new FrameLayout(getContext());
        badge.setBackground(ui.background(bgColor, 4));
        badge.addView(ui.icon("linux".equals(platform) ? "terminal" : "display", Color.WHITE),
                new FrameLayout.LayoutParams(ui.dp(12), ui.dp(12), Gravity.CENTER));
        return badge;
    }

    private View buildAssistTab() {
        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(24));

        TextView title = ui.text(L10n.tr("远程协助"), 24, true);
        content.addView(title);
        ui.gap(content, 16);

        buildQuickConnectCard(content);
        ui.gap(content, 18);

        LinearLayout statusCard = ui.column();
        ui.card(statusCard, 16);

        LinearLayout sigRow = ui.row();
        sigRow.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        sigRow.addView(ui.text(L10n.tr("服务器状态"), 15, false), new LayoutParams(0, -2, 1));
        signalBadgeView = ui.text("", 12, true);
        signalBadgeView.setGravity(Gravity.CENTER);
        signalBadgeView.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
        signalBadgeView.setOnClickListener(v -> host.onSignalBadgeClick());
        sigRow.addView(signalBadgeView);
        statusCard.addView(sigRow);
        ui.divider(statusCard);

        LinearLayout fingerprintRow = ui.row();
        fingerprintRow.setPadding(ui.dp(16), ui.dp(14), ui.dp(12), ui.dp(14));
        fingerprintRow.addView(ui.text(L10n.tr("本机配对信息"), 15, false), new LayoutParams(0, -2, 1));
        TextView viewText = ui.text(L10n.tr("查看指纹"), 13, false);
        viewText.setTextColor(SECONDARY);
        fingerprintRow.addView(viewText);
        TextView arrow = ui.text(" ›", 20, false);
        arrow.setTextColor(0xFFB7B7BD);
        fingerprintRow.addView(arrow);
        fingerprintRow.setClickable(true);
        fingerprintRow.setFocusable(true);
        fingerprintRow.setOnClickListener(v -> host.openPairingInfo());
        statusCard.addView(fingerprintRow);

        content.addView(statusCard);
        scroll.addView(content);
        return scroll;
    }

    private void buildQuickConnectCard(LinearLayout parent) {
        LinearLayout connection = ui.column();
        connection.setPadding(ui.dp(18), ui.dp(18), ui.dp(18), ui.dp(18));
        parent.addView(ui.shadowCard(connection, 18));

        connection.addView(ui.text(L10n.tr("连接远程桌面"), 18, true));
        ui.gap(connection, 6);
        TextView hint = ui.text(L10n.tr("输入 9 位设备 ID，或局域网 IP:端口 / 域名"), 12, false);
        hint.setTextColor(SECONDARY);
        connection.addView(hint);
        ui.gap(connection, 14);

        LinearLayout entry = ui.row();
        connection.addView(entry, ui.size(-1, 52));

        EditText input = new EditText(getContext());
        input.setHint(L10n.tr("设备 ID、IP 或域名"));
        input.setContentDescription(L10n.tr("设备 ID、IP 或域名"));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(input.getImeOptions() | EditorInfo.IME_FLAG_FORCE_ASCII);
        input.setSingleLine(true);
        input.setTextSize(18);
        input.setTextColor(INK);
        input.setHintTextColor(SECONDARY);
        input.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        GradientDrawable idleShape = ui.background(BACKGROUND, 12);
        idleShape.setStroke(ui.dp(1), LINE);
        input.setBackground(idleShape);
        input.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        input.setOnFocusChangeListener((view, focused) -> {
            GradientDrawable shape = ui.background(BACKGROUND, 12);
            shape.setStroke(ui.dp(focused ? 2 : 1), focused ? BLUE : LINE);
            input.setBackground(shape);
        });
        input.setText(MainActivity.formatId(savedAssistText));
        assistRemoteInput = input;
        entry.addView(input, new LayoutParams(0, -1, 1));

        TextView connectBtn = ui.primary(L10n.tr("连接"), () -> {
            String raw = input.getText().toString().trim();
            String normalized = raw.matches("[0-9 ]+") ? raw.replace(" ", "") : raw;
            host.connectWithId(normalized);
        });
        connectBtn.setContentDescription(L10n.tr("连接"));
        LayoutParams btnLp = ui.size(92, 52);
        btnLp.setMarginStart(ui.dp(10));
        entry.addView(connectBtn, btnLp);

        Runnable updateBtn = () -> {
            String raw = input.getText().toString().trim();
            boolean ok = !(raw.matches("[0-9 ]+") ? raw.replace(" ", "") : raw).isEmpty();
            connectBtn.setEnabled(ok);
            connectBtn.setAlpha(ok ? 1f : 0.45f);
        };
        updateBtn.run();
        input.addTextChangedListener(new TextWatcher() {
            boolean editing;
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { updateBtn.run(); }
            @Override public void afterTextChanged(Editable value) {
                if (editing) return;
                String formatted = MainActivity.formatId(value.toString());
                savedAssistText = formatted;
                if (!formatted.equals(value.toString())) {
                    editing = true;
                    int cursor = input.getSelectionStart();
                    int digits = value.subSequence(0, Math.max(0, cursor)).toString().replaceAll("[^0-9]", "").length();
                    input.setText(formatted);
                    input.setSelection(Math.min(formatted.length(), digits + Math.max(0, digits - 1) / 3));
                    editing = false;
                }
            }
        });
    }

    private View buildMeTab() {
        ScrollView scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(24));

        TextView title = ui.text(L10n.tr("我的"), 24, true);
        content.addView(title);
        ui.gap(content, 16);

        // Identity Card
        LinearLayout idCard = ui.row();
        idCard.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
        content.addView(ui.shadowCard(idCard, 18));

        FrameLayout avatar = new FrameLayout(getContext());
        avatar.setBackground(ui.background(0xFFE8F1FF, 22));
        avatar.addView(ui.icon("user", BLUE), new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.CENTER));
        idCard.addView(avatar, ui.size(44, 44));
        idCard.addView(new View(getContext()), ui.size(14, 1));

        LinearLayout idTexts = ui.column();
        idTexts.addView(ui.text("CrossDesk Mobile", 16, true));
        ui.gap(idTexts, 4);
        meIdentityView = ui.text("", 12, false);
        meIdentityView.setTextColor(SECONDARY);
        meIdentityView.setTextIsSelectable(true);
        idTexts.addView(meIdentityView);
        idCard.addView(idTexts, new LayoutParams(0, -2, 1));

        TextView copyBtn = ui.action(L10n.tr("复制"), BLUE, host::copyLocalIdentity);
        copyBtn.setTextSize(13);
        idCard.addView(copyBtn, ui.size(-2, 36));

        ui.gap(content, 18);

        // Menu items card
        LinearLayout menuCard = ui.column();
        ui.card(menuCard, 16);

        meAnnouncementDot = meMenuRow(menuCard, "envelope", L10n.tr("通知公告"), "", host::openAnnouncements);
        ui.divider(menuCard);
        meMenuRow(menuCard, "settings", L10n.tr("会话与外设设置"), L10n.tr("鼠标/键盘/解锁/服务器"), host::openSettings);
        ui.divider(menuCard);
        meMenuRow(menuCard, "key", L10n.tr("本机配对信息"), L10n.tr("查看指纹"), host::openPairingInfo);
        ui.divider(menuCard);
        meMenuRow(menuCard, "shield", L10n.tr("隐私与授权"),
                host.hasNetworkConsent() ? L10n.tr("已授权") : L10n.tr("未授权"), host::openPrivacyPage);
        ui.divider(menuCard);
        meUpdateDot = meMenuRow(menuCard, "chart", L10n.tr("关于 CrossDesk"), "", host::openAbout);

        content.addView(menuCard);
        scroll.addView(content);
        return scroll;
    }

    private TextView meMenuRow(LinearLayout parent, String iconName, String title, String detail, Runnable action) {
        LinearLayout item = ui.row();
        item.setPadding(ui.dp(16), ui.dp(14), ui.dp(12), ui.dp(14));
        item.setMinimumHeight(ui.dp(50));
        item.addView(ui.icon(iconName, INK), ui.size(20, 20));
        item.addView(new View(getContext()), ui.size(12, 1));
        item.addView(ui.text(title, 15, false), new LayoutParams(0, -2, 1));
        if (!detail.isEmpty()) {
            TextView d = ui.text(detail, 12, false);
            d.setTextColor(SECONDARY);
            item.addView(d);
            item.addView(new View(getContext()), ui.size(6, 1));
        }
        TextView badge = ui.text("", 10, true);
        badge.setTextColor(Color.WHITE);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(ui.background(RED, 8));
        badge.setVisibility(GONE);
        badge.setPadding(ui.dp(5), 0, ui.dp(5), 0);
        item.addView(badge, ui.size(-2, 16));
        item.addView(new View(getContext()), ui.size(4, 1));
        TextView chev = ui.text("›", 20, false);
        chev.setTextColor(0xFFB7B7BD);
        item.addView(chev);
        item.setClickable(true);
        item.setFocusable(true);
        item.setOnClickListener(v -> action.run());
        parent.addView(item);
        return badge;
    }

    void refreshDynamicStatus() {
        renderSignaling(host.hasNetworkConsent(), host.signalState(), host.signalError(), host.localIdentity());
        renderNoticesAndUpdates(host.unreadAnnouncements(), host.hasAppUpdate());
        renderPreviews();
    }

    void renderSignaling(boolean consent, int state, String error, String localId) {
        boolean connected = consent && error.isEmpty() && state == 1;
        String label;
        int tint;
        int background;
        if (!consent) {
            label = L10n.tr("等待隐私授权");
            tint = 0xFFB76A00;
            background = 0xFFFFEBD2;
        } else if (!error.isEmpty()) {
            label = error.contains("TLS") ? L10n.tr("证书校验失败 · 点击重试") : L10n.tr("连接失败 · 点击重试");
            tint = RED;
            background = 0xFFFFE8E6;
        } else if (connected) {
            label = L10n.tr("已连接服务器");
            tint = GREEN;
            background = 0xFFE5F4E8;
        } else {
            label = state == 0 ? L10n.tr("正在连接服务器…")
                    : (state == 4 ? L10n.tr("正在重连服务器…") : L10n.tr("未连接服务器 · 点击重试"));
            tint = 0xFFB76A00;
            background = 0xFFFFEBD2;
        }
        if (signalBadgeView != null) {
            signalBadgeView.setText(label);
            signalBadgeView.setTextColor(tint);
            signalBadgeView.setBackground(ui.background(background, 14));
        }
        if (meIdentityView != null) {
            meIdentityView.setText(!consent ? L10n.tr("完成隐私授权后登记本机身份")
                    : !localId.isEmpty() ? L10n.format("本机 ID  {0}", MainActivity.formatId(localId))
                    : !error.isEmpty() ? error : L10n.tr("正在获取本机 ID…"));
        }
    }

    void renderNoticesAndUpdates(int unread, boolean updateAvailable) {
        if (meAnnouncementDot != null) {
            meAnnouncementDot.setText(unread > 99 ? "99+" : String.valueOf(unread));
            meAnnouncementDot.setVisibility(unread > 0 ? VISIBLE : GONE);
        }
        if (meUpdateDot != null) {
            meUpdateDot.setText(L10n.tr("新"));
            meUpdateDot.setVisibility(updateAvailable ? VISIBLE : GONE);
        }
        if (bottomMeDot != null) {
            bottomMeDot.setVisibility((unread > 0 || updateAvailable) ? VISIBLE : GONE);
        }
    }

    void renderPreviews() {
        for (Runnable cb : previewCallbacks) cb.run();
    }

    static int platformColor(String platform) {
        if ("windows".equals(platform)) return 0xFF2563EB;
        if ("macos".equals(platform)) return 0xFF7C3AED;
        if ("linux".equals(platform)) return 0xFFB45309;
        return 0xFF4B5563;
    }

    static String platformTitle(String platform) {
        if ("windows".equals(platform)) return "Windows";
        if ("macos".equals(platform)) return "macOS";
        if ("linux".equals(platform)) return "Linux";
        return L10n.tr("远程电脑");
    }
}
