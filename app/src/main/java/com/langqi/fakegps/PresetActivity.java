package com.langqi.fakegps;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.result.contract.ActivityResultContracts;

import java.util.List;

/** 预设库：列表 + 删除 + 新建 */
public class PresetActivity extends AppCompatActivity {

    public static final String EXTRA_PICK_LAT = "pick_lat";
    public static final String EXTRA_PICK_LNG = "pick_lng";
    public static final String EXTRA_PICK_NAME = "pick_name";
    public static final String EXTRA_PICK_ADDR = "pick_addr";

    private LinearLayout list;
    private LinearLayout emptyBox;
    private TextView tvCount;

    private final ActivityResultLauncher<Intent> picker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            res -> {
                if (res.getResultCode() != RESULT_OK || res.getData() == null) return;
                double la = res.getData().getDoubleExtra(MapPickerActivity.EXTRA_LAT, 0);
                double ln = res.getData().getDoubleExtra(MapPickerActivity.EXTRA_LNG, 0);
                if (la == 0 && ln == 0) return;
                String nm = res.getData().getStringExtra(MapPickerActivity.EXTRA_NAME);
                String ad = res.getData().getStringExtra(MapPickerActivity.EXTRA_ADDRESS);
                askName(la, ln, nm == null ? "" : nm, ad == null ? "" : ad);
            });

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
        setContentView(R.layout.activity_presets);

        list = findViewById(R.id.list);
        emptyBox = findViewById(R.id.empty_box);
        tvCount = findViewById(R.id.tv_count);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_new).setOnClickListener(v -> {
            Intent i = new Intent(this, MapPickerActivity.class);
            picker.launch(i);
        });

        refresh();
    }

    private void refresh() {
        List<PlaceStore.Place> items = PlaceStore.load(this);
        tvCount.setText(items.size() + " 个");
        list.removeAllViews();

        if (items.isEmpty()) {
            emptyBox.setVisibility(View.VISIBLE);
            return;
        }
        emptyBox.setVisibility(View.GONE);

        LayoutInflater inf = LayoutInflater.from(this);
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            final PlaceStore.Place p = items.get(i);

            View row = inf.inflate(R.layout.item_preset, list, false);
            TextView nm = row.findViewById(R.id.item_name);
            TextView ad = row.findViewById(R.id.item_address);
            TextView co = row.findViewById(R.id.item_coord);
            View del = row.findViewById(R.id.item_delete);

            nm.setText(p.name);
            ad.setText(p.address == null || p.address.isEmpty() ? "（无地址信息）" : p.address);
            co.setText(String.format("%.6f, %.6f", p.lat, p.lng));

            // 点卡片 → 选中返回
            row.setOnClickListener(v -> {
                Intent r = new Intent();
                r.putExtra(EXTRA_PICK_LAT, p.lat);
                r.putExtra(EXTRA_PICK_LNG, p.lng);
                r.putExtra(EXTRA_PICK_NAME, p.name);
                r.putExtra(EXTRA_PICK_ADDR, p.address);
                setResult(RESULT_OK, r);
                finish();
            });

            // 点删除
            del.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("删除预设")
                    .setMessage("删掉「" + p.name + "」？")
                    .setPositiveButton("删除", (d, w) -> {
                        PlaceStore.remove(this, idx);
                        refresh();
                        Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("取消", null)
                    .show());

            list.addView(row);
        }
    }

    /** 新建时弹窗起名 */
    private void askName(double la, double ln, String defaultName, String address) {
        android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("给这个位置起个名字");
        et.setText(defaultName);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        et.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("存为预设")
                .setMessage(address.isEmpty() ? null : address)
                .setView(et)
                .setPositiveButton("保存", (d, w) -> {
                    String n = et.getText().toString().trim();
                    if (n.isEmpty()) n = String.format("%.4f,%.4f", la, ln);
                    PlaceStore.add(this, new PlaceStore.Place(n, address, la, ln));
                    refresh();
                    Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }
}