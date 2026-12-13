package com.reawork.tftpatcher;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.CompletableFuture;

final class LightingEditorDialog extends Dialog {
    interface Actions {
        CompletableFuture<LightingProtocol.Settings> applyBase(LightingProtocol.State setting);
        void openPowerPeak();
    }

    private final int zone;
    private final Actions actions;
    private final TextView[] modes = new TextView[5];
    private final TextView effectHint;
    private final TextView message;
    private final TextView apply;
    private final TextView defaults;
    private final LightingColorPanel colors;
    private final LightingColorPanel secondColors;
    private final LinearLayout strobeFrequency;
    private final TextView strobeFrequencyValue;
    private final UiSlider strobeFrequencySlider;
    private int baseMode;
    private int strobeHz;
    private boolean busy;

    LightingEditorDialog(Context context, int zone, LightingProtocol.State base, Actions actions) {
        super(context);
        this.zone = zone;
        this.actions = actions;
        baseMode = base.mode;
        strobeHz = base.strobeHz;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = AppUi.column(context);
        root.setBackgroundColor(AppUi.BG);
        root.setPadding(dp(22), dp(10), dp(22), dp(12));
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        UiIconView back = new UiIconView(context, "back", AppUi.TEXT);
        back.setContentDescription("返回灯光设置");
        back.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        back.setOnClickListener(v -> { if (!busy) dismiss(); });
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(52)));
        TextView title = AppUi.text(context, LightingProtocol.zoneName(zone), 21, AppUi.TEXT);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(dp(8), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1));
        root.addView(header);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = AppUi.column(context);
        body.setPadding(0, dp(18), 0, dp(12));
        body.addView(AppUi.text(context, "灯效", 13, AppUi.MUTED));
        LinearLayout segments = new LinearLayout(context);
        segments.setPadding(dp(4), dp(4), dp(4), dp(4));
        segments.setBackground(AppUi.shape(context, AppUi.SURFACE, 0, 18));
        String[] labels = {"常亮", "爆闪", "呼吸", "交替", "彩虹"};
        for (int i = 0; i < modes.length; i++) {
            modes[i] = AppUi.button(context, labels[i], false);
            modes[i].setPadding(dp(4), dp(8), dp(4), dp(8));
            modes[i].setTextSize(13);
            modes[i].setSingleLine(true);
            segments.addView(modes[i], new LinearLayout.LayoutParams(0, dp(46), 1));
        }
        LinearLayout.LayoutParams segmentsLp = full(54);
        segmentsLp.topMargin = dp(10);
        body.addView(segments, segmentsLp);
        strobeFrequency = AppUi.column(context);
        LinearLayout frequencyHeader = new LinearLayout(context);
        frequencyHeader.setGravity(Gravity.CENTER_VERTICAL);
        frequencyHeader.addView(AppUi.text(context, "爆闪频率", 13, AppUi.MUTED),
                new LinearLayout.LayoutParams(0, dp(40), 1));
        strobeFrequencyValue = AppUi.text(context, "4 Hz", 18, AppUi.TEXT);
        strobeFrequencyValue.setTypeface(null, Typeface.BOLD);
        frequencyHeader.addView(strobeFrequencyValue);
        strobeFrequency.addView(frequencyHeader);
        strobeFrequencySlider = new UiSlider(context);
        strobeFrequencySlider.setRange(LightingProtocol.MIN_STROBE_HZ, LightingProtocol.MAX_STROBE_HZ);
        strobeFrequencySlider.setOnValueChangedListener(value -> {
            strobeHz = Math.round(value);
            strobeFrequencySlider.setValue(strobeHz);
            refreshStrobeFrequency();
        });
        strobeFrequency.addView(strobeFrequencySlider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        LinearLayout.LayoutParams frequencyLp = full(ViewGroup.LayoutParams.WRAP_CONTENT);
        frequencyLp.topMargin = dp(10);
        body.addView(strobeFrequency, frequencyLp);
        colors = new LightingColorPanel(context, base.rgb(), "颜色1");
        LinearLayout.LayoutParams colorsLp = full(ViewGroup.LayoutParams.WRAP_CONTENT);
        colorsLp.topMargin = dp(24);
        body.addView(colors, colorsLp);
        secondColors = new LightingColorPanel(context, base.secondRgb(), "颜色2");
        LinearLayout.LayoutParams secondColorsLp = full(ViewGroup.LayoutParams.WRAP_CONTENT);
        secondColorsLp.topMargin = dp(18);
        body.addView(secondColors, secondColorsLp);
        for (int i = 0; i < modes.length; i++) {
            final int selected = i;
            modes[i].setOnClickListener(v -> {
                if (busy) return;
                if (selected == LightingProtocol.ALTERNATING) {
                    try {
                        if (colors.selectedColor() == secondColors.selectedColor()) {
                            secondColors.setColor(LightingProtocol.distinctSecondColor(
                                    zone, colors.selectedColor()));
                        }
                    } catch (IllegalArgumentException ignored) { }
                }
                baseMode = selected;
                refreshSelection();
            });
        }
        effectHint = AppUi.text(context, zone == LightingProtocol.RUNNING
                ? "常亮沿用原厂功率变色；动画保持所选颜色。" : "黑色关闭本组灯光。", 11, AppUi.MUTED);
        effectHint.setPadding(0, dp(10), 0, dp(4));
        body.addView(effectHint);
        if (zone == LightingProtocol.RUNNING) {
            LinearLayout rule = new LinearLayout(context);
            rule.setGravity(Gravity.CENTER_VERTICAL);
            rule.setPadding(dp(16), 0, dp(12), 0);
            rule.setBackground(AppUi.shape(context, AppUi.SURFACE, 0, 18));
            rule.addView(AppUi.text(context, "功率触发灯效", 15, AppUi.TEXT), new LinearLayout.LayoutParams(0, dp(58), 1));
            rule.addView(new UiIconView(context, "chevron", AppUi.MUTED), new LinearLayout.LayoutParams(dp(26), dp(26)));
            rule.setOnClickListener(v -> { if (!busy) { dismiss(); actions.openPowerPeak(); } });
            AppMotion.pressFeedback(rule);
            LinearLayout.LayoutParams ruleLp = full(58);
            ruleLp.topMargin = dp(22);
            body.addView(rule, ruleLp);
        }
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        message = AppUi.text(context, "设置仅本次开机有效", 11, AppUi.MUTED);
        message.setGravity(Gravity.CENTER);
        message.setPadding(0, dp(8), 0, dp(12));
        root.addView(message);
        apply = AppUi.button(context, "应用设置", true);
        root.addView(apply, full(52));
        apply.setOnClickListener(v -> { if (!busy) sendBase(); });
        defaults = AppUi.text(context, "恢复默认", 13, AppUi.MUTED);
        defaults.setGravity(Gravity.CENTER);
        root.addView(defaults, full(48));
        AppMotion.pressFeedback(defaults);
        defaults.setOnClickListener(v -> {
            if (busy) return;
            LightingProtocol.State value = LightingProtocol.defaultState(zone);
            baseMode = value.mode;
            strobeHz = value.strobeHz;
            colors.setColor(value.rgb());
            secondColors.setColor(value.secondRgb());
            refreshSelection();
            sendBase();
        });
        setContentView(root);
        setCanceledOnTouchOutside(false);
        refreshSelection();
    }

    @Override public void show() {
        Window window = getWindow();
        if (window != null) window.setWindowAnimations(R.style.AppPageDialogAnimation);
        super.show();
        window = getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            window.setStatusBarColor(AppUi.BG);
            window.setNavigationBarColor(AppUi.BG);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private void refreshSelection() {
        for (int i = 0; i < modes.length; i++) {
            boolean selected = baseMode == i;
            boolean changed = modes[i].isSelected() != selected;
            modes[i].setTextColor(selected ? AppUi.INK : AppUi.MUTED);
            modes[i].setBackground(AppUi.shape(getContext(), selected ? AppUi.ACCENT : AppUi.SURFACE, 0, 14));
            modes[i].setSelected(selected);
            if (changed && modes[i].isLaidOut()) AppMotion.selectionFeedback(modes[i]);
        }
        boolean alternating = baseMode == LightingProtocol.ALTERNATING;
        boolean rainbow = baseMode == LightingProtocol.RAINBOW;
        colors.setLabel(alternating ? "颜色1" : "颜色");
        secondColors.setLabel("颜色2");
        colors.setVisibility(rainbow ? View.GONE : View.VISIBLE);
        secondColors.setVisibility(alternating ? View.VISIBLE : View.GONE);
        strobeFrequency.setVisibility(baseMode == LightingProtocol.STROBE ? View.VISIBLE : View.GONE);
        refreshStrobeFrequency();
        effectHint.setText(rainbow ? "自动循环变色。" : zone == LightingProtocol.RUNNING
                ? "常亮沿用原厂功率变色；动画保持所选颜色。" : "黑色关闭本组灯光。");
    }

    private void sendBase() {
        try {
            int color = colors.selectedColor();
            int secondColor = secondColors.selectedColor();
            if (baseMode == LightingProtocol.ALTERNATING && color == secondColor) {
                secondColor = LightingProtocol.distinctSecondColor(zone, color);
                secondColors.setColor(secondColor);
            }
            setBusy(true);
            actions.applyBase(new LightingProtocol.State(zone, baseMode,
                    Color.red(color), Color.green(color), Color.blue(color),
                    Color.red(secondColor), Color.green(secondColor), Color.blue(secondColor), strobeHz))
                    .whenComplete((settings, error) -> message.post(() -> {
                        setBusy(false);
                        if (error != null) { fail(error); return; }
                        LightingProtocol.State state = settings.state(zone);
                        baseMode = state.mode;
                        strobeHz = state.strobeHz;
                        colors.setColor(state.rgb());
                        secondColors.setColor(state.secondRgb());
                        message.setText("已应用");
                        refreshSelection();
                    }));
        } catch (IllegalArgumentException error) { message.setText(error.getMessage()); }
    }

    private void fail(Throwable error) {
        while (error.getCause() != null) error = error.getCause();
        message.setText("未确认：" + (error.getMessage() == null ? "连接失败" : error.getMessage()));
    }

    private void setBusy(boolean value) {
        busy = value;
        setCancelable(!value);
        colors.setEnabled(!value);
        secondColors.setEnabled(!value);
        strobeFrequencySlider.setEnabled(!value);
        defaults.setEnabled(!value);
        apply.setEnabled(!value);
        apply.setAlpha(value ? .45f : 1f);
        apply.setText(value ? "正在应用…" : "应用设置");
        if (value) message.setText("等待车辆回执");
    }

    private LinearLayout.LayoutParams full(int height) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height < 0 ? height : dp(height));
    }
    private void refreshStrobeFrequency() {
        strobeFrequencyValue.setText(strobeHz + " Hz");
        strobeFrequencySlider.setValue(strobeHz);
    }
    private int dp(float value) { return AppUi.dp(getContext(), value); }
}
