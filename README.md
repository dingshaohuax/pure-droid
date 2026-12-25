# PureDroid · 预装管理

PureDroid 是一款免 Root 的 Android 预装应用管理工具。你可以按名称或包名查找系统预装应用，查看卸载可能带来的影响，再通过 [Dhizuku](https://github.com/iamr0s/Dhizuku) 为当前用户卸载或恢复应用。

支持 **Android 10 及以上版本**。查看清单、复制包名和提取安装包都无需 Dhizuku 授权。应用在本机扫描和匹配规则，不申请联网权限。

[快速上手](#快速上手) · [卸载建议](#卸载建议) · [常见问题](#常见问题) · [从源码构建](#从源码构建)

## 快速上手

[构建并安装 APK](#从源码构建) 后，在手机上打开「预装管理」。首次启动会自动扫描当前用户可见的预装应用。

| 想做什么 | 在哪里操作 |
| --- | --- |
| 找到没有桌面图标的组件 | 在「已安装」页的筛选栏选择「无桌面图标」 |
| 核对应用身份 | 点开应用，查看完整包名、版本、APK 路径和风险说明 |
| 复制包名 | 长按列表中的应用，或在详情页点「复制包名」 |
| 提取安装包 | 在已安装应用的详情页点「提取安装包」或「提取 ZIP」，选择保存位置 |

### 卸载与恢复

> [!WARNING]
> **卸载会清除当前用户的应用数据。** 恢复安装只能找回应用，无法还原已删除的设置和本地数据。移除关键组件可能影响通话、解锁、桌面或系统启动。请先备份重要数据。

1. 按照 [Dhizuku 激活指南](https://github.com/iamr0s/Dhizuku/discussions/16)，在同一 Android 用户下将 Dhizuku 激活为设备所有者。首次激活可能需要电脑。
2. 回到「预装管理」，点右上角的「授权 Dhizuku」并确认。显示「Dhizuku 已授权」后，点它可以检查连接和系统接口。检查不会修改应用。

- **卸载应用**　进入「已安装」，选择应用，核对包名和具体影响，点「卸载」后再点「确认卸载」。每次只处理一个应用。
- **恢复应用**　进入「未安装」，找到对应包名，点「恢复安装」。这里也会列出出厂时就没有为当前用户安装的系统包。

完成授权后，日常操作无需连接电脑。用完可以在 Dhizuku 中撤销授权。

## 卸载建议

在「已安装」页横滑筛选栏，可以按风险等级筛选。即使应用名称相近，卸载影响也可能相差很大。例如在 iQOO Neo 上，「闹钟组件」用于显示桌面挂件，「闹钟时钟」负责实际响铃。

| 标注 | 示例 | 如何判断 |
| --- | --- | --- |
| 低风险 | 闹钟组件 `com.vivo.timerwidget` | 确认不用对应功能后再考虑移除 |
| 按需卸载 | 浏览器 `com.vivo.browser` | 先换好默认浏览器并导出书签 |
| 建议保留 | 闹钟时钟 `com.android.BBKClock` | 移除后，设好的闹钟和计时器可能不再响铃 |
| 高风险 | 系统界面 `com.android.systemui` | 可能导致手机无法正常操作，强烈建议保留 |
| 未评估 | 规则库尚未收录的包 | 用途和依赖不明确，建议先核实 |

**高风险只作提醒。** PureDroid 会显示具体原因和卸载确认框，仍允许你发起卸载。最终能否卸载取决于 Android 和厂商的设备管理策略。

<details>
<summary>查看规则来源与实机核对结果</summary>

[离线规则库](app/src/main/assets/) 收录了 iQOO Neo（V1914A，Android 10）上的 257 个已安装预装包。该机首次核对结果为 46 个低风险、50 个按需卸载、141 个建议保留、20 个高风险。核对范围包括包名和风险说明，未对每个包执行卸载测试。

[扫描逻辑](app/src/main/java/dev/local/preloads/Catalog.java) 会识别当前桌面、默认输入法、默认电话等关键角色。[风险判断](app/src/main/java/dev/local/preloads/Advice.java) 优先将承担关键角色的包标为高风险。其他应用按完整包名匹配规则，区分大小写。不同机型、固件版本和默认应用设置可能改变结果。

</details>

## 常见问题

### 为什么有的出厂应用没有列出？

PureDroid 仅显示系统标记为预装或已更新的系统应用，包括厂商捆绑的第三方应用、已停用的应用和没有桌面入口的组件。以普通用户应用形式预置、没有系统标记的包不会显示。如果清单为空，请检查系统是否允许「预装管理」读取应用列表，然后重新扫描。

### 卸载能释放系统分区空间吗？

系统镜像中的原始 APK 会保留，卸载只对当前用户生效。清除应用数据可能释放部分用户存储空间，原包占用的系统分区空间不会因此释放。

### 已经授权，为什么仍然卸载失败？

部分系统会限制卸载接口或指定组件。点「Dhizuku 已授权」检查连接，若提示超时，先刷新列表核对安装状态。系统拒绝请求时，PureDroid 会显示错误，不会自动改为隐藏应用、卸载更新或对所有用户执行卸载。

### 为什么提取的是 ZIP？

拆分安装的应用需要多个 APK 才能运行。ZIP 包含 `base.apk` 和全部拆分 APK，重新安装时需要用支持拆分包的工具一起安装。单文件应用直接导出 APK。两种方式都只提取当前版本的安装文件，不包含个人数据或系统特权。

## 从源码构建

当前版本为 **1.1.2**，应用 ID 为 `dev.local.preloads`。准备 JDK 17 或 21、Android SDK Platform 36 和 Build Tools 36.0.0，配置 `JAVA_HOME` 与 `ANDROID_HOME`。仓库已包含 Gradle Wrapper。

在项目根目录按操作系统选择一条命令，运行单元测试和 Lint，并构建调试包。

```powershell
# Windows PowerShell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

```sh
# macOS / Linux
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

将 `app/build/outputs/apk/debug/app-debug.apk` 传到手机上，打开文件即可安装调试版。

<details>
<summary>在 Windows 上构建签名版 APK</summary>

```powershell
.\release.ps1
```

[签名脚本](release.ps1) 会运行正式版测试和 Lint，构建、签名并验证 `out/PreloadManager.apk`。依赖已缓存时可加 `-Offline`。

首次运行会在 `%USERPROFILE%\.android\preload-manager` 生成签名材料，口令由当前 Windows 用户的 DPAPI 保护。请妥善保管签名材料，后续覆盖安装需要使用相同的签名。

</details>

<details>
<summary>预装识别、卸载与恢复的实现</summary>

- [Catalog](app/src/main/java/dev/local/preloads/Catalog.java) 根据 `FLAG_SYSTEM` 和 `FLAG_UPDATED_SYSTEM_APP` 识别预装应用，根据 `FLAG_INSTALLED` 区分当前用户的安装状态。
- [OwnerService](app/src/main/java/dev/local/preloads/OwnerService.java) 通过 Dhizuku 调用 `PackageInstaller.uninstall`，指定包版本并传入 `DELETE_SYSTEM_APP`。Android 10–13 需要系统允许访问该三参数接口。恢复时调用 `DevicePolicyManager.enableSystemApp`。
- [Management](app/src/main/java/dev/local/preloads/Management.java) 在操作前核对版本和安装状态，收到成功结果后再次检查包的安装状态。

</details>

<details>
<summary>用 ADB 只读核对系统清单与风险标注</summary>

打开「预装管理」，等待扫描完成。下面的示例使用主用户 `0`，请按实际用户调整。

```sh
adb shell pm list packages -s --user 0
adb shell pm list packages -s -u --user 0
adb shell dumpsys activity dev.local.preloads/.MainActivity preload-list
adb shell dumpsys activity dev.local.preloads/.MainActivity preload-details
adb shell dumpsys activity dev.local.preloads/.MainActivity preload-advice
```

`preload-list` 输出包名及安装状态（`present` 或 `absent`），`preload-details` 输出名称、版本、桌面入口、更新标记和关键角色，`preload-advice` 输出已安装包的风险级别和判断依据。核对过程无需 Dhizuku 授权。

</details>

## 致谢

PureDroid 通过 [Dhizuku](https://github.com/iamr0s/Dhizuku) 和 [Dhizuku-API 2.8.0](https://github.com/iamr0s/Dhizuku-API) 调用设备所有者接口。仓库随附 [Dhizuku-API 的 MIT 许可](app/src/main/assets/Dhizuku-API-LICENSE.txt)。
