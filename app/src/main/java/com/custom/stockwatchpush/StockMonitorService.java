package com.custom.stockwatchpush;

import android.app.AlarmManager;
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
import android.os.PowerManager;
import android.os.SystemClock;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class StockMonitorService extends Service {

    public static final String PREFS_NAME = "stock_watch_prefs";
    public static final String KEY_WATCHLIST = "watchlist";
    public static final String KEY_INTERVAL = "interval_sec";
    public static final String KEY_THRESHOLD = "alert_threshold";
    public static final String KEY_TRADING_ONLY = "trading_only";
    public static final String KEY_ENABLED = "monitor_enabled";
    public static final String KEY_LAST_LOG = "last_log";
    public static final String KEY_PUSH_COUNT = "push_count";
    public static final String KEY_LAST_NOTIFY_ID = "last_notify_id";

    public static final String ACTION_START = "com.custom.stockwatchpush.START";
    public static final String ACTION_TICK = "com.custom.stockwatchpush.TICK";
    public static final String ACTION_STOP = "com.custom.stockwatchpush.STOP";
    public static final String ACTION_TEST_ONCE = "com.custom.stockwatchpush.TEST_ONCE";

    public static final String CHANNEL_FG = "stock_monitor_fg";
    public static final String CHANNEL_QUOTE = "stock_quote_push_v2";
    private static final int FG_NOTIFY_ID = 1001;
    private static final int ALARM_REQ_CODE = 3001;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public static boolean isEnabledInPrefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(KEY_ENABLED, false);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannels(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;

        if (ACTION_STOP.equals(action)) {
            setEnabled(false);
            cancelAlarm(this);
            saveLog("已手动停止监控");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (ACTION_TEST_ONCE.equals(action)) {
            executor.execute(() -> runFetchCycle(true));
            if (!isEnabledInPrefs(this)) {
                stopSelf();
            }
            return START_NOT_STICKY;
        }

        // 确保前台服务保活，防止系统回收
        Notification fgNotification = buildForegroundNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(FG_NOTIFY_ID, fgNotification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(FG_NOTIFY_ID, fgNotification);
        }

        if (ACTION_START.equals(action)) {
            setEnabled(true);
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putInt(KEY_PUSH_COUNT, 0).apply();
        }

        if (!isEnabledInPrefs(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        // 先预约下一次精确闹钟（息屏也能准时唤醒），再异步抓取当前行情
        scheduleNextAlarm(this);
        executor.execute(() -> runFetchCycle(false));
        return START_STICKY;
    }

    private void runFetchCycle(boolean force) {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock wl = null;
        try {
            if (pm != null) {
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StockWatchPush:FetchLock");
                wl.acquire(15_000L);
            }

            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            boolean tradingOnly = prefs.getBoolean(KEY_TRADING_ONLY, false);
            if (!force && tradingOnly && !StockQuoteFetcher.isTradingTime()) {
                saveLog("非交易时段，已跳过（" + nowTime() + "）");
                return;
            }

            String rawList = prefs.getString(KEY_WATCHLIST, MainActivity.DEFAULT_WATCHLIST);
            double threshold = prefs.getFloat(KEY_THRESHOLD, 3.0f);
            Map<String, String> watchlist = StockQuoteFetcher.parseWatchlist(rawList);

            StockQuoteFetcher.QuoteMessage msg = StockQuoteFetcher.fetch(watchlist, threshold);
            pushQuoteNotification(this, msg.title, msg.body);

            int count = prefs.getInt(KEY_PUSH_COUNT, 0) + 1;
            prefs.edit().putInt(KEY_PUSH_COUNT, count).apply();
            saveLog("已推送第 " + count + " 次（" + nowTime() + "）\n" + msg.title + "\n" + msg.body);
        } catch (Throwable t) {
            String err = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            saveLog("抓取失败（" + nowTime() + "）：" + err);
            if (force) {
                pushQuoteNotification(this, "行情获取失败", err);
            }
        } finally {
            if (wl != null && wl.isHeld()) {
                wl.release();
            }
        }
    }

    public static void scheduleNextAlarm(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        long intervalSec = Math.max(15, prefs.getLong(KEY_INTERVAL, 60));

        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent alarmIntent = new Intent(ctx, AlarmReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(
                ctx, ALARM_REQ_CODE, alarmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        long triggerAt = SystemClock.elapsedRealtime() + intervalSec * 1000L;
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
        }
    }

    public static void cancelAlarm(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent alarmIntent = new Intent(ctx, AlarmReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(
                ctx, ALARM_REQ_CODE, alarmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        am.cancel(pi);
    }

    private void setEnabled(boolean enabled) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    private void saveLog(String log) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putString(KEY_LAST_LOG, log).apply();
    }

    private String nowTime() {
        return new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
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
                .setContentText("点击打开设置或查看状态")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    public static void pushQuoteNotification(Context ctx, String title, String body) {
        createNotificationChannels(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        int lastId = prefs.getInt(KEY_LAST_NOTIFY_ID, 2000);
        int nextId = (lastId >= 2999) ? 2001 : (lastId + 1);
        prefs.edit().putInt(KEY_LAST_NOTIFY_ID, nextId).apply();

        // 移除上一条旧 ID，并用全新 ID 发送，避免被系统/荣耀运动健康合并吞掉
        if (lastId > 2000) {
            nm.cancel(lastId);
        }

        Notification notification = new Notification.Builder(ctx, CHANNEL_QUOTE)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body.replace("\n", " | "))
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setOnlyAlertOnce(false)
                .setAutoCancel(true)
                .setWhen(System.currentTimeMillis())
                .build();

        nm.notify(nextId, notification);
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
