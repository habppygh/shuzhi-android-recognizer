# 阶段 5：性能优化与鲁棒性实测

## 1. 本阶段改动

- **模板进程内缓存**：`TemplateLoader.getOrLoad(assets)` 在 APK 进程内只解码一次 117 份模板，后续识别直接复用 `TemplateModel`；避免重复读 assets / `imdecode` / 位打包。
- **新增响应计时字段**（不改变识别算法与阈值）：
  - `template_cache_hit`：是否命中模板缓存；
  - `template_load_ms`：本次获取模板耗时（命中缓存约 0ms）；
  - `template_decode_ms`：实际解码模板耗时（命中缓存为 0）；
  - `template_load_count`：当前进程模板加载次数（命中缓存时保持 1）。
- 算法版本更新为 `android-0.5.0`（模板版本仍为 `digits-117-f03ffb4`）。
- 新增可复验脚本：`scripts/perf_benchmark.ps1`。
- Auto.js 6 调用示例补充：`captureScreenTo(path)`、`recognizeScreen(options)` 及 `CAPTURE_FROM_SCREEN` 开关；已在 MuMu 验证 Auto.js 直接截屏保存 PNG 并接入文件 IPC。

## 2. 测试环境与方法

- 环境：MuMu `emulator-5554`，Android 12 / API 32，x86_64，720×1280，约 4GB 内存；debug APK 约 73.66MB。
- 方法（`scripts/perf_benchmark.ps1`）：
  - **冷启动**：`am force-stop com.habppygh.shuzhi.recognizer`，等待 500ms，再启动识别；
  - **热启动**：不杀进程，紧接着重复调用识别（同一进程，验证模板缓存）；
  - `wall_ms`：从执行 `am start -W` 前开始，到结果 JSON 拉回本地的外部计时；
  - `am_wait_time_ms`：`am start -W` 返回的 `WaitTime`；
  - `apk_elapsed_ms`：APK 响应中的 `elapsed_ms`（从 `onCreate` 到写结果前）；
  - `template_load_ms` / `template_decode_ms`：APK 响应字段；
  - `vm_hwm_kb` / `vm_rss_kb`：读取 `/proc/<pid>/status` 的 `VmHWM`（峰值常驻内存，含 OpenCV 原生库）与 `VmRSS`；
  - `total_pss_kb`：`dumpsys meminfo com.habppygh.shuzhi.recognizer` 的 `TOTAL PSS`。
- 原始数据：`android_results/perf_benchmark.json`。

## 3. 实测结果（2026-12-17）

| 用例 | 轮次 | 冷/热 | status | N | wall_ms | am WaitTime ms | APK elapsed_ms | cacheHit | template_load_ms | decode_ms | loadCount | VmHWM kB | VmRSS kB | TOTAL PSS kB |
|---|---|---:|---|---:|---:|---:|---:|---|---:|---:|---:|---:|---:|---:|
| 10×10 | #1 | 冷 | success | 10 | 1662 | 1447 | 964 | false | 194 | 190 | 1 | 183148 | 177264 | 103525 |
| 10×10 | #2 | 热 | success | 10 | 594 | 410 | 286 | true | 0 | 0 | 1 | 183148 | 156592 | 87186 |
| 10×10 | #3 | 热 | success | 10 | 506 | 311 | 251 | true | 0 | 0 | 1 | 183148 | 151260 | 80914 |
| 10×10 | #4 | 热 | success | 10 | 400 | 227 | 195 | true | 0 | 0 | 1 | 183148 | 153200 | 82708 |
| 15×15 | #1 | 冷 | success | 15 | 1601 | 1376 | 802 | false | 57 | 54 | 1 | 187964 | 180724 | 106737 |
| 15×15 | #2 | 热 | success | 15 | 557 | 373 | 317 | true | 0 | 0 | 1 | 187964 | 152564 | 83224 |
| 15×15 | #3 | 热 | success | 15 | 620 | 423 | 380 | true | 0 | 0 | 1 | 187964 | 150260 | 80935 |
| 15×15 | #4 | 热 | success | 15 | 532 | 352 | 313 | true | 0 | 0 | 1 | 187964 | 148680 | 79337 |

读取说明：

- **冷启动**（杀进程后首次识别）：10×10 外部总耗时 1662ms、APK 内部 964ms；15×15 外部总耗时 1601ms、APK 内部 802ms。首次冷启动的模板解码 190ms 包含首次使用 OpenCV/imgcodecs 的类加载与初始化开销；同进程模型第二次冷启动（15×15 #1）模板解码为 54ms，更接近纯模板解码成本。
- **热启动**（同进程再次识别）：10×10 APK 内部 195–286ms、外部 400–594ms；15×15 APK 内部 313–380ms、外部 532–620ms；全部 `template_cache_hit=true`、`template_load_ms=0`、`template_decode_ms=0`、`template_load_count=1`，确认模板只加载一次。
- **内存**：进程峰值常驻（VmHWM）约 179–184MB（10×10: 183148kB，15×15: 187964kB）；热态 PSS 约 79–87MB，冷态 PSS 约 103–107MB。内存含 OpenCV 5.1.0 原生库与 debug 包，V8/ART 等运行时；未做专业内存泄漏分析。
- 与阶段 4 对照：阶段 4 未缓存时 10×10/15×15 经 Auto.js 的 APK 侧约 505–625ms（且当时为冷/热混合观测）；阶段 5 热启动 APK 侧降到约 195–380ms、模板加载耗时归零。以上均为单次观测，不是严格微基准，阶段 6 回归中继续记录。

## 4. Auto.js 6 直接截屏验证

- 截屏探针（临时脚本 `screen_probe.js`）：`requestScreenCapture(false)` 返回 `true`；`captureScreen()` 返回 720×1280；`images.save(img, "/sdcard/Download/shuzhi/input/ajs_screen.png", "png", 100)` 返回 `true`，文件 874596 字节，拉回 PC 校验尺寸 720×1280。MuMu 上 Auto.js 6 已具备录屏授权，未弹授权框。
- 截屏 → 文件 IPC 全链路负例：将 `recognize_client.js` 的 `CAPTURE_FROM_SCREEN` 临时设为 `true`，Auto.js 截取当前 MuMu 桌面（不是棋盘）→ 调用 APK → 返回结构化结果：
  - `status=error`、`error=board-not-plausible`、`warnings=["no-valid-board"]`、`board_size=null`、`apk_elapsed_ms=71`、`client_elapsed_ms=1923`；
  - 说明 Auto.js 截屏、保存、文件请求、APK 识别、结构化错误回传全链路可用，且失败不会导致客户端崩溃；
  - 证据：`android_results/autojs6_capture_screen_launcher_error.json`。
- 注意：该负例画面是 MuMu 桌面而非游戏棋盘，因此只证明“截屏→IPC→结构化返回”链路；在游戏关卡画面中运行 `recognizeScreen()` 的正例需要在实际游戏界面验证（Auto.js 脚本已提供 `recognizeScreen(options)` 接口）。

## 5. 回归与鲁棒性

- 用 `android-0.5.0` APK 重跑 17 张 golden 回归：`scripts/run_android_batch.ps1 -Compare` → **17/17 PASS, fail=0**，算法结果与阶段 3 逐字段一致（新增的模板缓存字段不在对照差异中）。
- 阶段 4 Auto.js 端到端复跑（0.5.0）：10×10 `status=success N=10`、15×15 `status=success N=15`，行列线索与 golden 完全一致，`warnings=[]`；证据已更新到 `android_results/autojs6_ipc_10x10.json` 与 `android_results/autojs6_ipc_15x15.json`。
- 异常路径保持：请求文件缺失/坏 JSON → `status=error`；输入图片不存在 → `status=error`；非棋盘图 → `board-not-plausible`；结果 `.tmp` + 原子重命名写入。
- 资源释放：模板模型常驻进程（小对象，117×16×8 字节位数据 + 元数据）；每次识别的图像 `Mat`、`MatOfByte` 在 `finally` 中 `release()`；模板加载时 `Mat/Mb` 同样 `release()`。

## 6. 已知限制

- 当前为 debug APK（73.66MB，包含 OpenCV 原生库）；未做 release 压缩/ABI 裁剪，后续可按需优化包体。
- APK 每次请求由系统启动一个 Activity；热启动依赖进程尚未被系统回收，回收后首次识别会重新走冷启动与模板解码。
- 一次识别只处理一次截图；不提供常驻服务或并发队列。
- 内存指标来自 `/proc/<pid>/status` 与 `dumpsys meminfo` 采样，未做长时间循环泄漏测试。
- 其他设备上 Auto.js `requestScreenCapture` 首次可能弹系统录屏授权框；MuMu 本机已授权，直接返回 true。

## 7. 复验命令

```powershell
# 构建并安装后，运行性能测量（结果写入 android_results/perf_benchmark.json）
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\perf_benchmark.ps1

# Auto.js 6 文件 IPC 端到端复验
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\run_autojs6_ipc.ps1 -ImagePath <截图文件>

# 17 张 golden 全量对照
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\run_android_batch.ps1 -Compare
```

下一步（阶段 6）：全量回归验收、最终 APK + Auto.js 示例 + 安装/MuMu 配置说明 + 模板更新流程 + 对照/性能报告，并打包最终交付 zip。