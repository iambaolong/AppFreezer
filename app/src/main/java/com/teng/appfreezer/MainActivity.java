package com.teng.appfreezer;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.graphics.Typeface;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.RelativeCornerSize;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.button.MaterialButton;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements AppListAdapter.Listener {

    private static final String KEY_SYSTEM = "show_system";
    private static final String KEY_FROZEN = "only_frozen";
    private static final String KEY_QUERY = "query";

    private static List<AppEntry> cachedApps;
    private static boolean cachedRootOk;

    private final ActivityResultLauncher<Intent> recipeEditor =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    showRecipesSheet();
                }
            });

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final List<AppEntry> allApps = new ArrayList<>();
    private final List<AppEntry> shown = new ArrayList<>();
    private final Collator collator = Collator.getInstance(Locale.CHINA);
    private final Comparator<AppEntry> appComparator = new Comparator<AppEntry>() {
        @Override
        public int compare(AppEntry a, AppEntry b) {
            if (a.frozen != b.frozen) {
                return a.frozen ? -1 : 1;
            }
            int result = collator.compare(a.label, b.label);
            return result != 0 ? result : a.pkg.compareTo(b.pkg);
        }
    };

    private RootShell shell;
    private AppListAdapter adapter;
    private MaterialButton btnSystem;
    private MaterialButton btnFrozen;
    private MaterialButton btnRefresh;
    private MaterialButton btnRecipe;
    private EditText search;
    private RecyclerView list;
    private View emptyView;
    private View rootBanner;
    private TextView rootBannerText;
    private ValueAnimator refreshAnimation;
    private View splashView;
    private long splashStart;
    private boolean splashHidden;
    private boolean loading;
    private boolean rootOk;
    private boolean busy;
    private boolean showSystem;
    private boolean onlyFrozen;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getWindow().setNavigationBarDividerColor(Color.TRANSPARENT);
        }
        setContentView(R.layout.activity_main);
        if (savedInstanceState == null) {
            showSplash();
        }
        shell = new RootShell();

        final View rootView = findViewById(R.id.root);
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            // 横屏时状态栏/挖孔只出现在单侧，左右取相同值，内容才能保持在屏幕视觉中心
            int side = Math.max(bars.left, bars.right);
            v.setPadding(side, bars.top, side, 0);
            navBottomInset = bars.bottom;
            if (list != null) {
                int bottom = Math.max(bars.bottom, ime.bottom);
                int extra = (int) (16 * getResources().getDisplayMetrics().density);
                list.setPadding(list.getPaddingLeft(), list.getPaddingTop(),
                        list.getPaddingRight(), bottom + extra);
            }
            return WindowInsetsCompat.CONSUMED;
        });
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        boolean night = isNightMode();
        controller.setAppearanceLightStatusBars(!night);
        controller.setAppearanceLightNavigationBars(!night);

        btnSystem = findViewById(R.id.btnSystem);
        btnFrozen = findViewById(R.id.btnFrozen);
        btnRefresh = findViewById(R.id.btnRefresh);
        btnRecipe = findViewById(R.id.btnRecipe);
        search = findViewById(R.id.search);
        list = findViewById(R.id.list);
        emptyView = findViewById(R.id.emptyView);
        rootBanner = findViewById(R.id.rootBanner);
        rootBannerText = findViewById(R.id.rootBannerText);
        ViewCompat.requestApplyInsets(rootView);

        btnRefresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refreshAll();
            }
        });

        btnRecipe.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRecipesSheet();
            }
        });

        View.OnClickListener systemListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSystem = !showSystem;
                syncFilterButtons();
                applyFilter();
            }
        };
        btnSystem.setOnClickListener(systemListener);

        View.OnClickListener frozenListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onlyFrozen = !onlyFrozen;
                syncFilterButtons();
                applyFilter();
            }
        };
        btnFrozen.setOnClickListener(frozenListener);

        list.setLayoutManager(new LinearLayoutManager(this));
        DefaultItemAnimator itemAnimator = new DefaultItemAnimator();
        itemAnimator.setMoveDuration(280);
        itemAnimator.setChangeDuration(200);
        itemAnimator.setAddDuration(180);
        itemAnimator.setRemoveDuration(180);
        list.setItemAnimator(itemAnimator);
        adapter = new AppListAdapter(shown, this);
        list.setAdapter(adapter);

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                applyFilter();
            }
        });

        // 横屏键盘几乎占满下半屏，搜索栏改用输入对话框；方向在点击时判断，避免旋转不重建
        search.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP && isLandscape()) {
                showSearchDialog();
                return true;
            }
            return false;
        });
        findViewById(R.id.searchRow).setOnClickListener(v -> {
            if (isLandscape()) {
                showSearchDialog();
            }
        });

        syncFilterButtons();
        applyEmptyStateLayout();

        if (savedInstanceState != null) {
            showSystem = savedInstanceState.getBoolean(KEY_SYSTEM, false);
            onlyFrozen = savedInstanceState.getBoolean(KEY_FROZEN, false);
            syncFilterButtons();
            if (cachedApps != null) {
                allApps.clear();
                for (AppEntry entry : cachedApps) {
                    entry.pending = false;
                    allApps.add(entry);
                }
                rootOk = cachedRootOk;
                updateRootUi();
            }
            String query = savedInstanceState.getString(KEY_QUERY, "");
            if (!query.isEmpty()) {
                search.setText(query);
                search.setSelection(query.length());
            }
            applyFilter();
            if (cachedApps == null) {
                refreshAll();
            }
        } else {
            refreshAll();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_SYSTEM, showSystem);
        outState.putBoolean(KEY_FROZEN, onlyFrozen);
        outState.putString(KEY_QUERY, search.getText().toString());
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        boolean night = (newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!night);
        controller.setAppearanceLightNavigationBars(!night);
        applyEmptyStateLayout();
    }

    /** 横屏时压缩空状态内容，避免雪花和文字被裁掉。 */
    private void applyEmptyStateLayout() {
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        findViewById(R.id.emptyHint).setVisibility(landscape ? View.GONE : View.VISIBLE);
        View icon = findViewById(R.id.emptyIcon);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) icon.getLayoutParams();
        int size = dp(landscape ? 56 : 84);
        params.width = size;
        params.height = size;
        icon.setLayoutParams(params);
    }

    /** 检测 root 并重新加载应用列表。 */
    private void refreshAll() {
        if (loading) {
            return;
        }
        // 刷新会让列表对象重建，先把还在延时中的冻结立即落地，避免状态丢失
        commitPendingFreeze();
        loading = true;
        startRefreshAnimation();

        io.execute(new Runnable() {
            @Override
            public void run() {
                RootShell.Result idResult = shell.exec("id", 60000);
                final boolean root = idResult.ok && idResult.output.contains("uid=0");
                boolean haveDisabled = false;
                Set<String> disabled = new HashSet<>();

                if (root) {
                    RootShell.Result disabledResult = shell.exec("pm list packages -d --user 0", 60000);
                    if (disabledResult.ok) {
                        haveDisabled = true;
                        for (String line : disabledResult.output.split("\n")) {
                            line = line.trim();
                            if (line.startsWith("package:")) {
                                disabled.add(line.substring("package:".length()).trim());
                            }
                        }
                    }
                }

                String error = null;
                List<AppEntry> loaded = new ArrayList<>();
                try {
                    PackageManager pm = getPackageManager();
                    List<ApplicationInfo> apps =
                            pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS);
                    for (ApplicationInfo ai : apps) {
                        if (getPackageName().equals(ai.packageName)) {
                            continue;
                        }
                        CharSequence labelCs = pm.getApplicationLabel(ai);
                        if (labelCs == null || labelCs.length() == 0) {
                            continue;
                        }
                        boolean system = (ai.flags & (ApplicationInfo.FLAG_SYSTEM
                                | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                        boolean frozen = haveDisabled ? disabled.contains(ai.packageName) : !ai.enabled;
                        Drawable icon;
                        try {
                            icon = ai.loadIcon(pm);
                        } catch (Exception e) {
                            icon = pm.getDefaultActivityIcon();
                        }
                        loaded.add(new AppEntry(labelCs.toString(), ai.packageName, icon, system, frozen));
                    }
                    // 兜底：个别系统版本不会把已冻结应用放进上面的列表，这里补齐，保证能解冻
                    if (haveDisabled) {
                        Set<String> listed = new HashSet<>();
                        for (AppEntry entry : loaded) {
                            listed.add(entry.pkg);
                        }
                        for (String pkg : disabled) {
                            if (listed.contains(pkg) || getPackageName().equals(pkg)) {
                                continue;
                            }
                            try {
                                ApplicationInfo ai = pm.getApplicationInfo(
                                        pkg, PackageManager.MATCH_DISABLED_COMPONENTS);
                                CharSequence labelCs = pm.getApplicationLabel(ai);
                                if (labelCs == null || labelCs.length() == 0) {
                                    continue;
                                }
                                boolean system = (ai.flags & (ApplicationInfo.FLAG_SYSTEM
                                        | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                                Drawable icon;
                                try {
                                    icon = ai.loadIcon(pm);
                                } catch (Exception e) {
                                    icon = pm.getDefaultActivityIcon();
                                }
                                loaded.add(new AppEntry(labelCs.toString(), pkg, icon, system, true));
                            } catch (Exception ignored) {
                                // 包已卸载或不可见，忽略
                            }
                        }
                    }
                    Collections.sort(loaded, appComparator);
                } catch (Throwable t) {
                    error = t.toString();
                }

                final List<AppEntry> loadedFinal = loaded;
                final String errorFinal = error;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        loading = false;
                        stopRefreshAnimation();
                        rootOk = root;
                        updateRootUi();
                        if (errorFinal != null) {
                            toast(getString(R.string.toast_load_failed, errorFinal));
                            hideSplash();
                            return;
                        }
                        allApps.clear();
                        allApps.addAll(loadedFinal);
                        cachedApps = new ArrayList<>(allApps);
                        cachedRootOk = root;
                        applyFilter();
                        hideSplash();
                    }
                });
            }
        });
    }

    private void updateRootUi() {
        rootBanner.setVisibility(View.VISIBLE);
        rootBannerText.setText(rootOk ? R.string.root_banner_ok : R.string.root_banner_missing);
    }

    private void showSplash() {
        splashStart = SystemClock.uptimeMillis();
        splashView = getLayoutInflater().inflate(R.layout.view_splash, null);
        addContentView(splashView, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View logo = splashView.findViewById(R.id.splashLogo);
        View title = splashView.findViewById(R.id.splashTitle);
        logo.setAlpha(0f);
        logo.setScaleX(0.7f);
        logo.setScaleY(0.7f);
        title.setAlpha(0f);
        logo.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(450).setInterpolator(new DecelerateInterpolator()).start();
        title.animate().alpha(1f).setStartDelay(150).setDuration(350).start();
    }

    private void hideSplash() {
        if (splashHidden || splashView == null) {
            return;
        }
        splashHidden = true;
        long wait = Math.max(0, 600 - (SystemClock.uptimeMillis() - splashStart));
        splashView.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (splashView == null) {
                    return;
                }
                splashView.animate().alpha(0f).setDuration(260).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (splashView != null) {
                            ViewGroup parent = (ViewGroup) splashView.getParent();
                            if (parent != null) {
                                parent.removeView(splashView);
                            }
                            splashView = null;
                        }
                    }
                }).start();
            }
        }, wait);
    }

    private void startRefreshAnimation() {        if (refreshAnimation != null && refreshAnimation.isRunning()) {
            refreshAnimation.setRepeatCount(ValueAnimator.INFINITE);
            return;
        }
        refreshAnimation = ValueAnimator.ofFloat(0f, 360f);
        refreshAnimation.setDuration(700);
        refreshAnimation.setInterpolator(new LinearInterpolator());
        refreshAnimation.setRepeatCount(ValueAnimator.INFINITE);
        refreshAnimation.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                btnRefresh.setRotation((float) animation.getAnimatedValue());
            }
        });
        refreshAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (animation == refreshAnimation) {
                    // 转完完整一圈（360° 与 0° 视觉一致）再复位，避免中途闪现
                    btnRefresh.setRotation(0f);
                    refreshAnimation = null;
                }
            }
        });
        refreshAnimation.start();
    }

    private void stopRefreshAnimation() {
        if (refreshAnimation != null && refreshAnimation.isRunning()) {
            // 不立即取消，让当前这一圈转完再停
            refreshAnimation.setRepeatCount(0);
        }
    }

    private void notifyEntryChanged(AppEntry entry) {
        int index = shown.indexOf(entry);
        if (index >= 0) {
            adapter.notifyItemChanged(index);
        }
    }

    private void syncFilterButtons() {
        styleToggle(btnSystem, showSystem);
        styleToggle(btnFrozen, onlyFrozen);
    }

    private void styleToggle(MaterialButton button, boolean active) {
        button.setBackgroundTintList(ColorStateList.valueOf(
                getColor(active ? R.color.md_primary : R.color.md_surface_variant)));
        button.setIconTint(ColorStateList.valueOf(
                getColor(active ? R.color.md_on_primary : R.color.md_on_surface_variant)));
    }

    private void applyFilter() {
        Collections.sort(allApps, appComparator);
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);

        List<AppEntry> next = new ArrayList<>();
        for (AppEntry entry : allApps) {
            if (!showSystem && entry.system) {
                continue;
            }
            if (onlyFrozen && !entry.frozen) {
                continue;
            }
            if (!query.isEmpty() && !entry.searchKey.contains(query)) {
                continue;
            }
            next.add(entry);
        }
        adapter.submit(next);

        boolean empty = next.isEmpty() && !allApps.isEmpty();
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void showRecipesSheet() {
        final BottomSheetDialog dialog =
                new BottomSheetDialog(this, R.style.ThemeOverlay_App_BottomSheet);
        View content = getLayoutInflater().inflate(R.layout.sheet_recipes, null);
        dialog.setContentView(content);
        renderRecipes(content, dialog);
        content.findViewById(R.id.newRecipe).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                recipeEditor.launch(RecipeEditActivity.createIntent(MainActivity.this, null));
            }
        });
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setNavigationBarColor(Color.TRANSPARENT);
            window.setStatusBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.setNavigationBarContrastEnforced(false);
            }
            boolean night = isNightMode();
            WindowInsetsControllerCompat controller =
                    WindowCompat.getInsetsController(window, window.getDecorView());
            controller.setAppearanceLightNavigationBars(!night);
            controller.setAppearanceLightStatusBars(!night);
        }
        // Material 会随弹层位置/屏幕方向动态调整弹层底部 padding（横屏旋转后甚至把 padding
        // 挪到顶部，导致按钮贴边或出屏）。这里不做对抗，而是动态补偿：内容区底部 padding
        // = 导航栏高度 - 弹层当前底部 padding，让"新建配方"按钮始终停在导航条手势区正上方。
        final View sheetRoot = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheetRoot != null) {
            final View sheetContent = content;
            final Runnable applyInsets = () -> {
                WindowInsetsCompat rootInsets = sheetRoot.getRootWindowInsets() == null
                        ? null : WindowInsetsCompat.toWindowInsetsCompat(sheetRoot.getRootWindowInsets());
                int nav = rootInsets == null ? 0
                        : rootInsets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
                int pad = Math.max(0, nav - sheetRoot.getPaddingBottom());
                sheetContent.setPadding(sheetContent.getPaddingLeft(), sheetContent.getPaddingTop(),
                        sheetContent.getPaddingRight(), pad);
            };
            ViewCompat.setOnApplyWindowInsetsListener(sheetContent, (v, insets) -> {
                applyInsets.run();
                return insets;
            });
            sheetRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
                if (l != ol || t != ot || r != or2 || b != ob) {
                    applyInsets.run();
                    // 旋转过渡期间 insets 可能是暂态值，等落地后再校正一次
                    sheetRoot.postDelayed(applyInsets, 350);
                }
            });
            sheetRoot.post(applyInsets);
        }
    }

    private void renderRecipes(final View content, final BottomSheetDialog dialog) {
        LinearLayout listView = content.findViewById(R.id.recipeList);
        View scroll = content.findViewById(R.id.recipeScroll);
        View empty = content.findViewById(R.id.recipeEmpty);
        listView.removeAllViews();

        final List<Recipe> recipes = RecipeStore.load(this);
        boolean isEmpty = recipes.isEmpty();
        empty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        scroll.setVisibility(isEmpty ? View.GONE : View.VISIBLE);

        final Set<String> installed = new HashSet<>();
        for (AppEntry entry : allApps) {
            installed.add(entry.pkg);
        }

        for (final Recipe recipe : recipes) {
            View row = getLayoutInflater().inflate(R.layout.item_recipe, listView, false);
            ((TextView) row.findViewById(R.id.recipeName)).setText(recipe.name);
            ((TextView) row.findViewById(R.id.recipeCount)).setText(
                    getString(R.string.recipe_count, recipe.packages.size()));

            StringBuilder missing = new StringBuilder();
            int missingCount = 0;
            for (String pkg : recipe.packages) {
                if (installed.contains(pkg)) {
                    continue;
                }
                missingCount++;
                if (missingCount <= 3) {
                    if (missing.length() > 0) {
                        missing.append("、");
                    }
                    missing.append(pkg);
                }
            }
            TextView missingView = row.findViewById(R.id.recipeMissing);
            if (missingCount > 0) {
                missingView.setVisibility(View.VISIBLE);
                missingView.setText(getString(R.string.recipe_missing,
                        missing + (missingCount > 3 ? " 等" : "")));
            } else {
                missingView.setVisibility(View.GONE);
            }

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    recipeEditor.launch(RecipeEditActivity.createIntent(MainActivity.this, recipe));
                }
            });
            row.findViewById(R.id.recipeFreeze).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    confirmRunRecipe(recipe, true);
                }
            });
            row.findViewById(R.id.recipeUnfreeze).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    confirmRunRecipe(recipe, false);
                }
            });
            row.findViewById(R.id.recipeDelete).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmDeleteRecipe(recipe, content, dialog);
                }
            });
            listView.addView(row);
        }
    }

    static List<AppEntry> getCachedApps() {
        return cachedApps;
    }

    private void confirmDeleteRecipe(final Recipe recipe, final View content,
                                     final BottomSheetDialog dialog) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.recipe_delete)
                .setMessage(getString(R.string.recipe_delete_msg, recipe.name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, which) -> {
                    List<Recipe> recipes = RecipeStore.load(this);
                    for (int i = 0; i < recipes.size(); i++) {
                        if (recipes.get(i).name.equals(recipe.name)) {
                            recipes.remove(i);
                            break;
                        }
                    }
                    RecipeStore.save(this, recipes);
                    renderRecipes(content, dialog);
                })
                .show();
    }

    private void confirmRunRecipe(final Recipe recipe, final boolean freeze) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(freeze ? R.string.recipe_freeze_title : R.string.recipe_unfreeze_title)
                .setMessage(getString(freeze ? R.string.recipe_freeze_msg : R.string.recipe_unfreeze_msg,
                        recipe.name, recipe.packages.size()))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(freeze ? R.string.freeze : R.string.unfreeze,
                        (dialog, which) -> runRecipe(recipe, freeze))
                .show();
    }

    private void runRecipe(final Recipe recipe, final boolean freeze) {
        if (!rootOk) {
            toast(getString(R.string.toast_no_root));
            return;
        }
        if (busy) {
            toast(getString(R.string.toast_busy));
            return;
        }
        // 配方操作会改动大量应用状态，先把还在延时中的冻结落地
        commitPendingFreeze();
        busy = true;
        toast(getString(R.string.recipe_running));
        io.execute(new Runnable() {
            @Override
            public void run() {
                int ok = 0;
                int fail = 0;
                for (String pkg : recipe.packages) {
                    if (!pkg.matches("[A-Za-z0-9._]+")) {
                        fail++;
                        continue;
                    }
                    RootShell.Result result;
                    if (freeze) {
                        result = shell.exec("pm disable-user --user 0 " + pkg, 20000);
                        if (!looksOk(result)) {
                            RootShell.Result alt = shell.exec("pm disable --user 0 " + pkg, 20000);
                            if (looksOk(alt)) {
                                result = alt;
                            }
                        }
                    } else {
                        result = shell.exec("pm enable --user 0 " + pkg, 20000);
                        if (!looksOk(result)) {
                            RootShell.Result alt = shell.exec("pm enable " + pkg, 20000);
                            if (looksOk(alt)) {
                                result = alt;
                            }
                        }
                    }
                    if (looksOk(result)) {
                        ok++;
                    } else {
                        fail++;
                    }
                }
                final int okCount = ok;
                final int failCount = fail;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        if (failCount == 0) {
                            toast(getString(freeze
                                    ? R.string.recipe_frozen : R.string.recipe_unfrozen, okCount));
                        } else {
                            toast(getString(R.string.recipe_partial, okCount, failCount));
                        }
                        refreshAll();
                    }
                });
            }
        });
    }

    private View undoBar;
    private ValueAnimator undoAnimator;
    private AppEntry pendingFreezeEntry;
    /** 屏幕底部的系统栏高度，延时冻结提示条要让开。 */
    private int navBottomInset;

    /** 3 秒到点后真正执行冻结；用 Handler 保证即使动画被打断也能按时落地。 */
    private final Runnable freezeCommit = new Runnable() {
        @Override
        public void run() {
            commitPendingFreeze();
        }
    };

    /** 延时冻结的胶囊倒计时条：3 秒内可撤销，到点才真正冻结。 */
    private void showUndoBar(final AppEntry entry) {
        dismissUndoBar();
        ViewGroup host = findViewById(R.id.content);
        if (host == null) {
            return;
        }

        final FrameLayout pill = new FrameLayout(this);
        MaterialShapeDrawable background = new MaterialShapeDrawable(ShapeAppearanceModel.builder()
                .setAllCornerSizes(new RelativeCornerSize(0.5f))
                .build());
        background.setFillColor(ColorStateList.valueOf(getColor(R.color.md_pill)));
        pill.setBackground(background);
        pill.setElevation(dp(6));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(11), dp(8), dp(11));

        TextView message = new TextView(this);
        message.setText(R.string.freeze_soon);
        message.setTextColor(getColor(R.color.md_on_pill));
        message.setTextSize(14);
        row.addView(message, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView undo = new TextView(this);
        undo.setText(R.string.undo);
        undo.setTextColor(getColor(R.color.md_on_pill));
        undo.setTextSize(14);
        undo.setTypeface(Typeface.DEFAULT_BOLD);
        undo.setGravity(Gravity.CENTER);
        undo.setPadding(dp(14), dp(7), dp(14), dp(7));
        TypedValue ripple = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless,
                ripple, true)) {
            undo.setBackgroundResource(ripple.resourceId);
        }
        undo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelPendingFreeze();
            }
        });
        row.addView(undo, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        pill.addView(row, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        // 倒计时条横跨整个胶囊并贴底居中，左右留出圆弧，避免两端被胶囊圆角切掉
        final ProgressBar progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(3000);
        progress.setProgress(3000);
        progress.setProgressTintList(ColorStateList.valueOf(getColor(R.color.md_on_pill)));
        progress.setProgressBackgroundTintList(
                ColorStateList.valueOf(getColor(R.color.md_pill_track)));
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(2),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        progressParams.leftMargin = dp(22);
        progressParams.rightMargin = dp(22);
        progressParams.bottomMargin = dp(7);
        pill.addView(progress, progressParams);

        FrameLayout.LayoutParams pillParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        int margin = dp(16);
        pillParams.setMargins(margin, 0, margin, margin + navBottomInset);
        host.addView(pill, pillParams);
        pill.setAlpha(0f);
        pill.setTranslationY(dp(20));
        pill.animate().alpha(1f).translationY(0f).setDuration(180)
                .setInterpolator(new DecelerateInterpolator()).start();
        undoBar = pill;

        undoAnimator = ValueAnimator.ofInt(3000, 0);
        undoAnimator.setDuration(3000);
        undoAnimator.addUpdateListener(a -> progress.setProgress((int) a.getAnimatedValue()));
        undoAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (undoBar == pill) {
                    ui.removeCallbacks(freezeCommit);
                    freezeCommit.run();
                }
            }
        });
        undoAnimator.start();
        ui.postDelayed(freezeCommit, 3000);
    }

    private void dismissUndoBar() {
        ui.removeCallbacks(freezeCommit);
        if (undoAnimator != null) {
            // 先摘掉监听，避免 cancel 触发 onAnimationEnd 又去提交冻结
            undoAnimator.removeAllListeners();
            undoAnimator.cancel();
            undoAnimator = null;
        }
        if (undoBar != null) {
            View bar = undoBar;
            undoBar = null;
            bar.animate().cancel();
            if (bar.getParent() instanceof ViewGroup) {
                ((ViewGroup) bar.getParent()).removeView(bar);
            }
        }
    }

    /** 点冻结：先等 3 秒，期间可撤销，到点才真正执行。 */
    private void scheduleFreeze(final AppEntry entry) {
        // 上一个待冻结项立即落地，避免两个倒计时互相覆盖
        commitPendingFreeze();
        if (!rootOk) {
            toast(getString(R.string.toast_no_root));
            return;
        }
        pendingFreezeEntry = entry;
        entry.pending = true;
        notifyEntryChanged(entry);
        showUndoBar(entry);
    }

    /** 3 秒到点（或需要立即落地）时真正执行冻结。 */
    private void commitPendingFreeze() {
        final AppEntry entry = pendingFreezeEntry;
        pendingFreezeEntry = null;
        dismissUndoBar();
        if (entry != null) {
            executeFreeze(entry);
        }
    }

    /** 撤销延时冻结：不执行任何命令，恢复卡片状态。 */
    private void cancelPendingFreeze() {
        final AppEntry entry = pendingFreezeEntry;
        pendingFreezeEntry = null;
        dismissUndoBar();
        if (entry != null) {
            entry.pending = false;
            notifyEntryChanged(entry);
            applyFilter();
        }
    }

    private void executeFreeze(final AppEntry entry) {
        busy = true;
        final String pkg = entry.pkg;
        io.execute(new Runnable() {
            @Override
            public void run() {
                RootShell.Result result;
                if (!pkg.matches("[A-Za-z0-9._]+")) {
                    result = new RootShell.Result(false, "包名不合法");
                } else {
                    RootShell.Result r = shell.exec("pm disable-user --user 0 " + pkg, 30000);
                    if (!looksOk(r)) {
                        RootShell.Result alt = shell.exec("pm disable --user 0 " + pkg, 30000);
                        r = looksOk(alt) ? alt : r;
                    }
                    result = r;
                }
                final RootShell.Result finalResult = result;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        entry.pending = false;
                        if (looksOk(finalResult)) {
                            entry.frozen = true;
                            rootOk = true;
                            updateRootUi();
                            toast(getString(R.string.toast_frozen));
                        } else if (isRootUnavailable(finalResult.output)) {
                            rootOk = false;
                            updateRootUi();
                            toast(getString(R.string.toast_no_root));
                        } else {
                            toast(getString(R.string.toast_failed, lastLine(finalResult.output)));
                        }
                        notifyEntryChanged(entry);
                        applyFilter();
                    }
                });
            }
        });
    }

    /** 横屏下的搜索输入对话框：边输入边过滤，取消则还原。 */
    private void showSearchDialog() {
        final String original = search.getText().toString();
        final boolean[] cancelled = {false};
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(R.string.search_hint);
        input.setTextColor(getColor(R.color.md_on_surface));
        // 禁止输入法进入全屏输入模式，否则横屏会盖住整个对话框
        input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setText(original);
        input.setSelection(original.length());
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (!cancelled[0]) {
                    search.setText(s.toString());
                }
            }
        });

        FrameLayout wrap = new FrameLayout(this);
        int pad = dp(24);
        wrap.setPadding(pad, 0, pad, 0);
        wrap.addView(input, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.search_hint)
                .setView(wrap)
                .setNegativeButton(R.string.cancel, (d, which) -> {
                    cancelled[0] = true;
                    search.setText(original);
                })
                .setPositiveButton(android.R.string.ok, null)
                .create();
        if (dialog.getWindow() != null) {
            // 横屏键盘占满下半屏：整体上移对话框，保证输入框和按钮完整可见（不压缩内容）
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        }
        dialog.show();
    }

    /** 点击搜索框以外的地方时收起光标和键盘。 */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN && search != null && search.hasFocus()) {
            Rect rect = new Rect();
            search.getGlobalVisibleRect(rect);
            if (!rect.contains((int) ev.getX(), (int) ev.getY())) {
                search.clearFocus();
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                        .hide(WindowInsetsCompat.Type.ime());
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void onToggle(AppEntry entry) {
        if (busy) {
            toast(getString(R.string.toast_busy));
            return;
        }
        // 还在 3 秒延时中就再点一次，视为撤销
        if (entry == pendingFreezeEntry) {
            cancelPendingFreeze();
            return;
        }
        if (entry.pending) {
            toast(getString(R.string.toast_busy));
            return;
        }
        final boolean freeze = !entry.frozen;
        if (entry.system && freeze) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.dialog_system_title)
                    .setMessage(getString(R.string.dialog_system_msg, entry.label))
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.freeze, (dialog, which) -> doToggle(entry, true))
                    .show();
        } else {
            doToggle(entry, freeze);
        }
    }

    @Override
    public void onDetails(AppEntry entry) {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + entry.pkg)));
        } catch (Exception e) {
            toast(getString(R.string.toast_details_failed));
        }
    }

    private void doToggle(final AppEntry entry, final boolean freeze) {
        if (freeze) {
            scheduleFreeze(entry);
        } else if (entry == pendingFreezeEntry) {
            // 还没真正冻结就被再次点击，等同于撤销
            cancelPendingFreeze();
        } else {
            doUnfreeze(entry);
        }
    }

    private void doUnfreeze(final AppEntry entry) {
        busy = true;
        entry.pending = true;
        notifyEntryChanged(entry);

        final String pkg = entry.pkg;
        io.execute(new Runnable() {
            @Override
            public void run() {
                final RootShell.Result result;
                if (!pkg.matches("[A-Za-z0-9._]+")) {
                    result = new RootShell.Result(false, "包名不合法");
                } else {
                    RootShell.Result r = shell.exec("pm enable --user 0 " + pkg, 30000);
                    if (!looksOk(r)) {
                        RootShell.Result alt = shell.exec("pm enable " + pkg, 30000);
                        r = looksOk(alt) ? alt : r;
                    }
                    result = r;
                }

                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        entry.pending = false;
                        notifyEntryChanged(entry);
                        if (looksOk(result)) {
                            entry.frozen = false;
                            rootOk = true;
                            updateRootUi();
                            toast(getString(R.string.toast_unfrozen));
                        } else {
                            if (isRootUnavailable(result.output)) {
                                rootOk = false;
                                updateRootUi();
                                toast(getString(R.string.toast_no_root));
                            } else {
                                toast(getString(R.string.toast_failed, lastLine(result.output)));
                            }
                        }
                        applyFilter();
                    }
                });
            }
        });
    }

    private boolean isRootUnavailable(String output) {
        if (output == null) {
            return true;
        }
        String text = output.toLowerCase(Locale.ROOT);
        return text.contains("su 失败")
                || text.contains("su failed")
                || text.contains("not found")
                || text.contains("inaccessible")
                || text.contains("timeout");
    }

    private boolean isLandscape() {
        return getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
    }

    private boolean isNightMode() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private boolean looksOk(RootShell.Result result) {
        if (result == null || !result.ok) {
            return false;
        }
        String output = result.output.toLowerCase(Locale.ROOT);
        return !output.contains("exception")
                && !output.contains("error")
                && !output.contains("denied")
                && !output.contains("failure")
                && !output.contains("unknown package");
    }

    private String lastLine(String text) {
        if (text == null || text.trim().isEmpty()) {
            return "未知错误";
        }
        String[] parts = text.trim().split("\n");
        String last = parts[parts.length - 1].trim();
        return last.isEmpty() ? "未知错误" : last;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 真正退出时放弃未到点的延时冻结并复位状态，避免下次打开残留转圈
        if (pendingFreezeEntry != null) {
            pendingFreezeEntry.pending = false;
            pendingFreezeEntry = null;
        }
        dismissUndoBar();
        if (refreshAnimation != null) {
            refreshAnimation.cancel();
            refreshAnimation = null;
        }
        btnRefresh.setRotation(0f);
        io.shutdownNow();
        if (shell != null) {
            shell.close();
        }
    }
}
