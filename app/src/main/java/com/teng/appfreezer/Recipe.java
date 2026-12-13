package com.teng.appfreezer;

import java.util.ArrayList;
import java.util.List;

/** 冻结配方：一组应用，可一键冻结/解冻。 */
public class Recipe {

    public final String name;
    public final List<String> packages;

    public Recipe(String name, List<String> packages) {
        this.name = name;
        this.packages = new ArrayList<>(packages);
    }
}
