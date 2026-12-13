package com.teng.appfreezer;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 配方的本地存储（SharedPreferences + JSON）。 */
public final class RecipeStore {

    private static final String PREF = "app_freezer";
    private static final String KEY = "recipes";

    private RecipeStore() {
    }

    public static List<Recipe> load(Context context) {
        List<Recipe> recipes = new ArrayList<>();
        String raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getString(KEY, "");
        if (raw == null || raw.isEmpty()) {
            return recipes;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) {
                    continue;
                }
                JSONArray packageArray = object.optJSONArray("packages");
                List<String> packages = new ArrayList<>();
                if (packageArray != null) {
                    for (int j = 0; j < packageArray.length(); j++) {
                        packages.add(packageArray.optString(j));
                    }
                }
                recipes.add(new Recipe(object.optString("name"), packages));
            }
        } catch (JSONException ignored) {
            // 数据损坏时返回已解析部分
        }
        return recipes;
    }

    public static void save(Context context, List<Recipe> recipes) {
        JSONArray array = new JSONArray();
        for (Recipe recipe : recipes) {
            JSONObject object = new JSONObject();
            try {
                object.put("name", recipe.name);
                JSONArray packages = new JSONArray();
                for (String pkg : recipe.packages) {
                    packages.put(pkg);
                }
                object.put("packages", packages);
            } catch (JSONException ignored) {
            }
            array.put(object);
        }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putString(KEY, array.toString()).apply();
    }
}
