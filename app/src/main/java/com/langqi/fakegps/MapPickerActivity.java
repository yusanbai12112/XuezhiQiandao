package com.langqi.fakegps;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.config.Configuration;
import org.osmdroid.events.MapEventsReceiver;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.MapEventsOverlay;
import org.osmdroid.views.overlay.Marker;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 选点页：任意点地图即选，顶部搜索地名，底部显示该点地名
 * 不会因为点一下整页重载，只移动标记
 */
public class MapPickerActivity extends Activity {

    public static final String EXTRA_LAT = "pick_lat";
    public static final String EXTRA_LNG = "pick_lng";
    public static final String EXTRA_NAME = "pick_name";
    public static final String EXTRA_ADDRESS = "pick_addr";
    public static final String EXTRA_START_LAT = "start_lat";
    public static final String EXTRA_START_LNG = "start_lng";

    private static final String UA = "FakeRun/1.0 (Android; local test)";

    private MapView map;
    private Marker marker;
    private TextView tvTitle, tvInfo;
    private EditText inputSearch;

    private GeoPoint picked;
    private String placeName = "";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private Runnable pendingReverse;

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

        setContentView(R.layout.activity_map_picker);
        map = findViewById(R.id.map);
        tvTitle = findViewById(R.id.tv_title);
        tvInfo = findViewById(R.id.tv_info);
        inputSearch = findViewById(R.id.input_search);

        map.setTileSource(new TileHd());
        map.setMultiTouchControls(true);
        map.setBuiltInZoomControls(false);
        map.getController().setZoom(17.0);

        double slat = getIntent().getDoubleExtra(EXTRA_START_LAT, 0);
        double slng = getIntent().getDoubleExtra(EXTRA_START_LNG, 0);
        if (slat == 0 && slng == 0) {
            double[] real = realLocation();
            if (real != null) { slat = real[0]; slng = real[1]; }
            else { slat = 38.8747; slng = 121.5250; }
        }
        map.getController().setCenter(new GeoPoint(slat, slng));

        marker = new Marker(map);
        marker.setIcon(getResources().getDrawable(R.drawable.ic_pin));
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        map.getOverlays().add(marker);

        // 点地图任意位置都选（不看有没有标识）
        map.getOverlays().add(new MapEventsOverlay(new MapEventsReceiver() {
            @Override public boolean singleTapConfirmedHelper(GeoPoint p) { applyPoint(p, false); return true; }
            @Override public boolean longPressHelper(GeoPoint p) { applyPoint(p, false); return true; }
        }));

        if (getIntent().hasExtra(EXTRA_START_LAT)) {
            applyPoint(new GeoPoint(slat, slng), false);
        }

        findViewById(R.id.btn_close).setOnClickListener(v -> finish());
        findViewById(R.id.btn_myloc).setOnClickListener(v -> gotoMyLocation());
        findViewById(R.id.btn_ok).setOnClickListener(v -> {
            if (picked == null) {
                Toast.makeText(this, "先在地图上点一个位置", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent r = new Intent();
            r.putExtra(EXTRA_LAT, picked.getLatitude());
            r.putExtra(EXTRA_LNG, picked.getLongitude());
            r.putExtra(EXTRA_NAME, placeName);
            r.putExtra(EXTRA_ADDRESS, placeName);
            setResult(RESULT_OK, r);
            finish();
        });

        findViewById(R.id.btn_search).setOnClickListener(v -> doSearch());
        inputSearch.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { doSearch(); return true; }
            return false;
        });
    }

    // ---------------- 选点 ----------------

    /** @param move 是否把地图视野移过去（点地图时 false，避免"刷新"感） */
    private void applyPoint(GeoPoint p, boolean move) {
        picked = p;
        marker.setPosition(p);
        marker.setTitle(placeName);
        map.invalidate();

        tvInfo.setText(String.format("%.6f, %.6f", p.getLatitude(), p.getLongitude()));
        if (placeName.isEmpty()) tvTitle.setText("查地名中…");
        else tvTitle.setText(placeName);

        if (move) map.getController().animateTo(p);
        reverseGeocode(p);
    }

    /** 反向地理编码：把坐标换成地名，带防抖 */
    private void reverseGeocode(final GeoPoint p) {
        if (pendingReverse != null) main.removeCallbacks(pendingReverse);
        pendingReverse = () -> pool.execute(() -> {
            String name = null;
            try {
                String u = "https://api.bigdatacloud.net/data/reverse-geocode-client"
                        + "?latitude=" + p.getLatitude() + "&longitude=" + p.getLongitude()
                        + "&localityLanguage=zh-Hans";
                JSONObject o = new JSONObject(httpGet(u));
                StringBuilder sb = new StringBuilder();
                String sub = o.optString("principalSubdivision", "");
                String city = o.optString("city", "");
                String loc = o.optString("locality", "");
                if (!sub.isEmpty() && (loc.isEmpty() || !loc.contains(sub))) sb.append(sub);
                if (!city.isEmpty() && !city.equals(sub)) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(city);
                }
                if (!loc.isEmpty() && !loc.equals(city)) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(loc);
                }
                if (sb.length() > 0) name = sb.toString();
            } catch (Exception ignored) { }
            final String n = name;
            main.post(() -> {
                if (n != null && !n.isEmpty()) {
                    placeName = n;
                    tvTitle.setText(n);
                    marker.setTitle(n);
                    map.invalidate();
                } else {
                    tvTitle.setText("已选位置");
                }
            });
        });
        main.postDelayed(pendingReverse, 450);
    }

    // ---------------- 搜索 ----------------

    private void doSearch() {
        String q = inputSearch.getText().toString().trim();
        if (q.isEmpty()) {
            Toast.makeText(this, "输入地名再搜", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "搜索中…", Toast.LENGTH_SHORT).show();
        pool.execute(() -> {
            final List<GeoPoint> pts = new ArrayList<>();
            final List<String> titles = new ArrayList<>();   // 地点短名
            final List<String> addrs = new ArrayList<>();    // 完整层级地址
            final List<Boolean> isCN = new ArrayList<>();   // 是否中国境内
            try {
                String u = "https://photon.komoot.io/api/?limit=20&q=" + URLEncoder.encode(q, "UTF-8");
                JSONObject root = new JSONObject(httpGet(u));
                JSONArray arr = root.optJSONArray("features");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject ft = arr.getJSONObject(i);
                        JSONArray co = ft.getJSONObject("geometry").getJSONArray("coordinates");
                        double ln = co.getDouble(0);   // Photon 返回 [lng, lat]
                        double la = co.getDouble(1);
                        JSONObject pr = ft.optJSONObject("properties");
                        String name = "", street = "", district = "", city = "",
                               county = "", state = "", country = "";
                        if (pr != null) {
                            name = pr.optString("name", "");
                            street = pr.optString("street", "");
                            district = pr.optString("district", "");
                            city = pr.optString("city", "");
                            county = pr.optString("county", "");
                            state = pr.optString("state", "");
                            country = pr.optString("country", "");
                        }
                        // 短名：优先 name，其次 street，再次 city
                        String title = !name.isEmpty() ? name
                                     : !street.isEmpty() ? street
                                     : !city.isEmpty() ? city : q;
                        // 完整地址：国 · 省 · 市 · 区县 · 街道（去重去空）
                        java.util.LinkedHashSet<String> segs = new java.util.LinkedHashSet<>();
                        for (String s : new String[]{country, state, city, county, district, street}) {
                            if (s != null && !s.isEmpty() && !s.equals(title)) segs.add(s);
                        }
                        StringBuilder addr = new StringBuilder();
                        for (String s : segs) {
                            if (addr.length() > 0) addr.append(" · ");
                            addr.append(s);
                        }
                        pts.add(new GeoPoint(la, ln));
                        titles.add(title);
                        addrs.add(addr.length() > 0 ? addr.toString() : "");
                        isCN.add("中国".equals(country) || (state != null && state.contains("甘肃")));
                    }
                }
            } catch (Exception ignored) { }

            // 中国结果排前面
            for (int i = 0; i < isCN.size(); i++) {
                if (!isCN.get(i)) continue;
                if (i == 0) continue;
                // 把这条挪到最前
                pts.add(0, pts.remove(i));
                titles.add(0, titles.remove(i));
                addrs.add(0, addrs.remove(i));
                Boolean b = isCN.remove(i);
                isCN.add(0, b);
            }

            main.post(() -> {
                if (pts.isEmpty()) {
                    Toast.makeText(this, "没搜到，换个词试试", Toast.LENGTH_SHORT).show();
                    return;
                }
                showResultDialog(titles, addrs, pts);
            });
        });
    }

    /** 自定义深色搜索结果弹窗 */
    private void showResultDialog(List<String> titles, List<String> addrs, List<GeoPoint> pts) {
        android.view.View view = getLayoutInflater().inflate(R.layout.dialog_search_result, null);
        LinearLayout box = view.findViewById(R.id.dlg_list);
        TextView cnt = view.findViewById(R.id.dlg_count);
        cnt.setText(titles.size() + " 条");

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        for (int i = 0; i < titles.size(); i++) {
            final int idx = i;
            android.view.View row = getLayoutInflater().inflate(R.layout.item_search_result, box, false);
            TextView nm = row.findViewById(R.id.sr_name);
            TextView ad = row.findViewById(R.id.sr_addr);
            TextView co = row.findViewById(R.id.sr_coord);

            nm.setText(titles.get(i));
            String a = addrs.get(i);
            ad.setText(a.isEmpty() ? "（无详细地址）" : a);
            ad.setVisibility(a.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
            co.setText(String.format("%.6f, %.6f", pts.get(i).getLatitude(), pts.get(i).getLongitude()));

            row.setOnClickListener(v -> {
                placeName = titles.get(idx);
                applyPoint(pts.get(idx), true);
                tvTitle.setText(placeName);
                dlg.dismiss();
            });
            box.addView(row);

            if (i < titles.size() - 1) {
                android.view.View line = new android.view.View(this);
                line.setBackgroundColor(0xFF1B2530);
                box.addView(line, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1));
            }
        }

        dlg.show();
    }

    // ---------------- 工具 ----------------

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestProperty("User-Agent", UA);
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setInstanceFollowRedirects(true);
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        } finally {
            c.disconnect();
        }
        return sb.toString();
    }

    private double[] realLocation() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            Location best = null;
            for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                try {
                    Location l = lm.getLastKnownLocation(p);
                    android.util.Log.d("FakeRun", "getLastKnown " + p + " -> "
                            + (l == null ? "null" : (l.getLatitude() + "," + l.getLongitude()
                            + " mock=" + (Build.VERSION.SDK_INT >= 18 ? l.isFromMockProvider() : "?"))));
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (SecurityException se) {
                    android.util.Log.w("FakeRun", "no location permission for " + p);
                }
            }
            if (best != null) {
                android.util.Log.i("FakeRun", "realLocation = " + best.getLatitude() + "," + best.getLongitude());
                return new double[]{best.getLatitude(), best.getLongitude()};
            }
            android.util.Log.w("FakeRun", "realLocation = null（没有 last known location）");
        } catch (Exception e) {
            android.util.Log.e("FakeRun", "realLocation 异常: " + e.getMessage());
        }
        return null;
    }

    private void gotoMyLocation() {
        double[] r = realLocation();
        if (r == null) {
            // 没有缓存位置，主动要一次
            requestOnce();
            return;
        }
        GeoPoint g = new GeoPoint(r[0], r[1]);
        map.getController().setZoom(18.0);
        map.getController().animateTo(g);
        placeName = "";
        applyPoint(g, false);   // 落标记 + 反查地名
        Toast.makeText(this, "已定位到当前位置", Toast.LENGTH_SHORT).show();
    }

    /** 主动请求一次定位，拿到就跳过去标记 */
    private void requestOnce() {
        Toast.makeText(this, "正在获取当前位置…", Toast.LENGTH_SHORT).show();
        try {
            final LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);

            // 先检查定位开关
            boolean gpsOn = false, netOn = false;
            try { gpsOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER); } catch (Exception ignored) { }
            try { netOn = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER); } catch (Exception ignored) { }
            if (!gpsOn && !netOn) {
                showNoLocationDialog("系统定位开关是关的。\n\n下拉通知栏，点亮「定位」图标，或者去 设置 → 位置信息 打开。");
                return;
            }

            final String provider = netOn ? LocationManager.NETWORK_PROVIDER : LocationManager.GPS_PROVIDER;
            final boolean[] got = {false};

            android.location.LocationListener listener = new android.location.LocationListener() {
                @Override public void onLocationChanged(Location loc) {
                    if (got[0] || loc == null) return;
                    got[0] = true;
                    try { lm.removeUpdates(this); } catch (Exception ignored) { }
                    jumpTo(loc.getLatitude(), loc.getLongitude());
                }
                @Override public void onStatusChanged(String p, int s, Bundle b) { }
                @Override public void onProviderEnabled(String p) { }
                @Override public void onProviderDisabled(String p) { }
            };

            lm.requestLocationUpdates(provider, 0, 0, listener, android.os.Looper.getMainLooper());

            // 8 秒还没拿到就放弃
            main.postDelayed(() -> {
                if (!got[0]) {
                    got[0] = true;
                    try { lm.removeUpdates(listener); } catch (Exception ignored) { }
                    showNoLocationDialog("8 秒内没定上位。\n\n1. 到窗边或室外试试\n"
                            + "2. 确认已给本应用定位权限（设置 → 应用 → 位置模拟 → 权限）\n"
                            + "3. 或者直接点地图手动选");
                }
            }, 8000);

        } catch (SecurityException se) {
            showNoLocationDialog("没有定位权限。\n\n去 设置 → 应用 → 位置模拟 → 权限 → 位置信息，选「仅在使用中允许」。");
        } catch (Exception e) {
            showNoLocationDialog("定位失败：" + e.getMessage());
        }
    }

    private void jumpTo(double la, double ln) {
        GeoPoint g = new GeoPoint(la, ln);
        map.getController().setZoom(18.0);
        map.getController().animateTo(g);
        placeName = "";
        applyPoint(g, false);
        Toast.makeText(this, "已定位到当前位置", Toast.LENGTH_SHORT).show();
    }

    private void showNoLocationDialog(String msg) {
        new AlertDialog.Builder(this)
                .setTitle("拿不到当前位置")
                .setMessage(msg + "\n\n也可以直接点地图手动选。")
                .setPositiveButton("知道了", null)
                .show();
    }

    @Override public void onResume() { super.onResume(); map.onResume(); }
    @Override public void onPause() { super.onPause(); map.onPause(); }
    @Override public void onDestroy() { super.onDestroy(); pool.shutdownNow(); }
}