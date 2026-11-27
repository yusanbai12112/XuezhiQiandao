package com.xuezhi.qiandao;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import org.osmdroid.config.Configuration;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;

public class FakeGPSActivity extends AppCompatActivity {

    private MapView preview;
    private Marker marker;
    private TextView tvState, tvActiveTag, tvName, tvCoord;
    private android.view.View dot;

    private double lat = 0, lng = 0;
    private String placeName = "";
    private String placeAddr = "";
    private boolean permDialogShown = false;


    // ---------------- 选点返回 ----------------
    private final ActivityResultLauncher<Intent> picker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            res -> {
                if (res.getResultCode() != RESULT_OK || res.getData() == null) return;
                double la = res.getData().getDoubleExtra(MapPickerActivity.EXTRA_LAT, 0);
                double ln = res.getData().getDoubleExtra(MapPickerActivity.EXTRA_LNG, 0);
                if (la == 0 && ln == 0) return;
                String nm = res.getData().getStringExtra(MapPickerActivity.EXTRA_NAME);
                String ad = res.getData().getStringExtra(MapPickerActivity.EXTRA_ADDRESS);
                setCurrent(la, ln, nm == null ? "" : nm, ad == null ? "" : ad);
                // 选完问一句要不要存
                if (nm == null || nm.isEmpty()) askSaveAfterPick(la, ln, ad == null ? "" : ad);
            });

    // ---------------- 预设页返回 ----------------
    private final ActivityResultLauncher<Intent> presetLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            res -> {
                if (res.getResultCode() != RESULT_OK || res.getData() == null) return;
                double la = res.getData().getDoubleExtra(PresetActivity.EXTRA_PICK_LAT, 0);
                double ln = res.getData().getDoubleExtra(PresetActivity.EXTRA_PICK_LNG, 0);
                String nm = res.getData().getStringExtra(PresetActivity.EXTRA_PICK_NAME);
                String ad = res.getData().getStringExtra(PresetActivity.EXTRA_PICK_ADDR);
                if (la == 0 && ln == 0) return;
                setCurrent(la, ln, nm == null ? "" : nm, ad == null ? "" : ad);
                Toast.makeText(this, "已切换到 " + (nm == null ? "预设" : nm), Toast.LENGTH_SHORT).show();
            });

    /** 从系统设置返回后自动重检权限 */
    private final ActivityResultLauncher<Intent> settingsLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            res -> {
                permDialogShown = false;
                if (hasMockPermission()) {
                    Toast.makeText(this, "权限已生效", Toast.LENGTH_SHORT).show();
                }
                renderState(LocationMockService.isActive());
                if (!hasMockPermission()) checkPermissionAndGuide(true);
            });

    private final BroadcastReceiver stateRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            renderState(i.getBooleanExtra("active", false));
        }
    };

    /** 强制简体中文，不受系统语言影响 */
    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        android.content.res.Configuration cfg =
                new android.content.res.Configuration(newBase.getResources().getConfiguration());
        cfg.setLocale(java.util.Locale.SIMPLIFIED_CHINESE);
        super.attachBaseContext(newBase.createConfigurationContext(cfg));
    }
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Configuration.getInstance().load(this, getSharedPreferences("osmdroid", MODE_PRIVATE));
        Configuration.getInstance().setUserAgentValue(getPackageName());
        setContentView(R.layout.activity_fake_gps);

        dot = findViewById(R.id.dot);
        tvState = findViewById(R.id.tv_state);
        tvActiveTag = findViewById(R.id.tv_active_tag);
        tvName = findViewById(R.id.tv_place_name);
        tvCoord = findViewById(R.id.tv_coord);
        preview = findViewById(R.id.preview_map);

        setupPreview();

        findViewById(R.id.preview_box).setOnClickListener(v -> openPicker());
        findViewById(R.id.btn_pick).setOnClickListener(v -> openPicker());
        findViewById(R.id.btn_presets).setOnClickListener(v ->
                presetLauncher.launch(new Intent(this, PresetActivity.class)));
        findViewById(R.id.btn_on).setOnClickListener(v -> startMock());
        findViewById(R.id.btn_off).setOnClickListener(v -> stopMock());

        PlaceStore.Place last = PlaceStore.loadLast(this);
        if (last != null && (last.lat != 0 || last.lng != 0)) {
            setCurrent(last.lat, last.lng, last.name, last.address);
        }
    }

    private void setupPreview() {
        preview.setTileSource(new com.xuezhi.qiandao.TileHd());
        preview.setMultiTouchControls(false);
        preview.setBuiltInZoomControls(false);
        preview.setClickable(false);
        preview.setFocusable(false);
        preview.getController().setZoom(16.0);
        double[] real = realLocation();
        if (real != null) preview.getController().setCenter(new GeoPoint(real[0], real[1]));
        else preview.getController().setCenter(new GeoPoint(38.8747, 121.5250));
        marker = new Marker(preview);
        marker.setIcon(getResources().getDrawable(R.drawable.ic_pin));
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        preview.getOverlays().add(marker);
    }

    private double[] realLocation() {
        try {
            android.location.LocationManager lm =
                    (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
            android.location.Location best = null;
            for (String p : new String[]{android.location.LocationManager.GPS_PROVIDER,
                    android.location.LocationManager.NETWORK_PROVIDER}) {
                try {
                    android.location.Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (SecurityException ignored) { }
            }
            if (best != null) return new double[]{best.getLatitude(), best.getLongitude()};
        } catch (Exception ignored) { }
        return null;
    }

    // ---------------- 权限 ----------------

    private boolean hasMockPermission() {
        try {
            AppOpsManager am = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            return am.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION,
                    android.os.Process.myUid(), getPackageName()) == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) { return false; }
    }

    private void checkPermissionAndGuide(boolean force) {
        if (hasMockPermission()) {
            permDialogShown = false;
            renderState(LocationMockService.isActive());
            return;
        }
        setDot("#E3A008");
        tvState.setText("模拟位置权限未开启");
        tvState.setTextColor(Color.parseColor("#E3A008"));
        tvActiveTag.setText("");

        if (!force && permDialogShown) return;
        permDialogShown = true;

        new AlertDialog.Builder(this)
                .setTitle("需要「模拟位置信息应用」权限")
                .setMessage("模拟定位要求把本应用选为「模拟位置信息应用」。\n\n"
                        + "如果之前设过又失效了（系统更新、切过应用），按下面步骤重新选一次。\n\n"
                        + "1. 打开「开发者选项」\n"
                        + "   （设置 → 关于手机 → 连点版本号 7 次）\n"
                        + "2. 找到「选择模拟位置信息应用」\n"
                        + "3. 选「位置模拟」")
                .setPositiveButton("去开发者选项", (d, w) -> openDevSettings())
                .setNegativeButton("稍后", null)
                .show();
    }

    /** 跳开发者选项，到了之后弹提示告诉用户找哪一项 */
    private void openDevSettings() {
        try {
            settingsLauncher.launch(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (Exception e) {
            try {
                settingsLauncher.launch(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(this, "打不开设置，请手动去：设置 → 开发者选项", Toast.LENGTH_LONG).show();
                return;
            }
        }
        // 等用户到了设置页再提示（Toast 是全局的，会浮在设置页上）
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (!hasMockPermission()) {
                Toast.makeText(this,
                        "在列表里找「选择模拟位置信息应用」，选中「位置模拟」",
                        Toast.LENGTH_LONG).show();
            }
        }, 1600);
    }

    /** 圆形状态点 */
    private void setDot(String color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(Color.parseColor(color));
        g.setSize((int) (10 * getResources().getDisplayMetrics().density),
                  (int) (10 * getResources().getDisplayMetrics().density));
        dot.setBackground(g);
    }

    private void renderState(boolean active) {
        if (active) {
            setDot("#3DDC97");
            tvState.setText("正在模拟位置");
            tvState.setTextColor(Color.parseColor("#3DDC97"));
            tvActiveTag.setText("● 运行中");
        } else if (hasMockPermission()) {
            setDot("#3DDC97");
            tvState.setText("已就绪");
            tvState.setTextColor(Color.parseColor("#7D8590"));
            tvActiveTag.setText("");
        } else {
            setDot("#E3A008");
            tvState.setText("未授权模拟位置");
            tvState.setTextColor(Color.parseColor("#E3A008"));
            tvActiveTag.setText("");
        }
        android.widget.Button on = findViewById(R.id.btn_on);
        android.widget.Button off = findViewById(R.id.btn_off);
        on.setEnabled(!active);
        off.setEnabled(active);
        on.setAlpha(active ? 0.32f : 1f);
        off.setAlpha(active ? 1f : 0.32f);
    }

    // ---------------- 选点 ----------------

    private void openPicker() {
        Intent i = new Intent(this, MapPickerActivity.class);
        if (lat != 0 || lng != 0) {
            i.putExtra(MapPickerActivity.EXTRA_START_LAT, lat);
            i.putExtra(MapPickerActivity.EXTRA_START_LNG, lng);
        }
        picker.launch(i);
    }

    private void setCurrent(double la, double ln, String name, String addr) {
        lat = la; lng = ln;
        placeName = name == null ? "" : name;
        placeAddr = addr == null ? "" : addr;

        GeoPoint g = new GeoPoint(la, ln);
        marker.setPosition(g);
        marker.setTitle(placeName);
        preview.getController().animateTo(g);
        preview.invalidate();

        tvName.setText(placeName.isEmpty() ? "已选位置" : placeName);
        String line = String.format("%.6f, %.6f", la, ln);
        if (!placeAddr.isEmpty()) line = placeAddr + "\n" + line;
        tvCoord.setText(line);

        PlaceStore.saveLast(this, new PlaceStore.Place(placeName, placeAddr, la, ln));
    }

    private void askSaveAfterPick(double la, double ln, String address) {
        EditText et = new EditText(this);
        et.setHint("给这个位置起个名字");
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        et.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("存为预设？")
                .setMessage(address.isEmpty() ? "给这个位置起个名字" : address)
                .setView(et)
                .setPositiveButton("保存", (d, w) -> {
                    String n = et.getText().toString().trim();
                    if (n.isEmpty()) n = String.format("%.4f,%.4f", la, ln);
                    PlaceStore.add(this, new PlaceStore.Place(n, address, la, ln));
                    placeName = n;
                    tvName.setText(n);
                    Toast.makeText(this, "已存：" + n, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("不存", null)
                .show();
    }

    // ---------------- 开关 ----------------

    private void startMock() {
        if (lat == 0 && lng == 0) {
            Toast.makeText(this, "先在地图上选一个位置", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!hasMockPermission()) {
            permDialogShown = false;
            Toast.makeText(this, "模拟位置权限没开，先设置一下", Toast.LENGTH_LONG).show();
            checkPermissionAndGuide(true);
            return;
        }
        Intent i = new Intent(this, LocationMockService.class);
        i.setAction(LocationMockService.ACTION_ON);
        i.putExtra(LocationMockService.EXTRA_LAT, lat);
        i.putExtra(LocationMockService.EXTRA_LNG, lng);
        i.putExtra(LocationMockService.EXTRA_NAME, placeName);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i);
        else startService(i);
        renderState(true);
        Toast.makeText(this, "已开启模拟，可以去签到 App 了", Toast.LENGTH_SHORT).show();
    }

    private void stopMock() {
        Intent i = new Intent(this, LocationMockService.class);
        i.setAction(LocationMockService.ACTION_OFF);
        startService(i);
        renderState(false);
        Toast.makeText(this, "已停止，恢复真实定位", Toast.LENGTH_SHORT).show();
    }

    @Override
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    protected void onResume() {
        super.onResume();
        preview.onResume();
        IntentFilter f = new IntentFilter(LocationMockService.ACTION_STATE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateRx, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateRx, f);
        }
        renderState(LocationMockService.isActive());
        checkPermissionAndGuide(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        preview.onPause();
        try { unregisterReceiver(stateRx); } catch (Exception ignored) { }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { preview.onDetach(); } catch (Exception ignored) { }
    }
}