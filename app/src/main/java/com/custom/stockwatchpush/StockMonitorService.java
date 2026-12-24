package com.custom.stockwatchpush;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class StockMonitorService extends Service {

    public static final String PREFS_NAME = "stock_watch_prefs";
    public static final String KEY_WATCHLIST = "watchlist";
    public static final String KEY_INTERVAL = "interval_sec";
    public static final String KEY_THRESHOLD = "alert_threshold";
    public static final String KEY_TRADING_ONLY = "trading_only";
    public static final String ACTION_TEST_ONCE = "com.custom.stockwatchpush.TEST_ONCE";

    public static final String CHANNEL_FG = "stock_monitor_fg";
    public static final String CHANNEL_QUOTE = "stock_quote_push";
    private static final int FG_NOTIFY_ID = 1001;
    private static final int QUOTE_NOTIFY_ID = 2001;

    public static volatile boolean isRunning = false;
    private ScheduledExecutorService scheduler;

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannels(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_TEST_ONCE.equals(intent.getAction())) {
            Executors.newSingleThreadExecutor().execute(() -> fetchAndPush(true));
            if (!isRunning) {
                stopSelf();
            }
            return START_NOT_STICKY;
        }

        Notification fgNotification = buildForegroundNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(FG_NOTIFY_ID, fgNotification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(FG_NOTIFY_ID, fgNotification);
        }

        isRunning = true;
        restartScheduler();
        return START_STICKY;
    }

    private void restartScheduler() {
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdownNow();
        }
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        long intervalSec = Math.max(30, prefs.getLong(KEY_INTERVAL, 300));

        scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleWithFixedDelay(() -> fetchAndPush(false), 0, intervalSec, TimeUnit.SECONDS);
    }

    private void fetchAndPush(boolean force) {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        boolean tradingOnly = prefs.getBoolean(KEY_TRADING_ONLY, true);
        if (!force && tradingOnly && !StockQuoteFetcher.isTradingTime()) {
            return;
        }

        String rawList = prefs.getString(KEY_WATCHLIST, MainActivity.DEFAULT_WATCHLIST);
        double threshold = prefs.getFloat(KEY_THRESHOLD, 3.0f);
        Map<String, String> watchlist = StockQuoteFetcher.parseWatchlist(rawList);

        try {
            StockQuoteFetcher.QuoteMessage msg = StockQuoteFetcher.fetch(watchlist, threshold);
            pushQuoteNotification(this, msg.title, msg.body);
        } catch (Exception e) {
            if (force) {
                pushQuoteNotification(this, "行情获取失败", e.getMessage() != null ? e.getMessage() : "网络异常");
            }
        }
    }

    public static void createNotificationChannels(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel fg = new NotificationChannel(
                CHANNEL_FG,
                "后台保活状态（静音）",
                NotificationManager.IMPORTANCE_MIN
        );
        fg.setShowBadge(false);
        nm.createNotificationChannel(fg);

        NotificationChannel quote = new NotificationChannel(
                CHANNEL_QUOTE,
                "股票行情推送（同步到手表）",
                NotificationManager.IMPORTANCE_HIGH
        );
        quote.setDescription("用于在荣耀手表通知栏显示实时自选股行情");
        nm.createNotificationChannel(quote);
    }

    private Notification buildForegroundNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new Notification.Builder(this, CHANNEL_FG)
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle("手表股票推送运行中")
                .setContentText("点击打开设置")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    public static void pushQuoteNotification(Context ctx, String title, String body) {
        createNotificationChannels(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        // 先清除旧通知再发送新通知，确保荣耀运动健康触发手表端同步刷新
        nm.cancel(QUOTE_NOTIFY_ID);

        Notification notification = new Notification.Builder(ctx, CHANNEL_QUOTE)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body.replace("\n", " | "))
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setWhen(System.currentTimeMillis())
                .build();

        nm.notify(QUOTE_NOTIFY_ID, notification);
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
