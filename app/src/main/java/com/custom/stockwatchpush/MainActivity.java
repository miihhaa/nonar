package com.custom.stockwatchpush;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    public static final String DEFAULT_WATCHLIST =
            "sh000001=上证\nsh600519=茅台\nsz300750=宁德";

    private EditText etWatchlist;
    private EditText etInterval;
    private EditText etThreshold;
    private CheckBox cbTradingOnly;
    private TextView tvStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etWatchlist = findViewById(R.id.etWatchlist);
        etInterval = findViewById(R.id.etInterval);
        etThreshold = findViewById(R.id.etThreshold);
        cbTradingOnly = findViewById(R.id.cbTradingOnly);
        tvStatus = findViewById(R.id.tvStatus);

        Button btnStart = findViewById(R.id.btnStart);
        Button btnStop = findViewById(R.id.btnStop);
        Button btnTest = findViewById(R.id.btnTest);
        Button btnBattery = findViewById(R.id.btnBattery);

        loadPrefs();
        requestNotificationPermissionIfNeeded();

        btnStart.setOnClickListener(v -> {
            savePrefs();
            Intent intent = new Intent(this, StockMonitorService.class);
            intent.setAction(StockMonitorService.ACTION_START);
            startForegroundService(intent);
            Toast.makeText(this, "已启动定时行情推送（AlarmManager 息屏保活）", Toast.LENGTH_SHORT).show();
            tvStatus.postDelayed(this::refreshStatusText, 1200);
        });

        btnStop.setOnClickListener(v -> {
            Intent intent = new Intent(this, StockMonitorService.class);
            intent.setAction(StockMonitorService.ACTION_STOP);
            startService(intent);
            Toast.makeText(this, "已停止监控", Toast.LENGTH_SHORT).show();
            tvStatus.postDelayed(this::refreshStatusText, 400);
        });

        btnTest.setOnClickListener(v -> {
            savePrefs();
            Intent intent = new Intent(this, StockMonitorService.class);
            intent.setAction(StockMonitorService.ACTION_TEST_ONCE);
            startService(intent);
            Toast.makeText(this, "正在抓取并推送测试通知...", Toast.LENGTH_SHORT).show();
            tvStatus.postDelayed(this::refreshStatusText, 1500);
        });

        btnBattery.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(this, "请在系统设置 -> 电池 -> 应用启动管理中手动设为不受限制", Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatusText();
    }

    private void loadPrefs() {
        SharedPreferences prefs = getSharedPreferences(StockMonitorService.PREFS_NAME, MODE_PRIVATE);
        etWatchlist.setText(prefs.getString(StockMonitorService.KEY_WATCHLIST, DEFAULT_WATCHLIST));
        etInterval.setText(String.valueOf(prefs.getLong(StockMonitorService.KEY_INTERVAL, 60)));
        etThreshold.setText(String.valueOf(prefs.getFloat(StockMonitorService.KEY_THRESHOLD, 3.0f)));
        cbTradingOnly.setChecked(prefs.getBoolean(StockMonitorService.KEY_TRADING_ONLY, false));
    }

    private void savePrefs() {
        long interval = 60;
        float threshold = 3.0f;
        try {
            interval = Math.max(15, Long.parseLong(etInterval.getText().toString().trim()));
        } catch (NumberFormatException ignored) {}
        try {
            threshold = Float.parseFloat(etThreshold.getText().toString().trim());
        } catch (NumberFormatException ignored) {}

        getSharedPreferences(StockMonitorService.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(StockMonitorService.KEY_WATCHLIST, etWatchlist.getText().toString())
                .putLong(StockMonitorService.KEY_INTERVAL, interval)
                .putFloat(StockMonitorService.KEY_THRESHOLD, threshold)
                .putBoolean(StockMonitorService.KEY_TRADING_ONLY, cbTradingOnly.isChecked())
                .apply();
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
            }
        }
    }

    private void refreshStatusText() {
        SharedPreferences prefs = getSharedPreferences(StockMonitorService.PREFS_NAME, MODE_PRIVATE);
        boolean enabled = prefs.getBoolean(StockMonitorService.KEY_ENABLED, false);
        String lastLog = prefs.getString(StockMonitorService.KEY_LAST_LOG, "暂无推送记录");
        tvStatus.setText("状态：" + (enabled ? "运行中（息屏闹钟已激活）" : "未运行") + "\n\n最近日志：\n" + lastLog);
    }
}
