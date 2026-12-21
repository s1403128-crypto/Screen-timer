package com.example.screentimer;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String PREFS_NAME = "screen_timer_prefs";
    private static final String KEY_SLOTS = "slots_json";
    private static final String KEY_NOTIFIED = "notified_flags";
    private static final String CHANNEL_ID = "slot_limit_alerts";
    private static final int[] THRESHOLDS_MIN = {30, 20, 10, 5, 0};

    private TextView statusText;
    private Button usagePermBtn;
    private Button notifPermBtn;
    private LinearLayout cardsContainer;

    static class Slot {
        String id;
        String name;
        int startMin;
        int endMin;
        int limitMin;

        Slot(String id, String name, int startMin, int endMin, int limitMin) {
            this.id = id;
            this.name = name;
            this.startMin = startMin;
            this.endMin = endMin;
            this.limitMin = limitMin;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ensureChannel(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#F5F6F8"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(56, 84, 56, 84);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("自訂時段螢幕計時");
        title.setTextSize(24);
        title.setTextColor(Color.parseColor("#111827"));
        root.addView(title);

        statusText = new TextView(this);
        statusText.setTextSize(14);
        statusText.setTextColor(Color.parseColor("#4B5563"));
        statusText.setPadding(0, 16, 0, 16);
        root.addView(statusText);

        usagePermBtn = new Button(this);
        usagePermBtn.setText("前往開啟「使用情況存取權」");
        usagePermBtn.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        root.addView(usagePermBtn);

        notifPermBtn = new Button(this);
        notifPermBtn.setText("開啟提醒通知權限");
        notifPermBtn.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        });
        root.addView(notifPermBtn);

        cardsContainer = new LinearLayout(this);
        cardsContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(cardsContainer);

        Button addBtn = new Button(this);
        addBtn.setText("＋ 新增時段");
        addBtn.setOnClickListener(v -> showSlotDialog(null));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        addParams.topMargin = 40;
        root.addView(addBtn, addParams);

        Button refreshBtn = new Button(this);
        refreshBtn.setText("重新整理並同步提醒");
        refreshBtn.setOnClickListener(v -> {
            checkAndSchedule(this);
            renderUI();
        });
        LinearLayout.LayoutParams refParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        refParams.topMargin = 16;
        root.addView(refreshBtn, refParams);

        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkAndSchedule(this);
        renderUI();
    }

    private void renderUI() {
        boolean hasUsage = hasUsagePermission(this);
        boolean hasNotif = hasNotifPermission(this);

        usagePermBtn.setVisibility(hasUsage ? Button.GONE : Button.VISIBLE);
        notifPermBtn.setVisibility(hasNotif ? Button.GONE : Button.VISIBLE);

        if (!hasUsage) {
            statusText.setText("請先開啟「使用情況存取權」，才能讀取各時段亮屏時間");
        } else if (!hasNotif) {
            statusText.setText("已可計時；開啟通知權限後，剩 30/20/10/5/0 分鐘會跳提醒");
        } else {
            statusText.setText("提醒已啟用：每個時段剩 30、20、10、5、0 分鐘時通知");
        }

        cardsContainer.removeAllViews();
        List<Slot> slots = loadSlots(this);
        long now = System.currentTimeMillis();

        for (Slot slot : slots) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(Color.WHITE);
            card.setPadding(44, 40, 44, 36);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.topMargin = 28;
            cardsContainer.addView(card, cp);

            TextView header = new TextView(this);
            header.setText(slot.name + "  (" + formatClock(slot.startMin) + "–" + formatClock(slot.endMin) + ")");
            header.setTextSize(18);
            header.setTextColor(Color.parseColor("#111827"));
            card.addView(header);

            long usedMs = hasUsage ? calcUsedMillisForSlot(this, slot, now) : 0L;
            long limitMs = slot.limitMin * 60_000L;
            long remainMs = Math.max(0L, limitMs - usedMs);

            TextView detail = new TextView(this);
            if (!hasUsage) {
                detail.setText("等待授權中  |  上限 " + slot.limitMin + " 分鐘");
            } else if (usedMs >= limitMs) {
                detail.setText("已用 " + formatDuration(usedMs) + "  |  已超過上限 (" + slot.limitMin + " 分鐘)");
                detail.setTextColor(Color.parseColor("#DC2626"));
            } else {
                detail.setText("已用 " + formatDuration(usedMs) + "  |  還剩 " + formatDuration(remainMs));
                detail.setTextColor(Color.parseColor("#374151"));
            }
            detail.setTextSize(15);
            detail.setPadding(0, 14, 0, 14);
            card.addView(detail);

            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(Math.max(1, slot.limitMin * 60));
            bar.setProgress((int) Math.min(bar.getMax(), usedMs / 1000L));
            card.addView(bar);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            ap.topMargin = 16;
            card.addView(actions, ap);

            Button editBtn = new Button(this);
            editBtn.setText("編輯");
            editBtn.setOnClickListener(v -> showSlotDialog(slot));
            actions.addView(editBtn);

            Button delBtn = new Button(this);
            delBtn.setText("刪除");
            delBtn.setOnClickListener(v -> {
                List<Slot> updated = loadSlots(this);
                updated.removeIf(s -> s.id.equals(slot.id));
                saveSlots(this, updated);
                checkAndSchedule(this);
                renderUI();
            });
            actions.addView(delBtn);
        }
    }

    private void showSlotDialog(Slot existing) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(56, 32, 56, 16);

        EditText nameEt = makeInput(form, "時段名稱（例如：上午、晚上）",
                existing != null ? existing.name : "新時段", InputType.TYPE_CLASS_TEXT);
        EditText startEt = makeInput(form, "開始時間（24小時制 HH:mm）",
                existing != null ? formatClock(existing.startMin) : "13:00", InputType.TYPE_CLASS_DATETIME);
        EditText endEt = makeInput(form, "結束時間（24小時制 HH:mm，可跨夜）",
                existing != null ? formatClock(existing.endMin) : "17:00", InputType.TYPE_CLASS_DATETIME);
        EditText limitEt = makeInput(form, "使用上限（分鐘）",
                existing != null ? String.valueOf(existing.limitMin) : "60", InputType.TYPE_CLASS_NUMBER);

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "新增時段" : "編輯時段")
                .setView(form)
                .setPositiveButton("儲存", (dialog, which) -> {
                    String name = nameEt.getText().toString().trim();
                    if (name.isEmpty()) name = "未命名時段";
                    int startMin = parseClock(startEt.getText().toString().trim(), 6 * 60);
                    int endMin = parseClock(endEt.getText().toString().trim(), 12 * 60);
                    int limitMin;
                    try {BroadcastReceiver {
@Override
public void onReceive(Context context, Intent intent) {
checkAndSchedule(context);
}
}
}
