# 数织 Android 轻量识别模块：阶段 1 全面审计与技术方案

- 文档版本：v1.0（2026-12-17）
- 目标仓库：新建独立仓库（默认名 `shuzhi-android-recognizer`，待确认）
- Python 原仓库（只读基准）：`C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2`
- Python 基准提交：`f03ffb4`（`main` 与 `origin/main` 同步）
- 本轮范围：只做阅读、审计、方案和分步计划；**不改 Python 原仓、不写 Android 业务代码、不删除模板、不调整识别参数**

---

## 0. 结论先行

1. **推荐技术栈：Kotlin/Java + OpenCV Android SDK 的轻量 APK + Auto.js 6 文件 IPC**。117 份 32×32 模板用 1-NN Hamming，计算量极小；真正需要严格复刻的是 OpenCV 图像处理、定位、切分、归一化和 `advance <= 16` 分组。
2. **MuMu 环境已确认可跑 x86_64**：Android 12（API 32），ABI 列表为 `x86_64, arm64-v8a, x86, armeabi-v7a, armeabi`；OpenCV APK 必须包含 `lib/x86_64`，否则可能直接 `UnsatisfiedLinkError`。
3. **10×10 完整链路目前不成立**：现有冻结 `layout.py` 的 `_board_from_cols()`、`ok`、`cell_w/cell_h` 和 `recognize_shot.py` 的提示都写死 15。`draw_board_grid.py` 能描出 10×10 只是棋盘网格层证据，不等于提示识别链路支持 10×10。新方案第一件事是把 `N` 变成动态量。
4. **Python 原仓库保持冻结**：不修改 `src/`、不改现有识别参数。新增独立 `reference_py/` 动态 N 参考实现和 golden baseline 导出工具，验证通过后 Android 按同一逻辑移植。
5. **当前阻塞项**：本机没有 `java/javac/gradle/Android SDK`；需要选择“本机便携工具链”或“GitHub Actions 构建 APK”。AutoJs6 MCP 端点当前返回 401 且 MCP helper 不可用，但 MuMu 自带 ADB 可用；先以 ADB 为可靠通道，MCP 后续再接通。
6. **测试照片已定位**：MuMu 的“慢图浏览”（RelaxPic，包名 `com.shanjiancaofu.gallery.preview`，版本 0.1.59）中显示 16 张照片，全部是 `/sdcard/Screenshots` 下的数织截图，对应 Windows 的 `D:\我的文档\MuMu共享文件夹\Screenshots`。其中 6 张已进入原仓 `samples/`，另有 11 张原始截图和 1 张带红色标注/箭头的 `- 副本` 可用于补充测试。

---

## 1. 环境审计（实测）

| 项目 | 实测结果 |
|---|---|
| 本机 | Windows，当前环境 `client:582478:2204984162151576`；4 逻辑核；约 12 GB 内存；C 盘剩余约 45.8 GB |
| Python | Python 3.13.16；OpenCV 5.1.0；NumPy 2.5.5（注意：Python OpenCV 是 5.1.0，Android OpenCV 版本未必相同） |
| Git | `D:\Programs\Git\cmd\git.exe`；全局用户名 `153`，邮箱 `946955300@qq.com` |
| 原仓库 | `shuzhi-hint-recognition-v2`，`main...origin/main` 干净，`f03ffb4` |
| 缺失工具链 | PATH 中 `java` / `javac` / `gradle` / `adb` / `gh` 均缺失；`ANDROID_HOME`、`ANDROID_SDK_ROOT`、`JAVA_HOME` 为空；`C:\Users\946955300\.android` 只有 adbkey |
| MuMu ADB | `C:\Program Files\Netease\MuMu\nx_main\adb.exe`；连接中的设备有重复入口：`emulator-5554`、`127.0.0.1:16384`、`127.0.0.1:5555`；**后续命令固定 `-s emulator-5554`** |
| MuMu 设备 | 型号 SM-A5260；Android 12，API 32；ABI 首选 `x86_64`，支持列表 `x86_64, arm64-v8a, x86, armeabi-v7a, armeabi`；屏幕 720×1280，density 320；内存约 4 GB（MemAvailable 约 2.98 GB）；CPU 为 2 核 Intel i3-4160 |
| Auto.js 6 | 已安装 `org.autojs.autojs6`；另装有 AutoJs6 MCP server、3-probe debugger、3-shell terminal、3-color picker 插件；MCP server 进程在运行 |
| AutoJs6 MCP | `http://127.0.0.1:9637/mcp` 返回 HTTP 401；本次 MCP helper 调用失败（`HELPER_UNAVAILABLE`）；**当前不把 MCP 当唯一通道** |
| 慢图浏览 | 包名 `com.shanjiancaofu.gallery.preview`，版本 0.1.59；应用界面显示“照片 16 张”；MediaStore 查询确认 16 张均在 `/storage/emulated/0/Screenshots/` |
| Windows 镜像 | `D:\我的文档\MuMu共享文件夹\Screenshots` 下 16 张 PNG，与设备内文件同名同数量 |
| 原仓测试样本 | `samples/` 6 张（15×15 裁剪/全屏、10×10 三张、15×15 第 22 关） |
| 未入仓的原始截图 | `10MuMu-20261217-002335-083.png`、`MuMu-20261216-141952-905.png`、`...-205449-181.png`、`...-210216-372.png`、`...-212229-513.png`、`...-231028-790.png`、`...-231028-790 - 副本.png`、`...-20261217-060025-494.png`、`...-084800-271.png`、`...-090246-819.png`、`...-095107-517.png` |

### 1.1 环境结论

- **ABI**：APK 至少必须打包 `x86_64` 的 OpenCV native 库；可同时保留 `arm64-v8a` 以便迁移或真机验证。构建完成后必须用 `unzip -l` / Java 解包检查 `lib/x86_64/libopencv_java4.so`，再 `adb install` 到 `emulator-5554` 实测加载。
- **权限/存储**：MuMu 是 Android 12；Auto.js 写入请求/读取结果与 APK 共享文件时要注意 scoped storage。第一版建议所有 IPC 文件放在设备共享目录（如 `/sdcard/Download/shuzhi/`，Windows 映射到 `D:\我的文档\MuMu共享文件夹\Download`），APK 声明并引导授予“所有文件访问权限”`MANAGE_EXTERNAL_STORAGE`，或评估 `targetSdk=29 + requestLegacyExternalStorage`。必须在阶段 4 用真机实测，不靠推断。
- **构建工具链**：需要用户确认本机安装便携 JDK 17 + Android cmdline-tools + platform/build-tools，或使用 GitHub Actions 出包。考虑到还需要本机 ADB 安装验证，推荐“本机便携工具链”为主，GitHub Actions 作为后续可复现 CI。
- **Auto.js 调用**：Auto.js 6 可以 `app.startActivity` 启动显式 Activity（推荐透明/无界面 Activity），通过 extras 传 `request_path`/`request_id`，APK 完成后写 JSON；不依赖常驻服务。MCP 当前 401，先用 ADB + 手动/Auto.js 脚本验证，待 MCP 配对后再接入。

---

## 2. 当前项目算法结构

```
截图 PNG（720×1280 或裁剪图）
  └─ layout.detect_layout(img)
       ├─ color_mask(PLATE_BGR=[90,174,206], tol=20) + close 3×3 → connectedComponentsWithStats(8) → 提示板候选
       ├─ color_mask(CELL_BGR=[222,239,238], tol=12) + close 9×9 + open 5×5 → 最大连通域 → 棋盘候选
       ├─ _board_from_cols(提示板) → 兜底棋盘候选（目前写死 15）
       ├─ classify(提示板, board) → 棋盘上方 col_plates / 棋盘左侧 row_plates
       └─ 输出 board / cell / col_block / row_block / col_plates / row_plates / checks / ok
  └─ 对每块提示板：
       ├─ inkmask.plate_roi(img, plate, INSET=2)
       ├─ inkmask.clean_mask(roi) → raw_mask(diff > 12) + edge_stripes/edge_debris 清除
       ├─ char_bands.runs(mask.any(轴投影)) → 字块 bands
       ├─ 每个 band 取 tight_bbox
       ├─ m3_templates.normalize(..., "N1_h24_center") → 32×32 二值
       ├─ 1-NN：117 份模板的 Hamming = mean(a != b)，按 (距离, 数字) 排序取第一
       └─ run_recognize_v2.group_by_advance(starts, ADV_MERGE_MAX=16.0) → 线索
  └─ 输出 row_clues（从上到下）与 col_clues（从左到右）
```

### 2.1 冻结参数清单（Android 必须原样保留）

| 参数 | 值 | 位置/说明 |
|---|---|---|
| `PLATE_BGR` | `[90, 174, 206]`（BGR） | `layout.py` |
| `CELL_BGR` | `[222, 239, 238]`（BGR） | `layout.py` |
| `PLATE_TOL` / `CELL_TOL` | 20 / 12 | 最大通道差 `max(abs(c - target)) <= tol` |
| `MIN_PLATE_AREA` / `MIN_BOARD_AREA` | 300 / 20000 | 连通域面积过滤 |
| 棋盘形态学 | close 9×9 → open 5×5 | 默认 anchor、默认 iterations=1 |
| 提示板形态学 | close 3×3 | `detect_layout` 中 |
| 相对偏移 | `OFF_ROW_GAP=5, OFF_ROW_TOP=5, OFF_COL_GAP=2, OFF_COL_BOTTOM=3` | `TOL_POS=4`, `TOL_BOARD=6` |
| `INSET` | 2 | 提示板 ROI 四边内缩 |
| `INK_THRESHOLD` | 12 | 非底板即笔画，`diff > threshold` |
| 残渣规则 | `STRIPE_MAX_THIN=3`, `STRIPE_MIN_SPAN=0.5`, `DEBRIS_MAX_AREA=40` | 贴边细长条 + 贴边小碎屑 |
| 模板画布/目标高度 | 32×32 / 24 | `N1_h24_center` |
| 插值/二值 | `INTER_LINEAR`；阈值 `>= 128` 记为 255 | `m3_templates.py` |
| Hamming | 1024 位中不同位比例 | `d_hamming` |
| `ADV_MERGE_MAX` | 16.0 | 相邻字块起点差 `<=16` 合并为同一条线索 |
| 模板数 | 117 份（类 0~15） | 10~15 是整块两位数，不拆开 |

### 2.2 模板分布

`0:1, 1:43, 2:16, 3:15, 4:12, 5:4, 6:7, 7:7, 8:2, 9:2, 10:2, 11:2, 12:1, 13:1, 14:1, 15:1`，合计 **117** 份 `*_norm.png`。

模板目录还包含每份样本的 `*_src.png`、`*_bin.png`、`*.json`、`mean.png` 和 `index.json`。Android 端第一版只打包 `*_norm.png` 的 32×32 二值数据和由构建脚本生成的 manifest（记录模板相对路径、类别、SHA256、总数），同时保留源结构映射，方便以后从 Python 项目同步更新。

### 2.3 对 `run_recognize_v2.py` 关键细节的审计

1. **模板加载**：按数字目录名数值升序（0,1,...,15），目录内按文件名排序，只取 `*_norm.png`；解码为灰度后 `m > 127` 作为布尔二值。
2. **1-NN 排序**：Python 用 `sorted([(d_hamming(nb, tpl), digit) ...])`，距离相同会继续比较 `digit`，因此**同距离时数字较小的类别优先**。Android 实现应按 `(distance, digit)` 取最小，不要依赖模板文件顺序。
3. **`run_plate` 的列板 glyph bbox 已知字段错位**：`axis=="y"` 时，`sub` 的 shape 是 `(高, 宽)`，而 `img_bbox` 的 `gw = sub.shape[0]`、`gh = sub.shape[1]` 把宽高写反（`run_recognize_v2.py` 约 145~148 行）。这**不影响**归一化和识别结果，只影响列板的调试/导出 bbox。Android 输出真实图像坐标 `(x=rx0+xs_min, y=ry0+s+ys_min, w=真实宽, h=真实高)`，golden 导出器同时记录修正后的值，不修改冻结 Python。
4. **列线索顺序**：列板沿 y 轴从 ROI 顶部向下切 band（`s` 递增），输出线索顺序是图像从上到下；这符合数织列提示的阅读顺序。`char_bands.py` 的 `main` 打印时 `reversed` 只是调试展示，不影响识别。
5. **两位数组装**：`text = "".join(str(d) for d in group_digits)`，再 `val=int(text)`；`multi = len(group)>1 or any(d>=10)`。如果整块模板 10~15 单独成组，`text` 直接是 `"14"` 等；如果它又被 `advance<=16` 与别的字块合并（例如 `10` + `1` → `"101"`），会得到非法两位数并产生警告。Android 必须保留这一告警行为，不能静默截断。
6. **空板/切分失败**：Python 对空 bands 会输出空线索列表 `[]`，不抛错；Android 要求结构化 warnings，并在板级空结果或数量异常时返回 `unknown`/错误，不强行猜数字。
7. **`load_templates` 的失败处理**：Python 对解码失败的模板会直接跳过；Android 必须对比 manifest 期望数 117、实际加载数，不完整时返回警告/失败，禁止少模板静默识别。

### 2.4 10×10 硬编码与相关风险审计

| 位置 | 现状 | 影响 |
|---|---|---|
| `layout._board_from_cols()` | `w = int(round(pitch * 15))`；`len(best) < 10` 直接返回 | 10×10 兜底路径会把棋盘算成 15 格宽；小于 10 的尺寸直接失败 |
| `layout.detect_layout()` | `good` 要求 `len(cols)==15 and len(rows)==15`；`cell_w = w/15.0`；`cell_h = h/15.0`；返回 `ok` 硬编码 15+15 | 10×10 虽然能分类出 10+10 块板，但 `layout_ok=False`，`cell` 错误 |
| `layout.draw()` | 循环固定 `range(16)` | 10×10 调试图不正确（当前仅调试用） |
| `tools/recognize_shot.py` | `if res["n_row"] != 15 or res["n_col"] != 15` 提示 | 10×10 会误报板数提示 |
| `tools/draw_board_grid.py` | `layout.detect_layout()` 获取棋盘；投影失败时 `n = nc if nc == nr and n >= 2 else 15` | 投影数量不一致时会静默猜 15；依赖 `layout` 的棋盘候选，10×10 兜底场景可能被 `layout` 拦截；`_board_from_cols` 仍写死 15 |
| `layout.classify()` | 不依赖 N，仅用相对位置过滤 | 无需改阈值；可作为动态 N 方案的稳定部分 |
| `run_recognize_v2.py` | 不依赖 N，按板循环 | 10×10 的板级识别结果可复用；已有结果中 10×10 的 20 块板识别正确但 `layout_ok=False` |
| `draw_board_grid.detect_grid_lines()` | 用棕色网格线 + 红色标注线投影，`thr=0.55`，`max_width=11`，扫描带内缩 20px | 10×10/15×15 已实测能给出 11/11 和 16/16 条线；需移除 15 兜底猜测 |

**审计结论**：`draw_board_grid.py` 的 10×10 结果只能证明“棋盘网格线投影”可行；完整识别链路必须新增动态 N 的布局仲裁，并重新跑 10×10 的 `layout`、`cell`、行列板、字块、分组和最终线索回归。

### 2.5 动态 N 方案（建议在独立 `reference_py/` 实现并验证）

不要在多个位置零散地把 `15` 换成猜测值，而是统一成“棋盘尺寸仲裁”：

1. **候选棋盘**：保留 `detect_board()` 的格色连通域候选；保留 `_board_from_cols()` 兜底，但改为动态：
   - 按提示板底边聚类（排序、容差 `TOL_POS=4`），取成员最多且 x 跨度最大的簇；
   - 该簇数量 `n_cols` 作为候选 N 的来源之一（至少要求 `n_cols >= 2`，不再写死 `<10`）；
   - `pitch = median(diff(xs))`，`w = round(pitch * n_cols)`，`x0 = min(xs) - OFF_COL_GAP`，`y0 = median(bottom) + OFF_COL_BOTTOM`；
   - 再分类 plates，验证 `len(rows) == n_cols`。
2. **网格线证据**：在候选棋盘内部复用 `draw_board_grid.py` 的投影逻辑，分别得到竖线、横线数量；要求 `len(xs)==len(ys)`，`N_grid = len(xs)-1`。
3. **一致性仲裁**：
   - 优先 `N = N_grid`；要求 `len(col_plates)==N` 且 `len(row_plates)==N`，且 `N` 合理（建议先允许 `2..30`，明确覆盖 10 和 15）；
   - 若网格线检测异常（投影峰不足、横竖不一致、被已填格子干扰），可退回“板数一致”路径：仅当 `len(col_plates)==len(row_plates)>=2` 且棋盘几何合理时接受，并记录 `n_source="plate-consensus"` 与警告；
   - 任何路径都不允许默认 `15`；矛盾时返回结构化错误，例如 `board-size-unconfirmed` / `grid-plate-count-mismatch`，不输出貌似成功的 JSON。
4. **结果字段**：`board_size = N`；`cell = {w: board.w/N, h: board.h/N}`；`layout.ok` 使用动态条件；`draw()` 使用 `N+1` 条线；`recognize_shot` 提示与 N 动态比较。
5. **输出方法标记**：记录 `n_detection = {"method": "grid-projection|plate-consensus|cell-color+grid", "n": N, "grid_lines": [nx, ny], "col_plates": n, "row_plates": n, "warnings": [...]}`，方便回归定位。

**验证矩阵**：
- 15×15：`level18_crop.png`、`level18.png`、`level22.png` → 应保持 30/30 板级与原有输出不变；
- 10×10：`level19_10x10.png`、`level20_10x10.png`、`level21_10x10.png` → `layout_ok=True`、N=10、20 块板、输出线索与原识别结果一致；
- 新增 10×10 截图 `10MuMu-20261217-002335-083.png` → 作为独立补充样本，必须走完整识别链路；
- 其余原始截图（14/15/12 等关卡、带红标注副本）只用于回归/诊断；带标注副本不进入真值准确率统计，除非明确单独标注。

---

## 3. Python 依赖与 Android 逐项映射

| Python 实现 | 作用 | Android/OpenCV 映射 | 移植风险与验证 |
|---|---|---|---|
| `img.astype(np.int16) - bgr`, `abs().max(axis=2) <= tol` | 最大通道差颜色掩膜 | `Core.absdiff` 8bit + 各通道 compare + bitwise AND；或先转 CV_16S 完全复刻 | 8bit absdiff 与 int16 在 0~255 差上等价，但必须先写自测对比；优先用最接近原实现的写法 |
| `cv2.morphologyEx(..., close 9×9 / open 5×5 / close 3×3)` | 跨网格线、去噪、连接板内区域 | `Imgproc.morphologyEx` + `Mat.ones` 核；默认 anchor/iterations/border | 核大小、默认边界值、连通性必须一致；用固定小矩阵单测 |
| `connectedComponentsWithStats(mask, connectivity=8)` | 连通域 bbox/面积 | `Imgproc.connectedComponentsWithStats(..., 8, CV_32S)` | 坐标 x/y/w/h/area 定义一致；过滤 label 0 |
| `np.median(np.diff(xs))` | 兜底棋盘 pitch | 排序后取中位数；偶数取中间两数平均 | 浮点/排序 tie 处理一致 |
| `plate_roi`: `img[y0:y1, x0:x1]` | ROI 内缩 2px | `Mat.rowRange(y0,y1).colRange(x0,x1)`（结束坐标不包含） | 注意 Python `x1 = x+w-inset`，Android `colRange` 右端也不包含，二者宽度都是 `w-2*inset` |
| `raw_mask`: `diff > threshold` | 非底板笔画二值 0/1 | 同阈值；保持 0/1 或明确转换 | `>` 不是 `>=`；阈值 12 |
| 自定义 `edge_stripes` / `edge_debris` | 删除贴边细长条/碎屑 | Kotlin 按连通域循环，按规则清零 | 遍历顺序、清零区域与 Python 一致；不要用形态学替代 |
| `mask.any(axis)` + `runs` | 投影切块 | 逐列/逐行 OR，扫描 0→1 / 1→0 | 轴语义：行板沿 x（列投影），列板沿 y（行投影） |
| `tight_bbox` | 紧框字块 | 行/列索引取 min/max 后 submat | 返回相对 ROI 的坐标；注意列板 bbox 宽高修正 |
| `normalize` N1_h24_center | 32×32 二值模板 | `Imgproc.resize(..., INTER_LINEAR)` + 阈值 128 + 居中粘贴 | **Python `round()` 是银行家舍入**；Kotlin 默认 `roundToInt` 是 half-up，必须用 `Math.rint` 语义；验证 resize 尺寸、粘贴 `x0/y0` 和裁剪边界 |
| `m > 127` 加载模板 / `norm > 0` | 二值化 | 读取 32×32 灰度，阈值 127 以上为 1 | 模板必须来自原 32×32 二值数据；禁止 OCR/重采样改动 |
| `mean(a != b)` | Hamming 距离 | 1024 位异或计数 / 1024.0f | 距离并列按 `(distance, digit)` 取小；建议内部用整型计数，比较时再归一化 |
| `sorted([(dist, digit)])` | 1-NN | 遍历 117 模板，维护 best | 类别 10~15 是整块类别，不可拆成两个数字 |
| `group_by_advance(starts, 16.0)` | 字距分组 | 相邻 band 起点差 `<=16.0` | 不能改用 `edge_gap`；起点坐标用 ROI 内相对坐标即可（差值不变） |
| `recognize_shot` 文本输出 | 结果展示 | JSON 结构化输出 | JSON 不输出拼接字符串代替数组：每条线索为数字数组 |

### 3.1 Android 模块建议

```
android-recognizer/
  app/src/main/
    AndroidManifest.xml
    java/.../
      MainActivity.kt          # 透明/最小界面，接收 Intent，调度识别
      RecognizerEngine.kt      # 编排：读图→layout→plates→glyph→clues
      LayoutDetector.kt        # color mask / morphology / components / classify / dynamic N
      InkMask.kt               # INSET=2, INK_THRESHOLD=12, clean_mask
      CharBands.kt             # projection runs + tight bbox
      TemplateNormalizer.kt    # N1_h24_center
      TemplateClassifier.kt    # 加载 117 模板 + Hamming 1-NN
      AdvanceGrouper.kt        # ADV_MERGE_MAX=16.0
      JsonIo.kt                # 原子写、request/response schema
    assets/templates/digits/   # 117 份 *_norm.png + manifest.json
  app/src/test/                # JVM 纯逻辑单测（归一化舍入、分组、JSON、几何）
  app/src/androidTest/         # 设备/OpenCV 集成测试（可选）
```

- 语言：**Kotlin 优先**（也可 Java；Kotlin 代码更简洁，但需严格处理 `Float/Double` 与 `Math.rint`）。
- OpenCV：使用官方 OpenCV Android SDK（版本在阶段 B 实测确认）；**禁止**把 NumPy 直接翻译为 Java 但改变像素类型/边界条件。
- 模板：第一版直接打包 117 份 `*_norm.png` 到 assets；后续通过 `scripts/sync_templates.ps1` 从 Python 项目的 `templates/digits/` 同步并生成 manifest。模板与引擎分离，更新模板不需要改算法代码。

---

## 4. 推荐架构及技术方案比较

| 方案 | 优点 | 缺点/风险 | 结论 |
|---|---|---|---|
| **Kotlin/Java + OpenCV Android APK + Auto.js 6 IPC** | 复用 117 模板和 OpenCV 算法；性能可控；独立模块；离线无服务；易于逐阶段对照 | 需要 Android 构建环境；需要移植并验证像素级行为；APK/权限/IPC 需实测 | **推荐** |
| 全部用 Auto.js 6 JavaScript 重写 | 无需 APK | OpenCV/连通域/浮点插值在 JS 中复刻成本高；性能与像素一致性风险大；难做严格中间结果对照 | 不采用 |
| Python + Chaquopy/嵌入式解释器 | 可直接复用 Python 代码 | APK 体积/启动开销大；x86_64 原生库与 MuMu 低配置兼容风险；偏离轻量目标 | 不采用 |
| 常驻服务/HTTP/MCP 推理 | 调用方便 | 引入额外进程、端口、生命周期、网络与安全复杂度；单次进入关卡识别不需要 | 第一版不采用 |
| C++ JNI + OpenCV 自研 | 理论性能更好 | 开发和验证成本更高；当前 OpenCV Android API 已足够；计算量小 | 非必要不做 |

推荐链路：

```
Auto.js 6（游戏操作/流程控制）
  → 写请求 JSON（request_id, image_path, output_path, debug_mode）
  → app.startActivity 启动识别 APK 的透明 Activity（extras 传 request 路径/ID）
  → APK：读图 → 动态 N 布局 → 提示板 → 字块 → N1 归一化 → 117 模板 Hamming 1-NN → advance 分组
  → 原子写入结果 JSON（.tmp → rename）
  → Auto.js 6 轮询/等待结果文件，校验 request_id/status，执行游戏操作
```

---

## 5. 文件目录规划（新仓库）

```
shuzhi-android-recognizer/                 # 新独立 GitHub 项目，不混入原 Python 源码
├─ README.md
├─ docs/
│  ├─ 00_STATUS.md                        # 当前里程碑/阻塞/下一步（上下文管理入口）
│  ├─ 01_audit_and_plan.md                # 本文档
│  ├─ 02_golden_baseline.md               # 阶段 2 输出说明
│  ├─ 03_android_design.md                # 阶段 3 实现细节
│  ├─ 04_ipc_protocol.md                  # JSON 接口与 Auto.js 调用
│  ├─ 05_parity_report.md                 # Python/Android 逐项对照报告
│  └─ 06_performance_and_known_issues.md  # 性能/问题/后续补模板
├─ reference_py/                          # 动态 N 参考实现 + golden baseline 导出（不修改原仓）
├─ baseline/
│  ├─ golden/                             # 逐图 golden JSON
│  └─ manifest.json                       # 基准提交/模板哈希/截图哈希
├─ testdata/
│  ├─ screenshots/                        # 从慢图浏览提取的 16 张原始截图（含标注副本标注说明）
│  └─ README.md                           # 来源/哈希/哪些是独立/哪些是模板同源
├─ android-recognizer/                    # Android Studio Gradle 工程
│  ├─ app/src/main/java/...
│  ├─ app/src/main/assets/templates/digits/ # 117 *_norm.png + manifest.json
│  └─ ...
├─ autojs6/
│  └─ recognize_demo.js                   # Auto.js 6 调用示例
├─ scripts/
│  ├─ adb.ps1                             # 固定 -s emulator-5554 的封装
│  ├─ sync_templates.ps1                  # 从 Python 项目同步模板并生成 manifest
│  ├─ build.ps1                           # 构建/复制 APK
│  └─ compare_baseline.ps1 / .py          # 差异报告（按实际实现选择）
└─ reports/
```

**说明**：`android-recognizer/` 与 `reference_py/` 分离；原仓库 `shuzhi-hint-recognition-v2` 仍留在原路径，不被覆盖。新仓库中也可以保存“复现实验”的只读脚本，但不复制整个原项目以保持历史清晰。

---

## 6. Auto.js 6 与 APK 通信方案

### 6.1 第一版协议（文件 IPC）

- 共享目录建议：`/sdcard/Download/shuzhi/`（Windows 路径 `D:\我的文档\MuMu共享文件夹\Download\shuzhi\`）；创建子目录 `requests/`、`results/`、`debug/`。
- 请求 JSON（Auto.js 写入，原子写）：

```json
{
  "request_id": "20261217-130000-001",
  "image_path": "/sdcard/Download/shuzhi/input/shot.png",
  "output_path": "/sdcard/Download/shuzhi/results/20261217-130000-001.json",
  "debug_mode": false
}
```

- 响应 JSON（APK 原子写，至少包含以下字段）：

```json
{
  "request_id": "20261217-130000-001",
  "status": "success",
  "board_size": 15,
  "board_bbox": [111, 502, 593, 593],
  "cell_size": [39.5333, 39.5333],
  "row_clues": [[6], [9], [1, 2, 1]],
  "col_clues": [[2, 2], [6], [2, 3]],
  "warnings": [],
  "error": null,
  "elapsed_ms": 0,
  "algorithm_version": "python-f03ffb4-port-v1",
  "template_version": "digits-117-f03ffb4"
}
```

> 上例的坐标/线索数量仅为字段格式示意，实际成功结果必须给出完整 N 条行线索与 N 条列线索；`row_clues` 从上到下，`col_clues` 从左到右，每条线索为整数数组。

- `status` 约定：`success`（全部校验通过）、`unknown`（读图/布局/模板不完整/歧义，有 warnings，不强行猜）、`error`（确定性失败，如输入不存在、参数非法、IO 错误）。
- 可选扩展字段（`debug_mode=true` 时）：`n_detection`、`col_plates`/`row_plates` 的 bbox、每个字块 `{bbox, norm_sha256, pred, d1, group}`、`template_count`、耗时分解 `layout_ms / glyph_ms / classify_ms / io_ms`。默认模式保持 JSON 小而稳定。
- **原子性**：写 `<output>.tmp` 后 `rename`/`move(REPLACE_EXISTING)`；Auto.js 见到目标文件后再解析，解析失败/半截 JSON 视为未完成并轮询。
- **超时与异常**：Auto.js 设总超时（例如 10 秒，可配置）；APK 启动失败、进程被杀、文件缺失、`request_id` 不匹配都返回/记录错误；APK 最多处理一个请求，使用内存锁/文件锁防止并发覆盖。
- **版本校验**：响应中带 `algorithm_version`、`template_version`；Auto.js 可校验最低支持版本；不兼容时拒绝使用结果。
- **Auto.js 启动方式**：使用显式 Intent（`action=...ACTION_RECOGNIZE`，`packageName` + 透明 Activity）传 request 路径/ID；Apk 处理完成后 `finish()`。若测试发现 Android 12 后台启动受限，则改为 Auto.js 先切前台再启动，或评估显式 broadcast/service，但必须实测；第一版不引入常驻服务。

---

## 7. 性能与内存预估（待实测，不虚报）

- 输入分辨率 720×1280，RGB 三通道约 2.76 MB；颜色掩膜/形态学是主要耗时点，远大于 117×1024 位的 Hamming 1-NN。
- 117 模板仅约 117 KB 原始 32×32 二值数据（未压缩 120 KB 左右；PNG 更小）；模板一次加载后可复用，Hamming 计算在毫秒级，绝不是瓶颈。
- 不需要 GPU/NNAPI、大型模型、OCR、网络、实时视频；进入关卡识别一次即可。
- 目标预算（**仅作为阶段 5 的验收目标，不是已测得数据**）：冷启动到结果 JSON 尽量控制在可接受范围（建议目标 ≤ 2 秒，视 MuMu 冷启动而定）；热调用（Activity 内存驻留后）目标 ≤ 500 ms；Peak memory 目标 ≤ 80 MB。最终以阶段 5 在 `emulator-5554` 上实测的冷启动、模板加载、10×10、15×15、首次/后续耗时与内存为准。
- 优化顺序：单次识别不循环 → 模板只加载一次 → 尽量在 ROI 上计算、避免重复整图转换 → 避免不必要 Bitmap/Mat 拷贝 → 及时释放 Mat/Bitmap → 必要时再考虑复用缓冲/二值位集。任何优化后必须重跑逐步对照，不能牺牲像素一致性。

---

## 8. 分步骤实施计划（每个阶段完成后提交并推送 GitHub）

> 每个阶段只做本阶段范围；阶段结束更新 `docs/00_STATUS.md`，记录测试命令、结果、改动文件、提交哈希和下一步。**禁止跨阶段堆积大改**，避免上下文爆炸。

### 阶段 0（当前）：审计与分步计划

- 已完成：原仓库源码/模板/测试结果阅读；MuMu 与 Auto.js 环境检查；慢图浏览目录/截图确认；风险与动态 N 方案。
- 交付物：本文件 + `docs/00_STATUS.md`。
- 验收：用户确认仓库名/可见性、构建方式；确认开始阶段 2。
- 提交计划：新仓库创建后，首次提交 `docs: add phase-1 audit and staged Android plan`。

### 阶段 1：新仓库与 Python golden baseline

- 前置：确认新 GitHub 仓库名/可见性并创建仓库；不修改原仓库 `f03ffb4`。
- 任务：
  1. 把原仓库 6 张样本 + “慢图浏览”16 张截图登记到 `testdata/screenshots/`，生成 SHA256 manifest；标注 `- 副本.png` 为带人工红线/箭头的诊断图，不混入准确率统计。
  2. 在 `reference_py/` 编写**只读引用原仓**的 golden baseline 导出脚本，冻结模板（117 份）与所有参数；输出每张图的棋盘 bbox、frozen layout 结果、10/15 的 N 证据、每块提示板 bbox、每个字块切分、修正后 bbox、归一化图哈希、预测数字、top-1 Hamming 距离、分组与最终线索。逐项对 10×10 的 `layout_ok=False` 及真实 N 做显式记录，不篡改原结果。
  3. 在 `reference_py/` 实现动态 N 参考逻辑（独立文件，不修改冻结 `src/`），用 15×15 三张 + 10×10 三张 + 新 10×10 截图验证；修复 `draw_board_grid` 的 15 默认猜测问题（在新参考实现中），记录检测方法与 fallback。
  4. 写 `docs/02_golden_baseline.md`，提交并推送。
- 验收：
  - 原仓库 `git status` 仍干净，提交仍为 `f03ffb4`；
  - 15×15 的识别结果与现有 150/150 基线完全一致（同源口径注明）；
  - 10×10 新参考逻辑输出 N=10、10+10 块板、正确 `cell` 和 `layout.ok=True`；原冻结输出与修正输出都有记录；
  - 所有 golden JSON 可重复生成，模板数=117，SHA256 可核对。
- 提交：`feat(baseline): freeze python golden outputs and add dynamic-N reference`

### 阶段 2：Android 最小可运行验证（ABI/OpenCV/JSON）

- 前置：确定构建工具链；若本机安装，使用便携 JDK 17 + Android cmdline-tools + platform-tools/platform/build-tools，不污染原 Python 环境；或 GitHub Actions 构建。
- 任务：
  1. 创建 `android-recognizer/` Gradle 工程，包名 `com.habppygh.shuzhi.recognizer`（可配置）；minSdk 建议 24，compileSdk/targetSdk 以 OpenCV 与 MuMu API 32 实测为准，targetSdk 32/33 需权衡 scoped storage。
  2. 接入 OpenCV Android SDK；确保 AAR/native 包含 `x86_64`；APK 安装到 `emulator-5554`。
  3. `sync_templates.ps1` 从原项目同步 117 份 `*_norm.png` 到 assets 并生成 manifest（模板数、类别、SHA256）。
  4. 实现最小 Activity：读取指定图片路径 → 加载模板 → 输出一个最小 JSON（模板数、图片尺寸、版本）；通过 `adb shell am start` 或 Auto.js 6 启动；验证不崩溃、OpenCV 加载成功。
  5. 测试读写共享目录权限和原子写；记录 `adb install`、启动、日志与输出。
- 验收：APK 在 MuMu 上可安装、可启动；模板加载数=117；能读取真机截图并写出 JSON；`lib/x86_64/libopencv_java4.so` 存在并加载；无网络/无 OCR/无常驻服务。
- 提交：`feat(android): bootstrap recognizer apk with opencv x86_64 and template assets`

### 阶段 3：算法移植与逐步对照

- 任务（按依赖顺序，小步提交或小步测试）：
  1. `InkMask` + `CharBands` + `TemplateNormalizer` + `TemplateClassifier` + `AdvanceGrouper` 的单元测试（含 Python `round` 银行家舍入、阈值边界、空 mask、并列距离）。
  2. 动态 N `LayoutDetector`：颜色掩膜 → 形态学 → 连通域 → 候选棋盘 → 提示板分类 → 网格线/板数仲裁；错误返回结构化原因。
  3. 编排 `RecognizerEngine`：逐图输出与 golden 同字段的 JSON（debug 模式导出逐字块 norm 哈希/距离）。
  4. 逐项差异定位：棋盘 bbox/N、cell、行列板 bbox、字块切分、norm 哈希、pred、d1、分组、线索；先跑 15×15 再跑 10×10，再到全部截图。
- 验收：
  - 15×15 三张：所有中间字段与 Python golden 对齐（含 150/150 口径说明）；10×10 三张 + 新 10×10：N=10 且线索与 golden/人工核对一致；
  - 任何差异都有步骤级归因（不通过改 Python golden 迁就 Android）；
  - 两位类别 10~15 不被拆开；模板不完整/异常图返回 `unknown`/`error`，不编造结果。
- 提交：每个逻辑模块/阶段一个可回退提交；最终 `feat(android): port layout and glyph pipeline with parity checks`。

### 阶段 4：Auto.js 6 通信与游戏调用样例

- 任务：
  1. 实现请求/响应 JSON schema、原子写、超时、并发锁、request_id 校验、版本字段、错误码。
  2. 写 `autojs6/recognize_demo.js`：捕获/定位截图 → 写请求 → 启动 APK → 轮询结果 → 解析/校验 → 打印行/列线索；不包含游戏求解和点击逻辑，保持识别模块独立。
  3. 在 MuMu 中实测 Auto.js 6 启动 Activity、共享目录权限、文件可见性、退到后台/回到游戏流程；记录 MCP 401 与 ADB 兜底情况。
- 验收：Auto.js 6 能一键识别截图并拿到完整 N 行/N 列数组；重复调用/缺失文件/超时/旧响应场景有正确处理；无识别模块与游戏操作硬耦合。
- 提交：`feat(ipc): add atomic json protocol and autojs6 demo launcher`

### 阶段 5：性能优化与异常鲁棒性

- 任务：按第 7 节顺序做必要优化；测试冷启动、模板加载、首次识别、后续识别、10×10/15×15 耗时、峰值内存；测试异常图（非数织、裁剪、已填棋盘、缺板、空提示板、损坏 PNG）返回结构化错误/warnings。
- 验收：提交真实测量报告；优化前后逐项对照通过；不引入 OCR/网络/大模型/GPU；内存/耗时无虚报。
- 提交：`perf(android): measure cold/warm latency and harden error handling`

### 阶段 6：严格回归、交付与后续模板流程

- 任务：
  1. 用 `testdata/screenshots/` 全部截图和未来新增独立样本跑 Python 基准 vs Android 逐项差异报告；单独列出同源样本与独立样本，不把 150/150 说成独立盲测 100%。
  2. 打包交付：Android Studio 源码、可安装 APK、Auto.js 6 调用示例、JSON 接口文档、安装/MuMu 配置说明、Python/Android 对照报告、性能报告、已知问题、模板更新操作说明。
  3. 写 `docs/05_parity_report.md`、`docs/06_performance_and_known_issues.md`；确认后续补样本流程：Windows Python 补模板 → `sync_templates.ps1` → 重新构建/更新模板包 → Android 回归。
- 验收：APK 在 MuMu 可安装使用；Auto.js 6 可获得完整识别结果；所有测试证据真实可复现；原 Python 仓库保持可用且未被破坏。
- 提交：`release: v1.0.0 android recognizer, autojs demo and parity reports`

---

## 9. 风险与应对

| 风险 | 影响 | 应对/验证 |
|---|---|---|
| 本机无 JDK/SDK/Gradle | 无法本地构建 APK | 阶段 2 前确认并安装便携工具链，或使用 GitHub Actions 构建后下载 APK；先验证最小空 APK 再移植 |
| OpenCV Python 5.1.0 与 Android OpenCV 版本差异 | 插值/形态学/连通域像素细节不同，导致 Hamming/结果偏差 | 固定版本并记录；逐步骤对比中间图；优先复刻相同算法和参数；若版本无法一致，定位具体 API 差异并做像素级验证，不直接调阈值 |
| x86_64 native 库缺失 | MuMu 启动即崩溃/UnsatisfiedLinkError | 构建后解包检查 ABI；`adb install` 后看 logcat；必要时换 OpenCV 发行包/构建带 x86_64 的库 |
| Android 12 scoped storage | APK 读不到 Auto.js 写入文件或写不出结果 | 共享目录 + MANAGE_EXTERNAL_STORAGE 实测；准备 ContentResolver/MediaStore 或 targetSdk 方案备用 |
| Python `round` 与 Kotlin 舍入不同 | 归一化宽度/粘贴坐标差 1px，模板距离改变 | 统一实现 `Math.rint` 银行家舍入；单测覆盖 `.5` 边界 |
| 列板 `img_bbox` 宽高颠倒（已知 Python 字段问题） | 对照报告误报差异或 Android 复刻错误 | 识别结果不受影响；golden/Android 均输出修正后的真实 bbox，并在报告标明原 Python 字段问题 |
| 10×10/15×15 网格线检测受已填格子或红线干扰 | N 误判或 fallback 猜 15 | 网格线 + 板数 + 几何一致性仲裁；不可确认时返回 `unknown`/错误；不默认 15；用空棋盘和已填/标注图分别回归 |
| 模板样本不足（12~15 各 1、0 仅 1 份等） | 新关卡误识别 | 在报告标注 LOW_SAMPLE/同源风险；保留用户后续补样本流程；不伪造独立盲测覆盖率 |
| Auto.js MCP 401/不可用 | 无法直接用 MCP 操作设备 | 先用 MuMu ADB 固定 `-s emulator-5554`；阶段 4 实测 `app.startActivity`；MCP 配对后再接入，不阻塞主线 |
| 权限/Activity 启动限制 | Auto.js 无法启动 APK 或 APK 无法回写 | 透明 Activity + 显式 Intent + 共享目录；在 MuMu 实测，不假设桌面行为 |
| 多 ADB 设备入口（5555/16384/emulator-5554） | 命令命中离线/重复设备 | 所有脚本固定 `-s emulator-5554`，先检查 `adb devices` |

---

## 10. 需用户确认的两项（开工前）

1. **新 GitHub 仓库名与可见性**：默认建议 `shuzhi-android-recognizer`（public）。如需其他名称/private 请指定；确认后由助手创建并推送首个计划提交。
2. **APK 构建环境**：本机目前没有 JDK/Android SDK/Gradle。建议方案 A：在本机安装便携 JDK 17 + Android cmdline-tools + platform/build-tools（约 1~2 GB，可直接构建、ADB 安装到 MuMu 验证）；方案 B：使用 GitHub Actions 构建 APK 后下载（本机仍需 ADB 安装验证）。请确认选择 A、B，或提供已有的 Android Studio/SDK 路径。

> 其余实现细节（包名、模板目录结构、JSON 扩展字段）可按本文默认值推进；若用户无异议，阶段 2 起按默认执行。