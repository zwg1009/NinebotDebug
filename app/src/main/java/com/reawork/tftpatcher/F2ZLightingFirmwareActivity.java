package com.reawork.tftpatcher;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * F2Z 110 Max 灯效固件包制作页（新增页面，不改动原版固件写入流程）。
 *
 * 只负责生成固件包；生成后填入 App 的“本地文件 → DIS”槽位，
 * 由主界面原版的“写入 DIS”双确认流程写入车辆。
 */
public final class F2ZLightingFirmwareActivity extends Activity {
    static final String EXTRA_MODEL_LABEL = "com.reawork.tftpatcher.F2Z_MODEL_LABEL";
    private static final int REQUEST_SAVE_BIN = 3001;

    private final TextView[] parkingModeViews = new TextView[2];
    private final TextView[] runningModeViews = new TextView[2];
    private final TextView[] parkingShiftViews = new TextView[5];
    private final TextView[] runningShiftViews = new TextView[5];

    private int parkingMode = 2;
    private int runningMode = 2;
    private int parkingShift = 3;
    private int runningShift = 3;
    private boolean runningEnabled = true;
    private boolean displayEnabled = true;

    private LightingColorPanel parkingColorPanel;
    private LightingColorPanel runningColorPanel;
    private TextView summaryView;
    private TextView statusView;
    private TextView generateButton;
    private TextView importButton;
    private TextView saveButton;
    private LinearLayout resultBox;
    private TextView resultName;
    private TextView resultSize;
    private TextView resultEffect;
    private TextView resultHash;

    private boolean generating;
    private byte[] generatedBytes;
    private String generatedName;
    private String generatedSha;
    private String generatedSignature;
    private String generatedSummary;

    private byte[] pendingSaveBytes;
    private String pendingSaveName;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(AppUi.BG);
        getWindow().setNavigationBarColor(AppUi.BG);

        LinearLayout root = AppUi.column(this);
        root.setBackgroundColor(AppUi.BG);
        root.setPadding(dp(24), dp(16), dp(24), dp(16));
        root.addView(header(), full(dp(56)));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = AppUi.column(this);
        body.setPadding(0, dp(14), 0, dp(24));

        String modelLabel = getIntent().getStringExtra(EXTRA_MODEL_LABEL);
        if (modelLabel == null || modelLabel.trim().isEmpty()) {
            modelLabel = "当前方案：F2z 110 Max";
        }
        TextView intro = AppUi.text(
                this,
                modelLabel + "\n"
                        + "DIS 2401 底包 · 常亮 / 呼吸 · 单色\n"
                        + "低 P 档灯与正常行车灯独立设置。本页只生成固件包，"
                        + "生成后填入 App 的“本地文件 → DIS”，再按原流程确认写入。",
                13,
                AppUi.MUTED
        );
        intro.setLineSpacing(dp(4), 1f);
        intro.setPadding(dp(14), dp(12), dp(14), dp(12));
        intro.setBackground(AppUi.shape(this, AppUi.SURFACE, AppUi.BORDER, 18));
        body.addView(intro, full(ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView compatibility = AppUi.text(
                this,
                "仅适用于 F2z 110 Max（0KDK）/ DIS 2401 半彩屏。F2z 110 v865 及其他车型或屏幕版本不适用。M 系列不建议刷入，N 系列请勿刷入。",
                12,
                0xFFF3D9DB
        );
        compatibility.setLineSpacing(dp(3), 1f);
        compatibility.setPadding(dp(14), dp(10), dp(14), dp(10));
        compatibility.setBackground(AppUi.shape(this, 0xFF231A1C, 0xFF4A3033, 16));
        body.addView(compatibility, topMargin(full(ViewGroup.LayoutParams.WRAP_CONTENT), dp(10)));

        body.addView(buildParkingCard(), topMargin(full(ViewGroup.LayoutParams.WRAP_CONTENT), dp(12)));
        body.addView(buildRunningCard(), topMargin(full(ViewGroup.LayoutParams.WRAP_CONTENT), dp(12)));
        body.addView(buildGenerateCard(), topMargin(full(ViewGroup.LayoutParams.WRAP_CONTENT), dp(12)));

        TextView footer = AppUi.text(
                this,
                "仅修改两路灯效配置字与容器 CRC；底包固定为版本六 DIS 2401。"
                        + "实车灯效仍需你验收，刷入前请确认车型并准备原厂恢复固件。",
                11,
                AppUi.MUTED
        );
        footer.setLineSpacing(dp(3), 1f);
        footer.setPadding(dp(4), dp(16), 0, 0);
        body.addView(footer);

        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        refreshSummary();
        refreshSelection();
    }

    private LinearLayout header() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        UiIconView back = new UiIconView(this, "back", AppUi.TEXT);
        back.setPadding(dp(12), dp(12), dp(12), dp(12));
        back.setBackground(AppUi.shape(this, AppUi.SURFACE, 0, 16));
        back.setContentDescription("返回");
        back.setOnClickListener(view -> finish());
        row.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView title = AppUi.text(this, "F2Z 灯效固件包", 24, AppUi.TEXT);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(dp(16), 0, 0, 0);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return row;
    }

    private LinearLayout buildParkingCard() {
        LinearLayout card = AppUi.card(this);
        card.setPadding(dp(18), dp(16), dp(18), dp(18));
        card.addView(sectionTitle("1", "低 P 档灯"));
        card.addView(description("正常 / P 档低速（低于约 3 km/h）时使用。仅保留常亮与呼吸两种模式。"));

        card.addView(fieldLabel("灯效模式"));
        card.addView(buildSegments(
                new String[]{"常亮", "呼吸"},
                new int[]{0, 2},
                parkingModeViews,
                index -> {
                    parkingMode = index == 0 ? 0 : 2;
                    refreshSelection();
                    invalidateGenerated("参数已更新，请重新生成固件包");
                }
        ));

        parkingColorPanel = new LightingColorPanel(this, 0xFFFF69B4, "主色（黑色关闭）");
        LinearLayout.LayoutParams colorLp = full(ViewGroup.LayoutParams.WRAP_CONTENT);
        colorLp.topMargin = dp(16);
        card.addView(parkingColorPanel, colorLp);

        card.addView(fieldLabel("呼吸周期"));
        card.addView(buildSegments(
                new String[]{"0.5 秒", "1 秒", "2 秒", "4 秒", "8 秒"},
                new int[]{1, 2, 3, 4, 5},
                parkingShiftViews,
                index -> {
                    parkingShift = index + 1;
                    refreshSelection();
                    invalidateGenerated("参数已更新，请重新生成固件包");
                }
        ));
        return card;
    }

    private LinearLayout buildRunningCard() {
        LinearLayout card = AppUi.card(this);
        card.setPadding(dp(18), dp(16), dp(18), dp(18));
        card.addView(sectionTitle("2", "正常行车灯"));
        card.addView(description("与低 P 档灯独立。常亮保留原厂功率变色，呼吸使用所选主色。"));

        CheckBox enable = makeCheckBox("启用行车灯", runningEnabled, value -> {
            runningEnabled = value;
            refreshSummary();
            invalidateGenerated("参数已更新，请重新生成固件包");
        });
        card.addView(enable, full(dp(52)));

        card.addView(fieldLabel("灯效模式"));
        card.addView(buildSegments(
                new String[]{"常亮", "呼吸"},
                new int[]{0, 2},
                runningModeViews,
                index -> {
                    runningMode = index == 0 ? 0 : 2;
                    refreshSelection();
                    invalidateGenerated("参数已更新，请重新生成固件包");
                }
        ));
        TextView hint = AppUi.text(this, "常亮沿用原厂功率变色；呼吸使用所选主色。", 11, AppUi.MUTED);
        hint.setPadding(dp(2), dp(8), 0, 0);
        card.addView(hint);

        runningColorPanel = new LightingColorPanel(this, 0xFF87CEFA, "主色");
        LinearLayout.LayoutParams colorLp = full(ViewGroup.LayoutParams.WRAP_CONTENT);
        colorLp.topMargin = dp(14);
        card.addView(runningColorPanel, colorLp);

        card.addView(fieldLabel("呼吸周期"));
        card.addView(buildSegments(
                new String[]{"0.5 秒", "1 秒", "2 秒", "4 秒", "8 秒"},
                new int[]{1, 2, 3, 4, 5},
                runningShiftViews,
                index -> {
                    runningShift = index + 1;
                    refreshSelection();
                    invalidateGenerated("参数已更新，请重新生成固件包");
                }
        ));
        return card;
    }

    private LinearLayout buildGenerateCard() {
        LinearLayout card = AppUi.card(this);
        card.setPadding(dp(18), dp(16), dp(18), dp(18));
        card.addView(sectionTitle("3", "速度显示与固件包"));

        CheckBox display = makeCheckBox("保持 2401 底包速度显示（默认）", displayEnabled, value -> {
            displayEnabled = value;
            invalidateGenerated("参数已更新，请重新生成固件包");
        });
        card.addView(display, full(dp(52)));
        TextView displayHint = AppUi.text(this, "关闭可恢复 25 km/h 显示限制。", 11, AppUi.MUTED);
        displayHint.setPadding(dp(2), 0, 0, dp(6));
        card.addView(displayHint);

        LinearLayout summaryBox = AppUi.column(this);
        summaryBox.setPadding(dp(14), dp(12), dp(14), dp(12));
        summaryBox.setBackground(AppUi.shape(this, AppUi.SURFACE_ALT, 0, 14));
        TextView summaryLabel = AppUi.text(this, "本次生成参数", 11, AppUi.MUTED);
        summaryBox.addView(summaryLabel);
        summaryView = AppUi.text(this, "", 15, AppUi.TEXT);
        summaryView.setTypeface(null, Typeface.BOLD);
        summaryView.setPadding(0, dp(4), 0, 0);
        summaryBox.addView(summaryView);
        LinearLayout.LayoutParams summaryLp = full(ViewGroup.LayoutParams.WRAP_CONTENT);
        summaryLp.topMargin = dp(8);
        card.addView(summaryBox, summaryLp);

        generateButton = AppUi.button(this, "生成灯效固件包", true);
        generateButton.setOnClickListener(v -> generate());
        LinearLayout.LayoutParams generateLp = full(dp(52));
        generateLp.topMargin = dp(14);
        card.addView(generateButton, generateLp);

        statusView = AppUi.text(this, "等待生成固件包", 12, AppUi.MUTED);
        statusView.setPadding(dp(2), dp(10), 0, 0);
        card.addView(statusView);

        resultBox = AppUi.column(this);
        resultBox.setPadding(dp(14), dp(12), dp(14), dp(12));
        resultBox.setBackground(AppUi.shape(this, AppUi.SURFACE_ALT, 0, 16));
        resultBox.setVisibility(View.GONE);

        resultBox.addView(valueLabel("文件名"));
        resultName = AppUi.text(this, "—", 12, AppUi.TEXT);
        resultName.setTextIsSelectable(true);
        resultBox.addView(resultName);

        resultBox.addView(valueLabel("大小"));
        resultSize = AppUi.text(this, "—", 13, AppUi.TEXT);
        resultBox.addView(resultSize);

        resultBox.addView(valueLabel("本次配置"));
        resultEffect = AppUi.text(this, "—", 13, AppUi.TEXT);
        resultBox.addView(resultEffect);

        resultBox.addView(valueLabel("完整性检查"));
        TextView integrity = AppUi.text(this, "参数边界 / CRC / TEA 回解通过", 13, 0xFF7FD6A6);
        resultBox.addView(integrity);

        resultBox.addView(valueLabel("SHA-256"));
        resultHash = AppUi.text(this, "—", 10, AppUi.MUTED);
        resultHash.setTypeface(Typeface.MONOSPACE);
        resultHash.setTextIsSelectable(true);
        resultBox.addView(resultHash);

        importButton = AppUi.button(this, "填入 App 本地 DIS", true);
        importButton.setEnabled(false);
        importButton.setOnClickListener(v -> importToApp());
        LinearLayout.LayoutParams importLp = full(dp(48));
        importLp.topMargin = dp(14);
        resultBox.addView(importButton, importLp);

        saveButton = AppUi.button(this, "保存 .bin 文件", false);
        saveButton.setEnabled(false);
        saveButton.setOnClickListener(v -> saveBin());
        LinearLayout.LayoutParams saveLp = full(dp(48));
        saveLp.topMargin = dp(8);
        resultBox.addView(saveButton, saveLp);

        LinearLayout.LayoutParams resultLp = full(ViewGroup.LayoutParams.WRAP_CONTENT);
        resultLp.topMargin = dp(14);
        card.addView(resultBox, resultLp);
        return card;
    }

    private LinearLayout sectionTitle(String step, String title) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge = AppUi.text(this, step, 11, AppUi.ACCENT);
        badge.setGravity(Gravity.CENTER);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setBackground(AppUi.shape(this, 0x26EE4B58, 0, 7));
        row.addView(badge, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView label = AppUi.text(this, title, 17, AppUi.TEXT);
        label.setTypeface(null, Typeface.BOLD);
        label.setPadding(dp(8), 0, 0, 0);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return row;
    }

    private TextView description(String text) {
        TextView view = AppUi.text(this, text, 12, AppUi.MUTED);
        view.setLineSpacing(dp(3), 1f);
        view.setPadding(0, dp(8), 0, dp(4));
        return view;
    }

    private TextView fieldLabel(String text) {
        TextView view = AppUi.text(this, text, 12, AppUi.MUTED);
        view.setPadding(dp(2), dp(12), 0, dp(6));
        return view;
    }

    private TextView valueLabel(String text) {
        TextView view = AppUi.text(this, text, 10, AppUi.MUTED);
        view.setPadding(0, dp(8), 0, dp(2));
        return view;
    }

    private View buildSegments(String[] labels, int[] values, TextView[] target, IntConsumer onSelect) {
        LinearLayout segments = new LinearLayout(this);
        segments.setOrientation(LinearLayout.HORIZONTAL);
        segments.setPadding(dp(4), dp(4), dp(4), dp(4));
        segments.setBackground(AppUi.shape(this, AppUi.SURFACE_ALT, 0, 18));
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView view = AppUi.text(this, labels[i], labels.length > 3 ? 12 : 13, AppUi.MUTED);
            view.setGravity(Gravity.CENTER);
            view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            view.setSingleLine(true);
            view.setClickable(true);
            view.setFocusable(true);
            view.setTag(values[i]);
            view.setOnClickListener(v -> onSelect.accept(index));
            segments.addView(view, new LinearLayout.LayoutParams(0, dp(44), 1));
            AppMotion.pressFeedback(view);
            if (i < target.length) {
                target[i] = view;
            }
        }
        return segments;
    }

    private CheckBox makeCheckBox(String label, boolean checked, Consumer<Boolean> onChange) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setTextColor(AppUi.TEXT);
        box.setTextSize(14);
        box.setButtonTintList(new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{}
                },
                new int[]{AppUi.ACCENT, AppUi.MUTED}
        ));
        box.setChecked(checked);
        box.setPadding(dp(2), dp(2), dp(2), dp(2));
        box.setOnCheckedChangeListener((buttonView, isChecked) -> onChange.accept(isChecked));
        return box;
    }

    private void refreshSelection() {
        applySegments(parkingModeViews, new int[]{0, 2}, parkingMode);
        applySegments(runningModeViews, new int[]{0, 2}, runningMode);
        applySegments(parkingShiftViews, new int[]{1, 2, 3, 4, 5}, parkingShift);
        applySegments(runningShiftViews, new int[]{1, 2, 3, 4, 5}, runningShift);
    }

    private void applySegments(TextView[] views, int[] values, int selectedValue) {
        for (int i = 0; i < views.length; i++) {
            TextView view = views[i];
            if (view == null) continue;
            boolean selected = values[i] == selectedValue;
            view.setTextColor(selected ? AppUi.INK : AppUi.MUTED);
            view.setBackground(selected ? AppUi.shape(this, AppUi.ACCENT, 0, 14) : null);
            view.setSelected(selected);
        }
    }

    private void refreshSummary() {
        if (summaryView == null) return;
        summaryView.setText("P 档 " + F2ZFirmwareGenerator.modeName(parkingMode)
                + " · 行车 " + (runningEnabled ? F2ZFirmwareGenerator.modeName(runningMode) : "已关闭"));
    }

    private void invalidateGenerated(String message) {
        generatedBytes = null;
        generatedName = null;
        generatedSha = null;
        generatedSignature = null;
        generatedSummary = null;
        if (resultBox != null) resultBox.setVisibility(View.GONE);
        if (importButton != null) importButton.setEnabled(false);
        if (saveButton != null) saveButton.setEnabled(false);
        if (statusView != null) statusView.setText(message);
        refreshSummary();
    }

    private F2ZFirmwareGenerator.Config currentConfig() {
        F2ZFirmwareGenerator.Config config = new F2ZFirmwareGenerator.Config();
        config.parkingMode = parkingMode;
        config.parkingShift = parkingShift;
        config.parkingColor = parkingColorPanel.selectedColor() & 0xFFFFFF;
        config.runningEnabled = runningEnabled;
        config.runningMode = runningMode;
        config.runningShift = runningShift;
        config.runningColor = runningColorPanel.selectedColor() & 0xFFFFFF;
        config.displayEnabled = displayEnabled;
        return config;
    }

    private static String configSignature(F2ZFirmwareGenerator.Config config) {
        return config.parkingMode + "|" + config.parkingShift + "|"
                + Integer.toHexString(config.parkingColor) + "|"
                + config.runningEnabled + "|" + config.runningMode + "|"
                + config.runningShift + "|" + Integer.toHexString(config.runningColor) + "|"
                + config.displayEnabled;
    }

    private void generate() {
        if (generating) return;
        final F2ZFirmwareGenerator.Config config;
        final String signature;
        try {
            config = currentConfig();
            signature = configSignature(config);
        } catch (RuntimeException error) {
            statusView.setText("参数有误：" + safeMessage(error));
            return;
        }
        generating = true;
        generateButton.setEnabled(false);
        generateButton.setText("正在校验并生成…");
        statusView.setText("正在读取内置底包并校验…");
        resultBox.setVisibility(View.GONE);
        new Thread(() -> {
            try {
                byte[] base = readBaseAsset();
                F2ZFirmwareGenerator.Result result = F2ZFirmwareGenerator.generate(base, config);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    showResult(result, signature);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    generatedBytes = null;
                    statusView.setText("生成失败：" + safeMessage(error));
                    new AppDialog.Builder(F2ZLightingFirmwareActivity.this)
                            .setTitle("生成失败")
                            .setMessage(safeMessage(error))
                            .setPositiveButton("知道了", null)
                            .show();
                });
            } finally {
                generating = false;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    generateButton.setEnabled(true);
                    generateButton.setText("生成灯效固件包");
                });
            }
        }, "f2z-firmware-generator").start();
    }

    private void showResult(F2ZFirmwareGenerator.Result result, String signature) {
        generatedBytes = result.bytes;
        generatedName = result.fileName;
        generatedSha = result.sha256;
        generatedSignature = signature;
        generatedSummary = result.summary;

        resultName.setText(result.fileName);
        resultSize.setText(String.format(Locale.US, "%,d 字节", result.bytes.length));
        resultEffect.setText(result.summary + " · 单色");
        resultHash.setText(result.sha256);
        resultBox.setVisibility(View.VISIBLE);
        importButton.setEnabled(true);
        saveButton.setEnabled(true);
        statusView.setText("固件包已生成，可填入 App 本地 DIS 或保存 .bin");
    }

    private boolean ensureCurrent() {
        if (generatedBytes == null) {
            statusView.setText("请先生成固件包");
            return false;
        }
        try {
            F2ZFirmwareGenerator.Config config = currentConfig();
            if (!configSignature(config).equals(generatedSignature)) {
                invalidateGenerated("参数已修改，请重新生成固件包");
                return false;
            }
        } catch (RuntimeException error) {
            statusView.setText("参数有误：" + safeMessage(error));
            return false;
        }
        return true;
    }

    private void importToApp() {
        if (!ensureCurrent()) return;
        F2ZFirmwareHandoff.put(generatedBytes, generatedName, generatedSha, generatedSummary);
        setResult(RESULT_OK);
        finish();
    }

    private void saveBin() {
        if (!ensureCurrent()) return;
        pendingSaveBytes = generatedBytes.clone();
        pendingSaveName = generatedName;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE, generatedName);
        try {
            startActivityForResult(intent, REQUEST_SAVE_BIN);
        } catch (Exception error) {
            pendingSaveBytes = null;
            pendingSaveName = null;
            statusView.setText("无法打开保存位置：" + safeMessage(error));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_SAVE_BIN || resultCode != RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        final byte[] bytes = pendingSaveBytes;
        final String name = pendingSaveName;
        pendingSaveBytes = null;
        pendingSaveName = null;
        if (bytes == null) return;
        statusView.setText("正在保存…");
        new Thread(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IllegalStateException("无法写入所选位置");
                out.write(bytes);
                out.flush();
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        statusView.setText("已保存：" + name);
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        statusView.setText("保存失败：" + safeMessage(error));
                    }
                });
            }
        }, "f2z-firmware-saver").start();
    }

    private byte[] readBaseAsset() throws Exception {
        try (InputStream input = getAssets().open(F2ZFirmwareGenerator.BASE_ASSET);
             ByteArrayOutputStream output = new ByteArrayOutputStream(F2ZFirmwareGenerator.BASE_SIZE)) {
            byte[] buffer = new byte[16384];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName()
                : message;
    }

    private int dp(float value) {
        return AppUi.dp(this, value);
    }

    private LinearLayout.LayoutParams full(int height) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
    }

    private LinearLayout.LayoutParams topMargin(LinearLayout.LayoutParams params, int margin) {
        params.topMargin = margin;
        return params;
    }
}
