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
import java.util.Locale;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;
public class MainActivity extends Activity {
private static final String PREFS_NAME = "screen_timer_prefs";
private static final String KEY_SLOTS = "slots_json";
private static final String KEY_NOTIFIED = "notified_flags";
private static final String CHANNEL_ID = "slot_limit_alerts";
private TextView statusText;
private Button usagePermBtn;
private Button notifPermBtn;
private Button exactAlarmBtn;
private LinearLayout cardsContainer;
static class Slot {
String id;
String name;
int startMin;
int endMin;
int limitMin;
ArrayList<Integer> remindBeforeMins;

Slot(String id, String name, int startMin, int endMin, int limitMin, ArrayList<Integer> reminders) {
this.id = id;
this.name = name;
this.startMin = startMin;
this.endMin = endMin;
this.limitMin = limitMin;
this.remindBeforeMins = reminders == null ? new ArrayList<Integer>() : new ArrayList<Integer>(reminders);
}
Slot(String id, String name, int startMin, int endMin, int limitMin) {
this(id, name, startMin, endMin, limitMin, new ArrayList<Integer>());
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
ArrayList perms = new ArrayList();
perms.add(Manifest.permission.POST_NOTIFICATIONS);
requestPermissions((String[]) perms.toArray(new String[0]), 101);
}
});
root.addView(notifPermBtn);
exactAlarmBtn = new Button(this);
exactAlarmBtn.setText("開啟精確鬧鐘權限");
exactAlarmBtn.setOnClickListener(v -> {
if (Build.VERSION.SDK_INT >= 31) {
try {
startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM));
} catch (Exception e) {
startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
android.net.Uri.parse("package:" + getPackageName())));
}
}
});
root.addView(exactAlarmBtn);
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
boolean hasExactAlarm = canScheduleExactAlarms(this);
usagePermBtn.setVisibility(hasUsage ? Button.GONE : Button.VISIBLE);
notifPermBtn.setVisibility(hasNotif ? Button.GONE : Button.VISIBLE);
exactAlarmBtn.setVisibility(hasExactAlarm ? Button.GONE : Button.VISIBLE);
if (!hasUsage) {
statusText.setText("請先開啟「使用情況存取權」，才能讀取各時段亮屏時間");
} else if (!hasNotif) {
statusText.setText("已可計時；開啟通知權限後，會依各時段設定發送提醒");
} else {
statusText.setText(hasExactAlarm
? "提醒已啟用：每個時段依預設及自訂提前時間通知"
: "目前使用非精確鬧鐘；開啟精確鬧鐘權限可改善提醒準時度");
}
cardsContainer.removeAllViews();
ArrayList slots = loadSlots(this);
long now = System.currentTimeMillis();
for (int i = 0; i < slots.size(); i++) {
final Slot slot = (Slot) slots.get(i);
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
TextView reminderInfo = new TextView(this);
if (slot.remindBeforeMins.isEmpty()) {
reminderInfo.setText("自訂提醒：未設定");
} else {
StringBuilder reminderText = new StringBuilder("自訂提醒：");
for (int r = 0; r < slot.remindBeforeMins.size(); r++) {
if (r > 0) reminderText.append("、");
reminderText.append("上限前 ").append(slot.remindBeforeMins.get(r)).append(" 分鐘");
}
reminderInfo.setText(reminderText.toString());
}
reminderInfo.setTextSize(13);
reminderInfo.setTextColor(Color.parseColor("#6B7280"));
reminderInfo.setPadding(0, 6, 0, 0);
card.addView(reminderInfo);
long usedMs = hasUsage ? calcUsedMillisForSlot(this, slot, now) : 0L;
long limitMs = slot.limitMin * 60000L;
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
ArrayList current = loadSlots(this);
ArrayList updated = new ArrayList();
for (int j = 0; j < current.size(); j++) {
Slot item = (Slot) current.get(j);
if (!item.id.equals(slot.id)) {
updated.add(item);
}
}
saveSlots(this, updated);
checkAndSchedule(this);
renderUI();
});
actions.addView(delBtn);
}
}
private void showSlotDialog(final Slot existing) {
LinearLayout form = new LinearLayout(this);
form.setOrientation(LinearLayout.VERTICAL);
form.setPadding(40, 24, 40, 16);
final EditText nameEt = makeInput(form, "時段名稱（例如：上午、晚上）",
existing != null ? existing.name : "新時段", InputType.TYPE_CLASS_TEXT);
final EditText startEt = makeInput(form, "開始時間（24小時制 HH:mm）",
existing != null ? formatClock(existing.startMin) : "13:00", InputType.TYPE_CLASS_DATETIME);
final EditText endEt = makeInput(form, "結束時間（24小時制 HH:mm，可跨夜）",
existing != null ? formatClock(existing.endMin) : "17:00", InputType.TYPE_CLASS_DATETIME);
final EditText limitEt = makeInput(form, "使用上限（分鐘）",
existing != null ? String.valueOf(existing.limitMin) : "60", InputType.TYPE_CLASS_NUMBER);

TextView reminderTitle = new TextView(this);
reminderTitle.setText("自訂提醒（最多 5 個；填寫距離上限還有幾分鐘時提醒）");
reminderTitle.setTextSize(14);
reminderTitle.setPadding(0, 22, 0, 8);
form.addView(reminderTitle);

LinearLayout reminderContainer = new LinearLayout(this);
reminderContainer.setOrientation(LinearLayout.VERTICAL);
form.addView(reminderContainer);

final ArrayList<EditText> reminderInputs = new ArrayList<EditText>();
if (existing != null) {
for (Integer value : existing.remindBeforeMins) {
if (reminderInputs.size() < 5) {
EditText et = new EditText(this);
et.setInputType(InputType.TYPE_CLASS_NUMBER);
et.setSingleLine(true);
et.setHint("上限前幾分鐘");
et.setText(String.valueOf(value));
reminderInputs.add(et);
}
}
}

final Runnable[] refreshRows = new Runnable[1];
refreshRows[0] = () -> {
// 先把 EditText 從舊 row 脫離，再重建列；否則第二次新增時
// 會因為同一個 View 已經有 parent 而觸發 IllegalStateException。
for (int child = 0; child < reminderContainer.getChildCount(); child++) {
android.view.View oldRow = reminderContainer.getChildAt(child);
if (oldRow instanceof LinearLayout) {
((LinearLayout) oldRow).removeAllViews();
}
}
reminderContainer.removeAllViews();
for (int i = 0; i < reminderInputs.size(); i++) {
final int index = i;
LinearLayout row = new LinearLayout(this);
row.setOrientation(LinearLayout.HORIZONTAL);
row.setGravity(Gravity.CENTER_VERTICAL);
EditText et = reminderInputs.get(i);
LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(0,
LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
row.addView(et, ep);
Button removeBtn = new Button(this);
removeBtn.setText("刪除");
removeBtn.setOnClickListener(v -> {
reminderInputs.remove(index);
refreshRows[0].run();
});
row.addView(removeBtn);
reminderContainer.addView(row);
}
};
refreshRows[0].run();

Button addReminderBtn = new Button(this);
addReminderBtn.setText("＋ 新增自訂提醒");
addReminderBtn.setOnClickListener(v -> {
if (reminderInputs.size() >= 5) {
android.widget.Toast.makeText(this, "每個時段最多設定 5 個自訂提醒", android.widget.Toast.LENGTH_SHORT).show();
return;
}
EditText et = new EditText(this);
et.setInputType(InputType.TYPE_CLASS_NUMBER);
et.setSingleLine(true);
et.setHint("上限前幾分鐘");
reminderInputs.add(et);
refreshRows[0].run();
});
form.addView(addReminderBtn);

ScrollView dialogScroll = new ScrollView(this);
dialogScroll.setFillViewport(true);
dialogScroll.addView(form);

AlertDialog dialog = new AlertDialog.Builder(this)
.setTitle(existing == null ? "新增時段" : "編輯時段")
.setView(dialogScroll)
.setPositiveButton("儲存", null)
.setNegativeButton("取消", null)
.create();

dialog.setOnShowListener(v -> {
Button saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
saveButton.setOnClickListener(view -> {
String name = nameEt.getText().toString().trim();
if (name.isEmpty()) name = "未命名時段";
int startMin = parseClock(startEt.getText().toString().trim(), 6 * 60);
int endMin = parseClock(endEt.getText().toString().trim(), 12 * 60);
int limitMin;
try {
limitMin = Integer.parseInt(limitEt.getText().toString().trim());
if (limitMin < 1) throw new NumberFormatException();
} catch (Exception e) {
limitEt.setError("請輸入大於 0 的整數");
return;
}
ArrayList<Integer> reminders = new ArrayList<Integer>();
for (int i = 0; i < reminderInputs.size(); i++) {
String raw = reminderInputs.get(i).getText().toString().trim();
if (raw.isEmpty()) {
reminderInputs.get(i).setError("請輸入分鐘數");
return;
}
int minutes;
try {
minutes = Integer.parseInt(raw);
} catch (Exception e) {
reminderInputs.get(i).setError("請輸入有效整數");
return;
}
if (minutes <= 0 || minutes >= limitMin) {
reminderInputs.get(i).setError("必須大於 0 且小於使用上限");
return;
}
if (reminders.contains(Integer.valueOf(minutes))) {
reminderInputs.get(i).setError("提醒時間不可重複");
return;
}
reminders.add(Integer.valueOf(minutes));
}
java.util.Collections.sort(reminders, java.util.Collections.reverseOrder());

ArrayList list = loadSlots(this);
if (existing == null) {
list.add(new Slot(UUID.randomUUID().toString(), name, startMin, endMin, limitMin, reminders));
} else {
for (int i = 0; i < list.size(); i++) {
Slot s = (Slot) list.get(i);
if (s.id.equals(existing.id)) {
s.name = name;
s.startMin = startMin;
s.endMin = endMin;
s.limitMin = limitMin;
s.remindBeforeMins = new ArrayList<Integer>(reminders);
break;
}
}
}
saveSlots(this, list);
checkAndSchedule(this);
renderUI();
dialog.dismiss();
});
});
dialog.show();
}

private EditText makeInput(LinearLayout parent, String label, String value, int inputType) {
TextView tv = new TextView(this);
tv.setText(label);
tv.setTextSize(13);
tv.setPadding(0, 18, 0, 6);
parent.addView(tv);
EditText et = new EditText(this);
et.setText(value);
et.setInputType(inputType);
parent.addView(et);
return et;
}
private static int parseClock(String text, int fallback) {
try {
String clean = text.replace("：", ":").trim();
int colon = clean.indexOf(':');
int h;
int m = 0;
if (colon >= 0) {
h = Integer.parseInt(clean.substring(0, colon).trim());
m = Integer.parseInt(clean.substring(colon + 1).trim());
} else {
h = Integer.parseInt(clean);
}
h = Math.max(0, Math.min(24, h));
m = Math.max(0, Math.min(59, m));
if (h == 24) {
m = 0;
}
return h * 60 + m;
} catch (Exception e) {
return fallback;
}
}
private static String formatClock(int totalMin) {
if (totalMin == 24 * 60) {
return "24:00";
}
int h = (totalMin / 60) % 24;
int m = totalMin % 60;
return String.format(Locale.US, "%02d:%02d", h, m);
}
private static String formatDuration(long ms) {
long totalSec = ms / 1000L;
long totalMin = totalSec / 60L;
long hours = totalMin / 60L;
long mins = totalMin % 60L;
if (hours > 0) {
return hours + " 小時 " + mins + " 分";
}
return mins + " 分 " + (totalSec % 60L) + " 秒";
}
private static ArrayList loadSlots(Context ctx) {
SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
String raw = prefs.getString(KEY_SLOTS, null);
ArrayList list = new ArrayList();
if (raw == null) {
list.add(new Slot("default_am", "上午", 6 * 60, 12 * 60, 60));
list.add(new Slot("default_pm", "晚上", 18 * 60, 24 * 60, 90));
saveSlots(ctx, list);
return list;
}
try {
JSONArray arr = new JSONArray(raw);
for (int i = 0; i < arr.length(); i++) {
JSONObject o = arr.getJSONObject(i);
int limit = Math.max(1, o.optInt("limitMin", 60));
ArrayList<Integer> reminders = new ArrayList<Integer>();
JSONArray reminderArray = o.optJSONArray("remindBeforeMins");
if (reminderArray != null) {
for (int j = 0; j < reminderArray.length() && reminders.size() < 5; j++) {
int value = reminderArray.optInt(j, 0);
if (value > 0 && value < limit && !reminders.contains(Integer.valueOf(value))) {
reminders.add(Integer.valueOf(value));
}
}
} else {
// 舊版資料相容：將單一提醒遷移成新清單。
int oldValue = o.optInt("remindBeforeMin", 0);
if (oldValue > 0 && oldValue < limit) reminders.add(Integer.valueOf(oldValue));
}
list.add(new Slot(
o.getString("id"),
o.getString("name"),
o.getInt("startMin"),
o.getInt("endMin"),
limit,
reminders));
}
} catch (Exception ignored) {
}
return list;
}
private static void saveSlots(Context ctx, ArrayList list) {
JSONArray arr = new JSONArray();
try {
for (int i = 0; i < list.size(); i++) {
Slot s = (Slot) list.get(i);
JSONObject o = new JSONObject();
o.put("id", s.id);
o.put("name", s.name);
o.put("startMin", s.startMin);
o.put("endMin", s.endMin);
o.put("limitMin", s.limitMin);
JSONArray reminders = new JSONArray();
for (Integer value : s.remindBeforeMins) reminders.put(value.intValue());
o.put("remindBeforeMins", reminders);
arr.put(o);
}
} catch (Exception ignored) {
}
ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
.edit()
.putString(KEY_SLOTS, arr.toString())
.apply();
}
private static long windowStartMs(Slot slot, long now) {
Calendar base = Calendar.getInstance();
base.setTimeInMillis(now);
base.set(Calendar.HOUR_OF_DAY, 0);
base.set(Calendar.MINUTE, 0);
base.set(Calendar.SECOND, 0);
base.set(Calendar.MILLISECOND, 0);
long midnight = base.getTimeInMillis();
int sMin = slot.startMin;
int eMin = slot.endMin;
if (eMin <= sMin) {
eMin += 24 * 60;
}
long s0 = midnight + sMin * 60000L;
long e0 = midnight + eMin * 60000L;
long dayMs = 24 * 3600000L;
if (now < s0 && now >= s0 - dayMs && now <= e0 - dayMs) {
return s0 - dayMs;
}
return s0;
}
private static long windowEndMs(Slot slot, long now) {
int sMin = slot.startMin;
int eMin = slot.endMin;
if (eMin <= sMin) {
eMin += 24 * 60;
}
return windowStartMs(slot, now) + (eMin - sMin) * 60000L;
}
private static long calcUsedMillisForSlot(Context ctx, Slot slot, long now) {
long windowStart = windowStartMs(slot, now);
long windowEnd = Math.min(windowEndMs(slot, now), now);
if (windowEnd <= windowStart) {
return 0L;
}
UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
UsageEvents events = usm.queryEvents(windowStart - 6 * 3600000L, windowEnd);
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
private static boolean hasUsagePermission(Context ctx) {
AppOpsManager appOps = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
int mode = appOps.checkOpNoThrow(
AppOpsManager.OPSTR_GET_USAGE_STATS,
Process.myUid(),
ctx.getPackageName());
return mode == AppOpsManager.MODE_ALLOWED;
}
private static boolean hasNotifPermission(Context ctx) {
if (Build.VERSION.SDK_INT < 33) {
return true;
}
return ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
== PackageManager.PERMISSION_GRANTED;
}
private static void ensureChannel(Context ctx) {
NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
NotificationChannel ch = new NotificationChannel(
CHANNEL_ID, "時段額度提醒", NotificationManager.IMPORTANCE_HIGH);
nm.createNotificationChannel(ch);
}
private static boolean canScheduleExactAlarms(Context ctx) {
if (Build.VERSION.SDK_INT < 31) {
return true;
}
AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
return am != null && am.canScheduleExactAlarms();
}
static void checkAndSchedule(Context ctx) {
ensureChannel(ctx);
long now = System.currentTimeMillis();
ArrayList slots = loadSlots(ctx);
long nextCheckDelayMs = 15 * 60000L;
if (hasUsagePermission(ctx)) {
SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
JSONObject flags;
try {
flags = new JSONObject(prefs.getString(KEY_NOTIFIED, "{}"));
} catch (Exception e) {
flags = new JSONObject();
}
SimpleDateFormat dayFmt = new SimpleDateFormat("yyyyMMdd", Locale.US);
for (int i = 0; i < slots.size(); i++) {
Slot slot = (Slot) slots.get(i);
long wStart = windowStartMs(slot, now);
long wEnd = windowEndMs(slot, now);
if (now < wStart) {
nextCheckDelayMs = Math.min(nextCheckDelayMs, wStart - now + 5000L);
continue;
}
if (now > wEnd) continue;

long usedMs = calcUsedMillisForSlot(ctx, slot, now);
long limitMs = slot.limitMin * 60000L;
long remainMs = limitMs - usedMs;
ArrayList<Integer> thresholds = new ArrayList<Integer>(slot.remindBeforeMins);
thresholds.add(Integer.valueOf(0)); // 時間到提醒固定保留
String dayKey = dayFmt.format(new Date(wStart));

for (int k = 0; k < thresholds.size(); k++) {
int th = thresholds.get(k).intValue();
if (th < 0 || th >= slot.limitMin && th != 0) continue;
long thMs = th * 60000L;
String flagKey = dayKey + "_" + slot.id + "_" + th;
try {
if (remainMs <= thMs && !flags.optBoolean(flagKey, false)) {
flags.put(flagKey, true);
String title = th == 0
? "「" + slot.name + "」時段時間到囉！"
: "「" + slot.name + "」即將達到使用上限";
String body = th == 0
? "已達到設定的 " + slot.limitMin + " 分鐘上限。"
: "距離使用上限還有約 " + th + " 分鐘。";
sendNotification(ctx, flagKey.hashCode(), title, body);
} else if (remainMs > thMs) {
long untilHit = remainMs - thMs;
nextCheckDelayMs = Math.min(nextCheckDelayMs, Math.max(1000L, untilHit + 1000L));
}
} catch (Exception ignored) {
}
}
}
prefs.edit().putString(KEY_NOTIFIED, flags.toString()).apply();
}
nextCheckDelayMs = Math.max(1000L, Math.min(nextCheckDelayMs, 5 * 60000L));
AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
Intent intent = new Intent(ctx, CheckReceiver.class);
PendingIntent pi = PendingIntent.getBroadcast(
ctx, 777, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
if (Build.VERSION.SDK_INT < 31 || canScheduleExactAlarms(ctx)) {
am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + nextCheckDelayMs, pi);
} else {
am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + nextCheckDelayMs, pi);
}
}
private static void sendNotification(Context ctx, int id, String title, String body) {
if (!hasNotifPermission(ctx)) {
return;
}
NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
Notification n = new Notification.Builder(ctx, CHANNEL_ID)
.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
.setContentTitle(title)
.setContentText(body)
.setAutoCancel(true)
.build();
nm.notify(id, n);
}
public static class CheckReceiver extends BroadcastReceiver {
@Override
public void onReceive(Context context, Intent intent) {
checkAndSchedule(context);
}
}
}
