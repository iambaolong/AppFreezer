# 快冻 AppFreezer

一个需要 Root 的 Android 应用冻结工具。冻结后应用入口从桌面消失、后台无法运行，数据完整保留；解冻后一切如初。

界面基于 Material 3，无任何第三方依赖。

## 功能

- **一键冻结 / 解冻**：点击列表中的任意应用即可切换状态，冻结后自动置顶并置灰
- **3 秒延时冻结**：点冻结后先倒计时 3 秒，期间可点胶囊上的「撤销」反悔，到点才真正执行
- **冻结配方**：把常一起冻结的应用编成一组，一键批量冻结或解冻；支持新建、改名、增删应用，配方内的应用被卸载会给出提示
- **搜索与筛选**：按应用名 / 包名搜索，可切换是否显示系统应用、是否只看已冻结
- **状态自检**：未获取 Root 时顶部显示提示条，Root 权限、冻结状态均实时读取系统
- **深色模式**：跟随系统切换
- **横竖屏适配**：沉浸式布局，适配各种屏幕

## 原理

冻结本质是调用系统包管理器禁用应用：

```sh
pm disable-user --user 0 <包名>   # 冻结
pm enable --user 0 <包名>          # 解冻
```

应用会被标记为 disabled，桌面图标消失、无法启动，但 `/data/data/<包名>` 下的数据不受影响。App 通过一个常驻的 `su` 会话来执行这些命令，避免每次操作都重新申请授权。

> 冻结系统应用可能导致系统异常，请在确认对话框出现时谨慎操作。

## 环境要求

- Android 8.0（API 26）及以上
- 已获取 Root 权限（Magisk / KernelSU / APatch 等均可）
- 编译需要 JDK 21、Android SDK（compileSdk 37、build-tools 37.0.0）
- 依赖 Gradle 9.9.2 + AGP 9.5.3 + Material Components 1.11.0

## 构建

项目自带离线打包脚本 `build.sh`，工具链放在 `buildenv/`（不入库）：

```
buildenv/
├── jdk/             # JDK
├── android-sdk/     # Android SDK 与 build-tools
├── gradle-9.9.2/    # Gradle 发行版
└── gradle-home/     # 依赖缓存
```

准备好上述目录后执行：

```sh
./build.sh
```

产物输出到 `dist/AppFreezer-<版本名>.apk`，并自动用 `apksigner` 校验、`aapt2` 打印版本信息。

> 每次修改源码后请同时递增 `gradle.properties` 里的 `appVersionCode` 和 `appVersionName`。

### 签名

Release 构建需要自备密钥。在项目根目录创建 `keystore.properties`，填入自己的签名配置：

```properties
storeFile=/path/to/your-release.jks
storePassword=密钥库密码
keyAlias=密钥别名
keyPassword=密钥密码
```

`storeFile` 支持绝对路径，也可以使用相对于项目根目录的路径。Git 会忽略本地签名配置及常见密钥文件。配置完成后运行 `./build.sh`。只需要调试包时，可在已配置 JDK 和 Android SDK 的环境中运行 `gradle :app:assembleDebug`。

## 安装

```sh
adb install -r dist/AppFreezer-<版本名>.apk
```

部分国产 ROM（如 vivo）的安装器可能误报 `INSTALL_FAILED_ABORTED: User rejected permissions`，实际已安装成功，可用以下命令确认：

```sh
adb shell dumpsys package com.teng.appfreezer | grep versionName
```

## 目录结构

```
app/src/main/java/com/teng/appfreezer/
├── MainActivity.java          # 主页：应用列表、搜索筛选、冻结逻辑、配方弹层
├── RecipeEditActivity.java    # 新建 / 编辑配方
├── AppListAdapter.java        # 列表适配器（DiffUtil 动画）
├── PickAppAdapter.java        # 配方选应用适配器
├── RoundedIconView.java       # 超椭圆图标遮罩
├── MaxHeightNestedScrollView.java
├── RecipeStore.java           # 配方本地存储
├── Recipe.java
├── RootShell.java             # 常驻 su 会话
└── AppEntry.java
```

## 许可证

[MIT](LICENSE)

## 免责声明

本项目仅供学习与技术交流。因使用本工具导致的任何数据丢失、设备异常或保修失效，作者不承担责任。请自行评估风险，不要冻结关键系统组件。
