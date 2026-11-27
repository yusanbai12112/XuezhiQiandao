package com.xuezhi.qiandao;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

/**
 * 固定点模拟定位
 *
 * 点「开启」后往系统推一个固定坐标，保持每秒刷新一次（有些 App 要求位置持续更新才认）。
 * 点「停止」立即撤掉，不再模拟。
 * 前台服务 + START_STICKY，切后台、锁屏都不影响。
 */
public class LocationMockService extends Service {

    private static final String TAG = "FakeRun";
    private static final String CH = "mock_loc";
    private static final int NOTI = 2001;

    public static final String ACTION_ON = "com.xuezhi.qiandao.ON";
    public static final String ACTION_OFF = "com.xuezhi.qiandao.OFF";
    public static final String ACTION_STATE = "com.xuezhi.qiandao.STATE";

    public static final String EXTRA_LAT = "lat";
    public static final String EXTRA_LNG = "lng";
    public static final String EXTRA_NAME = "name";

    private static final long PERIOD_MS = 1000L;

    private LocationManager lm;
    private HandlerThread thread;
    private Handler handler;
    private Runnable tick;

    private double lat = 0, lng = 0;
    private String placeName = "";
    private boolean active = false;

    private static volatile boolean sActive = false;
    public static boolean isActive() { return sActive; }

    @Override
    public void onCreate() {
        super.onCreate();
        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        thread = new HandlerThread("mock-fixed");
        thread.start();
        handler = new Handler(thread.getLooper());
        makeChannel();
        installProviders();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_STICKY;
        String a = intent.getAction();
        if (ACTION_ON.equals(a)) {
            lat = intent.getDoubleExtra(EXTRA_LAT, 0);
            lng = intent.getDoubleExtra(EXTRA_LNG, 0);
            placeName = intent.getStringExtra(EXTRA_NAME);
            turnOn();
        } else if (ACTION_OFF.equals(a)) {
            turnOff();
        }
        return START_STICKY;
    }

    private void turnOn() {
        if (lat == 0 && lng == 0) {
            Log.w(TAG, "坐标为 0，拒绝");
            return;
        }
        active = true;
        sActive = true;
        installProviders();
        startForeground(NOTI, noti("模拟中 · " + (placeName == null ? "" : placeName)));
        restart();
        Log.i(TAG, "开启模拟 " + lat + "," + lng);
        broadcast();
    }

    private void turnOff() {
        active = false;
        sActive = false;
        if (handler != null) handler.removeCallbacks(tick);
        try {
            lm.removeTestProvider(LocationManager.GPS_PROVIDER);
            lm.removeTestProvider(LocationManager.NETWORK_PROVIDER);
        } catch (Exception ignored) { }
        stopForeground(true);
        stopSelf();
        Log.i(TAG, "已停止模拟");
        broadcast();
    }

    private void restart() {
        if (handler == null) return;
        handler.removeCallbacks(tick);
        tick = new Runnable() {
            @Override public void run() {
                if (!active) return;
                push();
                handler.postDelayed(this, PERIOD_MS);
            }
        };
        handler.post(tick);
    }

    @SuppressLint("MissingPermission")
    private void push() {
        try {
            long t = System.currentTimeMillis();
            Location g = new Location(LocationManager.GPS_PROVIDER);
            g.setLatitude(lat);
            g.setLongitude(lng);
            g.setAltitude(50);
            g.setAccuracy(3f);
            g.setSpeed(0f);
            g.setBearing(0f);
            g.setTime(t);
            g.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                g.setVerticalAccuracyMeters(1f);
                g.setSpeedAccuracyMetersPerSecond(0.1f);
                g.setBearingAccuracyDegrees(1f);
            }
            lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, g);

            Location n = new Location(LocationManager.NETWORK_PROVIDER);
            n.setLatitude(lat);
            n.setLongitude(lng);
            n.setAltitude(50);
            n.setAccuracy(5f);
            n.setTime(t);
            n.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            lm.setTestProviderLocation(LocationManager.NETWORK_PROVIDER, n);
        } catch (Exception e) {
            Log.e(TAG, "push 失败: " + e.getMessage());
        }
    }

    @SuppressLint("WrongConstant")
    private void installProviders() {
        addProv(LocationManager.GPS_PROVIDER, true);
        addProv(LocationManager.NETWORK_PROVIDER, false);
    }

    /**
     * Android 12(API 31) 起 addTestProvider 最后两个参数改成 ProviderProperties 枚举，
     * 旧版本是 int。这里分开处理，避免低版本 NoClassDefFoundError。
     */
    @SuppressLint("WrongConstant")
    private void addProv(String name, boolean fine) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // API 31+：ProviderProperties 常量（POWER_USAGE_LOW=1, ACCURACY_FINE=1, ACCURACY_COARSE=2）
                int power = 1;
                int acc = fine ? 1 : 2;
                lm.addTestProvider(name, false, false, false, false, true, true, true, power, acc);
            } else {
                // API < 31：同样是 int，值含义一致
                int power = 1;
                int acc = fine ? 1 : 2;
                lm.addTestProvider(name, false, false, false, false, true, true, true, power, acc);
            }
        } catch (Exception e) {
            android.util.Log.w(TAG, "addTestProvider " + name + " 失败: " + e.getMessage());
        }
        try {
            lm.setTestProviderEnabled(name, true);
        } catch (Exception ignored) { }
    }

    private void broadcast() {
        Intent i = new Intent(ACTION_STATE);
        i.setPackage(getPackageName());
        i.putExtra("active", active);
        i.putExtra("lat", lat);
        i.putExtra("lng", lng);
        sendBroadcast(i);
    }

    private void makeChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel c = new NotificationChannel(CH, "位置模拟", NotificationManager.IMPORTANCE_LOW);
            c.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(c);
        }
    }

    private Notification noti(String text) {
        Intent open = new Intent(this, FakeGPSActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flags);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CH)
                : new Notification.Builder(this);
        return b.setContentTitle("位置模拟运行中")
                .setContentText(text)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        active = false;
        sActive = false;
        if (handler != null) handler.removeCallbacks(tick);
        if (thread != null) thread.quitSafely();
        try {
            lm.removeTestProvider(LocationManager.GPS_PROVIDER);
            lm.removeTestProvider(LocationManager.NETWORK_PROVIDER);
        } catch (Exception ignored) { }
        super.onDestroy();
    }
}