package com.langqi.fakegps;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

/** 国产 ROM 后台保活适配 */
public class OemCompat {

    private static final String PREF = "oem";
    private static final String KEY_TIPPED = "tipped";

    public static String brand() {
        return (Build.MANUFACTURER == null ? "" : Build.MANUFACTURER).toLowerCase();
    }

    /** 这台机器是不是需要额外设置 */
    public static boolean needsGuide() {
        String b = brand();
        return b.contains("xiaomi") || b.contains("redmi") || b.contains("huawei")
                || b.contains("honor") || b.contains("oppo") || b.contains("vivo")
                || b.contains("meizu") || b.contains("samsung") || b.contains("oneplus")
                || b.contains("realme") || b.contains("iqoo");
    }

    /** 显示对应品牌的保活路径 */
    private static String steps() {
        String b = brand();
        if (b.contains("xiaomi") || b.contains("redmi")) {
            return "小米 / Redmi：\n"
                    + "1. 设置 → 应用设置 → 应用管理 → 学志签到\n"
                    + "2. 点「自启动」，打开\n"
                    + "3. 点「省电策略」→ 选「无限制」\n"
                    + "4. 最近任务里把学志签到下拉加锁";
        }
        if (b.contains("huawei") || b.contains("honor")) {
            return "华为 / 荣耀：\n"
                    + "1. 手机管家 → 应用启动管理\n"
                    + "2. 找到学志签到，关掉「自动管理」\n"
                    + "3. 弹窗里三个开关全打开（自启动/关联启动/后台活动）\n"
                    + "4. 最近任务里下拉加锁";
        }
        if (b.contains("oppo") || b.contains("realme") || b.contains("oneplus")) {
            return "OPPO / realme / 一加：\n"
                    + "1. 设置 → 电池 → 应用耗电管理 → 学志签到\n"
                    + "2. 打开「允许后台运行」「允许自启动」「允许关联启动」\n"
                    + "3. 最近任务里下拉加锁";
        }
        if (b.contains("vivo") || b.contains("iqoo")) {
            return "vivo / iQOO：\n"
                    + "1. i管家 → 应用管理 → 权限管理 → 自启动\n"
                    + "2. 打开学志签到\n"
                    + "3. 设置 → 电池 → 后台高耗电 → 允许学志签到\n"
                    + "4. 最近任务里下拉加锁";
        }
        if (b.contains("meizu")) {
            return "魅族：\n"
                    + "1. 手机管家 → 权限管理 → 后台管理\n"
                    + "2. 学志签到 → 允许后台运行\n"
                    + "3. 设置 → 电量管理 → 待机耗电管理 → 允许";
        }
        if (b.contains("samsung")) {
            return "三星：\n"
                    + "1. 设置 → 电池 → 后台使用限制\n"
                    + "2. 把学志签到从「休眠应用」移出去\n"
                    + "3. 设置 → 应用 → 学志签到 → 电池 → 不受限制";
        }
        return "1. 设置 → 应用 → 学志签到 → 电池 → 选「不受限制」\n"
                + "2. 允许自启动 / 后台运行\n"
                + "3. 最近任务里下拉加锁";
    }

    /** 开启模拟后第一次弹一次 */
    public static void maybeTip(Activity a) {
        if (!needsGuide()) return;
        SharedPreferences sp = a.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (sp.getBoolean(KEY_TIPPED, false)) return;
        sp.edit().putBoolean(KEY_TIPPED, true).apply();

        new AlertDialog.Builder(a)
                .setTitle("建议再设一下后台权限")
                .setMessage("你的手机是 " + Build.MANUFACTURER + "。\n\n"
                        + "这类系统会在息屏后杀掉后台应用，导致定位模拟中断。\n"
                        + "按下面设一下就不会被杀：\n\n"
                        + steps())
                .setPositiveButton("去电池设置", (d, w) -> openBatterySettings(a))
                .setNegativeButton("知道了", null)
                .show();
    }

    /** 打开本应用的电池优化设置 */
    public static void openBatterySettings(Activity a) {
        try {
            PowerManager pm = (PowerManager) a.getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(a.getPackageName())) {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + a.getPackageName()));
                a.startActivity(i);
                return;
            }
        } catch (Exception ignored) { }
        try {
            a.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Exception e) {
            try { a.startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) { }
        }
    }
}