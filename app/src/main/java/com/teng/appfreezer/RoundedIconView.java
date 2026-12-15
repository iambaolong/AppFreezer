package com.teng.appfreezer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.core.content.ContextCompat;

/**
 * 统一把图标裁成抗锯齿超椭圆。
 * 自适应图标手动分层重绘，避免系统自带蒙版先把四角切圆；
 * 旧式图标先按内容外接盒归一化（满幅方图铺满、异形图案缩到安全区并垫底色）再裁形。
 */
public class RoundedIconView extends AppCompatImageView {

    /** 超椭圆指数：2 为椭圆，越大越接近方形（三星图标约为 4 左右） */
    private static final float EXPONENT = 2.4f;
    private static final int STEPS = 720;
    /** 冻结态的不透明度，与遮罩盖层的透明度保持一致。 */
    private static final int DIM_ALPHA = 0x99;

    /** 内容宽高比接近正方形且大面积为实色的图标，视为满幅图标，裁形前铺满整个图标位。 */
    private static final float FULL_BLEED_RATIO = 0.94f;
    private static final float FULL_BLEED_SOLID_RATIO = 0.89f;
    private static final float FULL_BLEED_SCALE = 1.03f;
    /** 异形图标缩到安全区，四周留白避免图案贴边被超椭圆的圆弧切到。 */
    private static final float SAFE_ZONE_SCALE = 0.78f;
    /** 判定“有内容”与“实色”的 alpha 阈值。 */
    private static final int INK_ALPHA = 48;
    private static final int SOLID_ALPHA = 224;

    private final Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG
            | Paint.DITHER_FLAG);
    private final Paint veilPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG
            | Paint.DITHER_FLAG);
    private final Paint scalePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG
            | Paint.DITHER_FLAG);
    private final Path shapePath = new Path();
    private final Path maskPath = new Path();
    private final RectF bounds = new RectF();
    private boolean dimmed;
    private int cachedWidth = -1;
    private int cachedHeight = -1;

    /** 旧式图标归一化后的原件，尺寸变化或换图标时重建。 */
    private Drawable legacySource;
    private int legacySize = -1;
    private Drawable legacyTile;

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

    /** 冻结态：在超椭圆范围内盖一层半透明遮罩，避免出现方形灰块。 */
    public void setDimmed(boolean dimmed) {
        if (this.dimmed != dimmed) {
            this.dimmed = dimmed;
            invalidate();
        }
    }

    /** 采样 |x/a|^n + |y/b|^n = 1 生成超椭圆路径，n 越大越方。 */
    private static void buildShape(Path out, int width, int height) {
        out.reset();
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
                out.moveTo(x, y);
            } else {
                out.lineTo(x, y);
            }
        }
        out.close();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Drawable drawable = getDrawable();
        int width = getWidth();
        int height = getHeight();
        if (drawable == null || width <= 0 || height <= 0) {
            super.onDraw(canvas);
            return;
        }
        if (width != cachedWidth || height != cachedHeight) {
            buildShape(shapePath, width, height);
            cachedWidth = width;
            cachedHeight = height;
        }
        if (drawable instanceof AdaptiveIconDrawable) {
            drawAdaptive(canvas, (AdaptiveIconDrawable) drawable, width, height);
        } else {
            Drawable tile = legacyTile(drawable, Math.max(width, height));
            tile.setBounds(0, 0, width, height);
            tile.draw(canvas);
        }
        if (dimmed) {
            canvas.drawPath(shapePath, veilPaint);
        }
    }

    /** 自适应图标：跳过系统蒙版，背景与前景手动外扩绘制，再用超椭圆挖掉边缘。 */
    private void drawAdaptive(Canvas canvas, AdaptiveIconDrawable icon, int width, int height) {
        int save = canvas.saveLayer(0f, 0f, width, height, null);
        int inset = Math.round(Math.min(width, height)
                * AdaptiveIconDrawable.getExtraInsetFraction());
        drawLayer(canvas, icon.getBackground(), width, height, inset);
        drawLayer(canvas, icon.getForeground(), width, height, inset);
        canvas.drawPath(buildMask(width, height), maskPaint);
        canvas.restoreToCount(save);
    }

    private void drawLayer(Canvas canvas, Drawable layer, int width, int height, int inset) {
        if (layer == null) {
            return;
        }
        layer.setBounds(-inset, -inset, width + inset, height + inset);
        layer.draw(canvas);
    }

    /** 用 EVEN_ODD 取“矩形减去超椭圆”的外围区域，供 DST_OUT 清掉。 */
    private Path buildMask(int width, int height) {
        maskPath.reset();
        maskPath.setFillType(Path.FillType.EVEN_ODD);
        bounds.set(0f, 0f, width, height);
        maskPath.addRect(bounds, Path.Direction.CW);
        maskPath.addPath(shapePath);
        return maskPath;
    }

    /**
     * 旧式图标的归一化：先扫描非透明内容的外接盒，
     * 满幅方图按整个图标位铺满，异形图案缩到安全区并垫一层底色，最后用超椭圆裁形。
     */
    private Drawable legacyTile(Drawable source, int size) {
        if (legacyTile != null && legacySource == source && legacySize == size) {
            return legacyTile;
        }
        Bitmap raw = rasterize(source, size * 2);
        Bitmap tile = buildLegacyTile(raw, size);
        // 完全透明时没有可裁的内容，直接用原图
        legacyTile = tile != null ? new BitmapDrawable(getResources(), tile) : source;
        legacySource = source;
        legacySize = size;
        return legacyTile;
    }

    /** 把 drawable 等比画进 side×side 的位图，供逐像素取内容范围。 */
    private Bitmap rasterize(Drawable source, int side) {
        Bitmap raw = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        int intrinsicWidth = source.getIntrinsicWidth();
        int intrinsicHeight = source.getIntrinsicHeight();
        int srcWidth = intrinsicWidth > 0 ? intrinsicWidth : side;
        int srcHeight = intrinsicHeight > 0 ? intrinsicHeight : side;
        float scale = side / (float) Math.max(srcWidth, srcHeight);
        int width = Math.max(1, Math.round(srcWidth * scale));
        int height = Math.max(1, Math.round(srcHeight * scale));
        Rect origin = source.copyBounds();
        source.setBounds(0, 0, width, height);
        source.draw(new Canvas(raw));
        source.setBounds(origin);
        return raw;
    }

    private Bitmap buildLegacyTile(Bitmap raw, int size) {
        int side = raw.getWidth();
        int[] pixels = new int[side * side];
        raw.getPixels(pixels, 0, side, 0, 0, side, side);
        int left = side;
        int top = side;
        int right = 0;
        int bottom = 0;
        int solid = 0;
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
                int alpha = Color.alpha(pixels[y * side + x]);
                if (alpha < INK_ALPHA) {
                    continue;
                }
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x + 1);
                bottom = Math.max(bottom, y + 1);
                if (alpha >= SOLID_ALPHA) {
                    solid++;
                }
            }
        }
        if (left >= right || top >= bottom) {
            raw.recycle();
            return null;
        }
        int inkWidth = right - left;
        int inkHeight = bottom - top;
        int longest = Math.max(inkWidth, inkHeight);
        int shortest = Math.min(inkWidth, inkHeight);
        boolean fullBleed = shortest >= longest * FULL_BLEED_RATIO
                && solid > inkWidth * inkHeight * FULL_BLEED_SOLID_RATIO;
        float factor = fullBleed
                ? size * FULL_BLEED_SCALE / shortest
                : size * SAFE_ZONE_SCALE / longest;

        Bitmap tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(tile);
        if (!fullBleed) {
            // 异形图案四周是透明的，垫底色后裁形才像一枚完整图标
            canvas.drawColor(ContextCompat.getColor(getContext(), R.color.md_surface_variant));
        }
        float center = size / 2f;
        float halfWidth = inkWidth * factor / 2f;
        float halfHeight = inkHeight * factor / 2f;
        canvas.drawBitmap(raw, new Rect(left, top, right, bottom),
                new RectF(center - halfWidth, center - halfHeight,
                        center + halfWidth, center + halfHeight), scalePaint);
        raw.recycle();

        Bitmap result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        scalePaint.setShader(new BitmapShader(tile, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        Path mask = new Path();
        buildShape(mask, size, size);
        new Canvas(result).drawPath(mask, scalePaint);
        scalePaint.setShader(null);
        tile.recycle();
        return result;
    }
}
