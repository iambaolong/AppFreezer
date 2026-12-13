package com.teng.appfreezer;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 新建冻结配方：命名 + 搜索 + 勾选应用，界面与主页保持同一套设计。 */
public class RecipeEditActivity extends AppCompatActivity implements PickAppAdapter.Listener {

    private static final String EXTRA_EDIT = "edit";
    private static final String EXTRA_NAME = "name";
    private static final String EXTRA_PACKAGES = "packages";

    private static final String KEY_NAME = "state_name";
    private static final String KEY_QUERY = "state_query";
    private static final String KEY_SELECTED = "state_selected";
    private static final String KEY_SYSTEM = "state_system";

    private final List<AppEntry> all = new ArrayList<>();
    private final List<AppEntry> shown = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private final Collator collator = Collator.getInstance(Locale.CHINA);

    private PickAppAdapter adapter;
    private TextInputEditText nameInput;
    private EditText search;
    private TextView selectedCount;
    private MaterialButton btnSystem;
    private boolean showSystem;
    private boolean editing;
    private String originalName;

    /** 打开新建/编辑配方的页面；recipe 为 null 表示新建。 */
    public static Intent createIntent(Context context, Recipe recipe) {
        Intent intent = new Intent(context, RecipeEditActivity.class);
        if (recipe != null) {
            intent.putExtra(EXTRA_EDIT, true);
            intent.putExtra(EXTRA_NAME, recipe.name);
            intent.putStringArrayListExtra(EXTRA_PACKAGES, new ArrayList<>(recipe.packages));
        }
        return intent;
    }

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
        setContentView(R.layout.activity_recipe_edit);

        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!night);
        controller.setAppearanceLightNavigationBars(!night);

        final View rootView = findViewById(R.id.root);
        // 底部内边距加在内容区上，让米白表面色延伸到导航条后面，避免导航条露出页面底色
        final View content = findViewById(R.id.editContent);
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            // 横屏时状态栏/挖孔只出现在单侧，左右取相同值，内容才能保持在屏幕视觉中心
            int side = Math.max(bars.left, bars.right);
            v.setPadding(side, bars.top, side, 0);
            content.setPadding(content.getPaddingLeft(), content.getPaddingTop(),
                    content.getPaddingRight(), bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        nameInput = findViewById(R.id.name);
        search = findViewById(R.id.search);
        selectedCount = findViewById(R.id.selectedCount);
        btnSystem = findViewById(R.id.btnSystem);
        RecyclerView list = findViewById(R.id.list);

        editing = getIntent().getBooleanExtra(EXTRA_EDIT, false);
        originalName = getIntent().getStringExtra(EXTRA_NAME);
        if (editing) {
            ((TextView) findViewById(R.id.title)).setText(R.string.recipe_edit_title_edit);
            ArrayList<String> packages = getIntent().getStringArrayListExtra(EXTRA_PACKAGES);
            if (packages != null) {
                selected.addAll(packages);
            }
            if (originalName != null) {
                nameInput.setText(originalName);
                nameInput.setSelection(originalName.length());
            }
        }

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.save).setOnClickListener(v -> save());
        // 横屏键盘几乎占满下半屏，内联输入框放不下，改为点击弹出输入对话框。
        // 不在这里判断方向：Activity 声明了 configChanges，旋转不会重建，方向要在点击时实时判断。
        nameInput.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_UP && isLandscape()) {
                showNameDialog();
                return true;
            }
            return false;
        });
        findViewById(R.id.nameLayout).setOnClickListener(v -> {
            if (isLandscape()) {
                showNameDialog();
            }
        });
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
        btnSystem.setOnClickListener(v -> {
            showSystem = !showSystem;
            styleSystemButton();
            applyFilter();
        });
        styleSystemButton();

        // 旋转会重建界面，恢复用户已经输入/勾选的内容
        if (savedInstanceState != null) {
            String name = savedInstanceState.getString(KEY_NAME, "");
            nameInput.setText(name);
            nameInput.setSelection(name.length());
            String query = savedInstanceState.getString(KEY_QUERY, "");
            search.setText(query);
            search.setSelection(query.length());
            ArrayList<String> saved = savedInstanceState.getStringArrayList(KEY_SELECTED);
            if (saved != null) {
                selected.clear();
                selected.addAll(saved);
            }
            showSystem = savedInstanceState.getBoolean(KEY_SYSTEM, false);
            styleSystemButton();
        }

        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new PickAppAdapter(selected, this);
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

        loadApps();
        applyFilter();
        updateCount();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_NAME, nameInput.getText() == null
                ? "" : nameInput.getText().toString());
        outState.putString(KEY_QUERY, search.getText() == null
                ? "" : search.getText().toString());
        outState.putStringArrayList(KEY_SELECTED, new ArrayList<>(selected));
        outState.putBoolean(KEY_SYSTEM, showSystem);
    }

    private void loadApps() {
        List<AppEntry> cached = MainActivity.getCachedApps();
        if (cached != null && !cached.isEmpty()) {
            all.addAll(cached);
        } else {
            PackageManager pm = getPackageManager();
            for (ApplicationInfo ai : pm.getInstalledApplications(
                    PackageManager.MATCH_DISABLED_COMPONENTS)) {
                if (getPackageName().equals(ai.packageName)) {
                    continue;
                }
                all.add(new AppEntry(String.valueOf(ai.loadLabel(pm)), ai.packageName,
                        ai.loadIcon(pm), (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0, false));
            }
        }
        all.sort((a, b) -> collator.compare(a.label, b.label));
    }

    private void applyFilter() {
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (AppEntry entry : all) {
            if (!showSystem && entry.system) {
                continue;
            }
            if (!query.isEmpty() && !entry.searchKey.contains(query)) {
                continue;
            }
            shown.add(entry);
        }
        adapter.submit(shown);
    }

    private void styleSystemButton() {
        btnSystem.setBackgroundTintList(ColorStateList.valueOf(
                getColor(showSystem ? R.color.md_primary : R.color.md_surface_variant)));
        btnSystem.setIconTint(ColorStateList.valueOf(
                getColor(showSystem ? R.color.md_on_primary : R.color.md_on_surface_variant)));
    }

    private void updateCount() {
        selectedCount.setText(getString(R.string.recipe_selected, selected.size()));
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

    private boolean isLandscape() {
        return getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
    }

    /** 横屏下的名称输入对话框：浮在键盘上方，不会被遮挡。 */
    private void showNameDialog() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(R.string.recipe_name_label);
        input.setTextColor(getColor(R.color.md_on_surface));
        // 禁止输入法进入全屏输入模式，否则横屏会盖住整个对话框
        input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        CharSequence current = nameInput.getText();
        input.setText(current);
        input.setSelection(current == null ? 0 : current.length());

        FrameLayout wrap = new FrameLayout(this);
        int pad = dp(24);
        wrap.setPadding(pad, 0, pad, 0);
        wrap.addView(input, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.recipe_name_label)
                .setView(wrap)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    String value = input.getText().toString();
                    nameInput.setText(value);
                    nameInput.setSelection(value.length());
                })
                .create();
        placeAboveKeyboard(dialog);
        dialog.show();
    }

    /** 横屏键盘占满下半屏：整体上移对话框，保证输入框和按钮完整可见（不压缩内容）。 */
    private void placeAboveKeyboard(AlertDialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        }
    }

    /** 横屏下的搜索输入对话框：边输入边过滤列表，取消则还原。 */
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
        placeAboveKeyboard(dialog);
        dialog.show();
    }

    private void save() {
        String name = nameInput.getText() == null ? "" : nameInput.getText().toString().trim();
        if (name.isEmpty()) {
            toast(getString(R.string.recipe_need_name));
            return;
        }
        if (selected.isEmpty()) {
            toast(getString(R.string.recipe_need_apps));
            return;
        }
        List<Recipe> recipes = RecipeStore.load(this);
        Recipe updated = new Recipe(name, new ArrayList<>(selected));
        boolean replaced = false;
        if (editing && originalName != null) {
            for (int i = 0; i < recipes.size(); i++) {
                if (recipes.get(i).name.equals(originalName)) {
                    recipes.set(i, updated);
                    replaced = true;
                    break;
                }
            }
        }
        if (!replaced) {
            recipes.add(updated);
        }
        RecipeStore.save(this, recipes);
        setResult(RESULT_OK);
        finish();
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void onSelectionChanged(int count) {
        updateCount();
    }
}
