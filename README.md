# 学志签到 (XuezhiQiandao)

Android 固定点模拟定位工具。地图上选一个位置，开启模拟，去别的 App 打卡签到，签完停止。

**只在点「开启模拟」时生效，点「停止」立刻恢复真实定位。**

---

## 功能

- **地图任意点选**：点哪里标记就在哪里，不需要有 POI 标识
- **地名搜索**：输入地点名搜索，结果显示完整层级地址（国 · 省 · 市 · 区 · 街道）
- **反向地名**：点地图自动显示该点的完整地址
- **我的位置**：实时定位一次，跳过去并放大到 18 级
- **预设库**：常用位置存起来，一键切换，支持删除
- **后台保活**：前台服务 + START_STICKY，按 Home/锁屏/切 App 都不中断
- **权限引导**：每次开启都实时检测「模拟位置信息应用」权限，失效时引导重设
- **厂商适配**：识别小米/华为/荣耀/OPPO/realme/一加/vivo/iQOO/魅族/三星，首次开启后给出对应的后台权限设置路径

---

## 界面

### 主界面

```
● 已就绪
┌─────────────────────────┐
│      预览地图            │
└─────────────────────────┘
[省市 · 区县]
[坐标]

[ 地图选点 ]  [ 预设 ]

[   开启模拟   ]  [ 停止 ]
```

### 选点页

```
[✕] [ 搜索地名            🔍]

            （地图）

[省市 · 区县]
[坐标]
[ ⊙ 我的位置 ]  [ 就用这里 ]
```

### 预设库

```
✕  预设库                      N 个

┌──────────────────────────────────┐
│ 名字                          🗑 │
│ 完整地址                          │
│ 坐标                              │
└──────────────────────────────────┘

[ 新建预设（去地图选点） ]
```

---

## 使用

### 第一次：授权

1. 打开 App，按提示点「去开发者选项」
2. 找到「选择模拟位置信息应用」，选中「学志签到」
3. 返回 App，左上角变绿点「已就绪」

开发者选项没开：设置 → 关于手机 → 连点「版本号」7 次。

### 日常

```
1. 主界面 → 地图选点（或预设里挑一个）
2. 点「开启模拟」
3. 去要签到的 App 打卡
4. 签完回来点「停止」
```

---

## 兼容性

| 项目 | 范围 |
|---|---|
| 系统 | Android 7.0 (API 24) ~ Android 14 (API 34)，Android 15 可跑 |
| 屏幕 | 4.7 寸手机 ~ 平板，均有多套尺寸资源 |
| 方向 | 锁定竖屏 |
| 语言 | 一律简体中文，不受系统语言影响 |

---

## 技术栈

- Java + AndroidX
- 定位：`LocationManager.addTestProvider` + `setTestProviderLocation`
- 地图：osmdroid 6.1.20 + 高德瓦片（免 key）
- 地名搜索：Photon (komoot) API
- 反向地名：BigDataCloud API
- 存储：SharedPreferences + JSON

### 关键实现

**后台保活**：路径循环跑在 `LocationMockService` 的独立 `HandlerThread` 里，不是 Activity 主线程。前台服务 `foregroundServiceType="location"` + `START_STICKY`，被系统回收后自动重启。

**API 版本兼容**：`addTestProvider` 在 API 31 前后签名不同（`ProviderProperties` 是 31 才引入的类），代码里按 `Build.VERSION.SDK_INT` 分支处理，避免低版本 `NoClassDefFoundError`。

**避免地图"刷新"**：点地图时不调 `animateTo()`，只调 `invalidate()`，标记移动但视野不动。

**简体地名**：BigDataCloud 的 `localityLanguage=zh` 和 `zh-CN` 都返回繁体（如「東城區」），只有 `zh-Hans` 返回简体。

---

## 构建

```bash
# 需要 JDK 17 + Android SDK (platform 34, build-tools 34.0.0)
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

---

## 已知限制

- 少数专门做反模拟检测的考勤 App 可能识别 `[mock]` 标记
- 国产 ROM（小米/华为等）息屏后可能杀后台，需要按 App 内的引导设置自启动和电池白名单
- 首次定位需要系统定位开关打开且有信号

---

## 来源

基于 [LangQi99/dlut-FakeRun](https://github.com/LangQi99/dlut-FakeRun) 重写。原版是跑步轨迹模拟（KML 路径 + 配速 + 圈数），这个版本改成了固定点签到工具：

| 项目 | 原版 | 本版 |
|---|---|---|
| 用途 | 跑步轨迹 | 固定点签到 |
| 选点 | 导入 KML | 地图任意点 + 地名搜索 |
| 地名 | 无 | 搜索 + 反向地名 |
| 预设 | 无 | 独立预设库 |
| 后台 | Activity 跑循环，切后台会断 | Service 跑，前台保活 |
| 权限 | 无引导 | 实时检测 + 定点提示 |
| UI | 系统默认 | 深色自定义 |

---

## 许可

原项目 GPL-3.0，本衍生版本遵循同一许可。