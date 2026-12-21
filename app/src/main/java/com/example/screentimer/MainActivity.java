package com.example.screentimer;

import android.app.Activity;
import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Calendar;

public class MainActivity extends Activity {
    private TextView statusText;
    private TextView morningText;
    private TextView eveningText;
    private Button permButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(64, 96, 64, 64);
        root.setBackgroundColor(Color.parseColor("#F5F6F8"));

        TextView title = new TextView(this);
        title.setText("今日螢幕開啟時間");
        title.setTextSize(24);
        title.setTextColor(Color.BLACK);
        root.addView(title);

        statusText = new TextView(this);
        statusText.setTextSize(14);
        statusText.setPadding(0, 24, 0, 16);
        root.addView(statusText);

        permButton = new Button(this);
        permButton.setText("前往開啟「使用情況存取權」");
        permButton.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        root.addView(permButton);

        morningText = makeCard(root);
        eveningText = makeCard(root);

        Button refreshBtn = new Button(this);
        refreshBtn.setText("重新整理");
        refreshBtn.setOnClickListener(v -> updateStats());
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        btnParams.topMargin = 48;
        root.addView(refreshBtn, btnParams);

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStats();
    }

    private TextView makeCard(LinearLayout parent) {
        TextView card = new TextView(this);
        card.setTextSize(20);
        card.setTextColor(Color.parseColor("#111827"));
        card.setBackgroundColor(Color.WHITE);
        card.setPadding(48, 48, 48, 48);
        card.setGravity(Gravity.START);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = 36;
        parent.addView(card, params);
        return card;
    }

    private boolean hasUsagePermission() {
        AppOpsManager appOps = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
        int mode = appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    private void updateStats() {
        if (!hasUsagePermission()) {
            statusText.setText("尚未授權：請先點下方按鈕，找到「時段螢幕計時」並打開開關");
            permButton.setVisibility(Button.VISIBLE);
            morningText.setText("上午 (06:00–12:00)\n等待授權");
            eveningText.setText("晚上 (18:00–24:00)\n等待授權");
            return;
        }

        statusText.setText("已取得權限（跨時段會自動切開計算）");
        permButton.setVisibility(Button.GONE);

        long morningMs = calcScreenOnMillis(6, 12);
        long eveningMs = calcScreenOnMillis(18, 24);

        morningText.setText("上午 (06:00–12:00)\n" + formatDuration(morningMs));
        eveningText.setText("晚上 (18:00–24:00)\n" + formatDuration(eveningMs));
    }

    private long todayHourMillis(int hour) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.HOUR_OF_DAY, hour);
        return cal.getTimeInMillis();
    }

    private long calcScreenOnMillis(int startHour, int endHour) {
        long now = System.currentTimeMillis();
        long windowStart = todayHourMillis(startHour);
        long windowEnd = Math.min(todayHourMillis(endHour), now);
        if (windowEnd <= windowStart) {
            return 0L;
        }

        UsageStatsManager usm = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
        UsageEvents events = usm.queryEvents(windowStart - 6 * 3600_000L, windowEnd);
        UsageEvents.Event event = new UsageEvents.Event();

        long activeStart = -1L;
        long total = 0L;

        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            long t = event.getTimeStamp();
            int type = event.getEventType();

            if (type == UsageEvents.Event.SCREEN_INTERACTIVE) {
                activeStart = t;
            } else if (type == UsageEvents.Event.SCREEN_NON_INTERACTIVE && activeStart != -1L) {
                long s = Math.max(activeStart, windowStart);
                long e = Math.min(t, windowEnd);
                if (e > s) {
                    total += (e - s);
                }
                activeStart = -1L;
            }
        }

        if (activeStart != -1L) {
            long s = Math.max(activeStart, windowStart);
            if (windowEnd > s) {
                total += (windowEnd - s);
            }
        }
        return total;
    }

    private String formatDuration(long ms) {
        long totalMin = ms / 60_000L;
        long hours = totalMin / 60;
        long mins = totalMin % 60;
        return hours + " 小時 " + mins + " 分鐘";
    }
}
