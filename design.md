# LocationInfo 设计文档

> **项目定位**：面向 Android 15（API 35）及以上系统的轻量级、现代化定位与无线环境测试工具，用于实时读取、对比并检视 **GNSS / 定位源（Android Framework 与 GMS）**、**Wi-Fi** 与 **蜂窝基站（Cell）** 信息。  
> **开源协议**：Mozilla Public License 2.0（MPL-2.0）  
> **文档版本**：v1.1

---

## 一、基本约定

### 1.1 设计原则
1. **现代原生优先（API 35+ Only）**：仅面向 Android 15 及以上版本，不背负旧版本兼容分支（零 `Build.VERSION.SDK_INT < 35` 冗余代码），全面采用 Android 12–15 现代回调与异步 API。
2. **极简优雅（Zero Bloat）**：单 Gradle 模块、无注解处理器/KSP 依赖、无重型第三方框架；用 Kotlin 协程冷流（`callbackFlow`）统一封装所有系统监听器，天然实现按需启停与防泄漏。
3. **纯净单向数据流（UDF）**：状态向下流动，事件向上传递；UI 层仅渲染不可变状态快照（`StateFlow`），不包含任何 Android 系统服务调用逻辑。
4. **聚焦核心（Focused Scope）**：优先保证实时采集的准确性、完整性与可读性；暂不引入后台录制、离线回放、Canvas 复杂绘图、导出工具等非核心模块，但通过清晰的接口抽象预留自然扩展点。
5. **真机安全调试与人工协同（Safe Device Testing）**：主力测试真机为临时 Root 设备，调试与验证过程必须严格谨慎，严禁执行重启（如 `adb reboot`）、修改系统分区/系统级配置或任何高危操作，所有调试行为仅专注于本 App 本身的安装、运行、界面与日志验证；此外，OriginOS 对系统权限弹窗、USB 安装确认框、系统设置页等受保护界面会拦截模拟点击，并默认拦截 `am instrument` 的后台测试 Activity 启动，凡调试中弹出受保护弹窗或需要变更系统设置时，必须在 Agent 界面立即明确提醒用户手动操作，真机回归验证以 `android layout`、`android screen`、`dumpsys` 与 `logcat` 为主。

### 1.2 现代 API 强制约定（禁止废弃 API）

| 领域 | 禁止使用的旧 API | 强制使用的 API 35+ 现代替代 |
| :--- | :--- | :--- |
| **定位请求** | `LocationManager.requestLocationUpdates(provider, minTime, minDist, listener)` | `LocationRequest.Builder` + `requestLocationUpdates(provider, request, executor, listener)` |
| **模拟位置标记** | `Location.isFromMockProvider()` | `Location.isMock` |
| **GNSS 监听** | 带 `Handler` 参数的重载 | 带 `Executor` 参数的 `registerGnssStatusCallback` / `addNmeaListener` / `registerGnssMeasurementsCallback` |
| **当前 Wi-Fi** | `WifiManager.connectionInfo` | `ConnectivityManager.registerNetworkCallback` + `FLAG_INCLUDE_LOCATION_INFO` → `NetworkCapabilities.transportInfo as? WifiInfo` |
| **Wi-Fi 扫描** | 静态/动态 `BroadcastReceiver(SCAN_RESULTS_AVAILABLE_ACTION)` | `WifiManager.registerScanResultsCallback(executor, callback)` + `ScanResult.wifiSsid`（替代废弃 `SSID`） |
| **基站监听** | `PhoneStateListener` / 仅同步读取 `allCellInfo` | `TelephonyCallback`（`CellInfoListener` / `ServiceStateListener` / `DisplayInfoListener`）+ `requestCellInfoUpdate(executor, callback)` |

### 1.3 代码与工程规范
- **语言与格式**：100% Kotlin，遵循官方代码风格（`kotlin.code.style=official`，4 空格缩进）。
- **不可变建模**：领域模型与 UI 状态统一使用 `data class`、`sealed interface`、`@Immutable`（或不可变集合快照），严禁在 `StateFlow` 中直接暴露平台可变对象（如 `Location`、`ScanResult`、`CellInfo`、`GnssStatus`）。
- **协程与线程**：系统回调统一运行于主线程或专用轻量化 `Executor`（如 `Dispatchers.Default.asExecutor()`），重映射与排序在 `Dispatchers.Default` 完成，严禁阻塞主线程。
- **命名约定**：
  - 数据源：`*DataSource`（接口）+ `Android*DataSource` / `Gms*DataSource`（实现）
  - 仓库：`*Repository`（接口）+ `Default*Repository`（实现）
  - 界面：`*Route`（连接 ViewModel 与状态收集）+ `*Screen`（无状态可预览 Composable）
  - 导航键：`*Key`（实现 `AppNavKey : NavKey` 并标注 `@Serializable`）
- **Git 提交规范**：遵循 Conventional Commits（`feat:`、`fix:`、`refactor:`、`docs:`、`test:`、`chore:`），保持原子化提交；严禁提交 `local.properties`、构建产物与个人密钥。
- **文档维护约定**：设计文档始终只保留最新修正后的版本内容，直接原地更新，不保留旧版方案、历史变更日志或废弃对比说明，避免冗余无效信息。
- **开源协议合规**：项目根目录保留官方 [LICENSE](./LICENSE)（MPL-2.0）；采用文件级弱 Copyleft 策略——对本项目已有源文件的修改需继续按 MPL-2.0 开源，同时依据 Larger Work 条款天然兼容并合法链接闭源 Google Play Services 客户端 SDK（`play-services-location`）。

---

## 二、开发目标

### 2.1 核心目标（In Scope）
1. **双源定位与全维度 GNSS 检视**：
   - 同时接入 **Android Framework `LocationManager`**（GPS / Network / Fused / Passive 多 Provider）与 **Google Play Services `FusedLocationProviderClient`**，直观对比两者的经纬度、精度、海拔（椭球高与 MSL 海拔）、速度、航向、时间戳及 `isMock` 标记。
   - 在无 GMS 或 GMS 不可用的设备上优雅降级，明确展示不可用原因而不影响 Framework 采集。
   - 完整采集并展示 **卫星状态（`GnssStatus`）**、**NMEA 原始语句流（`OnNmeaMessageListener`）** 以及 **GNSS 原始观测值（`GnssMeasurementsEvent`）**。
2. **Wi-Fi 连接与周边扫描检视**：
   - 实时展示当前已连接 Wi-Fi 的完整参数（SSID、BSSID、RSSI、频段/信道、Wi-Fi 标准含 Wi-Fi 6/7、上下行链路速率、安全协议、Wi-Fi 7 MLO 链路信息）。
   - 实时接收并展示周边扫描 AP 列表（SSID、BSSID、RSSI、频率/信道宽度、标准、能力集、802.11mc/az 测距支持），支持手动触发扫描并反馈系统限流状态。
3. **蜂窝基站（多 SIM）全制式检视**：
   - 支持双卡/多 SIM 卡槽切换与并行展示（基于 `SubscriptionManager` + `createForSubscriptionId`）。
   - 实时展示注册服务小区（Primary/Secondary Serving）与邻区（Neighbor）列表，覆盖 **5G NR**、**4G LTE**、**3G WCDMA**、**2G GSM** 等制式标识（MCC/MNC、TAC/LAC、NCI/CI/CID、PCI/PSC、NRARFCN/EARFCN、频段、RSRP/RSRQ/SINR/RSSI 等），支持主动触发 `requestCellInfoUpdate` 刷新。
4. **统一的概览与权限引导**：
   - 启动即呈现简洁的四栏底部导航（**概览 / GNSS / Wi-Fi / 基站**），概览页汇聚三大维度核心快照与权限/硬件开关状态，支持一键申请所需运行时权限。

### 2.2 明确非目标（Out of Scope，当前阶段）
- 不实现后台定位（不申请 `ACCESS_BACKGROUND_LOCATION`）与前台服务持续录制/历史回放。
- 不实现快照导出/文件分享或数据库持久化存储。
- 不实现自定义 Canvas 卫星天空图（SkyPlot）与实时波形图表。
- 不实现自动化异常诊断告警或模拟位置注入功能（本应用仅作为纯观测与测试端）。

---

## 三、项目环境配置

### 3.1 构建与工具链配置

| 配置项 | 当前版本 / 参数 | 说明 |
| :--- | :--- | :--- |
| **项目根目录** | `D:/Documents/Program/Android/LocationInfo` | Git 仓库：`L0kayata/LocationInfo`（`master`） |
| **Application ID / Namespace** | `com.l0kayata.locationinfo` | 包名与资源命名空间一致 |
| **Min SDK** | `35`（Android 15） | 仅支持 Android 15+ |
| **Compile SDK** | `36`（Android 16） | 复用本地已安装的 `platforms/android-36` |
| **Target SDK** | `35`（Android 15） | 严格对齐 Android 15 运行时行为 |
| **Gradle** | `9.1.0` | 开启 Build Cache 与 Configuration Cache |
| **Android Gradle Plugin (AGP)** | `9.0.1` | 现代内置 Kotlin/Compose 集成 |
| **Kotlin** | `2.3.20` | 配合 Compose Compiler & Serialization 插件 |
| **构建 JDK 与字节码目标** | 构建环境跟随本机 / Studio JDK（推荐 JDK 21+）；字节码目标 `JVM_17` | 使用 `compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }` 与 `compileOptions`（Java 17），避免 `jvmToolchain(17)` 强制下载旧版 JDK，同时精准对齐 Android 15 ART 原生能力 |
| **Compose BOM** | `2026.03.01` | 统一管理 Compose UI / Material 3 版本 |

### 3.2 本地调试与验证环境
- **主力真机**：iQOO Z10x（`V2445A` / OriginOS 5 / Android 15 API 35 / `arm64-v8a` / `1080×2408` `480 dpi`；临时 Root 设备，调试严禁重启等系统级高危操作）
- **本地模拟器**：Android Studio AVD `Medium_Phone_API_37.0`（`google_apis_playstore` / `x86_64` / `1080×2400` `420 dpi`；若 Windows Hyper-V 保留端口段覆盖默认 `5554–5584`，启动时使用 `-ports 5620,5621` 避让）
- **本地 SDK**：`D:\Software\Android\Sdk`（`android-36`、`android-37.0`、`build-tools 36.0.0`、`platform-tools 37.0.3`）
- **辅助工具**：Android Studio Rabbit 2（`2026.2.2 Patch 1`）与 Android CLI（`android build` / `android run` / `android layout` / `android screen` / `android preview`）

### 3.3 最小权限清单（`AndroidManifest.xml`）

```xml
<!-- 定位、GNSS、Wi-Fi BSSID/扫描与基站信息核心权限 -->
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />

<!-- Wi-Fi 状态读取、扫描触发与 ConnectivityManager 传输信息 -->
<uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />
<uses-permission android:name="android.permission.CHANGE_WIFI_STATE" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

<!-- 多 SIM 卡槽信息与 TelephonyCallback 蜂窝网络状态 -->
<uses-permission android:name="android.permission.READ_PHONE_STATE" />
```

---

## 四、技术选型

| 层次 | 技术方案 | 选型理由 |
| :--- | :--- | :--- |
| **UI 框架** | Jetpack Compose + Material 3（动态取色可选 + Edge-to-Edge） | 声明式 UI 天然契合高频刷新的实时指标展示；`LazyColumn` 配合稳定 `key` 可高效渲染卫星/AP/基站列表 |
| **导航框架** | **AndroidX Navigation 3**（`navigation3-runtime` + `navigation3-ui` + `lifecycle-viewmodel-navigation3`） | 模板已内置最新类型安全导航方案；通过 `@Serializable NavKey` 管理回退栈，顶层 4-Tab 切换与二级详情页解耦清晰 |
| **异步与响应式** | Kotlin Coroutines + `callbackFlow` + `StateFlow` | 将所有基于回调的系统 API 统一收敛为冷流，借助 `SharingStarted.WhileSubscribed(5_000)` 与 `collectAsStateWithLifecycle()` 实现零泄漏自动启停 |
| **依赖注入（DI）** | **手动 `AppContainer`**（无第三方 DI 框架） | 单模块测试工具体量精干；零 KSP/反射成本、编译速度最快、依赖图完全显式可追踪，单测替换极其直接 |
| **原生定位 / GNSS** | `android.location.LocationManager`（API 35+） | 直接获取多 Provider 位置、`GnssStatus`、NMEA 与 Raw Measurements，无封装黑盒 |
| **GMS 定位对比** | `com.google.android.gms:play-services-location` | 官方 `FusedLocationProviderClient`，与原生 `LocationManager` 并行采集对比；经 `GoogleApiAvailability` 校验后按需激活 |
| **Wi-Fi 采集** | `ConnectivityManager` + `WifiManager`（API 35+） | 现代无废弃 API 路径，支持 Wi-Fi 7 / MLO 与免广播回调扫描 |
| **基站采集** | `TelephonyManager` + `SubscriptionManager`（API 35+） | 现代 `TelephonyCallback` + 异步 `requestCellInfoUpdate`，原生支持多 SIM 与 5G NR |
| **图标与视觉** | 自定义精简 Material Symbols Vector Drawable | 零额外图标库依赖，避免引入 `material-icons-extended` 增大 APK 体积与编译耗时 |

### 依赖清单（`gradle/libs.versions.toml`）
在核心 Jetpack（Compose BOM、Material 3、Lifecycle、Navigation 3、Kotlin Serialization）与测试框架（JUnit 4、`kotlinx-coroutines-test`、AndroidX Compose UI Test）之上，仅额外引入：
- `com.google.android.gms:play-services-location`（GMS `FusedLocationProviderClient` 与 `GoogleApiAvailability`）

---

## 五、基本架构

### 5.1 架构分层总览

采用 **单模块（`:app`）+ Clean-Lite 分层（`core` / `data` / `feature`）+ UDF 单向数据流** 架构。刻意省略冗余的 `UseCase` 空转发层，仅在多数据源组合（如概览聚合）时通过轻量化 Repository 组合流实现。

```mermaid
flowchart TB
    subgraph UI["UI Layer (Jetpack Compose + Navigation 3)"]
        Shell["AppShell (BottomBar 4 Tabs + NavDisplay)"]
        OverviewUI["OverviewRoute / Screen"]
        GnssUI["GnssRoute / Detail Routes\n(NMEA / Raw / Satellite)"]
        WifiUI["WifiRoute / ApDetail"]
        CellUI["CellRoute / CellDetail"]
    end

    subgraph VM["State Holders (ViewModel + StateFlow)"]
        OverviewVM["OverviewViewModel"]
        GnssVM["GnssViewModel"]
        WifiVM["WifiViewModel"]
        CellVM["CellViewModel"]
    end

    subgraph Repo["Data Layer - Repositories (Mapping + Sharing)"]
        PermRepo["PermissionRepository"]
        GnssRepo["GnssRepository"]
        WifiRepo["WifiRepository"]
        CellRepo["CellRepository"]
    end

    subgraph Source["Data Layer - System DataSources (callbackFlow)"]
        LocSrc["AndroidLocationDataSource\n(LocationManager / GnssStatus / NMEA / Raw)"]
        GmsSrc["GmsLocationDataSource\n(FusedLocationProviderClient)"]
        WifiSrc["AndroidWifiDataSource\n(ConnectivityManager + WifiManager)"]
        CellSrc["AndroidCellDataSource\n(TelephonyManager + SubscriptionManager)"]
    end

    DI["AppContainer (Manual DI in Application)"]

    Shell --> OverviewUI & GnssUI & WifiUI & CellUI
    OverviewUI --> OverviewVM
    GnssUI --> GnssVM
    WifiUI --> WifiVM
    CellUI --> CellVM

    OverviewVM --> PermRepo & GnssRepo & WifiRepo & CellRepo
    GnssVM --> GnssRepo
    WifiVM --> WifiRepo
    CellVM --> CellRepo

    GnssRepo --> LocSrc & GmsSrc
    WifiRepo --> WifiSrc
    CellRepo --> CellSrc

    DI -. injects .-> Repo & VM
```

### 5.2 响应式生命周期与节流策略

```mermaid
sequenceDiagram
    participant UI as Compose Screen (STARTED)
    participant VM as ViewModel (StateFlow)
    participant Repo as Repository (Shared Flow)
    participant Src as DataSource (callbackFlow)
    participant Sys as Android System Service

    UI->>VM: collectAsStateWithLifecycle()
    VM->>Repo: stateIn(WhileSubscribed(5_000))
    Repo->>Src: collect()
    Src->>Sys: registerCallback(executor, cb)
    loop 实时更新
        Sys-->>Src: onUpdate(raw)
        Src-->>Repo: trySend(domainModel)
        Repo-->>VM: emit(UiState)
        VM-->>UI: Recompose (仅局部变更项)
    end
    Note over UI,Sys: 应用退至后台或切换离开超过 5 秒
    UI--xVM: Stop collecting (ON_STOP)
    VM--xRepo: Timeout 5s cancel
    Repo--xSrc: Cancel flow
    Src->>Sys: awaitClose { unregisterCallback(cb) }
```

- **高频流节流保护**：
  - `GnssMeasurementsEvent` 与 `NMEA` 可能以每秒数十条频率回调：`GnssMeasurementsEvent` 在 `GnssRepository` 层采用首帧即时发射 + `250ms` 合并限频（`conflate`），`NMEA` 原始冷流在 `NmeaStreamViewModel` 层维护按页面生命周期自动释放的 200 条固定容量环形缓冲并按 `250ms` 合并刷新 UI，避免 Compose 过度重组。
  - `GnssStatus`、`Location`、`WifiInfo`、`CellInfo` 均按最新状态覆盖（`conflate()`），始终保证 UI 渲染最新值。
- **防级联超时与按需释放**：
  - `ViewModel` 统一使用 `SharingStarted.WhileSubscribed(5_000)`；`Repository` 底层共享流（含 `DefaultPermissionRepository`、`DefaultGnssRepository`、`DefaultWifiRepository`、`DefaultCellRepository`）采用短窗口（`WhileSubscribed(1_000)`）承接 Tab 瞬时切换，派生摘要流使用 `WhileSubscribed(0)`，避免多层 `5s` 叠加导致退后台释放延迟。
- **GNSS 引擎共享保活（真机验证结论）**：
  - Android 15 实机上 `GnssStatus.Callback` 与 `OnNmeaMessageListener` 属于被动监听器，自身不会拉起或维持 GNSS 硬件运行；若在进入 `SatelliteDetailScreen` 或 `NmeaStreamScreen` 后上游 `FRAMEWORK_GPS` 超时释放，卫星状态与 NMEA 流将在约 6 秒后中断（而 `GnssMeasurementsEvent` 可独立维持硬件采集）。
  - 因此 `DefaultGnssRepository` 维护单一共享的内部 `gpsEngineFlow`（`WhileSubscribed(0, replayExpirationMillis = 0)`），由 `FRAMEWORK_GPS`、`gnssStatus` 与 `observeNmeaStream()` 共同复用同一条 `LocationManager.GPS_PROVIDER` 注册：既保证进入二级详情页后持续实时更新、不重复注册 GPS 监听，又保证点击暂停或退后台后立即彻底释放硬件。
- **采集总开关与局部开关**：
  - 每个模块支持 **暂停 / 恢复（Pause / Resume）** 开关：暂停时通过 `flatMapLatest` 立即取消上游 `callbackFlow`，真正释放底层传感器/回调，而非仅冻结界面显示。

### 5.3 手动依赖注入（`AppContainer`）

在 `LocationInfoApplication` 中初始化唯一 `AppContainer`：

```kotlin
interface AppContainer {
    val permissionRepository: PermissionRepository
    val gnssRepository: GnssRepository
    val wifiRepository: WifiRepository
    val cellRepository: CellRepository
}
```

ViewModel 通过轻量 `viewModelFactory` + `LocalAppContainer`（`CompositionLocalProvider`）获取依赖，既保持 Composable Preview 无侵入，又保证所有 ViewModel 在单元测试中可通过构造函数直接传入 Fake Repository。

### 5.4 目录与包结构组织

```text
app/src/main/kotlin/com/l0kayata/locationinfo/
├── LocationInfoApplication.kt          # 持有 AppContainer 实例
├── MainActivity.kt                     # Edge-to-Edge 入口 + LocalAppContainer 注入
├── di/
│   └── AppContainer.kt                 # 手动 DI 容器接口与默认实现
├── navigation/
│   ├── TopLevelDestination.kt          # 4 个底部导航 Tab 定义（Overview / Gnss / Wifi / Cell）
│   ├── NavKeys.kt                      # Navigation 3 @Serializable NavKey（含二级详情路由）
│   └── AppNavHost.kt                   # Scaffold + NavigationBar + NavDisplay
├── core/
│   ├── model/                          # 跨模块共享基础值对象（PermissionState / SignalLevel 等）
│   ├── permission/                     # 权限状态检查与硬件开关（GPS/Wi-Fi）状态流
│   └── ui/                             # 通用 Material 3 组件（InfoCard / KeyValueRow / StatusBadge / EmptyPermissionView）
├── data/
│   ├── model/
│   │   ├── GnssModels.kt               # LocationSnapshot / SatelliteSignalInfo / NmeaRecord / RawMeasurementSnapshot
│   │   ├── GnssMappers.kt              # 纯 Kotlin 频段解析、防碰撞 signalKey 生成、NMEA 解析与格式化
│   │   ├── WifiModels.kt               # ConnectedWifiInfo / WifiApInfo / WifiScanState / WifiMloLinkInfo
│   │   ├── WifiMappers.kt              # 纯 Kotlin 频段/信道换算、WifiSsid 解码、BSSID 归一化与去重
│   │   ├── CellModels.kt               # SimSlotInfo / CellTowerInfo (sealed: Nr/Lte/Wcdma/Gsm/Other)
│   │   └── CellMappers.kt              # 纯 Kotlin 哨兵值清洗、防碰撞 cellKey、服务/邻区划分与格式化
│   ├── source/
│   │   ├── AndroidLocationDataSource.kt
│   │   ├── GmsLocationDataSource.kt
│   │   ├── AndroidWifiDataSource.kt
│   │   └── AndroidCellDataSource.kt
│   └── repository/
│       ├── GnssRepository.kt
│       ├── WifiRepository.kt
│       └── CellRepository.kt
├── feature/
│   ├── overview/                       # 概览 Tab（权限、硬件开关、三模块实时摘要）
│   ├── gnss/                           # GNSS Tab + NMEA 流页 + 原始观测值页 + 卫星详情页
│   ├── wifi/                           # Wi-Fi Tab + 单 AP 详情页
│   └── cell/                           # 基站 Tab + 单基站详情页
└── ui/theme/                           # Material 3 浅/深色配色、等宽数字排版样式与主题入口
```

---

## 六、模块设计

### 6.1 导航与主框架模块（`navigation`）

采用 **顶层 4-Tab 独立栈（或主栈 + Tab 状态）+ Navigation 3 二级详情路由**：

| 导航层级 | NavKey 定义 | 目标页面 | 说明 |
| :--- | :--- | :--- | :--- |
| **顶层 Tab 1** | `OverviewKey` | 概览页 | 权限状态、系统开关、定位/Wi-Fi/基站核心摘要 |
| **顶层 Tab 2** | `GnssKey` | GNSS 主页 | Framework vs GMS 定位对比 + 卫星列表 + 硬件能力 |
| **顶层 Tab 3** | `WifiKey` | Wi-Fi 主页 | 当前连接网络 + 周边 AP 扫描列表 |
| **顶层 Tab 4** | `CellKey` | 基站主页 | SIM 槽位选择 + 服务小区与邻区列表 |
| **二级详情** | `NmeaStreamKey` | NMEA 实时流 | 支持按句型（GGA/RMC/GSA/GSV）筛选、暂停与清空 |
| **二级详情** | `GnssRawKey` | 原始观测值页 | `GnssClock` 与每颗卫星的 `GnssMeasurement` 完整字段 |
| **二级详情** | `SatelliteDetailKey(constellation, svid)` | 单颗物理卫星聚合详情 | 上方展示该物理卫星共用信息（星座、SVID、仰角、方位角、星历/历书），下方聚合展示当前追踪到的所有载波频点信号（如 L1/L5 各自的 CN0、基带 CN0、载频 Hz、Used in Fix） |
| **二级详情** | `WifiApDetailKey(bssid)` | 单个 AP 详情 | 完整频宽、中心频点、Capability、MLO 与测距能力 |
| **二级详情** | `CellDetailKey(subId, cellKey)` | 单个基站详情 | 完整小区标识、频段、多维信号指标与时间同步参数；若目标小区切出当前列表，展示友好空态/最后快照提示 |

- **优雅交互**：仅在 4 个顶层 Tab 页面显示底部 `NavigationBar`；进入二级详情页时自动隐藏底栏并展示带返回键的 `TopAppBar`，支持 Android 15 预测性返回手势（Predictive Back）。

### 6.2 权限与系统环境模块（`core/permission`）

- 统一管理全部运行时权限（`ACCESS_FINE_LOCATION`、`ACCESS_COARSE_LOCATION`、`READ_PHONE_STATE`）以及硬件开关状态（系统位置服务总开关 `LocationManager.isLocationEnabled`、Wi-Fi 开关 `WifiManager.isWifiEnabled`）。
- **全局一次性申请**：不分模块拆分请求流程，通过单次 `RequestMultiplePermissions` 一键申请全部未授予的运行时权限（遵循 Android 12+ 规则：申请或升级 `ACCESS_FINE_LOCATION` 时同时携带 `ACCESS_COARSE_LOCATION`）；缺失权限时使用全局统一的 **内联权限引导条/卡片** 提示原因、一键授权及永久拒绝后跳转系统应用设置页的快捷入口（永久拒绝判定仅检查尚未授予的核心权限 `ACCESS_FINE_LOCATION` / `READ_PHONE_STATE`，避免仅授予大致位置时误判）。
- **精确位置校验与部分授权守卫**：定位/GNSS/Wi-Fi 扫描与基站采集严格校验 `ACCESS_FINE_LOCATION`（仅授予大致位置时引导升级为精确位置）；用户若仅部分授权（如授予位置但拒绝 `READ_PHONE_STATE`），各 `DataSource` 订阅前自行守卫所需权限，未受影响的模块正常运行、缺权模块优雅降级，杜绝 `SecurityException`。
- **实时与生命周期同步**：每次 `ON_RESUME` 自动重新校验权限与系统开关，并在前台活跃期间通过 `callbackFlow` + `Context.RECEIVER_NOT_EXPORTED` 监听 `LocationManager.MODE_CHANGED_ACTION` 与 `WifiManager.WIFI_STATE_CHANGED_ACTION`，实现开关切换即时响应且退后台自动解绑；同时通过 `android:dataExtractionRules` 排除本地权限申请记录（`location_info_permissions.xml`），防止换机迁移后将首次安装误判为永久拒绝。

### 6.3 概览模块（`feature/overview`）

作为应用默认首屏，提供一屏掌握全局的仪表盘视图：
- **状态条**：权限完整性、系统位置开关、Wi-Fi 开关、GMS 可用状态。
- **GNSS 摘要卡**：Framework GPS 与 GMS Fused 最新经纬度、水平精度、位置偏差距离（米，使用 `Location.distanceBetween` 计算）、已用/可见物理卫星数（按 `(constellation, svid)` 去重）及追踪信号总数。
- **Wi-Fi 摘要卡**：当前已连接 SSID / BSSID / RSSI / Wi-Fi 标准，以及周边扫描到的 AP 总数。
- **基站摘要卡**：各激活 SIM 卡运营商、网络制式（5G NR / 4G LTE 等）、主服务小区 ID（NCI/CI）与 RSRP。
- 点击任意摘要卡可直接切换至对应底部 Tab 查看完整详情。

### 6.4 GNSS 与定位模块（`feature/gnss`）

#### 核心数据模型
```kotlin
enum class LocationSourceType {
    FRAMEWORK_GPS,
    FRAMEWORK_NETWORK,
    FRAMEWORK_FUSED,
    FRAMEWORK_PASSIVE,
    GMS_FUSED,
}

sealed interface ProviderState {
    data object Idle : ProviderState
    data object Searching : ProviderState
    data class Active(val location: LocationSnapshot) : ProviderState
    data class Unavailable(val reason: String) : ProviderState
}

data class LocationSnapshot(
    val source: LocationSourceType,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double?,
    val mslAltitudeMeters: Double?,
    val accuracyMeters: Float?,
    val verticalAccuracyMeters: Float?,
    val speedMps: Float?,
    val bearingDegrees: Float?,
    val timeMillis: Long,
    val elapsedRealtimeNanos: Long,
    val isMock: Boolean,
    val extrasSummary: Map<String, String>,
)
```

#### 功能设计
1. **多源定位对比区**：
   - 支持勾选启用/停用不同数据源（默认启用 `FRAMEWORK_GPS`、`FRAMEWORK_FUSED` 与 `GMS_FUSED`，可选展开 `FRAMEWORK_NETWORK`、`FRAMEWORK_PASSIVE`）。
   - 并排或卡片式展示各源坐标、精度、`isMock` 徽标、更新时间，并计算 Framework GPS 与 GMS Fused 的实时平面距离差。
   - 当设备缺少 GMS 或服务版本异常时，`GMS_FUSED` 清晰呈现 `Unavailable(reason)` 状态。
2. **GNSS 硬件能力与状态栏**：
   - 读取 `GnssCapabilities`、`gnssHardwareModelName`、`gnssYearOfHardware` 与 TTFF（首次定位时间）。
3. **卫星信号列表（`GnssStatus`）**：
   - `GnssStatus` 按载波信号维度建模为 `SatelliteSignalInfo`（同一物理卫星在双频/多频下分别呈现对应频点行，如 GPS L1/L5、北斗 B1I/B1C/B2a）。
   - `LazyColumn` 使用在映射层生成的防碰撞唯一 `signalKey`（`constellation + svid + carrierFrequencyKhz + occurrenceIndex`，`hasCarrierFrequencyHz == false` 时频点为 `null`，同帧重复项按顺序附加 `occurrenceIndex`），杜绝双频及异常 HAL 下的重复 key 崩溃。
   - 顶部统计明确区分 **已用/可见物理卫星数**（按 `(constellation, svid)` 去重）与 **追踪信号总数**（原始 `GnssStatus` 条目数）。
   - 支持按星座（GPS / BDS / GLONASS / Galileo / QZSS / NavIC / SBAS）筛选、按 `cn0DbHz` 或 `usedInFix` 排序；展示星座徽标、SVID、载频频段、CN0、仰角/方位角、入算状态（Used in Fix）。
   - 点击任意信号行跳转至 `SatelliteDetailKey(constellation, svid)`，聚合查看该物理卫星的全部频点信号对比与共用星历/历书信息。
4. **二级详情入口**：
   - **NMEA 实时流**：独立页面订阅 `OnNmeaMessageListener`（按需订阅，未打开页面时不消耗性能），支持句型过滤与暂停浏览。
   - **GNSS Raw Measurements**：独立页面订阅 `GnssMeasurementsEvent`（按需订阅），展示 `GnssClock` 与原始观测卫星指标。

### 6.5 Wi-Fi 模块（`feature/wifi`）

#### 核心数据模型
```kotlin
data class ConnectedWifiInfo(
    val ssid: String?,
    val bssid: String?,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int?,
    val bandLabel: String,          // 2.4 GHz / 5 GHz / 6 GHz
    val wifiStandardLabel: String,  // Wi-Fi 4 / 5 / 6 / 7
    val linkSpeedMbps: Int,
    val txLinkSpeedMbps: Int,
    val rxLinkSpeedMbps: Int,
    val securityTypeLabel: String,
    val mldMacAddress: String?,     // Wi-Fi 7 MLO
    val affiliatedLinkCount: Int,
)

data class WifiApInfo(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int?,
    val channelWidthLabel: String,
    val wifiStandardLabel: String,
    val capabilities: String,
    val timestampMicros: Long,
    val supports80211mc: Boolean,
    val supports80211az: Boolean,
    val mldMacAddress: String?,
)
```

#### 功能设计
1. **当前连接卡片**：
   - 通过 `ConnectivityManager` 的 `NetworkCallback(FLAG_INCLUDE_LOCATION_INFO)` 实时推送（请求移除 `NET_CAPABILITY_INTERNET` 以兼容无外网局域网 AP，并以 `LinkedHashMap<Network, ConnectedWifiInfo>` 追踪活跃链路避免 Make-Before-Break 漫游时被旧链路 `onLost` 误清）。
   - 当精确位置权限或系统位置开关变更时自动重建 `NetworkCallback` 订阅，立即解除系统对 SSID（`<unknown ssid>`）与 BSSID（`02:00:00:00:00:00`）的脱敏遮蔽；Wi-Fi 7 场景下同时展示 `apMldMacAddress` 与各 `MloLink` 链路参数。
   - 硬件能力区通过 `WifiManager` 与 `PackageManager.FEATURE_WIFI_RTT` 展示支持频段、Wi-Fi 6/7、RTT 与系统扫描限流状态（`isScanThrottleEnabled`）。
2. **周边扫描列表**：
   - 通过 `WifiManager.registerScanResultsCallback` 被动实时接收所有系统扫描结果，并首次订阅时立即发射 `wifiManager.scanResults` 缓存快照；SSID 通过 `ScanResult.wifiSsid.bytes` 按 UTF-8 解码（非 UTF-8 回退十六进制），同帧重复 BSSID 按更新时间戳/信号强度去重并生成防碰撞 `apKey`。
   - 提供顶部与列表区 **手动扫描按钮**，调用 `wifiManager.startScan()`（Android 15 暂无非废弃公开替代 API，仅局部作用域抑制告警）并结合 `isScanThrottleEnabled` 实时反馈扫描中、系统限流（前台每 2 分钟最多 4 次）与最近扫描时间戳。
   - 支持按频段（全部 / 2.4G / 5G / 6G，含各频段计数）筛选与按 RSSI / 频点 / SSID 排序；点击任意 AP（或当前连接卡片）进入 `WifiApDetailKey` 查看完整字段、MLO 链路与当前连接链路状态，目标 AP 暂离最新扫描帧时保留最后快照并标注状态。

### 6.6 基站与蜂窝模块（`feature/cell`）

#### 核心数据模型
```kotlin
data class SimSlotInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String,
    val mccMnc: String,
    val dataNetworkTypeLabel: String,
    val overrideNetworkTypeLabel: String, // 5G NSA / 5G SA / LTE+ 等
)

sealed interface CellTowerInfo {
    val cellKey: String
    val isRegistered: Boolean
    val connectionStatusLabel: String
    val mcc: String?
    val mnc: String?
    val signalDbm: Int?             // CellInfo.UNAVAILABLE 清洗为 null
    val signalLevel: Int            // 0..4（SIGNAL_STRENGTH_NONE_OR_UNKNOWN..GREAT）
    val timestampMillis: Long

    data class Nr(/* nci: Long?, pci/tac/nrarfcn/ssRsrp/ssRsrq/ssSinr/csiRsrp...: Int? */) : CellTowerInfo
    data class Lte(/* ci/pci/tac/earfcn/bandwidthKhz/rsrp/rsrq/rssnr/rssi/ta...: Int? */) : CellTowerInfo
    data class Wcdma(/* cid/lac/psc/uarfcn/rscp/ecNo...: Int? */) : CellTowerInfo
    data class Gsm(/* cid/lac/bsic/arfcn/rssi/ta...: Int? */) : CellTowerInfo
    data class Other(val typeName: String, val summary: String, /* ... */) : CellTowerInfo
}
```

- **哨兵值统一清洗**：在 `CellMappers` 纯 Kotlin 映射层中，除将所有返回 `CellInfo.UNAVAILABLE`（`Int`）及 `CellInfo.UNAVAILABLE_LONG`（`Long`，如 5G `nci`）的标识与信号字段统一转为 `null` 外，亦将真机 Modem 邻区常见的 3GPP 全 1 无效位掩码哨兵（LTE `CI = 0x0FFFFFFF (268435455)` / `TAC = 0xFFFF (65535)`、NR `NCI = 0xFFFFFFFFF` / `TAC = 0xFFFFFF`、WCDMA `CID = 0x0FFFFFFF` / `LAC = 0xFFFF`、GSM `CID/LAC = 0xFFFF`）统一清洗为 `null`，避免伪全局 ID 覆盖物理标识兜底；`mcc`/`mnc` 仅使用可空现代 API `mccString`/`mncString`。排序时 `signalDbm == null` 置底，UI 显示 `—`。
- **`cellKey` 稳定生成与防碰撞规则**：
  - **有全局 ID**：`"{rat}:id:{mcc}_{mnc}:{nci/ci/cid}:{arfcn}"`（缺失字段以 `_` 占位，兼顾跨制式/跨 PLMN 与 CA 多载波区分）；
  - **邻区兜底（无全局 ID）**：按制式取物理标识与频点——NR `nr:phy:{nrarfcn}:{pci}`、LTE `lte:phy:{earfcn}:{pci}`、WCDMA `wcdma:phy:{uarfcn}:{psc}`、GSM `gsm:phy:{arfcn}:{bsic}`、Other `other:{typeName}`（缺失以 `_` 占位）；
  - **防碰撞兜底**：单帧映射内若相同基础 key 重复出现，按序追加 `#{index}`（首条无后缀），确保 `LazyColumn(key = { it.cellKey })` 在 Modem 异常上报或缺失物理标识时永不崩溃。

#### 功能设计
1. **多 SIM 并行观测与零闪烁切换**：通过 `SubscriptionManager.addOnSubscriptionsChangedListener` 实时监听激活 SIM 卡槽（默认自动选中默认数据卡），`DefaultCellRepository` 对所有激活 `subId` 通过 `createForSubscriptionId` 并行维护轻量 `TelephonyCallback` 流，既直接驱动概览页多 SIM 服务小区实时聚合，又使基站主页双卡切换即时无空白；暂停或退后台后通过 `flatMapLatest` 与 `WhileSubscribed` 彻底解绑所有 SIM 回调。
2. **双通道实时更新与部分授权降级**：
   - 订阅 `TelephonyCallback`（`CellInfoListener` + `DisplayInfoListener` + `ServiceStateListener`）自动接收基站切换、5G SA/NSA/LTE+ 显示制式、双工模式与 `ServiceState.cellBandwidths` 信道带宽补充，并在首次订阅时主动调用一次 `requestCellInfoUpdate`；当仅授予 `READ_PHONE_STATE` 而缺少精确位置权限或位置开关关闭时，自动降级为仅注册 `DisplayInfoListener` + `ServiceStateListener`，保持 SIM 卡槽与网络制式可见。
   - 顶部与服务小区区提供 **立即刷新按钮**，调用 `requestCellInfoUpdate(executor, callback)`（带超时保护）主动向 Modem 请求最新邻区与服务小区数据，并按最新时间戳与回调流合并。
3. **清晰分区展示**：
   - 将列表自动划分为 **服务小区（Registered / Serving，按主服务 → 辅服务 → 已注册排序）** 与 **邻区（Neighbors，支持按制式筛选）** 两组，统一以等宽数字字体（`FontFamily.Monospace`）展示关键 ID（NCI / CI / PCI / TAC / ARFCN）与信号值（RSRP / RSRQ / SINR），点击进入 `CellDetailKey` 查看全字段（目标小区暂离最新帧时保留最后快照并提示非最新帧）。

---

## 七、视觉与交互规范

- **Material 3 现代设计**：遵循 Edge-to-Edge 全屏适配、系统深浅色主题自适应，支持等宽数字排版（`tabular-nums` / `Monospace`）避免高频刷新时数值跳动。
- **信息密度平衡**：卡片采用“核心指标置顶 + 次要参数折叠/二级详情”两层结构，既满足专业测试的完整字段需求，又避免单屏文字过载。
- **空状态与降级态明确**：无权限、位置开关关闭、无 GMS、无 SIM 卡、Wi-Fi 关闭等场景均有对应语义化占位卡片，绝不出现空白屏或静默失败。

---

## 八、分阶段实施路线

| 阶段 | 交付内容 | 验证标准 |
| :--- | :--- | :--- |
| **Phase 1：骨架与核心基础设施** | 权限声明、GMS 依赖接入、`AppContainer`、4-Tab + Navigation 3 导航框架、权限管理模块、通用 UI 组件 | 项目编译通过，真机或模拟器可完成 4-Tab 切换、二级详情页返回与运行时权限申请流程 |
| **Phase 2：GNSS 与双源定位模块** | `AndroidLocationDataSource`、`GmsLocationDataSource`、`GnssRepository`、GNSS 主页与 NMEA/Raw/卫星详情页 | 真机验证 Framework 与 GMS 双源坐标对比、卫星列表、`isMock` 标记与 NMEA/Raw 实时流 |
| **Phase 3：Wi-Fi 模块** | `AndroidWifiDataSource`、`WifiRepository`、Wi-Fi 主页与 AP 详情页 | 真机验证当前连接 Wi-Fi 信息、周边扫描列表、手动刷新与频段筛选 |
| **Phase 4：基站模块与概览聚合** | `AndroidCellDataSource`、`CellRepository`、基站主页与详情页、概览页全量数据聚合 | 真机验证多 SIM 切换、5G NR/4G LTE 主小区与邻区展示及概览联动 |
| **Phase 5：单元测试与真机回归** | Repository 映射逻辑与 ViewModel 状态流单测、`android layout` / 实机全链路回归 | `./gradlew testDebugUnitTest assembleDebug` 全绿，真机后台切回传感器正确启停 |
