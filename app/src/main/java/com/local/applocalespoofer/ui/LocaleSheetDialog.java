package com.local.applocalespoofer.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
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
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.local.applocalespoofer.R;
import com.local.applocalespoofer.core.RuleConfig;
import com.local.applocalespoofer.core.SystemLocaleCatalog;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * HIG-styled modal sheet for configuring an app's spoofed locale, hook scopes,
 * and common language shortcuts.
 */
public final class LocaleSheetDialog {

    public interface Callback {
        void onSaveOnly(String packageName, String localeTag, boolean spoofSystem, boolean spoofResources);
        void onSaveAndRestart(String packageName, String localeTag, boolean spoofSystem, boolean spoofResources);
    }

    private static final String[] COMMON_TAGS = new String[]{
            null,
            "en-US",
            "en-GB",
            "ja-JP",
            "zh-TW",
            "zh-HK"
    };

    private final Activity activity;
    private final ThemePalette palette;
    private final AppEntry app;
    private final RuleConfig existingRule;
    private final List<SystemLocaleCatalog.LocaleEntry> localeCatalog;
    private final Callback callback;

    private final String[] selectedTag;
    private final List<CommonRowHolder> commonRowHolders = new ArrayList<>();

    private Dialog dialog;
    private IosSwitchView switchSystem;
    private IosSwitchView switchResources;
    private TextView allSectionHeaderView;
    private LocaleListAdapter listAdapter;
    private ListView listView;

    public LocaleSheetDialog(
            Activity activity,
            ThemePalette palette,
            AppEntry app,
            RuleConfig existingRule,
            List<SystemLocaleCatalog.LocaleEntry> localeCatalog,
            Callback callback) {
        this.activity = activity;
        this.palette = palette;
        this.app = app;
        this.existingRule = existingRule;
        this.localeCatalog = localeCatalog;
        this.callback = callback;
        this.selectedTag = new String[]{existingRule != null ? existingRule.localeTag : null};
    }

    public void show() {
        dialog = new Dialog(activity, R.style.SheetDialogTheme);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        final Window window = dialog.getWindow();

        final FrameLayout scrimRoot = new FrameLayout(activity);
        scrimRoot.setBackgroundColor(palette.dark ? 0x8C000000 : 0x59000000);
        scrimRoot.setAlpha(0f);

        final SheetContainerLayout sheet = new SheetContainerLayout(activity, palette);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiDrawables.topRoundedRect(palette.sheetBackground, palette.dp(16)));
        sheet.setClickable(true);

        final LinearLayout bottomBar = new LinearLayout(activity);

        scrimRoot.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int topInset;
                int navBottom;
                int imeBottom;
                boolean imeVisible;
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                    Insets ime = insets.getInsets(WindowInsets.Type.ime());
                    topInset = sys.top;
                    navBottom = sys.bottom;
                    imeBottom = ime.bottom;
                    imeVisible = imeBottom > navBottom + palette.dp(40);
                } else {
                    topInset = insets.getSystemWindowInsetTop();
                    int rawBottom = insets.getSystemWindowInsetBottom();
                    imeVisible = rawBottom > palette.dp(80);
                    navBottom = imeVisible ? 0 : rawBottom;
                    imeBottom = rawBottom;
                }
                sheet.setImeVisible(imeVisible);
                v.setPadding(0, topInset, 0, Math.max(0, imeBottom - navBottom));
                int barBottom = imeVisible ? palette.dp(12) : (navBottom + palette.dp(14));
                bottomBar.setPadding(palette.dp(16), palette.dp(12), palette.dp(16), barBottom);
                return insets;
            }
        });

        scrimRoot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissAnimated(sheet, scrimRoot);
            }
        });

        // Sheet grabber
        View grabber = new View(activity);
        grabber.setBackground(UiDrawables.roundRect(palette.grabber, palette.dpF(2.5f), 0, 0));
        LinearLayout.LayoutParams grabberLp = new LinearLayout.LayoutParams(palette.dp(36), palette.dp(5));
        grabberLp.gravity = Gravity.CENTER_HORIZONTAL;
        grabberLp.topMargin = palette.dp(8);
        grabberLp.bottomMargin = palette.dp(4);
        sheet.addView(grabber, grabberLp);

        // Top modal navigation bar: Cancel | App Name | Done
        sheet.addView(buildTopNavBar(sheet, scrimRoot), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, palette.dp(46)));

        View topHairline = new View(activity);
        topHairline.setBackgroundColor(palette.separator);
        sheet.addView(topHairline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, palette.hairlinePx()));

        // Unified scrollable inset-grouped ListView
        listView = new ListView(activity);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setClipToPadding(false);
        listView.setPadding(palette.dp(16), palette.dp(8), palette.dp(16), palette.dp(20));
        listView.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        listView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        listView.addHeaderView(buildSheetHeader(), null, false);

        listAdapter = new LocaleListAdapter();
        listAdapter.filter("");
        listView.setAdapter(listAdapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                int dataPos = position - listView.getHeaderViewsCount();
                if (dataPos < 0 || dataPos >= listAdapter.getCount()) {
                    return;
                }
                LocaleItem item = listAdapter.getItem(dataPos);
                if (item.isEmptyPlaceholder) {
                    return;
                }
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                selectTag(item.tag);
            }
        });

        sheet.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Pinned bottom primary action bar
        View bottomHairline = new View(activity);
        bottomHairline.setBackgroundColor(palette.separator);
        sheet.addView(bottomHairline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, palette.hairlinePx()));

        populateBottomBar(bottomBar);
        sheet.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sheetLp.gravity = Gravity.BOTTOM;
        scrimRoot.addView(sheet, sheetLp);

        sheet.setTranslationY(palette.dp(280));
        dialog.setContentView(scrimRoot);
        configureDialogWindow(window);
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                configureDialogWindow(dialog.getWindow());
                scrimRoot.animate().alpha(1f).setDuration(220).start();
                sheet.animate()
                        .translationY(0f)
                        .setDuration(280)
                        .setInterpolator(new DecelerateInterpolator(1.6f))
                        .start();
            }
        });

        syncCommonCheckmarks();
        updateAllLanguagesHeaderCount();
        dialog.show();
    }

    @SuppressWarnings("deprecation")
    private void configureDialogWindow(Window window) {
        if (window == null) {
            return;
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
                | WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);

        WindowManager.LayoutParams lp = window.getAttributes();
        if (lp != null) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.dimAmount = 0f;
            if (Build.VERSION.SDK_INT >= 30) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            } else if (Build.VERSION.SDK_INT >= 28) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            window.setAttributes(lp);
        }

        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        View decor = window.peekDecorView();
        if (Build.VERSION.SDK_INT >= 30) {
            if (decor != null) {
                window.setDecorFitsSystemWindows(false);
                WindowInsetsController controller = window.getInsetsController();
                if (controller != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    controller.setSystemBarsAppearance(palette.dark ? 0 : mask, mask);
                }
            }
        } else if (decor != null) {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (!palette.dark) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    private View buildTopNavBar(final View sheet, final View scrimRoot) {
        FrameLayout bar = new FrameLayout(activity);
        bar.setPadding(palette.dp(8), 0, palette.dp(8), 0);

        TextView btnCancel = new TextView(activity);
        btnCancel.setText(R.string.btn_cancel);
        btnCancel.setTextColor(palette.systemBlue);
        btnCancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_BODY);
        btnCancel.setTypeface(palette.fontRegular);
        btnCancel.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        btnCancel.setMinimumHeight(palette.dp(44));
        btnCancel.setPadding(palette.dp(8), 0, palette.dp(12), 0);
        btnCancel.setClickable(true);
        btnCancel.setFocusable(true);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissAnimated(sheet, scrimRoot);
            }
        });
        FrameLayout.LayoutParams cancelLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        cancelLp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        bar.addView(btnCancel, cancelLp);

        TextView titleTv = new TextView(activity);
        titleTv.setText(app.label);
        titleTv.setTextColor(palette.label);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_HEADLINE);
        titleTv.setTypeface(palette.fontSemibold);
        titleTv.setGravity(Gravity.CENTER);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setMaxWidth(palette.dp(200));
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.gravity = Gravity.CENTER;
        bar.addView(titleTv, titleLp);

        TextView btnDone = new TextView(activity);
        btnDone.setText(R.string.btn_done);
        btnDone.setTextColor(palette.systemBlue);
        btnDone.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_BODY);
        btnDone.setTypeface(palette.fontSemibold);
        btnDone.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        btnDone.setMinimumHeight(palette.dp(44));
        btnDone.setPadding(palette.dp(12), 0, palette.dp(8), 0);
        btnDone.setClickable(true);
        btnDone.setFocusable(true);
        btnDone.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                dialog.dismiss();
                callback.onSaveOnly(
                        app.packageName,
                        selectedTag[0],
                        switchSystem.isChecked(),
                        switchResources.isChecked());
            }
        });
        FrameLayout.LayoutParams doneLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        doneLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        bar.addView(btnDone, doneLp);

        return bar;
    }

    private View buildSheetHeader() {
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);

        // SCOPE section
        header.addView(makeSectionHeader(activity.getString(R.string.section_scope), palette.dp(10)));

        LinearLayout scopeCard = new LinearLayout(activity);
        scopeCard.setOrientation(LinearLayout.VERTICAL);

        switchSystem = new IosSwitchView(activity, palette);
        switchSystem.setChecked(existingRule == null || existingRule.spoofSystem, false);
        scopeCard.addView(buildToggleRow(
                activity.getString(R.string.toggle_sys_title),
                activity.getString(R.string.toggle_sys_desc),
                switchSystem,
                true,
                false));

        scopeCard.addView(makeInsetSeparator(palette.dp(16)));

        switchResources = new IosSwitchView(activity, palette);
        switchResources.setChecked(existingRule == null || existingRule.spoofResources, false);
        scopeCard.addView(buildToggleRow(
                activity.getString(R.string.toggle_res_title),
                activity.getString(R.string.toggle_res_desc),
                switchResources,
                false,
                true));

        header.addView(scopeCard);
        header.addView(makeSectionFooter(activity.getString(R.string.scope_footer)));

        // COMMON section
        header.addView(makeSectionHeader(activity.getString(R.string.section_common), palette.dp(20)));

        LinearLayout commonCard = new LinearLayout(activity);
        commonCard.setOrientation(LinearLayout.VERTICAL);
        commonRowHolders.clear();
        for (int i = 0; i < COMMON_TAGS.length; i++) {
            final String tag = COMMON_TAGS[i];
            boolean isFirst = (i == 0);
            boolean isLast = (i == COMMON_TAGS.length - 1);
            CommonRowHolder holder = buildCommonRow(tag, isFirst, isLast);
            commonRowHolders.add(holder);
            commonCard.addView(holder.root);
            if (!isLast) {
                commonCard.addView(makeInsetSeparator(palette.dp(16)));
            }
        }
        header.addView(commonCard);

        // ALL LANGUAGES section header + search field
        allSectionHeaderView = makeSectionHeader(
                activity.getString(R.string.section_all_languages), palette.dp(22));
        header.addView(allSectionHeaderView);

        View searchField = buildSearchField();
        LinearLayout.LayoutParams sfLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sfLp.bottomMargin = palette.dp(10);
        header.addView(searchField, sfLp);

        return header;
    }

    private View buildToggleRow(
            String title,
            String subtitle,
            final IosSwitchView toggle,
            boolean isFirst,
            boolean isLast) {
        float topR = isFirst ? palette.dpF(12f) : 0f;
        float botR = isLast ? palette.dpF(12f) : 0f;

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(palette.dp(56));
        row.setPadding(palette.dp(16), palette.dp(10), palette.dp(16), palette.dp(10));
        row.setBackground(UiDrawables.groupedRowBackground(
                palette.sheetCellBackground, palette.sheetRowHighlight, topR, botR));
        row.setClickable(true);
        row.setFocusable(true);

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText(title);
        titleTv.setTextColor(palette.label);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_BODY);
        titleTv.setTypeface(palette.fontRegular);
        texts.addView(titleTv);

        TextView subTv = new TextView(activity);
        subTv.setText(subtitle);
        subTv.setTextColor(palette.secondaryLabel);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_CAPTION);
        subTv.setTypeface(palette.fontRegular);
        subTv.setPadding(0, palette.dp(2), 0, 0);
        texts.addView(subTv);

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.rightMargin = palette.dp(12);
        row.addView(texts, textLp);

        row.addView(toggle);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle.toggle();
            }
        });
        return row;
    }

    private CommonRowHolder buildCommonRow(final String tag, boolean isFirst, boolean isLast) {
        float topR = isFirst ? palette.dpF(12f) : 0f;
        float botR = isLast ? palette.dpF(12f) : 0f;

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(palette.dp(46));
        row.setPadding(palette.dp(16), palette.dp(9), palette.dp(16), palette.dp(9));
        row.setBackground(UiDrawables.groupedRowBackground(
                palette.sheetCellBackground, palette.sheetRowHighlight, topR, botR));
        row.setClickable(true);
        row.setFocusable(true);

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setTextColor(palette.label);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_BODY);
        titleTv.setTypeface(palette.fontRegular);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);

        TextView subTv = new TextView(activity);
        subTv.setTextColor(palette.secondaryLabel);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_CAPTION);
        subTv.setTypeface(palette.fontRegular);
        subTv.setSingleLine(true);
        subTv.setPadding(0, palette.dp(1), 0, 0);

        if (tag == null) {
            titleTv.setText(R.string.locale_follow_system);
            subTv.setText(R.string.locale_follow_system_desc);
        } else {
            Locale loc = Locale.forLanguageTag(tag);
            String display = loc.getDisplayName(Locale.getDefault());
            titleTv.setText(display != null && !display.isEmpty() ? display : tag);
            subTv.setText(tag);
        }

        texts.addView(titleTv);
        texts.addView(subTv);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.rightMargin = palette.dp(10);
        row.addView(texts, textLp);

        ImageView checkView = new ImageView(activity);
        checkView.setImageDrawable(UiDrawables.tintedVector(
                activity, R.drawable.ic_check, palette.systemBlue));
        row.addView(checkView, new LinearLayout.LayoutParams(palette.dp(18), palette.dp(18)));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                selectTag(tag);
            }
        });

        return new CommonRowHolder(row, tag, checkView);
    }

    private View buildSearchField() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setMinimumHeight(palette.dp(38));
        box.setPadding(palette.dp(10), 0, palette.dp(4), 0);
        box.setBackground(UiDrawables.roundRect(palette.searchFill, palette.dp(10), 0, 0));

        ImageView searchIcon = new ImageView(activity);
        searchIcon.setImageDrawable(UiDrawables.tintedVector(
                activity, R.drawable.ic_search, palette.secondaryLabel));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(palette.dp(17), palette.dp(17));
        sLp.rightMargin = palette.dp(7);
        box.addView(searchIcon, sLp);

        final EditText input = new EditText(activity);
        input.setHint(R.string.search_locales_hint);
        input.setHintTextColor(palette.secondaryLabel);
        input.setTextColor(palette.label);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_CALLOUT);
        input.setTypeface(palette.fontRegular);
        input.setSingleLine(true);
        input.setBackground(null);
        input.setPadding(0, palette.dp(7), 0, palette.dp(7));
        box.addView(input, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final ImageView clearBtn = new ImageView(activity);
        clearBtn.setImageDrawable(UiDrawables.tintedVector(
                activity, R.drawable.ic_clear, palette.secondaryLabel));
        clearBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        clearBtn.setPadding(palette.dp(10), palette.dp(10), palette.dp(10), palette.dp(10));
        clearBtn.setVisibility(View.GONE);
        clearBtn.setClickable(true);
        clearBtn.setFocusable(true);
        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                input.setText("");
            }
        });
        box.addView(clearBtn, new LinearLayout.LayoutParams(palette.dp(38), palette.dp(38)));

        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s == null ? "" : s.toString();
                clearBtn.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                listAdapter.filter(q);
                updateAllLanguagesHeaderCount();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        return box;
    }

    private void populateBottomBar(LinearLayout bottomBar) {
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setBackgroundColor(palette.sheetBackground);

        TextView primaryBtn = new TextView(activity);
        primaryBtn.setText(R.string.btn_save_restart);
        primaryBtn.setTextColor(Color.WHITE);
        primaryBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_HEADLINE);
        primaryBtn.setTypeface(palette.fontSemibold);
        primaryBtn.setGravity(Gravity.CENTER);
        primaryBtn.setBackground(UiDrawables.filledButtonBackground(
                palette.systemBlue, palette.systemBluePressed, palette.dpF(12f)));
        primaryBtn.setClickable(true);
        primaryBtn.setFocusable(true);
        primaryBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                dialog.dismiss();
                callback.onSaveAndRestart(
                        app.packageName,
                        selectedTag[0],
                        switchSystem.isChecked(),
                        switchResources.isChecked());
            }
        });

        bottomBar.addView(primaryBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, palette.dp(50)));
    }

    private void selectTag(String tag) {
        selectedTag[0] = tag;
        syncCommonCheckmarks();
        listAdapter.notifyDataSetChanged();
    }

    private void syncCommonCheckmarks() {
        for (CommonRowHolder holder : commonRowHolders) {
            boolean match = TextUtils.equals(selectedTag[0], holder.tag);
            holder.checkView.setVisibility(match ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void updateAllLanguagesHeaderCount() {
        if (allSectionHeaderView == null || listAdapter == null) {
            return;
        }
        int count = listAdapter.getLocaleCount();
        allSectionHeaderView.setText(activity.getString(R.string.section_all_languages_count, count));
    }

    private TextView makeSectionHeader(String text, int topMarginPx) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setAllCaps(true);
        tv.setTextColor(palette.secondaryLabel);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_FOOTNOTE);
        tv.setTypeface(palette.fontRegular);
        tv.setPadding(palette.dp(16), topMarginPx, palette.dp(16), palette.dp(7));
        return tv;
    }

    private TextView makeSectionFooter(String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(palette.secondaryLabel);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_FOOTNOTE);
        tv.setTypeface(palette.fontRegular);
        tv.setLineSpacing(0f, 1.25f);
        tv.setPadding(palette.dp(16), palette.dp(7), palette.dp(16), 0);
        return tv;
    }

    private View makeInsetSeparator(int startInsetPx) {
        FrameLayout wrapper = new FrameLayout(activity);
        wrapper.setBackgroundColor(palette.sheetCellBackground);
        View line = new View(activity);
        line.setBackgroundColor(palette.separator);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, palette.hairlinePx());
        lp.leftMargin = startInsetPx;
        wrapper.addView(line, lp);
        return wrapper;
    }

    private void dismissAnimated(final View sheet, final View scrimRoot) {
        scrimRoot.animate().alpha(0f).setDuration(160).start();
        sheet.animate()
                .translationY(palette.dp(240))
                .setDuration(180)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (dialog != null && dialog.isShowing()) {
                            dialog.dismiss();
                        }
                    }
                })
                .start();
    }

    private static final class SheetContainerLayout extends LinearLayout {
        private final ThemePalette palette;
        private boolean imeVisible;

        SheetContainerLayout(Context context, ThemePalette palette) {
            super(context);
            this.palette = palette;
        }

        void setImeVisible(boolean imeVisible) {
            if (this.imeVisible != imeVisible) {
                this.imeVisible = imeVisible;
                requestLayout();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int availH = MeasureSpec.getSize(heightMeasureSpec);
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            if (availH > 0 && mode != MeasureSpec.UNSPECIFIED) {
                int targetH = imeVisible
                        ? Math.max(palette.dp(260), availH - palette.dp(8))
                        : (int) (availH * 0.92f);
                heightMeasureSpec = MeasureSpec.makeMeasureSpec(targetH, MeasureSpec.EXACTLY);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    private static final class CommonRowHolder {
        final LinearLayout root;
        final String tag;
        final ImageView checkView;

        CommonRowHolder(LinearLayout root, String tag, ImageView checkView) {
            this.root = root;
            this.tag = tag;
            this.checkView = checkView;
        }
    }

    private static final class LocaleItem {
        final boolean isEmptyPlaceholder;
        final String tag;
        final String title;
        final String subtitle;

        static LocaleItem empty() {
            return new LocaleItem(true, null, null, null);
        }

        static LocaleItem entry(String tag, String title, String subtitle) {
            return new LocaleItem(false, tag, title, subtitle);
        }

        private LocaleItem(boolean isEmptyPlaceholder, String tag, String title, String subtitle) {
            this.isEmptyPlaceholder = isEmptyPlaceholder;
            this.tag = tag;
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private final class LocaleListAdapter extends BaseAdapter {
        private final List<LocaleItem> items = new ArrayList<>();
        private int realLocaleCount;

        void filter(String rawQuery) {
            String q = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
            items.clear();

            if (!q.isEmpty()) {
                String followTitle = activity.getString(R.string.locale_follow_system).toLowerCase(Locale.ROOT);
                if (followTitle.contains(q) || "default".contains(q) || "system".contains(q)) {
                    items.add(LocaleItem.entry(
                            null,
                            activity.getString(R.string.locale_follow_system),
                            activity.getString(R.string.locale_follow_system_desc)));
                }
            }

            for (SystemLocaleCatalog.LocaleEntry e : localeCatalog) {
                if (!q.isEmpty()) {
                    boolean match = e.tag.toLowerCase(Locale.ROOT).contains(q)
                            || e.displayZh.toLowerCase(Locale.ROOT).contains(q)
                            || e.displayNative.toLowerCase(Locale.ROOT).contains(q);
                    if (!match) {
                        continue;
                    }
                }
                String sub = e.displayNative + " · " + e.tag;
                items.add(LocaleItem.entry(e.tag, e.displayZh, sub));
            }

            realLocaleCount = items.size();
            if (items.isEmpty()) {
                items.add(LocaleItem.empty());
            }
            notifyDataSetChanged();
        }

        int getLocaleCount() {
            return realLocaleCount;
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public LocaleItem getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public boolean isEnabled(int position) {
            return !items.get(position).isEmptyPlaceholder;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            RowHolder holder;
            if (convertView == null) {
                LinearLayout cell = new LinearLayout(activity);
                cell.setOrientation(LinearLayout.VERTICAL);

                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(palette.dp(50));
                row.setPadding(palette.dp(16), palette.dp(9), palette.dp(16), palette.dp(9));

                LinearLayout texts = new LinearLayout(activity);
                texts.setOrientation(LinearLayout.VERTICAL);

                TextView titleTv = new TextView(activity);
                titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_BODY);
                titleTv.setTypeface(palette.fontRegular);
                titleTv.setSingleLine(true);
                titleTv.setEllipsize(TextUtils.TruncateAt.END);
                texts.addView(titleTv);

                TextView subTv = new TextView(activity);
                subTv.setTextColor(palette.secondaryLabel);
                subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, ThemePalette.TEXT_FOOTNOTE);
                subTv.setTypeface(palette.fontRegular);
                subTv.setSingleLine(true);
                subTv.setEllipsize(TextUtils.TruncateAt.END);
                subTv.setPadding(0, palette.dp(1), 0, 0);
                texts.addView(subTv);

                LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                textLp.rightMargin = palette.dp(10);
                row.addView(texts, textLp);

                ImageView checkView = new ImageView(activity);
                checkView.setImageDrawable(UiDrawables.tintedVector(
                        activity, R.drawable.ic_check, palette.systemBlue));
                row.addView(checkView, new LinearLayout.LayoutParams(palette.dp(18), palette.dp(18)));

                cell.addView(row);

                FrameLayout sepWrapper = new FrameLayout(activity);
                sepWrapper.setBackgroundColor(palette.sheetCellBackground);
                View sep = new View(activity);
                sep.setBackgroundColor(palette.separator);
                FrameLayout.LayoutParams sepLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, palette.hairlinePx());
                sepLp.leftMargin = palette.dp(16);
                sepWrapper.addView(sep, sepLp);
                cell.addView(sepWrapper);

                holder = new RowHolder(row, titleTv, subTv, checkView, sepWrapper);
                cell.setTag(holder);
                convertView = cell;
            } else {
                holder = (RowHolder) convertView.getTag();
            }

            LocaleItem item = items.get(position);
            boolean isFirst = (position == 0);
            boolean isLast = (position == items.size() - 1);
            float topR = isFirst ? palette.dpF(12f) : 0f;
            float botR = isLast ? palette.dpF(12f) : 0f;

            if (item.isEmptyPlaceholder) {
                holder.row.setBackground(UiDrawables.customRoundRect(
                        palette.sheetCellBackground, topR, botR));
                holder.titleView.setText(R.string.empty_locales);
                holder.titleView.setTextColor(palette.secondaryLabel);
                holder.titleView.setGravity(Gravity.CENTER);
                holder.subView.setVisibility(View.GONE);
                holder.checkView.setVisibility(View.GONE);
                holder.separator.setVisibility(View.GONE);
                return convertView;
            }

            holder.titleView.setGravity(Gravity.START);
            holder.row.setBackground(UiDrawables.groupedRowBackground(
                    palette.sheetCellBackground, palette.sheetRowHighlight, topR, botR));

            boolean selected = TextUtils.equals(selectedTag[0], item.tag);
            holder.titleView.setText(item.title);
            holder.titleView.setTextColor(palette.label);
            holder.subView.setVisibility(View.VISIBLE);
            holder.subView.setText(item.subtitle);
            holder.checkView.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
            holder.separator.setVisibility(isLast ? View.GONE : View.VISIBLE);

            return convertView;
        }
    }

    private static final class RowHolder {
        final LinearLayout row;
        final TextView titleView;
        final TextView subView;
        final ImageView checkView;
        final View separator;

        RowHolder(
                LinearLayout row,
                TextView titleView,
                TextView subView,
                ImageView checkView,
                View separator) {
            this.row = row;
            this.titleView = titleView;
            this.subView = subView;
            this.checkView = checkView;
            this.separator = separator;
        }
    }
}
