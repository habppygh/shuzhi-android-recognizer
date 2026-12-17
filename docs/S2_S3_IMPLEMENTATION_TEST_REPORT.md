# S2 + S3 实施与测试报告：纯 Kotlin 数织求解器

日期：2026-12-17
范围：S2（独立 Kotlin Solver 实现）+ S3（独立测试、性能报告、测试日志）
状态：**已完成，19/19 JUnit 测试通过**

---

## 1. 本轮结论

- 已按 S1 选型参考 `tsionyx/pynogram` 的算法思路，完成纯 Kotlin 黑白数织求解器，放在现有 Android 识别模块的新包：
  `android-recognizer/app/src/main/java/com/habppygh/shuzhi/recognizer/solver/`
- 求解器支持矩形棋盘、`unique / multiple / unsolvable / error` 四种状态、最多找 2 个不同解、节点/时间/深度预算、独立答案校验。
- 真实 10×10 关卡线索与真实 15×15 第 35 关线索均求解为 `unique`，答案逐格与第三方开源探针交叉核对一致；两题都仅需根节点传播即可解出（`nodes=1`）。
- 本轮**没有修改** `MainActivity.kt`、`RecognizerEngine.kt`、识别算法、现有识别 JSON/IPC、Auto.js 脚本或 Python 仓库；没有生成 APK，没有做坐标转换或点击。
- 仅在 `android-recognizer/app/build.gradle.kts` 增加 JUnit 测试依赖与测试日志配置，用于运行独立 JVM 单元测试。

## 2. 新增/修改文件清单

### 2.1 求解器源码（新增）

目录：`android-recognizer/app/src/main/java/com/habppygh/shuzhi/recognizer/solver/`

| 文件 | 职责 |
|---|---|
| `SolverModels.kt` | 公共数据模型：`SolveStatus`、`SolverInput`、`SolverBudget`、`SolverStats`、`Cell`、`ValidationResult`、`SolveOutput`、错误码；饱和计数辅助函数。 |
| `SolverInputValidator.kt` | 严格输入校验：尺寸范围 1..64，行列线索数量匹配，线索值必须为正整数且不超过线长，线索总长度公式校验。 |
| `LineSolver.kt` | 单行/单列 DP：状态 `(pos, k)`，前向可达路径数 + 后向可行完成路径数，计算强制格与每格可黑/可白完成数量，判定整行矛盾。 |
| `PropagationEngine.kt` | 行/列约束传播：队列 + wave 分层迭代，将单行 DP 的强制格写回棋盘；发现矛盾只返回当前棋盘/分支不成立。 |
| `SearchSolver.kt` | 显式栈迭代式 DFS（非递归）+ 传播 + 分支启发式（最小 `min(填黑权重, 填白权重)`，再比总权重）；最大 2 解、按最终矩阵去重、节点/时间/深度预算。 |
| `SolutionValidator.kt` | 独立答案校验：从最终 0/1 矩阵重新计算每一行、每一列线索，与原始输入逐项比较，返回可定位错误字符串。 |
| `NonogramSolveFacade.kt` | 对外门面：输入/预算校验 → DFS 求解 → 状态收口 → 独立校验 → `SolveOutput`；提供测试用时钟注入入口 `solveWithClock`。 |

### 2.2 测试代码（新增）

目录：`android-recognizer/app/src/test/java/com/habppygh/shuzhi/recognizer/solver/`

- `SolverFixtures.kt`：真实 10×10、15×15 第 35 关线索与第三方交叉核对后的期望答案；小尺寸边界/多解/无解/回溯/非正方形/20×20 压力用例。
- `SolverUniqueAndRealGameTest.kt`：T01、T02、T03、T06、T07、T08、T13。
- `SolverStatusAndBacktrackingTest.kt`：T04、T05、T09、T11、T12。
- `SolverValidationTest.kt`：T10 非法输入、线索公式、预算非法、独立校验器损坏矩阵检测。

### 2.3 构建与测试证据

- `android-recognizer/app/build.gradle.kts`：仅新增 `testImplementation("junit:junit:4.13.2")` 与测试日志输出配置。
- `reports/S2_S3/performance.json`：机器可读性能摘要。
- `reports/S2_S3/logs/gradle_testDebugUnitTest.log`：完整 Gradle 测试输出日志。
- `reports/S2_S3/junit-xml/`：3 个测试类原始 JUnit XML 结果。

## 3. 正确性边界落实

### 3.1 分支矛盾只剪枝，不直接判整题无解

- `PropagationEngine.propagate()` 某行/列无合法候选时返回 `valid=false`，只代表当前传入的棋盘（根节点或某个 DFS 分支）矛盾。
- `SearchSolver.solve()` 遇到分支 `!prop.valid` 执行 `continue` 剪枝；仅当显式栈完全耗尽、未触发预算且找到 0 个解时返回 `UNSOLVABLE`。
- 单测 `T09` 使用 4×4 唯一解回溯谜题（`nodes=3, maxDepth=1`）与 5×5 唯一解谜题验证：错误分支被剪掉后仍能继续搜索并返回正确 `UNIQUE`，不会误报无解。

### 3.2 唯一解判定门槛

只有同时满足以下条件才返回 `UNIQUE`：

1. 显式栈搜索完整结束（没有未处理分支）；
2. 未触发 `maxNodes`、`timeoutMs`、`maxDepth` 任一预算；
3. 去重后恰好找到 1 个不同解；
4. 独立校验器重新计算的行线索与列线索全部与输入一致。

如果已找到 1 个解后触发预算限制，返回 `ERROR` + `solver_limit_reached`，不返回 `UNIQUE`。单测 `T11` 用假时钟验证：`solutionsFound=1` 时状态仍为 `ERROR`，`solution=null`，`validation.checked=false`。

### 3.3 线索长度校验公式

按下列公式校验（`clueCount` 是该行/列线索数字数量，不是棋盘尺寸）：

\[
\sum clues + \max(0, clueCount - 1) \le lineLength
\]

- 长度 4 的线索 `[2,1]`：`2+1+(2-1)=4 <= 4` 合法；
- 长度 3 的线索 `[2,1]`：`2+1+(2-1)=5 > 3` 非法，`errorPath="row_clues[0]"`；
- 单测 `T10 clue length formula uses clueCount not board dimension` 覆盖上述正反例。

### 3.4 搜索预算与限制语义

默认预算：`maxSolutions=2`、`maxNodes=200000`、`timeoutMs=3000`、`maxDepth=512`。

- 节点数达到上限且仍有未处理分支 → 立即停止并返回 `ERROR(solver_limit_reached)`；
- 时间达到 `timeoutMs` → 停止并返回 `ERROR(solver_limit_reached)`；
- 分支深度将超过 `maxDepth` → 停止并返回 `ERROR(solver_limit_reached)`；
- 找到第 2 个不同解 → 立即停止并返回 `MULTIPLE`；
- `maxSolutions < 2`、`maxNodes < 1`、`timeoutMs < 1`、`maxDepth < 1` → `ERROR(invalid_budget)`。

### 3.5 本轮刻意不做的事情

- 没有 JSON 解析/序列化文件（S1 报告中的 `SolverJson.kt` 留到 S4）；当前对外接口是 Kotlin `SolverInput` / `SolveOutput`。
- 没有修改或接入 `MainActivity`、`RecognizerEngine`、现有识别 JSON、IPC。
- 没有坐标转换与点击逻辑。
- 没有生成 APK。
- 没有修改 Python 基准仓库和 Auto.js 脚本。

## 4. 测试结果

执行命令：

```powershell
$env:JAVA_HOME = "C:\Users\946955300\shuzhi-android-toolchain\jdk"
$env:ANDROID_HOME = "C:\Users\946955300\shuzhi-android-toolchain\android-sdk"
& "C:\Users\946955300\shuzhi-android-toolchain\gradle\bin\gradle.bat" `
  -p "C:\Users\946955300\Doubao\chats\2026-12-16\new-chat-3\shuzhi-android-recognizer\android-recognizer" `
  :app:testDebugUnitTest --console=plain
```

结果：**BUILD SUCCESSFUL，19 tests completed，19 passed，0 failed**。
3 个测试类 XML 汇总：`SolverStatusAndBacktrackingTest` 8/8、`SolverUniqueAndRealGameTest` 7/7、`SolverValidationTest` 4/4。

| 测试 | 用例 | 预期/实际 | 结果 |
|---|---|---|---|
| T01 | 报告 3×4 示例 | `UNIQUE`，解 `1100/0101/0111`，7 个 filledCells，独立校验双 true | PASSED |
| T02 | 真实 10×10 golden 线索 | `UNIQUE`，与第三方探针答案逐格一致，独立校验双 true | PASSED |
| T03 | 真实 15×15 第 35 关线索 | `UNIQUE`，与第三方探针答案逐格一致，独立校验双 true | PASSED |
| T04 | 无解 2×2 | `UNSOLVABLE`，0 解，`validation.checked=false`，非 error | PASSED |
| T05 | 多解 2×2 | `MULTIPLE`，2 个不同样例解，独立校验双 true，`solutionsFound=2` | PASSED |
| T06 | 全空 2×2 | `UNIQUE`，`00/00` | PASSED |
| T07 | 全黑 2×2 | `UNIQUE`，`11/11`，4 个 filledCells | PASSED |
| T08 | 非正方形 3×5 + 极端 1×20 | 均为 `UNIQUE`，答案与校验通过 | PASSED |
| T09 | 4×4 回溯与 5×5 更深回溯 | 均为 `UNIQUE`，`nodes=3`，错误分支被剪枝后继续求解 | PASSED |
| T10 | 非法输入、线索公式、非法预算 | 全部 `ERROR`，`errorCode`/`errorPath` 可定位 | PASSED |
| T10 | 独立校验器损坏矩阵 | 翻转黑格后行列线索均报错；未填 `-1` 报 `cell[0][0]` | PASSED |
| T11 | 节点预算耗尽 | `ERROR(solver_limit_reached)`，`solution=null`，`limitReached=true` | PASSED |
| T11 | 假时钟：找到 1 解后超时 | `ERROR(solver_limit_reached)`，`solutionsFound=1`，不返回 `UNIQUE` | PASSED |
| T12 | 深度预算耗尽 | 20×20 全 1 线索，`maxDepth=1` → `ERROR(solver_limit_reached)` | PASSED |
| T12 | 20×20 候选压力 | `MULTIPLE`，2 解，默认预算内完成 | PASSED |
| T12 | 高候选数单行 `[2,2,2,2]` 长度 20 | 合法、无强制格、每格可黑/可白路径数均 >0；矛盾状态返回 invalid | PASSED |
| T13 | 真实 15×15 重复求解 20 次 | 20 次均 `UNIQUE`，答案/filledCells/validation 完全稳定 | PASSED |

## 5. 性能结果（本机 JVM 单元测试实际测量）

环境：Windows 本地 PC，JDK 17.0.21.1，Kotlin 1.9.24，Gradle 8.7，JUnit 4.13.2。

| 用例 | 实测耗时 | 节点/深度 | 状态 | 目标/说明 |
|---|---:|---|---|---|
| 真实 10×10 golden | 1 ms | nodes=1, rounds=3 | UNIQUE | 目标 ≤200 ms，通过 |
| 真实 15×15 第 35 关 | 1 ms | nodes=1, rounds=4 | UNIQUE | 目标 ≤500 ms，通过 |
| 3×4 示例 | 0 ms | nodes=1 | UNIQUE | 仅传播 |
| 4×4 回溯 | 1 ms | nodes=3, depth=1 | UNIQUE | 分支搜索 |
| 5×5 回溯 | 0 ms | nodes=3, depth=1 | UNIQUE | 分支搜索 |
| 20×20 全 1 线索（候选压力） | 35 ms（solver 统计 29 ms） | nodes=21, rounds=41 | MULTIPLE | 目标 ≤2000 ms，通过；找到 2 解即停止 |
| 真实 15×15 重复 20 次 | min=0 ms, avg=6.7 ms, max=93 ms | nodes=1/次 | UNIQUE | 稳定；93 ms 为首次/调度毛刺，其余 0–22 ms |

性能 JSON 见 `reports/S2_S3/performance.json`；完整原始测量行见 `reports/S2_S3/logs/gradle_testDebugUnitTest.log` 中的 `PERF ...` 行。

## 6. 已知限制与 S4 对接建议

1. **未做 JSON 接口**：S4 需要把现有识别结果中的 `board_size` 映射为 `rows=cols`，把 `row_clues` / `col_clues` 转为 `SolverInput`，并将 `SolveOutput` 序列化为约定的 JSON 字段（`status`、`solution`、`filled_cells`、`validation`、`stats`、`error` 等）。
2. **未做非正方形识别读取**：Solver 本身已支持矩形（3×5 单测通过），但现有识别 JSON 只有标量 `board_size`；按审阅意见暂不修改识别模块。
3. **独立校验防御分支**：正常求解输出不会触发 `validation_failed`；该校验器已用损坏矩阵单测覆盖，S4 接入时任何校验失败都必须阻断后续坐标/点击流程。
4. **默认预算适用规模**：目标 10×10、15×15、20×20 已在默认预算内验证；更大尺寸（当前输入上限 64×64）可能触发 `solver_limit_reached`，这是预期的保守行为，不会误报唯一解。
5. **下一步**：S4（对接识别 JSON）→ S5（答案校验与坐标转换）→ S6（Auto.js 点击）→ S7（真实游戏端到端验收）。