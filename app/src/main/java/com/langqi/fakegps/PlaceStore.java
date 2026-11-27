package com.langqi.fakegps;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 预设坐标库 */
public class PlaceStore {

    public static class Place {
        public String name;      // 短名（用户自己起）
        public String address;   // 完整地址（接口反查）
        public double lat;
        public double lng;

        public Place(String name, String address, double lat, double lng) {
            this.name = name;
            this.address = address == null ? "" : address;
            this.lat = lat;
            this.lng = lng;
        }
    }

    private static final String PREF = "places";
    private static final String KEY = "list";

    public static List<Place> load(Context c) {
        List<Place> out = new ArrayList<>();
        SharedPreferences sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new Place(
                        o.optString("name", "未命名"),
                        o.optString("address", ""),
                        o.optDouble("lat", 0),
                        o.optDouble("lng", 0)));
            }
        } catch (Exception ignored) { }
        return out;
    }

    public static void save(Context c, List<Place> list) {
        JSONArray arr = new JSONArray();
        for (Place p : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("name", p.name);
                o.put("address", p.address);
                o.put("lat", p.lat);
                o.put("lng", p.lng);
                arr.put(o);
            } catch (Exception ignored) { }
        }
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putString(KEY, arr.toString()).apply();
    }

    public static void add(Context c, Place p) {
        List<Place> list = load(c);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equals(p.name)) {
                list.set(i, p);
                save(c, list);
                return;
            }
        }
        list.add(0, p);
        save(c, list);
    }

    public static void remove(Context c, int index) {
        List<Place> list = load(c);
        if (index >= 0 && index < list.size()) {
            list.remove(index);
            save(c, list);
        }
    }

    public static void saveLast(Context c, Place p) {
        c.getSharedPreferences("last", Context.MODE_PRIVATE).edit()
                .putString("name", p.name)
                .putString("address", p.address)
                .putFloat("lat", (float) p.lat)
                .putFloat("lng", (float) p.lng)
                .apply();
    }

    public static Place loadLast(Context c) {
        SharedPreferences sp = c.getSharedPreferences("last", Context.MODE_PRIVATE);
        if (!sp.contains("lat")) return null;
        return new Place(
                sp.getString("name", ""),
                sp.getString("address", ""),
                sp.getFloat("lat", 0),
                sp.getFloat("lng", 0));
    }
}