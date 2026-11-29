package com.innioasis.g3launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lightweight Apple iOS-style Launcher & Lock Screen for Innioasis G3 (Android 8.1.0 / API 27).
 * Preserves 100% of installed apps, system settings, and media playback behavior.
 * Registers as a standard HOME activity so users can switch safely in Android Settings without bricking.
 */
public class MainActivity extends Activity {

    private static final int REQ_PICK_WALLPAPER = 1001;
    private static final String WALLPAPER_FILE = "custom_wallpaper.jpg";

    private static final String PREFS_NAME = "g3_ios_prefs";
    private static final String KEY_COLUMNS = "columns";
    private static final String KEY_ICON_SIZE_DP = "icon_size_dp";
    private static final String KEY_GLASS_ALPHA = "glass_alpha";
    private static final String KEY_DARK_MODE = "dark_mode";
    private static final String KEY_SHOW_CLOCK = "show_clock";
    private static final String KEY_SHOW_MEDIA = "show_media";
    private static final String KEY_SHOW_STORAGE = "show_storage";
    private static final String KEY_CLOCK_SCALE = "clock_scale";
    private static final String KEY_ICON_STYLE = "icon_style"; // 0=Default, 1=Dark, 2=Glass, 3=Tinted
    private static final String KEY_TINT_COLOR = "tint_color";
    private static final String KEY_LOCK_ENABLED = "lock_enabled";
    private static final String KEY_DOCK_PACKAGES = "dock_packages";

    private static final String[] ICON_STYLES = {"Default", "Dark", "Liquid Glass", "Tinted"};
    private static final int[] TINT_PALETTE = {
            Color.parseColor("#0A84FF"),
            Color.parseColor("#AF52DE"),
            Color.parseColor("#FF2D55"),
            Color.parseColor("#30D158"),
            Color.parseColor("#FF9F0A"),
            Color.parseColor("#64D2FF")
    };
    private static final String[] TINT_NAMES = {"iOS Blue", "Lavender", "Coral Pink", "Mint", "Amber", "Ice Cyan"};

    private LinearLayout rootContainer;
    private LinearLayout widgetsContainer;
    private LinearLayout dockBar;
    private GridView appGrid;
    private EditText etSearchApps;
    private TextView tvHeaderTitle;
    private Button btnSettings;
    private LinearLayout lockOverlay;

    private SharedPreferences prefs;
    private final List<AppEntry> allInstalledApps = new ArrayList<>();
    private final List<AppEntry> filteredApps = new ArrayList<>();
    private AppAdapter appAdapter;

    private int gridColumns = 4;
    private int iconSizeDp = 44;
    private int glassAlpha = 56; // 0..255
    private boolean darkMode = false;
    private boolean showClockWidget = true;
    private boolean showMediaWidget = true;
    private boolean showStorageWidget = true;
    private int clockScale = 28;
    private int iconStyle = 0;
    private int tintColor = TINT_PALETTE[0];
    private boolean lockScreenEnabled = true;
    private Set<String> dockPackages = new HashSet<>();
    private String searchQuery = "";

    private final BroadcastReceiver packageChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadInstalledApps();
            filterApps(searchQuery);
            buildDockBar();
        }
    };

    private static class AppEntry {
        String label;
        String packageName;
        Drawable icon;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        loadPreferences();

        rootContainer = findViewById(R.id.rootContainer);
        widgetsContainer = findViewById(R.id.widgetsContainer);
        dockBar = findViewById(R.id.dockBar);
        appGrid = findViewById(R.id.appGrid);
        etSearchApps = findViewById(R.id.etSearchApps);
        tvHeaderTitle = findViewById(R.id.tvHeaderTitle);
        btnSettings = findViewById(R.id.btnSettings);
        btnSettings.setOnClickListener(v -> showUnifiedSettingsDialog());

        etSearchApps.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString() : "";
                filterApps(searchQuery);
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        loadInstalledApps();
        filterApps("");
        appAdapter = new AppAdapter();
        appGrid.setAdapter(appAdapter);
        appGrid.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < filteredApps.size()) {
                launchApp(filteredApps.get(position).packageName);
            }
        });
        appGrid.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < filteredApps.size()) {
                showAppOptionsDialog(filteredApps.get(position));
                return true;
            }
            return false;
        });

        IntentFilter pkgFilter = new IntentFilter();
        pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pkgFilter.addDataScheme("package");
        registerReceiver(packageChangeReceiver, pkgFilter);

        applyIosTheme();
        if (lockScreenEnabled) {
            showLockScreen();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadInstalledApps();
        filterApps(searchQuery);
        buildDockBar();
        refreshWidgets();
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(packageChangeReceiver);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (lockOverlay != null && lockOverlay.getVisibility() == View.VISIBLE) {
            dismissLockScreen();
        } else if (!TextUtils.isEmpty(searchQuery)) {
            etSearchApps.setText("");
        }
    }

    private void loadPreferences() {
        gridColumns = prefs.getInt(KEY_COLUMNS, 4);
        iconSizeDp = prefs.getInt(KEY_ICON_SIZE_DP, 44);
        glassAlpha = prefs.getInt(KEY_GLASS_ALPHA, 56);
        darkMode = prefs.getBoolean(KEY_DARK_MODE, false);
        showClockWidget = prefs.getBoolean(KEY_SHOW_CLOCK, true);
        showMediaWidget = prefs.getBoolean(KEY_SHOW_MEDIA, true);
        showStorageWidget = prefs.getBoolean(KEY_SHOW_STORAGE, true);
        clockScale = prefs.getInt(KEY_CLOCK_SCALE, 28);
        iconStyle = prefs.getInt(KEY_ICON_STYLE, 0);
        tintColor = prefs.getInt(KEY_TINT_COLOR, TINT_PALETTE[0]);
        lockScreenEnabled = prefs.getBoolean(KEY_LOCK_ENABLED, true);
        dockPackages = new HashSet<>(prefs.getStringSet(KEY_DOCK_PACKAGES, new HashSet<>()));
    }

    private void savePreferences() {
        prefs.edit()
                .putInt(KEY_COLUMNS, gridColumns)
                .putInt(KEY_ICON_SIZE_DP, iconSizeDp)
                .putInt(KEY_GLASS_ALPHA, glassAlpha)
                .putBoolean(KEY_DARK_MODE, darkMode)
                .putBoolean(KEY_SHOW_CLOCK, showClockWidget)
                .putBoolean(KEY_SHOW_MEDIA, showMediaWidget)
                .putBoolean(KEY_SHOW_STORAGE, showStorageWidget)
                .putInt(KEY_CLOCK_SCALE, clockScale)
                .putInt(KEY_ICON_STYLE, iconStyle)
                .putInt(KEY_TINT_COLOR, tintColor)
                .putBoolean(KEY_LOCK_ENABLED, lockScreenEnabled)
                .putStringSet(KEY_DOCK_PACKAGES, dockPackages)
                .apply();
    }

    private void restoreDefaultAppearance() {
        File wp = new File(getFilesDir(), WALLPAPER_FILE);
        if (wp.exists()) wp.delete();
        prefs.edit().clear().apply();
        loadPreferences();
        applyIosTheme();
        Toast.makeText(this, "Restored default iOS appearance", Toast.LENGTH_SHORT).show();
    }

    private void loadInstalledApps() {
        allInstalledApps.clear();
        PackageManager pm = getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN, null);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolveInfos = pm.queryIntentActivities(intent, 0);
        if (resolveInfos == null) return;

        String selfPkg = getPackageName();
        Set<String> seenPackages = new HashSet<>();
        for (ResolveInfo info : resolveInfos) {
            if (info.activityInfo == null) continue;
            String pkg = info.activityInfo.packageName;
            if (selfPkg.equals(pkg) || seenPackages.contains(pkg)) continue;
            seenPackages.add(pkg);
            AppEntry entry = new AppEntry();
            CharSequence rawLabel = info.loadLabel(pm);
            entry.label = rawLabel != null ? rawLabel.toString() : pkg;
            entry.packageName = pkg;
            entry.icon = info.loadIcon(pm);
            allInstalledApps.add(entry);
        }
        Collections.sort(allInstalledApps, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
    }

    private void filterApps(String query) {
        filteredApps.clear();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.US);
        for (AppEntry app : allInstalledApps) {
            if (q.isEmpty() || app.label.toLowerCase(Locale.US).contains(q)) {
                filteredApps.add(app);
            }
        }
        if (appAdapter != null) {
            appAdapter.notifyDataSetChanged();
        }
    }

    private void launchApp(String packageName) {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(packageName);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
            } else {
                Toast.makeText(this, "App cannot be launched", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open app", Toast.LENGTH_SHORT).show();
        }
    }

    private void applyIosTheme() {
        File customWp = new File(getFilesDir(), WALLPAPER_FILE);
        if (customWp.exists()) {
            Bitmap bmp = BitmapFactory.decodeFile(customWp.getAbsolutePath());
            if (bmp != null) {
                rootContainer.setBackground(new BitmapDrawable(getResources(), bmp));
            } else {
                applyDefaultGradientBg();
            }
        } else {
            applyDefaultGradientBg();
        }

        tvHeaderTitle.setText("iOS • G3");
        tvHeaderTitle.setTextColor(Color.WHITE);

        styleGlassButton(btnSettings);

        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setColor(Color.argb(glassAlpha, 255, 255, 255));
        searchBg.setCornerRadius(dpToPx(14));
        etSearchApps.setBackground(searchBg);

        appGrid.setNumColumns(gridColumns);
        refreshWidgets();
        buildDockBar();
        if (appAdapter != null) {
            appAdapter.notifyDataSetChanged();
        }
    }

    private void applyDefaultGradientBg() {
        int[] colors = darkMode
                ? new int[]{Color.parseColor("#090D16"), Color.parseColor("#1E1B4B"), Color.parseColor("#0F172A")}
                : new int[]{Color.parseColor("#E6E6FA"), Color.parseColor("#8B7BC8"), Color.parseColor("#1E1B4B")};
        GradientDrawable iosBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        rootContainer.setBackground(iosBg);
    }

    private void styleGlassButton(Button btn) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Color.argb(Math.min(200, glassAlpha + 25), 255, 255, 255));
        shape.setCornerRadius(dpToPx(14));
        btn.setBackground(shape);
        btn.setPadding(dpToPx(10), 0, dpToPx(10), 0);
    }

    private void showLockScreen() {
        ViewGroup contentParent = (ViewGroup) findViewById(android.R.id.content);
        if (lockOverlay != null) {
            lockOverlay.setVisibility(View.VISIBLE);
            return;
        }

        lockOverlay = new LinearLayout(this);
        lockOverlay.setOrientation(LinearLayout.VERTICAL);
        lockOverlay.setGravity(Gravity.CENTER_HORIZONTAL);
        lockOverlay.setPadding(dpToPx(20), dpToPx(36), dpToPx(20), dpToPx(28));

        GradientDrawable lockBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{
                        Color.parseColor("#F2F2FA"),
                        Color.parseColor("#B5A7E4"),
                        Color.parseColor("#5B4B9E")
                }
        );
        lockOverlay.setBackground(lockBg);

        TextClock dateClock = new TextClock(this);
        dateClock.setFormat12Hour("EEE MMM d");
        dateClock.setFormat24Hour("EEE MMM d");
        dateClock.setTextSize(16);
        dateClock.setTextColor(Color.parseColor("#E6FFFFFF"));
        dateClock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        dateClock.setShadowLayer(4f, 0f, 1f, Color.parseColor("#40000000"));
        lockOverlay.addView(dateClock);

        // Tall, condensed translucent Liquid Glass clock
        TextClock bigClock = new TextClock(this);
        bigClock.setFormat12Hour("h:mm");
        bigClock.setFormat24Hour("HH:mm");
        bigClock.setTextSize(76);
        bigClock.setScaleX(0.76f);
        bigClock.setScaleY(1.22f);
        bigClock.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        bigClock.setTextColor(Color.parseColor("#B8FFFFFF"));
        bigClock.setShadowLayer(12f, 0f, 3f, Color.parseColor("#38000000"));
        LinearLayout.LayoutParams clockLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        clockLp.topMargin = dpToPx(10);
        bigClock.setLayoutParams(clockLp);
        lockOverlay.addView(bigClock);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, 0, 1f));
        lockOverlay.addView(spacer);

        Button btnUnlock = new Button(this);
        btnUnlock.setText("Tap to Unlock");
        btnUnlock.setAllCaps(false);
        btnUnlock.setTextSize(13);
        btnUnlock.setTextColor(Color.WHITE);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Color.parseColor("#40FFFFFF"));
        pill.setStroke(dpToPx(1), Color.parseColor("#80FFFFFF"));
        pill.setCornerRadius(dpToPx(24));
        btnUnlock.setBackground(pill);
        btnUnlock.setPadding(dpToPx(24), dpToPx(10), dpToPx(24), dpToPx(10));
        btnUnlock.setOnClickListener(v -> dismissLockScreen());
        lockOverlay.addView(btnUnlock);

        contentParent.addView(lockOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
    }

    private void dismissLockScreen() {
        if (lockOverlay != null) {
            lockOverlay.setVisibility(View.GONE);
        }
    }

    private void refreshWidgets() {
        widgetsContainer.removeAllViews();
        int glassBg = darkMode
                ? Color.argb(Math.min(220, glassAlpha + 60), 15, 23, 42)
                : Color.argb(glassAlpha, 255, 255, 255);
        int textPrimary = Color.WHITE;
        int textSecondary = Color.parseColor("#E2E8F0");

        if (showClockWidget) {
            LinearLayout clockCard = createWidgetCard(glassBg);
            TextClock clock = new TextClock(this);
            clock.setFormat12Hour("h:mm a");
            clock.setFormat24Hour("HH:mm");
            clock.setTextSize(clockScale);
            clock.setTextColor(textPrimary);
            clock.setGravity(Gravity.CENTER);
            clockCard.addView(clock);
            widgetsContainer.addView(clockCard);
        }

        if (showMediaWidget) {
            LinearLayout mediaCard = createWidgetCard(glassBg);
            TextView title = new TextView(this);
            title.setText("Now Playing");
            title.setTextColor(textSecondary);
            title.setTextSize(12);
            title.setGravity(Gravity.CENTER);
            mediaCard.addView(title);

            LinearLayout controls = new LinearLayout(this);
            controls.setOrientation(LinearLayout.HORIZONTAL);
            controls.setGravity(Gravity.CENTER);
            controls.setPadding(0, 4, 0, 0);

            controls.addView(createMediaButton("Prev", KeyEvent.KEYCODE_MEDIA_PREVIOUS, textPrimary));
            controls.addView(createMediaButton("Play/Pause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, textPrimary));
            controls.addView(createMediaButton("Next", KeyEvent.KEYCODE_MEDIA_NEXT, textPrimary));

            mediaCard.addView(controls);
            widgetsContainer.addView(mediaCard);
        }

        if (showStorageWidget) {
            LinearLayout infoCard = createWidgetCard(glassBg);
            TextView tvInfo = new TextView(this);
            tvInfo.setTextColor(textPrimary);
            tvInfo.setTextSize(12);
            tvInfo.setGravity(Gravity.CENTER);
            tvInfo.setText("Battery: " + getBatteryDisplay() + "  •  Free: " + getAvailableStorageGb() + " GB");
            infoCard.addView(tvInfo);
            widgetsContainer.addView(infoCard);
        }
    }

    private LinearLayout createWidgetCard(int bgColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dpToPx(12), dpToPx(8), dpToPx(12), dpToPx(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = dpToPx(6);
        card.setLayoutParams(lp);

        GradientDrawable shape = new GradientDrawable();
        shape.setColor(bgColor);
        shape.setStroke(dpToPx(1), Color.parseColor("#4DFFFFFF"));
        shape.setCornerRadius(dpToPx(18));
        card.setBackground(shape);
        return card;
    }

    private Button createMediaButton(String label, final int keyCode, int textColor) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setTextSize(11);
        btn.setAllCaps(false);
        btn.setTextColor(textColor);
        btn.setBackgroundColor(Color.TRANSPARENT);
        btn.setOnClickListener(v -> sendMediaKey(keyCode));
        return btn;
    }

    private void sendMediaKey(int keyCode) {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                long eventTime = SystemClock.uptimeMillis();
                am.dispatchMediaKeyEvent(new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0));
                am.dispatchMediaKeyEvent(new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0));
            }
        } catch (Exception ignored) {
        }
    }

    private void buildDockBar() {
        dockBar.removeAllViews();
        dockBar.setVisibility(View.VISIBLE);

        GradientDrawable dockBg = new GradientDrawable();
        dockBg.setColor(Color.argb(Math.min(200, glassAlpha + 15), 255, 255, 255));
        dockBg.setStroke(dpToPx(1), Color.parseColor("#55FFFFFF"));
        dockBg.setCornerRadius(dpToPx(22));
        dockBar.setBackground(dockBg);

        List<AppEntry> dockList = new ArrayList<>();
        for (AppEntry app : allInstalledApps) {
            if (dockPackages.contains(app.packageName)) {
                dockList.add(app);
            }
        }
        if (dockList.isEmpty()) {
            for (int i = 0; i < Math.min(4, allInstalledApps.size()); i++) {
                dockList.add(allInstalledApps.get(i));
            }
        }

        for (int i = 0; i < Math.min(4, dockList.size()); i++) {
            final AppEntry app = dockList.get(i);
            ImageView iv = new ImageView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dpToPx(38), 1f);
            iv.setLayoutParams(lp);
            applyIconStyleToView(iv, app.icon, app.packageName);
            iv.setContentDescription(app.label);
            iv.setOnClickListener(v -> launchApp(app.packageName));
            dockBar.addView(iv);
        }
    }

    private void applyIconStyleToView(ImageView iv, Drawable rawIcon, String pkg) {
        if (rawIcon == null) return;
        Drawable icon = rawIcon.getConstantState() != null
                ? rawIcon.getConstantState().newDrawable().mutate()
                : rawIcon.mutate();
        icon.clearColorFilter();

        int perAppTint = prefs.getInt("app_tint_" + pkg, 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dpToPx(12));

        if (perAppTint != 0) {
            bg.setColor(Color.parseColor("#CC111827"));
            iv.setBackground(bg);
            iv.setPadding(dpToPx(6), dpToPx(6), dpToPx(6), dpToPx(6));
            icon.setColorFilter(perAppTint, PorterDuff.Mode.SRC_ATOP);
        } else if (iconStyle == 1) {
            bg.setColor(Color.parseColor("#D9111827"));
            iv.setBackground(bg);
            iv.setPadding(dpToPx(6), dpToPx(6), dpToPx(6), dpToPx(6));
        } else if (iconStyle == 2) {
            bg.setColor(Color.parseColor("#4DFFFFFF"));
            bg.setStroke(dpToPx(1), Color.parseColor("#99FFFFFF"));
            iv.setBackground(bg);
            iv.setPadding(dpToPx(6), dpToPx(6), dpToPx(6), dpToPx(6));
            icon.setAlpha(220);
        } else if (iconStyle == 3) {
            bg.setColor(Color.parseColor("#CC111827"));
            iv.setBackground(bg);
            iv.setPadding(dpToPx(6), dpToPx(6), dpToPx(6), dpToPx(6));
            icon.setColorFilter(tintColor, PorterDuff.Mode.SRC_ATOP);
        } else {
            iv.setBackground(null);
            iv.setPadding(0, 0, 0, 0);
        }
        iv.setImageDrawable(icon);
    }

    private void showAppOptionsDialog(final AppEntry app) {
        boolean isPinned = dockPackages.contains(app.packageName);
        String[] options = new String[]{
                isPinned ? "Remove from Dock" : "Pin to Dock",
                "Set Custom Icon Color",
                "Reset Icon Color",
                "App Info (Android Settings)"
        };
        new AlertDialog.Builder(this)
                .setTitle(app.label)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        if (isPinned) {
                            dockPackages.remove(app.packageName);
                        } else if (dockPackages.size() >= 4) {
                            Toast.makeText(this, "The dock holds up to 4 apps", Toast.LENGTH_SHORT).show();
                            return;
                        } else {
                            dockPackages.add(app.packageName);
                        }
                        savePreferences();
                        buildDockBar();
                    } else if (which == 1) {
                        new AlertDialog.Builder(this)
                                .setTitle("Pick Color for " + app.label)
                                .setItems(TINT_NAMES, (d2, colorIdx) -> {
                                    prefs.edit().putInt("app_tint_" + app.packageName, TINT_PALETTE[colorIdx]).apply();
                                    appAdapter.notifyDataSetChanged();
                                    buildDockBar();
                                }).show();
                    } else if (which == 2) {
                        prefs.edit().remove("app_tint_" + app.packageName).apply();
                        appAdapter.notifyDataSetChanged();
                        buildDockBar();
                    } else if (which == 3) {
                        try {
                            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            i.setData(Uri.parse("package:" + app.packageName));
                            startActivity(i);
                        } catch (Exception ignored) {
                        }
                    }
                })
                .show();
    }

    private void showUnifiedSettingsDialog() {
        String[] labels = {
                "UI & Theme Customization (Icons, Widgets, Lock Screen)",
                "Wi-Fi Settings",
                "Bluetooth Settings",
                "Display Settings",
                "Sound Settings",
                "Battery Info",
                "Storage Info",
                "Default Home App (Switch Launcher)",
                "All Android System Settings"
        };
        final String[] actions = {
                null,
                Settings.ACTION_WIFI_SETTINGS,
                Settings.ACTION_BLUETOOTH_SETTINGS,
                Settings.ACTION_DISPLAY_SETTINGS,
                Settings.ACTION_SOUND_SETTINGS,
                Intent.ACTION_POWER_USAGE_SUMMARY,
                Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
                Settings.ACTION_HOME_SETTINGS,
                Settings.ACTION_SETTINGS
        };
        new AlertDialog.Builder(this)
                .setTitle("G3 Settings")
                .setItems(labels, (dialog, which) -> {
                    if (which == 0) {
                        showIosCustomizerDialog();
                    } else {
                        openSettingSafely(actions[which]);
                    }
                })
                .show();
    }

    private void openSettingSafely(String action) {
        try {
            startActivity(new Intent(action));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(this, "Settings unavailable", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showIosCustomizerDialog() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dpToPx(18), dpToPx(12), dpToPx(18), dpToPx(12));
        scroll.addView(layout);

        TextView lblStyle = new TextView(this);
        lblStyle.setText("App Icon Color Style (Apple iOS)");
        lblStyle.setTextSize(14);
        layout.addView(lblStyle);

        final RadioGroup rgStyle = new RadioGroup(this);
        for (int i = 0; i < ICON_STYLES.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(ICON_STYLES[i]);
            rb.setId(200 + i);
            if (i == iconStyle) rb.setChecked(true);
            rgStyle.addView(rb);
        }
        layout.addView(rgStyle);

        TextView lblTint = new TextView(this);
        lblTint.setText("Global Tint Color (for Tinted mode)");
        layout.addView(lblTint);

        final RadioGroup rgTint = new RadioGroup(this);
        for (int i = 0; i < TINT_PALETTE.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(TINT_NAMES[i]);
            rb.setId(300 + i);
            if (TINT_PALETTE[i] == tintColor) rb.setChecked(true);
            rgTint.addView(rb);
        }
        layout.addView(rgTint);

        final CheckBox cbDark = new CheckBox(this);
        cbDark.setText("Dark Mode Theme");
        cbDark.setChecked(darkMode);
        layout.addView(cbDark);

        final CheckBox cbLock = new CheckBox(this);
        cbLock.setText("Show Liquid Glass Lock Screen on launch");
        cbLock.setChecked(lockScreenEnabled);
        layout.addView(cbLock);

        final CheckBox cbClock = new CheckBox(this);
        cbClock.setText("Show Clock Widget");
        cbClock.setChecked(showClockWidget);
        layout.addView(cbClock);

        final CheckBox cbMedia = new CheckBox(this);
        cbMedia.setText("Show Now Playing Widget");
        cbMedia.setChecked(showMediaWidget);
        layout.addView(cbMedia);

        final CheckBox cbStorage = new CheckBox(this);
        cbStorage.setText("Show Battery & Storage Widget");
        cbStorage.setChecked(showStorageWidget);
        layout.addView(cbStorage);

        TextView lblIconSz = new TextView(this);
        lblIconSz.setText("Icon Size");
        layout.addView(lblIconSz);
        final SeekBar sbIconSize = new SeekBar(this);
        sbIconSize.setMax(20);
        sbIconSize.setProgress(Math.max(0, iconSizeDp - 36));
        layout.addView(sbIconSize);

        TextView lblAlpha = new TextView(this);
        lblAlpha.setText("Glass Transparency");
        layout.addView(lblAlpha);
        final SeekBar sbAlpha = new SeekBar(this);
        sbAlpha.setMax(160);
        sbAlpha.setProgress(Math.max(0, glassAlpha - 20));
        layout.addView(sbAlpha);

        final CheckBox cbCols = new CheckBox(this);
        cbCols.setText("Compact 4-Column Grid (uncheck for 3-Column)");
        cbCols.setChecked(gridColumns == 4);
        layout.addView(cbCols);

        Button btnPickWallpaper = new Button(this);
        btnPickWallpaper.setText("Import Custom Wallpaper");
        btnPickWallpaper.setAllCaps(false);
        btnPickWallpaper.setOnClickListener(v -> {
            try {
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType("image/*");
                startActivityForResult(pick, REQ_PICK_WALLPAPER);
            } catch (Exception e) {
                Toast.makeText(this, "No gallery/file picker available", Toast.LENGTH_SHORT).show();
            }
        });
        layout.addView(btnPickWallpaper);

        Button btnPreviewLock = new Button(this);
        btnPreviewLock.setText("Preview Lock Screen Now");
        btnPreviewLock.setAllCaps(false);
        btnPreviewLock.setOnClickListener(v -> showLockScreen());
        layout.addView(btnPreviewLock);

        Button btnRestore = new Button(this);
        btnRestore.setText("Restore Default Appearance");
        btnRestore.setAllCaps(false);
        btnRestore.setOnClickListener(v -> restoreDefaultAppearance());
        layout.addView(btnRestore);

        new AlertDialog.Builder(this)
                .setTitle("iOS Customizer (Long-press any icon for per-app options)")
                .setView(scroll)
                .setPositiveButton("Apply", (dialog, which) -> {
                    int checkedStyle = rgStyle.getCheckedRadioButtonId();
                    if (checkedStyle >= 200 && checkedStyle < 200 + ICON_STYLES.length) {
                        iconStyle = checkedStyle - 200;
                    }
                    int checkedTint = rgTint.getCheckedRadioButtonId();
                    if (checkedTint >= 300 && checkedTint < 300 + TINT_PALETTE.length) {
                        tintColor = TINT_PALETTE[checkedTint - 300];
                    }
                    darkMode = cbDark.isChecked();
                    lockScreenEnabled = cbLock.isChecked();
                    showClockWidget = cbClock.isChecked();
                    showMediaWidget = cbMedia.isChecked();
                    showStorageWidget = cbStorage.isChecked();
                    iconSizeDp = 36 + sbIconSize.getProgress();
                    glassAlpha = 20 + sbAlpha.getProgress();
                    gridColumns = cbCols.isChecked() ? 4 : 3;
                    savePreferences();
                    applyIosTheme();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_WALLPAPER && resultCode == RESULT_OK && data != null && data.getData() != null) {
            try (InputStream is = getContentResolver().openInputStream(data.getData());
                 FileOutputStream fos = openFileOutput(WALLPAPER_FILE, Context.MODE_PRIVATE)) {
                if (is != null) {
                    byte[] buf = new byte[4096];
                    int len;
                    while ((len = is.read(buf)) > 0) {
                        fos.write(buf, 0, len);
                    }
                    applyIosTheme();
                    Toast.makeText(this, "Wallpaper updated", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Toast.makeText(this, "Could not import wallpaper", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private String getBatteryDisplay() {
        try {
            BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
            if (bm != null) {
                int cap = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if (cap >= 0 && cap <= 100) return cap + "%";
            }
        } catch (Exception ignored) {
        }
        return "--";
    }

    private String getAvailableStorageGb() {
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            long bytesAvailable = stat.getBlockSizeLong() * stat.getAvailableBlocksLong();
            double gb = bytesAvailable / (1024.0 * 1024.0 * 1024.0);
            return String.format(Locale.US, "%.1f", gb);
        } catch (Exception e) {
            return "--";
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private class AppAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return filteredApps.size();
        }

        @Override
        public Object getItem(int position) {
            return filteredApps.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout item;
            ImageView iconView;
            TextView labelView;

            if (convertView == null) {
                item = new LinearLayout(MainActivity.this);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER);
                item.setPadding(6, 8, 6, 8);

                iconView = new ImageView(MainActivity.this);
                iconView.setId(android.R.id.icon);

                labelView = new TextView(MainActivity.this);
                labelView.setId(android.R.id.text1);
                labelView.setTextSize(11);
                labelView.setGravity(Gravity.CENTER);
                labelView.setMaxLines(1);
                labelView.setEllipsize(TextUtils.TruncateAt.END);
                labelView.setPadding(0, 4, 0, 0);

                item.addView(iconView);
                item.addView(labelView);
            } else {
                item = (LinearLayout) convertView;
                iconView = item.findViewById(android.R.id.icon);
                labelView = item.findViewById(android.R.id.text1);
            }

            int pxSize = dpToPx(iconSizeDp);
            iconView.setLayoutParams(new LinearLayout.LayoutParams(pxSize, pxSize));

            AppEntry app = filteredApps.get(position);
            applyIconStyleToView(iconView, app.icon, app.packageName);
            labelView.setText(app.label);
            labelView.setTextColor(Color.WHITE);
            return item;
        }
    }
}
