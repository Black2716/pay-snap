# 本地运行步骤与环境依赖清单

面向"从零到能跑起来"。命令均为**本次实际执行过并成功**的版本，不是推测。

---

## 1. 环境依赖清单（实测版本）

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| 操作系统 | Windows 11 | 本次验证环境。macOS / Linux 只需替换路径分隔符 |
| JDK | **OpenJDK 21.0.2** | Gradle 8.7 支持 17–21。项目 `compileOptions` 用 17，JDK 21 编译无碍 |
| Gradle | **8.7** | 必须与 AGP 8.5.1 匹配。项目自带 wrapper 声明 `gradle-8.7-bin.zip` |
| Android SDK Platform | **android-34** | `compileSdk=34` |
| Android Build-Tools | **34.0.0** | |
| 环境变量 | `JAVA_HOME`、`ANDROID_HOME`（或 `local.properties` 里的 `sdk.dir`） | |
| 磁盘 | ≥ 3 GB | Gradle 缓存 + SDK + 构建产物 |
| 内存 | ≥ 4 GB 空闲 | `gradle.properties` 里 `-Xmx3g` |

**不需要**：Node.js、Python、Docker、Android Studio（命令行 Gradle 足够；用 Studio 打开当然更好）。

---

## 2. 三个必须做对的地方（本次踩过的坑）

### 坑 1：Gradle 发行包要手动解压

`gradlew` 首次运行会去下载 `gradle-8.7-bin.zip`。在受限网络下会出现：

```
Could not unzip ... Reason: zip END header not found
```

原因是下载被截断。做法：手动下载后**用 `tar` 解压**（不要用 `jar xf`，会缺 native 库，报 `Failed to load native library 'native-platform.dll'`）：

```bash
# 134,184,980 字节，正常文件头是 50 4B (PK)
tar -xf gradle-8.7-bin.zip -C /path/to/tools
# 得到 /path/to/tools/gradle-8.7/bin/gradle
```

### 坑 2：debug keystore 落在不可写目录

默认 debug 签名读 `%USERPROFILE%\.android\debug.keystore`，受限账户下写不了锁文件：

```
java.nio.file.AccessDeniedException: C:\Users\<user>\.android\debug.keystore.lock
```

解决：用 `keytool` 在可写目录生成一份，然后**通过注入属性**指向它（`signingConfigs` 在 `afterEvaluate` 里改已经"too late"，必须走 injected properties）：

```bash
keytool -genkeypair -v \
  -keystore /path/to/keystore/debug.keystore \
  -storepass android -keypass android \
  -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

然后在 Gradle 命令上加四个参数（见下方脚本）。

### 坑 3：Kotlin 编译守护进程连不上

```
e: java.nio.file.AccessDeniedException: ...\kotlin\daemon\kotlin-daemon-client-*.tmp
e: Daemon compilation failed: Could not connect to Kotlin compile daemon
```

加 `-Pkotlin.compiler.execution.strategy=in-process`，让 Kotlin 编译器跑在 Gradle 进程内，不再另起守护进程。

---

## 3. 一键脚本（推荐）

在项目根目录建 `build.bat`（Windows）：

```bat
@echo off
set JAVA_HOME=E:\path\to\jdk-21.0.2
set GRADLE_USER_HOME=E:\path\to\grhome
set ANDROID_HOME=E:\path\to\android-sdk
cd /d %~dp0
call E:\path\to\gradle-8.7\bin\gradle.bat ^
 -Pkotlin.compiler.execution.strategy=in-process ^
 -Pandroid.injected.signing.store.file=E:/path/to/keystore/debug.keystore ^
 -Pandroid.injected.signing.store.password=android ^
 -Pandroid.injected.signing.key.alias=androiddebugkey ^
 -Pandroid.injected.signing.key.password=android ^
 %* --console=plain
exit /b %ERRORLEVEL%
```

macOS / Linux 等价（`build.sh`）：

```bash
#!/usr/bin/env bash
set -e
export JAVA_HOME=/path/to/jdk-21.0.2
export ANDROID_HOME=/path/to/android-sdk
./gradlew \
  -Pkotlin.compiler.execution.strategy=in-process \
  -Pandroid.injected.signing.store.file=/path/to/keystore/debug.keystore \
  -Pandroid.injected.signing.store.password=android \
  -Pandroid.injected.signing.key.alias=androiddebugkey \
  -Pandroid.injected.signing.key.password=android \
  "$@"
```

> 如果你在**正常可写**的环境（自己的电脑、CI 容器）里，坑 2 和坑 3 都不会出现，`./gradlew assembleDebug` 直接就能跑。上面四个参数只是让受限环境也能产出 APK，对正常环境无副作用。

---

## 4. 标准流程（从零到跑通）

```bash
# ① 配置 SDK 路径（二选一）
echo "sdk.dir=/path/to/android-sdk" > local.properties
# 或设置环境变量 ANDROID_HOME

# ② 编译 Kotlin（最快的语法校验，约 20–40 秒）
./build.sh :app:compileDebugKotlin

# ③ 跑单元测试（56 个用例，约 40 秒；含 Robolectric 仓储测试）
./build.sh :app:testDebugUnitTest

# ④ 出 APK
./build.sh :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk（约 17 MB）

# ⑤ 装到设备
adb install -r app/build/outputs/apk/debug/app-debug.apk
# 或直接 adb install app/build/outputs/apk/debug/app-debug.apk

# ⑥ 看日志
adb logcat -s QingZhang:V AndroidRuntime:E
```

`assembleRelease` 需要在项目根目录提供 `signing.properties`（参考仓库里的 `signing.properties.example`），否则会因缺签名配置失败。

---

## 5. 首次启动会看到什么（验证跑通的标志）

1. **引导页**（`OnboardingScreen`）三屏滑动，最后一屏「开始记账」。
2. 引导结束 → 首页「明细」，顶栏显示「日常账本」，月份选择器显示当前月。
3. 数据库被自动填充种子数据：
   - 1 个账本「日常账本」
   - 4 个账户：支付宝 / 微信钱包 / 银行卡 / 现金（余额均为 0）
   - 22 个分类（15 支出 + 7 收入）
4. 底栏 5 个位置：明细 / 图表 / **+** / 资产 / 我的。
5. 点 **+** → 记账页 → 输入金额 → 选分类 → 保存 → 返回首页能看到这条记录，月度汇总与图表同步更新。

**冒烟测试清单**（按顺序点一遍，能全过就是"跑通主要功能"）：

| # | 操作 | 期望 |
| --- | --- | --- |
| 1 | 点 **+**，金额 12.5，选「餐饮」，保存 | 首页出现 −12.50，「支出」合计 +12.50 |
| 2 | 再记一笔「收入 / 工资 / 5000」 | 收入合计 5000，账户余额联动 |
| 3 | 切换到「图表」 | 环形图有 2 个扇区，近六月柱状图当前月有柱 |
| 4 | 切换到「资产」 | 对应账户余额 = 初始 + 收入 − 支出 |
| 5 | 进「我的 → 账本管理」新建账本并切换 | 首页流水清空，切回原账本数据仍在 |
| 6 | 进「我的 → 分类管理」新增一个支出分类 | 记账页的分类网格出现新分类 |
| 7 | 记一笔转账（账户 A → 账户 B） | A 减、B 加，总额不变，不出现在分类占比里 |
| 8 | 进「我的 → 导入账单」选一个支付宝 CSV | 进入预览页显示条数与金额合计，提交后首页有新记录 |
| 9 | 同一文件再导入一次 | 提示全部重复（`imported=0, duplicates=N`），不产生重复流水 |
| 10 | 「我的 → 主题」切深色 | 全局变色，重启后仍是深色 |
| 11 | 「我的 → 使用引导」 | 重新显示引导页 |
| 12 | 「我的 → 更新日志」 | 显示内置版本记录，与当前 versionName 对应 |

第 9 条是**幂等性**验证，最容易漏，但它是本项目最重要的设计约束之一。

---

## 6. 通知抓取（可选功能）的额外步骤

通知监听需要系统授权，**不是装完就有**：

1. 设置 → 应用 → 特殊权限 → 通知使用权 → 找到「轻账」→ 允许。
2. 或在 App 内「我的 → 通知自动记账」点击跳转。
3. 授权后用微信/支付宝真实支付一笔（或让朋友转 0.01 元），App 收件箱（首页右上角图标）应出现一条待确认记录。
4. 确认后进入账目；不确认则一直不进余额——这是 `status = PENDING` 的语义。

调试要点：通知解析的入口是 `notify/PayNotificationListener.onNotificationPosted`，断点打在这里，或 `adb logcat` 看服务是否被系统回调。

---

## 7. 构建耗时参考（本次实测）

| 场景 | 耗时 |
| --- | --- |
| 冷启动首次 configure | 60–90 秒（需下载依赖） |
| `:app:compileDebugKotlin` 增量 | 37 秒 |
| `:app:testDebugUnitTest` | 10 秒 |
| `:app:assembleDebug`（编译已完成） | 9 秒 |
| 全量 clean build | 3–5 分钟 |

依赖下载慢时可在 `settings.gradle.kts` 里把仓库顺序换成国内镜像（本次用 `init-mirror.gradle` 注入阿里云镜像实现，**不修改项目文件**）：

```groovy
// init-mirror.gradle —— 只在本地构建时通过 --init-script 挂载
settingsEvaluated { settings ->
    def add = { h ->
        h.clear()
        h.maven { url 'https://maven.aliyun.com/repository/google' }
        h.maven { url 'https://maven.aliyun.com/repository/public' }
        h.maven { url 'https://maven.aliyun.com/repository/central' }
        h.maven { url 'https://maven.aliyun.com/repository/gradle-plugin' }
        h.google(); h.mavenCentral(); h.gradlePluginPortal()
    }
    add(settings.pluginManagement.repositories)
    add(settings.dependencyResolutionManagement.repositories)
}
```

---

## 8. 常见问题

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `zip END header not found` | Gradle 发行包下载不完整 | 手动下载 + `tar -xf`，见坑 1 |
| `Failed to load native library 'native-platform.dll'` | 用 `jar` 解压了 Gradle 包 | 改用 `tar` 重新解压 |
| `validateSigningDebug FAILED` / `AccessDeniedException ... debug.keystore.lock` | 默认 keystore 目录不可写 | 见坑 2，注入四个 signing 参数 |
| `Could not connect to Kotlin compile daemon` | 守护进程临时目录不可写 | 加 `-Pkotlin.compiler.execution.strategy=in-process` |
| `SDK location not found` | 没配 `local.properties` / `ANDROID_HOME` | 二选一补上 |
| `Failed to find package 'platforms;android-34'` | 老版 `sdkmanager` 只认旧 XML | 手动下载 `platform-34-*.zip` 解到 `platforms/android-34` |
| KSP 报 `room.schemaLocation` 不存在 | 首次构建 | `mkdir -p app/schemas` 后重跑 |
| 改完 schema 后启动崩溃 `A migration from 1 to 2 was required` | 忘了登记迁移 | 见 `docs/DEVELOPMENT.md` §5 |
| `Couldn't create lock file ...\.robolectric-download-lock` | 测试 JVM 的 `user.home` 不可写 | 已由 `build.gradle.kts` 的 `systemProperty("user.home", ...)` 指向工程内目录，无需处理 |
| `Failed to fetch maven artifact org.robolectric:android-all-instrumented` | 拉不到 Robolectric 的 Android 运行时 | 默认走阿里云镜像；完全离线时加 `-ProbolectricOfflineDir=<含 android-all-instrumented-*.jar 的目录>` |
| `Cannot extract SQLite library ... sqlite4java.dll (拒绝访问)` | Robolectric 默认 LEGACY SQLite 要解压并加载原生库 | 测试类上已加 `@SQLiteMode(SQLiteMode.Mode.NATIVE)`，走 Android 运行时实现，不解压原生库 |

---

## 9. 目录约定

```
LightAccounting/          原始基线（未做任何修改，用于对照与 diff）
LightAccounting-dev/      本次交付版（已优化，可继续开发）
├── app/src/main/java/    源码
├── app/src/test/java/    单元测试
├── app/schemas/          Room schema 导出（改表结构会自动新增 json，务必提交）
├── docs/                 本次交付的四份文档 + changes.patch
├── local.properties      SDK 路径（.gitignore 里，不入库）
└── build.bat / build.sh  本地构建脚本（可选）
```

两份代码并存的价值：任何时候都能 `git diff --no-index LightAccounting/app/src LightAccounting-dev/app/src` 复核每一处改动。
