# 阶段 2：Android 工具链与最小可运行 APK 验证

日期：2026-12-17

## 1. 便携工具链（已安装并验证）

位置：`C:\Users\946955300\shuzhi-android-toolchain`

| 组件 | 版本/路径 | 说明 |
|---|---|---|
| JDK | Temurin 17.0.21.1 | `jdk\bin\java.exe`；仅本机工具链使用，未改系统环境变量 |
| Gradle | 8.7 | `gradle\bin\gradle.bat`；工程已生成 Gradle Wrapper |
| Android cmdline-tools | 11076708 | `android-sdk\cmdline-tools\latest` |
| Android SDK | platform-tools、platforms;android-34、build-tools;34.0.0 | `android-sdk` |
| OpenCV Android | `org.opencv:opencv:5.1.0`（Maven Central AAR） | 与 Python 端 OpenCV 5.1.0 同版本，便于像素行为对齐 |

说明：下载 JDK/Gradle 时本机 curl 出现 `CRYPT_E_REVOCATION_OFFLINE`，使用 `--ssl-no-revoke` 后下载成功；Gradle 首次构建通过 Maven/Google 仓库解析 AGP 8.5.2、Kotlin 1.9.24、OpenCV 5.1.0 AAR。

## 2. Android 工程

目录：`android-recognizer/`

- 包名：`com.habppygh.shuzhi.recognizer`
- compileSdk 34 / minSdk 24 / targetSdk 32 / Java & Kotlin JVM 17
- ABI 过滤：当前仅 `x86_64`（对应 MuMu 实测 ABI），APK 内已确认：
  - `lib/x86_64/libopencv_java5.so`
  - `lib/x86_64/libc++_shared.so`
  - `assets/templates/digits/manifest.json` + 117 份 `*_norm.png`
- 入口 Activity：`MainActivity`（透明 Activity，支持 `ACTION_RECOGNIZE` 显式 Intent 与 LAUNCHER）
- 权限声明：`READ_EXTERNAL_STORAGE`、`WRITE_EXTERNAL_STORAGE`（maxSdk 28）、`MANAGE_EXTERNAL_STORAGE`
- 模板同步脚本：`scripts/sync_templates.ps1`（只读复制原 Python 仓库 `templates/digits/*/*_norm.png`，生成 manifest + SHA256）
- 构建脚本：`scripts/build.ps1`（设置临时 `JAVA_HOME`/`ANDROID_HOME` 后运行 Gradle）
- 冒烟脚本：`scripts/smoke_test.ps1`（安装、推送测试图、授权、启动 Activity、读 JSON/日志）

## 3. 构建与冒烟实测结果

构建命令：

```powershell
cd C:\Users\946955300\Doubao\chats\2026-12-16\new-chat-3\shuzhi-android-recognizer
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\build.ps1
```

- 首次构建结果：`BUILD SUCCESSFUL`；`app-debug.apk` 大小约 **73.61 MB**（主要来自 OpenCV 5.1.0 x86_64 native 库；后续可评估 release/minify 或裁剪，但当前优先正确率与一致性）。
- 安装设备：`emulator-5554`（MuMu，Android 12/API 32，x86_64）。
- 共享目录：`/sdcard/Download/shuzhi/{input,results}`（Windows 对应 `D:\我的文档\MuMu共享文件夹\Download\shuzhi`）。
- 权限实测：MuMu shell 没有 `appops` 二进制，但 `cmd appops set com.habppygh.shuzhi.recognizer MANAGE_EXTERNAL_STORAGE allow` 成功；`is_external_storage_manager=true`。
- 冒烟调用（显式 Intent，带 extras）：

```
adb -s emulator-5554 shell am start -W \
  -a com.habppygh.shuzhi.recognizer.ACTION_RECOGNIZE \
  -n com.habppygh.shuzhi.recognizer/.MainActivity \
  --es request_id smoke-1 \
  --es image_path /sdcard/Download/shuzhi/input/smoke.png \
  --es output_path /sdcard/Download/shuzhi/results/smoke.json \
  --ez debug_mode true
```

实测结果 JSON（`/sdcard/Download/shuzhi/results/smoke.json`，两次运行均 `status=success`）：

| 字段 | 实测 |
|---|---|
| `opencv_loaded` / `opencv_version` | `true` / `"5.1.0"` |
| `template_info.expected` / `loaded` / `bad` | `117` / `117` / `0` |
| 模板类别分布 | 0:1, 1:43, 2:16, 3:15, 4:12, 5:4, 6:7, 7:7, 8:2, 9:2, 10:2, 11:2, 12:1, 13:1, 14:1, 15:1 |
| 图片解码 | `image_ok=true`，`720×1280`，3 通道 |
| 图片均值 BGR | `[163.37, 207.86, 214.95]` |
| 外部存储管理权限 | `is_external_storage_manager=true` |
| 原子写 | `atomic_rename_ok=true` |
| `elapsed_ms`（冒烟 Activity 内部） | 首次 398 ms；复验 657 ms（含 117 模板资源解码与图片解码，非完整识别耗时） |
| `am start -W` 冷启动 WaitTime | 2467 ms（首次安装后启动；后续阶段 5 专门测冷/热启动） |

Logcat 关键行：`OpenCV loaded: 5.1.0`；无 `AndroidRuntime:E` 崩溃。

## 4. 结论

阶段 2 的验收目标全部达成：

- MuMu x86_64 + Android 12 上可安装、可启动；
- OpenCV 5.1.0（与 Python 端版本一致）native 库成功加载；
- 117 份 32×32 模板从 APK assets 全部读出并由 OpenCV 解码成功；
- 能读取共享目录图片、写出共享目录 JSON，且原子 rename 成功；
- 未引入网络、OCR、常驻服务、大型模型。

## 5. 下一步（阶段 3）

按 `reference_py/dynamic_layout.py` 与 golden baseline 移植：

1. 先实现并单测 `InkMask`/`CharBands`/`TemplateNormalizer`/`TemplateClassifier`/`AdvanceGrouper`；
2. 再实现动态 N `LayoutDetector`（颜色掩膜、形态学、连通域、网格线 + 板数仲裁、错误结构化）；
3. 最后 `RecognizerEngine` 输出与 `baseline/golden/*.json` 同字段的 JSON，逐项对比 17 张图；
4. 注意 Python `round` 银行家舍入、8/16 位颜色差、`connectedComponentsWithStats` 8 连通、`INTER_LINEAR` + 阈值 128、并列 Hamming 按 `(distance, digit)` 取小。