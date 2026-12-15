package com.teng.appfreezer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.core.content.ContextCompat;

/** 自适应图标绘制时用抗锯齿超椭圆遮罩裁剪，避免 clipPath 导致的硬边；非自适应图标原样绘制。 */
public class RoundedIconView extends AppCompatImageView {

    /** 超椭圆指数：2 为椭圆，越大越接近方形（三星图标约为 4 左右） */
    private static final float EXPONENT = 2.4f;
    private static final int STEPS = 720;
    /** 冻结态的不透明度，与遮罩盖层的透明度保持一致。 */
    private static final int DIM_ALPHA = 0x99;

    private final Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG
            | Paint.DITHER_FLAG);
    private final Paint veilPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG
            | Paint.DITHER_FLAG);
    private final Path shapePath = new Path();
    private final Path maskPath = new Path();
    private final RectF bounds = new RectF();
    private boolean dimmed;
    private int cachedWidth = -1;
    private int cachedHeight = -1;

    public RoundedIconView(@NonNull Context context) {
        this(context, null);
    }

    public RoundedIconView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        // 软件层由 Skia 绘制路径，圆角边缘抗锯齿更细腻
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        maskPaint.setColor(Color.BLACK);
        maskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        veilPaint.setColor(ContextCompat.getColor(context, R.color.md_surface));
        veilPaint.setAlpha(DIM_ALPHA);
    }

    /** 冻结态：自适应图标在遮罩范围内盖一层半透明遮罩，非自适应图标整体降透明度。 */
    public void setDimmed(boolean dimmed) {
        if (this.dimmed != dimmed) {
            this.dimmed = dimmed;
            invalidate();
        }
    }

    /** 采样 |x/a|^n + |y/b|^n = 1 生成超椭圆路径，n 越大越方。 */
    private void buildShape(int width, int height) {
        shapePath.reset();
        float cx = width / 2f;
        float cy = height / 2f;
        float power = 2f / EXPONENT;
        for (int i = 0; i <= STEPS; i++) {
            double t = Math.PI * 2 * i / STEPS;
            double cos = Math.cos(t);
            double sin = Math.sin(t);
            float x = cx + cx * (float) Math.signum(cos) * (float) Math.pow(Math.abs(cos), power);
            float y = cy + cy * (float) Math.signum(sin) * (float) Math.pow(Math.abs(sin), power);
            if (i == 0) {
                shapePath.moveTo(x, y);
            } else {
                shapePath.lineTo(x, y);
            }
        }
        shapePath.close();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        // 非自适应图标自带外形（方形、圆形或带透明边），再套超椭圆会把图案切坏
        if (!(getDrawable() instanceof AdaptiveIconDrawable)) {
            if (dimmed) {
                int dimSave = canvas.saveLayerAlpha(0f, 0f, getWidth(), getHeight(), DIM_ALPHA);
                super.onDraw(canvas);
                canvas.restoreToCount(dimSave);
            } else {
                super.onDraw(canvas);
            }
            return;
        }
        int save = canvas.saveLayer(0f, 0f, getWidth(), getHeight(), null);
        super.onDraw(canvas);
        if (getWidth() != cachedWidth || getHeight() != cachedHeight) {
            buildShape(getWidth(), getHeight());
            cachedWidth = getWidth();
            cachedHeight = getHeight();
        }
        bounds.set(0f, 0f, getWidth(), getHeight());
        // 用 EVEN_ODD 取“矩形减去超椭圆”的外围区域，再用 DST_OUT 清掉
        maskPath.reset();
        maskPath.setFillType(Path.FillType.EVEN_ODD);
        maskPath.addRect(bounds, Path.Direction.CW);
        maskPath.addPath(shapePath);
        canvas.drawPath(maskPath, maskPaint);
        if (dimmed) {
            maskPath.reset();
            maskPath.setFillType(Path.FillType.WINDING);
            maskPath.addPath(shapePath);
            canvas.drawPath(maskPath, veilPaint);
        }
        canvas.restoreToCount(save);
    }
}
