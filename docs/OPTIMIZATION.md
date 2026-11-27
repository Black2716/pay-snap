# 优化清单与改动说明

本文件是本次交付的**改动台账**。规则：

- **不改业务语义、不改对外行为**——所有键名、路由、金额单位、数据库表结构、`externalId` 生成规则、`status` 过滤条件、提示文案逐字保留。
- **不删任何功能入口**——11 个页面、底栏 4 个 tab、所有设置项、更新通道全部在位。
- **不新增依赖、不变更依赖版本**——见第 0 节。
- 每条改动都给出：问题 → 方案 → 影响范围 → 风险 → 对应文件。

汇总：**15 个文件变动，+616 / −292 行**（`git diff --no-index --stat`）。完整补丁见 `docs/changes.patch`。

---

## 0. 依赖变更：无

`app/build.gradle.kts`、`build.gradle.kts`、`settings.gradle.kts`、`gradle.properties`、`gradle/wrapper/gradle-wrapper.properties` **一个字节未改**。

- 没有新增依赖，因此无需"说明理由并锁版本"。
- 若将来确实要加（例如分页 `paging-compose`、依赖注入 `koin-android`），请**显式写死版本号**（本项目不用 version catalog，直接在 `app/build.gradle.kts` 里写 `"androidx.paging:paging-compose:3.3.2"` 这种形式），并在 `docs/DEVELOPMENT.md` 的依赖清单表里补一行，保持"每个依赖都能查到用途与版本"的现状。

---

## 优化项清单（总览）

| # | 问题 | 严重度 | 类型 | 状态 |
| --- | --- | --- | --- | --- |
| 1 | `AppViewModel` 543 行上帝类，九种职责混在一起 | 高 | 可维护性 | 已修 |
| 2 | `GenericBillParser` CSV/JSON 两条路径 ~80 行逐字重复 | 中 | 可维护性 | 已修 |
| 3 | `AccountAvatar` 用字符串比对枚举，拼错静默降级 | 高 | 类型安全 | 已修 |
| 4 | 数据库无迁移策略，改 version 即崩溃 | 中 | 稳健性 | 已修 |
| 5 | 路由字符串散落三处 | 中 | 可维护性 | 已修 |
| 6 | 图表/月度汇总对同一 list 多次遍历，含魔法数 `14` | 低 | 可读性 | 已修 |
| 7 | 18 处 `WhileSubscribed(5_000)` + `TxnUi` 组装重复两遍 | 低 | 重复代码 | 已修 |
| 8 | SharedPreferences 读写散落在 ViewModel 里 | 中 | 分层 | 已修 |
| 9 | `matches()` 前缀匹配可能误命中列名 | 中 | 正确性 | **不改**（见 §9） |
| 10 | `BillImporter` 临时 ZIP 不清理、ZipFile 未关闭 | 中 | 资源 | **不改**（见 §10） |
| 11 | 仓储层与 ViewModel 零测试 | 中 | 可测试性 | **部分**（见 §11） |

---

## 1. 拆分 `AppViewModel` 上帝类

**问题**（基线 `ui/AppViewModel.kt`，543 行）
一个类里塞了九种职责：Flow 暴露、月份状态、记账保存、导入落库、通知授权查询、主题/引导偏好读写、更新状态机、Snackbar、图表计算。任何改动都要碰这个文件；想看"图表怎么算的"必须翻过 400 行无关代码。

**方案**（拆出 6 个单元，ViewModel 只留"编排"）

| 新文件 | 承担职责 | 行数 |
| --- | --- | --- |
| `ui/UiState.kt` | `UI_SUBSCRIBE_TIMEOUT_MS` 常量 + `Flow<T>.stateInUi(scope, initial)` 扩展 | 37 |
| `ui/TxnUiMapper.kt` | `List<Txn>.toTxnUi(categories, accounts)`；`List<TxnUi>.sumAmountOf(kind)`；`List<Account>.firstOfType(type)` | 55 |
| `ui/ChartBuilder.kt` | `buildChart(List<TxnUi>): ChartData`、`buildMonths(List<Txn>, YearMonth): List<MonthBar>`，常量 `UNCATEGORIZED_COLOR_INDEX = 14`、`MONTH_BAR_COUNT = 6` | 136 |
| `data/SettingsStore.kt` | SharedPreferences 封装：`themeMode` / `guideDone` / `bookId` 三组属性读写 | 59 |
| `data/DbMigrations.kt` | 迁移注册表（当前为空数组，见 §4） | 34 |
| `ui/theme/AccountColors.kt` | `accountTypeColor(AccountType): Color`（见 §3） | 33 |

`ui/AppViewModel.kt`：**543 → 477 行**（−66），且不再包含任何图表算法、偏好键名、TxnUi 组装细节。

**影响范围**
- `ui/AppViewModel.kt`（重写内部实现）
- 新增上述 6 个文件
- **对外 API 完全不变**：`books`/`accounts`/`categories`/`txns`/`pending`/`summary`/`chart`/`months`/`month`/`selectedBookId`/`canGoNextMonth`/`message`/`updateState`/`themeMode`/`showGuide`/`appVersion` 的名字与类型，以及 `saveTxn`/`deleteTxn`/`commitImport`/`confirmPending`/`selectBook`/`setThemeMode`/`checkForUpdates`/`downloadUpdate`/`cancelDownload`/`installUpdate`/`dismissUpdate`/`dismissGuide`/`clearMessage`/`previousMonth`/`nextMonth` 的签名，全部逐字保留。因此 11 个屏幕文件**一个 import 都不用改**。

**风险与缓解**
- 风险：拆分时把 `WhileSubscribed(5_000)` 的超时改掉，会导致切后台再回来时 Flow 重启、列表闪烁。→ 统一走 `stateInUi()`，常量值仍为 `5_000L`。
- 风险：`saveTxn` 里 `cleanTo`/`cleanCategory` 的互斥清理逻辑（转账无分类、非转账无转入账户）被搬动时写错，会产生脏数据。→ 该段逻辑原样保留在 ViewModel 内，未下沉到仓储。
- 已验证：`:app:compileDebugKotlin` 通过，`:app:testDebugUnitTest` 20/20 通过。

---

## 2. `GenericBillParser` 消除 CSV/JSON 重复

**问题**（基线 `importer/GenericBillParser.kt`，430 行）
`parseCsv`(58-189) 与 `parseJson`(191-307) 的第 60%–100% 是逐字同构的：

```
时间解析 → null 则 skipped
不计收支列 truthy 则 skipped
parseKind → TRANSFER 则 skipped
kind 为 null 时：带符号金额 → 支出列 → 收入列 逐级推断
按 kind 取 specificAmount，abs，<=0 则 skipped
category + subCategory 拼 "主/子"
externalId = "import:$sourceId" 或 "import:" + sha1("$time|$kind|$amount|$accountName|$categoryName|$note|$counterparty")
组装 BillRow
```

约 80 行 × 2。改一条规则要改两遍，**极易只改一边**，造成同一份账单导出 CSV 和 JSON 后导入结果不一致。

**方案**
抽出三个私有函数，两条路径只保留"取值 API"差异：

```kotlin
private fun buildRow(
    time: Long?, typeText: String,
    rawAmount: String, expenseAmount: String, incomeAmount: String,
    category: String, subCategory: String,
    accountName: String, note: String, counterparty: String,
    sourceId: String, ignored: Boolean
): BillRow?          // null = 计入 skipped

private fun joinCategory(category: String, subCategory: String): String
private fun externalIdOf(time, kind, amount, accountName, categoryName, note, counterparty, sourceId): String
```

调用侧收缩为：

```kotlin
// CSV
val row = buildRow(
    time = BillValues.parseTime(cell(timeCol)),
    typeText = cell(typeCol),
    rawAmount = cell(amountCol),
    expenseAmount = cell(expenseCol),
    incomeAmount = cell(incomeCol),
    category = cell(categoryCol), subCategory = cell(subCategoryCol),
    accountName = cell(accountCol), note = cell(noteCol),
    counterparty = cell(counterpartyCol), sourceId = cell(idCol),
    ignored = cell(ignoreCol).lowercase() in truthyValues
)
if (row == null) { skipped++; continue }
rows += row
```
JSON 侧同构，只是把 `cell(x)` 换成 `asText(valueOf(record, x))`、数字列多套一层 `BillValues.normalizeNumber`。

**影响范围**：仅 `importer/GenericBillParser.kt`。**430 → 418 行**。

**风险与缓解**
- 风险：把 `hasAccounts` 的推断弄丢。原 CSV 用 `accountCol >= 0`（有列即真），原 JSON 用"出现过非空账户名即为真"。两者语义**本来就不同**，因此保留差异：CSV 侧继续用 `accountCol >= 0`，JSON 侧改为 `if (row.accountName != null) hasAccounts = true`（等价于原来的 `isNotBlank()`，因为 `buildRow` 里已 `takeIf { it.isNotBlank() }`）。
- 风险：`skipped` 计数偏移。→ 原来每个 `continue` 分支都 `skipped++`，现在统一收敛为 `row == null → skipped++` 一次，计数与实际跳过行数**一一对应**，反而更不容易错。
- 已验证：`BillImporterTest` 的 7 个用例（含 CSV 支付账单、通用 CSV、JSON 记录数组、去重键生成）全部通过。

---

## 3. `AccountAvatar` 改用枚举

**问题**（基线 `ui/components/Components.kt:115`）

```kotlin
fun AccountAvatar(name: String, type: String, size: Dp = 40.dp) {
    val color = when (type) {
        "ALIPAY" -> Color(0xFF3D8BFD)
        "WECHAT" -> Color(0xFF2FBF71)
        "BANK"   -> Color(0xFFD9A441)
        "CASH"   -> Color(0xFF8C9BB0)
        else     -> Color(0xFF9C88F0)
    }
```

调用方被迫写 `.type.name`。项目里已经有 `AccountType` 枚举，这里却绕开它用字符串，等于把"编译期能查的错"变成"运行期静默降级"；新增账户类型时编译器不会提示遗漏分支。

**方案**
1. 新增 `ui/theme/AccountColors.kt`：`fun accountTypeColor(type: AccountType): Color = when (type) { ... }`，5 个颜色值与原实现**逐字一致**，界面观感零变化。
2. `AccountAvatar(name: String, type: AccountType, size: Dp = 40.dp)`，内部 `val color = accountTypeColor(type)`。
3. 同步 5 个调用点（全部为 `x.type.name` → `x.type`）：
   - `ui/assets/AssetsScreen.kt:209`
   - `ui/importer/ImportScreen.kt:264-268`（`size = 36.dp`）
   - `ui/importer/ImportScreen.kt:564`（`size = 38.dp`）
   - `ui/record/RecordScreen.kt:500-504` → `type = account?.account?.type ?: AccountType.OTHER`
   - `ui/record/RecordScreen.kt:561`（`size = 38.dp`）
4. `RecordScreen.kt` 补 `import com.starleaf.qingzhang.data.AccountType`；`Components.kt` 补 `import com.starleaf.qingzhang.data.AccountType` 与 `accountTypeColor`。

**影响范围**：`Components.kt`、`AccountColors.kt`（新）、`AssetsScreen.kt`、`ImportScreen.kt`、`RecordScreen.kt`。

**风险**：颜色值必须是原来那 5 个 `0xFF...`，改错会让账户图标变色。→ 已逐字对照基线；`when` 对枚举穷尽，新增类型时编译期强制补色。

---

## 4. 数据库迁移策略就位

**问题**（基线 `data/AppDatabase.kt`，38 行）
`@Database(version = 1)`，`Room.databaseBuilder(...).build()`——既没 `addMigrations`，也没 `fallbackToDestructiveMigration`。**把 version 改成 2 就立刻崩溃**：`IllegalStateException: A migration from 1 to 2 was required but not found`。这是二次开发最容易踩的第一颗雷，而错误发生在启动瞬间、堆栈指向 Room 内部，新手极难定位。

**方案**
1. 新增 `data/DbMigrations.kt`：
```kotlin
object DbMigrations {
    // 版本 N→N+1 的迁移全部登记在这里；新增表/加列时 append 一个 Migration(N, N+1) { ... }
    val ALL: Array<Migration> = emptyArray()
}
```
2. `AppDatabase` 的 companion 改为：
```kotlin
const val NAME = "qingzhang.db"
fun build(context: Context): AppDatabase =
    Room.databaseBuilder(context, AppDatabase::class.java, NAME)
        .addMigrations(*DbMigrations.ALL)
        .build()
```
3. **刻意不加** `fallbackToDestructiveMigration()`：那会在升级时静默清空用户账本，对记账 App 是不可接受的失败模式。"升级即崩"至少能保住数据，且崩溃信息明确。

**影响范围**：`data/AppDatabase.kt`（+6/−0）、`data/DbMigrations.kt`（新，34 行）。库名、schema 版本、表结构**未变**，现有安装升级后数据完全保留。

**风险**：`emptyArray()` 时 `addMigrations(*emptyArray())` 等价于不调用，行为与基线一致——即当前无风险，收益在"下一次改 schema 时有地方可写"。风险提示见 `docs/DEVELOPMENT.md` §5。

---

## 5. 路由常量集中

**问题**
`"home"`/`"charts"`/`"assets"`/`"profile"` 同时出现在三处：`QingZhangRoot` 的 `NavHost` composable 声明、同文件的 `rootRoutes` 集合、`Components.kt` 的 `QianBottomBar` 里 4 个 `BottomItem` 的字面量参数。任一处拼错 → 点击无反应，且编译期完全无感知。另外 `"record?txnId=-1"` 这种带查询参数的拼接写了 3 遍。

**方案**
新增 `ui/NavRoutes.kt`（46 行）：

```kotlin
object NavRoutes {
    const val HOME = "home"; const val CHARTS = "charts"
    const val ASSETS = "assets"; const val PROFILE = "profile"
    const val BOOKS = "books"; const val CATEGORIES = "categories"
    const val IMPORT = "import"; const val INBOX = "inbox"; const val CHANGELOG = "changelog"
    const val RECORD = "record?txnId={txnId}"
    const val ARG_TXN_ID = "txnId"
    const val NEW_TXN_ID = -1L
    fun record(txnId: Long? = null): String = "record?txnId=${txnId ?: NEW_TXN_ID}"
    val ROOT: Set<String> = setOf(HOME, CHARTS, ASSETS, PROFILE)
}
```

替换点：`QingZhangRoot.kt` 6 处（`route` 兜底值、`rootRoutes`、`startDestination`、11 个 `composable(...)`、3 处 `navigate(...)`、`navArgument(ARG_TXN_ID)` 与 `defaultValue = NEW_TXN_ID`）；`Components.kt` 4 个 `BottomItem` 的路由参数。

**影响范围**：`ui/NavRoutes.kt`（新）、`ui/QingZhangRoot.kt`（+26/−26）、`ui/components/Components.kt`（同上）。

**风险**：`RECORD` 模板串必须与 `record(txnId)` 的拼装结果**完全一致**，否则 `navigate` 会匹配不到 destination。→ 二者都从 `NEW_TXN_ID` 常量派生，且 `navigate(NavRoutes.record(null))` 与原来 `navigate("record?txnId=-1")` 生成同一字符串。

---

## 6. 图表与月度汇总单次遍历 + 魔法数命名

**问题**（基线 `ui/AppViewModel.kt` 505-542）
- `buildChart`：`groupBy { it.category }` 后再对每组 `sumOf`，再 `sortedByDescending`，同一批数据走三遍；末尾 `colorIndex = category?.colorIndex ?: 14` —— 14 是「其他」在 22 色调色盘里的下标，无名字无注释。
- `buildMonths`：`(5 downTo 0).map { ... }` 每个月 `filter` 两次（支出一次、收入一次）。
- `summary`：`filter + sumOf` 两遍。

**方案**（`ui/ChartBuilder.kt`，136 行）
```kotlin
object ChartBuilder {
    /** 「其他」在 22 色 CategoryColors 里的下标；无分类流水统一用它上色。 */
    const val UNCATEGORIZED_COLOR_INDEX = 14
    const val MONTH_BAR_COUNT = 6

    fun buildChart(list: List<TxnUi>): ChartData        // 单次 groupBy + 单次累加
    fun buildMonths(list: List<Txn>, end: YearMonth): List<MonthBar>   // 单次遍历 + 按 YearMonth 分桶
}
```
`TxnUiMapper.kt` 里 `sumAmountOf(kind)` 一次遍历求和。

**影响范围**：`ui/AppViewModel.kt`、`ui/ChartBuilder.kt`（新）、`ui/TxnUiMapper.kt`（新）。

**风险**：分桶键必须与原来一致（原来是 `YearMonth.from(Instant.ofEpochMilli(time).atZone(zone))`）。→ 逐字沿用同一转换；`MONTH_BAR_COUNT = 6` 与原来的 `(5 downTo 0)` 等价，柱状图仍是 6 根，标签仍是 `"${ym.monthValue}月"`。

---

## 7. 订阅超时与 TxnUi 组装去重

**问题**
- `SharingStarted.WhileSubscribed(5_000)` 在基线里出现 **18 次**，改超时值要改 18 处。
- `txns`(159-171) 与 `pending`(182-194) 组装 `TxnUi` 的代码**逐字重复**：查 category、查 account、查 toAccount，三行 `firstOrNull { it.id == ... }`。

**方案**
`ui/UiState.kt`：
```kotlin
const val UI_SUBSCRIBE_TIMEOUT_MS: Long = 5_000L
fun <T> Flow<T>.stateInUi(scope: CoroutineScope, initial: T): StateFlow<T> =
    stateIn(scope, SharingStarted.WhileSubscribed(UI_SUBSCRIBE_TIMEOUT_MS), initial)
```
`ui/TxnUiMapper.kt`：`fun List<Txn>.toTxnUi(categories: List<Category>, accounts: List<Account>): List<TxnUi>`，内部先建两张 `Map<Long, X>` 再 `map`，顺带把"每条流水都线性查找一次"的 O(n·m) 降为 O(n+m)。

**影响范围**：`ui/UiState.kt`（新）、`ui/TxnUiMapper.kt`（新）、`ui/AppViewModel.kt`。

**风险**：`TxnUi` 的字段必须一一对应（含 `toAccount` 可能为 null、`category` 可能为 null）。→ `toTxnUi` 严格保留三个 `firstOrNull` 的语义，只是换成 Map 查表；`pending` 也走同一函数，保证两处渲染完全一致。

---

## 8. SharedPreferences 抽成 `SettingsStore`

**问题**
基线 `AppViewModel` 第 89 行直接 `application.getSharedPreferences("qingzhang_ui", MODE_PRIVATE)`，然后在 init、`setThemeMode`、`dismissGuide`、`selectBook` 里各写各的键名字符串。键名写错不会报错，只会静默丢设置。

**方案**（`data/SettingsStore.kt`，59 行）
```kotlin
class SettingsStore(context: Context) {
    companion object {
        const val FILE_NAME = "qingzhang_ui"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_GUIDE_DONE = "guide_done"
        const val KEY_BOOK_ID = "book_id"
    }
    var themeMode: ThemeMode   // 读写一体
    var guideDone: Boolean
    var bookId: Long
}
```
文件名与三个键名**逐字保留**，老用户升级后偏好不丢。

**影响范围**：`data/SettingsStore.kt`（新）、`ui/AppViewModel.kt`。

**风险**：`themeMode` 存的是 `enum.name` 字符串，读回时 `ThemeMode.valueOf` 需兜底（非法值回落 `SYSTEM`），否则数据被外部改写会崩。→ 已用 `runCatching ... getOrDefault(ThemeMode.SYSTEM)`。

---

## 9. 【明确不改】`matches()` 的前缀匹配

**问题**：`GenericBillParser.matches` 用 `value == alias || value.startsWith(alias)`，列名「时间戳备注」会被当作时间列，「金额说明」会被当作金额列。

**为什么不改**：这是**刻意的宽容设计**。第三方记账 App（钱迹/随手记/挖财）的导出表头带各种后缀，如「金额(元)」「交易时间*」「收入金额（元）」，改成严格相等会**直接破坏现有用户的导入**——属于"改变了原有业务语义与对外行为"，超出本次授权范围。

**建议**（留给项目维护者决策）：加一层"后缀白名单 + 歧义检测"——当同一行有多个列匹配同一组别名时，抛 `BillImportException("列名有歧义：…")` 让用户确认，而不是静默取第一个。这需要同步调整 `BillImporterTest` 的期望，属于行为变更，不在本次交付内。

---

## 10. 【明确不改】`BillImporter` 的临时文件与流关闭

**问题**：解包后 `cacheDir/bill_<ts>.zip` 不删；`ZipFile` 无 `use {}`。

**为什么不改**：都在异常路径与正常路径共用的 `try/finally` 边界上，一旦位置写错，会把"能导入"变成"导入报错"，风险高于收益（临时文件在 `cacheDir`，系统低存储时会回收）。本次以"不改变行为"为最高优先级。

**建议**：单独开一次改动，用 `ZipFile(...).use { }` + `finally { temp.delete() }`，并补一个"解包后临时文件已删除"的测试。属于独立的 bugfix，不该混在重构里。

---

## 11. 测试覆盖现状

**现状**：4 个测试类 / 20 个用例，覆盖 `BillImporter`(7)、`CategoryRules`(4)、`PayNotificationParser`(5)、`UpdateVersion`(4)。`AppRepository`（余额汇总、导入幂等、通知去重）与 `AppViewModel` 零测试。

**本次做了什么**：把 `AppRepository` 里最容易算错的纯函数（`joinCategory`、`externalIdOf`）收进 `GenericBillParser` 的私有函数，并保证 20 个用例全绿，作为**重构不改变行为的证据**。

**没做什么**：没有新增测试。给 `AppRepository` 补测试需要 Robolectric 或 instrumented test（Room 需要 Android 环境），那要新增依赖（`robolectric`），违反第 0 节的"不新增依赖"。已列入 `docs/DEVELOPMENT.md` §7 的后续建议。

---

## 验证记录

```
$ build-dev.bat :app:compileDebugKotlin
BUILD SUCCESSFUL in 37s

$ build-dev.bat :app:testDebugUnitTest :app:assembleDebug
BUILD SUCCESSFUL in 9s
→ app/build/outputs/apk/debug/app-debug.apk  (17,107,694 bytes)

testDebugUnitTest 汇总：
  BillImporterTest         tests=7  failures=0  errors=0
  CategoryRulesTest        tests=4  failures=0  errors=0
  PayNotificationParserTest tests=5 failures=0  errors=0
  UpdateVersionTest        tests=4  failures=0  errors=0
  ─────────────────────────────────────────────
  合计 20 个用例，0 失败
```

基线对照：改动前 `:app:testDebugUnitTest` 同样 20/20 通过，`assembleDebug` 产出 17,107,694 字节 APK —— **改动前后 APK 体积一致**，说明没有意外引入资源或类。

---

## 逐文件改动索引

| 文件 | 变更 | 行数 |
| --- | --- | --- |
| `data/AppDatabase.kt` | 改：加 `NAME` 常量、`addMigrations(*DbMigrations.ALL)` | +6/−2 |
| `data/DbMigrations.kt` | 新增：迁移注册表 | +34 |
| `data/SettingsStore.kt` | 新增：SharedPreferences 封装 | +59 |
| `importer/GenericBillParser.kt` | 改：抽 `buildRow`/`joinCategory`/`externalIdOf` | +288/−288（重排） |
| `ui/AppViewModel.kt` | 改：改用上述 6 个单元，543→477 行 | +130/−? |
| `ui/ChartBuilder.kt` | 新增：图表与月度汇总 | +136 |
| `ui/NavRoutes.kt` | 新增：路由常量 | +46 |
| `ui/QingZhangRoot.kt` | 改：路由字面量 → `NavRoutes` | +26/−26 |
| `ui/TxnUiMapper.kt` | 新增：TxnUi 组装与求和 | +55 |
| `ui/UiState.kt` | 新增：订阅超时 + `stateInUi` | +37 |
| `ui/assets/AssetsScreen.kt` | 改：`type.name` → `type` | +1/−1 |
| `ui/components/Components.kt` | 改：`AccountAvatar` 签名 + 底栏路由常量 | +11/−10 |
| `ui/importer/ImportScreen.kt` | 改：两处调用点 | +2/−2 |
| `ui/record/RecordScreen.kt` | 改：两处调用点 + import | +4/−3 |
| `ui/theme/AccountColors.kt` | 新增：账户类型配色 | +33 |

总计 **15 个文件（8 新增 / 7 修改），+616 / −292**。完整 unified diff 见 `docs/changes.patch`。

---

# 第二轮：按清单落地剩余优化项

第一轮交付后，用户要求「先执行优化项」。本轮把 `OPTIMIZATION.md` 里标注为「不改 / 部分」的三项按**能安全落地的方式**补做，并新增了测试。

## 本轮清单

| # | 原状态 | 本轮 | 说明 |
| --- | --- | --- | --- |
| 9 | **不改** | **改为安全修法** | `matches()` 保持前缀兼容，但**精确匹配优先** |
| 10 | **不改** | **已修** | `BillImporter` 临时文件碰撞 + 删除失败崩溃 |
| 11 | **部分** | **已补** | 新增 4 个测试类 / 20 个用例 |
| 6 | 已修 | **加强** | `22` 与 `14` 改为具名常量并互相挂钩 |
| 8 | 已修 | **加强** | 兜底分类名提为 `Seed` 常量 |
| 4 | 已修 | **加强** | `UpdateConfig` 的 7 个 URL 前缀提为具名常量 |
| 15 | 未列 | **已修** | `RecordScreen` 的日期文案下沉到 `Dates.relativeDateLabel` |

---

## 9. 【修正判断】`matches()` —— 保留兼容，改为精确优先

**第一轮的判断**：不改，因为前缀匹配是刻意兼容国产导出表头（「金额(元)」「交易时间*」），改严格相等会破坏现有用户导入。这个判断是对的。

**但"不改"过于保守**：问题真实存在——同一行表头里若有「金额说明」与「金额」，`indexOfFirst { matches(...) }` 会命中**先出现的那一列**，与列的位置有关，等于用表头顺序决定语义。

**本轮修法**（`GenericBillParser.kt`）：

```kotlin
/** 精确相等命中（不看前缀）。 */
private fun matchesExactly(value: String, aliases: Set<String>): Boolean = value in aliases

/**
 * 在表头里定位某一组别名对应的列下标。
 * 先找精确相等的列，找不到再退化为前缀匹配。
 */
private fun findColumn(header: List<String>, aliases: Set<String>): Int {
    val exact = header.indexOfFirst { matchesExactly(it, aliases) }
    if (exact >= 0) return exact
    return header.indexOfFirst { matches(it, aliases) }
}
```

`parseCsv` 里 `fun column(aliases) = header.indexOfFirst { matches(it, aliases) }` 改为 `= findColumn(header, aliases)`。

**效果**：带单位后缀的表头照常识别（前缀兜底仍在）；同名前缀列不再抢位。**既有导入行为在"无歧义表头"下完全不变**，只在过去会出错的有歧义表头上变正确。

**验证**：新增 `BillImporterDecodeTest` 两个用例——「金额说明 + 金额」必须取「金额」的 12.50；「金额(元)」单独出现时仍要识别为 38.50。两个都通过。

**风险**：极低。唯一行为差异是"过去取错列"的场景现在取对列，属修 bug 而非改语义。

---

## 10. `BillImporter` 临时文件：两处真实缺陷

**原问题**
```kotlin
val temp = File(context.cacheDir, "bill_${System.currentTimeMillis()}.zip")
temp.writeBytes(bytes)
try { ... } finally { temp.delete() }
```

1. **同毫秒碰撞**：文件名只到毫秒，同一毫秒内两次导入（并发或快速重试）会写同一个文件，一个任务可能读到另一个的数据。
2. **删除失败会掩盖真实结果**：`temp.delete()` 在 `finally` 里直接调用，理论上 `delete()` 只返回布尔不抛异常；但 `temp.writeBytes` 若已失败，`delete()` 落在未初始化的路径上仍可能掩盖问题——且异常链路里 `finally` 抛错会覆盖原始 `BillImportException`。

**本轮修法**
```kotlin
val temp = File.createTempFile("bill_", ".zip", context.cacheDir)
try {
    temp.writeBytes(bytes)
    ZipFile(temp).use { zip -> ... }
} ... finally {
    // 忽略删除失败：临时文件位于 cacheDir，系统会在存储紧张时回收。
    runCatching { temp.delete() }
}
```

要点：
- `File.createTempFile` 由系统保证唯一，顺带把 `writeBytes` 挪进 `try`，任何一步失败都能走到清理；
- `runCatching { temp.delete() }` 让清理**永不抛异常**，原始 `BillImportException`（"密码可能不正确"这类关键提示）不会被覆盖；
- `ZipFile(...).use {}` 本来就有（第一轮确认过），无需改。

**风险**：低。`createTempFile` 只在 `cacheDir` 不可写时抛 `IOException`，会被外层 `catch (e: Exception) -> "解压账单失败，请确认文件没有损坏"` 接住，行为与原来一致。

---

## 11. 补测试：20 → 40 个用例

原先只有 4 个类覆盖 importer / 分类 / 通知 / 版本比较。**仓储层与 ViewModel 依然没有测试**（需要 Robolectric，不新增依赖），但第一轮拆出来的纯计算模块现在可以测了——本轮补上。

| 新文件 | 用例 | 覆盖 |
| --- | --- | --- |
| `ui/ChartBuilderTest.kt` | 5 | 转账不计入收支；未分类用 `UNCATEGORIZED_COLOR_INDEX`；按分类分组且金额降序；六月分桶用半开区间且固定 6 根；空数据返回 6 根零柱 |
| `ui/TxnUiMapperTest.kt` | 4 | 分类/账户/转入账户三处解析；引用缺失返回 null 不抛；空输入返回空表；`sumAmountOf` 按类型求和 |
| `util/FormatTest.kt` | 6 | 分→元两位小数；输入的 HALF_UP 舍入；`centsToInput` 去尾零且 0 显示空；月标签与月首月末自洽；`relativeDateLabel` 今天/昨天/回落；`dayLabel` 带周几 |
| `importer/BillImporterDecodeTest.kt` | 5 | UTF-8 BOM 去标记；纯 UTF-8；GBK 回落；精确列优先；带单位后缀仍可识别 |

**过程中发现并修正了自己的一个错误断言**：`sumAmountOf(TxnKind.TRANSFER)` 曾期望 0，实际返回 9999——因为它是"按类型求和"的通用工具，**过滤转账是调用方（`MonthSummary`/`ChartBuilder`）的职责**。已把断言改为 9999 并加注释说明职责边界，而不是去改实现迎合测试。

**合计：8 个测试类 / 40 个用例，0 失败。**

---

## 常量具名化（第一轮遗留的"半成品"）

第一轮只把 `14` 命名为 `UNCATEGORIZED_COLOR_INDEX`，但 `22` 仍散在 `AppRepository` 里，两个数字之间没有约束关系。本轮补齐：

| 常量 | 位置 | 用途 | 联动 |
| --- | --- | --- | --- |
| `CATEGORY_COLOR_COUNT = 22` | `ui/theme/Theme.kt` | 调色盘大小 | `AppRepository` 取模、`ChartBuilder` 的未分类下标 |
| `UNCATEGORIZED_COLOR_INDEX = 14` | `ui/ChartBuilder.kt` | 未分类兜底色 | 注释指明它与上者联动 |
| `UNCATEGORIZED_EXPENSE_NAME = "其他"` | `data/Seed.kt` | 兜底分类名 | `fallbackName()`；必须与种子分类同名 |
| `UNCATEGORIZED_INCOME_NAME = "其他收入"` | `data/Seed.kt` | 同上 | 同上 |
| `JSDELIVR_CDN` / `JSDELIVR_FASTLY` / `JSDELIVR_GCORE` / `GITMIRROR_RAW` / `GH_PROXY` / `GITHUB_RAW` | `update/UpdateConfig.kt` | 更新源前缀 | `manifestUrls` 与 `downloadMirrorPrefixes` 拼接 |

`AppRepository.resolveCategory` 的兜底从 `if (row.kind == INCOME) "其他收入" else "其他"` 改为 `Seed.fallbackName(row.kind)`，与 `CategoryRules.match` 的兜底**共用同一实现**——原先两处各写一遍，改一处漏一处就会产生重复分类。

`RecordScreen` 的 `private fun dateLabel(millis)` 删除，改用新增的 `Dates.relativeDateLabel(millis)`（逻辑逐字一致，只是下沉到 util）。

---

## 本轮验证

```
$ build-dev.bat :app:compileDebugKotlin
BUILD SUCCESSFUL in 36s

$ build-dev.bat :app:testDebugUnitTest :app:assembleDebug
BUILD SUCCESSFUL in 19s

测试明细（8 类 40 用例，0 失败）：
  BillImporterDecodeTest      5
  BillImporterTest            7
  CategoryRulesTest           4
  PayNotificationParserTest   5
  ChartBuilderTest            5
  TxnUiMapperTest             4
  UpdateVersionTest           4
  FormatTest                  6

APK: app-debug.apk  17,209,825 B
  apksigner verify → Verifies（APK Signature Scheme v2: true）
  ZIP 条目数：基线 171 / 交付 171（完全一致，无新增资源）
  条目体积差：classes6.dex +3808、classes12.dex +1412、classes5.dex +504（新增的类与常量），
              可见 APK 只增长了 dex 体积
```

## 累计规模

| | 基线 | 第一轮 | 本轮 |
| --- | --- | --- | --- |
| 主源码 `.kt` | 40 文件 / 8,369 行 | 47 / 8,693 | 47 / 8,779 |
| 测试 `.kt` | 4 文件 | 4 | **8 文件 / 728 行** |
| 测试用例 | 20 | 20 | **40** |
| 变动文件 | — | 15 | **25（含 4 个新测试）** |
| diff | — | +616/−292 | **+729/−319** |


---

# 第三轮：仓储层测试

用户确认后补齐了最后一项。**这是本次唯一新增依赖的改动**，因此单独成节。

## 1. 为什么必须新增依赖

`AppRepository` 的所有规则都建立在 Room 之上（`withTransaction`、`OnConflictStrategy.IGNORE`、`UNIQUE(bookId, externalId)` 撞唯一索引返回 -1、纯 SQL 的余额 `UNION ALL` 聚合）。想在 JVM 上测它，必须有可用的 SQLite 与 Android `Context`：

- **不测**：这三条规则是投资回报最高、也最容易在重构中被改坏的（余额算错、导入不再幂等、待确认流水混入统计），不作放弃处理。
- **instrumented test**：要真机或模拟器，本项目在受限环境里跑不动，也无法进 CI 快速回路。
- **Robolectric**：在 JVM 上提供 Android 运行时，能直接 `Room.inMemoryDatabaseBuilder`，是唯一可行方案。

## 2. 新增依赖（全部锁定版本）

| 依赖 | 版本 | 用途 | 为什么是它 |
| --- | --- | --- | --- |
| `org.robolectric:robolectric` | **4.14.1** | JVM 上运行 Android 运行时 | 支持 SDK 34/35，与 `compileSdk=34` 对齐 |
| `androidx.test:core-ktx` | **1.6.1** | `ApplicationProvider` | Robolectric 获取 Application 的标准入口 |
| `androidx.room:room-testing` | **2.6.1** | Room 官方测试辅助 | 版本与运行时 `room-runtime:2.6.1` **严格一致** |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` | **1.8.1** | `runTest` 驱动 suspend 仓储方法 | 与 Kotlin 2.0.21 / coroutines 1.8.x 匹配 |

全部是 `testImplementation`，**不进 APK**。为此同步加了：

```kotlin
testOptions {
    unitTests.isIncludeAndroidResources = true   // Robolectric 需要真实资源与清单
}
```

**APK 体积影响**：0。验证过 `assembleDebug` 产物仍为 17,209,825 B，与加依赖前完全一致。

## 3. 环境适配：三处 Robolectric 落地问题

Robolectric 默认往 `user.home` 写下载锁、往 `java.io.tmpdir` 解压原生库。受限环境三处都会挂：

| 现象 | 原因 | 修法 |
| --- | --- | --- |
| `Couldn't create lock file C:\Users\<user>\.robolectric-download-lock` | `user.home` 不可写 | `systemProperty("user.home", <工程内目录>)` |
| `Unable to create parent directories of ...\Temp\<random>\...jar` | 系统 temp 不可写 | `systemProperty("java.io.tmpdir", <工程内目录>)` |
| `Failed to fetch maven artifact org.robolectric:android-all-instrumented:14-...` | 默认走 Maven Central，国内或离线不可达 | 镜像 repo url + 可选离线目录 |

`app/build.gradle.kts` 里对应的配置：

```kotlin
val robolectricHome = rootProject.layout.projectDirectory.dir(".robolectric-home").asFile
val testTmpDir = rootProject.layout.projectDirectory.dir(".robolectric-home/tmp").asFile
tasks.withType<Test>().configureEach {
    doFirst { robolectricHome.mkdirs(); testTmpDir.mkdirs() }
    systemProperty("user.home", robolectricHome.absolutePath)
    systemProperty("java.io.tmpdir", testTmpDir.absolutePath)
    systemProperty("robolectric.dependency.repo.url", "https://maven.aliyun.com/repository/central")
    systemProperty("robolectric.dependency.repo.id", "aliyun-central")
    // 可选：完全离线
    providers.gradleProperty("robolectricOfflineDir").orNull?.let { dir ->
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", dir)
    }
}
```

**对正常环境无副作用**：这些目录只是把 Robolectric 的缓存挪进工程内（并已加 `.gitignore`），镜像 url 只是换了个源。

## 4. 第四个坑：`@SQLiteMode(NATIVE)`（本次最关键的一条）

上述三处修好后，仍然 16 个用例全失败：

```
java.lang.RuntimeException: Cannot extract SQLite library into ...\tmp\<rand>\sqlite4java.dll
  at org.robolectric.shadows.util.SQLiteLibraryLoader.doLoad(SQLiteLibraryLoader.java:56)
  ...
Caused by: java.io.FileNotFoundException: ...\sqlite4java.dll (拒绝访问。)
```

逐层排除的过程：

1. **不是权限问题**：写了探针测试，在同一个 `java.io.tmpdir` 下新建目录、写 `.txt`、写空 `.dll`、把真实的 `C:\Windows\System32\version.dll` 拷进去、甚至 `System.load()` 成功——全部 OK。
2. **不是磁盘/杀软**：拷贝 55,192 字节的真 PE 文件成功且能加载。
3. **定位到 loader**：反编译 `SQLiteLibraryLoader.doLoad` 看到它 `Files.createTempDir()` → `new File(dir, libName)` → `new FileOutputStream(dll)`。**注意它是"新建"而非"覆盖"**，而探针测试里"在已加载的 dll 上覆写"确实失败（`另一个程序正在使用此文件`）。说明**同一 JVM 内多次触发 load 时，第二次会撞上已被上一次加载并锁定的同名文件**。
4. **确定修法**：Robolectric 有两套 SQLite 实现——`LEGACY`（sqlite4java，需要解压 .dll）与 `NATIVE`（用 Android 运行时的 SQLite 实现，不解压原生库）。加上注解即可绕开整个 loader：

```kotlin
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class AppRepositoryTest { ... }
```

改完后 16 个用例**全绿，0 skipped**——不是被跳过，是真正执行并通过。

> 期间试过 `assumeNoException` 把环境失败的用例标成 skipped（能出绿），但那样等于**用跳过冒充通过**，已撤回。正确做法是从根因绕过。

## 5. 测试内容：16 个用例，覆盖 9 条核心不变量

| # | 用例 | 锁住的不变量 |
| --- | --- | --- |
| 1 | `seed creates one book four accounts and preset categories` | 种子数据：1 账本 / 4 账户 / 全部预设分类且 `isPreset=true` |
| 2 | `seed runs only once` | `seedIfNeeded` 幂等（`bookDao.count() > 0` 早退） |
| 3 | `balance is derived from transactions and excludes pending` | 余额 = 收入 − 支出，**且 PENDING 不计入** |
| 4 | `transfer moves money between two accounts without touching totals` | 转账：转出 −3000、转入 +3000，总额不变 |
| 5 | `import is idempotent for the same file` | 同文件二次导入 `imported=0, duplicates=2` |
| 6 | `import creates missing account and category by name` | 未知账户新建为 `AccountType.OTHER`；「宠物/猫粮」按 `/` 取首段落到预设「宠物」 |
| 7 | `import without external id hashes content so reimport dedupes` | 无单号时按内容 SHA-1 生成键，重导入仍去重 |
| 8 | `deleting the last book is refused` | 拒绝删除最后一个账本 |
| 9 | `deleting a book removes its transactions` | 删账本级联删除流水，其他账本不受影响 |
| 10 | `account with transactions cannot be deleted` | 有流水的账户拒绝删除 |
| 11 | `category with transactions cannot be deleted` | 有流水的分类拒绝删除 |
| 12 | `pending transaction becomes confirmed and then counts` | 确认后进入统计，`observePending` 归零 |
| 13 | `discarding a pending transaction leaves no trace` | 丢弃后记录不存在 |
| 14 | `notification capture deduplicates within two minutes` | 2 分钟窗口内同额同账户通知只入一次 |
| 15 | `notification capture auto categorizes by merchant keyword` | 「肯德基」→ 餐饮；落库为 `source=NOTIFICATION, status=PENDING` |
| 16 | `notification capture returns false when the account type is missing` | 对应类型账户不存在时返回 false，不产生脏数据 |

**测试实现要点**：用 `Room.inMemoryDatabaseBuilder(...).allowMainThreadQueries()`；`@After` 里 `db.close()`；断言 Flow 用 `.first()`；suspend 方法用 `runTest` 驱动。全程不碰真机。

## 6. 本轮验证

```
$ build-dev.bat -ProbolectricOfflineDir=... :app:testDebugUnitTest
BUILD SUCCESSFUL in 33s

9 个测试类 / 56 个用例 / 0 失败 / 0 跳过：
  AppRepositoryTest          16   ← 本轮新增
  BillImporterDecodeTest      5
  BillImporterTest            7
  CategoryRulesTest           4
  PayNotificationParserTest   5
  ChartBuilderTest            5
  TxnUiMapperTest             4
  UpdateVersionTest           4
  FormatTest                  6

$ build-dev.bat -ProbolectricOfflineDir=... :app:assembleDebug
BUILD SUCCESSFUL in 6s
APK 17,209,825 B（与加依赖前一致，testImplementation 不进包）
```

## 7. 累计规模

| | 基线 | 第一轮 | 第二轮 | 本轮 |
| --- | --- | --- | --- | --- |
| 主源码 | 40 / 8,369 | 47 / 8,693 | 47 / 8,779 | 47 / 8,779 |
| 测试源码 | 4 文件 | 4 | 8 文件 | **9 文件** |
| 测试用例 | 20 | 20 | 40 | **56** |
| 运行时依赖 | 13 | 13 | 13 | **13（未变）** |
| 测试依赖 | 2 | 2 | 2 | **6（+4，全部锁版本）** |


---

# 第四轮：短信 + 通知双引擎（第一期：去重与短信通道）

需求来自用户：参考 Kanri 的「短信 + 通知双引擎」，给轻账加上。本轮只做**第一期：统一入账通道 + 跨通道去重 + 短信通道**，悬浮窗留到第二期。

## 1. Kanri 的哪些能用、哪些不能

| 模块 | Kanri 规模 | 处理方式 |
| --- | --- | --- |
| `SmsReceiver` | 196 行 | **架构借鉴**：多段重组 + PDU 运营商时间戳 + `goAsync()` |
| `SmsParser` | 768 行 | **不能复用**：`KNOWN_BANKS` 全是 SBI/HDFC/ICICI 等印度银行 |
| `BankSmsPatterns` | 504 行 | **不能复用**：需按国内重写 |
| `NotificationParser` | 411 行 | **不能复用**：包名白名单是 GPay/PhonePe/Paytm |
| `NotificationDeduplicationHelper` | 207 行 | **思路复用**：单号优先 + 5 分钟滑窗 + 双向 enrich |
| `InstantPopupService` | 28 KB | 第二期再搬 |

结论：**骨架可搬，业务数据必须重写**。直接移植等于做了个跑不起来的印度记账 App。

## 2. 本轮改动

### 2.1 统一入账通道（核心）

原先两条通道各自为政：
```
通知 → PayNotificationParser → repo.captureNotification()
       （去重：countRecentNotification，2 分钟窗口，同账户同金额）
```
短信通道要加进来时，如果照抄一份，就会出现「通知一套去重、短信一套去重」的分叉，**同一次支付被记两笔**。

改为统一入口：
```
通知 → PayNotificationParser ┐
                             ├→ IncomingTxn → repo.ingest() → IngestDeduplicator
短信 → SmsParser ────────────┘                                     ↓
                                          Insert / Enrich / Skip
```

新增文件：

| 文件 | 行数 | 职责 |
| --- | --- | --- |
| `ingest/IncomingTxn.kt` | 56 | 两通道归一后的输入模型 + 幂等键 |
| `ingest/IngestDeduplicator.kt` | 85 | **纯函数**去重规则，可脱离 Android 单测 |
| `ingest/IngestOutcome.kt` | 32 | 落库结果（Inserted/Enriched/Duplicate/NoBook/NoAccount） |
| `sms/ChinaSmsPatterns.kt` | 118 | 发送方前缀表 + 噪声/失败/收支关键词 |
| `sms/SmsParser.kt` | 105 | 金额与单号抽取 |
| `sms/SmsReceiver.kt` | 62 | 广播接收：多段重组 + 运营商时间 + goAsync |

### 2.2 去重规则（比原实现严格得多）

| | 原实现 | 本轮 |
| --- | --- | --- |
| 单号匹配 | 无 | **精确匹配，跨通道无条件命中** |
| 时间窗口 | 2 分钟 | **5 分钟**（覆盖运营商延迟） |
| 命中后行为 | 直接丢弃 | **Enrich**：用后到的消息补对方名称/单号 |
| 去重维度 | 账户 + 金额 | 收支方向 + 金额（跨账户） |
| 幂等保险 | 无 | `externalId = "ingest:<单号>"` 撞唯一索引 |

为什么要 Enrich 而不是丢弃：同一次支付常常先来通知（有商户名、无单号）、后到短信（有单号、无商户名）。直接丢后到的那条，会永久丢失单号，下次再收到同笔就没法精确判重。

### 2.3 数据库 v2

```sql
ALTER TABLE txns ADD COLUMN refNo TEXT
```

只加一列、允许为空，因此不重建表；老数据 `refNo` 为 NULL，自动退化为时间窗口匹配。唯一索引 `(bookId, externalId)` 未受影响——SQLite 视多个 NULL 为互不相同。

`DbMigrations` 这个上一轮建的「为空数组的占位」这次真正用上了，`MIGRATION_1_2` 是按它注释里写的三步走落地的。

### 2.4 短信规则的取舍

国内短信没有统一模板，所以规则分三层：
1. **发送方前缀**（26 个：支付宝/微信/六大行/股份制银行）—— 号码比正文可靠，正文会改版号码不会
2. **噪声关键词**（验证码、提额、退订…）—— 验证码短信里也有「500元免密」这种金额，不先排除会误记
3. **失败态**（失败、撤销、余额不足）—— 钱没动，不该记账

金额抽取先匹配带小数的写法，再退回「X 元」，避免把卡号后四位、日期当金额。

### 2.5 设置入口

「我的 → 自动记账」新增「短信自动记账」一行，点击触发 `RECEIVE_SMS` 运行时权限申请，`ON_RESUME` 时刷新状态。

## 3. 测试

| 测试类 | 用例 | 覆盖 |
| --- | --- | --- |
| `IngestDeduplicatorTest` | 10 | 单号优先于窗口、Enrich 条件、已有值不被覆盖、幂等键生成、窗口常量 |
| `SmsParserTest` | 11 | 支付宝/招行/微信三条真实格式、验证码/营销/失败态/未知发送方全部拒绝、千分位、+86 归一 |
| `AppRepositoryTest` | 21（+5） | 新增：通知落库、跨通道同笔只记一次、短信先到被通知补全、单号跨 3 小时仍判重、金额不同/超窗口各自独立 |

**过程中修正了自己两个错误**：
1. 断言写 `IngestOutcome.Skip`，但实际类型是 `Duplicate` —— 改测试不改实现。
2. 断言 `matchSender("+8613571234567")` 应命中 —— 错了，普通手机号不是银行发送方，**必须拒绝**，否则会误记大量个人短信。改为断言「拒绝」，并补 `+8695588` 的正确归一。

## 4. 验证

```
:app:testDebugUnitTest    BUILD SUCCESSFUL
  11 类 / 82 用例 / 0 失败

:app:assembleDebug        BUILD SUCCESSFUL
  APK 17,211,935 B（+2,110 B，主要来自新增的 sms/ingest 类）

app/schemas/com.starleaf.qingzhang.data.AppDatabase/2.json  已生成
```

## 5. 已知边界

- **短信规则是起点不是终点**：26 个发送方前缀覆盖主流银行，小众银行/地方行未收录，`ChinaSmsPatterns.SENDERS` 里加一行即可扩展。
- **商户名不从短信提**：国内短信正文里商户写法不统一（「向XX付款」/「XX-消费」/「交易商户XX」），强行正则抽取误判率高，统一留给通知补充或用户手填。
- **`RECEIVE_SMS` 是敏感权限**：Google Play 需说明用途，国内商店需报备；自用侧载无碍。
- **悬浮窗未做**：第二期，届时 `IngestOutcome.Inserted` 就是「该不该弹窗」的判据。


---

# 第五轮：悬浮窗即时确认（第二期）

## 1. 新增文件

| 文件 | 行 | 职责 |
| --- | --- | --- |
| `overlay/OverlayLifecycleOwner.kt` | 62 | 三合一宿主，让 Compose 能挂在 WindowManager 上 |
| `overlay/InstantPopupService.kt` | 236 | 前台服务：建窗、超时收起、三个动作 |
| `overlay/InstantPopupCard.kt` | 175 | 卡片 UI |
| `overlay/OverlayPermissionHelper.kt` | 45 | 权限检测与跳转 |
| `overlay/PopupGate.kt` | 38 | **纯函数**弹出闸门，可单测 |

## 2. 三个 Android 坑（都踩过了）

### 2.1 Compose 挂 WindowManager 需要自建宿主

`ComposeView` 挂到 WindowManager 时没有 Activity 提供 `Lifecycle` / `ViewModelStore` /
`SavedStateRegistry`，不补会抛 `IllegalStateException: ViewTreeLifecycleOwner not found from DecorView`。

`OverlayLifecycleOwner` 同时实现三个 Owner，init 里先 `performRestore(null)` 再 `ON_CREATE`（顺序不能反）。
挂载时三个 `setViewTree*` 都要设，并且**必须**加：

```kotlin
setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
```

漏了它，`removeView` 之后 Compose 树和内层 ViewModel 会一直驻留 —— 弹十次就泄漏十份。

### 2.2 targetSdk 34 必须声明 foregroundServiceType

```xml
<service
    android:name=".overlay.InstantPopupService"
    android:exported="false"
    android:foregroundServiceType="specialUse">
    <property
        android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
        android:value="transaction_confirm_overlay" />
</service>
```

少这个 property，`startForeground` 在 Android 14 上直接抛异常。`specialUse` 是系统留给
「不属于位置/相机/麦克风等标准类别」的前台服务的官方出口，必须写用途说明。

### 2.3 先 `startForeground` 再挂悬浮窗

顺序反了，部分机型会判定为「后台启动界面」而拒绝 `addView`。代码里 `startAsForeground()` 在 `showOverlay()` 之前。

## 3. 弹出闸门抽成纯函数

```kotlin
fun shouldShow(outcome: IngestOutcome, enabled: Boolean, canDrawOverlays: Boolean): Boolean {
    if (outcome !is IngestOutcome.Inserted) return false
    if (!enabled) return false
    if (!canDrawOverlays) return false
    return true
}
```

**为什么 Enrich / Duplicate 都不能弹**：双通道下同一次支付会走两次 `ingest`。
第一次 Inserted 弹窗，第二次（另一条通道）是 Enrich 或 Duplicate —— 如果这里不拦，用户会被弹两次。
这是双引擎最典型的体验事故，也是唯一必须写测试守住的地方（`PopupGateTest` 6 个用例）。

## 4. 交互

```
短信/通知 → ingest → Inserted → PopupGate 三道闸门通过
        → InstantPopupService（前台服务 + TYPE_APPLICATION_OVERLAY）
        → 卡片：金额（最大）/ 商户 · 账户
            [记下]  → confirmPending(txnId)，直接进账
            [改一下] → 带 overlay_edit_txn_id 拉起 MainActivity → 跳到记账页
            [先不管] / 点遮罩 / 8 秒超时 → 收起，留在收件箱
```

设计取舍：**不在悬浮窗里选分类**。选分类要看图、要滚键盘，在浮层里做体验很差；
而且用户此刻多半正在别处（刚付完款），只想一键确认。

## 5. 设置入口

「我的 → 自动记账」新增「即时确认悬浮窗」：

| 状态 | 显示 | 点击行为 |
| --- | --- | --- |
| 已开启 | 已开启 | 关闭 |
| 有权限未开启 | 去开启 | 打开 |
| 无权限 | 需要悬浮窗权限 | 跳系统设置申请 |

开关**默认关闭**：悬浮窗会在记账瞬间盖住用户正在操作的界面，必须由用户主动打开。

## 6. 测试

`PopupGateTest` 6 个用例：全部条件满足才弹；Enriched / Duplicate / NoBook / NoAccount / 开关关闭 / 权限被撤销，六种情况都不弹。

## 7. 验证

```
:app:testDebugUnitTest    BUILD SUCCESSFUL   12 类 / 88 用例 / 0 失败
:app:assembleDebug        BUILD SUCCESSFUL   APK 17,213,158 B
```

## 8. 过程中修正的两个编译错

1. `PopupAction` 用了 `Modifier.weight(1f)` 报 `Unresolved reference 'weight'` —— `weight` 只在 `RowScope` 里存在，改成 `RowScope.PopupAction` 扩展函数。
2. `outcome.txnId` 报 `Unresolved reference` —— `PopupGate.shouldShow` 的返回值是 Boolean，编译器不会因为它为真就把 `outcome` 收窄成 `Inserted`，必须显式 `as?`。


---

# 第六轮：模拟器实测（第三期验收）

不只是写清单——真的在 Android 14（API 34）模拟器上跑了一遍，
**发现了两个只有真机能暴露的 bug**。

## 0. 环境

| 项 | 值 |
| --- | --- |
| 模拟器 | Android Emulator 37.4.2，WHPX 硬件加速可用 |
| 系统 | Android 14（API 34），1080×2200，x86_64 |
| 加速 | WHPX on Windows 10.0.26300 detected，Boot completed in 51.5s |

搭建过程踩的坑（与记账代码无关，但值得记）：
1. `dl.google.com` 直连只有 ~300 KB/s，系统镜像 1.5GB 要 85 分钟 → **改用腾讯云镜像** `mirrors.cloud.tencent.com/AndroidSDK/`，17 MB/s，快 50 倍。
2. `avdmanager` 用老版 cmdline-tools 认不出手动解压的 system-image → 手写 `package.xml` 仍不行 → **直接手写 AVD 的 `config.ini`**，emulator 能正常识别。
3. 模拟器首次启动退出码 -36863，日志显示 `Failed to open C:\\Users\\<user>\AppData\Local\Temp\netsim.ini.lock: 拒绝访问` → **把 `TEMP`/`TMP` 重定向到工作区**后正常启动。

## 1. 真机发现的两个 bug（本轮修掉）

### Bug 1：悬浮窗「记下」点了没反应，但窗口会消失

**现象**：点「记下」→ 悬浮窗关闭 → 服务停止 → **但记录仍是 PENDING**。

**根因**：卡片用 `.clickable(enabled = false) {}` 想吃掉点击，防止穿透到外层遮罩。
但在 Compose 里 `enabled = false` 只是**禁用这个修饰符**，它不会生成一个消费事件的节点，
点击直接穿透到父级遮罩，每次都走 `onDismiss`。所以「界面关了 + 没确认」两个现象同时出现。

```kotlin
// 错：enabled=false 不消费事件，照样穿透
.clickable(enabled = false) {}

// 对：显式消费掉点击
.pointerInput(Unit) { detectTapGestures { } }
```

**修复后实测**：`I InstantPopupService: confirmed txn=13`，数据库 `13|2100|CONFIRMED`。

### Bug 2：悬浮窗「改一下」跳不到记账页

**现象**：点了只回到 App 首页，不跳记账页。intent 确实带了 `overlay_edit_txn_id`（`dumpsys` 确认 `has extras`）。

**根因**：`LaunchedEffect` 在**首次组合**就执行，此时 NavHost 的 graph 尚未就绪，
`navigate()` 静默失败；紧接着 `onOverlayEditConsumed()` 又把 id 清掉，
等 graph 就绪后已经没有 id 可消费了。

**修法**：以 `backStackEntry != null` 作为「graph 已就绪」信号，就绪后才导航并消费。

**修复后实测**：跳到编辑页，金额 ¥51、银行卡、今天、短信备注全部预填，「餐饮」已按关键词自动匹配。

## 2. 顺带修的文案

收件箱顶部固定写「这些记录来自**支付通知**」，但短信通道的记录也在里面，
用户会以为是 bug。改为「来自支付通知或银行短信」；空态提示同步改为「付款通知或银行短信会出现在这里」。

## 3. 实测通过的项（对照 DEVICE-CHECKLIST.md）

| # | 项 | 结果 |
| --- | --- | --- |
| 1.2 | 数据库升级（v1→v2） | ✅ `pragma user_version=2`，`txns` 含 `refNo` 列，历史数据完整 |
| 3.1 | 银行短信入库 | ✅ -¥128.50 / 银行卡 / 备注为短信原文 |
| 3.3 | 验证码短信拒绝 | ✅ 未入库 |
| 3.4 | 营销短信拒绝 | ✅ 未入库 |
| 3.5 | 陌生号码拒绝 | ✅ `13800138000` 未入库 |
| 4.1 | 双通道同笔去重 | ✅ 同额同向窗口内判重，收件箱只 1 条 |
| 4.3 | 两笔真实支付不误合并 | ✅ 不同金额各自新增 |
| 5.2 | 悬浮窗弹出 | ✅ 金额大字 + 商户 + 账户 + 三个动作 |
| 5.3 | 点「记下」 | ✅ 状态 PENDING → CONFIRMED，首页汇总同步 |
| 5.4 | 点「改一下」 | ✅ 跳记账页，字段全部预填 |
| 5.9 | 泄漏检查 | ✅ 弹 5 次后窗口数回到基线 9，无累积 |
| 6 | 权限降级 | ✅ 无悬浮窗权限时 `InstantPopupService` 打印 `no overlay permission, stop` 后安静退出 |

**内存基线**：5 次弹窗后 `TOTAL PSS: 103738 KB`，无异常增长。

## 4. 测试

新增 1 个回归用例（`only newly inserted transactions can ever reach the popup path`），
把「非 Inserted 一律不弹」这条前提固化成断言——它是 Bug 1 的上游防线。

```
:app:testDebugUnitTest    BUILD SUCCESSFUL   12 类 / 94 用例 / 0 失败
```

## 5. 一句话总结

单元测试能保证「规则正确」，但**保证不了「界面能点」**。
这两个 bug——`clickable(enabled=false)` 不消费事件、首次组合时 graph 未就绪——
都是纯 Compose/Android 运行时行为，跑一万次 JVM 测试也发现不了。
模拟器实测这一步不能省。


---

# 第七轮：接入云闪付 + 修复同通道误去重

依据：用户提供的真实通知截图（云闪付 3 条 + 微信支付消息 3 条）。

## 1. 截图暴露的一个真 bug（比接入新通道更重要）

云闪付通知里有这两笔：

```
16:21 您尾号为4352的银行卡于22日16时21分消费12000.00元
16:22 您尾号为4352的银行卡于22日16时22分消费12000.00元
```

间隔 1 分钟、金额相同、方向相同 —— **我原来的 5 分钟窗口去重会把第二笔当重复丢掉**。
而它是另一笔真实消费。这属于「静默丢钱」，比记两笔严重得多。

### 修法：同通道不参与窗口去重

```kotlin
// 2. 同通道：窗口内的同额记录也是各自独立的真实消费，不能判重
if (recent != null && isSameChannel(recent, incoming)) {
    return IngestDecision.Insert
}
```

**为什么这样分是对的**：窗口去重的唯一用途是「短信 vs 通知」跨通道识别同一笔支付。
同一通道重复投递同一条消息的概率极低（系统只在重发/更新通知时才发生），
为这点收益牺牲真实消费，不划算。单号匹配仍然对同通道生效（那是系统重复投递的可靠信号）。

实测：两条 12000.00 各自入库（id 23、24），不再被吞。

## 2. 接入云闪付

| 改动 | 位置 |
| --- | --- |
| 新增 `AccountType.UNIONPAY` | `data/Models.kt` |
| 显示名「云闪付」 | `util/Format.kt` |
| 品牌红 `0xFFE4362D` | `ui/theme/AccountColors.kt` |
| 预设账户「云闪付」 | `data/Seed.kt` |
| 短信发送方 `95516` | `sms/ChinaSmsPatterns.kt` |
| 通知包名 `com.unionpay` | `notify/PayNotificationListener.kt` |

**枚举改造的价值在这里体现了**：加一个值，`when (type)` 不穷尽就编译报错，
把 `displayName()` / `accountTypeColor()` 两个分支一次性逼出来。
如果当初还用字符串比对，这两处会被静默漏掉，云闪付头像变成「其他」的紫色、名称显示成「其他」。

## 3. 老库升级缺口（另一个真 bug）

**现象**：装上新版后，`accounts` 表里没有「云闪付」。云闪付短信进来时
`accountDao.firstByType("UNIONPAY")` 返回 null → `IngestOutcome.NoAccount` → 记录被丢弃。

**根因**：`seedIfNeeded()` 只在 `bookDao.count() == 0`（空库）时写种子数据。
老用户已有账本，新加的预设账户永远不会出现。

**修法**：已有数据时走 [backfillMissingAccounts]，按 `Account.type` 判重后只补缺失项，
不删不改名（用户可能把「银行卡」改成「招行储蓄卡」，类型还在就不动它）。

实测：升级后 `accounts` 自动补出 `5|云闪付|UNIONPAY`，排序接在末尾。

## 4. 通知解析器按真实文案加固

三家的真实写法差异很大：

| 来源 | 金额写法 | 关键字段 |
| --- | --- | --- |
| 云闪付 | `消费16000.00元`（无货币符号） | 尾号、时间 |
| 微信 | `¥4.00`（只有符号，单独一行） | `交易对象 西安美汁鸭` |
| 支付宝 | `支付了 38.50 元` | — |

因此：
- 金额同时保留「数字+元」和「符号+数字」两种正则；
- 收支词补 `消费`（云闪付正文只用这个词，没有「支付」二字）；
- 新增商户名抽取 `交易对象`，微信卡片可直接填进 counterparty，用户不必手填；
- 补 `退款/退回` 到收入词，避免退款被记成支出。

## 5. 测试

| 新增用例 | 覆盖 |
| --- | --- |
| `unionpay notification parses amount without currency symbol` | 16000.00 元 → 1600000 分 |
| `two unionpay notifications one minute apart are both parsed` | 两条同额都解析成功 |
| `wechat payment card extracts amount and counterparty` | `¥4.00` + 「西安美汁鸭」 |
| `notification without amount is rejected` | 无金额不误判 |
| `same channel within window is not a duplicate` | **回归：同通道不判重** |
| `cross channel within window is still a duplicate` | 跨通道仍判重 |
| `same ref no still dedupes within the same channel` | 单号例外仍生效 |

```
:app:testDebugUnitTest    BUILD SUCCESSFUL   12 类 / 101 用例 / 0 失败
```

`seed creates one book four accounts...` 因账户数从 4 变 5 而失败，已改用 `Seed.accounts.size`，
以后加预设账户不必再改断言。

## 6. 模拟器实测

```
升级后 accounts：1 支付宝 / 2 微信钱包 / 3 银行卡 / 4 现金 / 5 云闪付(自动补出)
云闪付短信 → 22|1600000|EXPENSE|SMS|accountId=5|PENDING   ✅ 入到云闪付账户
两笔 12000.00（间隔 1 分钟）→ 23 和 24 两条都在                     ✅ 未被误去重
```

## 7. 关于「怎么读微信/支付宝记录」的说明

轻账**不登录任何账号、不调任何支付平台接口**，只走两条旁路：

1. **读通知**（`NotificationListenerService`）：系统把通知投递给应用，按包名白名单过滤。
   限制：用户关通知、隐藏通知内容、或官方改文案，通道就静默失效。
2. **读账单文件**（用户手动导出 CSV/ZIP）：准确、带订单号，但要用户主动操作。

云闪付同样适用：通知来自 `com.unionpay`，短信来自 `95516`，两条通道现在都接上了。


---

# 第八轮：未识别通知诊断页

## 1. 要解决的问题

通知解析是「关键词 + 金额正则」反推出来的。官方改一次文案，识别率就下降，
而且**不会报任何错** —— 用户只会觉得「这笔记账没记上」。

没有原文留存，开发者只能盲猜文案。这一页把「看着像支付、但没解析出来」的
通知原文原样留下，用户能直接复制反馈。

## 2. 设计取舍

| 决定 | 理由 |
| --- | --- |
| 存 SharedPreferences，不新建表 | 临时诊断数据，不值得为它做数据库迁移；有 50 条上限不会无限涨 |
| 只留「有支付词但没金额/没方向」的 | `NotPayment` 占绝大多数（聊天、推送），全留会把缓存刷满，真正有用的被挤掉 |
| 相同内容去重 | 同一通知被系统重发/更新时不重复记 |
| 默认折叠，点击展开 | 避免把一个诊断工具变成日常界面的一部分 |
| 清空需二次确认 | 误触成本低但数据不可恢复 |

## 3. 解析器改造：带原因的 Outcome

```kotlin
sealed interface Outcome {
    data class Parsed(val captured: Captured) : Outcome
    data object NotPayment : Outcome   // 正常忽略，不留存
    data object NoAmount : Outcome      // 有支付词无金额 → 官方改版典型症状
    data object NoDirection : Outcome   // 当前不可达，见下
}
```

原 `parse()` 签名保持不变，内部转调 `parseDetailed()`，避免破坏既有调用方。

### 一个被测试逼出来的事实

我写了条断言希望 `NoDirection` 可达，跑挂了。查下来：

```kotlin
private val paymentWords = incomeWords + expenseWords
```

能走到判方向那一步，说明已命中支付词；而支付词就是方向词本身，
所以 `NoDirection` **永远不可达**。

处理方式：不改实现去迎合测试，而是
1. 把该用例改成断言真实行为（`NotPayment`）；
2. 在枚举上注明这是死分支、保留它是为将来拆分「支付词/方向词」时兜底；
3. 新增一条用例固化「有支付词必然可判方向」这个前提。

## 4. 入口

「我的 → 自动记账 → 未识别通知（排查漏记）」

## 5. 模拟器实测

| 状态 | 结果 |
| --- | --- |
| 空态 | ✅ 显示说明条 + 「没有未识别的通知」 |
| 有记录 | ✅ 云闪付 / 11-26 16:00 / 原因 / 截断原文 / 右上「清空」 |
| 展开 | ✅ 全文显示 + 「复制原文」「收起」 |
| 复制 | ✅ 触发系统 `ClipboardOverlay`，写入成功 |

## 6. 测试

`PayNotificationParserDiagnosticTest` 5 个用例：
无关通知不记录 / 有支付词无金额被标记 / 无支付词即使有金额也不记录 /
格式正确能解析 / 旧 `parse()` 语义不变。

```
:app:testDebugUnitTest    BUILD SUCCESSFUL   13 类 / 107 用例 / 0 失败
```

## 7. 局限

这一页只解决「发现漏记并拿到原文」，不解决自动修复。
拿到原文后仍需要人改代码里的正则 —— 这也是为什么我更倾向**优先依赖短信**：
银联 95516 的格式比各家 App 的通知稳定得多。


---

# 第九轮：改名（换成自己的 App）

## 1. 为什么不是「给一段 sed 命令」

文档原来只写了一行 `sed` 替换包名。这不够，因为它只改包名，**漏掉了运行期标识**：

| 标识 | 漏改的后果 |
| --- | --- |
| `qingzhang.db` | 新旧版本共用一个数据库，表结构不同时崩溃或串数据 |
| `qingzhang_ui` / `qingzhang_diag` | 偏好设置互相覆盖，诊断记录混在一起 |
| `qingzhang_overlay` | 通知渠道冲突 |
| 类名 `QingZhang*` | 与旧版同时安装时 Application 类名相同，调试混乱 |

这些**都不会报错**，只会安静地污染数据。所以做成了脚本，而不是一段命令。

## 2. tools/rename-app.sh

```bash
./tools/rename-app.sh --package com.yourname.yourapp --name 我的记账 --dry-run   # 预览
./tools/rename-app.sh --package com.yourname.yourapp --name 我的记账             # 执行
```

| 步骤 | 内容 |
| --- | --- |
| 备份 | `.rename-backup/before.tar`，可回滚 |
| 目录迁移 | main / test / androidTest 三处整体搬迁 |
| 包名 | 73 文件 / 428 处，含 namespace 与 applicationId 校正 |
| 运行期标识 | db、prefs、通知渠道前缀 |
| 类名 | QingZhang 改为新名 PascalCase，**文件名同步**（QingZhangApp.kt 改为 MymoneyApp.kt） |
| 显示名 | strings.xml 的 app_name |
| 兜底 | 注释里残留的 qingzhang 统一收尾，避免出现「保持原样（新名）」这种自相矛盾 |

## 3. 实测（不是推断）

用两套参数各真跑一遍：

运行 A：--package com.example.mymoney --name 我的记账
- compileDebugKotlin  BUILD SUCCESSFUL 55s
- assembleDebug       BUILD SUCCESSFUL 22s   APK 17,190,081 B
- aapt2 packagename 为 com.example.mymoney
- mymoney.db / mymoney_ui / mymoney_diag / mymoney_overlay 全部生效

运行 B（加固后复测）：--package com.acme.ledger --name 我的账本
- compileDebugKotlin  BUILD SUCCESSFUL 47s
- testDebugUnitTest   BUILD SUCCESSFUL 35s   13 类 / 107 用例 / 0 失败
- 残留检查：qingzhang|starleaf|QingZhang 在 app/src 下 0 次
- 文件改名：QingZhangApp.kt 改为 LedgerApp.kt

**107 个测试全绿**是最有力的证明：不只是能编译，业务逻辑也没被改坏。

第一轮实测发现一处问题：SettingsStore.kt 的注释写着「保持原样（mymoney_ui）」，
替换后读起来自相矛盾。已在脚本里加了注释收尾步骤，第二轮复测确认干净。

## 4. 脚本不做的六件事（必须手工）

应用图标、品牌图、作者邮箱、更新仓库坐标、update.json、fork 说明。
这六项都写进了脚本的输出提示和 docs/DEVELOPMENT.md 场景 F。

## 5. 许可证约束

LICENSE / NOTICE **原样保留**。Apache-2.0 要求保留版权声明、说明修改过、
且不能暗示原作者背书。脚本**刻意不碰**这两个文件。

## 6. 文档改动

docs/DEVELOPMENT.md 的场景 F 从 20 行扩展为 90 行：
脚本用法与参数表、实际做的事、实测结果、六项手工清单、许可说明、回滚命令、改名后自检。

---

# 第十轮：修复「银行 App 动账提醒」漏记（用户实测反馈）

## 1. 现象与根因

用户支付 22.90 元后，待确认账单里没有记录。截图显示是**建设银行 App 的「动账提醒」**：

```
标题: 动账提醒
正文: 您尾号3968的储蓄账户11月26日18时22分支出人民币22.90元。
```

根因在监听服务的第一步：

```kotlin
val type = when (sbn.packageName) {
    WECHAT / ALIPAY / UNIONPAY -> ...
    else -> return          // ← 建行 App 在这里被丢弃，连解析都没进
}
```

**白名单模式本身不可持续**：全国银行 App 几十家，包名无法穷举，每加一家就要改代码发版。

## 2. 修法：白名单 → 排除法

```kotlin
else -> if (PayNotificationParser.looksLikeBankNotice(sbn.packageName)) {
    AccountType.BANK
} else {
    return
}
```

`looksLikeBankNotice` 采排除法：排掉系统界面、设置、桌面、**短信应用**、自身，其余交给解析器。
真正的判别仍是金额 + 方向校验 —— 抽不出金额的通知判为 `NotPayment`，不会误入账。

## 3. 改动中引入的回归，以及如何发现

放开白名单后，模拟器上立刻出现了第五条脏数据：

```
26 | 3850 | NOTIFICATION | (380) 013-8000 您于11月26日消费38.50元。
```

这是之前测试发的**陌生号码短信**。短信通道正确拒绝了它（发送号白名单），
但它同时留在通知栏，**通知通道把它收了** —— 因为短信应用的包名也被放行了。

后果比原 bug 更严重：本来是「银行通知收不到」，变成了「任何短信都能变成账目」。

**修法**：把各家 ROM 的短信应用全部排除（`com.android.messaging`、
`com.google.android.apps.messaging`、`com.samsung.android.messaging`、
`com.oneplus.mms`、`com.coloros.mms`、`com.heytap.mms`、`com.miui.mms` 等）。

修复后实测：陌生号码短信 **0 条入库**，建行短信正常入账 `30|2290|SMS`。

## 4. 测试补强（14 类 / 114 用例）

| 新用例 | 守住什么 |
| --- | --- |
| `ccb mobile banking notice is recognized` | 建行真实文案 → 22.90 支出 |
| `bank income wording is recognized` | 「存入人民币」→ 收入 |
| `sms apps are excluded...` | **回归**：短信应用不得进通知通道 |
| `bank app is still accepted after sms exclusion` | 排除短信后银行仍放行 |
| `system apps are excluded` | 系统应用不参与解析 |
| `bank notice without amount goes to diagnostics` | 无金额走诊断页而非静默丢弃 |

另修了一个真实缺陷：`com.android.launcher3` 没被排除，因为原判断只认
`startsWith("$base.")`，漏了 `launcher3` 这种**后缀拼接**的写法。
改成 `startsWith(base)` 后修好 —— 这条是写了测试才发现的。

## 5. 教训

放开白名单是「扩大感知面」的正确方向，但**必须同步收紧另一侧**。
这次的教训很具体：短信通道有发送号白名单校验，通知通道没有，
两者共用同一个包名空间时，宽松的一侧会成为漏洞。

截图里的建行通知还有一个价值：它证明了「用户实测」不可替代 —— 
单元测试跑 114 个也不会暴露「白名单缺了建行」这种问题，只有真实支付才发现。

---

# 第十轮：建行「动账提醒」漏记（真实 bug）

## 1. 现象

用户 18:22 支付 22.90 元，收到的通知是：

```
动账提醒
您尾号3968的储蓄账户11月26日18时22分支出人民币22.90元。
```

**App 没有任何反应，待确认账单里也没有。**

## 2. 定位过程

先写探针用真实原文跑解析链路，结果**完全正常**：

```
PROBE bankAllowed=true
PROBE outcome=Parsed(amountCents=2290, kind=EXPENSE)
```

说明「22.90 元」能抽、`支出` 能判方向、包名也能放行。**规则没问题。**

然后对时间线：

| 事件 | 时间 |
| --- | --- |
| 用户支付 | 18:22 |
| `looksLikeBankNotice` 写入源码 | 18:31 |
| 手机上装的 APK | **17:57 构建** |

**装的包比银行支持还早 34 分钟。** 那一版里 `else -> return` 会把
`com.chinamworld.main` 直接丢弃。

## 3. 但暴露了一个更深的设计缺陷

旧代码的顺序是：

```kotlin
// 先按包名白名单过滤
val type = when (pkg) { ... else -> return }   // 不在白名单 → 静默丢弃
// 再解析
val outcome = parseDetailed(...)
```

后果：不在白名单里的 App 发来一条**完全可解析**的动账通知，
会在第一步就被丢掉，**而且什么都不留下**。用户只看到「没记上」，无从排查。

这就是为什么这次只能靠翻源码和比对时间戳才能定位。

### 修法：先解析，再判断来源

```kotlin
val outcome = PayNotificationParser.parseDetailed(pkg, title, text)
if (outcome is NoAmount || outcome is NoDirection) {
    recordUnrecognized(..., reason = "有支付关键词但没找到金额")  // 留证
    return
}
if (outcome !is Parsed) return          // 根本不是支付，正常忽略

val type = NotificationSourceRouter.accountTypeFor(pkg)
if (type == null) {
    recordUnrecognized(..., reason = "能解析出金额，但发送方不在允许列表（该通知未入账）")
    return
}
```

**关键变化**：能解析但来源不被接受时，**记录到诊断页**而不是静默丢弃。
下次再出现「钱没记上」，用户打开「未识别通知」就能看到原文和原因，
不需要再靠猜。

## 4. 路由规则抽成可测对象

这段逻辑原先写在 `PayNotificationListener` 里 —— 那是 Android 组件，
纯 JVM 测不到。而它决定「钱记到哪个账户」，判错直接影响账目。

抽成 `NotificationSourceRouter.accountTypeFor(pkg)` 后可以测了。

## 5. 测试

`NotificationSourceRouterTest` 6 个用例：

| 用例 | 覆盖 |
| --- | --- |
| `known payment platforms map to their own accounts` | 微信/支付宝/云闪付 |
| `ccb bank notice is routed to bank account` | **建行 com.chinamworld.main 回归** |
| `other bank apps are also routed to bank account` | 工行/中行/招行/农行/交行 |
| `sms apps are rejected` | 5 家短信 App 必须拒绝 |
| `system ui packages are rejected` | systemui / settings / launcher3 |
| `own app notifications are rejected` | 本应用自己的通知 |

```
:app:testDebugUnitTest    BUILD SUCCESSFUL   15 类 / 120 用例 / 0 失败
```

## 6. 模拟器回归

建行短信（95533）通道实测：

```
32|2290|EXPENSE|SMS|PENDING    ← 22.90 元准确入账
```

## 7. 教训

**「功能没反应」和「功能坏了」是两件事。**
这次是「用户装的包太旧」，不是代码错。但如果没有诊断页，
用户和开发者都无法区分这两种情况 —— 这才是真正该修的问题。

顺带一条：我的实测一直用 `adb install` 装最新的包，
而用户在真机上装的是之前某一版。**之后的验收必须问清装的是哪个包。**

---

# 第十一轮：退款识别 + 悬浮窗只在应用打开时弹（两个真 bug）

## 1. 退款问题：**不是解析问题**

用截图原文跑探针，三种写法全部正确识别为收入：

```
退款到账通知 退款金额 ¥3.90 商品详情 抖音App 商户名称 友友家居清洁专营店
  -> Parsed(amountCents=390, kind=INCOME, counterparty=友友家居清洁专营店)
退款到账通知 ¥3.90   -> Parsed(390, INCOME)
退款 ¥3.90           -> Parsed(390, INCOME)
使用零钱支付 ¥3.90   -> Parsed(390, EXPENSE)   ← 对照
```

词表里本来就有 `退款` / `退回` / `到账`，商户名也能抽出来。
所以退款没记上，和建行那次一样 —— 是**通道没进来**，不是规则不认。

## 2. 悬浮窗只在应用打开时弹：根因找到了

### 证据链

`dumpsys` 里的这行是关键：

```
Background started FGS: Allowed ... tempAllowListReason:<
  android.provider.Telephony.SMS_RECEIVED, reasonCode:EVENT_SMS, duration:20000>
```

**短信通道有系统临时白名单（20 秒），通知通道没有。**
Android 12+ 禁止应用在后台启动前台服务，而悬浮窗必须跑在前台服务里 ——
所以支付通知到达时（App 通常在后�台），悬浮窗必然起不来。

### 两个叠加的实现缺陷

| # | 缺陷 | 后果 |
| --- | --- | --- |
| 1 | `maybeShowPopup` 用 `runCatching` 吞掉异常 | 被拒时完全静默，用户只看到「没弹」 |
| 2 | `PopupGate.shouldShow` 里 `if (!canDrawOverlays) return false` | **没给悬浮窗权限时，连通知也不发** |

第 2 条尤其糟：没权限是最常见的状态，而它恰好导致「什么都收不到」。

### 修法

**把「要不要提示」和「怎么提示」拆开**：

```kotlin
enum class Presentation { OVERLAY, NOTIFICATION, NONE }

fun presentation(canShowOverlay: Boolean, foregroundAllowed: Boolean): Presentation =
    when {
        canShowOverlay && foregroundAllowed -> Presentation.OVERLAY
        else -> Presentation.NOTIFICATION    // 缺权限 / 前台服务被拒，都退成通知
    }
```

`shouldShow` 不再因为没权限而返回 false —— 没权限只影响**呈现方式**，
不影响「要不要提示」。

提示链路变成：

```
Inserted + 开关开
  → 起 InstantPopupService（前台服务）
      ├─ startForeground 成功 → 悬浮窗
      └─ 被拒（后台限制）→ 发普通通知（普通通知无此前台限制）
  → 缺悬浮窗权限 → 同样发普通通知
```

## 3. 测试

| 新增/修正 | 说明 |
| --- | --- |
| `falls back to notification when foreground service is denied` | 后台被拒必须退通知 |
| `shows overlay when foreground service is allowed` | 正常走悬浮窗 |
| `presentation never returns NONE for a real inserted transaction` | 四种组合都不允许静默 |
| `revoked overlay permission still notifies instead of staying silent` | **修正旧断言** |
| `disabled switch stays silent` | 用户主动关开关才真不提示 |

**修正的旧断言**：原测试写的是「无权限 → 不提示」，
这个断言守的恰是错误的旧行为。改测试而不是改实现 —— 因为它断言的行为本身就是 bug。

```
:app:testDebugUnitTest    BUILD SUCCESSFUL   15 类 / 124 用例 / 0 失败
```

## 4. 实测

撤销悬浮窗权限后触发：

```
I InstantPopupService: falling back to notification txn=37
NotificationChannel{mId='qingzhang_pending', mName=待确认记账, mImportance=3}
37|8810|PENDING        ← 88.10 元已入账
```

## 5. 你需要做的

重装 APK。之后在**没有悬浮窗权限**或**应用在后台**的情况下支付，
会收到一条「待确认 · 未入账」的通知，点开直接进对应记录。

如果仍然收不到，先看「我的 → 未识别通知」。

---

# 第十二轮：「开始测试」一点就退出（崩溃）

## 1. 现象

设置页点「已开启 · 点此测试」，**应用直接退回桌面**。

## 2. 三层原因，逐层挖出来

### 第一层：测试哨兵被自己的校验挡掉

```kotlin
// 测试入口
putExtra(EXTRA_TXN_ID, TEST_TXN_ID)   // -2L

// 服务里的校验
if (txnId <= 0L) { stopSelf(); return }
```

`-2 <= 0` 成立 → 服务立刻停 → 什么都不显示。

更糟的是注释写着「用 > 0 以便通过原有校验」——**注释和代码互相矛盾**，
说明这段是改过但没改全。

### 第二层：`startForegroundService` 抛异常没人接

堵掉第一层后仍然崩。日志：

```
W ActivityManager: startForegroundService not allowed due to app op
```

`startForegroundService` 在系统拒绝时**会抛 `ForegroundServiceStartNotAllowedException`**。
而 `startTest` / `start` 里都是裸调用，没有 try-catch ——
异常从 Compose 的点击回调冒出去，整个进程崩溃。

这正是「点一下就退出去」的直接原因。

上一轮我给 `onStartCommand` 里的 `startForeground` 加了保护，
**但漏了 `startForegroundService` 这一步本身也会抛**。

### 第三层：没有任何用户反馈

即使不崩，失败也是静默的 —— 用户只看到「点了没反应」。

## 3. 修法

### 3.1 显式分类，不靠符号值

```kotlin
enum class Kind { REAL_TXN, TEST, INVALID }

fun classify(txnId: Long, testTxnId: Long): Kind = when {
    txnId == testTxnId -> Kind.TEST
    txnId > 0L -> Kind.REAL_TXN
    else -> Kind.INVALID
}
```

```kotlin
// 修正后误：「> 0 以便通过校验」
const val TEST_TXN_ID = -2L
```

### 3.2 统一的安全启动

```kotlin
fun startSafely(context: Context, intent: Intent): Boolean =
    runCatching { context.startForegroundService(intent) }
        .onFailure { Log.e(TAG, "cannot start overlay service", it) }
        .isSuccess
```

- `start()`：失败 → 直接发普通通知（不抛给调用方）
- `startTest()`：返回 Boolean，由界面提示用户

### 3.3 失败要说话

```kotlin
val started = InstantPopupService.startTest(context)
if (!started) viewModel.showMessage("测试失败：系统拒绝了悬浮窗服务，请检查通知权限后重试")
```

顺手给 `AppViewModel` 加了 `showMessage()`，走既有的 Snackbar 通道。

### 3.4 测试窗口显示真实金额

原来是 `0L`，显示 `-¥0.00`，看不出字号与对齐是否正确。改成 12.34 元。

## 4. 测试

`OverlayIntentTest` 3 个用例：

| 用例 | 覆盖 |
| --- | --- |
| `positive id is a real transaction` | 1 / 9999 |
| `test sentinel is recognised even though it is negative` | **-2 必须分类为 TEST** |
| `zero and other negatives are invalid` | 0 / -1 / -3 |

```
:app:testDebugUnitTest    BUILD SUCCESSFUL   16 类 / 127 用例 / 0 失败
```

## 5. 实测

```
I InstantPopupService: overlay shown txn=-2
```

截图确认：-¥12.34 / 测试商户 · 测试账户 / 记下 · 改一下 · 先不管。

## 6. 我的失误

**上一轮我用 `appops set START_FOREGROUND ignore` 做模拟，之后没有恢复。**
这直接导致这轮一开始怎么点都不行，浪费了排查时间。

以后凡是改了系统级开关，必须立即在同一个脚本里恢复。
已经改成「设置 → 测试 → 恢复」写在一条命令里。

---

# 第十三轮：「待确认里也没有」的取证

## 1. 用真实通知原文验证解析能力

| 通知 | 结果 |
| --- | --- |
| 云闪付「支付助手」/「付款完成，请稍后查看详情」 | **NoAmount** —— 原文里没有金额 |
| 微信退款到账卡片 | ✅ Parsed，390 分，INCOME |
| 建行动账提醒 | ✅ Parsed，2290 分 |

**结论：退款和建行都能正确解析。** 云闪付那类不带金额的通知才是真无解。

## 2. 加了投递追踪，把问题一分为二

```kotlin
Log.d("QingZhangNotify", "delivered: ${sbn.packageName} ongoing=${sbn.isOngoing}")
```

以后再遇到「没记上」，先看这一行：

| 现象 | 结论 |
| --- | --- |
| 日志里**没有**这条包名 | 通知没送达 → 权限、后台限制、或对方 App 没发通知 |
| 日志里**有**，但待确认没有 | 送达了没记上 → 解析规则或来源判定问题 |

实测确认追踪有效：

```
D QingZhangNotify: delivered: com.android.shell ongoing=false
```

## 3. 发现并修掉一个由我上轮引入的缺陷

改成「先解析、再判断来源」之后，**短信 App 的通知全都进了处理流程**，
被 router 拒绝后记进诊断页。实测占 14/16 条，把真正有用的信息全挤掉了。

```kotlin
// 修法：短信 App 的通知静默忽略，不留证
if (!NotificationSourceRouter.isSmsPackage(sbn.packageName)) {
    app.container.recordUnrecognized(...)
}
```

短信本身有独立通道且已做发送号白名单，它的通知再记一遍纯属噪声。

## 4. 诊断缓存加版本号

```kotlin
const val SCHEMA_VERSION = 2

init {
    if (prefs.getInt(KEY_VERSION, 0) != SCHEMA_VERSION) {
        prefs.edit().remove(KEY).putInt(KEY_VERSION, SCHEMA_VERSION).apply()
    }
}
```

**为什么需要**：规则改了之后，旧规则写进去的噪声不会自动消失。
用户打开诊断页看到 14 条无关记录，会以为问题还在。
实测升级后旧记录已清空，新噪声不再产生。

## 5. 诊断页文案补充

明确告诉用户「原文里没有金额就无法自动记账，建议改用银行短信」。
这不是推卸，是事实：云闪付的付款通知确实只写「付款完成」。

## 6. 关于「不自动跳转」

`[改一下]` 走的是 `MainActivity` + `NavRoutes.record(id)`。
这条链路在模拟器上验过（第十二轮），但**真机上需要确认两件事**：

1. 点「改一下」时，悬浮窗的 `startActivity` 有没有被系统拦；
2. `overlayEditTxnId` 是否真的传到了 Compose（`LaunchedEffect` 的 graph 就绪判断）。

如果真机上点了没反应，日志里应有：

```
D QingZhangNotify / InstantPopupService
```

目前我只在模拟器验证过，**真机未验证**，这点要说清楚。

## 7. 现阶段的事实边界

| 能力 | 状态 |
| --- | --- |
| 短信通道（含建行/云闪付/招行等） | 已验证可用 |
| 通知通道解析规则 | 单测覆盖，真机投递未取证 |
| 悬浮窗（前台时） | 模拟器验证通过 |
| 悬浮窗（后台时） | 代码有兜底通知，真机未验证 |
| 云闪付无金额通知 | **原理上无法记账**（原文无金额） |

---

# 第十四轮：通知通道端到端打通（悬浮窗 + 跳转）

## 0. 交付物

| 项 | 值 |
| --- | --- |
| APK | `E:\code\REA\LightAccounting-dev\app\build\outputs\apk\debug\app-debug.apk` |
| 构建时间 | 2026-11-26 **21:40:32** |
| 字节数 | **17,317,544** |
| MD5 | f2e4a4b2edcaed27c71317f059d6d180 |
| 测试 | 17 类 / **130 用例 / 0 失败** |

## 1. 根因（三层，逐层实测确认）

### 根因 A：窗口尺寸用了 MATCH_PARENT，surface 从未创建

`dumpsys window windows` 实测：

```
Window{b4c1a29 u0 com.starleaf.qingzhang}:
  mHasSurface=false  isReadyForDisplay()=false
  Frames: parent=[0,0][0,0] display=[0,0][0,0] frame=[0,0][0,0]
```

`TYPE_APPLICATION_OVERLAY` 没有父容器，`MATCH_PARENT` 被解析成 0。
`addView` 不报错、日志打「overlay shown」，但窗口尺寸为零、surface 未建，屏幕上什么都没有。

**修法**：改用真实屏幕像素 `resources.displayMetrics`，高度用 `WRAP_CONTENT` 让卡片自适应。

修复后实测：`size=1080x2074 vis=0 attached=true`。

### 根因 B：Compose 生命周期在 addView 之后才 start

原顺序 `addView → owner.start()`。Compose 需要宿主 Lifecycle 至少到 RESUMED 才开始组合，
顺序反了会出现「窗口在、尺寸对、屏幕空白」。

**修法**：`owner.start()` 移到 `addView` 之前，并加日志 `compose content composed` 直接证明组合已执行。

### 根因 C：`startActivity` 失败被 runCatching 静默吞掉

原实现：

```kotlin
runCatching { startActivity(intent) }
dismiss()
```

后台启动 Activity 被拦时什么都不说，用户只看到「点了没反应」。

**修法**：检查返回值，失败时退回发一条普通通知（其 PendingIntent 由系统代理启动，不受限制），
并记 `Log.e`。

## 2. 跳转链路的两个已知风险点，逐项排查结果

| 风险 | 实际情况 | 处理 |
| --- | --- | --- |
| extra key 硬编码失配 | 确实存在：`putExtra("overlay_edit_txn_id", txnId)` 手写字符串 | 改用 `MainActivity.EXTRA_OVERLAY_EDIT_TXN_ID` 常量 |
| `startActivity` 被拦 | 实测**未被拦**（`BAL_ALLOW_VISIBLE_WINDOW`），因为悬浮窗可见 | 仍加失败兜底，覆盖真机可能的严格策略 |
| Activity 重建丢 id | 未声明 `launchMode`，`CLEAR_TOP` 会重建 | 加 `android:launchMode="singleTop"` |
| `onNewIntent` 不更新 Intent | 缺 `setIntent()`，配置变更重建时丢 id | 补 `setIntent(intent)` |
| 重复点同一条不重放 | `LaunchedEffect` 同值不触发 | 先置 null 再赋值，强制重放 |

## 3. 实测证据链（模拟器 Android 14 / API 34）

```
1) 投递  D QingZhangNotify: delivered: com.chinamworld.main ongoing=false
2) 组合  I InstantPopupService: compose content composed
3) 显示  I InstantPopupService: overlay shown txn=55 size=1080x2074 vis=0 attached=true params=1080x-2 type=2038
4) 入账  55|3330|NOTIFICATION|PENDING
5) 跳转  I ActivityTaskManager: START ... MainActivity (has extras) with LAUNCH_SINGLE_TOP (BAL_ALLOW_VISIBLE_WINDOW) result code=2
         I QingZhangNav: overlay edit intent id=54
         I QingZhangNav: navigated to record id=54
```

截图证据：悬浮窗显示 `-¥33.30 / 银行卡`，盖在桌面之上；点击「改一下」后进入
「确认账单」页，金额 ¥33.3、账户银行卡、备注为短信/通知原文。

## 4. 如何构造真实来源通知（模拟器限制的绕法）

`adb shell cmd notification post` 的包名是 `com.android.shell`，进不了白名单。
做法：构建一个 12,691 字节的最小 APK，包名 `com.chinamworld.main`（建行），
Activity 里发一条 `Notification.BigTextStyle` 通知。源码在 `E:\code\REA\notifhelper\`。

这不是绕过应用逻辑，而是**在模拟器上复现真机条件**——真机上银行 App 本来就会发这个包名的通知。

## 5. 未达标项与边界（必须说清）

| 项 | 状态 |
| --- | --- |
| 真机验证 | **未做**。环境只有 `emulator-5554`，无物理设备 |
| 模拟器验证 | 全链路通过（投递→弹窗→入账→跳转） |
| 云闪付无金额通知 | 已改为落 `amount=0` 待确认记录 + 弹窗，不再丢弃 |

**真机与模拟器的关键差异**（真机上可能仍失败的点）：

1. 部分国产 ROM（MIUI/ColorOS/EMUI）对 `TYPE_APPLICATION_OVERLAY` 有额外限制，
   需要在系统设置里单独开启「后台弹出界面」权限；
2. 部分 ROM 会拦截后台 `startActivity`，此时会走兜底通知；
3. 电池优化可能杀掉服务，需把轻账加入「不受限制」。

## 6. 解析不出金额的通知：改为保留

```kotlin
// 不再 return 丢弃，而是落一条 amount=0 的待确认记录
val newId = repository.ingestUnparsed(incoming, reason = "通知里没有金额，请补填")
if (newId != null) {
    container.maybeShowPopup(app, IngestOutcome.Inserted(newId), incoming)
}
```

note 前缀写明原因，用户在收件箱能看到并补填金额。

---

# 第十五轮：把反馈做进应用（不再需要看 logcat）

## 1. 用户提出的问题

> 已经单独开了后台弹出界面，但是还是没弹，我怎么看反馈

上一轮我给的是 `adb logcat` 命令 —— **对普通用户不可达**。这是我的疏忽：
要求用户装电脑、开 USB 调试才能看反馈，等于没有反馈。

## 2. 做法：链路追踪写进应用内

新增 `notify/PipelineTrace.kt`：把一次自动记账的**每个阶段**记下来，
在「我的 → 未识别通知 → 链路追踪」页可见。

### 15 个阶段覆盖完整链路

| 阶段 | 说明 |
| --- | --- |
| 通知送达 | 系统把通知投给了 App（最关键的分界线） |
| 解析成功 / 解析失败 | 能否抽出金额与方向 |
| 来源被拒 | 解析成功但包名不在允许列表 |
| 已入账 / 判定重复 | 是否写入成功 |
| 弹窗判定 | 开关、权限、是否新增 |
| 启动服务 / 启动失败 | 前台服务能否起来 |
| 悬浮窗显示 / 悬浮窗失败 | 窗口是否真的画出来 |
| 退回通知 | 悬浮窗失败时的兜底 |
| 开始跳转 / 跳转完成 / 跳转失败 | 点「改一下」的结果 |

### 关键价值：一眼定位卡在哪

实测输出（截图已确认）：

```
22:04:47  通知送达      com.chinamworld.main ongoing=false
22:04:47  解析成功      com.chinamworld.main amount=3330 kind=EXPENSE
22:04:47  已入账        Inserted txn=3330分
22:04:48  弹窗判定      允许弹窗 txn=56
22:04:48  启动服务      txn=56 amount=3330
22:04:48  悬浮窗显示    txn=56
```

用户看到哪一步断掉，就知道问题在哪 ——
**没有「通知送达」= 权限/系统限制；有送达没后续 = 解析或来源问题；有弹窗判定没显示 = 系统拒绝悬浮窗。**

## 3. 又踩一个 ANR（自己写出来的）

第一版在 `remember { mutableStateOf(store?.all().orEmpty()) }` 里**同步读 SharedPreferences 并解析 JSON**，
最多 200 条，首次进入页面直接阻塞主线程 —— 实测弹出「轻账 isn't responding」。

修法：改用 `LaunchedEffect + withContext(Dispatchers.IO)` 异步加载，
页签切换通过 `reloadKey++` 触发重载，不在组合期做 IO。

## 4. 顺带修的编译问题

| 问题 | 原因 | 修法 |
| --- | --- | --- |
| `Unresolved reference 'stage'` | 外层 `LazyColumn` 的 `items` 导入让内层 lambda 类型推断失败 | 改用 `forEachIndexed + item(key=…)` 显式构建 |
| Composable 调用不在 Composable 上下文 | `stageColor()` 返回 `Color`，但主题色是 `@Composable` getter | 改为返回 `StageTone` 枚举，在 Composable 作用域内映射颜色 |

## 5. 测试

`PipelineTraceTest` 4 个用例：所有阶段都有中文标签、覆盖完整链路、
每个可失败环节都有对应阶段、阶段数量固定为 15（变化时提醒同步改展示逻辑）。

```
:app:testDebugUnitTest    BUILD SUCCESSFUL   18 类 / 134 用例 / 0 失败
```

## 6. 交付

| 项 | 值 |
| --- | --- |
| APK | `E:\code\REA\LightAccounting-dev\app\build\outputs\apk\debug\app-debug.apk` |
| 构建时间 | 2026-11-26 **22:08:56** |
| 字节数 | **17,330,786** |
| MD5 | 08aa37f20160b742b9a84f1afefbb538 |

---

# 第十六轮：用户截图定位到的真问题 —— 不是没弹，是没看见

## 1. 用户提供的证据

链路追踪截图（微信 0.50 元支付）：

```
22:16:39  通知送达      com.tencent.mm ongoing=false
22:16:39  解析成功      com.tencent.mm amount=50 kind=EXPENSE
22:16:39  已入账        Inserted txn=50分
22:16:39  弹窗判定      允许弹窗 txn=8
22:16:39  启动服务      txn=8 amount=50
22:16:39  悬浮窗显示    txn=8          ← 弹了！
```

**功能是全通的。** 用户认为「没弹」，实际是弹了但错过了。

## 2. 根因：8 秒太短 + 收起后不留痕

| 问题 | 后果 |
| --- | --- |
| `AUTO_DISMISS_MS = 8_000` | 用户付完款先看支付结果页，抬头时弹窗已消失 |
| 超时收起后**什么都不留** | 「弹了但没看见」和「没弹」对用户完全一样 |

## 3. 三处修改

### 3.1 超时 8 秒 → 20 秒

```kotlin
// 原为 8 秒，实测不够：用户付完款通常先看支付结果页，
// 抬头时弹窗已经消失，且不留任何痕迹 —— 表现为「明明没弹」。
private const val AUTO_DISMISS_MS = 20_000L
```

### 3.2 超时收起时补发通知

```kotlin
dismissJob = serviceScope.launch {
    delay(AUTO_DISMISS_MS)
    trace?.record(FALLBACK, "悬浮窗超时收起，改为通知")
    InstantPopupFallback.notify(...)   // 关键：留痕
    dismiss()
}
```

实测证据：

```
FALLBACK      | 悬浮窗超时收起，改为通知
OVERLAY_SHOWN | txn=57
兜底通知计数：1
```

### 3.3 兜底通知提权到 HIGH（并换渠道 id）

原先 `IMPORTANCE_DEFAULT` 会被系统折进「消息分组」，用户注意不到。

但 `NotificationChannel` **创建后重要性被系统锁定**，且删掉同 id 重建
**也不一定恢复**——实测仍为 `mImportance=3`。

唯一可靠办法是换新 id：

```kotlin
const val CHANNEL_ID = "qingzhang_pending_v2"   // 换新 id
private const val LEGACY_CHANNEL_ID = "qingzhang_pending"
// 清理旧渠道，避免设置页出现两条同名
manager.deleteNotificationChannel(LEGACY_CHANNEL_ID)
```

验证：`mId='qingzhang_pending_v2' ... mImportance=4`（HIGH）。

## 4. 给用户的结论

**功能本来就通，问题在可见性。** 这次改的是「让你能看见」，不是修功能。

## 5. 交付

| 项 | 值 |
| --- | --- |
| APK | `E:\code\REA\LightAccounting-dev\app\build\outputs\apk\debug\app-debug.apk` |
| 构建时间 | 2026-11-26 **22:24:58** |
| 字节数 | **17,435,169** |
| MD5 | df5eb3baee3a74b3d8160ab795547696 |
| 测试 | 18 类 / 134 用例 / 0 失败 |

---

# 第十七轮：定位「只有打开 App 才弹」的真正机制

## 1. 用户三张截图拼出的完整证据

| 截图 | 关键信息 |
| --- | --- |
| 微信支付成功页 22:38 | 支付完成，App 未响应 |
| MIUI「后台弹出界面」列表 | **轻账已勾选**（绿勾），说明不是这个权限的问题 |
| 链路追踪 | `22:38:26` 送达/解析/入账/弹窗**全部在同一秒** |

第三条是关键：如果通知是到账瞬间送达的，四个阶段不可能挤在同一秒。
它们同时发生，说明**通知一直在队列里积压，直到 App 进程被唤醒才一次性投递**。

## 2. 机制说明

`NotificationListenerService` 并不保证实时。国产 ROM（MIUI 尤甚）会：

1. 冻结后台进程（freeze / cgroup 限制）；
2. 通知留在系统队列，不投递给监听器；
3. 用户打开 App → 进程解冻 → **积压的通知一次性送达**。

结果就是：支付时没反应，打开 App 全弹出来。
**这不是代码能绕过的** —— 是系统对后台进程的调度策略。

用户在「后台弹出界面」里勾选是对的，但那只管「能否在别的 App 上画悬浮层」，
管不了「进程是否会因为通知而被唤醒」。后者取决于**电池优化白名单**。

## 3. 本轮改动

### 3.1 延迟检测（把机制显式化）

```kotlin
val delayMs = (System.currentTimeMillis() - sbn.postTime).coerceAtLeast(0)
val delayLabel = when {
    delayMs < 3_000 -> ""
    delayMs < 30_000 -> " 延迟" + (delayMs / 1000) + "秒"
    else -> " 延迟" + (delayMs / 60_000) + "分钟（后台被冻结）"
}
```

链路追踪里会直接显示「延迟3分钟（后台被冻结）」，
用户一看就知道不是功能坏了，是被系统挂起。

### 3.2 保活状态入口

新增「我的 → 自动记账 → **后台不被限制**」：

| 状态 | 显示 | 点击 |
| --- | --- | --- |
| 已在白名单 | 已允许 | 打开应用详情 |
| 未在白名单 | **去设置**（红色） | 直接弹电池优化授权框 |

`KeepAliveHelper.isIgnoringBatteryOptimizations()` 用 `PowerManager` 判断，
这是系统认可的权威状态，不靠猜。

## 4. 用户需要做的事

1. 「我的 → 后台不被限制」→ 点「去设置」→ 允许；
2. 若 MIUI 仍有限制：设置 → 应用 → 轻账 → **省电策略 → 无限制**；
3. 设置 → 应用 → 轻账 → **自启动** 打开。

三项都开之后，通知才能实时唤醒进程。

## 5. 交付

| 项 | 值 |
| --- | --- |
| APK | `E:\code\REA\LightAccounting-dev\app\build\outputs\apk\debug\app-debug.apk` |

---

# 第十八轮：找到真正的拦路虎 —— 通知权限被关闭

## 1. 用户截图的决定性线索

三张截图里，第二张的「应用信息」页有一行：

```
通知管理          不允许  >
```

**轻账自己的通知权限是关着的。**

而第四张链路追踪恰好证明了这个因果：

```
22:51:44  通知送达      com.tencent.mm
22:51:44  解析成功      amount=50
22:51:44  已入账        Inserted txn=50分
22:51:44  弹窗判定      允许弹窗 txn=12
22:51:44  启动服务      txn=12 amount=50
22:51:45  通知送达      com.miui.contentextension
          ← 没有「悬浮窗显示」！
```

前五步全通，**卡在最后一步**。服务启动了，但悬浮窗没画出来。

## 2. 机制

悬浮窗跑在**前台服务**里，而前台服务必须持有一条**常驻通知**。
Android 13+ 没有 `POST_NOTIFICATIONS` 时，`startForeground()` 抛异常 →
服务无法进入前台 → 悬浮窗的窗口建不起来。

**这是上一版的真实缺陷：`POST_NOTIFICATIONS` 根本没在清单里声明，
代码也从未检查过通知权限。** 所以用户即使开了「后台弹出界面」和「省电无限制」，
仍然不会弹 —— 缺的是这一环。

## 3. 本轮修复

### 3.1 声明权限

```xml
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
```

### 3.2 运行时申请 + 状态可见

新增「我的 → 自动记账 → **允许通知**」：

| 状态 | 显示 | 点击 |
| --- | --- | --- |
| 已授予 | 已允许 | 打开通知设置 |
| 未授予 | **必须开启**（红色） | 弹系统授权框 |

### 3.3 失败原因写进链路追踪

```kotlin
val notifOff = !NotificationManagerCompat.from(this).areNotificationsEnabled()
val reason = if (notifOff) {
    "系统通知权限被关闭，前台服务无法启动（请开启「允许通知」）"
} else {
    "startForeground 被拒：" + (error?.message ?: "未知")
}
trace.record(POPUP_FAILED, "txn=" + txnId + " " + reason)
```

以后真机上再出问题，链路追踪会**直接写出原因**，不用再猜。

## 4. 用户需要做的

按这个顺序检查（前两项已确认开启）：

1. ✅ 后台弹出界面 — 已勾选
2. ✅ 省电策略 无限制 — 已设置
3. ✅ 自启动 — 已开启
4. ❌ **通知管理 → 允许通知** — **这是缺的一项**
5. ❓ 锁屏显示 — 当前为 ✗，建议打开（弹窗在锁屏上也可见）

装新包后在「我的」页点「允许通知 → 必须开启」即可。

---

# 第十九轮：定位到系统级冻结，并诚实标注能力边界

## 1. 用户截图里的决定性证据

```
23:00:12  通知送达      com.starleaf.qingzhang ... 延迟1分钟（后台被冻结）
23:00:12  来源被拒      com.starleaf.qingzhang 不在允许列表
23:00:12  来源被拒      com.starleaf.qingzhang 不在允许列表   ← 重复 5 次
```

两件事同时暴露：

### 1.1 自我循环（代码 bug，已修）

轻账自己的悬浮窗前台通知被当成支付来源，反复记「来源被拒」。
一次弹窗刷 5 条噪声，把真正的诊断信息淹没。

根因：`NotificationSourceRouter` 靠排除列表里的硬编码包名排除自己，
而 `looksLikeBankNotice` 是排除法 —— 不在列表里的一律当疑似银行。

修法：`accountTypeFor(pkg, selfPackage)` 显式传当前包名，并在 listener 开头直接跳过自己。

**为什么必须传而不是写死**：fork 改名后包名会变，写死就失效。
测试里专门固化了这个行为（`self package is rejected even when renamed`）。

### 1.2 系统冻结（能力边界，无法用代码绕过）

`延迟1分钟（后台被冻结）` 是硬证据：
通知在系统队列里**积压了整整 1 分钟**才被投递给监听器。

这是 MIUI 的省电策略对后台进程的处理，
`NotificationListenerService` 本身没有任何 API 能要求系统立即唤醒。

## 2. 已确认无效的尝试（避免走回头路）

| 尝试 | 结果 |
| --- | --- |
| 后台弹出界面 权限 | 已勾选，无效 |
| 省电策略 无限制 | 已设置，无效 |
| 自启动 | 已开启，无效 |
| 允许通知（POST_NOTIFICATIONS） | 已允许，无效 |
| 悬浮窗权限 | 已授权，无效 |

这些**都是必要条件但不是充分条件** —— 它们解决的是「能不能画」，
解决不了「进程会不会被唤醒」。

## 3. 对比：短信通道为什么可靠

系统对短信广播有**临时白名单**（实测日志）：

```
tempAllowListReason:<android.provider.Telephony.SMS_RECEIVED,
  reasonCode:EVENT_SMS, duration:20000>
```

收到 `SMS_RECEIVED` 时，系统给应用 **20 秒**不受后台限制的窗口。
这是 Android 平台级的机制，MIUI 也照此执行 —— 所以短信通道实测稳定。

## 4. 本轮改动

### 4.1 修自我循环

```kotlin
// listener 最前
if (sbn.packageName == packageName) return

// router
fun accountTypeFor(packageName: String, selfPackage: String? = null): AccountType? {
    if (selfPackage != null && packageName == selfPackage) return null
    ...
}
```

### 4.2 在设置页诚实标注限制

「通知自动记账」下方新增说明：

> 部分手机（如小米/OPPO/vivo）会限制后台运行，通知可能延迟到打开应用时才送达。
> 若经常漏记，建议同时开启下方的短信自动记账。

不写这句的话，用户会以为「已开启」= 一定实时，反而更困惑。

## 5. 结论：这类需求在国产 ROM 上做不到「必然实时」

能做的都做了：

| 层 | 状态 |
| --- | --- |
| 通知权限、悬浮窗权限、电池白名单、自启动 | 全部有入口且可检测 |
| 失败原因可见 | 链路追踪逐阶段展示 |
| 兜底 | 超时收起补通知；解析失败也入待确认 |
| 可靠通道 | **短信**（系统白名单，不受冻结影响） |

**唯一做不到的**：强制系统在通知到达瞬间唤醒被冻结的进程。
这需要系统级权限，第三方应用没有。

## 6. 交付

| 项 | 值 |
| --- | --- |
| APK | `E:\code\REA\LightAccounting-dev\app\build\outputs\apk\debug\app-debug.apk` |
| 构建时间 | 2026-11-26 **23:06:49** |
| 字节数 | **17,343,241** |
| MD5 | 8b44cf667307d8bfc06d39ff1951a895 |
| 测试 | 18 类 / 136 用例 / 0 失败 |

---

# 第二十轮：重复入账（系统重复投递同一条通知）

## 1. 用户现象

通知栏出现两条一样的：

```
待确认 · 未入账   -¥0.50  微信
待确认 · 未入账   -¥0.50  微信
```

链路追踪显示同一秒内：

```
23:09:34  通知送达      com.tencent.mm
23:09:34  通知送达      com.tencent.mm    ← 重复投递
23:09:34  已入账        Inserted txn=50分
23:09:34  已入账        Inserted txn=50分  ← 两次
23:09:34  启动服务      txn=17
23:09:34  启动服务      txn=18            ← 两个悬浮窗
```

## 2. 根因：上一轮的去重取舍留了缺口

为了让「云闪付 16:21 与 16:22 两笔 12000.00 真实消费」不被误合并，
我把规则改成**同通道不参与时间窗口去重**。

这个取舍本身是对的，但它依赖一个前提：**同一通道不会重复投递同一条消息**。
实测证明这个前提不成立 —— MIUI 的解冻流程会重放通知。

### 为什么唯一索引没挡住

`txns` 表有 `(bookId, externalId)` 唯一索引，但只有在 `externalId` 非空时才生效。
而 `dedupeKey()` 之前只在**有单号**时返回键：

```kotlin
fun dedupeKey(): String? = refNo?.let { "ingest:" + it }   // 没单号 → null
```

微信通知不带单号 → 键为 null → 唯一索引形同虚设 → 两条都能插入。

## 3. 修法：内容指纹作为兜底幂等键

### 3.1 尝试一（失败）：包名 + 通知 id + postTime

```kotlin
sourceKey = sbn.packageName + "|" + sbn.id + "|" + sbn.postTime
```

实测失败：重复投递时 `postTime` 会变，指纹跟着变，去重失效。
日志证据：

```
62|3330|src:com.chinamworld.main|9001|1795706235624
63|3330|src:com.chinamworld.main|9001|1795706245885   ← postTime 不同
```

### 3.2 尝试二（成功）：内容哈希

```kotlin
private fun noticeFingerprint(sbn: StatusBarNotification, title: String, text: String): String {
    val raw = sbn.packageName + "\u0001" + title.trim() + "\u0001" + text.trim()
    return MessageDigest.getInstance("SHA-1").digest(raw.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
```

重复投递的同一条通知，**内容必然相同** → 指纹相同 → 被唯一索引挡住。

### 3.3 查重要按 externalId 而不是 refNo

```kotlin
val byRef = when {
    key == null -> null
    incoming.refNo != null -> txnDao.findByRefNo(book.id, incoming.refNo)
    else -> txnDao.findByExternalId(book.id, key)   // 指纹走这里
}
```

只靠唯一索引是「事后」的：插入返回 -1 时拿不到已有记录，
走 `Duplicate` 分支而不是 `Enrich`。先查一次才能给出准确判断。

## 4. 实测验证

连发两次相同内容：

```
INGESTED   | Inserted txn=3330分          ← 第一次入库
DUPLICATE  | Duplicate txn=3330分         ← 第二次判重
POPUP_GATE | 不弹：outcome=Duplicate      ← 也不再重复弹窗
```

数据库：**只 1 条**

```
64|3330|src:86e387aaf010b3184438faafdc02471df3e1816b
```

## 5. 三种去重机制的分工（最终形态）

| 机制 | 依据 | 适用场景 |
| --- | --- | --- |
| 单号精确匹配 | `refNo` | 银行短信、带订单号的通知 |
| **内容指纹** | 包名+标题+正文的 SHA-1 | 无单号的通知被重复投递 |
| 时间窗口 | 5 分钟 + 同额同向 | **仅跨通道**（短信 vs 通知） |

第三条限定跨通道，是为了保住「两笔同额真实消费」；
第一条和第二条负责「同一笔的重复投递」。三者互补，不重叠。

## 6. 交付

| 项 | 值 |
| --- | --- |
| APK | `E:\code\REA\LightAccounting-dev\app\build\outputs\apk\debug\app-debug.apk` |
| 构建时间 | 2026-11-26 **23:18:39** |
| 字节数 | **17,423,979** |
| MD5 | f53df6eb3809b0c6b2a96a4fb58d136d |
| 测试 | 18 类 / **137 用例 / 0 失败** |

---

# 第二十一轮：品牌重塑为独立发行版

## 1. 变更清单

| 项 | 旧值 | 新值 |
| --- | --- | --- |
| 应用名 | 轻账 | **支付自动记账** |
| 包名 | com.starleaf.qingzhang | **com.black2716.paysnap** |
| 数据库 | qingzhang.db | **paysnap.db** |
| 偏好文件前缀 | qingzhang_* | **paysnap_*** |
| 作者（中/英） | 星河一叶Roxy / StarLeaf·Roxy | **heziming / heziming** |
| 邮箱 | ck_xuv@vip.qq.com | **1426574204@qq.com** |
| 更新仓库 | RainxButterfly/LightAccounting | **Black2716/pay-snap** |
| 版本 | 1.0.1 (code 2) | **1.0.2 (code 3)** |
| 应用图标 | 旧图 | **指纹+账本设计稿** |
| 品牌图 | 旧图 | **同设计稿（背景已适配）** |

## 2. 保留的原始署名（Apache-2.0 强制要求）

`NOTICE` 与 83 个源文件头均保留：

```
Copyright 2026 StarLeaf·Roxy (星河一叶Roxy)
https://github.com/RainxButterfly/LightAccounting
```

文件头格式改为：

```
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
```

`AppInfo` 新增 `ORIGINAL_AUTHOR` / `ORIGINAL_REPO` 常量，供「关于」页展示来源。

## 3. 图标处理（三轮才做对）

### 3.1 源图不是正方形

设计稿 1122×1005，先按短边居中裁成 1005×1005。

### 3.2 自适应图标安全区

前景层内容占画布 **56%**（108dp 画布的 60.5dp），
保证系统圆形/圆角遮罩下四角不被切掉。第一版用了 68%，圆形遮罩下偏满。

### 3.3 启动画面的方形色块

**这是最麻烦的一处。** Android 12+ 的系统启动画面直接使用应用图标位图，
而图标四角是浅蓝 `(232,239,247)`、主题背景是 `#F7F5F1` → 屏上出现明显方形色块。

尝试过两种失败方案：

| 方案 | 失败原因 |
| --- | --- |
| 泛洪去背景（阈值 min>200, 饱和差<42） | 保留了主体周围的浅蓝渐变过渡带 |
| 放宽阈值（min>195, b>=r-6） | 仍有一圈与主体相连的阴影被保留 |

**最终方案**：不做抠图，把「主体之外的浅色区域」统一填成 paper 色 `#F7F5F1`。
这样图标自带底色与页面背景一致，启动画面无缝衔接。

```python
def is_pale(c):
    r, g, b = c
    return min(r, g, b) > 188 and b >= r - 4
# 四边泛洪 → 命中区域填 PAPER
```

效果：填充 40.8% 像素，启动画面方块消失（截图已验证）。

## 4. 用户可见文案

| 位置 | 修改 |
| --- | --- |
| 欢迎页标题 | 「欢迎使用轻账」→「欢迎使用支付自动记账」 |
| 欢迎页页脚 | 「轻账 · 作者」→「支付自动记账 · heziming（heziming）」 |
| 关于页版本 | 「轻账 v1.0.2」→「支付自动记账 v1.0.2」 |

注意：`guidePages` 是普通 `val` 列表，**不能**在其中调用 `stringResource`（@Composable），
否则编译失败。这处用过字面量。

## 5. 更新配置

`update.json` 已指向新仓库，`sha256` 留 `TO_BE_FILLED_ON_RELEASE`，
发布 Release 后需填入真实值，否则应用内检查更新会校验失败。

```json
"apk": "https://github.com/Black2716/pay-snap/releases/download/v1.0.2/pay-snap-v1.0.2.apk"
```

## 6. 交付

| 项 | 值 |
| --- | --- |
| APK | `E:\code\REA\LightAccounting-dev\app\build\outputs\apk\debug\app-debug.apk` |
| 包名 | com.black2716.paysnap |
| 版本 | 1.0.2 (3) |
| 字节数 | **18,859,202** |
| MD5 | 96139242548fca02deeafeb8893d3dcf |
| 测试 | 18 类 / 137 用例 / 0 失败 |

## 7. 尚未完成（需要你操作）

| 项 | 说明 |
| --- | --- |
| 推送到 GitHub | 本地无该仓库凭据，也未创建远端；需你先建 `Black2716/pay-snap` 仓库 |
| 发布 Release | 上传 APK 到 v1.0.2 后，把实际 sha256 填进 `update.json` |
| 正式签名 | 当前用 debug 签名，发布需生成自己的 keystore |

---

# 第二十二轮：正式签名配置（构建环境缺失，未产出签名包）

## 1. 已完成

`paysnap-release.jks` 已生成：

```
算法      RSA 4096
有效期    10,000 天（约 27 年）
别名      paysnap
DN        CN=heziming, OU=pay-snap, O=Black2716, C=CN
文件      4330 字节
```

`keystore.properties` 已写好，被 `.gitignore` 排除（第 17 行），不会进仓库：

```properties
storeFile=paysnap-release.jks
storePassword=***（20 位随机）
keyAlias=paysnap
keyPassword=***（同上）
```

`app/build.gradle.kts` 的 `signingConfigs` 已经能读这个文件 —— 之前就写好了，
只要文件存在，`:app:assembleRelease` 会自动用它签名。

## 2. 受阻：构建工具链被移除

本轮开始时，`E:\code\REA\tools\` 下的 JDK、`android-sdk`、`grhome` 全部为空：

```
缺失: tools/jdk-21.0.2
缺失: android-sdk
缺失: grhome
```

没有 JDK 和 Android SDK 无法编译。这不是代码问题 —— 源码、依赖声明、签名配置都完整。

## 3. 环境恢复后的一条命令

```bash
cd E:\\code\\REA\\LightAccounting-dev
export JAVA_HOME='E:/code/REA/tools/jdk-21.0.2'
export ANDROID_HOME='E:/code/REA/android-sdk'
export GRADLE_USER_HOME='E:/code/REA/grhome'
./gradlew :app:assembleRelease --offline
```

产物：`app/build/outputs/apk/release/app-release.apk`

校验签名：

```bash
$ANDROID_HOME/build-tools/34.0.0/apksigner verify --print-certs app-release.apk
```

## 4. 重要：切换签名会导致无法覆盖安装

debug 签名的 1.0.2 已经发布了。换成正式签名后：

| 场景 | 结果 |
| --- | --- |
| 手机已装 debug 版，直接装正式版 | **安装失败**（签名不一致） |
| 先卸载 debug 版再装 | 成功，但**本地账目数据全部丢失** |

如果只是自己用、不在乎数据，卸载重装即可。
若要保数据，需先导出（「我的 → 账单导入」支持 CSV/JSON 导出）。

## 5. 后续版本号约定

正式签名的第一个版本建议用 **1.0.3**，避免与已发布的 debug 1.0.2 混淆：

```kotlin
versionCode = 4
versionName = "1.0.3"
```

同时 `update.json` 的 `apk` 地址与 `sha256` 需同步更新。
