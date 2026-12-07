package cn.crossdesk.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONObject;
import java.util.List;
import java.util.function.Consumer;

import static cn.crossdesk.mobile.MobileUi.*;

/**
 * UU-Remote inspired Device Detail page with 16:9 preview + centered "进入桌面 >",
 * 4 quick actions ("文件传输", "观看模式", "终端", "更多"), and customizable "快速启动" tiles.
 */
@android.annotation.SuppressLint("ViewConstructor")
final class DeviceDetailView extends LinearLayout {
    interface Host {
        void onBack();
        void onMoreActions();
        void onEnterDesktop();
        void onFileTransfer();
        void onWatchOnly();
        void onTerminal();
        void onQuickLaunch(DeviceOverviewModel.QuickLaunchItem item);
        void onRemoveQuickLaunch(DeviceOverviewModel.QuickLaunchItem item);
        void onAddQuickLaunch();
        void loadPreview(Consumer<Bitmap> callback);
        List<DeviceOverviewModel.QuickLaunchItem> quickLaunchItems();
    }

    private final MobileUi ui;
    private final Host host;
    private final LinearLayout quickContainer;
    private ImageView previewImage;
    private TextView previewFallback;
    private View onlineDot;
    private TextView onlineText;
    private final boolean directIp;

    DeviceDetailView(Context context, MobileUi ui, JSONObject item, boolean online, Host host) {
        super(context);
        this.ui = ui;
        this.host = host;
        String id = item.optString("id");
        String platform = item.optString("platform");
        String title = RecentConnections.displayName(item);
        this.directIp = id.contains(":");

        setOrientation(VERTICAL);
        setBackgroundColor(BACKGROUND);

        // Top Bar: < [● 在线] CHIQIANGLI  ⋮
        LinearLayout topBar = ui.row();
        topBar.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        topBar.addView(ui.iconButton("back", L10n.tr("返回"), host::onBack), ui.size(42, 42));
        topBar.addView(new View(context), ui.size(8, 1));

        LinearLayout statusPill = ui.row();
        statusPill.setPadding(ui.dp(9), ui.dp(4), ui.dp(10), ui.dp(4));
        statusPill.setBackground(ui.background(0xFF1C1F26, 12));
        onlineDot = new View(context);
        onlineDot.setBackground(ui.background(dotColor(online), 4));
        statusPill.addView(onlineDot, ui.size(7, 7));
        statusPill.addView(new View(context), ui.size(5, 1));
        onlineText = ui.text(statusLabel(online), 11, true);
        onlineText.setTextColor(Color.WHITE);
        statusPill.addView(onlineText);
        topBar.addView(statusPill);
        topBar.addView(new View(context), ui.size(10, 1));

        TextView nameLabel = ui.text(title, 18, true);
        nameLabel.setSingleLine();
        nameLabel.setEllipsize(TextUtils.TruncateAt.END);
        topBar.addView(nameLabel, new LayoutParams(0, -2, 1));

        TextView moreBtn = ui.action("⋮", INK, host::onMoreActions);
        moreBtn.setTextSize(20);
        moreBtn.setContentDescription(L10n.tr("更多操作"));
        topBar.addView(moreBtn, ui.size(42, 42));
        addView(topBar, ui.size(-1, 54));

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(24));

        // Unified 16:9 preview + 4-action bar card
        LinearLayout heroCard = ui.column();
        FrameLayout cardWrapper = ui.shadowCard(heroCard, 16);
        body.addView(cardWrapper);

        FrameLayout previewBox = new FrameLayout(context) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w) * 9 / 16, MeasureSpec.EXACTLY));
            }
        };
        previewBox.setBackgroundColor(HomeDevicesView.platformColor(platform));
        previewFallback = ui.text(HomeDevicesView.platformTitle(platform), 20, true);
        previewFallback.setTextColor(0xD8FFFFFF);
        previewFallback.setGravity(Gravity.CENTER);
        previewBox.addView(previewFallback, new FrameLayout.LayoutParams(-1, -1));

        previewImage = new ImageView(context);
        previewImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        previewImage.setVisibility(GONE);
        previewImage.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        previewBox.addView(previewImage, new FrameLayout.LayoutParams(-1, -1));

        View scrim = new View(context);
        GradientDrawable grad = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x18000000, 0x7A000000});
        scrim.setBackgroundColor(Color.TRANSPARENT);
        scrim.setBackground(grad);
        previewBox.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        TextView enterDesktop = ui.text(L10n.tr("进入桌面 ›"), 16, true);
        enterDesktop.setTextColor(Color.WHITE);
        enterDesktop.setPadding(ui.dp(18), ui.dp(9), ui.dp(16), ui.dp(9));
        enterDesktop.setBackground(ui.background(0x7A10141C, 20));
        enterDesktop.setContentDescription(L10n.tr("进入远程桌面"));
        FrameLayout.LayoutParams enterLp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        enterLp.bottomMargin = ui.dp(28);
        previewBox.addView(enterDesktop, enterLp);

        String subInfo = (directIp ? id : MainActivity.formatId(id))
                + (platform.isEmpty() ? "" : " · " + HomeDevicesView.platformTitle(platform));
        TextView infoTag = ui.text(subInfo, 11, false);
        infoTag.setTextColor(0xDDFFFFFF);
        FrameLayout.LayoutParams infoLp = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.BOTTOM);
        infoLp.setMargins(ui.dp(12), 0, ui.dp(12), ui.dp(8));
        previewBox.addView(infoTag, infoLp);

        previewBox.setClickable(true);
        previewBox.setFocusable(true);
        previewBox.setOnClickListener(v -> host.onEnterDesktop());
        heroCard.addView(previewBox, new LayoutParams(-1, -2));

        // 4 action buttons below preview
        LinearLayout actionsRow = ui.row();
        actionsRow.setBackgroundColor(Color.WHITE);
        actionsRow.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), ui.dp(12));
        actionsRow.addView(actionButton("folder", L10n.tr("文件传输"), host::onFileTransfer), new LayoutParams(0, -2, 1));
        actionsRow.addView(actionButton("monitor_eye", L10n.tr("观看模式"), host::onWatchOnly), new LayoutParams(0, -2, 1));
        actionsRow.addView(actionButton("terminal", L10n.tr("终端"), host::onTerminal), new LayoutParams(0, -2, 1));
        actionsRow.addView(actionButton("grid", L10n.tr("更多"), host::onMoreActions), new LayoutParams(0, -2, 1));
        heroCard.addView(actionsRow);

        ui.gap(body, 22);
        body.addView(ui.text(L10n.tr("快速启动"), 16, true));
        ui.gap(body, 12);

        quickContainer = ui.column();
        body.addView(quickContainer);

        scroll.addView(body);
        addView(scroll, new LayoutParams(-1, 0, 1));

        loadPreview();
        renderQuickLaunch();
    }

    private View actionButton(String iconName, String label, Runnable click) {
        LinearLayout box = ui.column();
        box.setGravity(Gravity.CENTER);
        box.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        box.addView(ui.icon(iconName, INK), ui.size(21, 21));
        ui.gap(box, 6);
        TextView text = ui.text(label, 12, false);
        text.setTextColor(INK);
        text.setGravity(Gravity.CENTER);
        text.setMaxLines(1);
        text.setAutoSizeTextTypeUniformWithConfiguration(10, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        box.addView(text);
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(label);
        box.setOnClickListener(v -> click.run());
        return box;
    }

    void updateOnline(boolean online) {
        onlineDot.setBackground(ui.background(dotColor(online), 4));
        onlineText.setText(statusLabel(online));
    }

    void loadPreview() {
        previewImage.setImageDrawable(null);
        previewImage.setVisibility(GONE);
        previewFallback.setVisibility(VISIBLE);
        host.loadPreview(bitmap -> {
            if (!isAttachedToWindow()) {
                if (bitmap != null) bitmap.recycle();
                return;
            }
            if (bitmap != null) {
                previewImage.setImageBitmap(bitmap);
                previewImage.setVisibility(VISIBLE);
                previewFallback.setVisibility(GONE);
            }
        });
    }

    void renderQuickLaunch() {
        quickContainer.removeAllViews();
        List<DeviceOverviewModel.QuickLaunchItem> items = host.quickLaunchItems();

        if (!items.isEmpty()) {
            for (int i = 0; i < items.size(); i += 2) {
                LinearLayout row = ui.row();
                row.setGravity(Gravity.TOP);
                for (int c = 0; c < 2; c++) {
                    View tile = (i + c < items.size())
                            ? quickLaunchTile(items.get(i + c))
                            : new View(getContext());
                    LayoutParams lp = new LayoutParams(0, -2, 1);
                    if (c > 0) lp.setMarginStart(ui.dp(10));
                    row.addView(tile, lp);
                }
                quickContainer.addView(row);
                ui.gap(quickContainer, 10);
            }
        }

        // Dashed "+ 添加应用" card (full height when empty, matching UU design)
        LinearLayout addBox = ui.column();
        addBox.setGravity(Gravity.CENTER);
        GradientDrawable dashed = new GradientDrawable();
        dashed.setColor(items.isEmpty() ? Color.TRANSPARENT : Color.WHITE);
        dashed.setCornerRadius(ui.dp(14));
        dashed.setStroke(ui.dp(1), 0xFFD0D5DD, ui.dp(6), ui.dp(4));
        addBox.setBackground(dashed);
        addBox.setMinimumHeight(ui.dp(items.isEmpty() ? 220 : 88));
        addBox.setPadding(ui.dp(16), ui.dp(18), ui.dp(16), ui.dp(18));

        FrameLayout plusCircle = new FrameLayout(getContext());
        plusCircle.setBackground(ui.background(0xFFE5E7EB, 24));
        plusCircle.addView(ui.icon("plus", SECONDARY), new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
        addBox.addView(plusCircle, ui.size(46, 46));
        ui.gap(addBox, 10);
        TextView addLabel = ui.text(L10n.tr("添加应用"), 14, false);
        addLabel.setTextColor(SECONDARY);
        addBox.addView(addLabel);

        addBox.setClickable(true);
        addBox.setFocusable(true);
        addBox.setContentDescription(L10n.tr("添加快速启动应用"));
        addBox.setOnClickListener(v -> host.onAddQuickLaunch());
        quickContainer.addView(addBox, new LayoutParams(-1, -2));
    }

    private View quickLaunchTile(DeviceOverviewModel.QuickLaunchItem item) {
        LinearLayout tile = ui.row();
        tile.setGravity(Gravity.CENTER_VERTICAL);
        ui.card(tile, 12);
        tile.setPadding(ui.dp(12), ui.dp(12), ui.dp(10), ui.dp(12));

        String iconName = "terminal".equals(item.action) ? "terminal"
                : "explorer".equals(item.action) ? "folder"
                : "taskmgr".equals(item.action) ? "chart" : "shortcuts";
        FrameLayout iconBg = new FrameLayout(getContext());
        iconBg.setBackground(ui.background(0xFFEAF2FF, 10));
        iconBg.addView(ui.icon(iconName, BLUE), new FrameLayout.LayoutParams(ui.dp(18), ui.dp(18), Gravity.CENTER));
        tile.addView(iconBg, ui.size(34, 34));
        tile.addView(new View(getContext()), ui.size(10, 1));

        LinearLayout texts = ui.column();
        TextView label = ui.text(L10n.tr(item.label), 13, true);
        label.setSingleLine();
        label.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(label);
        if (!item.command.isEmpty()) {
            TextView cmd = ui.text(item.command, 11, false);
            cmd.setTextColor(SECONDARY);
            cmd.setSingleLine();
            cmd.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(cmd);
        }
        tile.addView(texts, new LayoutParams(0, -2, 1));

        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setOnClickListener(v -> host.onQuickLaunch(item));
        tile.setOnLongClickListener(v -> {
            host.onRemoveQuickLaunch(item);
            return true;
        });
        return tile;
    }

    private int dotColor(boolean online) {
        return online ? 0xFF34C759 : directIp ? 0xFF60A5FA : 0xFF9CA3AF;
    }

    private String statusLabel(boolean online) {
        return directIp ? "IP" : (online ? L10n.tr("在线") : L10n.tr("离线"));
    }
}
