package com.custom.stockwatchpush;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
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

        loadPrefs();
        requestNotificationPermissionIfNeeded();
        updateStatusText();

        btnStart.setOnClickListener(v -> {
            savePrefs();
            Intent intent = new Intent(this, StockMonitorService.class);
            startForegroundService(intent);
            tvStatus.setText("状态：监控已启动\n\n请确保已在「荣耀运动健康 -> 消息通知」中开启本应用通知权限。");
            Toast.makeText(this, "已启动后台行情推送", Toast.LENGTH_SHORT).show();
        });

        btnStop.setOnClickListener(v -> {
            stopService(new Intent(this, StockMonitorService.class));
            tvStatus.setText("状态：已停止监控");
            Toast.makeText(this, "已停止监控", Toast.LENGTH_SHORT).show();
        });

        btnTest.setOnClickListener(v -> {
            savePrefs();
            Intent intent = new Intent(this, StockMonitorService.class);
            intent.setAction(StockMonitorService.ACTION_TEST_ONCE);
            startService(intent);
            Toast.makeText(this, "正在抓取并推送测试通知...", Toast.LENGTH_SHORT).show();
        });
    }

    private void loadPrefs() {
        SharedPreferences prefs = getSharedPreferences(StockMonitorService.PREFS_NAME, MODE_PRIVATE);
        etWatchlist.setText(prefs.getString(StockMonitorService.KEY_WATCHLIST, DEFAULT_WATCHLIST));
        etInterval.setText(String.valueOf(prefs.getLong(StockMonitorService.KEY_INTERVAL, 300)));
        etThreshold.setText(String.valueOf(prefs.getFloat(StockMonitorService.KEY_THRESHOLD, 3.0f)));
        cbTradingOnly.setChecked(prefs.getBoolean(StockMonitorService.KEY_TRADING_ONLY, true));
    }

    private void savePrefs() {
        long interval = 300;
        float threshold = 3.0f;
        try {
            interval = Math.max(30, Long.parseLong(etInterval.getText().toString().trim()));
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

    private void updateStatusText() {
        if (StockMonitorService.isRunning) {
            tvStatus.setText("状态：监控运行中");
        }
    }
}
