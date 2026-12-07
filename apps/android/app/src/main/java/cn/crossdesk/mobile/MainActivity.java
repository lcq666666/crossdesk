package cn.crossdesk.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Bundle;
import android.text.*;
import android.text.method.PasswordTransformationMethod;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static cn.crossdesk.mobile.MobileUi.*;

public final class MainActivity extends Activity implements NativeSession.Listener {
    private MobileUi ui;
    private PageHost pageHost;
    private AboutPages aboutPages;
    private AppUpdateChecker appUpdates;
    private View aboutUpdateDot, aboutUpdateRow;
    private TextView aboutUpdateLabel;
    private boolean navigatingBack;
    private FrameLayout canvas, safeArea;
    private LinearLayout root;
    private EditText remote;
    private HomeDevicesView homeView;
    private DeviceDetailView detailView;
    private JSONObject detailDevice;
    private String homeTab = HomeDevicesView.TAB_DEVICES;
    private String homeAssistDraft = "";
    private boolean pendingConnectViewOnly, postConnectActionScheduled;
    private String pendingPostConnectAction = "";
    private final AutoKeyboardTrigger autoKeyboardTrigger = new AutoKeyboardTrigger();
    private final Runnable autoKeyboardSettleTask = this::pollAutoKeyboardSettle;
    private WindowsUnlockStore unlockStore;
    private AlertDialog windowsUnlockDialog;
    private boolean windowsUnlockAttemptedAuto, windowsUnlockRejectedOnce, savePendingUnlockPassword, pendingUnlockFromPreset;
    private boolean pinAutoAttemptedForCurrentLock, pinUnlockSuccessPending, pointerCaptureNotified;
    private Runnable pinUnlockTask;
    private static final String PIN_ACCOUNT = "__windows_hello_pin__";
    private String pendingUnlockNonce = "", pendingUnlockHostKey = "", pendingUnlockAccount = "", pendingUnlockCandidate = "";
    private TextView status, identitySummary;
    private AnnouncementInbox announcementInbox;
    private AnnouncementView announcementView;
    private View announcementRefresh;
    private String announcementServer="";
    private static final String MOUSE_BAR_FOLLOWS_POINTER = "mouseBarFollowsPointer";
    private static final String FIXED_PICTURE = "fixedPicture";
    private static final String RIGHT_CTRL_AS_WIN = "rightCtrlAsWin", ALT_CAPS_AS_ALT_TAB = "altCapsAsAltTab";
    private SharedPreferences preferences;
    private RecentConnections history;
    private final RecentConnectionPresence recentPresence=new RecentConnectionPresence();
    private String recentFilter, recentFilterServer;
    private final Runnable presenceTick=new Runnable(){public void run(){
        if(!recentPresence.isConnected())return;
        recentPresence.maintain(android.os.SystemClock.elapsedRealtime());
        mainHandler.postDelayed(this,1000);
    }};
    private RemotePreviewStore previews;
    private RemotePreviewStore.Capture previewCapture;
    private boolean previewCopying,updatingPreviewSwitch;
    private int previewAttempts;
    private Switch previewSwitch;
    private TextView clearPreviewsButton,previewCleanupError;
    private AlertDialog previewDialog;
    private final java.util.List<Runnable> previewCards=new java.util.ArrayList<>();
    private final Runnable previewChanged=this::renderPreviews;
    private NativeSession session, signaling;
    private final android.net.ConnectivityManager.NetworkCallback signalingNetwork =
        new android.net.ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(android.net.Network network) {
                runOnUiThread(() -> verifySignaling());
            }
        };
    private void verifySignaling() {
        if (signaling != null) signaling.verifySignaling();
        if (session != null && session != signaling) session.verifySignaling();
    }
    private String signalingServer="", localIdentity="", signalError="";
    private int signalState=-1;
    private boolean foreground, resumed;
    private boolean keyboardCaptureRequested;
    private boolean pictureInPictureUi;
    private boolean enteredPictureInPicture;
    private BackgroundSession backgroundSession;
    private int videoWidth,videoHeight;
    private final RemotePictureInPicture pictureInPicture=new RemotePictureInPicture();
    private RemoteVideoView video;
    private SessionControls controls;
    private Dialog passwordDialog, progressDialog, privacyDialog;
    private AlertDialog disconnectDialog;
    private AlertDialog connectionDialog;
    private String pendingConnectionMessage="";
    private AlertDialog remoteUpdateDialog;
    private AlertDialog privacyUnlockDialog;
    private RemoteVersionCheck remoteVersionCheck;
    private String host, connectedRemote="", hostPlatform="", remoteClipboard="", pendingPassword="", page="home";
    private int port,selectedDisplay;
    private JSONArray displays=new JSONArray();
    private boolean muted,ready,rememberPassword;
    private boolean remoteServiceAvailable;
    private static final int PICK_FILE=41,SAVE_FILE=42;
    private NativeSession documentSession;
    private java.io.File receivedFile,documentToSave;
    private final Runnable documentTimeout=()->{if(documentSession!=null&&!foreground)end(L10n.tr("文件选择已超时，会话已结束"));};
    private RemoteVideoSettings videoSettings=new RemoteVideoSettings(1);
    private SharedPreferences sessionDefaults;
    private final android.os.Handler mainHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable videoSettingsTimeout;
    private RemoteDisplayResolutions displayResolutions=new RemoteDisplayResolutions();
    private Runnable displayResolutionTimeout;
    private final RemotePhysicalKeyboard physicalKeyboard = new RemotePhysicalKeyboard((code, down) -> {
        if (session != null) session.key(code, down);
    });
    private final InputManager.InputDeviceListener inputDevices = new InputManager.InputDeviceListener() {
        @Override public void onInputDeviceAdded(int id) { refreshHardwareKeyboardPresence(); syncPointerCapture(); }
        @Override public void onInputDeviceChanged(int id) { refreshHardwareKeyboardPresence(); syncPointerCapture(); }
        @Override public void onInputDeviceRemoved(int id) {
            physicalKeyboard.releaseDevice(id);
            if (video != null) video.inputDeviceRemoved(id);
            refreshHardwareKeyboardPresence();
            syncPointerCapture();
        }
    };
    private boolean hasAttachedHardwareMouse() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice dev = InputDevice.getDevice(id);
            if (dev != null && !dev.isVirtual()
                    && ((dev.getSources() & InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
                            || (dev.getSources() & InputDevice.SOURCE_TOUCHPAD) == InputDevice.SOURCE_TOUCHPAD
                            || (dev.getSources() & InputDevice.SOURCE_MOUSE_RELATIVE) == InputDevice.SOURCE_MOUSE_RELATIVE)) {
                return true;
            }
        }
        return false;
    }
    private void refreshHardwareKeyboardPresence() {
        autoKeyboardTrigger.setHardwareKeyboardAttached(hasAttachedHardwareKeyboard());
    }
    private boolean hasAttachedHardwareKeyboard() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice dev = InputDevice.getDevice(id);
            if (dev != null && !dev.isVirtual()
                    && dev.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC
                    && (dev.getSources() & InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD) {
                return true;
            }
        }
        return false;
    }
    private Runnable backAction;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getSystemService(InputManager.class).registerInputDeviceListener(inputDevices, null);
        getSystemService(android.net.ConnectivityManager.class).registerDefaultNetworkCallback(signalingNetwork);
        ui=new MobileUi(this);history=new RecentConnections(this);
        pageHost=new PageHost(this);setContentView(pageHost);
        // Session menus, editors and view-only mode can change within the
        // same window. Observe the activity tree once across reconnections.
        if (Build.VERSION.SDK_INT >= 36 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
            pageHost.getViewTreeObserver().addOnGlobalLayoutListener(this::syncKeyboardCapture);
            pageHost.getViewTreeObserver().addOnGlobalFocusChangeListener((old, next) -> syncKeyboardCapture());
        }
        preferences=getSharedPreferences("settings",MODE_PRIVATE);host=preferences.getString("host","api.crossdesk.cn");port=preferences.getInt("port",9099);
        unlockStore=new WindowsUnlockStore(new SecretStore(this));
        syncPhysicalKeyboardPrefs(preferences);
        refreshHardwareKeyboardPresence();
        recentPresence.sender=ids->{if(signaling!=null&&!signaling.isClosed())signaling.presenceRequest(ids);};
        recentPresence.changed=this::renderRecentConnections;
        sessionDefaults = preferences;
        remoteVersionCheck=new RemoteVersionCheck(this::showRemoteUpdate);
        appUpdates=new AppUpdateChecker(applicationVersion(),this::renderAppUpdates);
        previews=RemotePreviewStore.get(this);previews.addListener(previewChanged);previews.enforceConsent();
        announcementInbox=new AnnouncementInbox(new java.io.File(getNoBackupFilesDir(),"AnnouncementReads"));
        announcementInbox.sender=(request,id)->{if(signaling!=null&&!signaling.isClosed())signaling.announcementRequest(request,id);else announcementInbox.failed(id);};
        announcementInbox.changed=this::renderAnnouncements;
        home("");
    }
    private int dp(float value){return ui.dp(value);}
    private LinearLayout column(){return ui.column();}
    private LinearLayout row(){return ui.row();}
    private TextView text(String title,int size,boolean bold){return ui.text(title,size,bold);}
    private String serverKey(){return host+":"+port;}
    private void toast(String value){Toast.makeText(this,value,Toast.LENGTH_SHORT).show();}
    private void hideKeyboard(){((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(),0);root.clearFocus();}
    // Legacy inset handling also includes the IME on non-session pages. The
    // decor-fitting call below is restricted to Android 11–14.
    @SuppressWarnings("deprecation")
    private void installRoot(String nextPage,boolean dark){
        PageHost.Motion motion=PageHost.Motion.NONE;
        if(canvas!=null&&foreground&&!page.equals(nextPage)){
            if(nextPage.equals("session"))motion=PageHost.Motion.SESSION_IN;
            else if(page.equals("session"))motion=PageHost.Motion.SESSION_OUT;
            else motion=navigatingBack||nextPage.equals("home")?PageHost.Motion.POP:PageHost.Motion.PUSH;
        }
        if(root!=null)hideKeyboard();page=nextPage;
        syncKeyboardCapture();
        // Remote controls own the IME inset. Android 11–14 otherwise also resize
        // the content, unlike Android 15's enforced edge-to-edge layout.
        if(android.os.Build.VERSION.SDK_INT>=30&&android.os.Build.VERSION.SDK_INT<35)getWindow().setDecorFitsSystemWindows(!dark);
        identitySummary=null;announcementView=null;announcementRefresh=null;
        aboutUpdateDot=null;aboutUpdateRow=null;aboutUpdateLabel=null;
        previewSwitch=null;clearPreviewsButton=null;previewCleanupError=null;
        homeView=null;detailView=null;remote=null;
        canvas=new FrameLayout(this);canvas.setBackgroundColor(dark?Color.BLACK:BACKGROUND);
        safeArea=new FrameLayout(this);canvas.addView(safeArea,new FrameLayout.LayoutParams(-1,-1));
        root=ui.pageColumn(dark?0:nextPage.equals("home")?1200:720);
        safeArea.addView(root,new FrameLayout.LayoutParams(-1,-1,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        safeArea.setOnApplyWindowInsetsListener((view,insets)->{
            if(dark&&(pictureInPictureUi||isInPictureInPictureMode())){view.setPadding(0,0,0,0);return insets;}
            if(dark&&android.os.Build.VERSION.SDK_INT>=30){
                android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                view.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                if(controls!=null)controls.keyboardInsets(Math.max(0,insets.getInsets(WindowInsets.Type.ime()).bottom-bars.bottom),insets.isVisible(WindowInsets.Type.ime()),bars.bottom);
            }else view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;
        });
        root.setFocusableInTouchMode(true);pageHost.show(canvas,motion);
        applySystemBars();
    }
    // Android 8–10 require system UI flags instead of WindowInsetsController.
    @SuppressWarnings("deprecation")
    private void applySystemBars() {
        boolean sessionPage = "session".equals(page);
        boolean immersive = sessionPage && !isInMultiWindowMode();
        if (video != null) {
            video.setSessionGestureExclusion(immersive && !isInPictureInPictureMode());
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller == null) return;
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            controller.setSystemBarsAppearance(sessionPage ? 0 : light, light);
            int bars = WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars();
            if (immersive) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(bars);
            } else {
                controller.show(bars);
            }
        } else {
            int flags = sessionPage ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            if (immersive) flags |= View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }
    private EditText field(String hint,int type){
        EditText v=new EditText(this);v.setHint(hint);v.setContentDescription(hint);v.setInputType(type);v.setSingleLine(true);v.setTextSize(17);v.setTextColor(INK);v.setHintTextColor(SECONDARY);
        v.setPadding(dp(14),0,dp(14),0);v.setBackground(ui.background(BACKGROUND,12));v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);return v;
    }
    private LinearLayout navigation(String title,Runnable back){
        LinearLayout bar=row();bar.setPadding(dp(12),0,dp(12),0);root.addView(bar,ui.size(-1,56));
        bar.addView(ui.iconButton("back",L10n.tr("返回"),this::navigateBack),ui.size(44,44));
        TextView label=text(title,17,true);label.setGravity(Gravity.CENTER);label.setSingleLine();label.setEllipsize(TextUtils.TruncateAt.END);bar.addView(label,new LinearLayout.LayoutParams(0,-1,1));
        bar.addView(new View(this),ui.size(44,44));backAction=back;return bar;
    }
    LinearLayout formPage(String name,String title,Runnable back){
        installRoot(name,false);navigation(title,back);ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout content=column();content.setPadding(dp(20),dp(16),dp(20),dp(28));scroll.addView(content);return content;
    }
    LinearLayout section(LinearLayout content,String title){
        return section(content,title,12);
    }
    private LinearLayout section(LinearLayout content,String title,int radius){
        return section(content,title,radius,null);
    }
    private LinearLayout section(LinearLayout content,String title,int radius,String help){
        if(!title.isEmpty()){
            TextView label=text(title,13,false);label.setTextColor(SECONDARY);label.setPadding(dp(16),dp(12),0,dp(8));
            if(help!=null)label.setTooltipText(help);
            content.addView(label);
        }
        LinearLayout card=column();ui.card(card,radius);content.addView(card);return card;
    }
    void footer(LinearLayout content,String title){TextView v=text(title,12,false);v.setTextColor(SECONDARY);v.setLineSpacing(dp(3),1);v.setPadding(dp(16),dp(8),dp(16),dp(16));content.addView(v);}
    LinearLayout link(LinearLayout parent,String title,String detail,Runnable action){
        LinearLayout item=linkRow(parent,title,detail);
        item.setOnClickListener(v->action.run());
        return item;
    }
    private LinearLayout linkRow(LinearLayout parent,String title,String detail){
        LinearLayout item=row();item.setPadding(dp(16),dp(14),dp(12),dp(14));item.setMinimumHeight(dp(48));
        item.addView(text(title,16,false),new LinearLayout.LayoutParams(0,-2,1));TextView value=text(detail,15,false);value.setTextColor(SECONDARY);item.addView(value);
        TextView chevron=text(" ›",23,false);chevron.setTextColor(0xFFB7B7BD);item.addView(chevron);item.setContentDescription(title+(detail.isEmpty()?"":"，"+detail));item.setClickable(true);item.setFocusable(true);parent.addView(item);
        return item;
    }
    private boolean isTablet(){
        boolean tablet=getResources().getConfiguration().smallestScreenWidthDp>=600;
        if(android.os.Build.VERSION.SDK_INT>=30){
            android.graphics.Rect bounds=getWindowManager().getMaximumWindowMetrics().getBounds();
            tablet|=Math.min(bounds.width(),bounds.height())>=dp(600);
        }
        return tablet;
    }
    @android.annotation.SuppressLint("SourceLockedOrientationActivity") // Phones keep the portrait home; tablets and multi-window follow user rotation settings.
    private void updateHomeOrientation(){
        int orientation=isTablet()||isInMultiWindowMode()?ActivityInfo.SCREEN_ORIENTATION_FULL_USER:ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        if(getRequestedOrientation()!=orientation)setRequestedOrientation(orientation);
    }
    private void home(String message){
        if(homeView!=null)homeAssistDraft=homeView.currentRemoteText();
        if(homeAssistDraft.isEmpty())homeAssistDraft=preferences.getString("lastRemote","");
        backAction=null;detailDevice=null;updateHomeOrientation();installRoot("home",false);
        JSONArray records=history.list(serverKey());
        recentPresence.watch(records,android.os.SystemClock.elapsedRealtime());
        if(!serverKey().equals(recentFilterServer)){recentFilter=null;recentFilterServer=serverKey();}
        homeView=new HomeDevicesView(this,ui,new HomeDevicesView.Host(){
            @Override public String serverKey(){return MainActivity.this.serverKey();}
            @Override public boolean hasNetworkConsent(){return MainActivity.this.hasNetworkConsent();}
            @Override public int signalState(){return signalState;}
            @Override public String signalError(){return signalError;}
            @Override public String localIdentity(){return localIdentity;}
            @Override public JSONArray recentRecords(){return history.list(serverKey());}
            @Override public boolean isDeviceOnline(String id){return recentPresence.isOnline(id,android.os.SystemClock.elapsedRealtime());}
            @Override public String recentFilter(){return recentFilter;}
            @Override public void loadPreview(String server,String id,java.util.function.Consumer<Bitmap> cb){previews.load(server,id,cb);}
            @Override public void openDeviceDetail(JSONObject item){MainActivity.this.openDeviceDetail(item);}
            @Override public void showDeviceActions(String server,JSONObject item){showRecentActions(server,item);}
            @Override public void connectWithId(String id){startDeviceConnection(id,false,"desktop");}
            @Override public void showQuickConnectDialog(){MainActivity.this.showQuickConnectDialog();}
            @Override public void onSignalBadgeClick(){
                if(!hasNetworkConsent())consent(()->renderSignaling());
                else if(signalState==1)toast(L10n.tr("已连接 ")+serverKey());
                else{stopSignaling();ensureSignaling();}
            }
            @Override public void openGroupFilter(){showRecentFilter();}
            @Override public void openAnnouncements(){homeTab=homeView.activeTab();announcements();}
            @Override public int unreadAnnouncements(){return announcementInbox.unread;}
            @Override public boolean hasAppUpdate(){return appUpdates.updateAvailable();}
            @Override public void openSettings(){homeTab=homeView.activeTab();settings();}
            @Override public void openPairingInfo(){showPairingInfo();}
            @Override public void openPrivacyPage(){homeTab=homeView.activeTab();privacyPage();}
            @Override public void openAbout(){homeTab=homeView.activeTab();about();}
            @Override public void copyLocalIdentity(){
                if(localIdentity.isEmpty()){toast(L10n.tr("正在获取本机 ID…"));return;}
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("CrossDesk",localIdentity));
                toast(L10n.tr("已复制本机 ID"));
            }
        },homeTab,homeAssistDraft);
        remote=homeView.activeRemoteInput();
        root.addView(homeView,new LinearLayout.LayoutParams(-1,0,1));
        if(!message.isEmpty())pendingConnectionMessage=message;
        showConnectionMessage();
    }
    private void showQuickConnectDialog(){
        LinearLayout box=column();box.setPadding(dp(20),dp(12),dp(20),dp(4));
        EditText input=field(L10n.tr("设备 ID、IP 或域名"),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(input.getImeOptions()|android.view.inputmethod.EditorInfo.IME_FLAG_FORCE_ASCII);
        input.setText(formatId(preferences.getString("lastRemote","")));
        input.setMinHeight(dp(48));box.addView(input,ui.size(-1,48));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(L10n.tr("连接远程设备")).setView(box)
            .setNegativeButton(L10n.tr("取消"),null)
            .setNeutralButton(L10n.tr("观看模式"),null)
            .setPositiveButton(L10n.tr("连接"),null).show();
        Runnable submit=()->{};
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String raw=input.getText().toString().trim();
            String val=raw.matches("[0-9 ]+")?raw.replace(" ",""):raw;
            if(val.isEmpty()){input.setError(L10n.tr("请输入设备 ID、IP 或域名"));return;}
            dialog.dismiss();startDeviceConnection(val,false,"desktop");
        });
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            String raw=input.getText().toString().trim();
            String val=raw.matches("[0-9 ]+")?raw.replace(" ",""):raw;
            if(val.isEmpty()){input.setError(L10n.tr("请输入设备 ID、IP 或域名"));return;}
            dialog.dismiss();startDeviceConnection(val,true,"desktop");
        });
    }
    private void openDeviceDetail(JSONObject item){
        if(item==null)return;
        if(homeView!=null){homeTab=homeView.activeTab();homeAssistDraft=homeView.currentRemoteText();}
        detailDevice=item;
        final String id=item.optString("id");
        final String server=serverKey();
        updateHomeOrientation();installRoot("device-detail",false);
        backAction=()->home("");
        detailView=new DeviceDetailView(this,ui,item,recentPresence.isOnline(id,android.os.SystemClock.elapsedRealtime()),new DeviceDetailView.Host(){
            @Override public void onBack(){navigateBack();}
            @Override public void onMoreActions(){showDeviceDetailMoreSheet(item);}
            @Override public void onEnterDesktop(){startDeviceConnection(id,false,"desktop");}
            @Override public void onFileTransfer(){startDeviceConnection(id,false,"file");}
            @Override public void onWatchOnly(){startDeviceConnection(id,true,"desktop");}
            @Override public void onTerminal(){startDeviceConnection(id,false,"terminal");}
            @Override public void onQuickLaunch(DeviceOverviewModel.QuickLaunchItem q){
                String act="command".equals(q.action)?"cmd:"+q.command:q.action;
                startDeviceConnection(id,false,act);
            }
            @Override public void onRemoveQuickLaunch(DeviceOverviewModel.QuickLaunchItem q){
                new AlertDialog.Builder(MainActivity.this).setTitle(L10n.tr(q.label)).setMessage(L10n.tr("移除该快速启动应用？"))
                    .setNegativeButton(L10n.tr("取消"),null)
                    .setPositiveButton(L10n.tr("移除"),(d,w)->{
                        List<DeviceOverviewModel.QuickLaunchItem> list=quickLaunchItems();
                        list.removeIf(x->x.id.equals(q.id));
                        history.deviceProfile(server,id).edit().putString("quickLaunchJson",DeviceOverviewModel.serializeQuickLaunch(list)).apply();
                        if(detailView!=null)detailView.renderQuickLaunch();
                    }).show();
            }
            @Override public void onAddQuickLaunch(){showAddQuickLaunchDialog(id);}
            @Override public void loadPreview(java.util.function.Consumer<Bitmap> cb){previews.load(server,id,cb);}
            @Override public List<DeviceOverviewModel.QuickLaunchItem> quickLaunchItems(){
                return DeviceOverviewModel.parseQuickLaunch(history.deviceProfile(server,id).getString("quickLaunchJson",""));
            }
        });
        root.addView(detailView,new LinearLayout.LayoutParams(-1,0,1));
    }
    private void showDeviceDetailMoreSheet(JSONObject item){
        String server=serverKey(),id=item.optString("id");
        String[] actions={L10n.tr("该设备专属会话设置"),L10n.tr("修改名称"),L10n.tr("修改分组"),L10n.tr("清除自动解锁密码"),L10n.tr("删除记录")};
        new AlertDialog.Builder(this).setTitle(RecentConnections.displayName(item)).setItems(actions,(d,idx)->{
            switch(idx){
                case 0:deviceSettings(item,()->openDeviceDetail(item));break;
                case 1:editRecentDevice(server,item,false);break;
                case 2:editRecentDevice(server,item,true);break;
                case 3:
                    if(unlockStore!=null)unlockStore.forgetAll(server,id);
                    toast(L10n.tr("将在下次遇到 Windows 锁屏时重新询问密码"));
                    break;
                case 4:history.delete(server,id);home("");break;
            }
        }).show();
    }
    private void showAddQuickLaunchDialog(String id){
        String server=serverKey();
        List<DeviceOverviewModel.QuickLaunchItem> presets=DeviceOverviewModel.defaultPresets();
        String[] labels=new String[presets.size()+1];
        for(int i=0;i<presets.size();i++)labels[i]=L10n.tr(presets.get(i).label);
        labels[presets.size()]=L10n.tr("自定义命令行 / 程序 (Win+R)…");
        new AlertDialog.Builder(this).setTitle(L10n.tr("添加快速启动应用")).setItems(labels,(d,w)->{
            SharedPreferences profile=history.deviceProfile(server,id);
            List<DeviceOverviewModel.QuickLaunchItem> existing=DeviceOverviewModel.parseQuickLaunch(profile.getString("quickLaunchJson",""));
            if(w<presets.size()){
                DeviceOverviewModel.QuickLaunchItem chosen=presets.get(w);
                if(existing.stream().noneMatch(x->x.id.equals(chosen.id)))existing.add(chosen);
                profile.edit().putString("quickLaunchJson",DeviceOverviewModel.serializeQuickLaunch(existing)).apply();
                if(detailView!=null)detailView.renderQuickLaunch();
            }else{
                LinearLayout box=column();box.setPadding(dp(20),dp(10),dp(20),0);
                EditText nameInput=field(L10n.tr("显示名称（例如：VS Code）"),InputType.TYPE_CLASS_TEXT);box.addView(nameInput,ui.size(-1,46));ui.gap(box,10);
                EditText cmdInput=field(L10n.tr("启动命令（例如：code 或 cmd）"),InputType.TYPE_CLASS_TEXT);box.addView(cmdInput,ui.size(-1,46));
                new AlertDialog.Builder(this).setTitle(L10n.tr("自定义快速启动")).setView(box)
                    .setNegativeButton(L10n.tr("取消"),null)
                    .setPositiveButton(L10n.tr("添加"),(dl,btn)->{
                        String n=nameInput.getText().toString().trim(),c=cmdInput.getText().toString().trim();
                        if(n.isEmpty()||c.isEmpty()){toast(L10n.tr("名称和命令不能为空"));return;}
                        existing.add(new DeviceOverviewModel.QuickLaunchItem("custom-"+java.util.UUID.randomUUID(),n,"command",c));
                        profile.edit().putString("quickLaunchJson",DeviceOverviewModel.serializeQuickLaunch(existing)).apply();
                        if(detailView!=null)detailView.renderQuickLaunch();
                    }).show();
            }
        }).show();
    }
    private void showConnectionMessage(){
        if(pendingConnectionMessage.isEmpty()||!foreground||isFinishing()||isDestroyed())return;
        if(connectionDialog!=null)connectionDialog.dismiss();
        connectionDialog=new AlertDialog.Builder(this).setTitle(L10n.tr("连接提示")).setMessage(pendingConnectionMessage).setPositiveButton(L10n.tr("确定"),null).create();
        connectionDialog.setOnDismissListener(dialog->connectionDialog=null);
        pendingConnectionMessage="";connectionDialog.show();
    }
    private String id(){if(remote==null)return "";String value=remote.getText().toString().trim();return value.matches("[0-9 ]+")?value.replace(" ",""):value;}
    static String formatId(String value) {
        String target = value.replace(" ", "");
        return target.matches("[0-9]{1,9}") ? target.replaceAll("(.{3})(?=.)", "$1 ") : value;
    }
    private void renderRecentConnections(){
        if(homeView!=null)homeView.refreshDevices();
        if(detailView!=null&&detailDevice!=null){
            detailView.updateOnline(recentPresence.isOnline(detailDevice.optString("id"),android.os.SystemClock.elapsedRealtime()));
        }
    }
    private String recentGroupLabel(String filter) {
        if (filter == null) return L10n.tr("全部设备");
        return filter.isEmpty() ? L10n.tr("未分组") : filter;
    }
    private void showRecentFilter() {
        String server = serverKey();
        List<String> filters = new ArrayList<>();
        filters.add(null);
        filters.add("");
        String[] groups = RecentConnections.availableGroups(history.list(server)).toArray(new String[0]);
        java.util.Collections.addAll(filters, groups);
        String[] labels = new String[filters.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = recentGroupLabel(filters.get(i));
        AlertDialog.Builder picker = new AlertDialog.Builder(this).setTitle(L10n.tr("分组"))
            .setSingleChoiceItems(labels, filters.indexOf(recentFilter), (dialog, index) -> {
                if (!server.equals(serverKey())) return;
                recentFilter = filters.get(index);
                dialog.dismiss();
                if ("home".equals(page)) home("");
                else renderRecentConnections();
            });
        if (groups.length > 0) {
            picker.setNeutralButton(L10n.tr("删除分组"), (dialog, which) ->
                new AlertDialog.Builder(this).setTitle(L10n.tr("删除分组"))
                    .setItems(groups, (list, index) -> confirmDeleteGroup(server, groups[index]))
                    .setNegativeButton(L10n.tr("取消"), null).show());
        }
        picker.show();
    }
    private void confirmDeleteGroup(String server, String group) {
        new AlertDialog.Builder(this).setTitle(group).setMessage(L10n.tr("组内设备和连接记录将保留。"))
            .setNegativeButton(L10n.tr("取消"), null)
            .setPositiveButton(L10n.tr("删除分组"), (dialog, which) -> {
                if (!server.equals(serverKey())) return;
                if (!history.deleteGroup(server, group)) toast(L10n.tr("保存失败，请重试"));
                renderRecentConnections();
            }).show();
    }
    private void showRecentActions(String server, JSONObject item) {
        String id = item.optString("id");
        String[] actions = {L10n.tr("连接"), L10n.tr("修改名称"), L10n.tr("修改分组"), L10n.tr("删除记录")};
        new AlertDialog.Builder(this).setTitle(RecentConnections.displayName(item)).setItems(actions, (dialog, index) -> {
            switch (index) {
                case 0: promptConnection(id); break;
                case 1: editRecentDevice(server, item, false); break;
                case 2: editRecentDevice(server, item, true); break;
                case 3: history.delete(server, id); home(""); break;
            }
        }).show();
    }
    private void editRecentDevice(String server, JSONObject item, boolean editGroups) {
        String id = item.optString("id");
        String title = RecentConnections.displayName(item);
        LinearLayout fields = column();
        fields.setPadding(dp(22), dp(12), dp(22), 0);
        fields.addView(text(editGroups ? title + " · ID " + id : "ID " + id, 13, false));
        EditText input = field(editGroups ? L10n.tr("新建分组（可选）") : item.optString("name", id), InputType.TYPE_CLASS_TEXT);
        Set<String> selected = RecentConnections.groups(item);
        if (editGroups) {
            addGroupChoices(fields, input, selected, RecentConnections.availableGroups(history.list(server)));
        } else {
            input.setText(title);
            input.setSelectAllOnFocus(true);
        }
        fields.addView(input, ui.size(-1, 48));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(fields);
        new AlertDialog.Builder(this).setTitle(editGroups ? L10n.tr("修改分组") : L10n.tr("修改名称"))
            .setView(scroll).setNegativeButton(L10n.tr("取消"), null)
            .setPositiveButton(L10n.tr("保存"), (dialog, which) -> {
                String value = input.getText().toString().trim();
                if (editGroups) {
                    if (!value.isEmpty()) selected.add(value);
                    history.edit(server, id, null, selected);
                } else {
                    history.edit(server, id, value, null);
                }
                if ("device-detail".equals(page)) {
                    JSONArray list = history.list(server);
                    for (int idx = 0; idx < list.length(); idx++) {
                        JSONObject updated = list.optJSONObject(idx);
                        if (updated != null && id.equals(updated.optString("id"))) { openDeviceDetail(updated); return; }
                    }
                }
                renderRecentConnections();
            }).show();
    }
    private void addGroupChoices(LinearLayout fields, EditText input, Set<String> selected, Set<String> groups) {
        CheckBox ungrouped = new CheckBox(this);
        ungrouped.setText(L10n.tr("未分组"));
        fields.addView(ungrouped);
        Runnable updateUngrouped = () -> ungrouped.setChecked(selected.isEmpty() && input.getText().toString().trim().isEmpty());
        List<CheckBox> choices = new ArrayList<>();
        for (String group : groups) {
            CheckBox choice = new CheckBox(this);
            choice.setText(group);
            choice.setChecked(selected.contains(group));
            choice.setOnClickListener(v -> {
                if (choice.isChecked()) selected.add(group);
                else selected.remove(group);
                updateUngrouped.run();
            });
            fields.addView(choice);
            choices.add(choice);
        }
        ungrouped.setOnClickListener(v -> {
            selected.clear();
            for (CheckBox choice : choices) choice.setChecked(false);
            input.setText("");
            updateUngrouped.run();
        });
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { updateUngrouped.run(); }
            public void afterTextChanged(Editable s) {}
        });
        updateUngrouped.run();
    }
    private void startDeviceConnection(String id,boolean viewOnly,String postAction){
        pendingConnectViewOnly=viewOnly;
        pendingPostConnectAction=postAction==null?"":postAction;
        postConnectActionScheduled=false;
        promptConnection(id);
    }
    private void promptConnection(String id){
        if (session != null || (passwordDialog != null && passwordDialog.isShowing()) ||
                (privacyDialog != null && privacyDialog.isShowing())) return;
        if(root!=null)hideKeyboard();
        final String target = id.matches("[0-9]{9}") ? id : NativeSession.directEndpoint(id);
        if (target.isEmpty()) {
            if (remote != null) { remote.setError(L10n.tr("请输入设备 ID、IP 或域名")); remote.requestFocus(); }
            else toast(L10n.tr("请输入设备 ID、IP 或域名"));
            return;
        }
        if (remote != null && !target.equals(id())) remote.setText(formatId(target));
        if(!preferences.getBoolean("networkConsent",false)){consent(()->connectOrPrompt(target));return;}connectOrPrompt(target);
    }
    private void connectOrPrompt(String id){
        expectedHostKey=history.fingerprint(serverKey(),id);
        String stored;
        try{stored=history.password(serverKey(),id);}catch(Exception error){passwordSheet(id,L10n.tr("已保存密码无法读取，请重新输入"),true);return;}
        if(!stored.isEmpty()){rememberPassword=true;begin(id,stored,true);return;}
        boolean remember=history.remembersPassword(serverKey(),id);
        passwordSheet(id,remember?L10n.tr("已保存的密码未能保留，请重新输入一次"):"",remember);
    }
    private void consent(Runnable accepted){
        if(privacyDialog!=null&&privacyDialog.isShowing())return;
        Dialog dialog=new PrivacyConsentDialog(this,ui,()->{
            preferences.edit().putBoolean("networkConsent",true).apply();appUpdates.setEnabled(foreground);renderSignaling();ensureSignaling();accepted.run();
        });
        privacyDialog=dialog;dialog.setOnDismissListener(d->{if(privacyDialog==dialog)privacyDialog=null;});dialog.show();
    }
    private void passwordSheet(String id,String error,boolean rememberDefault){
        Dialog dialog=new Dialog(this);passwordDialog=dialog;LinearLayout sheet=column();sheet.setPadding(dp(22),dp(10),dp(22),dp(22));sheet.setBackground(ui.background(BACKGROUND,24));
        View handle=new View(this);handle.setBackground(ui.background(0xFFC6C6CB,3));LinearLayout.LayoutParams hp=ui.size(36,5);hp.gravity=Gravity.CENTER;sheet.addView(handle,hp);ui.gap(sheet,20);
        LinearLayout header=row(),titles=column();titles.addView(text(L10n.tr("连接远程桌面"),22,true));ui.gap(titles,5);TextView subtitle=text(id.contains(":") ? id : L10n.format("对端 ID  {0}",id),15,false);subtitle.setTextColor(SECONDARY);titles.addView(subtitle);header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));header.addView(ui.iconButton("close",L10n.tr("关闭"),dialog::dismiss),ui.size(36,36));sheet.addView(header);ui.gap(sheet,18);
        LinearLayout passwordRow=row();ui.card(passwordRow,10);EditText password=field(L10n.tr(id.contains(":") ? "IP 直连密码" : "访问密码"),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);password.setBackgroundColor(Color.TRANSPARENT);passwordRow.addView(password,new LinearLayout.LayoutParams(0,dp(50),1));
        View eye=ui.iconButton("eye",L10n.tr("显示密码"),()->{boolean hidden=password.getTransformationMethod()!=null;password.setTransformationMethod(hidden?null:PasswordTransformationMethod.getInstance());password.setSelection(password.length());});passwordRow.addView(eye,ui.size(44,44));sheet.addView(passwordRow);ui.gap(sheet,18);
        LinearLayout save=row(),saveText=column();saveText.addView(text(L10n.tr("保存密码"),15,true));ui.gap(saveText,3);TextView security=text(L10n.tr("密码将加密保存在本机 Android Keystore 中"),11,false);security.setTextColor(SECONDARY);saveText.addView(security);save.addView(saveText,new LinearLayout.LayoutParams(0,-2,1));Switch remember=new Switch(this);remember.setContentDescription(L10n.tr("保存密码"));save.addView(remember);sheet.addView(save);
        remember.setChecked(rememberDefault);
        final boolean[] connectingFromDialog = {false};
        ui.gap(sheet,18);TextView connect=ui.primary(L10n.tr("连接"),()->{
            if (!dialog.isShowing() || session != null) return;
            String secret=password.getText().toString();if(secret.isEmpty()||secret.length()>128||secret.contains("@")||(id.contains(":")&&!secret.matches("[a-zA-Z0-9]{6}"))){password.setError(L10n.tr("请输入有效访问密码"));return;}
            connectingFromDialog[0]=true;
            rememberPassword=remember.isChecked();password.setText("");dialog.dismiss();begin(id,secret);
        });connect.setContentDescription(L10n.tr("确认连接"));sheet.addView(connect,ui.size(-1,48));
        ScrollView scroll=new ScrollView(this);scroll.addView(sheet);
        // This floating dialog uses window-managed IME resizing on all supported APIs.
        @SuppressWarnings("deprecation") int resizeMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        dialog.setContentView(scroll);Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawableResource(android.R.color.transparent);window.setSoftInputMode(resizeMode);window.setDimAmount(.22f);}dialog.show();sizePasswordDialog();password.requestFocus();if(!error.isEmpty())password.setError(error);
        dialog.setOnDismissListener(d->{
            password.setText("");
            if(passwordDialog==dialog)passwordDialog=null;
            if(!connectingFromDialog[0]&&session==null){pendingConnectViewOnly=false;pendingPostConnectAction="";postConnectActionScheduled=false;}
        });
    }
    private void sizePasswordDialog(){
        if(passwordDialog==null||passwordDialog.getWindow()==null)return;
        int width=getResources().getConfiguration().screenWidthDp;
        Window window=passwordDialog.getWindow();window.setLayout(width>=600?dp(Math.min(520,width-48)):-1,-2);
        window.setGravity(width>=600?Gravity.CENTER:Gravity.BOTTOM);
    }
    private String expectedHostKey = "";
    private void begin(String id,String secret){begin(id,secret,false);}
    private void begin(String id,String secret,boolean saved){
        if (session != null) return;
        videoWidth=videoHeight=0;enteredPictureInPicture=false;
        pictureInPicture.disconnect();updatePictureInPicture();
        remoteServiceAvailable=false;receivedFile=null;
        resetRemoteVersionCheck();
        sessionDefaults = defaultsForDevice(id);
        syncPhysicalKeyboardPrefs(sessionDefaults);
        resetVideoSettings();
        previewCapture=previews.begin(serverKey(),id);previewCopying=false;previewAttempts=0;
        connectedRemote=id;pendingPassword=rememberPassword?secret:"";ready=false;muted=false;selectedDisplay=0;hostPlatform="";remoteClipboard="";displays=new JSONArray();preferences.edit().putString("lastRemote",id).apply();
        if (!id.contains(":")) {
            ensureSignaling();
            if(signaling==null){pendingPassword="";toast(L10n.tr("请先完成联网授权"));return;}
        }
        session=new NativeSession(this,host,port,id,secret,this);
        session.expectedKey=expectedHostKey;session.savedCredential=saved;
        showProgress();
        session.start();
        if(signalState==1)session.connectAs(localIdentity);
    }
    private void showProgress(){
        Dialog dialog=new Dialog(this);progressDialog=dialog;LinearLayout card=column();ui.card(card,24);card.setGravity(Gravity.CENTER_HORIZONTAL);LinearLayout body=column();body.setGravity(Gravity.CENTER);body.setPadding(dp(26),dp(24),dp(26),dp(20));
        ProgressBar spinner=new ProgressBar(this);spinner.setIndeterminateTintList(ColorStateList.valueOf(BLUE));body.addView(spinner,ui.size(34,34));ui.gap(body,14);TextView title=text(L10n.tr("正在连接"),20,true);title.setGravity(Gravity.CENTER);body.addView(title);ui.gap(body,6);status=text(L10n.tr(connectedRemote.contains(":") ? "正在建立安全连接…" : "正在连接信令服务器…"),14,false);status.setGravity(Gravity.CENTER);status.setTextColor(SECONDARY);status.setMinHeight(dp(36));body.addView(status);card.addView(body,ui.size(-1,-2));ui.divider(card);card.addView(ui.action(L10n.tr("取消连接"),RED,()->end("")),ui.size(-1,46));
        dialog.setContentView(card);dialog.setCanceledOnTouchOutside(false);dialog.setOnCancelListener(d->end(""));Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setDimAmount(.08f);}dialog.show();if(w!=null)w.setLayout(dp(292),-2);
    }
    private void applySessionOrientation() {
        RemoteOrientation.apply(this, RemoteOrientation.enabled(sessionDefaults, preferences),
                !isTablet() && !isInMultiWindowMode());
    }

    private void syncPhysicalKeyboardPrefs(SharedPreferences prefs) {
        physicalKeyboard.setRightCtrlAsWin(prefs.getBoolean(RIGHT_CTRL_AS_WIN, false));
        physicalKeyboard.setAltCapsAsAltTab(prefs.getBoolean(ALT_CAPS_AS_ALT_TAB, false));
        physicalKeyboard.setDirectPassthrough(PeripheralPreferences.directPhysicalKeyboard(prefs));
        physicalKeyboard.setSideSpecificModifiers(PeripheralPreferences.sideSpecificModifiers(prefs));
    }

    private void sessionScreen(){
        installRoot("session",true);
        applySessionOrientation();
        syncPhysicalKeyboardPrefs(sessionDefaults);
        refreshHardwareKeyboardPresence();
        autoKeyboardTrigger.setEnabled(PeripheralPreferences.autoPopupKeyboard(sessionDefaults));
        autoKeyboardTrigger.setKeyboardOpen(false);
        video=new RemoteVideoView(this,session);
        video.setSessionGestureExclusion(!isInMultiWindowMode() && !isInPictureInPictureMode());
        video.setRelative(sessionDefaults.getBoolean("relativeMouse",true));
        video.setMouseBarFollowsPointer(sessionDefaults.getBoolean(MOUSE_BAR_FOLLOWS_POINTER, false));
        video.setFixedPicture(sessionDefaults.getBoolean(FIXED_PICTURE, true));
        video.setWheelSensitivity(PeripheralPreferences.wheelSensitivity(sessionDefaults));
        video.setPointerSensitivity(PeripheralPreferences.pointerSensitivity(sessionDefaults));
        video.setNaturalScroll(PeripheralPreferences.naturalScroll(sessionDefaults));
        VirtualMousePreference virtualMousePreference = new VirtualMousePreference(sessionDefaults);
        // Video, cursor and touch input must share the area inside system bars
        // and display cutouts; fitting to the outer canvas hides image edges.
        safeArea.addView(video,0,new FrameLayout.LayoutParams(-1,-1));
        controls=new SessionControls(this,ui,video::setKeyboardInset,new SessionControls.Actions(){
            public void disconnect(){confirmDisconnect();}public void display(){selectDisplay();}public void clipboard(){MainActivity.this.clipboard();}
            public void sendFile(){chooseFile();}public void saveFile(){saveReceivedFile();}public void secureAttention(){MainActivity.this.secureAttention();}
            public void releasePhysicalKeys(){ releaseKeys(); }
            public void togglePrivacy(){if(ready&&session!=null)session.togglePrivacy();}
            public void key(int code){sendKeyChord(code);}
            public boolean textEdit(int count,String value){return sendTextEdit(count,value);}
            public void chord(int code,int[] modifiers){sendKeyChord(code,modifiers);}public void shortcut(int code){MainActivity.this.shortcut(code);}public void text(String value){sendText(value);}
            public void mute(){muted=!muted;if(session!=null)session.control(2,muted?0:1);controls.setMuted(muted);}
            public void mouse(){boolean relative=!sessionDefaults.getBoolean("relativeMouse",true);sessionDefaults.edit().putBoolean("relativeMouse",relative).apply();video.setRelative(relative);controls.setRelative(relative);}
            public void virtualMouse(){controls.setVirtualMouseVisible(virtualMousePreference.toggle());}
            public boolean autoRotate() { return RemoteOrientation.enabled(sessionDefaults, preferences); }
            public void setAutoRotate(boolean enabled) {
                sessionDefaults.edit().putBoolean(RemoteOrientation.AUTO_ROTATE, enabled).apply();
                applySessionOrientation();
            }
            public void displayResolution(RemoteDisplayResolutions.Mode mode){updateDisplayResolution(mode);}
            public void videoSettings(int field, int value) {
                RemoteVideoSettings.Values old = MainActivity.this.videoSettings.selection;
                RemoteVideoSettings.Values requested = new RemoteVideoSettings.Values(
                        field == 0 ? value : old.quality, field == 1 ? value : old.frameRate,
                        field == 2 ? value : old.preference);
                int saveFields = field == 0 ? RemoteVideoSettings.SAVE_QUALITY
                        : field == 1 ? RemoteVideoSettings.SAVE_FRAME_RATE : RemoteVideoSettings.SAVE_PREFERENCE;
                updateVideoSettings(requested, saveFields);
            }
            public void retryVideoSettings() {
                if (videoSettings.failed) updateVideoSettings(videoSettings.lastRequested, videoSettings.lastSaveFields);
            }
            public void enterPictureInPicture() { enterRemotePictureInPicture(); }
            public void showDesktop() { executeQuickAction("show_desktop"); }
            public void showAllWindows() { executeQuickAction("all_windows"); }
            public void openTerminal() { executeQuickAction("terminal"); }
            public void runSystemShortcut(String actionId) { executeQuickAction(actionId); }
            public float wheelSensitivity() { return PeripheralPreferences.wheelSensitivity(sessionDefaults); }
            public void setWheelSensitivity(float value) {
                PeripheralPreferences.setWheelSensitivity(sessionDefaults, value);
                if (video != null) video.setWheelSensitivity(value);
            }
            public float pointerSensitivity() { return PeripheralPreferences.pointerSensitivity(sessionDefaults); }
            public void setPointerSensitivity(float value) {
                PeripheralPreferences.setPointerSensitivity(sessionDefaults, value);
                if (video != null) video.setPointerSensitivity(value);
            }
            public boolean naturalScroll() { return PeripheralPreferences.naturalScroll(sessionDefaults); }
            public void setNaturalScroll(boolean enabled) {
                PeripheralPreferences.setNaturalScroll(sessionDefaults, enabled);
                if (video != null) video.setNaturalScroll(enabled);
            }
            public boolean captureHardwareMouse() { return PeripheralPreferences.captureHardwareMouse(sessionDefaults); }
            public void setCaptureHardwareMouse(boolean enabled) {
                PeripheralPreferences.setCaptureHardwareMouse(sessionDefaults, enabled);
                syncPointerCapture();
            }
            public void menuOpenChanged(boolean open) {
                syncKeyboardCapture();
                syncPointerCapture();
            }
            public boolean directPhysicalKeyboard() { return PeripheralPreferences.directPhysicalKeyboard(sessionDefaults); }
            public void setDirectPhysicalKeyboard(boolean enabled) {
                PeripheralPreferences.setDirectPhysicalKeyboard(sessionDefaults, enabled);
                physicalKeyboard.setDirectPassthrough(enabled);
            }
            public boolean sideSpecificModifiers() { return PeripheralPreferences.sideSpecificModifiers(sessionDefaults); }
            public void setSideSpecificModifiers(boolean enabled) {
                PeripheralPreferences.setSideSpecificModifiers(sessionDefaults, enabled);
                physicalKeyboard.setSideSpecificModifiers(enabled);
            }
            public boolean autoPopupKeyboard() { return PeripheralPreferences.autoPopupKeyboard(sessionDefaults); }
            public void setAutoPopupKeyboard(boolean enabled) {
                PeripheralPreferences.setAutoPopupKeyboard(sessionDefaults, enabled);
                autoKeyboardTrigger.setEnabled(enabled);
            }
            public boolean autoUnlockWindows() { return PeripheralPreferences.autoUnlockWindows(sessionDefaults); }
            public void setAutoUnlockWindows(boolean enabled) {
                PeripheralPreferences.setAutoUnlockWindows(sessionDefaults, enabled);
                if (controls != null) controls.refreshSecurityPage();
            }
            public String windowsUnlockSummary() { return buildWindowsUnlockSummary(); }
            public boolean hasSavedWindowsUnlock() {
                return unlockStore != null && unlockStore.hasAnySaved(serverKey(), connectedRemote);
            }
            public boolean hasPendingWindowsUnlock() { return !pendingUnlockNonce.isEmpty(); }
            public void configureWindowsUnlock() { showConfigureWindowsUnlockDialog(); }
            public void forgetWindowsUnlock() {
                if (unlockStore != null) unlockStore.forgetAll(serverKey(), connectedRemote);
                windowsUnlockRejectedOnce = false;
                pendingUnlockFromPreset = false;
                pinAutoAttemptedForCurrentLock = false;
                cancelPendingPinUnlock();
                toast(L10n.tr("已清除该设备的锁屏解锁凭据"));
                if (controls != null) controls.refreshSecurityPage();
            }
            public boolean rightCtrlAsWin() { return sessionDefaults.getBoolean(RIGHT_CTRL_AS_WIN, false); }
            public void setRightCtrlAsWin(boolean enabled) {
                sessionDefaults.edit().putBoolean(RIGHT_CTRL_AS_WIN, enabled).apply();
                physicalKeyboard.setRightCtrlAsWin(enabled);
            }
            public boolean altCapsAsAltTab() { return sessionDefaults.getBoolean(ALT_CAPS_AS_ALT_TAB, false); }
            public void setAltCapsAsAltTab(boolean enabled) {
                sessionDefaults.edit().putBoolean(ALT_CAPS_AS_ALT_TAB, enabled).apply();
                physicalKeyboard.setAltCapsAsAltTab(enabled);
            }
            public boolean mouseBarFollowsPointer() { return sessionDefaults.getBoolean(MOUSE_BAR_FOLLOWS_POINTER, false); }
            public void setMouseBarFollowsPointer(boolean enabled) {
                sessionDefaults.edit().putBoolean(MOUSE_BAR_FOLLOWS_POINTER, enabled).apply();
                if (video != null) video.setMouseBarFollowsPointer(enabled);
            }
            public boolean fixedPicture() { return sessionDefaults.getBoolean(FIXED_PICTURE, true); }
            public void setFixedPicture(boolean enabled) {
                sessionDefaults.edit().putBoolean(FIXED_PICTURE, enabled).apply();
                if (video != null) video.setFixedPicture(enabled);
            }
            public void keyboardOpenChanged(boolean open) {
                if (open) mainHandler.removeCallbacks(autoKeyboardSettleTask);
                autoKeyboardTrigger.setKeyboardOpen(open, android.os.SystemClock.elapsedRealtime());
                syncPointerCapture();
            }
        });controls.setHostPlatform(hostPlatform);controls.setRelative(sessionDefaults.getBoolean("relativeMouse",true));controls.setMuted(muted);controls.videoSettings(videoSettings);controls.displayResolutions(displayResolutions,selectedDisplay);root.addView(controls,new LinearLayout.LayoutParams(-1,-1));getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        controls.setVirtualMouseVisible(virtualMousePreference.visible());
        controls.attachGamePad(session,video,sessionDefaults);
        video.videoBottomChanged = controls::videoBottomChanged;
        video.peripheralDiagnostic = msg -> { if (controls != null) controls.setPeripheralDiagnostic(msg); };
        video.hardwarePointerSeenListener = this::syncPointerCapture;
        video.pointerCaptureChanged = captured -> {
            if (controls != null) {
                controls.setPeripheralDiagnostic(L10n.tr(captured
                        ? "外设模式：已直通电脑（指针与滚轮绕过平板系统层）"
                        : "外设模式：平板系统指针"));
            }
            if (captured && !pointerCaptureNotified) {
                pointerCaptureNotified = true;
                toast(L10n.tr("已直通接管外接鼠标与滚轮（用手指轻触菜单栏可临时退出）"));
            }
        };
        video.remoteTapListener = () -> {
            mainHandler.removeCallbacks(autoKeyboardSettleTask);
            long delay = autoKeyboardTrigger.scheduleRemoteTap(
                    android.os.SystemClock.elapsedRealtime(),
                    session != null && session.isViewOnly(),
                    controls != null && controls.isGameActive(),
                    controls != null && controls.menuOpen());
            if (delay >= 0L) mainHandler.postDelayed(autoKeyboardSettleTask, delay);
        };
        video.remoteNonTapListener = () -> {
            mainHandler.removeCallbacks(autoKeyboardSettleTask);
            autoKeyboardTrigger.onNonTapInteraction();
        };
        controls.attachMouseBar(safeArea,safeArea.indexOfChild(root),new VirtualMouseBar(ui,video.mouseInput));
        privacyChanged();
        video.remoteFocusChanged=()->{if(controls!=null)controls.resetKeyboardContext();};
        controls.requestApplyInsets();
        video.addOnLayoutChangeListener((view,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom)->{
            if(!pictureInPictureUi&&!isInPictureInPictureMode())updatePictureInPicture();
        });
        pictureInPicture.connected();updatePictureInPicture();
        syncKeyboardCapture();
        video.post(this::syncPointerCapture);
    }
    private void confirmDisconnect(){disconnectDialog=new AlertDialog.Builder(this).setTitle(L10n.tr("断开远程连接？")).setMessage(L10n.tr("断开后将返回首页")).setNegativeButton(L10n.tr("取消"),null).setPositiveButton(L10n.tr("断开连接"),(d,w)->end("")).show();}
    private void end(String reason){
        releaseKeys();
        dismissPrivacyUnlockDialog();
        cancelPendingPinUnlock();
        dismissWindowsUnlockDialog();
        windowsUnlockAttemptedAuto=false;windowsUnlockRejectedOnce=false;savePendingUnlockPassword=false;pendingUnlockFromPreset=false;
        pinAutoAttemptedForCurrentLock=false;pinUnlockSuccessPending=false;pointerCaptureNotified=false;
        pendingUnlockNonce="";pendingUnlockHostKey="";pendingUnlockAccount="";pendingUnlockCandidate="";
        pendingConnectViewOnly=false;pendingPostConnectAction="";postConnectActionScheduled=false;
        mainHandler.removeCallbacks(autoKeyboardSettleTask);
        autoKeyboardTrigger.reset();
        if(backgroundSession!=null){BackgroundSession retained=backgroundSession;backgroundSession=null;retained.detach(this);retained.finish(reason);}
        boolean closeWindow=isInPictureInPictureMode();
        pictureInPicture.disconnect();updatePictureInPicture();
        if(controls!=null)controls.cancelMouseInput();if(video!=null)video.releaseMouse();
        mainHandler.removeCallbacks(documentTimeout);documentSession=null;documentToSave=null;receivedFile=null;remoteServiceAvailable=false;
        resetRemoteVersionCheck();
        sessionDefaults = preferences;
        syncPhysicalKeyboardPrefs(preferences);
        resetVideoSettings();
        previewCapture=null;previewCopying=false;
        if(progressDialog!=null){progressDialog.dismiss();progressDialog=null;}
        if(session!=null){session.close();session=null;}
        if(!foreground)stopSignaling();
        pendingPassword="";remoteClipboard="";hostPlatform="";displays=new JSONArray();ready=false;video=null;controls=null;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(closeWindow){finish();return;}
        home(reason);
        appUpdates.checkNow();
    }
    private SharedPreferences defaultsForDevice(String id) {
        SharedPreferences profile = history.deviceProfile(serverKey(), id);
        return profile.getBoolean("enabled", false) ? profile : preferences;
    }

    private void showProfileSelector(LinearLayout content, JSONObject device) {
        JSONArray recent = history.list(serverKey());
        if (recent.length() == 0) return;
        LinearLayout section = section(content, L10n.tr("会话设置"));
        String global = L10n.tr("全局默认设置");
        String label = device == null ? global : RecentConnections.displayName(device);
        section.addView(ui.action(label, BLUE, () -> {
            List<String> labels = new ArrayList<>();
            List<JSONObject> devices = new ArrayList<>();
            labels.add(global);
            devices.add(null);
            for (int index = 0; index < recent.length(); index++) {
                JSONObject item = recent.optJSONObject(index);
                if (item == null || item.optString("id").isEmpty()) continue;
                String id = item.optString("id"), name = RecentConnections.displayName(item);
                labels.add(name.equals(id) ? id : name + " · " + id);
                devices.add(item);
            }
            new AlertDialog.Builder(this).setTitle(L10n.tr("会话设置"))
                    .setItems(labels.toArray(new String[0]), (dialog, index) -> {
                        if (index == 0) settings(); else deviceSettings(devices.get(index));
                    }).show();
        }));
    }

    private void deviceSettings(JSONObject device) {
        deviceSettings(device, this::settings);
    }

    private void deviceSettings(JSONObject device, Runnable back) {
        LinearLayout content = formPage("device-settings", L10n.tr("会话设置"), back);
        showProfileSelector(content, device);
        SharedPreferences profile = history.deviceProfile(serverKey(), device.optString("id"));
        Switch custom = new Switch(this);
        custom.setText(L10n.tr("使用设备专属设置"));
        custom.setChecked(profile.getBoolean("enabled", false));
        section(content, "").addView(custom);
        if (custom.isChecked()) sessionSettings(content, profile);
        custom.setOnCheckedChangeListener((button, enabled) -> {
            SharedPreferences.Editor edit = profile.edit().clear();
            if (enabled) {
                edit.putBoolean("enabled", true);
                edit.putBoolean(RemoteOrientation.AUTO_ROTATE, RemoteOrientation.enabled(preferences, preferences));
                for (String key : new String[]{"relativeMouse", VirtualMousePreference.KEY, MOUSE_BAR_FOLLOWS_POINTER,
                        "gameMode", "nativeTouch", FIXED_PICTURE, PeripheralPreferences.NATURAL_SCROLL,
                        PeripheralPreferences.DIRECT_PHYSICAL_KEYBOARD, PeripheralPreferences.SIDE_SPECIFIC_MODIFIERS,
                        PeripheralPreferences.AUTO_POPUP_KEYBOARD, PeripheralPreferences.AUTO_UNLOCK_WINDOWS,
                        PeripheralPreferences.CAPTURE_HARDWARE_MOUSE,
                        RIGHT_CTRL_AS_WIN, ALT_CAPS_AS_ALT_TAB}) {
                    if (preferences.contains(key)) edit.putBoolean(key, preferences.getBoolean(key, false));
                }
                if (preferences.contains(PeripheralPreferences.WHEEL_SENSITIVITY)) {
                    edit.putFloat(PeripheralPreferences.WHEEL_SENSITIVITY, PeripheralPreferences.wheelSensitivity(preferences));
                }
                if (preferences.contains(PeripheralPreferences.POINTER_SENSITIVITY)) {
                    edit.putFloat(PeripheralPreferences.POINTER_SENSITIVITY, PeripheralPreferences.pointerSensitivity(preferences));
                }
                for (String key : new String[]{"videoPreference", RemoteVideoSettings.DEFAULT_QUALITY,
                        RemoteVideoSettings.DEFAULT_FRAME_RATE, PeripheralPreferences.WINDOWS_UNLOCK_MODE}) {
                    if (preferences.contains(key)) edit.putInt(key, preferences.getInt(key, 0));
                }
            }
            edit.apply();
            deviceSettings(device, back);
        });
    }

    private void addModeSwitch(LinearLayout section, String label, SharedPreferences defaults, String key, boolean defaultValue) {
        Switch toggle = new Switch(this);
        toggle.setText(label);
        toggle.setChecked(defaults.getBoolean(key, defaultValue));
        toggle.setOnCheckedChangeListener((button, checked) -> defaults.edit().putBoolean(key, checked).apply());
        section.addView(toggle, ui.size(-1, 44));
    }

    private void sessionSettings(LinearLayout content, SharedPreferences defaults) {
        VirtualMousePreference virtualMousePreference = new VirtualMousePreference(defaults);
        LinearLayout mouse=section(content,L10n.tr("鼠标控制"),MobileUi.SETTINGS_CARD_RADIUS);mouse.setPadding(dp(12),dp(12),dp(12),dp(12));boolean relative=defaults.getBoolean("relativeMouse",true);
        mouse.addView(text(L10n.tr("控制模式"),14,false));
        ui.gap(mouse,5);
        mouse.addView(segments(new String[]{L10n.tr("相对位置"),L10n.tr("绝对位置")},relative?0:1,true,index->defaults.edit().putBoolean("relativeMouse",index==0).apply()));
        ui.gap(mouse,12);
        mouse.addView(text(L10n.tr("虚拟鼠标"),14,false));
        ui.gap(mouse,5);
        mouse.addView(segments(new String[]{L10n.tr("显示"),L10n.tr("隐藏")},virtualMousePreference.visible()?0:1,true,
                index->virtualMousePreference.setVisible(index==0)));
        addModeSwitch(mouse, L10n.tr("虚拟鼠标按键跟随指针"), defaults, MOUSE_BAR_FOLLOWS_POINTER, false);
        addModeSwitch(mouse, L10n.tr("游戏模式"), defaults, "gameMode", false);
        addModeSwitch(mouse, L10n.tr("原生触控"), defaults, "nativeTouch", false);
        LinearLayout peripherals = section(content, L10n.tr("外设与交互"), MobileUi.SETTINGS_CARD_RADIUS);
        peripherals.setPadding(dp(12), dp(12), dp(12), dp(12));
        peripherals.addView(text(L10n.tr("外设滚轮灵敏度"), 14, false));
        ui.gap(peripherals, 5);
        float sens = PeripheralPreferences.wheelSensitivity(defaults);
        float[] sensValues = {0.5f, 1.0f, 1.5f, 2.0f};
        int sensIndex = 1;
        float bestDiff = Float.MAX_VALUE;
        for (int i = 0; i < sensValues.length; i++) {
            float d = Math.abs(sens - sensValues[i]);
            if (d < bestDiff) { bestDiff = d; sensIndex = i; }
        }
        peripherals.addView(segments(new String[]{"0.5x", "1.0x", "1.5x", "2.0x"}, sensIndex, true,
                idx -> PeripheralPreferences.setWheelSensitivity(defaults, sensValues[idx])));
        addModeSwitch(peripherals, L10n.tr("自然滚动（反转滚轮方向）"), defaults, PeripheralPreferences.NATURAL_SCROLL, false);
        ui.gap(peripherals, 8);
        peripherals.addView(text(L10n.tr("直通指针移动灵敏度"), 14, false));
        ui.gap(peripherals, 5);
        float ptrSens = PeripheralPreferences.pointerSensitivity(defaults);
        int ptrIndex = 1;
        float bestPtrDiff = Float.MAX_VALUE;
        for (int i = 0; i < sensValues.length; i++) {
            float d = Math.abs(ptrSens - sensValues[i]);
            if (d < bestPtrDiff) { bestPtrDiff = d; ptrIndex = i; }
        }
        peripherals.addView(segments(new String[]{"0.5x", "1.0x", "1.5x", "2.0x"}, ptrIndex, true,
                idx -> PeripheralPreferences.setPointerSensitivity(defaults, sensValues[idx])));
        addModeSwitch(peripherals, L10n.tr("独占捕获外接鼠标（直通 PC）"), defaults, PeripheralPreferences.CAPTURE_HARDWARE_MOUSE, true);
        addModeSwitch(peripherals, L10n.tr("外接物理键盘直通模式"), defaults, PeripheralPreferences.DIRECT_PHYSICAL_KEYBOARD, true);
        addModeSwitch(peripherals, L10n.tr("区分左右 Ctrl / Alt / Shift / Win"), defaults, PeripheralPreferences.SIDE_SPECIFIC_MODIFIERS, true);
        addModeSwitch(peripherals, L10n.tr("检测到输入光标自动弹出键盘"), defaults, PeripheralPreferences.AUTO_POPUP_KEYBOARD, true);
        addModeSwitch(peripherals, L10n.tr("Windows 锁屏自动解锁"), defaults, PeripheralPreferences.AUTO_UNLOCK_WINDOWS, true);
        LinearLayout panning = section(content, L10n.tr("光标贴边时画面行为"), MobileUi.SETTINGS_CARD_RADIUS,
                L10n.tr("放大后可用三指拖动画面。"));
        panning.setPadding(dp(12), dp(12), dp(12), dp(12));
        SegmentedControl edgeMode = segments(new String[]{L10n.tr("自动平移"), L10n.tr("保持原位")},
                defaults.getBoolean(FIXED_PICTURE, true) ? 1 : 0, true,
                index -> defaults.edit().putBoolean(FIXED_PICTURE, index == 1).apply());
        edgeMode.enableSliding();
        panning.addView(edgeMode);
        LinearLayout picture=section(content,L10n.tr("画面偏好"),MobileUi.SETTINGS_CARD_RADIUS);picture.setPadding(dp(12),dp(12),dp(12),dp(12));int preference=Math.max(0,Math.min(2,defaults.getInt("videoPreference",1)));
        picture.addView(text(L10n.tr("偏好模式"),14,false));
        picture.addView(segments(RemoteVideoSettings.preferences(),preference,true,index->defaults.edit().putInt("videoPreference",index).apply()));
        ui.gap(picture, 12);
        picture.addView(text(L10n.tr("画面质量"), 14, false));
        RemoteVideoSettings videoDefaults = loadVideoDefaults(defaults);
        String[] qualities = {L10n.tr("低"), L10n.tr("中"), L10n.tr("高")};
        int recommended = videoDefaults.recommendedQuality;
        qualities[recommended] = L10n.format("{0}（推荐）", qualities[recommended]);
        SegmentedControl qualityPicker = segments(qualities, videoDefaults.selection.quality, true,
                index -> defaults.edit().putInt(RemoteVideoSettings.DEFAULT_QUALITY, index).apply());
        TextView recommendedChoice = (TextView) qualityPicker.getChildAt(recommended);
        recommendedChoice.setSingleLine(false);
        recommendedChoice.setMaxLines(2);
        picture.addView(qualityPicker);
        ui.gap(picture, 12);
        picture.addView(text(L10n.tr("画面采集帧率"), 14, false));
        List<Integer> rates = Arrays.asList(30, 60, 120, 144);
        picture.addView(segments(new String[]{"30 fps", "60 fps", "120 fps", "144 fps"},
                rates.indexOf(videoDefaults.selection.frameRate), true,
                index -> defaults.edit().putInt(RemoteVideoSettings.DEFAULT_FRAME_RATE, rates.get(index)).apply()));
        ui.gap(content, 28);
        LinearLayout direction = section(content, L10n.tr("屏幕方向"), MobileUi.SETTINGS_CARD_RADIUS);
        Switch autoRotate = new Switch(this);
        autoRotate.setText(L10n.tr("自动旋转屏幕"));
        autoRotate.setPadding(dp(16), dp(8), dp(16), dp(8));
        autoRotate.setTooltipText(L10n.tr("手机全屏会话中，开启后跟随手机方向，关闭后保持横屏。"));
        autoRotate.setChecked(RemoteOrientation.enabled(defaults, preferences));
        autoRotate.setOnCheckedChangeListener((button, checked) ->
                defaults.edit().putBoolean(RemoteOrientation.AUTO_ROTATE, checked).apply());
        direction.addView(autoRotate, ui.size(-1, 48));
        ui.gap(content, 28);
    }

    private void settings(){
        LinearLayout content=formPage("settings",L10n.tr("设置"),()->home(""));
        showProfileSelector(content, null);
        sessionSettings(content, preferences);
        LinearLayout hardwareKeys = section(content, L10n.tr("实体按键替代"), MobileUi.SETTINGS_CARD_RADIUS);
        hardwareKeySwitch(hardwareKeys, L10n.tr("右 Ctrl → 远端 Win"), RIGHT_CTRL_AS_WIN, physicalKeyboard::setRightCtrlAsWin);
        ui.divider(hardwareKeys);
        hardwareKeySwitch(hardwareKeys, L10n.tr("Alt+Caps Lock → 远端 Alt+Tab"), ALT_CAPS_AS_ALT_TAB, physicalKeyboard::setAltCapsAsAltTab);
        footer(content, L10n.tr("仅在前台远控时替代应用收到的实体按键，不拦截系统保留键。本机 Caps Lock 状态仍可能改变。"));
        ui.gap(content, 12);
        serverSettings(content);
        identitySummary=text("",12,false);identitySummary.setTextColor(SECONDARY);identitySummary.setGravity(Gravity.CENTER);identitySummary.setPadding(dp(16),dp(12),dp(16),0);identitySummary.setTextIsSelectable(true);content.addView(identitySummary);renderSignaling();
        TextView accessHint = text(L10n.tr("本设备仅作为控制端使用，无访问密码"), 12, false);
        accessHint.setTextColor(SECONDARY);
        accessHint.setGravity(Gravity.CENTER);
        accessHint.setPadding(dp(16), dp(4), dp(16), dp(16));
        content.addView(accessHint);
        LinearLayout trust=section(content,L10n.tr("本机配对信息"),MobileUi.SETTINGS_CARD_RADIUS);
        link(trust,L10n.tr("查看指纹"),"",this::showPairingInfo);ui.gap(content,28);
        LinearLayout privacy=section(content,L10n.tr("隐私"),MobileUi.SETTINGS_CARD_RADIUS);link(privacy,L10n.tr("隐私与授权"),preferences.getBoolean("networkConsent",false)?L10n.tr("已授权"):L10n.tr("未授权"),this::privacyPage);ui.divider(privacy);
        LinearLayout preview=row();preview.setPadding(dp(16),dp(10),dp(16),dp(10));preview.addView(text(L10n.tr("保存远程画面预览"),16,false),new LinearLayout.LayoutParams(0,-2,1));previewSwitch=new Switch(this);previewSwitch.setContentDescription(L10n.tr("保存远程画面预览"));preview.addView(previewSwitch);privacy.addView(preview);
        previewSwitch.setOnCheckedChangeListener((button,checked)->{if(updatingPreviewSwitch)return;if(checked){renderPreviews();confirmPreviewSaving();}else previews.setEnabled(false);});
        ui.divider(privacy);clearPreviewsButton=ui.action(L10n.tr("清除预览图"),RED,this::confirmClearPreviews);clearPreviewsButton.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);clearPreviewsButton.setTypeface(Typeface.DEFAULT);clearPreviewsButton.setPadding(dp(16),0,dp(16),0);privacy.addView(clearPreviewsButton,ui.size(-1,48));
        previewCleanupError=text("",12,false);previewCleanupError.setTextColor(RED);previewCleanupError.setPadding(dp(16),dp(8),dp(16),dp(12));privacy.addView(previewCleanupError);renderPreviews();
        ui.gap(content,28);LinearLayout about=section(content,"",MobileUi.SETTINGS_CARD_RADIUS);LinearLayout aboutLink=link(about,L10n.tr("关于"),L10n.tr("新版本"),this::about);aboutUpdateRow=aboutLink;
        aboutUpdateLabel=(TextView)aboutLink.getChildAt(1);aboutUpdateLabel.setPadding(0,0,dp(8),0);
        aboutUpdateDot=updateDot();LinearLayout.LayoutParams dotPosition=new LinearLayout.LayoutParams(dp(8),dp(8));dotPosition.setMarginEnd(dp(8));aboutLink.addView(aboutUpdateDot,2,dotPosition);renderAppUpdates();
    }
    private EditText serverField(LinearLayout parent, String title, String hint, int inputType) {
        TextView label = text(title, 14, false);
        parent.addView(label);
        ui.gap(parent, 6);
        EditText input = field(hint, inputType);
        input.setId(View.generateViewId());
        label.setLabelFor(input.getId());
        input.setContentDescription(title);
        input.setPaddingRelative(dp(14), dp(8), dp(14), dp(8));
        input.setMinHeight(dp(48));
        parent.addView(input, ui.size(-1, -2));
        return input;
    }

    private void serverSettings(LinearLayout content) {
        boolean custom = !host.equals("api.crossdesk.cn") || port != 9099;
        LinearLayout card = section(content, "", MobileUi.SETTINGS_CARD_RADIUS);
        String title = L10n.tr("服务器");
        LinearLayout header = linkRow(card, title, custom ? L10n.tr("自定义") : L10n.tr("默认"));
        TextView detail = (TextView) header.getChildAt(1);
        TextView arrow = (TextView) header.getChildAt(2);
        arrow.setText("›");
        arrow.setGravity(Gravity.CENTER);
        arrow.setMinWidth(dp(16));

        LinearLayout fields = column();
        fields.setVisibility(View.GONE);
        card.addView(fields);
        ui.divider(fields);
        LinearLayout form = column();
        form.setPaddingRelative(dp(16), 0, dp(16), dp(12));
        fields.addView(form);
        Switch toggle = new Switch(this);
        toggle.setText(L10n.tr("使用自定义服务器"));
        toggle.setTextSize(16);
        toggle.setTextColor(INK);
        toggle.setSwitchPadding(dp(12));
        toggle.setMinimumHeight(dp(48));
        toggle.setChecked(custom);
        form.addView(toggle, ui.size(-1, -2));

        LinearLayout endpoint = column();
        form.addView(endpoint);
        int addressType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
        EditText address = serverField(endpoint, L10n.tr("服务器地址"), "server.example.com", addressType);
        address.setText(custom ? host : "");
        ui.gap(endpoint, 12);
        EditText number = serverField(endpoint, L10n.tr("服务器端口"), "9099", InputType.TYPE_CLASS_NUMBER);
        number.setText(custom ? String.valueOf(port) : "");
        ui.gap(endpoint, 12);
        endpoint.setVisibility(custom ? View.VISIBLE : View.GONE);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            endpoint.setVisibility(checked ? View.VISIBLE : View.GONE);
            String value = checked ? L10n.tr("自定义") : L10n.tr("默认");
            detail.setText(value);
            header.setContentDescription(title + "，" + value);
        });

        EditText proxy = serverField(form, L10n.tr("HTTP 代理"), "proxy:8080", addressType);
        proxy.setText(preferences.getString(NativeSession.PROXY_PREFERENCE, ""));
        ui.gap(form, 6);
        TextView hint = text(L10n.tr("留空时直接连接。"), 13, false);
        hint.setTextColor(SECONDARY);
        form.addView(hint);

        Runnable saveAndCollapse = () -> {
            if (!saveNetworkSettings(toggle.isChecked(), address, number, proxy)) return;
            hideKeyboard();
            fields.setVisibility(View.GONE);
            arrow.setRotation(0);
            boolean savedCustom = !host.equals("api.crossdesk.cn") || port != 9099;
            toggle.setChecked(savedCustom);
            address.setText(savedCustom ? host : "");
            number.setText(savedCustom ? String.valueOf(port) : "");
            proxy.setText(preferences.getString(NativeSession.PROXY_PREFERENCE, ""));
        };
        ui.divider(fields);
        fields.addView(ui.action(L10n.tr("完成"), BLUE, saveAndCollapse));
        header.setOnClickListener(v -> {
            if (fields.getVisibility() == View.VISIBLE) saveAndCollapse.run();
            else {
                fields.setVisibility(View.VISIBLE);
                arrow.setRotation(90);
            }
        });
        backAction = () -> {
            if (fields.getVisibility() != View.VISIBLE || saveNetworkSettings(toggle.isChecked(), address, number, proxy)) {
                hideKeyboard();
                home("");
            }
        };
    }
    private void hardwareKeySwitch(LinearLayout card, String label, String preference, java.util.function.Consumer<Boolean> update) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(16), dp(10), dp(16), dp(10));
        item.addView(text(label, 16, false), new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(this);
        toggle.setContentDescription(label);
        toggle.setChecked(preferences.getBoolean(preference, false));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            preferences.edit().putBoolean(preference, checked).apply();
            update.accept(checked);
        });
        item.addView(toggle);
        card.addView(item);
    }
    private void showPairingInfo(){
        NativeSession.pairingInfo(this,localIdentity,info->{
            if(isFinishing()||isDestroyed()||(!page.equals("settings")&&!page.equals("home")))return;
            if(info==null){toast(L10n.tr("安全存储不可用，请解锁设备后重试"));return;}
            TextView fingerprint=text(info.optString("fingerprint").replaceAll("(.{4})(?!$)","$1 "),14,false);
            fingerprint.setTypeface(android.graphics.Typeface.MONOSPACE);fingerprint.setTextIsSelectable(true);fingerprint.setPadding(dp(24),dp(16),dp(24),dp(16));
            new AlertDialog.Builder(this).setTitle(L10n.tr("本机配对信息"))
                .setMessage(L10n.tr("将配对信息添加到被控端的可信设备列表，并核对指纹。"))
                .setView(fingerprint).setNegativeButton(L10n.tr("取消"),null)
                .setPositiveButton(L10n.tr("复制配对信息"),(dialog,which)->{
                    try{((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("CrossDesk",info.getString("pairing")));toast(L10n.tr("配对信息已复制。"));}
                    catch(Exception error){toast(L10n.tr("无法复制配对信息，请重试。"));}
                }).show();
        });
    }
    private void confirmPreviewSaving(){
        previewDialog=new AlertDialog.Builder(this).setTitle(L10n.tr("保存远程画面预览？"))
            .setMessage(L10n.tr("预览可能包含远程电脑上的个人或工作信息。开启后，每次连接会自动将一张画面保存在本机并显示在最近连接中。你可以随时关闭并清除。"))
            .setNegativeButton(L10n.tr("取消"),null).setPositiveButton(L10n.tr("开启保存"),(d,w)->previews.setEnabled(true)).show();
        previewDialog.setOnDismissListener(d->{previewDialog=null;renderPreviews();});
    }
    private void confirmClearPreviews(){
        previewDialog=new AlertDialog.Builder(this).setTitle(L10n.tr("清除预览图？"))
            .setMessage(L10n.tr("将删除本机保存的所有远程预览图，保留连接记录和密码。")+(previews.enabled()?L10n.tr("后续连接仍会保存新的预览图。"):""))
            .setNegativeButton(L10n.tr("取消"),null).setPositiveButton(L10n.tr("清除"),(d,w)->previews.clear()).show();
        previewDialog.setOnDismissListener(d->previewDialog=null);
    }
    private void renderPreviews(){
        if(previews==null)return;
        if(!previews.enabled()||previews.cleaning)previewCapture=null;
        if(previewSwitch!=null){updatingPreviewSwitch=true;previewSwitch.setChecked(previews.enabled());previewSwitch.setEnabled(preferences.getBoolean("networkConsent",false)&&!previews.cleaning);updatingPreviewSwitch=false;}
        if(clearPreviewsButton!=null){clearPreviewsButton.setText(previews.cleaning?L10n.tr("正在清除…"):L10n.tr("清除预览图"));clearPreviewsButton.setEnabled(!previews.cleaning);}
        if(previewCleanupError!=null){previewCleanupError.setText(previews.cleanupError);previewCleanupError.setVisibility(previews.cleanupError.isEmpty()?View.GONE:View.VISIBLE);}
        if(homeView!=null)homeView.renderPreviews();
        if(detailView!=null)detailView.loadPreview();
    }
    private void capturePreviewIfNeeded(){
        if(!ready||video==null||previewCapture==null||previewCopying||!previews.current(previewCapture))return;
        if(!history.contains(serverKey(),connectedRemote)){previewCapture=null;return;}
        RemotePreviewStore.Capture capture=previewCapture;NativeSession source=session;previewCopying=true;
        video.capturePreview(bitmap->{
            if(session!=source||previewCapture!=capture||!previews.current(capture)){if(bitmap!=null)bitmap.recycle();return;}
            previewCopying=false;
            if(bitmap!=null){previewCapture=null;previews.save(capture,bitmap);}
            else if(++previewAttempts>=3)previewCapture=null;
        });
    }
    private SegmentedControl segments(String[] titles,int selected,boolean enabled,java.util.function.IntConsumer changed){
        return new SegmentedControl(ui,titles,selected,enabled,changed);
    }
    private boolean saveNetworkSettings(boolean custom, EditText address, EditText number, EditText proxy) {
        String name = "api.crossdesk.cn";
        int value = 9099;
        if (custom) {
            name = address.getText().toString().trim();
            if (name.length() > 253 || !name.matches("[A-Za-z0-9.-]+") || name.startsWith(".") || name.endsWith(".")) {
                address.setError(L10n.tr("填写主机名或 IPv4 地址，不含协议和路径"));
                return false;
            }
            try { value = Integer.parseInt(number.getText().toString()); }
            catch (NumberFormatException e) { number.setError(L10n.tr("请输入 1–65535 范围内的端口")); return false; }
            if (value < 1 || value > 65535) { number.setError(L10n.tr("端口范围为 1–65535")); return false; }
        }
        String normalized = NativeSession.normalizeProxy(proxy.getText().toString());
        if (normalized == null) {
            proxy.setError(L10n.tr("代理地址无效。请输入网络管理员提供的 HTTP 代理，例如 proxy.example:8080。"));
            return false;
        }
        host = name;
        port = value;
        preferences.edit().putString("host", host).putInt("port", port)
                .putString(NativeSession.PROXY_PREFERENCE, normalized).apply();
        ensureSignaling();
        return true;
    }
    private void announcements(){
        installRoot("announcements",false);LinearLayout bar=navigation(L10n.tr("通知公告"),()->home(""));
        bar.removeViewAt(bar.getChildCount()-1);announcementRefresh=ui.iconButton("refresh",L10n.tr("刷新公告"),announcementInbox::refresh);bar.addView(announcementRefresh,ui.size(44,44));
        announcementView=new AnnouncementView(ui,announcementInbox,null,this::announcementDetail,this::connectAnnouncements);
        root.addView(announcementView,new LinearLayout.LayoutParams(-1,0,1));announcementInbox.refresh();renderAnnouncements();
    }
    private void announcementDetail(AnnouncementInbox.Item item){
        installRoot("announcement-detail",false);navigation(L10n.tr("公告详情"),this::announcements);
        announcementView=new AnnouncementView(ui,announcementInbox,item,this::announcementDetail,this::connectAnnouncements);
        root.addView(announcementView,new LinearLayout.LayoutParams(-1,0,1));announcementInbox.markRead(item);
    }
    private void connectAnnouncements(){
        if(!preferences.getBoolean("networkConsent",false))consent(()->{ensureSignaling();renderAnnouncements();});
        else{stopSignaling();ensureSignaling();}
    }
    private void renderAnnouncements(){
        if(homeView!=null)homeView.renderNoticesAndUpdates(announcementInbox.unread,appUpdates.updateAvailable());
        if(announcementRefresh!=null){boolean enabled=announcementInbox.isConnected()&&!announcementInbox.loading;announcementRefresh.setEnabled(enabled);announcementRefresh.setAlpha(enabled?1:.4f);}
        if(announcementView!=null)announcementView.render();
    }
    @Override public void announcement(JSONObject message){
        if(!preferences.getBoolean("networkConsent",false)||signalState!=1)return;
        if("announcements_changed".equals(message.optString("type")))announcementInbox.catalogChanged(message.optBoolean("reset_pages"));else announcementInbox.receive(message);
    }
    @Override public void announcementFailed(String requestId){announcementInbox.failed(requestId);}
    private void privacyPage(){
        LinearLayout content=formPage("privacy",L10n.tr("隐私与授权"),this::settings);LinearLayout card=section(content,"");boolean consent=preferences.getBoolean("networkConsent",false);link(card,L10n.tr("授权状态"),consent?L10n.tr("已授权"):L10n.tr("未授权"),()->{});ui.divider(card);link(card,L10n.tr("隐私政策"),"",this::privacyPolicyPage);
        footer(content,L10n.tr("设备身份及选择保存的访问密码使用 Android Keystore 加密。连接记录仅保存在本机，不纳入设备备份。剪贴板内容在结束会话时清除。离开应用后通过画中画或连接通知保持会话，可在应用或通知中断开。"));
        if(consent)content.addView(ui.action(L10n.tr("撤回联网授权"),RED,()->new AlertDialog.Builder(this).setTitle(L10n.tr("撤回联网授权？")).setMessage(L10n.tr("撤回后将停止远程连接、关闭画面预览保存并清除已有预览。连接记录和密码会保留，重新连接前需再次授权。")).setNegativeButton(L10n.tr("取消"),null).setPositiveButton(L10n.tr("撤回"),(d,w)->{preferences.edit().putBoolean("networkConsent",false).apply();appUpdates.setEnabled(false);previews.setEnabled(false);stopSignaling();announcementInbox.reset();privacyPage();}).show()));else content.addView(ui.primary(L10n.tr("阅读并授权"),()->consent(this::privacyPage)));
    }
    private void privacyPolicyPage(){
        installRoot("privacy-policy",false);navigation(L10n.tr("隐私政策"),this::privacyPage);
        root.addView(new PrivacyPolicyDocument(this).view(ui),new LinearLayout.LayoutParams(-1,0,1));
    }
    String applicationVersion(){
        try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(android.content.pm.PackageManager.NameNotFoundException error){return "";}
    }
    View updateDot(){View dot=new View(this);dot.setBackground(ui.background(RED,4));dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return dot;}
    boolean hasNetworkConsent(){return preferences.getBoolean("networkConsent",false);}
    void checkAppUpdates(){
        if(hasNetworkConsent())appUpdates.checkNow();
        else consent(appUpdates::checkNow);
    }
    private void renderAppUpdates(){
        boolean available=appUpdates.updateAvailable();
        if(homeView!=null)homeView.renderNoticesAndUpdates(announcementInbox.unread,available);
        if(aboutUpdateDot!=null)aboutUpdateDot.setVisibility(available?View.VISIBLE:View.GONE);
        if(aboutUpdateLabel!=null)aboutUpdateLabel.setVisibility(available?View.VISIBLE:View.GONE);
        if(aboutUpdateRow!=null)aboutUpdateRow.setContentDescription(available?L10n.tr("关于，有新版本"):L10n.tr("关于"));
        if(aboutPages!=null&&page.equals("about"))aboutPages.renderUpdates();
    }
    private void about(){
        if(aboutPages==null)aboutPages=new AboutPages(this,ui,this::settings,appUpdates);aboutPages.show();
    }
    private void sendText(String value){sendTextEdit(0,value);}
    private boolean sendTextEdit(int count,String value){
        if(session==null)return false;
        if(session.textEdit(count,value))return true;
        toast(L10n.tr("当前远端不支持直接输入此文本，请使用支持文本输入的被控端版本，或通过剪贴板发送"));return false;
    }
    private void sendKeyChord(int code, int... modifiers) {
        if (!ready || session == null) return;
        // Capture ownership on the input thread before queuing the chord on RTC.
        int[] addedModifiers = Arrays.stream(RemoteShortcuts.normalize(modifiers))
                .filter(modifier -> !physicalKeyboard.isHeld(modifier)).toArray();
        session.chord(code, addedModifiers, !physicalKeyboard.isHeld(code));
    }
    private void shortcut(int code){sendKeyChord(code, hostPlatform.equals("macos") ? 0x5B : 0x11);}
    private void selectDisplay(){
        if(!ready)return;int count=Math.min(displays.length(),8);if(count==0){toast(L10n.tr("等待远端屏幕信息"));return;}String[] labels=new String[count];for(int i=0;i<count;i++){JSONObject display=displays.optJSONObject(i);labels[i]=(i+1)+" · "+(display==null?L10n.tr("显示器"):display.optString("name",L10n.tr("显示器")));}new AlertDialog.Builder(this).setTitle(L10n.tr("显示器")).setItems(labels,(d,w)->{if(session!=null){if(w!=selectedDisplay&&video!=null)video.resetViewport();selectedDisplay=w;session.control(4,w);if(controls!=null)controls.displayResolutions(displayResolutions,selectedDisplay);if(controls!=null)controls.resetVideoStatistics();}}).show();
    }
    private void secureAttention(){
        if(!ready||session==null||!hostPlatform.equals("windows"))return;
        if(!remoteServiceAvailable){controlFeedback(L10n.tr("请在远端启用 CrossDesk 系统服务后重试"));return;}
        session.secureAttention();
    }
    private void chooseFile(){
        if(!ready||session==null)return;
        openDocument(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),PICK_FILE);
    }
    private void saveReceivedFile(){
        if(!ready||session==null||receivedFile==null)return;
        documentToSave=receivedFile;
        openDocument(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,receivedFile.getName()),SAVE_FILE);
    }
    private void openDocument(Intent intent,int request){
        if(documentSession!=null)return;
        documentSession=session;releaseKeys();
        pictureInPicture.choosingDocument(true);updatePictureInPicture();
        try{startActivityForResult(intent,request);mainHandler.postDelayed(documentTimeout,5*60*1000);}
        catch(android.content.ActivityNotFoundException error){documentSession=null;documentToSave=null;pictureInPicture.choosingDocument(false);updatePictureInPicture();controlFeedback(L10n.tr("此设备没有可用的文件选择器"));}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK_FILE&&request!=SAVE_FILE)return;
        NativeSession source=documentSession;java.io.File saved=documentToSave;
        documentSession=null;documentToSave=null;mainHandler.removeCallbacks(documentTimeout);
        pictureInPicture.choosingDocument(false);updatePictureInPicture();
        if(source==null||source!=session||!ready||result!=RESULT_OK||data==null||data.getData()==null)return;
        if(request==PICK_FILE)source.sendFile(data.getData());else if(saved!=null)source.saveFile(saved,data.getData());
    }
    @Override public void fileTransfer(String name,double progress,boolean sending,java.io.File received){
        if(!ready)return;
        if(received!=null)receivedFile=received;
        String fileStatus=progress<0?L10n.format("{0} 传输失败",name):(sending?L10n.tr("发送 "):L10n.tr("接收 "))+name+(progress>=1?L10n.tr(" · 已完成"):" · "+(int)(progress*100)+"%");
        if(controls!=null)controls.fileStatus(fileStatus,receivedFile!=null);
        if(progress<0||progress>=1)toast(fileStatus);
    }
    @Override public void controlFeedback(String message){
        toast(message);
    }
    private void clipboard() {
        NativeSession target = session;
        if (!ready || target == null) return;
        EditText input = field(L10n.tr("要发送到远端的文本"),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setSingleLine(false);
        input.setMinLines(3);
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        try {
            ClipData clip = clipboard.getPrimaryClip();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    CharSequence text = clip.getItemAt(i).getText();
                    if (!TextUtils.isEmpty(text)) {
                        input.setText(text.toString());
                        break;
                    }
                }
            }
        } catch (SecurityException denied) {
            input.setError(L10n.tr("无法访问剪贴板，请重试。"));
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(L10n.tr("剪贴板")).setView(input)
                .setMessage(L10n.tr("发送后，在远程键盘中点击“粘贴”。接收的远端文本可手动复制到本机。"))
                .setNegativeButton(L10n.tr("关闭"), null)
                .setNeutralButton(L10n.tr("复制远端文本"), (d, w) -> {
                    if (!remoteClipboard.isEmpty()) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("CrossDesk", remoteClipboard));
                    }
                })
                .setPositiveButton(L10n.tr("发送文本"), null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = input.getText().toString();
            if (text.isEmpty()) {
                input.setError(L10n.tr("剪贴板中没有文本"));
                return;
            }
            byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if (bytes.length > NativeSession.MAX_CLIPBOARD_BYTES) {
                input.setError(L10n.tr("文本超过 128 KB"));
                return;
            }
            if (text.indexOf('\0') >= 0 || !ready || session != target || target.isClosed()) {
                input.setError(L10n.tr("指令发送失败，请重试"));
                return;
            }
            target.sendClipboard(bytes);
            dialog.dismiss();
        });
    }
    void licenseDocument(String title,String value,Runnable back){
        installRoot("document:"+title,false);navigation(title,back);
        // Bound each selectable accessibility node while keeping every character of long notices.
        java.util.List<String> chunks=new java.util.ArrayList<>();
        for(int start=0;start<value.length();){int end=Math.min(start+4000,value.length());if(end<value.length()){int newline=value.lastIndexOf('\n',end-1);if(newline>start)end=newline+1;else if(Character.isHighSurrogate(value.charAt(end-1)))end--;}chunks.add(value.substring(start,end));start=end;}
        ListView paragraphs=new ListView(this);paragraphs.setBackgroundColor(Color.WHITE);paragraphs.setDivider(null);paragraphs.setClipToPadding(false);paragraphs.setPadding(0,dp(8),0,dp(8));
        paragraphs.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,chunks){
            @Override public View getView(int position,View reuse,ViewGroup parent){
                TextView item=(TextView)super.getView(position,reuse,parent);item.setTextColor(INK);item.setTextSize(16);item.setAutoLinkMask(android.text.util.Linkify.WEB_URLS);item.setText(getItem(position));item.setTextIsSelectable(true);item.setLinksClickable(true);item.setLinkTextColor(BLUE);item.setPadding(dp(16),dp(8),dp(16),dp(8));return item;
            }
        });root.addView(paragraphs,new LinearLayout.LayoutParams(-1,0,1));
    }
    private void ensureSignaling(){
        if(!foreground||!preferences.getBoolean("networkConsent",false))return;
        if(signaling!=null&&!signaling.isClosed()&&signalingServer.equals(serverKey())
                && signaling.signalingProxy.equals(preferences.getString(NativeSession.PROXY_PREFERENCE, ""))) return;
        if(!announcementServer.equals(serverKey())){announcementInbox.reset();announcementServer=serverKey();}
        stopSignaling();signalState=0;signalError="";signalingServer=serverKey();
        signaling=new NativeSession(this,host,port,"","",this);
        renderSignaling();signaling.start();
    }
    private void stopSignaling(){
        mainHandler.removeCallbacks(presenceTick);recentPresence.setConnected(false,android.os.SystemClock.elapsedRealtime());
        announcementInbox.setConnected(false);
        if(signaling!=null)signaling.close();
        signaling=null;signalingServer="";localIdentity="";signalState=-1;signalError="";renderSignaling();
    }
    private void renderSignaling(){
        boolean consent=preferences.getBoolean("networkConsent",false);
        if(homeView!=null)homeView.renderSignaling(consent,signalState,signalError,localIdentity);
        if(identitySummary!=null)identitySummary.setText(!consent?L10n.tr("完成隐私授权后登记本机身份"):!localIdentity.isEmpty()?L10n.format("本机 ID  {0}",localIdentity):!signalError.isEmpty()?signalError:L10n.tr("正在获取本机 ID…"));
    }
    @Override public void signaling(int state,String deviceId){
        signalState=state;localIdentity=deviceId;signalError="";renderSignaling();
        if(state==1&&session!=null&&!ready)session.connectAs(deviceId);
        long now=android.os.SystemClock.elapsedRealtime();recentPresence.watch(history.list(serverKey()),now);
        recentPresence.setConnected(foreground&&preferences.getBoolean("networkConsent",false)&&state==1&&!deviceId.isEmpty(),now);
        mainHandler.removeCallbacks(presenceTick);if(recentPresence.isConnected())mainHandler.postDelayed(presenceTick,1000);
        if(preferences.getBoolean("networkConsent",false)){announcementInbox.configure(host,port,deviceId);announcementInbox.setConnected(state==1);}
    }
    @Override public void presence(JSONObject message){recentPresence.receive(message,android.os.SystemClock.elapsedRealtime());}
    @Override public void status(String value){if(session!=null&&status!=null)status.setText(value);}
    @Override public void connected(){
        // Transport readiness can be reported again after ICE changes its selected path.
        // The first success consumes pendingPassword; a duplicate must not save it again.
        if(session==null||ready)return;ready=true;if(progressDialog!=null){progressDialog.dismiss();progressDialog=null;}
        try{history.save(serverKey(),connectedRemote,connectedRemote,hostPlatform,rememberPassword,pendingPassword,session.verifiedKey);}catch(Exception error){toast(L10n.tr("密码保存失败，本次连接仍可使用"));}pendingPassword="";
        windowsUnlockAttemptedAuto=false;windowsUnlockRejectedOnce=false;pendingUnlockCandidate="";pendingUnlockFromPreset=false;
        pinAutoAttemptedForCurrentLock=false;pinUnlockSuccessPending=false;pointerCaptureNotified=false;
        cancelPendingPinUnlock();
        autoKeyboardTrigger.reset();
        boolean enterViewOnly=pendingConnectViewOnly;pendingConnectViewOnly=false;
        if(enterViewOnly)session.setViewOnly(true);
        sessionScreen();
        if(enterViewOnly)toast(L10n.tr("已进入仅观看模式"));
        if(!canUsePictureInPicture())prepareBackgroundSession(true);
        if(videoSettings.supported&&videoSettings.requestId==0)updateVideoSettings(videoSettings.selection, 0);
        if(foreground&&preferences.getBoolean("networkConsent",false))remoteVersionCheck.connected();
        maybeRunPendingPostConnectAction();
    }
    @Override public void ended(String reason){
        if(session!=null)end(reason);
    }
    @Override public void signalingEnded(String reason){
        stopSignaling();signalError=reason;renderSignaling();
        if(session!=null&&!ready&&!connectedRemote.contains(":"))end(reason);
    }
    @Override public void hostKeyChanged(String oldKey,String newKey){
        String id=connectedRemote;
        end("");
        if(!foreground || !newKey.matches("[0-9a-f]{64}"))return;
        String keys=oldKey+"\n↓\n"+newKey;
        new AlertDialog.Builder(this).setMessage(L10n.tr("设备身份已变化。核对以下公钥指纹后，重新输入密码。")+"\n"+keys)
            .setNegativeButton(L10n.tr("取消"),null)
            .setNeutralButton(L10n.tr("复制指纹"),(d,w)->getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("CrossDesk",keys)))
            .setPositiveButton(L10n.tr("连接新设备"),(d,w)->{expectedHostKey=newKey;passwordSheet(id,"",true);}).show();
    }
    @Override public void passwordRejected(){
        if(session==null)return;
        String id=connectedRemote;boolean remember=rememberPassword;
        end("");
        // Let the user replace an expired credential; never retry it automatically.
        if(foreground)passwordSheet(id,L10n.tr("访问密码错误，请重新输入"),remember);
    }
    private void cancelVideoSettingsTimeout(){if(videoSettingsTimeout!=null)mainHandler.removeCallbacks(videoSettingsTimeout);videoSettingsTimeout=null;}
    private void showRemoteUpdate(){
        if(!ready||session==null||!foreground||pictureInPictureUi||isInPictureInPictureMode()||isFinishing()||!preferences.getBoolean("networkConsent",false))return;
        remoteUpdateDialog=new AlertDialog.Builder(this).setTitle(L10n.tr("升级提示")).setMessage(L10n.tr(RemoteVersionCheck.NOTICE)).setPositiveButton(L10n.tr("知道了"),null).create();
        remoteUpdateDialog.setOnDismissListener(dialog->remoteUpdateDialog=null);
        remoteUpdateDialog.setCanceledOnTouchOutside(false);
        remoteUpdateDialog.show();
    }
    private void resetRemoteVersionCheck(){
        remoteVersionCheck.reset();
        if(remoteUpdateDialog!=null){remoteUpdateDialog.dismiss();remoteUpdateDialog=null;}
    }
    private void cancelDisplayResolutionTimeout(){if(displayResolutionTimeout!=null)mainHandler.removeCallbacks(displayResolutionTimeout);displayResolutionTimeout=null;}
    private void updateDisplayResolution(RemoteDisplayResolutions.Mode mode){
        if(!ready||session==null||!hasNetworkConsent())return;
        RemoteDisplayResolutions.Display display=displayResolutions.display(selectedDisplay);
        if(!displayResolutions.pending&&display!=null&&display.supports(mode)&&display.current.same(mode)){
            session.rememberDisplayResolution(display);return;
        }
        RemoteDisplayResolutions.Request request=displayResolutions.begin(selectedDisplay,mode);if(request==null)return;
        cancelDisplayResolutionTimeout();session.displayResolution(request);
        if(controls!=null)controls.displayResolutions(displayResolutions,selectedDisplay);
        displayResolutionTimeout=()->{displayResolutions.expire(request.id);if(controls!=null)controls.displayResolutions(displayResolutions,selectedDisplay);};
        mainHandler.postDelayed(displayResolutionTimeout,10000);
    }
    @Override public void displayResolutionFailed(long requestId){
        displayResolutions.expire(requestId);
        if(!displayResolutions.pending)cancelDisplayResolutionTimeout();
        if(controls!=null)controls.displayResolutions(displayResolutions,selectedDisplay);
    }
    private RemoteVideoSettings loadVideoDefaults(SharedPreferences defaults) {
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        return new RemoteVideoSettings(defaults, Math.max(metrics.widthPixels, metrics.heightPixels));
    }
    private void resetVideoSettings(){
        cancelDisplayResolutionTimeout();displayResolutions=new RemoteDisplayResolutions();
        cancelVideoSettingsTimeout();
        videoSettings = loadVideoDefaults(sessionDefaults);
    }
    private void updateVideoSettings(RemoteVideoSettings.Values value, int saveFields){
        if(!ready||session==null||!hasNetworkConsent())return;
        long request=videoSettings.begin(value, saveFields);if(request<0)return;
        cancelVideoSettingsTimeout();if(controls!=null)controls.videoSettings(videoSettings);session.videoSettings(value,request);
        videoSettingsTimeout=()->{videoSettings.expire(request);if(controls!=null)controls.videoSettings(videoSettings);};mainHandler.postDelayed(videoSettingsTimeout,5000);
    }
    @Override public void data(JSONObject message){
        if(session==null)return;
        if(message.optInt("type",-1)==3||message.optInt("type",-1)==16){
            RemoteDisplayResolutions.Display confirmed=displayResolutions.receive(message);
            if(confirmed!=null&&session!=null)session.rememberDisplayResolution(confirmed);
            if(!displayResolutions.pending)cancelDisplayResolutionTimeout();
            if(controls!=null)controls.displayResolutions(displayResolutions,selectedDisplay);
            if(message.optInt("type",-1)==16)return;
        }
        if(message.optInt("type",-1)==5){JSONObject service=message.optJSONObject("service_status");remoteServiceAvailable=service!=null&&service.optBoolean("available",false);return;}
        if(message.optInt("type",-1)==12){if(!ready)return;videoSettings.receive(message);if(!videoSettings.pending)cancelVideoSettingsTimeout();if(controls!=null)controls.videoSettings(videoSettings);return;}
        JSONObject info=message.optJSONObject("host_info");
        if(info!=null){
            hostPlatform=info.optString("platform","");JSONArray list=info.optJSONArray("displays");if(list!=null)displays=list;history.metadata(serverKey(),connectedRemote,info.optString("host_name"),hostPlatform);
            if(controls!=null)controls.setHostPlatform(hostPlatform);
            syncKeyboardCapture();
            if(video!=null)video.refreshCursorVisibility();
            if(controls!=null)controls.refreshTouchCapability();
            if(controls!=null)controls.refreshSecurityPage();
            boolean wasSupported=videoSettings.supported;videoSettings.setSupported(info.optBoolean("supports_video_settings", false), info.optBoolean("supports_high_frame_rate", false));
            if(!videoSettings.supported)cancelVideoSettingsTimeout();
            if(controls!=null)controls.videoSettings(videoSettings);
            if(videoSettings.supported&&!wasSupported)updateVideoSettings(videoSettings.selection, 0);
            if(foreground&&preferences.getBoolean("networkConsent",false))remoteVersionCheck.hostInfo(info);
            maybeRunPendingPostConnectAction();
        }
    }
    private void maybeRunPendingPostConnectAction() {
        if (!ready || session == null || postConnectActionScheduled || pendingPostConnectAction.isEmpty()) return;
        if ("file".equals(pendingPostConnectAction)) {
            postConnectActionScheduled = true;
            pendingPostConnectAction = "";
            mainHandler.postDelayed(() -> {
                if (ready && session != null && "session".equals(page)) chooseFile();
            }, 350);
            return;
        }
        if (hostPlatform.isEmpty() || session.isViewOnly()) return;
        postConnectActionScheduled = true;
        final String action = pendingPostConnectAction;
        pendingPostConnectAction = "";
        final NativeSession target = session;
        mainHandler.postDelayed(() -> {
            if (ready && session == target && !target.isClosed() && !target.isViewOnly()) {
                executeQuickAction(action);
            }
        }, 450);
    }
    private void executeQuickAction(String action) {
        if (!ready || session == null || session.isViewOnly() || action == null || action.isEmpty()) return;
        switch (action) {
            case "desktop":
                break;
            case "show_desktop":
                if ("macos".equals(hostPlatform)) sendKeyChord(122);
                else sendKeyChord(68, 91);
                break;
            case "all_windows":
                if ("macos".equals(hostPlatform)) sendKeyChord(38, 17);
                else if ("linux".equals(hostPlatform)) sendKeyChord(91);
                else sendKeyChord(9, 91);
                break;
            case "explorer":
                if ("macos".equals(hostPlatform)) sendKeyChord(32, 91, 18);
                else sendKeyChord(69, 91);
                break;
            case "taskmgr":
                if ("macos".equals(hostPlatform)) sendKeyChord(27, 91, 18);
                else sendKeyChord(27, 17, 16);
                break;
            case "alt_tab":
                sendKeyChord(9, "macos".equals(hostPlatform) ? 91 : 18);
                break;
            case "lock":
                if ("macos".equals(hostPlatform)) sendKeyChord(81, 17, 91);
                else sendKeyChord(76, 91);
                break;
            case "terminal":
                runRemoteCommand("macos".equals(hostPlatform) ? "Terminal" : "powershell", "linux".equals(hostPlatform));
                break;
            default:
                if (action.startsWith("cmd:")) runRemoteCommand(action.substring(4), false);
                break;
        }
    }
    private void runRemoteCommand(String command, boolean linuxTerminal) {
        if (!ready || session == null || session.isViewOnly()) return;
        if (linuxTerminal) {
            sendKeyChord(84, 17, 18);
            return;
        }
        if ("linux".equals(hostPlatform)) sendKeyChord(113, 18);
        else if ("macos".equals(hostPlatform)) sendKeyChord(32, 91);
        else sendKeyChord(82, 91);
        final NativeSession target = session;
        mainHandler.postDelayed(() -> {
            if (!ready || session != target || target.isClosed() || target.isViewOnly()) return;
            sendTextEdit(0, command);
            mainHandler.postDelayed(() -> {
                if (ready && session == target && !target.isClosed() && !target.isViewOnly()) {
                    sendKeyChord(13);
                }
            }, 160);
        }, 500);
    }
    private void pollAutoKeyboardSettle() {
        applyAutoKeyboardAction(autoKeyboardTrigger.onSettleTimeout(
                android.os.SystemClock.elapsedRealtime(),
                session != null && session.isViewOnly(),
                controls != null && controls.isGameActive(),
                controls != null && controls.menuOpen()));
    }
    private void applyAutoKeyboardAction(AutoKeyboardTrigger.Action action) {
        if (action == AutoKeyboardTrigger.Action.NONE || !ready || session == null || session.isViewOnly()) return;
        if (action == AutoKeyboardTrigger.Action.OPEN_SOFT_KEYBOARD) {
            if (controls != null) controls.openKeyboardIfClosed();
        } else if (action == AutoKeyboardTrigger.Action.ACTIVATE_PHYSICAL_INPUT) {
            if (controls != null) controls.setPeripheralDiagnostic(L10n.tr("检测到文本输入光标 · 外接键盘已可直接输入"));
            if (canvas != null) canvas.requestFocus();
        }
    }
    @Override public void cursorStateChanged(int shape, boolean visible, boolean positionUpdate, float x, float y) {
        cursorShapeChanged(shape);
        if (video != null) video.onHostCursorState(positionUpdate, x, y);
    }
    @Override public void cursorShapeChanged(int shape) {
        if (!ready || session == null) return;
        long now = android.os.SystemClock.elapsedRealtime();
        AutoKeyboardTrigger.Action action = autoKeyboardTrigger.onHostCursorShapeChanged(
                shape, now,
                session.isViewOnly(),
                controls != null && controls.isGameActive(),
                controls != null && controls.menuOpen());
        if (action != AutoKeyboardTrigger.Action.NONE) {
            mainHandler.removeCallbacks(autoKeyboardSettleTask);
            applyAutoKeyboardAction(action);
        } else if (!autoKeyboardTrigger.hasPendingTap(now)) {
            mainHandler.removeCallbacks(autoKeyboardSettleTask);
        }
    }
    private void dismissWindowsUnlockDialog() {
        if (windowsUnlockDialog != null) { windowsUnlockDialog.dismiss(); windowsUnlockDialog = null; }
    }
    private String activeUnlockHostKey() {
        if (!pendingUnlockHostKey.isEmpty()) return pendingUnlockHostKey;
        if (session != null && !session.verifiedKey.isEmpty()) return session.verifiedKey;
        return history.fingerprint(serverKey(), connectedRemote);
    }
    private int resolvedWindowsUnlockMode() {
        if (sessionDefaults != null && sessionDefaults.contains(PeripheralPreferences.WINDOWS_UNLOCK_MODE)) {
            return PeripheralPreferences.windowsUnlockMode(sessionDefaults);
        }
        if (unlockStore != null && loadSavedPin().isEmpty()
                && !unlockStore.resolveForOffer(serverKey(), connectedRemote,
                        activeUnlockHostKey(), pendingUnlockAccount).password.isEmpty()) {
            return PeripheralPreferences.UNLOCK_MODE_PASSWORD;
        }
        return PeripheralPreferences.UNLOCK_MODE_PIN;
    }
    private String loadSavedPin() {
        if (unlockStore == null) return "";
        String key = activeUnlockHostKey();
        String pin = key.isEmpty() ? "" : unlockStore.load(serverKey(), connectedRemote, key, PIN_ACCOUNT);
        if (!pin.isEmpty()) return pin;
        String fallback = unlockStore.load(serverKey(), connectedRemote, WindowsUnlockStore.FALLBACK_HOST, PIN_ACCOUNT);
        if (!fallback.isEmpty() && !key.isEmpty()) {
            unlockStore.save(serverKey(), connectedRemote, key, PIN_ACCOUNT, fallback);
            unlockStore.forget(serverKey(), connectedRemote, WindowsUnlockStore.FALLBACK_HOST, PIN_ACCOUNT);
        }
        return fallback;
    }
    private boolean saveSavedPin(String pin) {
        if (unlockStore == null || pin == null || pin.isEmpty()) return false;
        String key = activeUnlockHostKey();
        String hostKey = key.isEmpty() ? WindowsUnlockStore.FALLBACK_HOST : key;
        boolean ok = unlockStore.save(serverKey(), connectedRemote, hostKey, PIN_ACCOUNT, pin);
        if (ok && !key.isEmpty()) {
            unlockStore.forget(serverKey(), connectedRemote, WindowsUnlockStore.FALLBACK_HOST, PIN_ACCOUNT);
        }
        return ok;
    }
    private void cancelPendingPinUnlock() {
        if (pinUnlockTask != null) {
            mainHandler.removeCallbacks(pinUnlockTask);
            pinUnlockTask = null;
        }
    }
    private void schedulePinTask(Runnable step, long delayMs) {
        cancelPendingPinUnlock();
        pinUnlockTask = () -> {
            pinUnlockTask = null;
            step.run();
        };
        mainHandler.postDelayed(pinUnlockTask, delayMs);
    }
    private static boolean hasValidPinChars(String secret) {
        if (secret == null || secret.isEmpty()) return false;
        for (int i = 0; i < secret.length(); i++) {
            if (KeyMap.ascii(secret.charAt(i)) == 0) return false;
        }
        return true;
    }
    private static boolean looksNumericPin(String secret) {
        if (secret == null || secret.length() < 4 || secret.length() > 12) return false;
        for (int i = 0; i < secret.length(); i++) {
            char ch = secret.charAt(i);
            if (ch < '0' || ch > '9') return false;
        }
        return true;
    }
    private void startPinUnlockSequence(String pin) {
        if (!ready || session == null || session.isClosed() || session.isViewOnly() || !hasValidPinChars(pin)) return;
        pinAutoAttemptedForCurrentLock = true;
        pinUnlockSuccessPending = true;
        Runnable checkAfterTyping = () -> {
            if (!ready || session == null || session.isClosed()) return;
            if (!session.privacyScreen.isLockedStage()) return;
            // Alphanumeric / custom-length PINs can require Return while numeric PINs auto-submit.
            session.key(0x0D, true);
            session.key(0x0D, false);
            schedulePinTask(() -> {
                if (ready && session != null && !session.isClosed() && session.privacyScreen.isLockedStage()) {
                    pinUnlockSuccessPending = false;
                    toast(L10n.tr("PIN 自动输入后仍未解锁，请检查 PIN 或在锁屏界面手动输入"));
                }
            }, 1800);
        };
        Runnable typeDigits = () -> {
            if (!ready || session == null || session.isClosed()) return;
            if (!session.typeAsciiCharacters(pin)) {
                pinUnlockSuccessPending = false;
                toast(L10n.tr("PIN 包含暂不支持的字符，请手动输入"));
                return;
            }
            schedulePinTask(checkAfterTyping, 450);
        };
        String stage = session.privacyScreen.interactiveStage;
        if ("credential-ui".equals(stage)) {
            schedulePinTask(typeDigits, 250);
            return;
        }
        if ("lock-screen".equals(stage)) {
            // Wake LockApp curtain into the default Windows Hello PIN field without typing into it.
            session.key(0x20, true);
            session.key(0x20, false);
        }
        final int[] attempts = {0};
        Runnable[] waitCredentialUi = new Runnable[1];
        waitCredentialUi[0] = () -> {
            if (!ready || session == null || session.isClosed()) return;
            if (!session.privacyScreen.isLockedStage()) {
                pinUnlockSuccessPending = false;
                return;
            }
            if ("credential-ui".equals(session.privacyScreen.interactiveStage) || ++attempts[0] >= 8) {
                schedulePinTask(typeDigits, 220);
            } else {
                schedulePinTask(waitCredentialUi[0], 200);
            }
        };
        schedulePinTask(waitCredentialUi[0], "lock-screen".equals(stage) ? 650 : 350);
    }
    private String buildWindowsUnlockSummary() {
        int mode = resolvedWindowsUnlockMode();
        if (mode == PeripheralPreferences.UNLOCK_MODE_PIN) {
            boolean pinSaved = !loadSavedPin().isEmpty();
            if (session != null && session.privacyScreen.isLockedStage()) {
                return L10n.tr(pinSaved
                        ? "当前处于锁屏状态，已启用 Windows Hello PIN 自动键入，也可点击下方手动解锁。"
                        : "当前处于锁屏状态，请填写 Windows Hello PIN 码并开启自动键入。");
            }
            return L10n.tr(pinSaved
                    ? "当前方式：Windows Hello PIN（已加密保存，锁屏时将自动唤醒并键入 PIN 解锁）。"
                    : "当前方式：Windows Hello PIN（尚未保存，请点击下方设置您的锁屏 PIN）。");
        }
        boolean saved = unlockStore != null && unlockStore.hasAnySaved(serverKey(), connectedRemote);
        if (!pendingUnlockNonce.isEmpty()) {
            return L10n.tr("检测到远端处于 Windows 锁屏，可点击下方立即输入账户密码解锁（请勿填 PIN）。");
        }
        if ("windows".equals(hostPlatform) && session != null && !session.hostWindowsUnlockSupported()) {
            return L10n.tr(saved
                    ? "已预设账户密码；当前电脑端暂未安装锁屏凭据组件（需升级电脑端，或改用 PIN 解锁模式）。"
                    : "当前电脑端暂未安装锁屏凭据组件；建议切换为 PIN 解锁，或升级电脑端后预设账户密码。");
        }
        return L10n.tr(saved
                ? "当前方式：账户密码（已加密保存；以锁屏状态连接时将通过凭据直解）。"
                : "当前方式：账户密码（请填写 Windows / 微软账户登录密码，勿填 PIN）。");
    }
    private void showConfigureWindowsUnlockDialog() {
        if (!ready || session == null) return;
        boolean locked = !pendingUnlockNonce.isEmpty() || session.privacyScreen.isLockedStage();
        if (locked) {
            showWindowsUnlockDialog(pendingUnlockNonce, pendingUnlockHostKey, pendingUnlockAccount,
                    windowsUnlockRejectedOnce ? L10n.tr("账户密码校验失败：请填写 Windows/微软账户密码，或切换为 PIN 模式") : "", false);
            return;
        }
        showWindowsUnlockDialog("", "", "", "", true);
    }
    @Override public void windowsUnlockOffer(String nonce, String hostKey, String account) {
        if (!ready || session == null || nonce.isEmpty()) return;
        pendingUnlockNonce = nonce;
        pendingUnlockHostKey = hostKey;
        pendingUnlockAccount = account;
        boolean autoEnabled = PeripheralPreferences.autoUnlockWindows(sessionDefaults);
        if (resolvedWindowsUnlockMode() == PeripheralPreferences.UNLOCK_MODE_PIN) {
            String savedPin = (autoEnabled && !pinAutoAttemptedForCurrentLock) ? loadSavedPin() : "";
            if (controls != null) controls.refreshSecurityPage();
            if (!savedPin.isEmpty()) {
                toast(L10n.tr("检测到 Windows 锁屏，正在自动输入 PIN 解锁…"));
                startPinUnlockSequence(savedPin);
                return;
            }
            if (!foreground || pictureInPictureUi || isInPictureInPictureMode() || isFinishing() || isDestroyed()) return;
            showWindowsUnlockDialog(nonce, hostKey, account, "", false);
            return;
        }
        WindowsUnlockStore.OfferMatch match = (autoEnabled && unlockStore != null)
                ? unlockStore.resolveForOffer(serverKey(), connectedRemote, hostKey, account)
                : new WindowsUnlockStore.OfferMatch("", false);
        if (controls != null) controls.refreshSecurityPage();
        if (!match.password.isEmpty() && !windowsUnlockRejectedOnce) {
            windowsUnlockAttemptedAuto = true;
            savePendingUnlockPassword = false;
            pendingUnlockFromPreset = match.promotedFromPreset;
            pendingUnlockCandidate = match.password;
            toast(L10n.tr("检测到 Windows 锁屏，正在自动解锁…"));
            session.submitWindowsUnlock(nonce, match.password, sent -> {
                if (!sent && foreground && !isFinishing() && !isDestroyed()) {
                    pendingUnlockFromPreset = false;
                    showWindowsUnlockDialog(nonce, hostKey, account, L10n.tr("自动解锁指令发送失败，请手动输入密码"), false);
                }
            });
            return;
        }
        if (!foreground || pictureInPictureUi || isInPictureInPictureMode() || isFinishing() || isDestroyed()) return;
        showWindowsUnlockDialog(nonce, hostKey, account,
                windowsUnlockRejectedOnce ? L10n.tr("账户密码校验失败：请填写 Windows/微软账户密码，或切换为 PIN 模式") : "", false);
    }
    @Override public void windowsUnlockResult(String status, String nonce, String hostKey, String account) {
        if (session == null) return;
        if ("accepted".equals(status)) {
            windowsUnlockRejectedOnce = false;
            pinUnlockSuccessPending = false;
            cancelPendingPinUnlock();
            if (!pendingUnlockCandidate.isEmpty() && unlockStore != null
                    && (savePendingUnlockPassword || pendingUnlockFromPreset)) {
                unlockStore.promote(serverKey(), connectedRemote, hostKey, account, pendingUnlockCandidate);
            }
            pendingUnlockCandidate = "";
            savePendingUnlockPassword = false;
            pendingUnlockFromPreset = false;
            pendingUnlockNonce = "";
            dismissWindowsUnlockDialog();
            if (controls != null) controls.refreshSecurityPage();
            toast(L10n.tr("远程 Windows 已解锁"));
        } else if ("rejected".equals(status)) {
            windowsUnlockRejectedOnce = true;
            pendingUnlockCandidate = "";
            savePendingUnlockPassword = false;
            if (windowsUnlockAttemptedAuto && unlockStore != null) {
                unlockStore.forgetOffer(serverKey(), connectedRemote, hostKey, account);
            }
            pendingUnlockFromPreset = false;
            windowsUnlockAttemptedAuto = false;
            if (controls != null) controls.refreshSecurityPage();
            toast(L10n.tr("账户密码校验失败（如您平时使用 PIN 解锁，请改用 PIN 模式）"));
        } else if ("expired".equals(status)) {
            pendingUnlockCandidate = "";
            savePendingUnlockPassword = false;
            pendingUnlockFromPreset = false;
            pendingUnlockNonce = "";
            dismissWindowsUnlockDialog();
            if (controls != null) controls.refreshSecurityPage();
        }
    }
    private void showWindowsUnlockDialog(String nonce, String hostKey, String account, String error, boolean presetOnly) {
        dismissWindowsUnlockDialog();
        final int[] selectedMode = {resolvedWindowsUnlockMode()};
        LinearLayout content = column();
        content.setPadding(dp(20), dp(10), dp(20), dp(4));
        TextView desc = text("", 13, false);
        desc.setTextColor(SECONDARY);
        content.addView(desc);
        ui.gap(content, 10);
        EditText secretInput = field("", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secretInput.setMinHeight(dp(46));
        TextView digitHint = text(L10n.tr("检测到纯数字输入：若这是 4~8 位 PIN 码，请选上方「Windows Hello PIN」，否则会提示用户名或密码不正确。"), 12, false);
        digitHint.setTextColor(0xFFB36B00);
        Runnable refreshModeUi = () -> {
            boolean pinMode = selectedMode[0] == PeripheralPreferences.UNLOCK_MODE_PIN;
            desc.setText(L10n.tr(pinMode
                    ? "使用 Windows Hello PIN 解锁：锁屏时自动唤醒画面并键入 PIN 码（适配常用 PIN 登录的 Windows 10/11）。"
                    : "使用 Windows / 微软账户密码直解：必须填写系统账户真实密码，请勿填写 4~6 位数字 PIN。"));
            secretInput.setHint(L10n.tr(pinMode ? "Windows Hello PIN 码" : "Windows / 微软账户登录密码"));
            boolean warnDigits = !pinMode && looksNumericPin(secretInput.getText().toString());
            digitHint.setVisibility(warnDigits ? View.VISIBLE : View.GONE);
        };
        SegmentedControl modePicker = segments(
                new String[]{L10n.tr("Windows Hello PIN"), L10n.tr("账户密码")},
                selectedMode[0] == PeripheralPreferences.UNLOCK_MODE_PIN ? 0 : 1,
                true,
                idx -> {
                    selectedMode[0] = idx == 0
                            ? PeripheralPreferences.UNLOCK_MODE_PIN
                            : PeripheralPreferences.UNLOCK_MODE_PASSWORD;
                    refreshModeUi.run();
                });
        LinearLayout top = column();
        top.addView(modePicker);
        ui.gap(top, 10);
        content.addView(top, 0);
        content.addView(secretInput, ui.size(-1, 46));
        if (!error.isEmpty()) secretInput.setError(error);
        ui.gap(content, 6);
        content.addView(digitHint);
        secretInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable s) { refreshModeUi.run(); }
        });
        CheckBox rememberCheck = new CheckBox(this);
        rememberCheck.setText(L10n.tr(presetOnly ? "开启 Windows 锁屏自动解锁" : "加密保存凭据，下次锁屏时自动解锁"));
        rememberCheck.setChecked(presetOnly || PeripheralPreferences.autoUnlockWindows(sessionDefaults));
        if (!presetOnly) {
            ui.gap(content, 6);
            content.addView(rememberCheck);
        }
        refreshModeUi.run();
        windowsUnlockDialog = new AlertDialog.Builder(this)
                .setTitle(L10n.tr(presetOnly ? "设置锁屏解锁方式" : "解锁远程 Windows"))
                .setView(content)
                .setNegativeButton(L10n.tr("取消"), null)
                .setPositiveButton(L10n.tr(presetOnly ? "保存" : "解锁"), null)
                .create();
        windowsUnlockDialog.setOnDismissListener(d -> {
            secretInput.setText("");
            windowsUnlockDialog = null;
        });
        windowsUnlockDialog.show();
        windowsUnlockDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!ready || session == null) return;
            String secret = secretInput.getText().toString();
            if (secret.isEmpty()) {
                secretInput.setError(L10n.tr(selectedMode[0] == PeripheralPreferences.UNLOCK_MODE_PIN
                        ? "请输入 Windows Hello PIN 码" : "请输入账户登录密码"));
                return;
            }
            if (selectedMode[0] == PeripheralPreferences.UNLOCK_MODE_PIN && !hasValidPinChars(secret)) {
                secretInput.setError(L10n.tr("PIN 仅支持数字或英文字符"));
                return;
            }
            PeripheralPreferences.setWindowsUnlockMode(sessionDefaults, selectedMode[0]);
            if (selectedMode[0] == PeripheralPreferences.UNLOCK_MODE_PIN) {
                if (presetOnly || rememberCheck.isChecked()) {
                    if (!saveSavedPin(secret)) {
                        secretInput.setError(L10n.tr("保存失败，请重试"));
                        return;
                    }
                    PeripheralPreferences.setAutoUnlockWindows(sessionDefaults, true);
                }
                windowsUnlockRejectedOnce = false;
                dismissWindowsUnlockDialog();
                if (controls != null) controls.refreshSecurityPage();
                if (presetOnly) {
                    toast(L10n.tr("已加密保存 PIN，Windows 锁屏时将自动解锁"));
                } else {
                    toast(L10n.tr("正在自动键入 PIN 解锁…"));
                    startPinUnlockSequence(secret);
                }
                return;
            }
            if (presetOnly) {
                if (unlockStore != null && unlockStore.savePreset(serverKey(), connectedRemote, activeUnlockHostKey(), secret)) {
                    PeripheralPreferences.setAutoUnlockWindows(sessionDefaults, true);
                    windowsUnlockRejectedOnce = false;
                    toast(L10n.tr("已加密保存账户解锁密码"));
                    dismissWindowsUnlockDialog();
                    if (controls != null) controls.refreshSecurityPage();
                } else {
                    secretInput.setError(L10n.tr("保存失败，请重试"));
                }
                return;
            }
            String submitNonce = pendingUnlockNonce.isEmpty() ? nonce : pendingUnlockNonce;
            if (submitNonce.isEmpty()) {
                secretInput.setError(L10n.tr("当前未收到系统凭据验证通道，若电脑使用 PIN 请切换上方为 PIN 模式"));
                return;
            }
            windowsUnlockAttemptedAuto = false;
            pendingUnlockCandidate = secret;
            savePendingUnlockPassword = rememberCheck.isChecked();
            session.submitWindowsUnlock(submitNonce, secret, sent -> {
                if (sent) {
                    toast(L10n.tr("正在验证账户密码…"));
                    dismissWindowsUnlockDialog();
                } else {
                    secretInput.setError(L10n.tr("发送解锁请求失败，请重试"));
                }
            });
        });
    }
    private void dismissPrivacyUnlockDialog() {
        if (privacyUnlockDialog != null) { privacyUnlockDialog.dismiss(); privacyUnlockDialog = null; }
    }
    @Override public void privacyChanged() {
        if (controls != null && session != null) {
            controls.privacyScreen(session.privacyScreen);
            controls.refreshSecurityPage();
        }
        if (ready && session != null && !session.isViewOnly()) {
            boolean lockedStage = session.privacyScreen.isLockedStage();
            if (!lockedStage) {
                pinAutoAttemptedForCurrentLock = false;
                cancelPendingPinUnlock();
                if (pinUnlockSuccessPending) {
                    pinUnlockSuccessPending = false;
                    pendingUnlockNonce = "";
                    dismissWindowsUnlockDialog();
                    if (controls != null) controls.refreshSecurityPage();
                    toast(L10n.tr("远程 Windows 已解锁"));
                }
            } else if (resolvedWindowsUnlockMode() == PeripheralPreferences.UNLOCK_MODE_PIN
                    && PeripheralPreferences.autoUnlockWindows(sessionDefaults)
                    && !pinAutoAttemptedForCurrentLock) {
                String savedPin = loadSavedPin();
                if (!savedPin.isEmpty()) {
                    toast(L10n.tr("检测到 Windows 锁屏，正在自动输入 PIN 解锁…"));
                    startPinUnlockSequence(savedPin);
                }
            }
        }
        if (!ready || session == null || !session.privacyScreen.unlockNotice) {
            dismissPrivacyUnlockDialog(); return;
        }
        if (!foreground || pictureInPictureUi || isInPictureInPictureMode() || isFinishing()) return;
        if (privacyUnlockDialog == null) {
            releaseKeys();
            if (controls != null) { controls.closeKeyboard(); controls.cancelMouseInput(); }
            if (video != null) video.releaseMouse();
            privacyUnlockDialog = new AlertDialog.Builder(this).setTitle(L10n.tr("隐私屏已被解锁"))
                .setMessage(L10n.tr("被控端已通过组合键解除隐私屏。点击“锁定”将重新开启隐私屏，并禁止本机使用组合键解锁。"))
                .setNegativeButton(L10n.tr("确认"), (dialog, which) -> {
                    if (session != null) session.privacyScreen.unlockNotice = false;
                    dismissPrivacyUnlockDialog();
                }).setPositiveButton(L10n.tr("锁定"), null).create();
            privacyUnlockDialog.setCancelable(false);
            privacyUnlockDialog.show();
            privacyUnlockDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                if (session != null) session.lockPrivacy();
            });
        }
        String feedback = session.privacyScreen.feedback(android.os.SystemClock.elapsedRealtime());
        privacyUnlockDialog.setMessage(L10n.tr("被控端已通过组合键解除隐私屏。点击“锁定”将重新开启隐私屏，并禁止本机使用组合键解锁。")
            + (feedback.isEmpty() ? "" : "\n\n" + feedback));
        privacyUnlockDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(
            !session.isViewOnly() && session.privacyScreen.canLock(android.os.SystemClock.elapsedRealtime()));
    }
    @Override public void videoSize(int width,int height){videoWidth=width;videoHeight=height;if(video!=null)video.videoSize(width,height);if(controls!=null)controls.videoSize(width,height);pictureInPicture.videoSize(width,height);updatePictureInPicture();}
    @Override public void clipboard(String value){remoteClipboard=value;}
    @Override public void statistics(RemoteNetworkStatistics.Snapshot value){if(controls!=null)controls.statistics(value);if(value.fps>0)capturePreviewIfNeeded();}
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (event != null && event.getActionMasked() == MotionEvent.ACTION_SCROLL
                && resumed && "session".equals(page) && video != null
                && controls != null && controls.acceptsTouchpadScroll()) {
            MotionEvent local = MotionEvent.obtain(event);
            int[] winLoc = new int[2];
            int[] vidLoc = new int[2];
            getWindow().getDecorView().getLocationOnScreen(winLoc);
            video.getLocationOnScreen(vidLoc);
            local.offsetLocation(winLoc[0] - vidLoc[0], winLoc[1] - vidLoc[1]);
            boolean handled = video.forwardExternalScroll(local);
            local.recycle();
            if (handled) return true;
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override public boolean onGenericMotionEvent(MotionEvent event) {
        // Fallback when not already intercepted by dispatchGenericMotionEvent.
        if (resumed && "session".equals(page) && video != null && controls != null && controls.acceptsTouchpadScroll()
                && video.forwardExternalScroll(event)) return true;
        return super.onGenericMotionEvent(event);
    }

    private boolean acceptsRemoteKeys() {
        return foreground && resumed && ready && session != null && !session.isClosed() &&
                !session.isViewOnly() && "session".equals(page) && !pictureInPictureUi &&
                !isInPictureInPictureMode() && privacyUnlockDialog == null && hasWindowFocus();
    }

    private void syncPointerCapture() {
        if (video == null) return;
        boolean want = ready && session != null && !session.isViewOnly()
                && "session".equals(page) && resumed && hasWindowFocus()
                && !pictureInPictureUi && !isInPictureInPictureMode()
                && windowsUnlockDialog == null && privacyUnlockDialog == null
                && controls != null && !controls.menuOpen() && !controls.isKeyboardOpen()
                && !controls.isGameActive()
                && PeripheralPreferences.captureHardwareMouse(sessionDefaults)
                && (video.hasSeenHardwarePointer() || hasAttachedHardwareMouse());
        if (want) {
            if (!video.isFocused()) video.requestFocus();
            if (!video.isPointerCaptured()) video.requestPointerCapture();
        } else if (video.isPointerCaptured()) {
            video.releasePointerCapture();
        }
    }

    private void syncKeyboardCapture() {
        if (Build.VERSION.SDK_INT < 36 || Build.VERSION.SDK_INT_FULL < Build.VERSION_CODES_FULL.BAKLAVA_1) return;
        View focus = getCurrentFocus();
        boolean capture = acceptsRemoteKeys() && "windows".equals(hostPlatform) &&
                controls != null && !controls.menuOpen() &&
                (!(focus instanceof EditText) || focus instanceof RemoteKeyboardInput);
        if (keyboardCaptureRequested == capture) return;
        keyboardCaptureRequested = capture;
        if (!capture) releaseKeys();
        Window window = getWindow();
        WindowManager.LayoutParams attrs = window.getAttributes();
        attrs.setKeyboardCaptureEnabled(capture);
        window.setAttributes(attrs);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode(), deviceId = event.getDeviceId();
        if (event.getAction() == KeyEvent.ACTION_UP) {
            // Release the original route even if the modifier state or focused view changed.
            if (keyCode == KeyEvent.KEYCODE_BACK && !RemotePhysicalKeyboard.isEscBack(event) &&
                    video != null && video.mouseInput.backButtonUp(deviceId)) return true;
            return physicalKeyboard.up(deviceId, keyCode) || super.dispatchKeyEvent(event);
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN || !acceptsRemoteKeys() ||
                (controls != null && controls.menuOpen())) {
            return super.dispatchKeyEvent(event);
        }
        InputDevice device = event.getDevice();
        boolean hardware = device != null && !device.isVirtual() && (event.getFlags() & KeyEvent.FLAG_SOFT_KEYBOARD) == 0
                && event.isFromSource(InputDevice.SOURCE_KEYBOARD);
        View focus = getCurrentFocus();
        boolean remoteEditor = focus instanceof RemoteKeyboardInput;
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (controls == null || controls.menuOpen() || (focus instanceof EditText && !remoteEditor))
                return super.dispatchKeyEvent(event);
            if (video != null && controls.acceptsRemappedMouseButton() && RemoteMouseInput.isRightButtonBack(event)) {
                video.mouseInput.backButtonDown(deviceId, event.getRepeatCount());
                return true;
            }
            if (!RemotePhysicalKeyboard.isEscBack(event)) return super.dispatchKeyEvent(event);
        }
        boolean shortcut = event.isCtrlPressed() || event.isAltPressed() || event.isMetaPressed() ||
                (hardware && physicalKeyboard.hasShortcutModifier());
        boolean forwarded = physicalKeyboard.down(event, hardware, code -> {
            if (!(focus instanceof EditText)) return true;
            if (!remoteEditor) return false;
            if (hardware && physicalKeyboard.isDirectPassthrough()) return true;
            return !((RemoteKeyboardInput) focus).isAcceptingInput() || shortcut ||
                    code == 17 || code == 18 || code == 91 || code == 27 || code == 9 ||
                    (code >= 33 && code <= 40) || code == 45 || code == 46 || (code >= 112 && code <= 123);
        });
        if (!forwarded) return super.dispatchKeyEvent(event);
        if (remoteEditor && controls != null) controls.resetKeyboardContext();
        return true;
    }

    private void releaseKeys() { physicalKeyboard.releaseAll(); }
    private void navigateBack(){if(backAction==null)return;navigatingBack=true;try{backAction.run();}finally{navigatingBack=false;}}
    private void back() {
        if (session != null && ready) {
            if (controls != null) controls.dismissPanelOnBack();
            return;
        }
        pageHost.finish();
        if (session != null) end("");
        else if (backAction != null) navigateBack();
        else finish();
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        syncKeyboardCapture();
        syncPointerCapture();
        if (focus) {
            applySystemBars();
        } else {
            releaseKeys();
            if (video != null) video.releaseMouse();
        }
    }
    @Override public void onMultiWindowModeChanged(boolean multiWindow, Configuration config) {
        super.onMultiWindowModeChanged(multiWindow, config);
        applySystemBars();
    }
    // The manifest keeps key dispatch enabled so hardware Back events retain their source.
    @SuppressWarnings("deprecation")
    @android.annotation.SuppressLint("GestureBackNavigation") @Override public void onBackPressed(){back();}
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        releaseKeys();
        if(!page.equals("session"))updateHomeOrientation();
        else if(!isInPictureInPictureMode())applySessionOrientation();
        sizePasswordDialog();
        if(privacyDialog instanceof PrivacyConsentDialog)((PrivacyConsentDialog)privacyDialog).updateSize();
        if(controls!=null&&!pictureInPictureUi)controls.post(controls::constrainPanels);
        if(video!=null)video.post(this::updatePictureInPicture);
    }
    private boolean supportsPictureInPicture(){return getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE);}
    private boolean canUsePictureInPicture(){
        if(!supportsPictureInPicture())return false;
        android.app.AppOpsManager ops=getSystemService(android.app.AppOpsManager.class);
        int mode=ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_PICTURE_IN_PICTURE,android.os.Process.myUid(),getPackageName());
        return mode==android.app.AppOpsManager.MODE_ALLOWED||mode==android.app.AppOpsManager.MODE_DEFAULT;
    }
    private void captureBackgroundSession(){
        BackgroundSession retained=backgroundSession;if(retained==null)return;
        retained.identity=localIdentity;retained.signalState=signalState;retained.platform=hostPlatform;retained.displays=displays;
        retained.muted=muted;retained.selectedDisplay=selectedDisplay;retained.remoteServiceAvailable=remoteServiceAvailable;
        retained.clipboard=remoteClipboard;retained.videoSettings=videoSettings;retained.displayResolutions=displayResolutions;retained.receivedFile=receivedFile;
        retained.width=videoWidth;retained.height=videoHeight;
    }
    private boolean prepareBackgroundSession(boolean inform){
        if(!ready||session==null||session.isClosed()||isFinishing()||!hasNetworkConsent())return false;
        if(backgroundSession!=null&&!backgroundSession.ended)return RemoteSessionService.current()==backgroundSession;
        BackgroundSession retained=new BackgroundSession(this,session,host,port,connectedRemote);
        backgroundSession=retained;captureBackgroundSession();retained.attach(this);session.setListener(retained);
        if(!RemoteSessionService.retain(this,retained)){
            session.setListener(this);retained.detach(this);backgroundSession=null;
            if(inform)toast(L10n.tr("后台保活未能启动，请保持应用在前台"));return false;
        }
        if(inform){
            toast(L10n.tr("已启用后台保活，可从连接通知返回或断开"));
            requestBackgroundNotifications();
        }
        return true;
    }
    private void requestBackgroundNotifications(){
        if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED&&!preferences.getBoolean("notificationPermissionAsked",false)){
            preferences.edit().putBoolean("notificationPermissionAsked",true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},43);
        }
    }
    private boolean restoreBackgroundSession(){
        BackgroundSession retained=backgroundSession!=null?backgroundSession:RemoteSessionService.current();
        if(retained==null)return false;
        if(retained.ended||retained.session.isClosed()||!hasNetworkConsent()||!host.equals(retained.host)||port!=retained.port){
            retained.detach(this);retained.finish(L10n.tr("后台连接已结束，请重新连接"));backgroundSession=null;
            if(session==retained.session)end(retained.endReason);return false;
        }
        boolean rebuild=session!=retained.session||video==null||!page.equals("session");
        backgroundSession=retained;session=retained.session;
        if(retained.signaling!=null){
            signaling=retained.signaling;retained.signaling=null;signaling.setListener(this);
            signalingServer=serverKey();localIdentity=retained.identity;signalState=retained.signalState;
        }
        connectedRemote=retained.remote;
        sessionDefaults = defaultsForDevice(connectedRemote);
        hostPlatform=retained.platform;displays=retained.displays;muted=retained.muted;selectedDisplay=retained.selectedDisplay;
        remoteServiceAvailable=retained.remoteServiceAvailable;remoteClipboard=retained.clipboard;receivedFile=retained.receivedFile;
        videoSettings=retained.videoSettings;displayResolutions=retained.displayResolutions;ready=true;retained.attach(this);
        if(rebuild)sessionScreen();
        if(videoSettings.supported && videoSettings.requestId == 0) updateVideoSettings(videoSettings.selection, 0);
        if(retained.width>0&&retained.height>0)videoSize(retained.width,retained.height);
        if(controls!=null){controls.setHostPlatform(hostPlatform);controls.setMuted(muted);controls.videoSettings(videoSettings);controls.displayResolutions(displayResolutions,selectedDisplay);controls.fileStatus(retained.fileStatus,receivedFile!=null);}
        retained.setBackground(false);signaling(signalState,localIdentity);
        return true;
    }
    private android.app.PictureInPictureParams pictureInPictureParams(){
        return pictureInPicture.parameters(video==null||pictureInPictureUi||isInPictureInPictureMode()?null:video.pictureInPictureBounds());
    }
    private void updatePictureInPicture(){
        if(!supportsPictureInPicture()||isDestroyed())return;
        try{setPictureInPictureParams(pictureInPictureParams());}
        catch(IllegalArgumentException|IllegalStateException error){android.util.Log.w("CrossDesk","Picture in Picture parameters unavailable",error);}
    }
    private void enterRemotePictureInPicture(){
        if(isInPictureInPictureMode())return;
        if(!canUsePictureInPicture()){
            prepareBackgroundSession(false);return;
        }
        if(!pictureInPicture.canEnter()||session==null||session.isClosed()||isFinishing())return;
        android.app.PictureInPictureParams params=pictureInPictureParams();
        setPictureInPictureUi(true);
        boolean entered=false;
        try{entered=enterPictureInPictureMode(params);}
        catch(IllegalArgumentException|IllegalStateException error){android.util.Log.w("CrossDesk","Picture in Picture could not start",error);}
        if(!entered){setPictureInPictureUi(false);prepareBackgroundSession(false);}
    }
    private void setPictureInPictureUi(boolean value){
        pictureInPictureUi=value;
        syncKeyboardCapture();
        syncPointerCapture();
        if(value){releaseKeys();hideKeyboard();pageHost.finish();if(disconnectDialog!=null)disconnectDialog.dismiss();if(remoteUpdateDialog!=null)remoteUpdateDialog.dismiss();}
        if(controls!=null)controls.setPictureInPicture(value);
        if(video!=null)video.setPictureInPicture(value);
        if(safeArea!=null)safeArea.requestApplyInsets();
    }
    @Override protected void onUserLeaveHint(){
        super.onUserLeaveHint();
        if(documentSession!=null)return;
        if(!canUsePictureInPicture()||!pictureInPicture.canEnter())prepareBackgroundSession(false);
        else if(android.os.Build.VERSION.SDK_INT<31)enterRemotePictureInPicture();
    }
    @Override public void onPictureInPictureModeChanged(boolean active,Configuration config){
        super.onPictureInPictureModeChanged(active,config);if(active)enteredPictureInPicture=true;setPictureInPictureUi(active);
        if(!active&&video!=null)video.post(this::updatePictureInPicture);
    }
    @android.annotation.TargetApi(31)
    @Override public void onPictureInPictureUiStateChanged(android.app.PictureInPictureUiState state){
        super.onPictureInPictureUiStateChanged(state);
        if(android.os.Build.VERSION.SDK_INT>=35&&state.isTransitioningToPip())setPictureInPictureUi(true);
    }
    @Override protected void onResume(){super.onResume();resumed=true;verifySignaling();privacyChanged();if(!isInPictureInPictureMode())enteredPictureInPicture=false;setPictureInPictureUi(isInPictureInPictureMode());updatePictureInPicture();if(ready&&!canUsePictureInPicture())prepareBackgroundSession(true);if(backgroundSession!=null)requestBackgroundNotifications();}
    // onStart marks a new visit; focus/resume callbacks must not reopen a refused notice.
    @Override protected void onPause(){resumed=false;mainHandler.removeCallbacks(autoKeyboardSettleTask);autoKeyboardTrigger.onNonTapInteraction();syncKeyboardCapture();releaseKeys();if(controls!=null)controls.cancelMouseInput();if(video!=null)video.releaseMouse();super.onPause();}
    @Override protected void onStart(){super.onStart();foreground=true;restoreBackgroundSession();appUpdates.setEnabled(preferences.getBoolean("networkConsent",false));if(!preferences.getBoolean("networkConsent",false))consent(this::renderSignaling);ensureSignaling();showConnectionMessage();}
    @Override protected void onStop(){dismissPrivacyUnlockDialog();dismissWindowsUnlockDialog();if(controls!=null)controls.closeKeyboard();foreground=false;appUpdates.setEnabled(false);if(privacyDialog!=null)privacyDialog.dismiss();pageHost.finish();
        if(connectionDialog!=null)connectionDialog.dismiss();
        // Closing native PiP is an explicit end, not a request for invisible
        // fallback. An unavailable/failed PiP can hand its live session off.
        if(!isFinishing()&&!enteredPictureInPicture&&ready&&(backgroundSession!=null||documentSession==null)&&prepareBackgroundSession(false)){
            captureBackgroundSession();backgroundSession.detach(this);backgroundSession.setBackground(true);
            backgroundSession.signaling=signaling;
            if(signaling!=null){signaling.setListener(backgroundSession);signaling=null;}
            mainHandler.removeCallbacks(presenceTick);recentPresence.setConnected(false,android.os.SystemClock.elapsedRealtime());announcementInbox.setConnected(false);
            cancelDisplayResolutionTimeout();if(displayResolutions.pending)displayResolutions.expire(displayResolutions.requested.id);
            cancelVideoSettingsTimeout();if(videoSettings.pending)videoSettings.expire(videoSettings.requestId);
            resetRemoteVersionCheck();if(disconnectDialog!=null)disconnectDialog.dismiss();
        }else if(documentSession==null||documentSession!=session||isFinishing()){if(session!=null)end(isFinishing()?"":L10n.tr("远程窗口已关闭，或后台保活未能启动，会话已结束"));stopSignaling();}
        super.onStop();}
    @Override protected void onDestroy(){
        releaseKeys();
        getSystemService(InputManager.class).unregisterInputDeviceListener(inputDevices);
        getSystemService(android.net.ConnectivityManager.class).unregisterNetworkCallback(signalingNetwork);dismissPrivacyUnlockDialog();dismissWindowsUnlockDialog();mainHandler.removeCallbacks(documentTimeout);documentSession=null;documentToSave=null;appUpdates.setEnabled(false);pageHost.finish();resetRemoteVersionCheck();cancelVideoSettingsTimeout();cancelDisplayResolutionTimeout();previews.removeListener(previewChanged);if(privacyDialog!=null)privacyDialog.dismiss();if(previewDialog!=null)previewDialog.dismiss();announcementInbox.close();if(disconnectDialog!=null)disconnectDialog.dismiss();if(passwordDialog!=null)passwordDialog.dismiss();if(progressDialog!=null)progressDialog.dismiss();
        if(connectionDialog!=null)connectionDialog.dismiss();
        boolean retained=!isFinishing()&&backgroundSession!=null&&!backgroundSession.ended&&RemoteSessionService.current()==backgroundSession;
        if(backgroundSession!=null){
            backgroundSession.detach(this);
            if(!retained)backgroundSession.finish("");
        }
        if(!retained){if(session!=null)session.close();stopSignaling();}else{mainHandler.removeCallbacks(presenceTick);session=signaling=null;}
        super.onDestroy();}
}
