# 安装、MuMu 配置与模板更新说明

## 1. 最终 APK 安装（MuMu）

APK 位于最终交付 zip 的 `dist/shuzhi-recognizer-0.5.0-x86_64-debug.apk`。
本构建只包含 `x86_64` ABI，适用于本机 MuMu（Android 12 / API 32 / x86_64）；其他模拟器/手机需按原工程重新编译对应 ABI。

```powershell
$adb = "C:\Program Files\Netease\MuMu\nx_main\adb.exe"
$d = "emulator-5554"
$pkg = "com.habppygh.shuzhi.recognizer"

# 安装（覆盖升级）
& $adb -s $d install -r .\dist\shuzhi-recognizer-0.5.0-x86_64-debug.apk

# 授予读取相册/共享存储 + 所有文件访问权限（Android 11+ 必须）
& $adb -s $d shell "pm grant $pkg android.permission.READ_EXTERNAL_STORAGE"
& $adb -s $d shell "cmd appops set $pkg MANAGE_EXTERNAL_STORAGE allow"

# 创建共享目录
& $adb -s $d shell "mkdir -p /sdcard/Download/shuzhi/input /sdcard/Download/shuzhi/requests /sdcard/Download/shuzhi/out"
```

验证安装：

```powershell
& $adb -s $d shell "dumpsys package $pkg | grep -E 'versionName|primaryCpuAbi'"
```

在 MuMu 里也可以通过文件管理器直接点击 APK 安装；若系统限制“所有文件访问”，进入设置给“数织识别”开启“所有文件访问权限”。

## 2. Auto.js 6 配置与运行

Auto.js 6 已安装在 MuMu（包名 `org.autojs.autojs6`，实测 6.8.1）。使用步骤：

1. 把 `autojs6/recognize_client.js` 推送到设备 `/sdcard/autojs6/recognize_client.js`（或直接复制到 Auto.js 脚本目录）：

```powershell
& $adb -s $d push .\autojs6\recognize_client.js /sdcard/autojs6/recognize_client.js
```

2. 在 Auto.js 6 中运行脚本，或通过 ADB 启动（实测通道）：

```powershell
& $adb -s $d shell "am start -W -a android.intent.action.VIEW -d file:///sdcard/autojs6/recognize_client.js -t application/x-javascript -n org.autojs.autojs6/org.autojs.autojs.external.open.RunIntentActivity"
```

3. 当前部署脚本已设置 `CAPTURE_FROM_SCREEN = true` 和 `START_DELAY_MS = 3000`：在 Auto.js 6 点“运行”后先提示并等待 3 秒，让你切到游戏画面，然后自动截屏覆盖 `/sdcard/Download/shuzhi/input/auto_test.png` 并调用识别 APK；结果汇总写到 `/sdcard/Download/shuzhi/out/autojs_test_result.json`。需要固定图片测试时把 `CAPTURE_FROM_SCREEN` 改为 `false`，不需要延迟可把 `START_DELAY_MS` 改为 `0`。PC 端固定图片复验脚本（自动使用开关为 `false` 的测试副本）：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\run_autojs6_ipc.ps1 -ImagePath <本地截图.png>
```

4. 在游戏脚本中使用：

```javascript
// 文件已在 /sdcard/autojs6/recognize_client.js，或把函数复制到主脚本
// 1) 直接识别已保存的截图
let res = recognizeImage("/sdcard/Download/shuzhi/input/shot.png", { timeoutMs: 15000 });
// 2) 或者 Auto.js 6 先截屏再识别（游戏画面在前台时）
// let res = recognizeScreen({ timeoutMs: 15000 });
if (res.status === "success") {
  let clues = extractClues(res);
  let n = res.board_size;
  let rows = clues.rows; // 从上到下 n 条，每条是数字数组
  let cols = clues.cols; // 从左到右 n 条
  // 交给求解/点击模块
} else {
  toast("识别失败: " + res.error + " " + JSON.stringify(res.warnings));
}
```

说明：
- 脚本统一使用 `let`，不使用 `const`（按本机 Auto.js 6 文档约定）；
- `requestScreenCapture(false)` 在 MuMu 上实测直接返回 `true`；其他设备首次可能弹出系统录屏授权框，需要用户点允许；
- 识别失败（非棋盘、格式异常）会返回结构化 `status=error` + `error` + `warnings`，不会静默返回假结果。

## 3. 文件路径约定

| 用途 | 设备路径 | Windows 共享目录 |
|---|---|---|
| 输入截图 | `/sdcard/Download/shuzhi/input/` | `D:\我的文档\MuMu共享文件夹\Download\shuzhi\input\` |
| 请求 JSON | `/sdcard/Download/shuzhi/requests/` | `D:\我的文档\MuMu共享文件夹\Download\shuzhi\requests\` |
| 结果 JSON | `/sdcard/Download/shuzhi/out/` | `D:\我的文档\MuMu共享文件夹\Download\shuzhi\out\` |

请求/响应字段与状态语义完整说明见 `docs/05_autojs6_ipc_interface.md`。

## 4. 模板更新流程（以后纠错/加样本）

模板库与算法分离：日常识别纠错只需要补/改 32×32 模板并重新生成 APK，不需要改识别算法。

1. **在冻结的 Python 基准仓库中补/改模板**
   - 仓库：`C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2`
   - 模板位于 `templates\digits\<digit>\*_norm.png`（digit 为 0–15，每个模板必须是 N1_h24_center 归一化后的 32×32 二值 PNG）。
   - 新增/替换模板后，先在 Python 侧验证识别结果不回归；原仓库当前已知 HEAD 为 `f03ffb4`，如更新模板会产生新的基线版本。
2. **同步模板到 Android 工程**
   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\sync_templates.ps1 -PythonRepo "C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2"
   ```
   - 该脚本会清空并重建 `android-recognizer\app\src\main\assets\templates\digits\`，并生成 `manifest.json`；
   - 模板数量或内容变化时，请同步更新 `manifest.json` 中的 `template_version`（当前脚本默认写死 `digits-117-f03ffb4`，如数量变化需修改 `scripts/sync_templates.ps1` 的 `template_version` 字段，例如 `digits-<新数量>-<新Python短提交>`）；
   - 同步后检查输出 `synced templates: N` 是否与预期一致。
3. **重新构建 APK 并安装**
   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\build.ps1
   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\run_android_batch.ps1 -Compare
   ```
   - 若新增了模板，golden 对照中涉及该模板的 `norm_sha256` 等字段变化属于预期；需同步评估阶段 1 golden baseline（不要为了让 Android 通过而改 Python 基准）；
   - 模板不完整时 APK 会返回 `template-load-incomplete` 硬错误，不会带病识别。
4. **重新验证 Auto.js 6 端到端**
   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\run_autojs6_ipc.ps1 -ImagePath <新截图>
   ```

## 5. 常见问题

| 现象 | 排查 |
|---|---|
| APK 写结果失败/权限不足 | 确认执行过 `cmd appops set com.habppygh.shuzhi.recognizer MANAGE_EXTERNAL_STORAGE allow`；检查 `is_external_storage_manager` 是否为 `true` |
| Auto.js 调用后一直超时 | 检查 `/sdcard/Download/shuzhi/requests/<id>.json` 是否写入、APK 是否安装、结果路径是否在共享目录；客户端默认超时 15s |
| 返回 `board-not-plausible` | 截图不是完整棋盘、画面被遮挡或过曝；确认游戏关卡画面在截屏时位于前台 |
| Auto.js 6 MCP 连接返回 401 | 本机验证时 MCP 端点不可免认证访问；使用 `scripts/run_autojs6_ipc.ps1` 通过 ADB + `RunIntentActivity` 启动；若需 MCP，请先在 Auto.js 6 手机端完成配对授权 |
| 改模板后记录变少/不识别 | 检查 `manifest.json` 的 `template_count` 与 assets 实际文件数是否一致；查看结果里的 `template_info{expected,loaded,bad}` |
| 安装到非 MuMu 设备失败 | 当前 APK 只含 `x86_64` ABI（为 MuMu 构建）；在 `android-recognizer/app/build.gradle.kts` 中按目标设备 ABI 重新构建 |
| 构建环境 | 便携工具链在 `C:\Users\946955300\shuzhi-android-toolchain`；`scripts\build.ps1` 自动设置 `JAVA_HOME/ANDROID_HOME` |