# S1：数织开源求解算法选型与源码审计

- 报告日期：2026-12-17
- 本轮范围：仅审计 GitHub 开源求解器、评估源码/许可证/Kotlin 移植方案、设计接口、测试方案与后续阶段计划。
- 本轮未做：未修改 Android 业务代码、未修改 Python 仓库、未修改 Auto.js 脚本、未实现正式 Solver、未实现点击、未生成 APK、未接入任何网页或在线求解服务。
- 审计方式：把候选仓库浅克隆到独立临时目录，实际阅读核心源码，调用 GitHub API 核对许可证/仓库元数据，运行第三方原有测试，并用独立探针脚本调用第三方求解器做边界与性能观测。临时目录位于 `C:\Users\946955300\AppData\Local\Temp\shuzhi_s1_audit`，不属于项目交付物。

## A. 最终结论

### A.1 首选方案

**首选参考项目：`tsionyx/pynogram`**（<https://github.com/tsionyx/pynogram>，Apache-2.0，审计提交 `25434a1cd40ca443325319bbdac2d6690e72fa7f`）。

选择理由：

1. **许可证明确且允许修改/集成**：仓库根目录有完整 Apache-2.0 `LICENSE` 文件，GitHub API 元数据也是 `Apache-2.0`。允许复制、修改、派生和分发，也允许把修改后的实现集成进自有项目，只需遵守 Apache-2.0 的署名、许可证副本、变更说明等义务。
2. **算法经过真实测试覆盖**：内置超过 200 个测试，实际覆盖了唯一解、多解、无解、输入校验、重复求解、复杂回溯（`test_depth_search`）等关键场景；审计时在临时 Python 3.11 环境运行测试，失败前统计为 **181 passed、1 skipped、1 failed**，唯一失败是访问外部站点的网络证书测试，不是求解算法失败；与多解/无解/搜索深度直接相关的 6 个 `test_board.py` 测试单独运行全部通过。
3. **显式支持“最多找 N 个解”**：`pynogram/core/backtracking.py` 的 `Solver(board, max_solutions=..., timeout=..., max_depth=...)` 原生支持找到第二个解后停止，避免“找到一个解就宣称唯一解”的常见错误。
4. **具备无解/矛盾处理机制**：BGU 行求解器遇到不可能的行会抛出 `NonogramError`，传播和搜索阶段都会捕获矛盾并回退；棋盘完全未解时可由上层转换为 `unsolvable`。
5. **支持矩形棋盘**：`BlackBoard(columns, rows)` 中列数与行数独立；审计探针中的 3×2 矩形棋局仅靠传播即求解完成。
6. **算法结构完整，适合作为纯 Kotlin 重写参考**：包含行级动态规划（BGU 风格的 DP 行求解器）、行列约束传播、矛盾探测、带评分/剪枝的 DFS、深度/时间/解数限制、已完成边缘行列裁减等，能把“为什么这样设计”直接落到 Kotlin 模块设计中。

**不建议直接嵌入 Python 源码**：`pynogram` 是 Python 2/3 兼容项目，依赖 `six`、`memoized`、`svgwrite`，可选 `numpy`，并带颜色非ogram/渲染等本项目不需要的能力。Android 端不应引入 Python 运行时、JNI 或额外 APK；推荐**参考其核心算法与测试场景，用纯 Kotlin 重写一个只支持黑白非ogram、无第三方依赖的 Solver 模块**。如果最终复制了 `pynogram` 的任何源码或测试用例，必须保留 Apache-2.0 许可证与版权声明，并标注修改。

### A.2 备选方案

**备选参考项目：`ThomasR/nonogram-solver`**（<https://github.com/ThomasR/nonogram-solver>，Apache-2.0，审计提交 `67d61f4dfded96f689e16ddf11bf80561fa6f4ac`）。

- 优点：Apache-2.0 许可证清晰；有可运行的 JavaScript 单测，审计运行结果为 **70 passing、2 failing**，失败的两个都属于 CLI 输出格式/版本兼容测试，核心求解与非 CLI 测试通过；`pushSolver.js`、`bruteForceSolver.js`、`gapDistributor.js` 的连续块/空隙分配思路适合作为行传播备选参考；`Puzzle.isSolved` 会在最终校验时重算线索。
- 不足：求解入口只追求“找到一个解”，没有 `unique` / `multiple` 分类，没有内置超时/节点预算/最大深度限制，也没有多解提前停止。因此它只适合作为**行求解/传播与校验部分的备选参考**，不能作为完整满足本项目状态语义的首选。

### A.3 对用户指定两个候选的结论

| 项目 | 结论 | 原因 |
|---|---|---|
| `cgissing/Nonogram-Solver` | **不推荐直接复用源码** | 没有 `LICENSE` 文件，GitHub API 返回 `license=NONE`；没有任何仓库测试；README 自述大部分代码由 GPT 生成；求解核心虽结构清晰，但缺少严格输入校验与最终独立校验。无许可证默认保留所有权利，不能直接复制/翻译进自己的项目。 |
| `hyjump/Nonogram-Solver` | **不推荐直接复用源码** | 同样没有 `LICENSE`，GitHub API 返回 `license=NONE`；没有任何测试；`nonogram/solver.py` 与 `nonogram/model.py` 和 `cgissing/Nonogram-Solver` 逐字节相同（SHA256 相同），README 也相同，存在来源/授权链不明确风险。 |

两者可用来帮助理解“候选行模式 + 最小候选分支”的算法思想，但**不应复制其源码或逐行翻译**；本项目主方案应以 Apache-2.0 的 `pynogram` 为主，做纯 Kotlin 实现。

### A.4 直接回答硬性判断

- **最推荐哪个 GitHub 项目？** `tsionyx/pynogram`（Apache-2.0，算法与测试最完整）；备选 `ThomasR/nonogram-solver`（Apache-2.0，行传播/校验参考）。
- **为什么选它？** 明确许可证、真实测试覆盖多解/无解/深搜索、原生 `max_solutions` 与限制参数、矩形支持、算法结构适合 Kotlin 重写。
- **直接复用源码还是 Kotlin 重写？** 推荐**纯 Kotlin 重写核心算法**；不引入 Python/JNI/额外服务。若复制任何代码或测试数据，按 Apache-2.0 保留声明并标注修改。
- **是否适合集成到现有 Android APK？** 适合。放在现有 `:app` 的纯 Kotlin 包内，无 OpenCV/Android 依赖，随后通过新的 solve 入口复用现有文件 IPC 与原子 JSON 写入；**不需要独立 APK**。
- **是否存在许可证风险？** 首选/备选均为 Apache-2.0，低风险，但必须保留许可证与版权声明；用户指定的两个候选无许可证，**高风险，禁止直接复制**。
- **尚未解决的技术风险**：
  1. `pynogram` 没有直接返回 `unique/multiple/unsolvable` 的单一业务 API，矛盾会以 `NonogramError` 抛出，需要在 Kotlin 门面层统一转换并补充独立答案校验。
  2. `pynogram` 默认 `max_depth=440`，源码注释明确提到 Python 递归过深会在约 444 层失败；Kotlin 实现应采用迭代式 DFS 或显式栈，并加节点/时间预算。
  3. `explored_paths`、行模式缓存、候选模式生成在最坏情况下可能占用大量内存/时间；NP 完全问题不存在普适多项式保证，需要缓存上限、节点/时间限制，且**预算耗尽必须返回 `error` 而不是 `unique`**。
  4. 当前识别 JSON 只有标量 `board_size`，没有独立 `rows`/`cols`；当前 10×10/15×15 是正方形，适配器可令 `rows=cols=board_size`；真正非正方形识别需要后续在识别输出中增加可选 `rows`/`cols`，不能破坏现有 IPC。
  5. 本轮未验证 Kotlin 实现性能、真实 Android 运行和后续点击规则；20×20 仅在第三方 Python 探针中观察，尚不能当作 Android 端成绩。
  6. 现有 Android 工程没有测试目录与 JUnit 依赖；S2/S3 需要补充本地单元测试配置，但不改变现有识别代码。

---

## B. 候选仓库对比

### B.1 总表（只列实际克隆并阅读核心源码的仓库）

| 仓库与地址 | 语言 / 星标 | 许可证与审计提交 | 核心算法 | 测试与实跑 | 多解 / 无解 / 唯一 | 性能观察 | Kotlin 移植难度 | 推荐度 |
|---|---|---|---|---|---|---|---|---|
| `cgissing/Nonogram-Solver`<br><https://github.com/cgissing/Nonogram-Solver> | Python，0★ | **无 LICENSE**；GitHub API `license=NONE`；`2243dff`（2026-03-07） | 行候选模式生成 `_line_candidates`，行列候选交集传播 `propagate`，最小候选行列分支 DFS `_best_branch_line` / `dfs` | 仓库无测试；独立探针真实 15×15 22.05ms、20×20 72.36ms | 有 `solved/unsolved/multiple/cancelled`，默认最多 2 解；无独立答案校验；直接 API 对坏输入抛 `IndexError` 或错误接受 0 线索 | 15×15 唯一解 22ms；20×20 全 1 多解 72ms（Python，桌面） | 容易（纯 Python 标准库，算法短） | **不推荐复制（许可证缺失）** |
| `hyjump/Nonogram-Solver`<br><https://github.com/hyjump/Nonogram-Solver> | Python，1★ | **无 LICENSE**；GitHub API `license=NONE`；`7c77227`（2026-01-03） | 与 `cgissing` 的 `solver.py` / `model.py` 逐字节相同 | 仓库无测试；核心文件哈希与上项完全一致 | 同上 | 同上 | 同上 | **不推荐复制（许可证与来源不明）** |
| `shinbatsu/Nonogram-Solver`<br><https://github.com/shinbatsu/Nonogram-Solver> | Python，15★ | MIT；`2a4a1af`（2025-05-24） | `line_solver.py` 行 DP 求强制格；`main.py` 对未定格逐格尝试 X，失败改点，缺少完整回溯框架 | 仓库无测试 | 不判断唯一/多解；`solve()` 返回含 `'?'` 棋盘，无结构化错误；对复杂回溯谜题不保证完整求解 | 未做独立性能探针；代码规模小 | 容易，但需重写搜索层 | 不推荐作为主算法；仅 MIT 小参考 |
| `monkeyArms/nonogram`<br><https://github.com/monkeyArms/nonogram> | JavaScript，54★ / 16 forks | MIT；`a61efe2`（2019-12-09） | `src/solver.js`：人类规则式行/列约束传播，逐步认领可确定格；无回溯搜索 | 仓库无测试文件（`package.json` 的 test 脚本只报错） | `solve()` 只返回是否推进/可解，不区分 `unique` / `multiple`；不处理必须先猜的谜题 | 逻辑传播快，但能力受规则限制 | 容易 | 不推荐作为完整 Solver；可参考简单规则传播 |
| `tsionyx/pynogram`<br><https://github.com/tsionyx/pynogram> | Python，32★ / 5 forks | **Apache-2.0**；`25434a1`（2024-07-08） | BGU 行 DP（`BguSolver`）+ 传播 `propagation.solve` + 矛盾探测 + DFS（`backtracking.Solver`），支持颜色/黑白 | 原测试：**181 passed, 1 skipped, 1 failed**（失败为外网证书测试）；关键 6 个 board 测试单独 **6 passed** | 原生 `max_solutions`，找满 2 解立即停；无解以 `NonogramError`/`solution_rate==0` 表现；完整穷尽后 1 解即唯一；无独立答案校验 | 真实 10×10 传播 7.17ms，15×15 13.28ms；20×20 全 1 找 2 解 2.72s（含 Python 日志开销） | 中高（需拆出黑白子集并用 Kotlin 重写 DP/搜索） | **首选** |
| `ThomasR/nonogram-solver`<br><https://github.com/ThomasR/nonogram-solver> | JavaScript，30★ / 12 forks | **Apache-2.0**；`67d61f4`（2017-12-14） | `pushSolver.js`（行推）+ `bruteForceSolver.js`（空隙分配求解）+ `gapDistributor.js` + `guessAndConquer.js`（猜测并验证） | Mocha：**70 passing, 2 failing**；失败均在 `CLI` 测试，核心测试通过 | 只返回首个解；`Puzzle.isSolved` 可重算校验；不检测多解，无 timeout/max_depth 参数 | 核心单测 13s 全包；未做 15×15/20×20 性能探针 | 中（算法直观，需补多解/限制/校验） | **备选** |
| `Hes-Siemelink/Nonogram`<br><https://github.com/Hes-Siemelink/Nonogram> | Kotlin，0★ | MIT；`7b96e50`（2023-10-10） | `LogicSolver` 枚举行候选做基础传播；`RecursiveSolver` 逐格 DFS 找第一个解 | 仓库有 Kotlin 测试，但 Gradle 7.5.1 因 `plugins.gradle.org` TLS 握手失败、Gradle 8.7 因无法从 Gradle 插件仓库解析 `org.jetbrains.kotlin.jvm:1.8.0`，**测试均未能运行** | 只找一个解；空线索处理较脆弱；无多解/深度/超时/最终校验 | 未执行（依赖无法拉取） | 易读，但成熟度低 | 不作为主/备选；可看 Kotlin 写法 |

### B.2 许可证审计明细

| 仓库 | LICENSE 文件 | 许可证类型 | 允许修改/集成 | 义务与风险 | 能不能直接复制代码 |
|---|---|---|---|---|---|
| `cgissing/Nonogram-Solver` | **不存在** | 无（GitHub `license=NONE`） | 未授权 | 默认版权保留；无明确许可，不能复制、修改或再分发；README 说明大多数代码由 GPT 生成，权利来源不清 | **不能** |
| `hyjump/Nonogram-Solver` | **不存在** | 无（GitHub `license=NONE`） | 未授权 | 同上；与 `cgissing` 核心文件完全同哈希，两者关系/授权链未声明 | **不能** |
| `shinbatsu/Nonogram-Solver` | `LICENSE` | MIT | 允许，需保留版权与许可声明 | 无 copyleft 义务；需保留 MIT 文本 | 可以（但算法本身不完整，不建议照搬） |
| `monkeyArms/nonogram` | `LICENSE` | MIT | 允许，需保留版权与许可声明 | 同上 | 可以（但只适合简单传播参考） |
| `tsionyx/pynogram` | `LICENSE` | Apache-2.0 | 允许，含专利授权 | 保留版权/许可证/NOTICE（仓库无额外 NOTICE 文件时保留 LICENSE 与声明）；修改文件需显著标注变更；不要求把整个自有项目开源 | **可以**，需合规署名与标注；本项目仍优先纯 Kotlin 重写 |
| `ThomasR/nonogram-solver` | `LICENSE` | Apache-2.0 | 允许，含专利授权 | 同上 | **可以**，需保留 Apache-2.0 声明 |
| `Hes-Siemelink/Nonogram` | `LICENSE` | MIT | 允许，需保留版权与许可声明 | 同上 | 可以，但代码成熟度不足，不建议直接引入 |

结论：许可证方面，`pynogram` 与 `ThomasR` 均清晰可合规使用；`cgissing` / `hyjump` 没有许可证，**不得直接复制或翻译其核心源码进项目**。`pynogram` 与 `ThomasR` 的 LICENSE 与 GitHub 元数据一致，未发现源码另附冲突许可证的情况。

---

## C. 核心算法源码分析

### C.1 `cgissing/Nonogram-Solver` 与 `hyjump/Nonogram-Solver`（两份核心代码相同）

审计文件：

- `nonogram/solver.py`
- `nonogram/model.py`
- `README.md`
- 哈希核对：两仓库 `nonogram/solver.py` 均为 `d0b02d41f7552f2450f30a531149d98c7b02b6b8bc19be27a67ac21a986c3588`；`nonogram/model.py` 均为 `51a5a11d5e78c79d9134af3435f35c8a0ed9a3cfa502e0cc4d5ede73bc590c70`。

实际实现：

1. **候选模式生成**：`nonogram/solver.py::_line_candidates(length, blocks, line_state)`（第 37–102 行）带 `lru_cache(maxsize=20000)`。`place(idx, pos)` 递归放置每一段连续黑块：
   - 计算剩余块最小长度与必留空格，得到当前块允许的 `start` 范围；
   - 要求块前空格不能撞到已知 `FILLED`，块内不能撞到已知 `EMPTY`；
   - 块之间强制放置一个 `EMPTY` 分隔格；
   - 回溯时把 `line` 恢复为 `EMPTY`；
   - 空线索 `blocks=()` 时，若行内已有 `FILLED` 返回空候选，否则返回全 `EMPTY` 唯一候选。
2. **行列传播**：`propagate`（第 133–178 行）反复遍历所有行和列：
   - 用 `_line_candidates` 生成当前行/列所有相容模式；
   - 若候选为空，判定分支矛盾返回 `ok=False`；
   - 用 `_intersect_candidates`（第 105–118 行）求所有候选的交集：某格在所有候选里取值相同则固定，否则保留 `UNKNOWN(-1)`；
   - 直到一整轮没有新格子被固定停止。`propagate_once` 是一次行列扫描版本。
3. **搜索与下一步选择**：
   - `_best_branch_line`（第 217–253 行）在未完全确定的行、列中，选择“候选数 > 1 且候选数最少”的一条线作为分支线（MRV 思路）；
   - `dfs(cur_grid, depth)`（第 268–297 行）先传播；已全部确定则保存 `solutions.append(...)`；否则取最优线的候选，逐候选复制棋盘、把整条线赋值为候选中 `0/1`，递归；每个候选互相排斥，因此分支之间不会产生相同完整解；
   - `max_solutions` 默认 2；每轮候选循环前检查 `len(solutions) >= max_solutions` 提前结束；搜索耗尽只有 1 个解才返回 `status="solved"`，找到第 2 个返回 `status="multiple"`，没有解返回 `status="unsolved"`。
4. **输入校验与不足**：
   - `Puzzle`（`model.py`）在加载 JSON 时校验宽高、线索类型、正整数和块长度，但独立调用 `solve_nonogram` 不会自动走这层校验；
   - 审计探针直接调用 `solve_nonogram`：
     - 行线索数量不匹配 → `IndexError: list index out of range`；
     - 列线索数量不匹配 → `IndexError: list index out of range`；
     - 负数线索 → `IndexError: tuple index out of range`；
     - `0` 线索 → 被错误接受并最终返回 `unsolved`，而不是非法输入错误；
   - 没有超时、节点数/深度硬上限；`lru_cache(maxsize=20000)` 在候选模式巨大时可能高内存；每层为每个候选复制整个棋盘，深搜索有拷贝/栈风险；
   - 没有从最终答案矩阵重新计算行列线索的独立校验；
   - `SolveStats` 有 `iterations / nodes / max_depth / fixed_cells`，但只用于统计，不限制搜索预算。

### C.2 `tsionyx/pynogram`（首选参考）

审计文件：

- `pynogram/core/line/bgu.py`
- `pynogram/core/line/machine.py`
- `pynogram/core/propagation.py`
- `pynogram/core/backtracking.py`
- `pynogram/core/board.py`
- `pynogram/core/common.py`
- `tests/test_board.py`
- `tests/test_reader.py`
- `requirements.txt`
- `tox.ini`
- `README.rst`

实际实现：

1. **行求解器**：`BguSolver`（`bgu.py`）对单条线用动态规划，而不是枚举所有模式：
   - `get_sol(position, block)` / `fill_matrix_top_down(position, block)` 用记忆化递归判断“前缀 `position+1` 格容纳前 `block` 个块是否可行”；
   - `add_cell_color` 在 `solved_line` 中用 `BOTH_COLORS` 标记“既能是黑也能是白”，仅在所有可行路径都一致时固定；`can_place_block` 检查已有白格；
   - 不可解时 `_solve` 抛出 `NonogramError('Bad line')`；
   - `machine.py` 还提供基于有限状态机的行求解实现，支持彩色。
2. **约束传播**：`pynogram/core/propagation.py::solve(board, ...)` 对行/列进行传播，结合快照/恢复、矛盾模式和脏行/脏列索引更新；一旦某条线矛盾，向上抛 `NonogramError`。
3. **矛盾消去与探测**：`backtracking.Solver`（`backtracking.py` 第 60 行起）：
   - `probe(cell_state, rollback=True/False)` 给某格假定一个颜色并调用 `propagation.solve(..., contradiction_mode=True)`；若矛盾，恢复快照，排除该颜色并传播新信息；
   - `_solve_jobs` 优先队列处理探测任务，收集成功假定的解出率（rate）；
   - `_probes_from_rates` 按解出格比例和邻接优先级给候选格/颜色排序；
   - 搜索前还会用 `shrink_board` 裁掉已完全确定的边缘行列，降低搜索规模。
4. **DFS 搜索与下一步选择**：
   - `solve()`（第 448 行起）先做传播；若 `board.is_solved_full` 为真，直接 `set_finished()` 返回（这种完全由约束传播确定的棋盘就是唯一解）；
   - 否则先做矛盾探测，再做 `search()` 递归 DFS；
   - `search()` 对候选状态分支，设置假定后调用 `_try_state`，递归进入更深层；失败时恢复棋盘并尝试该格其他颜色；`_is_explored(path)` / `_set_explored(path)` 用排序后的假定路径集合避免重复探索；
   - 解登记：`_add_solution()` 先用 `propagation.solve(board, contradiction_mode=True)` 复核，再调用 `board.add_solution()`；`MultipleSolutionGrid.add_solution()` 会检查 `_current_state_in_solutions()` 去重；
   - 限制：`_limits_reached(depth)` 检查 `max_solutions` 与 `timeout`；`max_depth` 默认 440。找到第二个解后 `max_solutions=2` 触发提前停止；
   - 唯一/多解/无解语义：`max_solutions=2` 且搜索自然耗尽后 `len(board.solutions)==1` 才是唯一；找到 2 个立即 `multiple`；传播或搜索矛盾/没有任何完整解时为无解；但注意**传播直接解完时 `board.solutions` 可能为空**，上层需要把“传播后全确定”识别为唯一解，并做独立答案校验。
5. **测试证据**：
   - `tests/test_board.py::TestSolution::test_several_solutions`：含不确定格的谜题经求解后得到多解标记；
   - `TestContradictions::test_many_solutions`：明确断言 `len(board.solutions) == 2`；
   - `TestContradictions::test_chessboard`：断言求解后 `solution_rate == 0`（无解）；
   - `TestContradictions::test_depth_search`：用 `max_solutions=2, timeout=600` 求解需要回溯的谜题，断言 `len(board.solutions) == 1`、`is_solved_full`、`is_finished`；
   - `TestBoard::test_columns_and_rows_does_not_match` 与 `test_row_does_not_fit`：分别验证行列/线索数量不匹配和线索放不下时抛 `ValueError`；
   - 审计实际运行：在临时 venv 中安装 `pytest/six/memoized/svgwrite`；Python 3.11 下 `memoized` 依赖已移除的 `inspect.getargspec`，先在审计 venv 加兼容垫片 `inspect.getargspec -> ArgSpec(...)`（未修改被审计仓库任何文件）后运行：
     - `pytest -q`：`1 failed, 181 passed, 1 skipped, 3 warnings in 93.61s`；唯一失败为 `tests/test_reader.py::TestNonogramsOrg::test_black_and_white`，原因是外网访问 SSL 证书校验失败；
     - `pytest tests/test_board.py -q -k "solutions or chessboard or unsolvable or depth"`：`6 passed, 33 deselected in 18.99s`。
6. **性能与局限**：
   - 独立探针（Python 3.11，桌面）：真实 10×10 仅传播 7.17ms，真实 15×15 仅传播 13.28ms；3×2 矩形 0.76ms；2×2 多解 3.98ms 找到 2 解；1×20 极长单行 0.69ms；2×2 空棋盘/全黑均 0.37ms；20×20 每行每列线索 `[1]` 找 2 解耗时 2717.67ms（含大量 INFO 日志与矛盾探测开销）；
   - 无解输入在探针中由 `propagation.solve` 抛出 `NonogramError`，说明上层必须捕获并分类，而不是直接让异常冒泡成 `error`；
   - `max_depth=440` 与 Python 递归限制相关；`explored_paths` 为无界集合；矛盾探测对每个候选格做多次传播，20×20 简单多解明显慢于候选模式 DFS；
   - 源码中没有找到最终答案矩阵对原始线索的独立重算校验（求解器本身依赖行/列约束，但仍需按本项目要求在 Kotlin 门面层重新计算校验）。

### C.3 `ThomasR/nonogram-solver`（备选参考）

审计文件：`src/solvers/pushSolver.js`、`src/solvers/bruteForceSolver.js`、`src/Strategy.js`、`src/index.js`、`src/Puzzle.js`、`test/bruteForceSolver.test.js`、`test/pushSolver.test.js`、`test/runTestsOnJSON.js`、`puzzles/ambiguous.json`、`package.json`。

- `pushSolver.js`：对单行做连续块推入，使用 `gapDistributor` 枚举满足“块间至少 1 空格”的空隙分配；找到能推出的格子。
- `bruteForceSolver.js`：基于 `gapDistributor` 递归拆分 `solveGap`，把能确定的位置强制并循环传播；作为猜测后的验证/传播器。
- `guessAndConquer.js`：未确定时挑格子猜一种状态，调用 `solve` 检查是否可解；只返回**第一个**有效解，不继续搜索第二个解；`Puzzle.isSolved` 会独立重算行列线索校验当前棋盘。
- 测试：`npm install` 后现有 Mocha 测试为 **70 passing、2 failing**；两个失败是 `test/cli.test.js` 中 CLI 输出对象格式与旧断言不匹配（`commander/Node` 环境差异），不是核心 Solver 测试失败。
- 结论：可作为行推/空隙分配与最终 `isSolved` 校验的参考；但必须额外实现 max_solutions=2、唯一/多解分类、预算限制。

### C.4 其他候选简析

- `shinbatsu/Nonogram-Solver`：`line_solver.py` 用 DP 判断行内每个格能否为黑/白并给出确定格；`main.py` 的 `solve()` 对未定格按“剩余黑格数”排序后尝试 `X`，失败回退为 `.`，但成功时不会回溯到更早的猜测，也没有多解/唯一判断与结构化错误；只适合作为行 DP 思路参考。
- `monkeyArms/nonogram`：`src/solver.js` 是基于规则的逻辑求解（行列模式、可认领格），没有 DFS；`solve()` 只返回布尔值；不满足复杂回溯、多解、无解分类要求；MIT 许可适合查看规则实现但不能解决本项目核心需求。
- `Hes-Siemelink/Nonogram`：Kotlin 源码直观，`LogicSolver` 枚举单行可能解并迭代传播；`RecursiveSolver` 对第一个未定格递归设置、试到第一个解即停；没有多解检测、没有 timeout/max_depth、没有最终验证，且空线索可能触发列表访问问题；Gradle 7.5.1 测试因插件站点 TLS 握手失败、Gradle 8.7 因无法解析 Kotlin 插件依赖均未能实跑，成熟度与覆盖率不足。

### C.5 独立探针实测对照（真实游戏线索 + 边界）

探针脚本位于临时审计目录 `probe_solvers.py`，不写入项目仓库。关键结果：

| 用例 | `cgissing` / `hyjump` 核心（相同） | `pynogram` |
|---|---|---|
| 真实 10×10（第 19 关线索） | `status=solved, n_sol=1, nodes=1, depth=0, iters=3, time=3.07ms` | 传播直接完成，`is_solved_full=True, time=7.17ms` |
| 真实 15×15（第 35 关线索） | `status=solved, n_sol=1, nodes=1, depth=0, iters=4, time=22.05ms` | 传播直接完成，`is_solved_full=True, time=13.28ms` |
| 矩形 2×3：行 `[[2],[1]]`，列 `[[2],[1],[]]` | `solved, n_sol=1, depth=0, time=0.25ms` | 传播直接完成，`time=0.76ms` |
| 无解 2×2：行 `[[2],[]]`，列 `[[],[2]]` | `status=unsolved, n_sol=0, nodes=1, time=0.11ms` | 传播抛出 `NonogramError: ... Bad line`（需上层分类为 unsolvable） |
| 多解 2×2：行 `[[1],[1]]`，列 `[[1],[1]]` | `status=multiple, n_sol=2, nodes=3, depth=1, time=0.26ms` | 找到 2 解，`solutions=2`，`time=3.98ms` |
| 全空 2×2：行 `[[],[]]`，列 `[[],[]]` | `status=solved, n_sol=1, time=0.09ms` | 传播直接完成，`time=0.37ms` |
| 全黑 2×2：行 `[[2],[2]]`，列 `[[2],[2]]` | `status=solved, n_sol=1, time=0.10ms` | 传播直接完成，`time=0.37ms` |
| 极端 1×20：行 `[[20]]`，列 20 个 `[1]` | `status=solved, n_sol=1, time=0.61ms` | 传播直接完成，`time=0.69ms` |
| 20×20 全 1 多解：行/列均 20 个 `[1]` | `status=multiple, n_sol=2, nodes=21, depth=19, time=72.36ms` | 找到 2 解并停止，`time=2717.67ms`（含日志/探测开销） |
| 重复求解 15×15 两次 | 结果完全一致：`repeat_15x15_equal: True` | `test_repeat_solutions` 原测试通过 |
| 行线索数量不匹配 | `IndexError: list index out of range` | `BlackBoard` 抛 `ValueError: Number of boxes differs`（原测试有断言） |
| 负数线索 | `IndexError: tuple index out of range` | 输入校验预期 `ValueError`（由上层严格校验） |
| 0 线索 | 返回 `unsolved`（错误接受） | `BguSolver` 抛 `NonogramError` |
| 报告 JSON 示例 3×4 谜题 | `status=solved, n_sol=1`，解为 `1100 / 0101 / 0111` | 传播直接完成，`is_solved_full=True`，解同为 `1100 / 0101 / 0111` |

---

## D. 推荐的 Kotlin 架构

### D.1 放在现有 Android 项目的什么位置

现有 Android 工程是单模块 `:app`：

- 根工程：`android-recognizer/settings.gradle.kts`，`rootProject.name = "shuzhi-android-recognizer"`，只 `include(":app")`；
- Kotlin 插件 `1.9.24`，AGP `8.5.2`，Gradle `8.7`，JVM `17`；`compileSdk 34` / `minSdk 24` / `targetSdk 32`；
- 当前包名：`com.habppygh.shuzhi.recognizer`，已有 `MainActivity.kt`、`RecognizerEngine.kt`、`LayoutDetector.kt`、`InkMask.kt`、`TemplateRecognizer.kt`、`OpenCvUtils.kt`；
- 依赖仅 `org.opencv:opencv:5.1.0`，`app/src/test` 目前不存在；
- 现有 APK 入口：`com.habppygh.shuzhi.recognizer/.MainActivity`，action `com.habppygh.shuzhi.recognizer.ACTION_RECOGNIZE`，文件 IPC 请求字段 `request_id / image_path / output_path / debug_mode`（`request_path` 为请求文件入口），结果使用 `.tmp` + `fsync` + rename 原子写入。

**推荐位置：在现有 `:app` 中新增纯 Kotlin 包**

```text
android-recognizer/app/src/main/java/com/habppygh/shuzhi/recognizer/solver/
├── SolverModels.kt          # 输入/输出/状态/错误/统计的数据类与枚举
├── SolverInputValidator.kt  # JSON 对象 -> SolverInput 的严格校验与 error_path
├── LineSolver.kt            # 单行 DP / BGU 风格传播器（只依赖 Kotlin 标准库）
├── PropagationEngine.kt     # 行列队列、脏行/列传播、矛盾判定
├── SearchSolver.kt          # 迭代 DFS、分支启发式、maxSolutions=2、节点/时间预算
├── SolutionValidator.kt     # 从答案矩阵独立重算行列线索并定位不一致
├── SolverJson.kt            # JSON 序列化/反序列化（Android 自带 org.json）
└── NonogramSolveFacade.kt   # 对外唯一入口 solve(input, budget): SolveOutput
```

**不放独立 APK，不引入 JNI，不加网络/服务器依赖。** Solver 包不 `import` Android、OpenCV、Auto.js 相关类，只依赖 Kotlin/JVM 标准库；后续 S2/S3 可在 `app/src/test/java/.../solver/` 用 JUnit 做纯 JVM 单元测试。若以后需要给别处复用，再把纯 Kotlin 源码提取成独立 `:solver-core` module（本轮不动工程结构）。

### D.2 数据模型

```kotlin
enum class SolveStatus { UNIQUE, MULTIPLE, UNSOLVABLE, ERROR }

data class SolverInput(
    val rows: Int,
    val cols: Int,
    val rowClues: List<List<Int>>,
    val colClues: List<List<Int>>,
)

data class SolverBudget(
    val maxSolutions: Int = 2,
    val maxNodes: Int = 200_000,
    val timeoutMs: Long = 3_000,
    val maxDepth: Int = 512,
)

data class SolveOutput(
    val status: SolveStatus,
    val rows: Int,
    val cols: Int,
    val solution: List<String>? = null,
    val filledCells: List<Cell> = emptyList(),
    val sampleSolutions: List<List<String>> = emptyList(),
    val validation: ValidationResult = ValidationResult.notChecked(),
    val stats: SolverStats = SolverStats(),
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val errorPath: String? = null,
)
```

- `rows` 与 `cols` 独立，不假设相等；行长度用 `cols`，列长度用 `rows`。
- 单元格状态内部使用 `UNKNOWN = -1`、`EMPTY = 0`、`FILLED = 1`，与现有识别/报告术语一致。
- `ValidationResult` 至少包含 `checked`、`rowCluesMatch`、`colCluesMatch`、`errors`。

### D.3 算法执行流程

1. **严格校验输入**（`SolverInputValidator`）：
   - `rows`、`cols` 必须是整数且在合理上限内（默认上限 `64`，目标 10/15/20 均在其中；超限错误码 `dimension_too_large`）；
   - `row_clues` 数量必须等于 `rows`，`col_clues` 数量必须等于 `cols`；
   - 每条线索必须是整数数组；允许空数组 `[]` 表示该行/列为空；每个数字 `>= 1`（`0`、负数、浮点、字符串、null 全部拒绝）；未知字段拒绝；
   - 每行线索满足 `sum(row_clues[r]) + max(0, size - 1) <= cols`；每列满足 `sum(col_clues[c]) + max(0, size - 1) <= rows`；违反时给 `error_path`，例如 `row_clues[3]`；
   - 任何非法输入立即返回 `status=error`，不进入求解。
2. **构造棋盘**：`rows × cols` 全 `UNKNOWN`。
3. **行列约束传播**（`PropagationEngine` + `LineSolver`）：
   - 行/列求解器采用“BGU 风格 DP 或等价的可行性 DP + 前后向可达性”，计算一条线在给定线索和已知格约束下：
     - 是否存在至少一个合法模式；不存在返回 `LineContradiction`；
     - 哪些格在所有合法模式中必为 `1` 或必为 `0`；其余保持 `UNKNOWN`；
   - 用脏行/脏列队列：行被修改后把相关列入队，列被修改后把相关行入队；每轮记录传播轮数，直到没有新确定格；
   - 若任意行/列矛盾：判定 `unsolvable`（不是 `error`）。
4. **判断是否已完成**：
   - 全部格已确定（无 `UNKNOWN`）且传播无矛盾 → 直接得到一个候选解，但仍继续执行第 6 步独立校验；由于所有格都由约束强制确定，判为 `unique`。
5. **搜索**（`SearchSolver`）：
   - 采用**迭代式 DFS**（显式栈/回溯 trail），避免递归过深；维护 `depth`、`nodes`、`elapsedMs`、`solutions`；
   - 每个搜索节点先做传播；若全确定则把解登记（使用规范化序列去重，避免同解重复登记），若 `solutions.size >= 2` 立即停止并返回 `multiple`；
   - 未完成时选择一个未确定格分支：按“最少可选状态 → 约束最紧/邻居最少”启发式选格，并列时按 `(row, col)` 升序保证确定性；每个未定格子分支为 `FILLED` 与 `EMPTY` 两个互斥状态，二者划分完整解空间，因此不需要依赖“找到一个解即成功”的剪枝；
   - 若想增强难度较高谜题的传播速度，可在候选数安全上限内加入“行候选模式分支”（参考 `cgissing` 的 `_best_branch_line`），但必须用 DP 可行性校验且不对候选数量设隐性截断；默认先实现二元格分支 + 行 DP 传播，保证正确性；
   - 每次进入/退出分支使用 trail 或只复制必要数组恢复状态；`nodes` 或 `timeoutMs` 或 `maxDepth` 到达上限时，**立即停止并返回 `status=error, error_code="solver_limit_reached"`**，在 `stats` 记录已找到解数与停止原因；**绝不返回 `unique`**；
   - 行求解器缓存：按 `(lineLength, clueList, lineState)` 做 LRU 缓存（例如上限 20,000 项）；缓存只是加速，不改变结果。
6. **独立答案校验**（`SolutionValidator`）：
   - 对每个候选答案矩阵，从头扫描每一行/列，按标准规则重新计算连续黑块并转换成线索数组；
   - 与原始 `row_clues` / `col_clues` 逐项比较（数组长度、每个值顺序都必须一致）；
   - 任一不一致：丢弃该答案，若为唯一候选直接返回 `status=error, error_code="validation_failed"`，并带 `error_path` 如 `row_clues[3]`、`expected=[...]`、`actual=[...]`；不得输出 `unique`，不得进入后续点击；
   - 仅当所有已返回解校验通过，且：
     - 搜索完整结束（未触发预算限制）且有效不同解数量 == 1 → `unique`；
     - 找到至少 2 个不同有效解 → `multiple`（可附前 2 个 `sample_solutions` 供诊断，但 `solution` 置空、`filled_cells` 置空）；
     - 传播/搜索矛盾且无解 → `unsolvable`；
     - 输入非法/内部异常/预算耗尽/校验失败 → `error`。
7. **输出构造**：只有 `status=unique` 且 `validation.checked=true && row_clues_match=true && col_clues_match=true` 时才填充 `solution`（每行长度为 `cols` 的 `'0'/'1'` 字符串）和 `filled_cells`（按 row-major 顺序列出所有 `'1'`）。后续坐标转换只消费已验证的 `unique`。

### D.4 与现有识别 APK / IPC 的集成方式

- **本轮不改** `MainActivity.kt`、`RecognizerEngine.kt`、`ACTION_RECOGNIZE`、现有请求/响应字段、Auto.js 脚本。
- S4 集成时采用**增量入口**，不破坏旧行为，建议二选一（在 S4 选定一个后固定）：
  1. 新增独立 action/入口处理 solve 请求（例如同一 `MainActivity` 根据 `request_type: "solve"` 分支，或新增独立 `SolveHandler` 类；旧 `ACTION_RECOGNIZE` 分支保持原样）；或
  2. 新增独立 `ACTION_SOLVE` 入口文件，仅调用纯 Kotlin `NonogramSolveFacade`。
- 建议请求 JSON 增加 `request_type` 默认 `"recognize"`，只有显式 `"solve"` 才进入 Solver 分支，避免 Auto.js 现有调用被误判；结果同样 `.tmp` + `fsync` + rename 原子写 JSON。
- Solver 输入适配器映射现有识别 JSON：
  - 现在识别输出有 `row_clues`、`col_clues`、`board_size`（标量 N），没有独立 `rows`/`cols`；当前 10×10/15×15 正方形场景可映射 `rows = cols = board_size`；
  - 若后续识别模块增加可选 `rows`/`cols`，适配器优先使用它们，缺失时回退到 `board_size`；本阶段不修改识别模块；
  - 识别返回 `status` 非 `success`（如 `warning` 且线索可疑、`error`）时，Solver 调用方应拒绝求解并返回结构化错误，不要静默猜测。

---

## E. JSON 接口设计

### E.1 输入格式（严格校验）

输入必须且只包含以下字段：

```json
{
  "rows": 3,
  "cols": 4,
  "row_clues": [[2], [1, 1], [3]],
  "col_clues": [[1], [3], [1], [2]]
}
```

该示例为非正方形 3×4 谜题，唯一解为 `1100 / 0101 / 0111`（已用第三方探针验证唯一）。真实 15×15 输入只需把 `rows/cols` 设为 15，并给出 15 条行线索与 15 条列线索（可来自识别 JSON 的 `row_clues` / `col_clues`）。

校验规则：

1. 顶层必须是 JSON object，禁止缺失字段和额外未知字段（严格模式）。
2. `rows`、`cols` 必须是正整数，默认上限 64；`rows` 与 `cols` 允许不相等。
3. `row_clues.length == rows`，`col_clues.length == cols`。
4. 每条线索必须是整数数组；允许 `[]`（全空行/列）；每个数字必须是 `>= 1` 的整数，不允许 `0`、负数、浮点数、字符串、null。
5. 行线索必须满足 `sum(row_clues[r]) + max(0, clueCount - 1) <= cols`；列线索必须满足 `sum(col_clues[c]) + max(0, clueCount - 1) <= rows`。
6. 任何不满足均返回 `status=error`、`error_code="invalid_input"`、`error_path` 指向具体路径（如 `row_clues[2]`、`cols`），不进入求解。

### E.2 输出格式

通用字段：

| 字段 | 类型 | 说明 |
|---|---|---|
| `status` | string | 仅 `unique` / `multiple` / `unsolvable` / `error` |
| `rows` / `cols` | int | 回显输入尺寸 |
| `solution` | string[] \| null | 仅 `unique` 时为 `rows` 行字符串，每行长度 `cols`，字符为 `0` 或 `1`；其他状态为 `null` |
| `filled_cells` | object[] | 仅 `unique` 时为所有 `1` 格 `{row, col}`（0-based，row-major）；其他状态为空数组 |
| `sample_solutions` | string[][] | `multiple` 时可返回前 2 个不同解供诊断；其他状态为空数组 |
| `validation` | object | `checked`（是否执行校验）、`row_clues_match`（bool/null）、`col_clues_match`（bool/null）、`errors`（string[]） |
| `stats` | object | `elapsed_ms`、`nodes`、`propagation_rounds`、`solutions_found`、`max_depth`、`limit_reached` |
| `error_code` | string \| null | `invalid_input` / `solver_limit_reached` / `validation_failed` / `internal_error` |
| `error_message` | string \| null | 人类可读错误信息 |
| `error_path` | string \| null | 定位信息，如 `row_clues[2]` |

#### 唯一解示例（`unique`）

对应 E.1 示例：

```json
{
  "status": "unique",
  "rows": 3,
  "cols": 4,
  "solution": ["1100", "0101", "0111"],
  "filled_cells": [
    {"row": 0, "col": 0},
    {"row": 0, "col": 1},
    {"row": 1, "col": 1},
    {"row": 1, "col": 3},
    {"row": 2, "col": 1},
    {"row": 2, "col": 2},
    {"row": 2, "col": 3}
  ],
  "sample_solutions": [],
  "validation": {
    "checked": true,
    "row_clues_match": true,
    "col_clues_match": true,
    "errors": []
  },
  "stats": {
    "elapsed_ms": 1,
    "nodes": 1,
    "propagation_rounds": 2,
    "solutions_found": 1,
    "max_depth": 0,
    "limit_reached": false
  },
  "error_code": null,
  "error_message": null,
  "error_path": null
}
```

#### 多解示例（`multiple`）

输入 `rows=2, cols=2, row_clues=[[1],[1]], col_clues=[[1],[1]]`：

```json
{
  "status": "multiple",
  "rows": 2,
  "cols": 2,
  "solution": null,
  "filled_cells": [],
  "sample_solutions": [
    ["10", "01"],
    ["01", "10"]
  ],
  "validation": {
    "checked": true,
    "row_clues_match": true,
    "col_clues_match": true,
    "errors": []
  },
  "stats": {
    "elapsed_ms": 1,
    "nodes": 3,
    "propagation_rounds": 2,
    "solutions_found": 2,
    "max_depth": 1,
    "limit_reached": false
  },
  "error_code": null,
  "error_message": null,
  "error_path": null
}
```

说明：`multiple` 不输出可供点击的 `solution` / `filled_cells`；调用方只能做诊断展示，不得进入点击流程。`validation.row_clues_match/col_clues_match=true` 表示已对返回的样本解分别重算并校验通过。

#### 无解示例（`unsolvable`）

输入 `rows=2, cols=2, row_clues=[[2],[]], col_clues=[[],[2]]`：

```json
{
  "status": "unsolvable",
  "rows": 2,
  "cols": 2,
  "solution": null,
  "filled_cells": [],
  "sample_solutions": [],
  "validation": {
    "checked": false,
    "row_clues_match": null,
    "col_clues_match": null,
    "errors": ["no-solution"]
  },
  "stats": {
    "elapsed_ms": 1,
    "nodes": 1,
    "propagation_rounds": 1,
    "solutions_found": 0,
    "max_depth": 0,
    "limit_reached": false
  },
  "error_code": null,
  "error_message": null,
  "error_path": null
}
```

#### 非法输入示例（`error`）

输入 `{"rows": 2, "cols": 2, "row_clues": [[2], [0]], "col_clues": [[], [2]]}`（`[0]` 非法）：

```json
{
  "status": "error",
  "rows": 2,
  "cols": 2,
  "solution": null,
  "filled_cells": [],
  "sample_solutions": [],
  "validation": {
    "checked": false,
    "row_clues_match": null,
    "col_clues_match": null,
    "errors": ["invalid clue value"]
  },
  "stats": {
    "elapsed_ms": 0,
    "nodes": 0,
    "propagation_rounds": 0,
    "solutions_found": 0,
    "max_depth": 0,
    "limit_reached": false
  },
  "error_code": "invalid_input",
  "error_message": "clue values must be positive integers",
  "error_path": "row_clues[1][0]"
}
```

#### 下游消费强制条件

下一阶段坐标/点击流程只允许在以下全部成立时继续：

```text
status == "unique"
&& validation.checked == true
&& validation.row_clues_match == true
&& validation.col_clues_match == true
&& solution != null
```

任何 `multiple`、`unsolvable`、`error`、校验失败都不得生成点击坐标，不得默认猜测或截断求解。

---

## F. 测试方案

### F.1 测试原则

- S2/S3 的 Solver 单元测试放在 `android-recognizer/app/src/test/java/com/habppygh/shuzhi/recognizer/solver/`，纯 JVM 运行，不依赖 MuMu。
- 所有测试必须真实执行并保存输出；禁止为了通过而修改现有识别模块或降低断言。
- 真实关卡线索来自现有仓库 golden / 真实运行记录；合成小棋盘必须给出完整输入与预期结果；第三方谜题若引用 `pynogram` 测试夹具，保留 Apache-2.0 来源说明并本地固化，不能联网拉取。
- 验收要求同时覆盖：状态正确、答案正确、独立校验、确定性、性能预算以及不破坏识别回归。

### F.2 测试用例设计表

| 编号 | 测试项 | 输入数据来源与输入 | 预期状态 / 答案或验证方式 | 验收标准 | S1 已有证据（候选探针，不是 Kotlin 结果） |
|---|---|---|---|---|---|
| T01 | 10×10 唯一解 | 真实 golden：`baseline/golden/10MuMu-20261216-094514-750.json`；行线索 `[1 1],[2 2],[2 2 3],[3 4],[9],[6],[7],[2],[10],[4 4]`；列线索 `[3 3],[3 3],[1 4 2],[2 3 2],[2 3 1],[1 4 2],[6 2],[6 2],[3 1 2],[1]` | 预期 `unique`；答案须通过独立重算线索；与 pynogram 参考解逐格一致 | `status=unique`、`validation` 两个 true、`filled_cells` 与 `solution` 一致、确定性通过、耗时有记录 | cgissing：`solved, n_sol=1, 3.07ms`；pynogram：传播完成 `7.17ms` |
| T02 | 15×15 唯一解（真实第 35 关） | 真实运行线索：行 `[5,2],[1,1,3],[7,1],[1,1,1,1,3],[1,1,1,1,7],[1,1,1,1,3],[1,1,1,1,4],[1,1,1,1,3],[1,1,1,1,2],[6],[4,8],[3,9],[1,1,7],[1,1],[1,7]`；列 `[8],[3,2],[1,10],[1,1,4],[1,10],[3,1],[7,4],[2],[1,5],[3,3,1],[3,3,1],[5,3,1],[1,1,2,3,1],[2,1,3,3,1],[2,1,3,3,1]` | 预期 `unique`；逐行扫描重算 15 行/15 列线索完全一致；与 pynogram 参考解比对 | 同上；S3 将预期解固化为 `expected_solution` 并锁定哈希 | cgissing：`solved, n_sol=1, 22.05ms`；pynogram：传播完成 `13.28ms` |
| T03 | 非正方形唯一解 | E.1 的 3×4 输入：行 `[[2],[1,1],[3]]`，列 `[[1],[3],[1],[2]]` | 预期 `unique`，答案 `["1100","0101","0111"]`，`filled_cells` 共 7 个 | 答案逐格相等、行列长度分别为 3/4、校验 true | cgissing：`solved, n_sol=1`，答案一致；pynogram：传播直接完成，答案一致 |
| T04 | 无解输入 | `rows=2, cols=2, row_clues=[[2],[]], col_clues=[[],[2]]` | 预期 `unsolvable`，`solution=null`，`filled_cells=[]`，不抛未捕获异常 | `status=unsolvable`、校验未执行、无点击数据；不得返回 `unique` 或 `error` | cgissing：`unsolved, n_sol=0`；pynogram：`NonogramError: Bad line`（需门面捕获） |
| T05 | 多解输入 | `rows=2, cols=2, row_clues=[[1],[1]], col_clues=[[1],[1]]` | 预期 `multiple`；至少找到 2 个不同解，两个样本解都通过重算验证 | 命中共 2 解后提前停止；不得返回 `unique`；`solution=null` | cgissing：`multiple, n_sol=2, 0.26ms`；pynogram：找到 2 解 `3.98ms` |
| T06 | 全空棋盘 | `rows=2, cols=2, row_clues=[[],[]], col_clues=[[],[]]` | 预期 `unique`，`["00","00"]`，`filled_cells=[]` | 不因空线索崩溃，答案正确、校验 true | cgissing：`solved, n_sol=1, 0.09ms`；pynogram：传播完成 `0.37ms` |
| T07 | 全黑棋盘 | `rows=2, cols=2, row_clues=[[2],[2]], col_clues=[[2],[2]]` | 预期 `unique`，`["11","11"]`，`filled_cells` 4 个 | 同上 | cgissing：`solved, n_sol=1, 0.10ms`；pynogram：传播完成 `0.37ms` |
| T08 | 极端线索 | ① 1×20 全满：行 `[[20]]`，列 20 个 `[1]`；② 20×1 全空：行 20 个 `[]`，列 `[[]]`；③ 1×20 行 `[[10]]` 且列 20 个 `[]` | ① 预期 `unique`，20 个 `1`；② 预期 `unique`，20 个 `0`；③ 预期 `unsolvable`（行要求 10 黑但每列要求空） | 长单行/单列边界不越界；①/② 答案正确；③ 返回 `unsolvable` | ① cgissing `solved, 0.61ms`；pynogram `0.69ms`；②③ 在 S2/S3 实跑 |
| T09 | 需要回溯的复杂谜题 | ① 6×6：列线索 `[[3],[1],[2],[2],[1,1],[1,1]]`，行线索 `[[1,2],[1],[1],[3],[2],[2]]`（来自 pynogram `test_many_solutions`）；② S3 本地固化 pynogram `test_depth_search` 使用的 PBN 3469 谜题夹具（注明来源，不联网） | ① 预期 `multiple`（pynogram 原测试断言 2 个解）；② 预期 `unique` 且搜索完成、找到 1 解 | ① 解数 ≥2 且提前停止；② `unique`、答案校验通过、深度记录有效；不得栈溢出 | pynogram 原测试 `test_many_solutions`、`test_depth_search` 在关键 6 项中通过（共 6 passed） |
| T10 | 非法输入 | 逐项：① 缺 `rows`；② `rows=0`；③ `row_clues` 数量不匹配；④ `col_clues` 数量不匹配；⑤ 线索 `[0]`；⑥ 线索 `[-1]`；⑦ 线索 `[1.5]`；⑧ 线索 `["2"]`；⑨ 线索超长（如 3×4 行 `[5]`）；⑩ 顶层数组或坏 JSON | 全部预期 `status=error`，`error_code=invalid_input`，`error_path` 指向具体字段，无未捕获异常 | 每个负例都有独立断言；输出可 JSON 序列化；不进入求解 | 已有反例证据：cgissing 对数量不匹配抛 `IndexError`、对 `0` 返回 `unsolved`；pynogram 原测试有 `test_columns_and_rows_does_not_match` / `test_row_does_not_fit` 通过 |
| T11 | 重复求解稳定性 | 对 T02 的 15×15 输入连续运行 20 次（禁用/忽略 `elapsed_ms` 比较） | 每次 `status=unique`、`solution`、`filled_cells`、`validation` 完全一致 | 20/20 一致；无随机性、无全局状态污染 | cgissing 两次结果完全相等；pynogram `test_repeat_solutions` 通过 |
| T12 | 候选模式数量较多的性能测试 | ① 单行长度 20，线索 `[2,2,2,2]`（合法模式数 715）；② 20×20 行列均 20 个 `[1]`（大量多解） | ① `LineSolver` 能正确处理该行（不崩溃、结果与穷举一致）；② 预期 `multiple`，找到 2 解后立即停止 | ① 单个行求解记录耗时且不超内存；② 不枚举全部解；在预算内返回 `multiple`；若触预算必须返回 `error` 而非 `unique` | cgissing 对 ②：`multiple, n_sol=2, 72.36ms`；pynogram：2 解 `2717.67ms` |
| T13 | 20×20 / 非正方形大尺寸 | 20×20 全黑（行 20 个 `[20]`，列 20 个 `[20]`）预期 `unique`；20×15 全黑（行 20 个 `[15]`，列 15 个 `[20]`）预期 `unique`；15×20 全空预期 `unique` | 支持 20×20 及矩形，答案逐格正确；20×15 答案行长度 15、列长度 20 | 支持 rows≠cols，20×20 不崩溃；结果校验 true；记录耗时 | 1×20 与 20×20 多解探针已通过；20×15/15×20 在 S3 实跑 |
| T14 | 求解器不破坏现有识别 | 现有 17 张 golden 截图、`scripts/run_android_batch.ps1 -Compare`、`scripts/run_autojs6_ipc.ps1`、真实 Auto.js 运行 | 识别 17/17 PASS、10×10/15×15 线索与 golden 一致、Auto.js 延迟与截屏路径不受影响 | S2/S4 合并后重跑全部回归；现有 `ACTION_RECOGNIZE` 请求/响应字段完全不变 | S1 基线：17/17 PASS、Auto.js 真实第 35 关已成功；S1 未改业务代码 |

### F.3 性能与资源要求（S2/S3 验收目标）

| 项目 | 目标 / 要求 |
|---|---|
| 10×10 唯一解 | 在 MuMu 上热态目标 ≤ 200ms；桌面 JVM 单测记录实际值，不得明显慢于 Python 参考 |
| 15×15 唯一解 | 在 MuMu 上热态目标 ≤ 500ms；传播即可解出的题目应优先走无搜索快速路径 |
| 20×20 常见题 | 目标 ≤ 2000ms；若触发预算，必须返回 `error / solver_limit_reached`，禁止卡死或误报 `unique` |
| 最坏情况保护 | 默认 `maxNodes=200000`、`timeoutMs=3000`、`maxDepth=512`（可配置）；每次测试记录实际节点数/深度/耗时 |
| 内存 | 行缓存 LRU 上限约 20,000 项；不在每个搜索节点复制整张大图（优先 trail/增量恢复）；20×20 不出现 OOM |
| 确定性 | 相同输入在相同预算下返回相同 `status`、`solution`、`filled_cells`、`validation`（允许 `elapsed_ms` 变化） |
| 正确性优先 | 唯一性只能由“搜索完整耗尽且仅 1 个解 + 独立校验通过”证明；预算耗尽/异常/校验失败绝不标记 `unique` |

### F.4 可执行测试落点与命令

S2/S3 按以下组织落地，测试代码直接调用纯 Kotlin 门面 `NonogramSolveFacade.solve(SolverInput, SolverBudget)`，不经过 Activity/OpenCV：

| 测试文件（计划） | 覆盖编号 | 关键断言 |
|---|---|---|
| `app/src/test/.../solver/SolverUniqueTest.kt` | T01、T02、T03、T06、T07、T08①②、T13 | `status==UNIQUE`；`solution` 行数=`rows`、列数=`cols`；`filled_cells` 与字符串一致；`validation` 双 true；独立重算线索一致 |
| `app/src/test/.../solver/SolverStatusTest.kt` | T04、T05、T08③ | 无解返回 `UNSOLVABLE`；多解返回 `MULTIPLE` 且 `solutions_found==2`、`solution==null`、不返回 `UNIQUE`；`sample_solutions` 两个不同且都校验通过 |
| `app/src/test/.../solver/SolverBacktrackingTest.kt` | T09、T11、T12 | 难谜题有回溯且结果正确；20 次重复结果一致（忽略 `elapsed_ms`）；20 长度单行候选数为 715；预算耗尽返回 `ERROR/solver_limit_reached`，不误报 `UNIQUE` |
| `app/src/test/.../solver/SolverValidationTest.kt` | T10、T12① | 每个非法输入返回 `ERROR/invalid_input` 与准确 `error_path`；不抛未捕获异常；校验器能定位人为注入的不一致 |
| `app/src/test/.../solver/SolverRegressionTest.kt` | T14（配合现有脚本） | 原有 17 张 golden 与识别 IPC 回归结果保持 17/17 PASS |

执行命令（S2/S3 在 `android-recognizer` 目录下，使用项目现有便携 Gradle 8.7 与 JDK 17）：

```powershell
$env:JAVA_HOME = "C:\Users\946955300\shuzhi-android-toolchain\jdk"
& "C:\Users\946955300\shuzhi-android-toolchain\gradle\bin\gradle.bat" test --no-daemon --console=plain
```

验收时保留完整测试日志与 JSON/性能输出文件，任何失败用例必须修复实现或由用户确认后调整设计，不能通过修改识别基准或放宽断言来“变绿”。

---

## G. 下一阶段实施计划

| 阶段 | 输入 | 输出 | 通过条件 |
|---|---|---|---|
| **S1：开源算法选型与源码审计（本轮）** | 两个指定 GitHub 候选、公开 GitHub 开源候选、现有 Android/Python 仓库 | 本报告 `docs/S1_SOLVER_ALGORITHM_AUDIT.md`（仅新增该文档） | 报告完成 A–G 全部要求；未修改业务代码；用户可据此确定下一轮实现 `pynogram` 参考的纯 Kotlin Solver |
| **S2：独立 Kotlin Solver 实现** | 本报告的架构、JSON 接口与 pynogram/ThomasR 算法参考 | `app/src/main/java/.../solver/` 下纯 Kotlin 类；不接 UI、不接点击、不改识别入口 | 可在 JVM 单元测试直接调用 `NonogramSolveFacade.solve`；无 Android/OpenCV/网络依赖；Kotlin 1.9.24/JVM 17 编译通过；旧 APK 识别路径未变 |
| **S3：独立测试和算法正确性验证** | F 节测试集、真实 10×10/15×15 线索、本地硬谜题夹具 | `app/src/test/.../solver/` 测试、测试报告与性能记录 | T01–T14 中 Solver 相关用例全部通过；多解/无解/唯一/预算耗尽语义全部断言；重复求解稳定；20×20 性能目标有实测数据；任何失败不得通过放宽断言处理 |
| **S4：对接 Android 识别 JSON** | 现有识别响应 JSON（含 `status/board_size/row_clues/col_clues/board_bbox`）与 Solver 模块 | 增量 solve 入口/适配器与文件 IPC 结果 JSON；保留 `ACTION_RECOGNIZE` 与现有 Auto.js 调用 | 原识别接口无破坏；从识别 JSON 取线索可得到 `unique/multiple/unsolvable/error` 结构化结果；识别非 `success` 时拒绝求解；文件原子写入与 `request_id` 回显复用 |
| **S5：答案校验和坐标转换** | S4 的 `unique` 输出、识别 `board_bbox`、棋盘尺寸 | 已校验答案、`filled_cells`、格子中心像素坐标（仅坐标，不点击） | 只在 `status=unique` 且校验双 true 时生成坐标；使用 `x = left + (col + 0.5) * (right - left) / cols`、`y = top + (row + 0.5) * (bottom - top) / rows`；坐标来自真实 `board_bbox`，不硬编码 720×1280；每个坐标落在对应格内（边界测试通过）；不假设空白格需要点击 |
| **S6：Auto.js 点击执行** | S5 坐标 JSON、Auto.js 6 环境、明确点击规则 | Auto.js 点击模块/脚本（仅按确认规则点击目标格） | 先在暂停/单步或测试关卡验证点击映射与节奏；点击前强制检查 `unique + validation`；不点击 `multiple/unsolvable/error`；不擅自假设空白格操作；有可回滚/停止逻辑 |
| **S7：真实游戏端到端验收** | 真实游戏关卡、S4–S6 全链路、测试记录 | 真实关卡运行记录、截图/结果 JSON、回归与验收报告 | 至少完成多个 10×10/15×15 真实关卡端到端验证；识别→求解→校验→坐标→点击全部成功；多解/无解/错误场景不误点；原有识别 17/17 回归仍通过；交付物打包并留存证据 |

---

## 本轮汇报汇总

### 审计过的仓库

1. `cgissing/Nonogram-Solver`（无许可证，不推荐复制）
2. `hyjump/Nonogram-Solver`（无许可证，不推荐复制）
3. `shinbatsu/Nonogram-Solver`（MIT，无测试，不完整）
4. `monkeyArms/nonogram`（MIT，无测试，仅逻辑传播）
5. `tsionyx/pynogram`（Apache-2.0，**首选参考**）
6. `ThomasR/nonogram-solver`（Apache-2.0，**备选参考**）
7. `Hes-Siemelink/Nonogram`（MIT，Kotlin，测试因依赖站点 TLS 未能运行，不推荐主选）

### 阅读过的核心源码文件

- `cgissing/Nonogram-Solver`：`nonogram/solver.py`、`nonogram/model.py`、`README.md`
- `hyjump/Nonogram-Solver`：`nonogram/solver.py`、`nonogram/model.py`、`README.md`（与上者核心文件哈希一致）
- `shinbatsu/Nonogram-Solver`：`main.py`、`line_solver.py`、`dp.py`、`README.md`、`LICENSE`
- `monkeyArms/nonogram`：`package.json`、`src/solver.js`、`LICENSE`
- `tsionyx/pynogram`：`pynogram/core/backtracking.py`、`pynogram/core/propagation.py`、`pynogram/core/line/bgu.py`、`pynogram/core/line/machine.py`、`pynogram/core/board.py`、`pynogram/core/common.py`、`tests/test_board.py`、`tests/test_reader.py`、`requirements.txt`、`tox.ini`、`README.rst`、`LICENSE`
- `ThomasR/nonogram-solver`：`src/solvers/bruteForceSolver.js`、`src/solvers/pushSolver.js`、`src/Strategy.js`、`src/index.js`、`src/Puzzle.js`、`test/bruteForceSolver.test.js`、`test/cli.test.js`、`test/runTestsOnJSON.js`、`puzzles/ambiguous.json`、`package.json`、`LICENSE`
- `Hes-Siemelink/Nonogram`：`RecursiveSolver.kt`、`LogicSolver.kt`、`Puzzle.kt`、`Line.kt`、`Cell.kt`、`build.gradle.kts`、`README.md`、`LICENSE`
- 现有 Android 仓库：`android-recognizer/build.gradle.kts`、`android-recognizer/app/build.gradle.kts`、`android-recognizer/settings.gradle.kts`、`AndroidManifest.xml`、`MainActivity.kt`、`RecognizerEngine.kt`、`docs/05_autojs6_ipc_interface.md`、`docs/00_STATUS.md`

### 运行过的测试及结果

- 两个指定仓库：无仓库自带测试；独立探针运行了真实 10×10/15×15、矩形、无解、多解、全空、全黑、极端 1×20、20×20 多解、重复求解、非法输入等场景，结果见 C.5。
- `pynogram`：临时 venv（Python 3.11 + pytest + 兼容垫片，仅装审计依赖，不改被审计仓库）运行 `pytest -q`：**1 failed, 181 passed, 1 skipped**；失败为外网证书测试；关键 board 测试 `-k "solutions or chessboard or unsolvable or depth"`：**6 passed**。
- `ThomasR/nonogram-solver`：`npm install` 后运行 Mocha：**70 passing, 2 failing**；两个失败均为 CLI 输出格式断言，核心求解测试通过。
- `Hes-Siemelink/Nonogram`：Gradle 7.5.1 因 `plugins.gradle.org` TLS 握手失败，Gradle 8.7 因无法解析 Kotlin 插件依赖（`org.jetbrains.kotlin.jvm:1.8.0`）失败，**测试未运行成功**（如实标记，未用猜测填补）。
- `shinbatsu`、`monkeyArms`、`cgissing`、`hyjump`：仓库无测试文件，未声称通过；仅做源码审计与独立探针。

### 新增文件清单

- 新增：`docs/S1_SOLVER_ALGORITHM_AUDIT.md`（本报告）
- 未新增/未修改：Android Kotlin 源码、Gradle 配置、IPC 接口、Auto.js 脚本、Python 冻结项目
- Python 仓库 `C:\Users\946955300\Doubao\chats\2026-12-16\new-chat\shuzhi-hint-recognition-v2`：HEAD `f03ffb4`，`git status` 干净
- Android 仓库本轮改动前 HEAD：`1d625b2`（`feat(autojs): add 3s start delay before screen capture for switching to game`），除新增本报告外无业务修改

### 是否有意外修改

**无。** 所有第三方仓库均在独立临时目录中操作；审计期间仅在临时 venv 中安装测试依赖并加 `inspect.getargspec` 兼容层，未改动任何被审计仓库文件；未改动原 Python 基准、现有 Android 业务代码、Auto.js 脚本、现有 IPC 接口或 APK。

### 最终推荐及推荐理由

下一轮建议让 Agent **以 `tsionyx/pynogram` 为首选参考，用纯 Kotlin 重写独立 Solver 模块**：放在现有 `:app` 的 `com.habppygh.shuzhi.recognizer.solver` 包，保留现有识别 APK/文件 IPC，不引入 Python/JNI/新 APK；以 `ThomasR/nonogram-solver` 作为行推/校验的备选参考；对 `cgissing` / `hyjump` 仅吸取公开算法思想，**严禁复制代码**（无许可证）。

实现时必须把以下不变量作为硬约束：`maxSolutions=2` 找到第 2 解即停；只有完整穷尽且仅 1 个解并通过独立线索重算校验才返回 `unique`；预算耗尽返回 `error` 而非 `unique`；`multiple/unsolvable/error` 永远不进入坐标点击；矩形 `rows != cols` 全链路支持；坐标转换使用识别模块真实 `board_bbox`，不硬编码分辨率，也不假设空白格必须点击。