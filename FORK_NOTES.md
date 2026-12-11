# 派生说明（Fork Notes）

本仓库是在开源 DiPlay 老车机移植分支基础上的二次改造，面向 **Android 4.3/4.4（API 18）车机 + iPhone CarPlay**。

## 上游来源

- 上游主仓库：`shihabal3amri/DiPlay`（GPL-3.0）
- 老车机移植分支：`AIxBits/DiPlay`（`android-4.3`，独立 API18 接收端 0.2.36）
- 协议/界面部分参考 DiAuto（AGPL-3.0）

> 本仓库只接 **iPhone（CarPlay）**；接安卓手机需要 DiAuto（Android Auto），与本仓库无关。
> 本包不是 Apple 认证产品，与 Apple、比亚迪均无隶属或背书关系。

## 本 fork 改动清单

### 连接策略
- **无线优先**：主连接走无线蓝牙+Wi-Fi；有线 USB 作为备选。
- **开机回连上次 iPhone**：自启接收器拉起会话，优先连接上次保存（`phoneAddress`）的设备。
- **进 App 自动连**：自动选已保存 / 唯一配对的 iPhone。
- **断线自动重连**：默认开启，2s→4s→8s→16s→32s→60s 指数退避，成功后重置；后台保活。
- 首次连接超时由 120s 放宽到 180s，避免慢蓝牙握手被误判断线。

### 界面与手势
- 首页保留：连接 iPhone（无线）、选择 iPhone、手动重连、断开连接、USB 连接、设置。
- **三指下滑**进入设置页（不影响投屏单/双指触摸）。
- 应用名「CarPlay mini」；前台通知标题同步。

### 方向盘按键（方控）
- 保留 MCU 语音键回调监听与窗口物理键长短按映射：短按首页，长按 Siri；设置页保留方向盘语音键开关。
- 说明：本移植端方控是按键编码监听 + 长短按动作映射，不是逐键录制式学习；实际响应需在实车验证。

### 默认开启
车机麦克风上行、车机 GPS 上报、断线重连、后台保活、开机自连、进 App 自连。

## 本地构建复现

### 工作区布局（工具链与二进制不入库）

```
<workspace>/
  <repo>/                         本仓库
    adaptation/receiver/...
    scripts/build-legacy.sh
  tools/                          本地工具链（不入库）
    jdk-11/
    android-sdk/platforms/android-4.3.1/android.jar
    android-sdk/build-tools/android-14/
    kotlinc/
  downloads/                      依赖 jar（fetch_dependencies.py 拉取，不入库）
  prebuilt/armeabi-v7a/libdiplay_usb.so   审计过的 native JNI 库（不入库）
  auth/offline-mfi/identity.pk8, certificate.p7b   运行时身份（不入库）
```

### 工具链要求
- JDK 11
- Android SDK Platform 18（`android.jar`）
- Android Build Tools 34.0.0（aapt / d8.jar / apksigner.jar / zipalign）
- Kotlin compiler 1.9.24
- Python 3、zip、openssl
- 依赖 jar 由 `adaptation/receiver/fetch_dependencies.py` 从 Maven Central 拉取并校验 SHA256

### 构建命令
```sh
sh scripts/build-legacy.sh
```
输出：`adaptation/output/DiPlay-Android43-Wireless-Experimental.apk`

路径可用环境变量覆盖：`JAVA_HOME`、`DIPLAY_PLATFORM_JAR`、`DIPLAY_BUILD_TOOLS_DIR`、`DIPLAY_KOTLIN_DIR`、`DIPLAY_DEPS_DIR`、`DIPLAY_AUTH_ASSETS_DIR`、`DIPLAY_WORKSPACE`。

### 主机侧测试（不依赖车机 / iPhone）
```sh
sh scripts/test-host.sh
```
- 在构建机上跑 JVM 单测：连接策略、音频路由、配对/TLS、传输、加密、时间线、诊断、视频状态、更新逻辑。
- 分三组 JVM 启动：默认栈、IPv4 栈（`preferIPv4Stack=true`）、IPv6 栈（`preferIPv4Stack=false`）。
- 音频 native 后端断言（`LegacyAudioCryptoTest`）在主机上跳过：需加载 ARM `.so`，只能在真机验证。

### 发布 Release（出下载链接）
```sh
sh scripts/release.sh [version]   # version 默认取 AndroidManifest 的 versionName
```
- 校验 APK v1 签名 → 打 `git archive` 源码包 → 打 `v<version>` tag → `gh release create` 上传 APK 与源码包，并打印 Release 页与下载链接。
- 跳过重复构建：`SKIP_BUILD=1 sh scripts/release.sh`。
- 仓库：`popstar9527/facai-carplay`；产物文件名为 `carplay-mini-` 前缀（ASCII 安全）。

### native 二进制与身份资产（不入 git）
- 本 fork 复用官方实验包内已审计的 `libdiplay_usb.so`（ARM EABI5，两个 JNI 导出符号），免 Zig 0.13 交叉编译；放置到 `prebuilt/armeabi-v7a/`。
- 运行时身份 `identity.pk8` / `certificate.p7b` 从官方公开 APK 提取，放到 `auth/offline-mfi/`；它们是实验性 accessory identity，**不是 Apple MFi 证书**。
- 官方基线包：`DiPlay-Android43-v0.2.36.apk`（见 AIxBits/DiPlay Releases）。

## 已知限制

- 固件特定的实验性移植，不承诺兼容其他车型；Android 5.0 USB 支持未声明。
- 能否跑通取决于车机 USB Host、VPN 授权、Wi-Fi/热点、音频路由与 iOS 版本；老车机建议先用 USB 有线验证。
- 未来 iOS 更新后，实验性身份可能不再被 iPhone 接受。

## 许可证

- 基于上游 DiPlay（GPL-3.0）；界面/设置参考 DiAuto（AGPL-3.0）。
- 包内 `assets/licenses` 保留上游许可证与署名；再分发须保留 GPL-3.0 / AGPL-3.0 声明与原作者署名，不得移除许可证文本。
