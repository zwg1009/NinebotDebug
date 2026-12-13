package com.reawork.tftpatcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** App-drawn HSV editor; no platform color dialog, radio controls or sliders. */
final class LightingColorPanel extends LinearLayout {
    private final ColorField field;
    private final TextView preview;
    private final TextView heading;
    private final EditText hex;
    private final TextView error;
    private boolean updating;

    LightingColorPanel(Context context, int initialColor) {
        this(context, initialColor, "颜色");
    }

    LightingColorPanel(Context context, int initialColor, String label) {
        super(context);
        setOrientation(VERTICAL);
        heading = AppUi.text(context, label, 13, AppUi.MUTED);
        addView(heading);
        preview = new TextView(context);
        preview.setGravity(Gravity.CENTER);
        preview.setTextSize(12);
        preview.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout inputRow = new LinearLayout(context);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.addView(preview, new LayoutParams(dp(52), dp(52)));
        TextView hash = new TextView(context);
        hash.setText("#");
        hash.setTextColor(AppUi.MUTED);
        hash.setTextSize(18);
        hash.setPadding(dp(12), 0, dp(8), 0);
        inputRow.addView(hash);
        hex = new EditText(context);
        hex.setSingleLine(true);
        hex.setTextColor(AppUi.TEXT);
        hex.setTextSize(16);
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        hex.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        hex.setPadding(dp(12), dp(8), dp(12), dp(8));
        hex.setBackground(AppUi.shape(context, AppUi.SURFACE, 0, 16));
        hex.setTypeface(android.graphics.Typeface.MONOSPACE);
        hex.setBackgroundTintList(null);
        hex.setSelectAllOnFocus(true);
        hex.setContentDescription("6 位 RGB 十六进制颜色");
        inputRow.addView(hex, new LayoutParams(0, dp(52), 1));
        field = new ColorField(context);
        LayoutParams fieldParams = new LayoutParams(LayoutParams.MATCH_PARENT, dp(238));
        fieldParams.topMargin = dp(12);
        addView(field, fieldParams);
        LayoutParams inputParams = new LayoutParams(LayoutParams.MATCH_PARENT, dp(52));
        inputParams.topMargin = dp(8);
        addView(inputRow, inputParams);
        error = AppUi.text(context, "", 11, 0xFFFF9E9E);
        error.setVisibility(GONE);
        error.setPadding(0, dp(6), 0, 0);
        addView(error);
        int[] colors = {0xFFFF69B4, 0xFFFF303D, 0xFFFFD740, 0xFF39E998,
                0xFF27B8FF, 0xFF9C66FF, 0xFFFFFFFF, 0xFF000000};
        for (int row = 0; row < 2; row++) {
            LinearLayout swatches = new LinearLayout(context);
            swatches.setPadding(0, dp(12), 0, 0);
            for (int column = 0; column < 4; column++) {
                final int color = colors[row * 4 + column];
                TextView swatch = new TextView(context);
                swatch.setBackground(background(color, AppUi.BORDER, dp(14)));
                swatch.setContentDescription(String.format(Locale.US, "选择 #%06X", color & 0xFFFFFF));
                LayoutParams lp = new LayoutParams(0, dp(48), 1);
                lp.setMarginEnd(column == 3 ? 0 : dp(6));
                swatches.addView(swatch, lp);
                AppMotion.pressFeedback(swatch);
                swatch.setOnClickListener(v -> setColor(color));
            }
            addView(swatches);
        }
        field.listener = this::updateText;
        hex.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!updating && s.toString().matches("[0-9a-fA-F]{6}")) {
                    int color = 0xFF000000 | Integer.parseInt(s.toString(), 16);
                    field.setColor(color);
                    renderPreview(color);
                    error.setVisibility(GONE);
                }
            }
            public void afterTextChanged(Editable s) { }
        });
        setColor(initialColor);
    }

    void setColor(int color) {
        field.setColor(color);
        updateText(color);
    }

    void setLabel(String label) {
        heading.setText(label);
    }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (field != null) field.setEnabled(enabled);
        if (hex != null) hex.setEnabled(enabled);
        for (int row = 0; row < getChildCount(); row++) {
            android.view.View child = getChildAt(row);
            child.setEnabled(enabled);
            if (child instanceof LinearLayout) {
                LinearLayout line = (LinearLayout) child;
                for (int column = 0; column < line.getChildCount(); column++) {
                    line.getChildAt(column).setEnabled(enabled);
                }
            }
        }
        setAlpha(enabled ? 1f : .55f);
    }

    int selectedColor() {
        String value = hex.getText().toString();
        if (!value.matches("[0-9a-fA-F]{6}")) {
            error.setText("请输入 6 位 RGB 色值");
            error.setVisibility(VISIBLE);
            throw new IllegalArgumentException("请输入 6 位 RGB 色值");
        }
        return 0xFF000000 | Integer.parseInt(value, 16);
    }

    private void updateText(int color) {
        updating = true;
        hex.setText(String.format(Locale.US, "%06X", color & 0xFFFFFF));
        updating = false;
        error.setVisibility(GONE);
        renderPreview(color);
    }

    private void renderPreview(int color) {
        preview.setBackground(background(color, AppUi.BORDER, dp(16)));
        double luma = .2126 * Color.red(color) + .7152 * Color.green(color) + .0722 * Color.blue(color);
        preview.setTextColor(luma > 145 ? 0xFF111722 : Color.WHITE);
        preview.setText("");
        preview.setContentDescription(String.format(Locale.US, "当前颜色 #%06X，RGB %d / %d / %d",
                color & 0xFFFFFF, Color.red(color), Color.green(color), Color.blue(color)));
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    static GradientDrawable background(int color, int border, float radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(radius);
        result.setStroke(1, border);
        return result;
    }

    private static final class ColorField extends View {
        interface Listener { void color(int color); }
        Listener listener;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] hsv = {335, .59f, 1};
        private final RectF square = new RectF();
        private final RectF hueBar = new RectF();
        private int dragTarget;

        ColorField(Context context) {
            super(context);
            setContentDescription("自绘颜色面板；上方选明暗与饱和度，下方选色相");
        }

        void setColor(int color) {
            Color.colorToHSV(color, hsv);
            invalidate();
        }

        private float dp(float x) { return x * getResources().getDisplayMetrics().density; }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float pad = dp(8);
            square.set(pad, pad, getWidth() - pad, getHeight() - dp(58));
            hueBar.set(pad, getHeight() - dp(34), getWidth() - pad, getHeight() - dp(12));
            int fullHue = Color.HSVToColor(new float[]{hsv[0], 1, 1});
            paint.setShader(new LinearGradient(square.left, 0, square.right, 0,
                    Color.WHITE, fullHue, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(square, dp(16), dp(16), paint);
            paint.setShader(new LinearGradient(0, square.top, 0, square.bottom,
                    Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(square, dp(16), dp(16), paint);
            paint.setShader(new LinearGradient(hueBar.left, 0, hueBar.right, 0,
                    new int[]{Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE,
                            Color.MAGENTA, Color.RED}, null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(hueBar, dp(10), dp(10), paint);
            paint.setShader(null);
            marker(canvas, square.left + hsv[1] * square.width(), square.bottom - hsv[2] * square.height());
            marker(canvas, hueBar.left + hsv[0] / 360f * hueBar.width(), hueBar.centerY());
        }

        private void marker(Canvas canvas, float x, float y) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(4));
            paint.setColor(AppUi.BG);
            canvas.drawCircle(x, y, dp(7), paint);
            paint.setStrokeWidth(dp(2));
            paint.setColor(Color.WHITE);
            canvas.drawCircle(x, y, dp(7), paint);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!isEnabled()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                dragTarget = event.getY() > square.bottom + dp(8) ? 2 : 1;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE
                    || action == MotionEvent.ACTION_UP) {
                if (dragTarget == 2) {
                    hsv[0] = unit((event.getX() - hueBar.left) / Math.max(1, hueBar.width())) * 359.999f;
                } else {
                    hsv[1] = unit((event.getX() - square.left) / Math.max(1, square.width()));
                    hsv[2] = 1 - unit((event.getY() - square.top) / Math.max(1, square.height()));
                }
                invalidate();
                if (listener != null) listener.color(Color.HSVToColor(hsv));
                if (action == MotionEvent.ACTION_UP) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                    performClick();
                }
                return true;
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            }
            return false;
        }

        @Override public boolean performClick() { super.performClick(); return true; }
        private float unit(float x) { return Math.max(0, Math.min(1, x)); }
    }
}
