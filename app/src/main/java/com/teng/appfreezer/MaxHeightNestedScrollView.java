package com.teng.appfreezer;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

/** 限制最大高度的滚动容器，保证底部操作按钮始终可见。 */
public class MaxHeightNestedScrollView extends NestedScrollView {

    /** 上限比例：每次测量按当前屏幕高度实时计算，旋转屏幕后也能自适应。 */
    private static final float MAX_RATIO = 0.42f;

    public MaxHeightNestedScrollView(@NonNull Context context) {
        this(context, null);
    }

    public MaxHeightNestedScrollView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * MAX_RATIO);
        if (getMeasuredHeight() > maxHeight) {
            setMeasuredDimension(getMeasuredWidth(), maxHeight);
        }
    }
}
