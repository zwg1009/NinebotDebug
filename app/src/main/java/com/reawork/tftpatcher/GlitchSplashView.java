package com.reawork.tftpatcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

final class GlitchSplashView extends View {
    static final long DURATION_MS = 2100L;

    private static final String[] TITLE = {"九", "号", "调", "试"};
    private static final String SLOGAN = "连接 · 调试 · 自定义";
    private static final String CREDIT = "恶世科技";
    private static final int HALO = 0xFF1D2128;
    private static final int RGB_CYAN = 0xFF67A4B7;
    private static final float[] GLITCH_TIMES = {
            0f, 660f, 720f, 790f, 850f, 920f, 1000f, 1040f, 1110f, 1200f, 1300f, 2100f
    };
    private static final float[] GLITCH_INTENSITIES = {
            0f, 0f, .76f, 0f, 0f, 1f, 0f, 0f, .48f, 0f, 0f, 0f
    };
    private static final float[] GLITCH_DIRECTIONS = {
            0f, 0f, 1f, 0f, 0f, -1f, 0f, 0f, .7f, 0f, 0f, 0f
    };
    private static final float RECOVERY_START_MS = 1280f;
    private static final float RECOVERY_END_MS = 1530f;
    private static final float[][] LOGO_TEAR_STRIPS = {
            {0f, .11f, -.13f}, {.14f, .12f, .19f}, {.29f, .09f, -.21f},
            {.41f, .13f, .12f}, {.57f, .08f, -.16f}, {.69f, .14f, .20f},
            {.86f, .08f, -.11f}
    };
    private static final float[][] LOGO_DROPOUTS = {
            {.04f, .20f, .29f, .05f}, {.62f, .36f, .28f, .043f},
            {.18f, .62f, .30f, .075f}, {.72f, .83f, .21f, .034f}
    };

    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint geometry = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint title = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint slogan = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint credit = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint logoPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final ColorMatrixColorFilter redChannel = new ColorMatrixColorFilter(new float[] {
            1.7f, 0, 0, 0, 0,
            0, 0, 0, 0, 0,
            0, 0, 0, 0, 0,
            0, 0, 0, 1, 0
    });
    private final ColorMatrixColorFilter cyanChannel = new ColorMatrixColorFilter(new float[] {
            0, 0, 0, 0, 0,
            0, 1.35f, 0, 0, 0,
            0, 0, 1.55f, 0, 0,
            0, 0, 0, 1, 0
    });
    private final PorterDuffXfermode channelBlend = new PorterDuffXfermode(PorterDuff.Mode.ADD);
    private final Bitmap logo;
    private final RectF logoBounds = new RectF();
    private final RectF logoDestination = new RectF();
    private final Rect logoSource = new Rect();
    private final Rect textBounds = new Rect();
    private final float[] glyphPositions = new float[TITLE.length];

    private float progress;
    private float shortSide;
    private float centerX;
    private float centerY;
    private float stageLeft;
    private float stageRight;
    private float stageTop;
    private float stageBottom;
    private float titleWidth;
    private float titleLeft;
    private float titleTop;
    private float titleBottom;
    private float titleBaseline;
    private float hairline;

    GlitchSplashView(Context context) {
        super(context);
        logo = BitmapFactory.decodeResource(getResources(), R.drawable.app_icon_eye);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        slogan.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        slogan.setTextAlign(Paint.Align.CENTER);
        credit.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        credit.setTextAlign(Paint.Align.CENTER);
        credit.setColor(withAlpha(AppUi.MUTED, 173));
        setContentDescription("九号调试，连接 · 调试 · 自定义，恶世科技");
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    void setProgress(float fraction) {
        float clamped = Math.max(0f, Math.min(1f, fraction));
        if (progress == clamped) return;
        progress = clamped;
        invalidate();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        shortSide = Math.min(width, height);
        if (shortSide <= 0f) return;
        centerX = width * .5f;
        centerY = height * (width > height ? .61f : .55f);
        hairline = Math.max(1f, shortSide * .001f);
        float logoSize = shortSide * .42f;
        float logoBottom = centerY - shortSide * .125f;
        logoBounds.set(centerX - logoSize * .5f, logoBottom - logoSize,
                centerX + logoSize * .5f, logoBottom);
        stageLeft = centerX - shortSide * .44f;
        stageRight = centerX + shortSide * .44f;
        stageTop = centerY - shortSide * .15f;
        stageBottom = centerY + shortSide * .15f;

        background.setShader(new RadialGradient(centerX, (centerY + logoBounds.centerY()) * .5f,
                shortSide * .74f,
                new int[] {HALO, AppUi.BG}, null, Shader.TileMode.CLAMP));

        // Measure the editable glyph layer as a group, so both aspect ratios
        // use identical proportions without stretching the characters.
        title.setTextSize(100f);
        float referenceWidth = 6f * (TITLE.length - 1);
        for (String glyph : TITLE) referenceWidth += title.measureText(glyph);
        float scale = shortSide * .64f / referenceWidth;
        title.setTextSize(100f * scale);
        float gap = 6f * scale;
        titleWidth = 0f;
        for (int i = 0; i < TITLE.length; i++) {
            glyphPositions[i] = titleWidth;
            titleWidth += title.measureText(TITLE[i]);
            if (i < TITLE.length - 1) titleWidth += gap;
        }
        title.getTextBounds("九号调试", 0, TITLE.length, textBounds);
        titleLeft = centerX - titleWidth * .5f;
        titleBaseline = centerY - (textBounds.top + textBounds.bottom) * .5f;
        titleTop = titleBaseline + textBounds.top;
        titleBottom = titleBaseline + textBounds.bottom;
        slogan.setTextSize(shortSide * .033f);
        credit.setTextSize(shortSide * .022f);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (shortSide <= 0f) return;
        float time = progress * DURATION_MS;
        float intensity = keyframe(time, GLITCH_INTENSITIES);
        float direction = keyframe(time, GLITCH_DIRECTIONS);
        drawBackgroundLayer(canvas);
        drawFrameLayer(canvas, intensity);
        drawLogoLayer(canvas, intensity, direction);
        drawRgbLayer(canvas, intensity, direction);
        float jitterX = shortSide * .0021f * direction;
        float jitterY = shortSide * .0008f * intensity;
        drawWordmark(canvas, jitterX, jitterY, AppUi.TEXT, 255);
        drawSignalLayer(canvas, intensity, direction);
        drawRecoveryLayer(canvas, time);
        canvas.drawText(CREDIT, centerX, getHeight() - shortSide * .035f, credit);
    }

    private void drawBackgroundLayer(Canvas canvas) {
        canvas.drawColor(AppUi.BG);
        canvas.drawRect(0f, 0f, getWidth(), getHeight(), background);
        geometry.setStyle(Paint.Style.STROKE);
        geometry.setStrokeWidth(Math.max(1f, hairline * .6f));
        geometry.setColor(0x08F4F6FA);
        float spacing = shortSide / 86f;
        for (float y = spacing * .5f; y < getHeight(); y += spacing) {
            canvas.drawLine(0f, y, getWidth(), y, geometry);
        }
    }

    private void drawFrameLayer(Canvas canvas, float intensity) {
        geometry.setStyle(Paint.Style.STROKE);
        geometry.setStrokeWidth(hairline);
        geometry.setColor(withAlpha(AppUi.MUTED, 56));
        float corner = shortSide * .056f;
        canvas.drawLine(stageLeft, stageTop, stageLeft + corner, stageTop, geometry);
        canvas.drawLine(stageLeft, stageTop, stageLeft, stageTop + corner, geometry);
        canvas.drawLine(stageRight - corner, stageTop, stageRight, stageTop, geometry);
        canvas.drawLine(stageRight, stageTop, stageRight, stageTop + corner, geometry);
        canvas.drawLine(stageLeft, stageBottom - corner, stageLeft, stageBottom, geometry);
        canvas.drawLine(stageLeft, stageBottom, stageLeft + corner, stageBottom, geometry);
        canvas.drawLine(stageRight, stageBottom - corner, stageRight, stageBottom, geometry);
        canvas.drawLine(stageRight - corner, stageBottom, stageRight, stageBottom, geometry);
        geometry.setColor(withAlpha(AppUi.ACCENT, 140 - (int) (65 * intensity)));
        canvas.drawLine(stageLeft, stageTop, stageLeft + corner * .43f, stageTop, geometry);
        canvas.drawLine(stageRight - corner * .43f, stageBottom, stageRight, stageBottom, geometry);
    }

    private void drawLogoLayer(Canvas canvas, float intensity, float direction) {
        if (logo == null) return;
        float dx = shortSide * .009f * direction;
        float dy = -shortSide * .003f * intensity;
        canvas.save();
        canvas.translate(dx, dy);

        geometry.setStyle(Paint.Style.STROKE);
        geometry.setStrokeWidth(hairline);
        geometry.setColor(withAlpha(AppUi.BORDER, 145));
        canvas.drawRect(logoBounds, geometry);
        if (intensity <= .001f) {
            canvas.drawBitmap(logo, null, logoBounds, logoPaint);
            canvas.restore();
            return;
        }

        drawLogoRgb(canvas, intensity);
        drawLogoTears(canvas, intensity, direction);
        drawLogoDropouts(canvas, intensity);
        canvas.restore();
    }

    private void drawLogoRgb(Canvas canvas, float intensity) {
        float shift = shortSide * .035f * intensity;
        int layer = canvas.saveLayer(logoBounds.left - shift, logoBounds.top,
                logoBounds.right + shift, logoBounds.bottom, null);
        logoPaint.setAlpha(255 - (int) (132 * intensity));
        canvas.drawBitmap(logo, null, logoBounds, logoPaint);

        logoPaint.setXfermode(channelBlend);
        logoPaint.setAlpha((int) (220 * intensity));
        drawLogoChannel(canvas, redChannel, -shift);
        drawLogoChannel(canvas, cyanChannel, shift);
        logoPaint.setColorFilter(null);
        logoPaint.setXfermode(null);
        logoPaint.setAlpha(255);
        canvas.restoreToCount(layer);
    }

    private void drawLogoChannel(Canvas canvas, ColorMatrixColorFilter filter, float offset) {
        logoDestination.set(logoBounds);
        logoDestination.offset(offset, 0f);
        logoPaint.setColorFilter(filter);
        canvas.drawBitmap(logo, null, logoDestination, logoPaint);
    }

    private void drawLogoTears(Canvas canvas, float intensity, float direction) {
        float size = logoBounds.width();
        float sign = direction < 0f ? -1f : 1f;
        for (float[] strip : LOGO_TEAR_STRIPS) {
            float top = logoBounds.top + size * strip[0];
            float bottom = top + size * strip[1];
            float shift = size * strip[2] * intensity * sign;
            geometry.setStyle(Paint.Style.FILL);
            geometry.setColor(withAlpha(0xFF000000, (int) (225 * intensity)));
            canvas.drawRect(logoBounds.left, top, logoBounds.right, bottom, geometry);

            logoSource.set(0, Math.round(strip[0] * logo.getHeight()), logo.getWidth(),
                    Math.round((strip[0] + strip[1]) * logo.getHeight()));
            logoDestination.set(logoBounds.left + shift, top,
                    logoBounds.right + shift, bottom);
            logoPaint.setAlpha((int) (255 * intensity));
            canvas.drawBitmap(logo, logoSource, logoDestination, logoPaint);
            geometry.setColor(withAlpha(strip[2] < 0 ? AppUi.ACCENT : RGB_CYAN,
                    (int) (150 * intensity)));
            canvas.drawRect(logoDestination.left, bottom - hairline,
                    logoDestination.right, bottom, geometry);
        }
        logoPaint.setAlpha(255);
    }

    private void drawLogoDropouts(Canvas canvas, float intensity) {
        float size = logoBounds.width();
        geometry.setStyle(Paint.Style.FILL);
        for (int i = 0; i < LOGO_DROPOUTS.length; i++) {
            float[] dropout = LOGO_DROPOUTS[i];
            float left = logoBounds.left + dropout[0] * size;
            float top = logoBounds.top + dropout[1] * size;
            float right = left + dropout[2] * size;
            float bottom = top + dropout[3] * size;
            geometry.setColor(withAlpha(0xFF000000, (int) (235 * intensity)));
            canvas.drawRect(left, top, right, bottom, geometry);
            geometry.setColor(withAlpha(i % 2 == 0 ? AppUi.ACCENT : RGB_CYAN,
                    (int) (185 * intensity)));
            canvas.drawRect(left, bottom - hairline * 2f,
                    left + (right - left) * .4f, bottom, geometry);
        }
    }

    private void drawWordmark(Canvas canvas, float dx, float dy, int color, int alpha) {
        title.setColor(withAlpha(color, alpha));
        for (int i = 0; i < TITLE.length; i++) {
            canvas.drawText(TITLE[i], titleLeft + glyphPositions[i] + dx,
                    titleBaseline + dy, title);
        }
    }

    private void drawRgbLayer(Canvas canvas, float intensity, float direction) {
        if (intensity <= .001f) return;
        float split = shortSide * .009f * intensity;
        drawWordmark(canvas, -split, hairline * direction, AppUi.ACCENT,
                (int) (110 * intensity));
        drawWordmark(canvas, split, -hairline * direction, RGB_CYAN,
                (int) (100 * intensity));
    }

    private void drawSignalLayer(Canvas canvas, float intensity, float direction) {
        if (intensity <= .001f) return;
        float textHeight = titleBottom - titleTop;
        float displacement = shortSide * .012f * direction;
        drawTornSlice(canvas, titleTop + textHeight * .28f, textHeight * .055f,
                displacement, intensity);
        drawTornSlice(canvas, titleTop + textHeight * .69f, textHeight * .035f,
                -displacement * .62f, intensity * .8f);

        // Pixel fragments and scan bars stay close to the wordmark. Their
        // opacity and length decay with the glitch envelope, leaving the
        // lettering and the surrounding screen readable.
        geometry.setStyle(Paint.Style.FILL);
        geometry.setColor(withAlpha(AppUi.ACCENT, (int) (120 * intensity)));
        float blockX = titleLeft - shortSide * .029f;
        float blockY = titleTop + textHeight * .3f;
        canvas.drawRect(blockX, blockY, blockX + shortSide * .023f,
                blockY + Math.max(hairline, shortSide * .004f), geometry);
        geometry.setColor(withAlpha(RGB_CYAN, (int) (100 * intensity)));
        blockX = titleLeft + titleWidth + shortSide * .006f;
        blockY = titleTop + textHeight * .7f;
        canvas.drawRect(blockX, blockY, blockX + shortSide * .027f,
                blockY + Math.max(hairline, shortSide * .004f), geometry);
        geometry.setColor(withAlpha(AppUi.MUTED, (int) (45 * intensity)));
        float lineY = centerY + shortSide * .085f;
        canvas.drawRect(stageLeft + shortSide * .09f, lineY,
                centerX - shortSide * .11f, lineY + hairline, geometry);
        canvas.drawRect(centerX + shortSide * .16f, lineY,
                stageRight - shortSide * .09f, lineY + hairline, geometry);
    }

    private void drawTornSlice(Canvas canvas, float top, float height,
                               float displacement, float intensity) {
        float bottom = top + Math.max(hairline, height);
        canvas.save();
        canvas.clipRect(titleLeft - shortSide * .025f, top,
                titleLeft + titleWidth + shortSide * .025f, bottom);
        geometry.setStyle(Paint.Style.FILL);
        geometry.setColor(withAlpha(AppUi.BG, (int) (105 * intensity)));
        canvas.drawRect(titleLeft, top, titleLeft + titleWidth, bottom, geometry);
        drawWordmark(canvas, displacement, 0f, AppUi.TEXT, (int) (134 * intensity));
        canvas.restore();
    }

    private void drawRecoveryLayer(Canvas canvas, float time) {
        float reveal = smoothStep((time - RECOVERY_START_MS)
                / (RECOVERY_END_MS - RECOVERY_START_MS));
        if (reveal <= 0f) return;
        slogan.setColor(withAlpha(AppUi.MUTED, (int) (255 * reveal)));
        canvas.drawText(SLOGAN, centerX, centerY + shortSide * .135f, slogan);

        float width = shortSide * .27f;
        float left = centerX - width * .5f;
        float right = centerX + width * .5f;
        float y = centerY + shortSide * .19f;
        float height = Math.max(2f, shortSide * .003f);
        geometry.setStyle(Paint.Style.FILL);
        geometry.setColor(withAlpha(AppUi.BORDER, (int) (210 * reveal)));
        canvas.drawRoundRect(left, y, right, y + height, height * .5f,
                height * .5f, geometry);
        float fill = smoothStep((time - RECOVERY_START_MS) / (DURATION_MS - RECOVERY_START_MS));
        float endpoint = left + width * fill;
        if (endpoint <= left) return;
        geometry.setShader(new LinearGradient(left, y, right, y,
                withAlpha(0xFFB23543, (int) (255 * reveal)),
                withAlpha(AppUi.ACCENT, (int) (255 * reveal)), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(left, y, endpoint, y + height, height * .5f,
                height * .5f, geometry);
        geometry.setShader(null);
    }

    private static float keyframe(float time, float[] values) {
        for (int i = 1; i < GLITCH_TIMES.length; i++) {
            if (time <= GLITCH_TIMES[i]) {
                float blend = smoothStep((time - GLITCH_TIMES[i - 1])
                        / (GLITCH_TIMES[i] - GLITCH_TIMES[i - 1]));
                return values[i - 1] + (values[i] - values[i - 1]) * blend;
            }
        }
        return values[values.length - 1];
    }

    private static float smoothStep(float value) {
        float x = Math.max(0f, Math.min(1f, value));
        return x * x * (3f - 2f * x);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }
}
