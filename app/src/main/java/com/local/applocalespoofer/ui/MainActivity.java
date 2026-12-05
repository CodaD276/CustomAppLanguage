package com.local.applocalespoofer.ui;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.LocaleList;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.local.applocalespoofer.R;
import com.local.applocalespoofer.core.AppConstants;
import com.local.applocalespoofer.core.ModuleStatus;
import com.local.applocalespoofer.core.PrefsStore;
import com.local.applocalespoofer.core.RuleConfig;
import com.local.applocalespoofer.core.SystemLocaleCatalog;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private enum FilterMode {
        CONFIGURED,
        USER,
        ALL
    }

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, Drawable> iconCache = new ConcurrentHashMap<>();

    private ThemePalette palette;
    private PrefsStore prefsStore;
    private PackageManager pm;

    private List<AppEntry> allApps = new ArrayList<>();
    private List<AppEntry> filteredApps = new ArrayList<>();
    private List<SystemLocaleCatalog.LocaleEntry> localeCatalog = new ArrayList<>();

    private FilterMode currentFilter = FilterMode.USER;
    private String searchQuery = "";
    private boolean isLoading = true;

    private FrameLayout navBarContainer;
    private View navBarBgView;
    private TextView compactTitleView;
    private View navHairlineView;

    private TextView largeTitleView;
    private EditText searchInputView;
    private ImageView searchClearView;
    private IosSegmentedControl segmentedControl;

    private View statusDotView;
    private TextView statusValueView;
    private TextView sysLangValueView;
    private TextView configuredCountValueView;
    private TextView statusFooterView;
    private TextView appsHeaderView;

    private ListView listView;
    private AppListAdapter listAdapter;

    private int statusBarTopInset;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        palette = ThemePalette.of(this);
        pm = getPackageManager();
        prefsStore = new PrefsStore(this);

        buildContentView();
        configureEdgeToEdge();
        refreshStatusSection(prefsStore.getAllRules().size());
        loadDataAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (listAdapter != null && !isLoading) {
            applyFilterAndSort();
        } else {
            refreshStatusSection(prefsStore.getAllRules().size());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    @SuppressWarnings("deprecation")
    private void configureEdgeToEdge() {
        Window window = getWindow();
        if (window == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(palette.dark ? 0 : mask, mask);
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (!palette.dark) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            window.getDecorView().setSystemUiVisibility(flags);
        }
    }

    private void buildContentView() {
        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(palette.systemGroupedBackground);

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setClipToPadding(false);
        listView.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        listView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        listView.addHeaderView(buildListHeader(), null, false);

        listAdapter = new AppListAdapter();
        listView.setAdapter(listAdapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (isLoading) {
                    return;
                }
                int dataPos = position - listView.getHeaderViewsCount();
                if (dataPos >= 0 && dataPos < filteredApps.size()) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    openLocaleSheet(filteredApps.get(dataPos));
                }
            }
        });

        root.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Translucent top navigation bar overlay
        navBarContainer = buildTopNavBar();
        root.addView(navBarContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int left;
                int top;
                int right;
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                    left = bars.left;
                    top = bars.top;
                    right = bars.right;
                    bottom = bars.bottom;
                } else {
                    left = insets.getSystemWindowInsetLeft();
                    top = insets.getSystemWindowInsetTop();
                    right = insets.getSystemWindowInsetRight();
                    bottom = insets.getSystemWindowInsetBottom();
                }

                statusBarTopInset = top;
                int navContentH = palette.dp(44);
                int totalNavH = top + navContentH;

                ViewGroup.LayoutParams navLp = navBarContainer.getLayoutParams();
                if (navLp.height != totalNavH) {
                    navLp.height = totalNavH;
                    navBarContainer.setLayoutParams(navLp);
                }
                compactTitleView.setPadding(palette.dp(24), top, palette.dp(24), 0);

                int sidePad = palette.dp(16);
                listView.setPadding(left + sidePad, totalNavH, right + sidePad, bottom + palette.dp(28));
                return insets;
            }
        });

        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {}

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                updateLargeTitleCollapse();
            }
        });

        setContentView(root);
    }

    private FrameLayout buildTopNavBar() {
        FrameLayout bar = new FrameLayout(this);

        navBarBgView = new View(this);
        navBarBgView.setBackgroundColor(palette.navBarTranslucent);
        navBarBgView.setAlpha(0f);
        bar.addView(navBarBgView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        compactTitleView = new TextView(this);
        compactTitleView.setText(R.string.app_name);
        compactTitleView.setTextColor(palette.label);
        compactTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_HEADLINE);
        compactTitleView.setTypeface(palette.fontSemibold);
        compactTitleView.setGravity(Gravity.CENTER);
        compactTitleView.setSingleLine(true);
        compactTitleView.setEllipsize(TextUtils.TruncateAt.END);
        compactTitleView.setAlpha(0f);
        bar.addView(compactTitleView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        navHairlineView = new View(this);
        navHairlineView.setBackgroundColor(palette.separator);
        navHairlineView.setAlpha(0f);
        FrameLayout.LayoutParams lineLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, palette.hairlinePx());
        lineLp.gravity = Gravity.BOTTOM;
        bar.addView(navHairlineView, lineLp);

        return bar;
    }

    private void updateLargeTitleCollapse() {
        if (largeTitleView == null || listView == null) {
            return;
        }
        float progress;
        if (listView.getFirstVisiblePosition() > 0) {
            progress = 1f;
        } else {
            int[] titleLoc = new int[2];
            largeTitleView.getLocationInWindow(titleLoc);
            int navBottom = statusBarTopInset + palette.dp(44);
            int titleHeight = Math.max(1, largeTitleView.getHeight());
            float passed = navBottom - titleLoc[1];
            progress = Math.max(0f, Math.min(1f, passed / (titleHeight * 0.75f)));
        }

        navBarBgView.setAlpha(progress);
        compactTitleView.setAlpha(progress);
        navHairlineView.setAlpha(progress);
        largeTitleView.setAlpha(1f - progress * 0.9f);
        float scale = 1f - progress * 0.05f;
        largeTitleView.setScaleX(scale);
        largeTitleView.setScaleY(scale);
    }

    private View buildListHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);

        // Large Title (34sp bold)
        largeTitleView = new TextView(this);
        largeTitleView.setText(R.string.app_name);
        largeTitleView.setTextColor(palette.label);
        largeTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_LARGE_TITLE);
        largeTitleView.setTypeface(palette.fontBold);
        largeTitleView.setSingleLine(true);
        largeTitleView.setEllipsize(TextUtils.TruncateAt.END);
        largeTitleView.setPivotX(0f);
        largeTitleView.setPadding(0, palette.dp(4), 0, palette.dp(10));
        header.addView(largeTitleView);

        // Search Field (10dp rounded gray fill)
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.bottomMargin = palette.dp(10);
        header.addView(buildSearchField(), searchLp);

        // Segmented Control
        String[] segLabels = new String[]{
                getString(R.string.tab_configured),
                getString(R.string.tab_user_apps),
                getString(R.string.tab_all_apps)
        };
        segmentedControl = new IosSegmentedControl(this, palette, segLabels, 1);
        segmentedControl.setOnSegmentSelectedListener(new IosSegmentedControl.OnSegmentSelectedListener() {
            @Override
            public void onSegmentSelected(int index) {
                if (index == 0) {
                    currentFilter = FilterMode.CONFIGURED;
                } else if (index == 1) {
                    currentFilter = FilterMode.USER;
                } else {
                    currentFilter = FilterMode.ALL;
                }
                applyFilterAndSort();
            }
        });
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.bottomMargin = palette.dp(20);
        header.addView(segmentedControl, segLp);

        // STATUS section header
        header.addView(makeSectionHeader(getString(R.string.section_status), 0));

        // STATUS inset grouped card
        LinearLayout statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.VERTICAL);

        // Row 1: Module status
        statusDotView = new View(this);
        statusValueView = new TextView(this);
        statusCard.addView(buildStatusRow(
                getString(R.string.row_module_status),
                statusDotView,
                statusValueView,
                false,
                true,
                false,
                null));

        statusCard.addView(makeInsetSeparator(palette.dp(16)));

        // Row 2: System language
        sysLangValueView = new TextView(this);
        statusCard.addView(buildStatusRow(
                getString(R.string.row_system_language),
                null,
                sysLangValueView,
                false,
                false,
                false,
                null));

        statusCard.addView(makeInsetSeparator(palette.dp(16)));

        // Row 3: Configured apps (tappable -> jumps to Configured tab)
        configuredCountValueView = new TextView(this);
        statusCard.addView(buildStatusRow(
                getString(R.string.row_configured_apps),
                null,
                configuredCountValueView,
                true,
                false,
                true,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        currentFilter = FilterMode.CONFIGURED;
                        segmentedControl.setSelectedIndex(0, true);
                        applyFilterAndSort();
                    }
                }));

        header.addView(statusCard);

        // STATUS section footer
        statusFooterView = new TextView(this);
        statusFooterView.setTextColor(palette.secondaryLabel);
        statusFooterView.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_FOOTNOTE);
        statusFooterView.setTypeface(palette.fontRegular);
        statusFooterView.setLineSpacing(0f, 1.25f);
        statusFooterView.setPadding(palette.dp(16), palette.dp(7), palette.dp(16), 0);
        header.addView(statusFooterView);

        // APPLICATIONS section header
        appsHeaderView = makeSectionHeader(getString(R.string.section_apps), palette.dp(22));
        header.addView(appsHeaderView);

        return header;
    }

    private View buildSearchField() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setMinimumHeight(palette.dp(38));
        box.setPadding(palette.dp(10), 0, palette.dp(4), 0);
        box.setBackground(UiDrawables.roundRect(palette.searchFill, palette.dp(10), 0, 0));

        ImageView searchIcon = new ImageView(this);
        searchIcon.setImageDrawable(UiDrawables.tintedVector(
                this, R.drawable.ic_search, palette.secondaryLabel));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(palette.dp(17), palette.dp(17));
        iconLp.rightMargin = palette.dp(7);
        box.addView(searchIcon, iconLp);

        searchInputView = new EditText(this);
        searchInputView.setHint(R.string.search_apps_hint);
        searchInputView.setHintTextColor(palette.secondaryLabel);
        searchInputView.setTextColor(palette.label);
        searchInputView.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_CALLOUT);
        searchInputView.setTypeface(palette.fontRegular);
        searchInputView.setSingleLine(true);
        searchInputView.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInputView.setBackground(null);
        searchInputView.setPadding(0, palette.dp(7), 0, palette.dp(7));
        box.addView(searchInputView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        searchClearView = new ImageView(this);
        searchClearView.setImageDrawable(UiDrawables.tintedVector(
                this, R.drawable.ic_clear, palette.secondaryLabel));
        searchClearView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        searchClearView.setPadding(palette.dp(10), palette.dp(10), palette.dp(10), palette.dp(10));
        searchClearView.setVisibility(View.GONE);
        searchClearView.setClickable(true);
        searchClearView.setFocusable(true);
        searchClearView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                searchInputView.setText("");
            }
        });
        box.addView(searchClearView, new LinearLayout.LayoutParams(palette.dp(38), palette.dp(38)));

        searchInputView.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String raw = s == null ? "" : s.toString();
                searchClearView.setVisibility(raw.isEmpty() ? View.GONE : View.VISIBLE);
                searchQuery = raw.trim().toLowerCase(Locale.ROOT);
                if (!isLoading) {
                    applyFilterAndSort();
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        return box;
    }

    private View buildStatusRow(
            String title,
            View dotView,
            TextView valueTv,
            boolean showChevron,
            boolean isFirst,
            boolean isLast,
            View.OnClickListener clickListener) {
        float topR = isFirst ? palette.dpF(12f) : 0f;
        float botR = isLast ? palette.dpF(12f) : 0f;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(palette.dp(44));
        row.setPadding(palette.dp(16), palette.dp(10), palette.dp(16), palette.dp(10));

        if (clickListener != null) {
            row.setBackground(UiDrawables.groupedRowBackground(
                    palette.secondarySystemGroupedBackground, palette.rowHighlight, topR, botR));
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(clickListener);
        } else {
            row.setBackground(UiDrawables.customRoundRect(
                    palette.secondarySystemGroupedBackground, topR, botR));
        }

        TextView titleTv = new TextView(this);
        titleTv.setText(title);
        titleTv.setTextColor(palette.label);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_BODY);
        titleTv.setTypeface(palette.fontRegular);
        titleTv.setSingleLine(true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.rightMargin = palette.dp(10);
        row.addView(titleTv, titleLp);

        if (dotView != null) {
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(palette.dp(9), palette.dp(9));
            dotLp.rightMargin = palette.dp(7);
            row.addView(dotView, dotLp);
        }

        valueTv.setTextColor(palette.secondaryLabel);
        valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_BODY);
        valueTv.setTypeface(palette.fontRegular);
        valueTv.setSingleLine(true);
        valueTv.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(valueTv);

        if (showChevron) {
            ImageView chevron = new ImageView(this);
            chevron.setImageDrawable(UiDrawables.tintedVector(
                    this, R.drawable.ic_chevron_right, palette.tertiaryLabel));
            LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(palette.dp(13), palette.dp(13));
            chevLp.leftMargin = palette.dp(6);
            row.addView(chevron, chevLp);
        }

        return row;
    }

    private TextView makeSectionHeader(String title, int topPaddingPx) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setAllCaps(true);
        tv.setTextColor(palette.secondaryLabel);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_FOOTNOTE);
        tv.setTypeface(palette.fontRegular);
        tv.setPadding(palette.dp(16), topPaddingPx, palette.dp(16), palette.dp(7));
        return tv;
    }

    private View makeInsetSeparator(int startInsetPx) {
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setBackgroundColor(palette.secondarySystemGroupedBackground);
        View line = new View(this);
        line.setBackgroundColor(palette.separator);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, palette.hairlinePx());
        lp.leftMargin = startInsetPx;
        wrapper.addView(line, lp);
        return wrapper;
    }

    private void refreshStatusSection(int configuredCount) {
        boolean selfActive = ModuleStatus.isSelfHookActive();
        boolean worldPrefs = prefsStore.isWorldReadableActive();

        if (selfActive && worldPrefs) {
            statusDotView.setBackground(UiDrawables.circle(palette.systemGreen));
            statusValueView.setText(R.string.status_active);
            statusFooterView.setText(R.string.status_footer_active);
        } else if (selfActive) {
            statusDotView.setBackground(UiDrawables.circle(palette.systemOrange));
            statusValueView.setText(R.string.status_restricted);
            statusFooterView.setText(R.string.status_footer_restricted);
        } else {
            statusDotView.setBackground(UiDrawables.circle(palette.systemOrange));
            statusValueView.setText(R.string.status_inactive);
            statusFooterView.setText(R.string.status_footer_inactive);
        }

        Locale realPrimary = LocaleList.getDefault().get(0);
        String realTag = realPrimary != null ? realPrimary.toLanguageTag() : Locale.getDefault().toLanguageTag();
        sysLangValueView.setText(realTag);
        configuredCountValueView.setText(String.valueOf(configuredCount));
    }

    private void loadDataAsync() {
        isLoading = true;
        listAdapter.notifyDataSetChanged();

        executor.execute(new Runnable() {
            @Override
            public void run() {
                final List<SystemLocaleCatalog.LocaleEntry> loadedLocales =
                        SystemLocaleCatalog.loadAvailableLocales();
                List<ApplicationInfo> installed = pm.getInstalledApplications(0);
                final List<AppEntry> entries = new ArrayList<>(installed.size());

                for (ApplicationInfo ai : installed) {
                    if (AppConstants.MODULE_PACKAGE.equals(ai.packageName)) {
                        continue;
                    }
                    CharSequence cs = ai.loadLabel(pm);
                    String label = cs != null ? cs.toString() : ai.packageName;
                    boolean isSystem = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                    entries.add(new AppEntry(ai.packageName, label, isSystem));
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        localeCatalog = loadedLocales;
                        allApps = entries;
                        isLoading = false;
                        applyFilterAndSort();
                    }
                });
            }
        });
    }

    private void applyFilterAndSort() {
        final Map<String, RuleConfig> rules = prefsStore.getAllRules();
        List<AppEntry> result = new ArrayList<>();

        for (AppEntry entry : allApps) {
            boolean hasRule = rules.containsKey(entry.packageName);
            if (currentFilter == FilterMode.CONFIGURED && !hasRule) {
                continue;
            }
            if (currentFilter == FilterMode.USER && entry.isSystemApp && !hasRule) {
                continue;
            }
            if (!searchQuery.isEmpty()) {
                boolean matchLabel = entry.label.toLowerCase(Locale.ROOT).contains(searchQuery);
                boolean matchPkg = entry.packageName.toLowerCase(Locale.ROOT).contains(searchQuery);
                if (!matchLabel && !matchPkg) {
                    continue;
                }
            }
            result.add(entry);
        }

        final Collator collator = Collator.getInstance(Locale.getDefault());
        Collections.sort(result, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                boolean aCfg = rules.containsKey(a.packageName);
                boolean bCfg = rules.containsKey(b.packageName);
                if (aCfg != bCfg) {
                    return aCfg ? -1 : 1;
                }
                int cmp = collator.compare(a.label, b.label);
                if (cmp != 0) {
                    return cmp;
                }
                return a.packageName.compareToIgnoreCase(b.packageName);
            }
        });

        filteredApps = result;
        refreshStatusSection(rules.size());
        appsHeaderView.setText(getString(R.string.section_apps_count, filteredApps.size()));

        listAdapter.setRules(rules);
        listAdapter.notifyDataSetChanged();
    }

    private void openLocaleSheet(final AppEntry app) {
        RuleConfig existing = prefsStore.getRule(app.packageName);
        LocaleSheetDialog sheet = new LocaleSheetDialog(
                this,
                palette,
                app,
                existing,
                localeCatalog,
                new LocaleSheetDialog.Callback() {
                    @Override
                    public void onSaveOnly(
                            String packageName,
                            String localeTag,
                            boolean spoofSystem,
                            boolean spoofResources) {
                        persistRule(packageName, localeTag, spoofSystem, spoofResources);
                        applyFilterAndSort();
                        Toast.makeText(MainActivity.this, R.string.toast_saved, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onSaveAndRestart(
                            String packageName,
                            String localeTag,
                            boolean spoofSystem,
                            boolean spoofResources) {
                        persistRule(packageName, localeTag, spoofSystem, spoofResources);
                        applyFilterAndSort();
                        restartTargetApp(packageName);
                    }
                });
        sheet.show();
    }

    private void persistRule(String pkg, String tag, boolean spoofSys, boolean spoofRes) {
        if (tag == null || tag.trim().isEmpty()) {
            prefsStore.clearRule(pkg);
        } else {
            prefsStore.saveRule(pkg, tag, spoofSys, spoofRes);
        }
    }

    private void restartTargetApp(final String pkg) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                boolean stoppedByRoot = false;
                try {
                    Process p = new ProcessBuilder("su", "-c", "am force-stop " + pkg).start();
                    int code = p.waitFor();
                    stoppedByRoot = (code == 0);
                } catch (Throwable ignored) {
                }

                final boolean rootOk = stoppedByRoot;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (rootOk) {
                            Intent launch = pm.getLaunchIntentForPackage(pkg);
                            if (launch != null) {
                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(launch);
                                return;
                            }
                        }
                        Toast.makeText(MainActivity.this,
                                R.string.toast_force_stop_needed,
                                Toast.LENGTH_LONG).show();
                        try {
                            Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + pkg));
                            startActivity(details);
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }
        });
    }

    private String formatTrailingLocale(String tag) {
        if (tag == null || tag.trim().isEmpty()) {
            return getString(R.string.locale_default_short);
        }
        Locale loc = Locale.forLanguageTag(tag.trim());
        String display = loc.getDisplayName(Locale.getDefault());
        return (display != null && !display.isEmpty()) ? display : tag;
    }

    private final class AppListAdapter extends BaseAdapter {
        private static final int TYPE_LOADING = 0;
        private static final int TYPE_EMPTY = 1;
        private static final int TYPE_APP = 2;

        private Map<String, RuleConfig> rules = Collections.emptyMap();

        void setRules(Map<String, RuleConfig> rules) {
            this.rules = rules;
        }

        @Override
        public int getCount() {
            if (isLoading || filteredApps.isEmpty()) {
                return 1;
            }
            return filteredApps.size();
        }

        @Override
        public AppEntry getItem(int position) {
            if (isLoading || filteredApps.isEmpty()) {
                return null;
            }
            return filteredApps.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 3;
        }

        @Override
        public int getItemViewType(int position) {
            if (isLoading) {
                return TYPE_LOADING;
            }
            if (filteredApps.isEmpty()) {
                return TYPE_EMPTY;
            }
            return TYPE_APP;
        }

        @Override
        public boolean isEnabled(int position) {
            return !isLoading && !filteredApps.isEmpty();
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            int type = getItemViewType(position);
            if (type == TYPE_LOADING) {
                return getLoadingView(convertView);
            }
            if (type == TYPE_EMPTY) {
                return getEmptyView(convertView);
            }
            return getAppRowView(position, convertView);
        }

        private View getLoadingView(View convertView) {
            if (convertView != null) {
                return convertView;
            }
            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setPadding(palette.dp(24), palette.dp(32), palette.dp(24), palette.dp(32));
            card.setBackground(UiDrawables.roundRect(
                    palette.secondarySystemGroupedBackground, palette.dp(12), 0, 0));

            ProgressBar pb = new ProgressBar(MainActivity.this);
            card.addView(pb, new LinearLayout.LayoutParams(palette.dp(28), palette.dp(28)));

            TextView msg = new TextView(MainActivity.this);
            msg.setText(R.string.loading_apps);
            msg.setTextColor(palette.secondaryLabel);
            msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_SUBHEAD);
            msg.setTypeface(palette.fontRegular);
            msg.setPadding(0, palette.dp(10), 0, 0);
            card.addView(msg);
            return card;
        }

        private View getEmptyView(View convertView) {
            EmptyHolder holder;
            if (convertView == null || !(convertView.getTag() instanceof EmptyHolder)) {
                LinearLayout card = new LinearLayout(MainActivity.this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(Gravity.CENTER_HORIZONTAL);
                card.setPadding(palette.dp(24), palette.dp(28), palette.dp(24), palette.dp(24));
                card.setBackground(UiDrawables.roundRect(
                        palette.secondarySystemGroupedBackground, palette.dp(12), 0, 0));

                ImageView globe = new ImageView(MainActivity.this);
                globe.setImageDrawable(UiDrawables.tintedVector(
                        MainActivity.this, R.drawable.ic_globe, palette.secondaryLabel));
                card.addView(globe, new LinearLayout.LayoutParams(palette.dp(32), palette.dp(32)));

                TextView titleTv = new TextView(MainActivity.this);
                titleTv.setTextColor(palette.label);
                titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_HEADLINE);
                titleTv.setTypeface(palette.fontSemibold);
                titleTv.setGravity(Gravity.CENTER);
                titleTv.setPadding(0, palette.dp(12), 0, palette.dp(4));
                card.addView(titleTv);

                TextView subTv = new TextView(MainActivity.this);
                subTv.setTextColor(palette.secondaryLabel);
                subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_FOOTNOTE);
                subTv.setTypeface(palette.fontRegular);
                subTv.setGravity(Gravity.CENTER);
                subTv.setLineSpacing(0f, 1.25f);
                card.addView(subTv);

                TextView actionTv = new TextView(MainActivity.this);
                actionTv.setTextColor(palette.systemBlue);
                actionTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_BODY);
                actionTv.setTypeface(palette.fontRegular);
                actionTv.setGravity(Gravity.CENTER);
                actionTv.setMinimumHeight(palette.dp(44));
                actionTv.setPadding(palette.dp(16), palette.dp(8), palette.dp(16), palette.dp(8));
                actionTv.setClickable(true);
                actionTv.setFocusable(true);
                LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                actLp.topMargin = palette.dp(6);
                card.addView(actionTv, actLp);

                holder = new EmptyHolder(titleTv, subTv, actionTv);
                card.setTag(holder);
                convertView = card;
            } else {
                holder = (EmptyHolder) convertView.getTag();
            }

            if (!searchQuery.isEmpty()) {
                holder.titleView.setText(R.string.empty_search_title);
                holder.subView.setText(getString(R.string.empty_search_subtitle, searchQuery));
                holder.actionView.setText(R.string.empty_search_action);
                holder.actionView.setVisibility(View.VISIBLE);
                holder.actionView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        searchInputView.setText("");
                    }
                });
            } else if (currentFilter == FilterMode.CONFIGURED) {
                holder.titleView.setText(R.string.empty_configured_title);
                holder.subView.setText(R.string.empty_configured_subtitle);
                holder.actionView.setText(R.string.empty_configured_action);
                holder.actionView.setVisibility(View.VISIBLE);
                holder.actionView.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        currentFilter = FilterMode.USER;
                        segmentedControl.setSelectedIndex(1, true);
                        applyFilterAndSort();
                    }
                });
            } else {
                holder.titleView.setText(R.string.empty_default_title);
                holder.subView.setText(R.string.empty_default_subtitle);
                holder.actionView.setVisibility(View.GONE);
            }

            return convertView;
        }

        private View getAppRowView(int position, View convertView) {
            final AppRowHolder holder;
            if (convertView == null || !(convertView.getTag() instanceof AppRowHolder)) {
                LinearLayout cell = new LinearLayout(MainActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);

                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(palette.dp(56));
                row.setPadding(palette.dp(16), palette.dp(9), palette.dp(16), palette.dp(9));

                ImageView iconView = new ImageView(MainActivity.this);
                iconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                UiDrawables.applyRoundedRectClip(iconView, palette.dpF(7.5f));
                LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(palette.dp(32), palette.dp(32));
                iconLp.rightMargin = palette.dp(12);
                row.addView(iconView, iconLp);

                LinearLayout infoCol = new LinearLayout(MainActivity.this);
                infoCol.setOrientation(LinearLayout.VERTICAL);

                TextView labelTv = new TextView(MainActivity.this);
                labelTv.setTextColor(palette.label);
                labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_BODY);
                labelTv.setTypeface(palette.fontRegular);
                labelTv.setSingleLine(true);
                labelTv.setEllipsize(TextUtils.TruncateAt.END);
                infoCol.addView(labelTv);

                TextView pkgTv = new TextView(MainActivity.this);
                pkgTv.setTextColor(palette.secondaryLabel);
                pkgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_CAPTION);
                pkgTv.setTypeface(palette.fontRegular);
                pkgTv.setSingleLine(true);
                pkgTv.setEllipsize(TextUtils.TruncateAt.END);
                pkgTv.setPadding(0, palette.dp(1), 0, 0);
                infoCol.addView(pkgTv);

                LinearLayout tagsRow = new LinearLayout(MainActivity.this);
                tagsRow.setOrientation(LinearLayout.HORIZONTAL);
                tagsRow.setGravity(Gravity.CENTER_VERTICAL);
                tagsRow.setPadding(0, palette.dp(4), 0, 0);

                TextView tagSystem = makeCapsuleTag(palette.systemBlue, palette.tagBlueBg, R.string.tag_system);
                TextView tagUi = makeCapsuleTag(palette.systemGreen, palette.tagGreenBg, R.string.tag_ui);
                TextView tagSysApp = makeCapsuleTag(
                        palette.secondaryLabel, palette.searchFill, R.string.tag_system_app);

                LinearLayout.LayoutParams tLp1 = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tLp1.rightMargin = palette.dp(5);
                tagsRow.addView(tagSystem, tLp1);

                LinearLayout.LayoutParams tLp2 = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tLp2.rightMargin = palette.dp(5);
                tagsRow.addView(tagUi, tLp2);

                tagsRow.addView(tagSysApp);
                infoCol.addView(tagsRow);

                LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                infoLp.rightMargin = palette.dp(8);
                row.addView(infoCol, infoLp);

                TextView valueTv = new TextView(MainActivity.this);
                valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_SUBHEAD);
                valueTv.setTypeface(palette.fontRegular);
                valueTv.setSingleLine(true);
                valueTv.setEllipsize(TextUtils.TruncateAt.END);
                valueTv.setMaxWidth(palette.dp(116));
                valueTv.setGravity(Gravity.END);
                row.addView(valueTv);

                ImageView chevron = new ImageView(MainActivity.this);
                chevron.setImageDrawable(UiDrawables.tintedVector(
                        MainActivity.this, R.drawable.ic_chevron_right, palette.tertiaryLabel));
                LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(palette.dp(13), palette.dp(13));
                chevLp.leftMargin = palette.dp(5);
                row.addView(chevron, chevLp);

                cell.addView(row);

                // Inset hairline aligned with text (16dp pad + 32dp icon + 12dp gap = 60dp)
                FrameLayout sepWrapper = new FrameLayout(MainActivity.this);
                sepWrapper.setBackgroundColor(palette.secondarySystemGroupedBackground);
                View sep = new View(MainActivity.this);
                sep.setBackgroundColor(palette.separator);
                FrameLayout.LayoutParams sepLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, palette.hairlinePx());
                sepLp.leftMargin = palette.dp(60);
                sepWrapper.addView(sep, sepLp);
                cell.addView(sepWrapper);

                holder = new AppRowHolder(
                        row, iconView, labelTv, pkgTv,
                        tagsRow, tagSystem, tagUi, tagSysApp, valueTv, sepWrapper);
                cell.setTag(holder);
                convertView = cell;
            } else {
                holder = (AppRowHolder) convertView.getTag();
            }

            final AppEntry item = filteredApps.get(position);
            boolean isFirst = (position == 0);
            boolean isLast = (position == filteredApps.size() - 1);
            float topR = isFirst ? palette.dpF(12f) : 0f;
            float botR = isLast ? palette.dpF(12f) : 0f;

            holder.row.setBackground(UiDrawables.groupedRowBackground(
                    palette.secondarySystemGroupedBackground, palette.rowHighlight, topR, botR));
            holder.separator.setVisibility(isLast ? View.GONE : View.VISIBLE);

            holder.boundPackage = item.packageName;
            holder.labelView.setText(item.label);
            holder.pkgView.setText(item.packageName);

            RuleConfig rule = rules.get(item.packageName);
            if (rule != null) {
                holder.valueView.setText(formatTrailingLocale(rule.localeTag));
                holder.valueView.setTextColor(palette.secondaryLabel);
                holder.tagSystemView.setVisibility(rule.spoofSystem ? View.VISIBLE : View.GONE);
                holder.tagUiView.setVisibility(rule.spoofResources ? View.VISIBLE : View.GONE);
            } else {
                holder.valueView.setText(R.string.locale_default_short);
                holder.valueView.setTextColor(palette.tertiaryLabel);
                holder.tagSystemView.setVisibility(View.GONE);
                holder.tagUiView.setVisibility(View.GONE);
            }

            boolean showSysAppTag = item.isSystemApp && currentFilter != FilterMode.USER;
            holder.tagSysAppView.setVisibility(showSysAppTag ? View.VISIBLE : View.GONE);

            boolean anyTagVisible = (rule != null && (rule.spoofSystem || rule.spoofResources)) || showSysAppTag;
            holder.tagsRow.setVisibility(anyTagVisible ? View.VISIBLE : View.GONE);

            Drawable cached = iconCache.get(item.packageName);
            if (cached != null) {
                holder.iconView.setImageDrawable(cached);
            } else {
                holder.iconView.setImageResource(android.R.drawable.sym_def_app_icon);
                executor.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            final Drawable icon = pm.getApplicationIcon(item.packageName);
                            iconCache.put(item.packageName, icon);
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (item.packageName.equals(holder.boundPackage)) {
                                        holder.iconView.setImageDrawable(icon);
                                    }
                                }
                            });
                        } catch (Throwable ignored) {
                        }
                    }
                });
            }

            return convertView;
        }

        private TextView makeCapsuleTag(int textColor, int bgColor, int textRes) {
            TextView tv = new TextView(MainActivity.this);
            tv.setText(textRes);
            tv.setTextColor(textColor);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            tv.setTypeface(palette.fontSemibold);
            tv.setSingleLine(true);
            tv.setPadding(palette.dp(6), palette.dp(1), palette.dp(6), palette.dp(1));
            tv.setBackground(UiDrawables.roundRect(bgColor, palette.dp(5), 0, 0));
            return tv;
        }
    }

    private static final class EmptyHolder {
        final TextView titleView;
        final TextView subView;
        final TextView actionView;

        EmptyHolder(TextView titleView, TextView subView, TextView actionView) {
            this.titleView = titleView;
            this.subView = subView;
            this.actionView = actionView;
        }
    }

    private static final class AppRowHolder {
        final LinearLayout row;
        final ImageView iconView;
        final TextView labelView;
        final TextView pkgView;
        final LinearLayout tagsRow;
        final TextView tagSystemView;
        final TextView tagUiView;
        final TextView tagSysAppView;
        final TextView valueView;
        final View separator;
        String boundPackage;

        AppRowHolder(
                LinearLayout row,
                ImageView iconView,
                TextView labelView,
                TextView pkgView,
                LinearLayout tagsRow,
                TextView tagSystemView,
                TextView tagUiView,
                TextView tagSysAppView,
                TextView valueView,
                View separator) {
            this.row = row;
            this.iconView = iconView;
            this.labelView = labelView;
            this.pkgView = pkgView;
            this.tagsRow = tagsRow;
            this.tagSystemView = tagSystemView;
            this.tagUiView = tagUiView;
            this.tagSysAppView = tagSysAppView;
            this.valueView = valueView;
            this.separator = separator;
        }
    }
}
