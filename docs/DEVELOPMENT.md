# 二次开发指南

目标：让**没读过这个仓库的人**照着一到两小时能加出第一个功能。

---

## 1. 先建立正确的心智模型

记住四句话，能省掉大半摸索：

1. **钱是 `Long`，单位是分。** 数据库、ViewModel、计算结果全是分；只有 `util/Format.kt` 转成元展示。任何时候看到 `1250` 都是 12.50 元。
2. **余额不存在表里。** 它是 `initialBalance + 流水增量` 现场算出来的（`TxnDao.observeAccountDeltas()`）。想让余额变，只能改流水，不能去改账户数字。
3. **`status` 决定一条流水算不算数。** `CONFIRMED` 参与余额/汇总/图表；`PENDING`（通知抓来的）不进任何统计，只在收件箱里等人确认。
4. **一条数据的身份是 `(bookId, externalId)`。** 这个唯一索引让导入天然幂等。手记流水 `externalId = null`，导入流水 `externalId = "import:xxx"` 或 `"bill:订单号"`。

---

## 2. 目录地图（记住这一张就够）

```
data/        ← 想改数据/规则，先看这里
  Models.kt        4 张表 + 4 个枚举（加字段改这里）
  Dao.kt           所有 SQL（加查询改这里）
  AppRepository.kt 唯一的业务入口（加业务方法改这里）
  Seed.kt          首次启动的种子数据
  SettingsStore.kt 本地偏好（主题/引导/上次账本）
  DbMigrations.kt  数据库迁移登记处
ui/
  AppViewModel.kt  ← 唯一 ViewModel，屏幕与数据的唯一桥梁
  QingZhangRoot.kt 导航总入口（加页面改这里）
  NavRoutes.kt     路由常量（加页面同时改这里）
  <feature>/       各功能屏幕，一屏一文件
  components/      跨屏复用组件
  theme/           调色板、排版、形状、图标、账户色
  ChartBuilder.kt  图表与月度汇总的纯计算
  TxnUiMapper.kt   Txn → TxnUi 的展示模型转换
importer/    ← 想支持新的账单格式，全在这一层
logic/       ← 分类关键词规则
notify/      ← 通知监听与解析
update/      ← 自更新
util/        ← 格式化
```

**依赖方向是单向的**：`ui → ui/AppViewModel → data/AppRepository → data/Dao`。不要在 `data/` 里 import `ui/`，也不要在屏幕里直接拿 `AppDatabase`。

---

## 3. 六个最常见的扩展场景（按"复制粘贴就能跑"的粒度写）

### 场景 A：加一个新页面

以「统计报表」页为例，四步：

**① 加路由**（`ui/NavRoutes.kt`）
```kotlin
const val REPORTS = "reports"
```

**② 写屏幕**（新文件 `ui/reports/ReportsScreen.kt`）
```kotlin
@Composable
fun ReportsScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val month by viewModel.month.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        Column {
            TopBar(title = "统计报表", onBack = onBack)
            AppCard {
                Text("本月支出 " + Format.money(summary.expense))
                Text("本月收入 " + Format.money(summary.income))
            }
        }
    }
}
```

**③ 注册到 NavHost**（`ui/QingZhangRoot.kt`，在 `QingZhangMain` 里的 NavHost 内追加）
```kotlin
composable(NavRoutes.REPORTS) {
    ReportsScreen(viewModel) { navController.popBackStack() }
}
```

**④ 加入口**：想放在「我的」页就在 `ui/profile/ProfileScreen.kt` 里加一个 `SettingsRow` 并回调 `onOpenReports`，然后在 `QingZhangRoot` 的 `ProfileScreen(...)` 调用处传 `onOpenReports = { navController.navigate(NavRoutes.REPORTS) }`。想进底栏则还要改 `NavRoutes.ROOT` 与 `Components.kt` 的 `QianBottomBar`（注意底栏是 4 tab + 中间加号的结构，加 tab 要重新分配 `weight`）。

---

### 场景 B：加一个数据字段（最危险的一类，务必按顺序做）

以给 `Txn` 加「标签 `tag: String = ""`」为例：

1. **改实体**：`data/Models.kt` 的 `Txn` 加 `val tag: String = ""`。**必须给默认值**，否则 Room 生成的构造器与旧数据不兼容。
2. **升版本**：`data/AppDatabase.kt` 的 `@Database(version = 2)`。
3. **写迁移**：`data/DbMigrations.kt`
```kotlin
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE txns ADD COLUMN tag TEXT NOT NULL DEFAULT ''")
    }
}
val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
```
4. **跑一次构建**：`:app:compileDebugKotlin` 会让 KSP 在 `app/schemas/com.starleaf.qingzhang.data.AppDatabase/2.json` 生成新 schema。**这个文件要提交**，它是未来写迁移的对照基准。
5. **自测升级路径**：先装旧版（versionCode 低的 APK），记一笔，再装新版，确认数据还在、无崩溃。
6. 若要改查询，去 `data/Dao.kt`；若只是展示，改 `ui/**` 即可。

> 反例（会让你深夜 debug）：只改 `version` 不写 `Migration` → 启动即崩 `IllegalStateException: A migration from 1 to 2 was required but not found`。项目**故意没有** `fallbackToDestructiveMigration()`，因为那会静默清空用户账本。

---

### 场景 C：支持一种新的账单格式

分两种情况。

**C-1 只是表头不一样**（大部分国产记账 App）：**一行代码都不用写**。`importer/GenericBillParser.kt` 的别名集合是"猜列名"的，把新表头加进对应 Set 即可：

```kotlin
private val amountAliases = setOf(
    "金额", "交易金额", "发生金额", "amount", "money", "total",
    "本次金额",          // ← 加这里
)
```
时间、收支类型、分类、账户、备注、对方、单号同理，注意别名是 `startsWith` 匹配，加短词要谨慎（如加 `"钱"` 会命中"钱包余额"）。

**C-2 需要自定义解析逻辑**（如支付宝的加密 ZIP、某些 App 的嵌套 JSON）：
1. 在 `importer/` 下新建 `XxxBillParser.kt`，返回 `ParsedBill`（结构见 `BillModels.kt`）。
2. 在 `BillImporter.load()` 的分派处加一个分支（现在按"首列是否为交易时间"分派，可以再加一个特征判断）。
3. **务必生成稳定的 `externalId`**：优先用原始单号（`"bill:$orderId"`），没有就按"时间|收支|金额|账户|分类|备注|对方"做 SHA-1（照抄 `GenericBillParser.externalIdOf`）。这是幂等的唯一保证。
4. 补一个测试到 `app/src/test/.../BillImporterTest.kt`，用真实导出文件的最小样本。

---

### 场景 D：改支付通知的识别规则 / 加自动分类

**识别支付通知**（`notify/PayNotificationParser.kt`）：标题/正文的正则或关键词匹配。调试方法：

```bash
adb logcat -s PayNotification:V    # 若加日志
```

**加自动分类规则**（`logic/CategoryRules.kt`）：两个 List，`expenseRules` / `incomeRules`，每条是「分类名 + 关键词列表」。加一条：

```kotlin
"餐饮" to listOf("美团", "饿了么", "肯德基", "瑞幸", "霸王茶姬"),
```

规则按顺序匹配、命中即止，所以**具体关键词放前面，宽泛的放后面**。改完跑 `CategoryRulesTest`。

**注意**：分类名必须与 `data/Seed.kt` 里的种子分类名**完全一致**，否则 `AppRepository.captureNotification` 里按名字查分类会查不到，回落成「其他」。

---

### 场景 E：改配色 / 换品牌

三处，按影响面从小到大：

1. **只改账户图标色**：`ui/theme/AccountColors.kt` 的 `accountTypeColor()`。
2. **改分类色盘**：`ui/theme/Theme.kt` 的 `CategoryColors`（22 个 Color）。**如果增删了数量，必须同步 `AppRepository.resolveCategory` 里的 `22` 和 `ChartBuilder.UNCATEGORIZED_COLOR_INDEX`（现在都是 22 色 / 下标 14）**。
3. **改整体主题**：`ui/theme/Theme.kt` 的 `LightPalette` / `DarkPalette`（各 11 个颜色）。改完注意 `AppScheme` 那层映射（`primary/onPrimary/background/surface/outline/error...`）会跟着变，Material 组件的默认色会自动适配；但**项目里大量组件直接用了 `Ink`/`Paper`/`Card` 这些全局 getter**，而不是 `MaterialTheme.colorScheme`，所以只要改调色板就能全局生效——这既是它的方便之处，也是它的耦合点（详见 `OPTIMIZATION.md` §6.1 第 3 条）。

---

### 场景 F：换成自己的 App（改名）

**用脚本，别手动 sed。** 手动替换最容易漏的是「运行期标识」那一层——
包名改了、数据库/prefs 名没改，新旧版本共存时会**互相污染数据**，而且不报错。

```bash
# 先看会改什么（不动文件）
./tools/rename-app.sh --package com.yourname.yourapp --name 我的记账 --dry-run

# 真跑
./tools/rename-app.sh --package com.yourname.yourapp --name 我的记账
```

参数：

| 参数 | 说明 |
| --- | --- |
| `--package` | 必填，新的 applicationId / namespace，全小写形如 `com.yourname.yourapp` |
| `--name` | 显示名，写进 `res/values/strings.xml` 的 `app_name` |
| `--dir` | 源码目录，默认由 package 推导（`com/yourname/yourapp`） |
| `--db` | 数据库文件名，默认 `<包名最后一段>.db` |
| `--dry-run` | 只打印计划，不落盘 |

#### 脚本实际做的事

| 步骤 | 内容 |
| --- | --- |
| 备份 | 全量打包到 `.rename-backup/before.tar`，可一键回滚 |
| 目录迁移 | `main` / `test` / `androidTest` 三处源码目录整体搬到新包路径 |
| 包名替换 | 73 个文件里的 `com.starleaf.qingzhang` 全替换，并校正 `namespace` / `applicationId` |
| **运行期标识** | `qingzhang.db` → `<你的>.db`；`qingzhang_ui` / `qingzhang_diag` / `qingzhang_overlay` 前缀同步换 |
| 类名前缀 | `QingZhang` → 新名 PascalCase（如 `Mymoney`），**文件名一起改**（`QingZhangApp.kt` → `MymoneyApp.kt`） |
| 显示名 | 写入 `strings.xml` |

#### 实测验证（本仓库真实执行过）

用 `--package com.example.mymoney --name 我的记账` 跑过一遍，结果：

```
BUILD SUCCESSFUL (.compileDebugKotlin, 55s)
BUILD SUCCESSFUL (.assembleDebug, 22s)
APK 17,190,081 B
aapt2 dump packagename → com.example.mymoney
mymoney.db / mymoney_ui / mymoney_diag / mymoney_overlay 全部生效
残留检查：app/src 下 com.starleaf.qingzhang 出现 0 次
```

#### 脚本**不会**替你做的六件事

| # | 事项 | 位置 |
| --- | --- | --- |
| 1 | 应用图标 | `res/mipmap-*/ic_launcher.png` |
| 2 | 品牌图（引导页那个） | `res/drawable-nodpi/ic_brand.png` |
| 3 | 作者与邮箱 | `AppInfo.kt`（**追加**自己的，不要覆盖原作者） |
| 4 | 更新通道仓库坐标 | `update/UpdateConfig.kt` 的 `OWNER` / `REPO` / `BRANCH` |
| 5 | 版本清单 | 仓库根 `update.json` 的 `version` / `apk` / `mirrors` / `sha256` |
| 6 | fork 说明 | `README.md` / `CHANGELOG.md` 写明来源 |

#### 许可与署名（不能省）

`LICENSE` 与 `NOTICE` **原样保留**。Apache-2.0 要求：
- 保留原版权声明与许可全文；
- 分发衍生作品时说明修改过；
- 不能暗示原作者为你的修改背书。

做法：新建 `NOTICE` 段或 `README` 加一节「本仓库基于 LightAccounting（作者 星河一叶Roxy）修改」。

#### 回滚

```bash
tar -xf .rename-backup/before.tar
rm -rf app/src/main/java/com/yourname      # 删掉新建的包目录
```

#### 改名后的自检

```bash
./build.sh :app:compileDebugKotlin     # 必须 BUILD SUCCESSFUL
./build.sh :app:testDebugUnitTest      # 107 个用例必须全绿
./build.sh :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
# 打开 App：能进引导页 → 首页 → 记一笔 → 看数据落库
```

最后一条别省。测试全绿也可能装上去就崩——例如 `AndroidManifest` 里的
`.MainActivity` 相对名依赖 `namespace`，改错会 `ClassNotFoundException`。

---

## 4. 调试手册

### 4.1 看 UI

- **Compose 预览**：每个 `@Composable` 都能加 `@Preview`，但本项目的屏幕都依赖 `AppViewModel`（要吃 Application 容器），预览会崩。想预览纯组件（`ui/components/`、`ui/theme/`）没问题。
- **Layout Inspector**（Android Studio）：看重组次数与尺寸，排查"为什么每次都重组"。
- **临时打点**：在 `AppViewModel` 的 `init` 与 `QingZhangRoot` 的 `QingZhangMain` 加 `Log.d("QingZhang", "…")`，然后 `adb logcat -s QingZhang:V`。

### 4.2 看数据

数据库是普通 SQLite，三条路：

```bash
# ① 直接 pull 出来用任意 SQLite 工具看
adb shell run-as com.starleaf.qingzhang cat databases/qingzhang.db > qingzhang.db

# ② 设备上有 sqlite3 的话（部分 ROM 有）
adb shell "run-as com.starleaf.qingzhang sqlite3 databases/qingzhang.db 'select * from txns limit 10;'"

# ③ Android Studio → App Inspection → Database Inspector（推荐，可实时刷新）
```

**高频排查 SQL**：

```sql
-- 余额为什么不对：先看该账户的流水增量
SELECT kind, SUM(amount) FROM txns
WHERE accountId = ? AND status='CONFIRMED' GROUP BY kind;

-- 转账是否双计
SELECT * FROM txns WHERE kind='TRANSFER';

-- 待确认是否漏了
SELECT * FROM txns WHERE status='PENDING' ORDER BY time DESC;

-- 导入为什么重复
SELECT bookId, externalId, COUNT(*) c FROM txns
WHERE externalId IS NOT NULL GROUP BY bookId, externalId HAVING c > 1;
```

### 4.3 看 Flow 为什么没刷新

这是 Compose + Room 最典型的坑。检查顺序：

1. DAO 返回的是 `Flow` 还是 `suspend`？只有 `Flow`（`@Query` 返回 `Flow<T>`）才会在表变更时自动重发。
2. `stateInUi(...)` 的 `SharingStarted.WhileSubscribed(5_000)`：**页面不可见 5 秒后流会停**，回到前台重新订阅。如果数据"回来时是旧的"，看是否在别的 scope 里缓存了。
3. `collectAsStateWithLifecycle()` 而不是 `collectAsState()`（后者在后台仍收集，费电）。
4. 插入用了 `OnConflictStrategy.IGNORE` 且返回 `-1`：说明被唯一索引挡了，**表没变，Flow 不会发**。这是"导入了但界面没动"的最常见原因。

### 4.4 看导入为什么失败

`BillImportException` 的每条文案都对应一个明确分支，对照排查：

| 文案 | 含义 | 排查 |
| --- | --- | --- |
| 未识别账单格式，请选择支付宝、微信、钱迹等应用导出的 CSV 或 JSON | `findHeader` 在前 40 行里找不到同时命中「时间+金额」别名的行 | 打开 CSV 看前几行；表头可能有多行说明文字，或分隔符不是逗号 |
| 账单缺少日期或时间列 | 时间列别名没命中 | 把实际表头加进 `timeAliases` |
| 账单缺少金额列 | 三个金额列都 -1 | 检查是否「收入/支出」分列且列名不在别名表里 |
| 账单里没有可以导入的收支记录 | 全部行被 skip | 看是不是全被判定为转账/不计收支，或金额解析失败 |
| JSON 里没有找到账单记录 | `findRecordArray` 递归 3 层没找到对象数组 | 用 jq 看结构；必要时给 `findRecordArray` 加键名 |
| 文件超过 50MB 限制 | `MAX_FILE_BYTES` | 拆分账单 |
| 压缩包打开失败 / 需要密码 | zip4j | 支付宝导出的 ZIP 有时带密码（通常是手机号后四位或身份证后六位） |

最快的定位方式：**在 `GenericBillParser.parseCsv` 开头打印 `table.take(3)`**，看 header 实际长什么样。

---

## 5. 数据库变更 checklist（贴在显示器上）

- [ ] 实体加字段必须给默认值
- [ ] `version` +1
- [ ] `DbMigrations.ALL` 里追加 `Migration(旧, 新)`，SQL 与实体声明**逐字对应**（列名、类型、NOT NULL、DEFAULT）
- [ ] 跑一次构建，确认 `app/schemas/.../<新版本>.json` 生成并提交
- [ ] 手测：旧版 → 记数据 → 装新版 → 数据在、不崩
- [ ] 若加索引：`CREATE INDEX` 写进迁移，否则查询会全表扫
- [ ] 若改了 `(bookId, externalId)` 唯一索引，**先想清楚已有重复数据怎么办**（`CREATE UNIQUE INDEX` 在有重复时会失败）

---

## 6. 代码风格约定（跟现有代码保持一致）

- **每个文件顶部有版权头**（作者/邮箱/日期/协议/文件名/说明）。新增文件照抄，把文件名与说明改掉。
- **中文注释写"为什么"，不写"是什么"**。现有代码里 `// 「其他」在 22 色 CategoryColors 里的下标` 这种就是好注释；`// 设置颜色` 这种不要写。
- **UI 文案直接写中文字面量**（项目没有走 `strings.xml` 做全量国际化，只在 `res/values/strings.xml` 放 app 名与服务名）。要国际化是另一件事，别在加功能时顺手做。
- **金额计算一律 `Long`**，禁止 `Double`/`Float`。除法用整数运算并明确舍入。
- **没 DI 框架**。需要新依赖就加到 `QingZhangApp.AppContainer`，然后从 `AppViewModel` 取。不要引入 Hilt/Koin——现有 42 行的容器已经够用，引入框架会让构建变慢、新人也得先学框架。
- **一个屏幕一个文件**，超过 700 行就该考虑拆（现在 `RecordScreen` 683 行是上限附近）。

---

## 7. 已知限制与建议的下一步

| 项 | 现状 | 建议 |
| --- | --- | --- |
| `AppRepository` 测试 | **已补**：Robolectric + 内存 Room，16 个用例覆盖余额派生、转账、导入幂等、删账本级联、通知去重与自动分类 | 新增了 4 个测试依赖（见 `docs/OPTIMIZATION.md` 第三轮），全部 `testImplementation`，不进 APK |
| ViewModel 测试 | 未覆盖 | 需要 `MainDispatcherRule` 与 `Application` 替身，收益低于仓储层，暂缓 |
| `matches()` 前缀匹配 | **已改为精确优先**：`findColumn` 先找完全相等的列，找不到才回退前缀 | 若还想更进一步，可在「同一行多列都前缀命中」时报歧义，属行为变更需同步改测试 |
| `BillImporter` 临时文件 | **已修**：`File.createTempFile` 保证唯一名，清理用 `runCatching { temp.delete() }` 不掩盖原始异常 | — |
| `Converters` 静默兜底 | 非法枚举 → 默认值 | 可加日志或迁移时校验 |
| 无数据导出 | 只能靠系统备份（且 `allowBackup=false`） | 加 CSV/JSON 导出，复用 `bill` 行结构 |
| 无预算/周期记账 | — | 新增 `budgets` 表即可，余额派生模式可照抄 |
| 单账本之外的统计 | 图表只统计当前账本 | `TxnDao` 加跨账本聚合查询 |
| 更新通道写死 | `UpdateConfig` 4 个镜像 | 可改为从远端配置读取 |

---

## 8. 提交前自检

```bash
./build.sh :app:compileDebugKotlin      # 语法
./build.sh :app:testDebugUnitTest       # 56 个用例必须全绿（含 Robolectric 仓储测试）
./build.sh :app:assembleDebug           # 出包
# 再按 docs/BUILD-AND-RUN.md §5 的 12 条冒烟清单点一遍
```

改表结构的话，另外确认 `app/schemas/` 有新文件、并已纳入版本控制。
