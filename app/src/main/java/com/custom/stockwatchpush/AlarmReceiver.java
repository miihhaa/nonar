package com.custom.stockwatchpush;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!StockMonitorService.isEnabledInPrefs(context)) {
            return;
        }
        Intent serviceIntent = new Intent(context, StockMonitorService.class);
        serviceIntent.setAction(StockMonitorService.ACTION_TICK);
        context.startForegroundService(serviceIntent);
    }
}
