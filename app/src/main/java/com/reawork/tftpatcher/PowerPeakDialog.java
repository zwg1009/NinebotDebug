package com.reawork.tftpatcher;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

final class PowerPeakDialog extends Dialog {
    interface Actions {
        CompletableFuture<PowerPeakProtocol.Snapshot> read();
        CompletableFuture<PowerPeakProtocol.Snapshot> apply(PowerPeakProtocol.Settings value);
        CompletableFuture<PowerPeakProtocol.Snapshot> clearPeak();
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Actions actions;
    private final PowerDiagnosticPoller<PowerPeakProtocol.Snapshot> poller;
    private final TextView percent, readout, state, message, toggle, enabledChoice, threshold;
    private final TextView[] modeChoices = new TextView[5];
    private final UiSlider thresholdSlider;
    private final UiSlider strobeFrequencySlider;
    private final TextView strobeFrequencyValue;
    private final LinearLayout strobeFrequency;
    private final LightingColorPanel leftColors, rightColors;
    private final List<TextView> controls = new ArrayList<>();
    private boolean busy, dismissed, connected = true;
    private boolean editedEnabled;
    private int editedThreshold;
    private int editedMode;
    private int editedStrobeHz;
    private long lastResponse;

    private final Runnable ageRefresh = new Runnable() {
        @Override public void run() {
            if (dismissed) return;
            if (poller.isRunning() && lastResponse != 0 && SystemClock.elapsedRealtime() - lastResponse > 2500) {
                percent.setText("—");
                state.setText("等待更新");
            }
            handler.postDelayed(this, 250);
        }
    };

    PowerPeakDialog(Context context, PowerPeakProtocol.Snapshot initial, Actions actions) {
        super(context);
        this.actions = actions;
        editedEnabled = initial.settings.enabled;
        editedThreshold = initial.settings.thresholdPercent;
        editedMode = initial.settings.mode;
        editedStrobeHz = initial.settings.strobeHz;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = AppUi.column(context);
        root.setBackgroundColor(AppUi.BG);
        root.setPadding(dp(22), dp(10), dp(22), dp(18));
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        UiIconView back = new UiIconView(context, "back", AppUi.TEXT);
        back.setContentDescription("返回灯光设置");
        back.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        back.setOnClickListener(v -> dismiss());
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(52)));
        TextView title = AppUi.text(context, "功率动画", 21, AppUi.TEXT);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(dp(8), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1));
        root.addView(header);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = AppUi.column(context);
        body.setPadding(0, dp(18), 0, dp(16));
        LinearLayout live = AppUi.column(context);
        live.setPadding(dp(20), dp(20), dp(20), dp(18));
        live.setBackground(AppUi.shape(context, AppUi.SURFACE, 0, 22));
        live.addView(AppUi.text(context, "当前 / 本次峰值", 12, AppUi.MUTED));
        percent = AppUi.text(context, "—", 44, AppUi.ACCENT);
        percent.setTypeface(null, Typeface.BOLD);
        percent.setPadding(0, dp(6), 0, dp(5));
        live.addView(percent);
        state = AppUi.text(context, "", 12, AppUi.TEXT);
        live.addView(state);
        readout = AppUi.text(context, "", 11, AppUi.MUTED);
        readout.setPadding(0, dp(8), 0, 0);
        live.addView(readout);
        body.addView(live);

        LinearLayout enabledRow = new LinearLayout(context);
        enabledRow.setGravity(Gravity.CENTER_VERTICAL);
        enabledRow.addView(AppUi.text(context, "启用功率灯效", 15, AppUi.TEXT), new LinearLayout.LayoutParams(0, dp(64), 1));
        enabledChoice = AppUi.button(context, "", false);
        controls.add(enabledChoice);
        enabledRow.addView(enabledChoice, new LinearLayout.LayoutParams(dp(84), dp(44)));
        body.addView(enabledRow, spaced(76, 10));
        enabledChoice.setOnClickListener(v -> {
            if (busy || !connected) return;
            editedEnabled = !editedEnabled;
            refreshEnabledChoice();
        });

        LinearLayout thresholdRow = new LinearLayout(context);
        thresholdRow.setGravity(Gravity.CENTER_VERTICAL);
        thresholdRow.addView(AppUi.text(context, "触发阈值", 13, AppUi.MUTED), new LinearLayout.LayoutParams(0, dp(44), 1));
        threshold = AppUi.text(context, "", 22, AppUi.TEXT);
        threshold.setTypeface(null, Typeface.BOLD);
        thresholdRow.addView(threshold);
        body.addView(thresholdRow);
        LinearLayout sliderRow = new LinearLayout(context);
        sliderRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView minus = AppUi.button(context, "−", false);
        controls.add(minus);
        sliderRow.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(44)));
        thresholdSlider = new UiSlider(context);
        thresholdSlider.setRange(0, 100);
        thresholdSlider.setOnValueChangedListener(value -> {
            editedThreshold = Math.round(value);
            refreshThreshold();
        });
        LinearLayout.LayoutParams sliderLp = new LinearLayout.LayoutParams(0, dp(50), 1);
        sliderLp.setMargins(dp(10), 0, dp(10), 0);
        sliderRow.addView(thresholdSlider, sliderLp);
        TextView plus = AppUi.button(context, "+", false);
        controls.add(plus);
        sliderRow.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(44)));
        body.addView(sliderRow);
        minus.setOnClickListener(v -> adjustThreshold(-1));
        plus.setOnClickListener(v -> adjustThreshold(1));
        TextView ruleHint = AppUi.text(context, "超过阈值时使用以下灯效，回落后恢复行车灯设置。", 11, AppUi.MUTED);
        ruleHint.setPadding(0, dp(5), 0, dp(22));
        body.addView(ruleHint);
        LinearLayout modes = new LinearLayout(context);
        modes.setPadding(dp(4), dp(4), dp(4), dp(4));
        modes.setBackground(AppUi.shape(context, AppUi.SURFACE, 0, 18));
        String[] labels = {"常亮", "爆闪", "呼吸", "交替", "彩虹"};
        for (int i = 0; i < modeChoices.length; i++) {
            modeChoices[i] = AppUi.button(context, labels[i], false);
            modeChoices[i].setPadding(dp(4), dp(8), dp(4), dp(8));
            modeChoices[i].setTextSize(13);
            modeChoices[i].setSingleLine(true);
            controls.add(modeChoices[i]);
            modes.addView(modeChoices[i], new LinearLayout.LayoutParams(0, dp(46), 1));
        }
        body.addView(modes, spaced(54, 0));
        strobeFrequency = AppUi.column(context);
        LinearLayout frequencyHeader = new LinearLayout(context);
        frequencyHeader.setGravity(Gravity.CENTER_VERTICAL);
        frequencyHeader.addView(AppUi.text(context, "爆闪频率", 13, AppUi.MUTED),
                new LinearLayout.LayoutParams(0, dp(40), 1));
        strobeFrequencyValue = AppUi.text(context, editedStrobeHz + " Hz", 18, AppUi.TEXT);
        strobeFrequencyValue.setTypeface(null, Typeface.BOLD);
        frequencyHeader.addView(strobeFrequencyValue);
        strobeFrequency.addView(frequencyHeader);
        strobeFrequencySlider = new UiSlider(context);
        strobeFrequencySlider.setRange(LightingProtocol.MIN_STROBE_HZ, LightingProtocol.MAX_STROBE_HZ);
        strobeFrequencySlider.setOnValueChangedListener(value -> {
            editedStrobeHz = Math.round(value);
            strobeFrequencySlider.setValue(editedStrobeHz);
            refreshStrobeFrequency();
        });
        strobeFrequency.addView(strobeFrequencySlider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        LinearLayout.LayoutParams frequencyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        frequencyLp.topMargin = dp(8);
        body.addView(strobeFrequency, frequencyLp);
        leftColors = new LightingColorPanel(context, initial.settings.rgb(), "颜色1");
        body.addView(leftColors);
        rightColors = new LightingColorPanel(context, initial.settings.secondRgb(), "颜色2");
        LinearLayout.LayoutParams rightColorsLp = full(ViewGroup.LayoutParams.WRAP_CONTENT);
        rightColorsLp.topMargin = dp(18);
        body.addView(rightColors, rightColorsLp);
        for (int i = 0; i < modeChoices.length; i++) {
            final int selected = i;
            modeChoices[i].setOnClickListener(v -> {
                if (busy || !connected) return;
                if (selected == PowerPeakProtocol.ALTERNATING) {
                    try {
                        if (leftColors.selectedColor() == rightColors.selectedColor()) {
                            rightColors.setColor(LightingProtocol.distinctSecondColor(
                                    LightingProtocol.RUNNING, leftColors.selectedColor()));
                        }
                    } catch (IllegalArgumentException ignored) { }
                }
                editedMode = selected;
                refreshModeChoices();
            });
        }

        LinearLayout details = AppUi.column(context);
        details.setVisibility(View.GONE);
        TextView more = AppUi.button(context, "更多选项", false);
        body.addView(more, spaced(48, 24));
        more.setOnClickListener(v -> {
            boolean open = AppMotion.toggleExpansion(details);
            more.setText(open ? "收起选项" : "更多选项");
        });
        toggle = AppUi.button(context, "暂停读取", false);
        details.addView(toggle, spaced(48, 8));
        TextView clear = AppUi.button(context, "重新学习峰值", false);
        controls.add(clear);
        details.addView(clear, spaced(48, 8));
        clear.setOnClickListener(v -> exclusive(actions::clearPeak, false, "已重新学习"));
        TextView resetNote = AppUi.text(context, "峰值与设置在关机后重置。", 11, AppUi.MUTED);
        resetNote.setPadding(dp(4), dp(12), 0, dp(4));
        details.addView(resetNote);
        body.addView(details);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        message = AppUi.text(context, "相对 raw 峰值，非额定功率百分比", 11, AppUi.MUTED);
        message.setGravity(Gravity.CENTER);
        message.setPadding(0, dp(8), 0, dp(12));
        root.addView(message);
        TextView apply = AppUi.button(context, "应用设置", true);
        controls.add(apply);
        root.addView(apply, full(52));
        apply.setOnClickListener(v -> applyEdited());
        setContentView(root);
        setCanceledOnTouchOutside(false);

        poller = new PowerDiagnosticPoller<>((action, delay) -> {
            handler.postDelayed(action, delay);
            return () -> handler.removeCallbacks(action);
        }, actions::read, new PowerDiagnosticPoller.Listener<PowerPeakProtocol.Snapshot>() {
            public void onSample(PowerPeakProtocol.Snapshot sample) { receive(sample, false); }
            public void onError(Throwable error) {
                percent.setText("—");
                state.setText("读取失败");
                message.setText(safeMessage(error));
            }
            public void onRunningChanged(boolean running) {
                toggle.setText(running ? "暂停读取" : "继续读取");
                if (!running) { percent.setText("—"); state.setText("已暂停"); }
            }
        });
        toggle.setOnClickListener(v -> {
            if (busy || !connected) return;
            if (poller.isRunning()) poller.pause(); else poller.start();
        });
        receive(initial, true);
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
        handler.post(ageRefresh);
        poller.start();
    }

    @Override public void dismiss() {
        if (!dismissed) {
            dismissed = true;
            poller.close();
            handler.removeCallbacksAndMessages(null);
        }
        super.dismiss();
    }

    void connectionStopped(String reason) {
        if (dismissed) return;
        connected = false;
        poller.pause();
        setBusy(false);
        toggle.setEnabled(false);
        toggle.setText("已断开");
        percent.setText("—");
        state.setText("已断开");
        message.setText(reason);
    }

    private void receive(PowerPeakProtocol.Snapshot sample, boolean updateEditor) {
        lastResponse = SystemClock.elapsedRealtime();
        percent.setText(sample.percentText());
        readout.setText("raw " + sample.rawText() + "  ·  峰值 " + sample.peakText());
        state.setText(!sample.sampled() ? "等待取样" : sample.thresholdMet() ? "已触发" : sample.percentValid() ? "未触发" : sample.rawValid() && sample.raw < 0 ? "负 raw" : "暂无有效数值");
        if (updateEditor) {
            editedEnabled = sample.settings.enabled;
            editedThreshold = sample.settings.thresholdPercent;
            editedMode = sample.settings.mode;
            editedStrobeHz = sample.settings.strobeHz;
            refreshEnabledChoice();
            refreshThreshold();
            leftColors.setColor(sample.settings.rgb());
            rightColors.setColor(sample.settings.secondRgb());
            refreshModeChoices();
        }
    }

    private void refreshEnabledChoice() {
        boolean changed = enabledChoice.isSelected() != editedEnabled;
        enabledChoice.setText(editedEnabled ? "已启用" : "已停用");
        enabledChoice.setTextColor(editedEnabled ? AppUi.INK : AppUi.MUTED);
        enabledChoice.setBackground(AppUi.shape(getContext(), editedEnabled ? AppUi.ACCENT : AppUi.SURFACE_ALT, 0, 19));
        enabledChoice.setSelected(editedEnabled);
        if (changed && enabledChoice.isLaidOut()) AppMotion.selectionFeedback(enabledChoice);
    }

    private void refreshThreshold() {
        threshold.setText(editedThreshold + "%");
        thresholdSlider.setValue(editedThreshold);
    }

    private void refreshModeChoices() {
        for (int i = 0; i < modeChoices.length; i++) {
            boolean selected = editedMode == i;
            boolean changed = modeChoices[i].isSelected() != selected;
            modeChoices[i].setTextColor(selected ? AppUi.INK : AppUi.MUTED);
            modeChoices[i].setBackground(AppUi.shape(getContext(), selected ? AppUi.ACCENT : AppUi.SURFACE, 0, 14));
            modeChoices[i].setSelected(selected);
            if (changed && modeChoices[i].isLaidOut()) AppMotion.selectionFeedback(modeChoices[i]);
        }
        leftColors.setLabel(editedMode == PowerPeakProtocol.ALTERNATING ? "颜色1" : "颜色");
        rightColors.setLabel("颜色2");
        leftColors.setVisibility(editedMode == PowerPeakProtocol.RAINBOW ? View.GONE : View.VISIBLE);
        rightColors.setVisibility(editedMode == PowerPeakProtocol.ALTERNATING ? View.VISIBLE : View.GONE);
        strobeFrequency.setVisibility(editedMode == PowerPeakProtocol.STROBE ? View.VISIBLE : View.GONE);
        refreshStrobeFrequency();
    }

    private void applyEdited() {
        if (busy || !connected) return;
        try {
            int color = leftColors.selectedColor();
            int secondColor = rightColors.selectedColor();
            if (editedMode == PowerPeakProtocol.ALTERNATING && color == secondColor) {
                secondColor = LightingProtocol.distinctSecondColor(LightingProtocol.RUNNING, color);
                rightColors.setColor(secondColor);
            }
            PowerPeakProtocol.Settings settings = new PowerPeakProtocol.Settings(editedEnabled,
                    editedThreshold, editedMode, Color.red(color), Color.green(color), Color.blue(color),
                    Color.red(secondColor), Color.green(secondColor), Color.blue(secondColor), editedStrobeHz);
            exclusive(() -> actions.apply(settings), true, "已应用");
        } catch (IllegalArgumentException error) { message.setText(safeMessage(error)); }
    }

    private void exclusive(Command command, boolean updateEditor, String success) {
        if (busy || !connected || dismissed) return;
        boolean resume = poller.isRunning();
        poller.pause();
        setBusy(true);
        message.setText("正在应用…");
        poller.whenIdle().whenComplete((ignored, drainError) -> handler.post(() -> {
            if (dismissed || !connected) { setBusy(false); return; }
            CompletableFuture<PowerPeakProtocol.Snapshot> request;
            try { request = command.run(); }
            catch (Throwable error) { request = new CompletableFuture<>(); request.completeExceptionally(error); }
            request.whenComplete((reply, error) -> handler.post(() -> {
                if (dismissed) return;
                setBusy(false);
                if (!connected) return;
                if (error != null) { percent.setText("—"); message.setText("未确认：" + safeMessage(error)); }
                else { receive(reply, updateEditor); message.setText(success); }
                if (resume) poller.start();
            }));
        }));
    }

    private void setBusy(boolean value) {
        busy = value;
        for (TextView control : controls) {
            control.setEnabled(!value && connected);
            control.setAlpha(value || !connected ? .4f : 1f);
        }
        thresholdSlider.setEnabled(!value && connected);
        strobeFrequencySlider.setEnabled(!value && connected);
        leftColors.setEnabled(!value && connected);
        rightColors.setEnabled(!value && connected);
        toggle.setEnabled(!value && connected);
    }

    private void adjustThreshold(int delta) {
        if (busy || !connected) return;
        editedThreshold = Math.max(0, Math.min(100, editedThreshold + delta));
        refreshThreshold();
    }
    private void refreshStrobeFrequency() {
        strobeFrequencyValue.setText(editedStrobeHz + " Hz");
        strobeFrequencySlider.setValue(editedStrobeHz);
    }
    private String safeMessage(Throwable error) {
        while (error.getCause() != null) error = error.getCause();
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }
    private interface Command { CompletableFuture<PowerPeakProtocol.Snapshot> run(); }
    private LinearLayout.LayoutParams full(int height) { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(height)); }
    private LinearLayout.LayoutParams spaced(int height, int margin) { LinearLayout.LayoutParams lp = full(height); lp.topMargin = dp(margin); return lp; }
    private int dp(float value) { return AppUi.dp(getContext(), value); }
}
