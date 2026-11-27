# 轻账 (LightAccounting) 逆向分析报告

- 目标仓库: https://github.com/RainxButterfly/LightAccounting
- 分析版本: 1.0.1 (versionCode 2), 分支 main
- 分析副本: `LightAccounting/`（原始基线，未改动）、`LightAccounting-dev/`（本次交付的可改造版本）
- 许可证: Apache License 2.0（作者 星河一叶Roxy / StarLeaf·Roxy，邮箱 ck_xuv@vip.qq.com）
- 报告日期: 2026-11-26

> 本报告基于**完整源码**而非二进制。文中所有"结论"都标注了可复核的文件与行号；改动后的行号见 `docs/changes.patch`。

---

## 1. 项目性质与运行形态

| 项 | 值 |
| --- | --- |
| 形态 | Android 原生 App，单 Activity + Jetpack Compose |
| 语言 | Kotlin 100%（无 Java 源码） |
| 代码量 | 基线 40 个 `.kt` / 8,369 行；本次交付 47 个 `.kt` / 8,693 行 |
| 最低系统 | minSdk 26（Android 8.0） |
| 目标系统 | compileSdk 34 / targetSdk 34 |
| 数据存储 | Room（SQLite），库名 `qingzhang.db`，全本机，无账号体系 |
| 网络 | 仅用于自更新（GitHub raw / jsDelivr / 各类 gh 代理），用到即弃，无后端 |
| 包名 | `com.starleaf.qingzhang`；Gradle 根工程名 `QingZhang`（仓库名 LightAccounting 是产品名） |

一句话定位：**离线优先的个人记账 App**，三条录入通道（手记 / 账单文件导入 / 支付通知抓取）汇入同一张 `txns` 表，再由派生查询算出余额、月度汇总、分类占比与近六月趋势。

---

## 2. 目录结构与职责

```
app/src/main/java/com/starleaf/qingzhang/
├── AppInfo.kt                 22   作者/邮箱/协议常量，UI「关于」区取用
├── MainActivity.kt            29   唯一 Activity，edge-to-edge + setContent { QingZhangRoot() }
├── QingZhangApp.kt            42   Application；AppContainer（手写服务定位器）与全局 IO scope
├── data/                            持久层
│   ├── Models.kt             111   4 张实体表 + 4 个枚举 + 1 个类型转换器
│   ├── Dao.kt                140   4 个 DAO，全部 Flow / suspend
│   ├── AppDatabase.kt         38   Room 数据库声明与 build()
│   ├── AppRepository.kt      275   唯一仓储：种子数据、增删改、通知入库、导入落库
│   └── Seed.kt                71   15 支出分类 + 7 收入分类 + 4 预设账户 + 默认账本名
├── importer/                        账单文件 → 统一行结构
│   ├── BillModels.kt          41   BillRow / ParsedBill / ImportCommit / BillImportException
│   ├── BillImporter.kt       223   入口：URI 读取 → ZIP 解包 → 解码 → 分派解析器
│   ├── CsvParser.kt           63   手写 CSV 状态机（引号转义、\r 归一、补末行）
│   ├── GenericBillParser.kt  430   通用 CSV/JSON 列名识别与逐行解析
│   └── BillValues.kt         113   时间/金额/单号/SHA-1 解析
├── logic/
│   └── CategoryRules.kt      117   支付通知文本 → 分类关键词规则（14 支出 + 6 收入）
├── notify/                          通知监听
│   ├── PayNotificationListener.kt 60  NotificationListenerService，过滤微信/支付宝
│   └── PayNotificationParser.kt   54  从通知标题/正文抽金额与收支方向
├── update/                          自更新
│   ├── UpdateConfig.kt        36   仓库坐标 + 6 个 manifest 镜像 + 4 个下载代理前缀
│   ├── UpdateChecker.kt      148   拉 update.json、比对版本、下载 APK（带镜像回退）
│   ├── UpdateInstaller.kt    161   FileProvider 授权 + 系统安装 Intent
│   └── UpdateState.kt         24   UpdateUiState 密封接口（6 态）
├── ui/
│   ├── AppViewModel.kt       543   ← 全局唯一 ViewModel（原本是上帝类，本次已拆分）
│   ├── QingZhangRoot.kt      242   主题分发 + NavHost + 底栏 + 引导/更新弹窗
│   ├── home/HomeScreen.kt    510   明细流（按月分组、滑动切换月份）
│   ├── record/RecordScreen.kt 682  记一笔/编辑（金额键盘、分类网格、账户/日期选择）
│   ├── charts/ChartsScreen.kt 375  环形占比 + 近六月柱状
│   ├── assets/AssetsScreen.kt 327  账户列表与余额、账户 CRUD
│   ├── categories/CategoriesScreen.kt 332  分类 CRUD
│   ├── importer/ImportScreen.kt 579     选文件 → 预览 → 选账户 → 提交
│   ├── inbox/InboxScreen.kt  219   待确认通知流水
│   ├── profile/ProfileScreen.kt 524 设置聚合页
│   ├── books/BooksScreen.kt  180   多账本管理
│   ├── onboarding/OnboardingScreen.kt 282 首次引导
│   ├── changelog/            Changelog.kt 48 + ChangelogScreen.kt 130（内置更新日志）
│   ├── components/Components.kt 531 全局复用组件（卡片/底栏/头像/对话框…）
│   ├── theme/                Theme.kt 267（调色板+排版+形状）· ThemeMode.kt 31 · CategoryIcons.kt 99
│   └── update/UpdateDialog.kt 195   更新对话框（检查/下载进度/安装）
└── util/Format.kt             75   金额（分→元）、日期、月份文案格式化
```

### 分层关系（单向依赖，无环）

```
ui/*  ──依赖──▶  ui/AppViewModel  ──依赖──▶  data/AppRepository  ──▶  data/Dao  ──▶  Room
  │                    │                          │
  │                    ├──▶ importer/BillImporter ──▶ importer/GenericBillParser ──▶ BillValues
  │                    ├──▶ update/UpdateChecker  ──▶ UpdateInstaller
  │                    └──▶ logic/CategoryRules
  └──▶ ui/components, ui/theme（纯展示，不 reverse 依赖 ui/* 业务）
notify/PayNotificationListener ──▶ AppContainer.repository（后台服务直连仓储）
```

依赖注入方式是**手写服务定位器**：`QingZhangApp.onCreate` 建 `AppContainer`（database / repository / scope），`AppViewModel` 里 `(application as QingZhangApp).container.repository` 强转取值。全项目只有这一个注入点。

---

## 3. 数据模型与关键数据流

### 3.1 四张表

| 表 | 关键字段 | 说明 |
| --- | --- | --- |
| `books` | id, name, createdAt | 多账本；默认「日常账本」 |
| `accounts` | id, name, **type**(AccountType), initialBalance, sortOrder | 4 个预设（支付宝/微信钱包/银行卡/现金），可自定义 |
| `categories` | id, name, iconKey, colorIndex, kind, sortOrder, isPreset | 22 色调色盘循环取色 |
| `txns` | id, bookId, accountId, toAccountId?, categoryId?, **kind**, **amount**, time, note, counterparty, source, status, externalId?, createdAt | 唯一流水表 |

枚举：`AccountType{ALIPAY,WECHAT,BANK,CASH,OTHER}`、`TxnKind{EXPENSE,INCOME,TRANSFER}`、`TxnSource{MANUAL,IMPORT,NOTIFICATION}`、`TxnStatus{CONFIRMED,PENDING}`。

**金额单位是「分」（Long）**，只在展示层转元（`util/Format.kt`）。这是全项目最重要的隐式契约，新代码必须遵守，否则会出现 100 倍误差。

索引：`bookId`、`accountId`、`time`，以及唯一索引 `(bookId, externalId)` —— 这条唯一索引是**导入幂等的唯一实现手段**（`insert` 用 `OnConflictStrategy.IGNORE`，返回 -1 即判为重复）。

### 3.2 余额为什么没有存在账户表里

余额是派生值，由 `TxnDao.observeAccountDeltas()` 用三段 `UNION ALL` 现场算出增量：

```sql
-- 收入 +
SELECT accountId, SUM(amount) FROM txns WHERE kind='INCOME' GROUP BY accountId
UNION ALL
-- 支出 -
SELECT accountId, -SUM(amount) FROM txns WHERE kind='EXPENSE' GROUP BY accountId
UNION ALL
-- 转账：转出方 -，转入方 +
SELECT accountId, -SUM(amount) ... WHERE kind='TRANSFER' ...
UNION ALL SELECT toAccountId, SUM(amount) ... WHERE kind='TRANSFER' ...
```

最终 `余额 = initialBalance + delta`。好处是永远不可能出现"余额与流水不一致"；代价是每次账户变动都要全表聚合——目前量级（个人账本）完全够用，**这是本项目做得最漂亮的一处设计**，二次开发不要改成冗余余额列。

### 3.3 唯一状态过滤

`observeRange()` 只取 `status='CONFIRMED'`，`observePending()` 只取 `status='PENDING'`。也就是说"待确认"的通知流水**不参与**余额、月度汇总、图表，只有用户在收件箱确认后才进入账目。这是全 App 的核心业务语义之一。

### 3.4 三条录入通道

```
① 手记     RecordScreen → vm.saveTxn() → repo.insertTxn/updateTxn → status=CONFIRMED
② 文件导入 ImportScreen → BillImporter.load() → ParsedBill → vm.commitImport()
                              → repo.commitImport() 单事务：resolveAccount/resolveCategory → insert(IGNORE)
                              → 返回 ImportCommit(imported, duplicates)
③ 通知抓取 PayNotificationListener.onNotificationPosted()
                              → PayNotificationParser 抽金额/方向
                              → repo.captureNotification()：2 分钟窗口内
                                countRecentNotification 去重 → CategoryRules.match 自动分类
                              → 插入 status=PENDING → 收件箱等确认
```

### 3.5 导入链路的完整解构（最复杂的一条）

`BillImporter.load(context, uri, password)`：

1. `MAX_FILE_BYTES = 50MB` 上限检查；
2. 读前两字节判断 `PK` → ZIP 走 `zip4j`（临时文件 `cacheDir/bill_<ts>.zip`，支持密码，取第一个 `.csv/.json` 条目），否则按纯文本；
3. 解码：去 BOM，先 UTF-8（`REPORT` 严格模式），失败回落 GBK —— 支付宝/微信导出的 CSV 常是 GBK；
4. 按首列是否为「交易时间」分派：
   - 命中「收/支」+「金额」→ `parsePaymentBill`（支付宝/微信官方表头，9 个固定列，跳过 退款|关闭|失败|取消 与 `amount<=0`，`externalId = "bill:$orderId"` 或对内容 SHA-1）；
   - 否则 → `GenericBillParser.parseCsv` 按别名模糊匹配列。

`GenericBillParser` 的设计取向是"**猜列名**"：12 组别名集合（时间/金额/支出金额/收入金额/类型/分类/子分类/账户/备注/对方/单号/是否不计收支），`findHeader` 只扫前 40 行，要求同一行同时命中时间与金额别名。JSON 侧则要靠 `findRecordArray` 递归（深度 ≤ 3）从 `records/transactions/bills/items/list/details/data` 等键里挖出记录数组。

---

## 4. 对外接口与配置项

### 4.1 AndroidManifest（唯一的系统级契约）

| 声明 | 用途 |
| --- | --- |
| `INTERNET` | 检查更新、下载 APK |
| `REQUEST_INSTALL_PACKAGES` | 应用内安装新版本 |
| `.QingZhangApp` | Application 入口 |
| `.MainActivity` | 唯一 Activity，LAUNCHER，`windowSoftInputMode=adjustResize` |
| `.notify.PayNotificationListener` | `BIND_NOTIFICATION_LISTENER_SERVICE`，需用户手动在系统设置授权 |
| `androidx.core.content.FileProvider` (`${applicationId}.fileprovider`) | 把下载的 APK 交给系统安装器 |

`allowBackup=false`，另有 `data_extraction_rules` / `backup_rules` / `file_paths` 三个 XML。

### 4.2 更新通道配置（`update/UpdateConfig.kt`）

```kotlin
const val OWNER = "RainxButterfly"; const val REPO = "LightAccounting"; const val BRANCH = "main"
manifestUrls = [jsdelivr cdn / fastly / gcore, raw.gitmirror.com, gh-proxy.com, raw.githubusercontent.com]  // 6 个，顺序回退
downloadMirrorPrefixes = [gh-proxy.com/, ghfast.top/, github.moeyy.xyz/, ghproxy.net/]                  // 4 个
```

版本信息来自仓库根 `update.json`（含 versionCode / versionName / 下载地址 / 更新说明）。**二次开发若要发布自己的版本，必须同时改这 3 个常量和 `update.json`，否则用户会收到指向原作者仓库的更新提示。**

### 4.3 本地 UI 偏好（SharedPreferences）

文件名 `qingzhang_ui`，三个键：`theme_mode`、`guide_done`、`book_id`（上次选中的账本）。本次已把这层抽成 `data/SettingsStore.kt`。

### 4.4 构建期配置

- `app/build.gradle.kts`：`resourceConfigurations += listOf("zh","en")`；release 开 `isMinifyEnabled` + `isShrinkResources`；签名从根目录 `signing.properties` 读（仓库只给 `signing.properties.example`）。
- `settings.gradle.kts`：`RepositoriesMode.FAIL_ON_PROJECT_REPOS`，仓库源在 `dependencyResolutionManagement` 集中声明。
- `gradle.properties`：`-Xmx3g`、`parallel=true`、`caching=true`、`android.useAndroidX=true`、`android.nonTransitiveRClass=true`。
- Room schema 导出到 `app/schemas/`（v1 已入库）。

---

## 5. 第三方依赖及用途

| 依赖 | 版本 | 用途 | 备注 |
| --- | --- | --- | --- |
| AGP `com.android.application` | 8.5.1 | Android 构建 | 与 Gradle 8.7 匹配 |
| `org.jetbrains.kotlin.android` | 2.0.21 | Kotlin 编译 | K2 编译器 |
| `org.jetbrains.kotlin.plugin.compose` | 2.0.21 | Compose 编译插件 | Kotlin 2.0 起必需 |
| `com.google.devtools.ksp` | 2.0.21-1.0.28 | Room 注解处理 | 替代 kapt，编译更快 |
| `androidx.core:core-ktx` | 1.13.1 | KTX 扩展 | |
| `androidx.activity:activity-compose` | 1.9.3 | `setContent` | |
| `lifecycle-runtime-compose` / `lifecycle-viewmodel-compose` | 2.8.7 | `collectAsStateWithLifecycle` / `viewModel()` | |
| `androidx.compose:compose-bom` | 2024.12.01 | Compose 版本统一 | 含 ui / ui-graphics / material3 / material-icons-extended |
| `androidx.navigation:navigation-compose` | 2.8.5 | 页面导航 | 字符串路由 |
| `androidx.room` runtime/ktx/compiler | 2.6.1 | 持久化 | compiler 走 KSP |
| `net.lingala.zip4j:zip4j` | 2.11.5 | 解压带密码的账单 ZIP | 支付宝/微信导出即 ZIP |
| `junit` | 4.13.2 | 单元测试 | 4 个测试类 20 个用例 |
| `org.json:json` | 20240303 | 测试期 JSON 实现 | Android 运行时用系统 `org.json` |

第三方依赖很克制，只有一个非 AndroidX 运行时依赖（zip4j）。**本次优化没有新增任何依赖，也没有变更任何版本**（见 `docs/OPTIMIZATION.md` 第 0 节）。

---

## 6. 耦合点、重复代码与设计缺陷

按"严重度 / 是否本次已修"分级。所有行号指向**基线**代码。

### 6.1 结构性耦合（高）

1. **`AppViewModel` 是 543 行上帝类**（基线 `ui/AppViewModel.kt`）。它同时承担：账本/账户/分类/流水的 Flow 暴露、月份切换、记账保存、导入落库、通知授权检查、主题模式读写、引导状态、更新检查/下载/安装状态机、Snackbar 消息、图表与月度汇总的纯计算。任何一处改动都要动这个文件，是二次开发最大的阻力点。
2. **`AccountAvatar` 用字符串比对枚举**（基线 `ui/components/Components.kt:115`）。签名是 `type: String`，内部 `when (type) { "ALIPAY" -> ... }`，调用方被迫写 `.type.name`。拼错字符串不会编译报错，只会静默退化成 OTHER 的紫色；新增账户类型时编译器也不会提示。
3. **UI 直接依赖全局色 getter**（基线 `ui/theme/Theme.kt` 的 11 个 `val X: Color @Composable get()`）。所有组件写 `color = Ink`，而不是 `MaterialTheme.colorScheme.onSurface`。好处是品牌感强、代码短；代价是**换肤/换色板必须改全部组件**，且无法只对某个子树覆盖配色。
4. **路由字符串散落三处**（基线 `ui/QingZhangRoot.kt` 的 NavHost、`rootRoutes` 集合、`ui/components/Components.kt` 的 `QianBottomBar` 4 个 tab）。拼错即"点了没反应"，编译期无感知。
5. **服务定位器强转**（`ui/AppViewModel.kt` 基线第 88 行 `(application as QingZhangApp).container`）。测试里无法替换仓储；一旦 Application 类改名就是运行时崩溃而非编译错误。

### 6.2 重复代码（中）

6. **`GenericBillParser` 的 CSV 与 JSON 两条路径约 80 行逐字重复**（基线 `importer/GenericBillParser.kt` 第 99-175 行 vs 212-290 行）：时间校验 → 不计收支 → 转账跳过 → 收支方向推断 → 金额取值 → 分类拼接 → 去重键生成 → 组装 `BillRow`，完全同构，只有取值 API 不同。改规则必须改两遍，极易只改一边，造成"同一份数据导出 CSV 和 JSON 导入结果不一致"。
7. **18 处 `SharingStarted.WhileSubscribed(5_000)`**（基线 `ui/AppViewModel.kt`）；**`txns` 与 `pending` 的 `TxnUi` 组装逻辑逐字重复**（159-171 vs 182-194）。
8. **多处对同一 list 反复遍历**：`summary` 用两次 `filter+sumOf`；`buildChart` 先 `groupBy` 再 `sumOf` 再排序；`buildMonths` 对 6 个月各 `filter` 两次。
9. **分类颜色魔法数**：基线 `buildChart` 里 `colorIndex = category?.colorIndex ?: 14`，14 是「其他」在 22 色盘里的下标，无名字无注释；`AppRepository.resolveCategory` 里也硬编码 `22`。

### 6.3 稳健性缺陷（中）

10. **数据库无迁移策略**（基线 `data/AppDatabase.kt`）：`version = 1` 且既无 `addMigrations` 也无 `fallbackToDestructiveMigration`。一旦有人把 version 改成 2 就**直接启动崩溃**（`IllegalStateException: A migration from 1 to 2 was required but not found`），这是二次开发最容易踩的第一颗雷。
11. **`matches()` 用前缀匹配**（基线 `GenericBillParser.kt:428`）：`value == alias || value.startsWith(alias)`。列名「时间戳备注」会被识别成时间列，「金额说明」会被识别成金额列，可能静默导入错列。
12. **`BillImporter` 的临时 ZIP 文件不清理**：解包后 `cacheDir/bill_*.zip` 留在缓存里（系统会在低存储时清，但不受控）。
13. **`ZipFile` 未显式关闭**：依赖 finalize / 进程退出。
14. **`Converters` 用 `runCatching{}.getOrDefault` 兜底**：非法枚举值静默变成默认值（如 EXPENSE），数据损坏时难以定位。

### 6.4 可读性/一致性（低）

15. `util/Format.kt` 与各屏内联的格式化逻辑并存（部分屏幕自己拼 `"$year年$month月"`）。
16. 注释与文档头齐全（每个文件都有作者/日期/协议头），但**类内缺少"为什么"级别的注释**；唯一例外是部分关键算法有中文说明。
17. `UpdateConfig` 的镜像列表写死在代码里，无法灰度或远程关闭。
18. 20 个单元测试只覆盖 importer / 分类规则 / 通知解析 / 版本比较，**仓储层（`AppRepository`）与 ViewModel 零测试**——而这正是业务规则最密集的地方（余额汇总、导入幂等、通知去重）。

---

## 7. 值得保留的设计（二次开发不要推翻）

- **金额用 Long 存分**：彻底避免浮点误差，展示层统一转换。
- **余额派生而非冗余**：见 3.2，永远不会与流水不一致。
- **导入幂等靠唯一索引**：`(bookId, externalId)` + `OnConflictStrategy.IGNORE`，重导入同一份账单永远只入一次。
- **`status` 双态隔离**：通知抓取先落 PENDING，不污染账目，用户确认后才生效——这是"自动记账"类产品的正确姿势。
- **`Commit` 事务化**：`seedIfNeeded` 与 `commitImport` 都在 `db.withTransaction` 内，失败整体回滚。
- **单 Activity + Compose + 手写服务定位器**：对这种体量的 App，比引入 Hilt/Koin 更轻，不必为了"架构正确"付出编译期和心智成本。本次优化只把"上帝类"拆开，**没有引入 DI 框架**，正是这个判断的延续。

---

## 8. 复现方式

分析全程可复核：

```bash
# 基线（未改动）
cd LightAccounting
# 交付版（已优化）
cd ../LightAccounting-dev
# 逐文件差异
git diff --no-index --no-prefix ../LightAccounting/app/src app/src
# 或直接看打包好的补丁
less docs/changes.patch
```

构建与测试命令见 `docs/BUILD-AND-RUN.md`，改动逐条说明见 `docs/OPTIMIZATION.md`，扩展点见 `docs/DEVELOPMENT.md`。
