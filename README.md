# 快来当领主钓鱼助手

<p align="center">
  <img src="docs/icon.png" width="128" alt="快来当领主钓鱼助手图标">
</p>

<p align="center">
  <a href="https://github.com/yuruyuzhong-cloud/plainfish-helper/releases/latest"><img alt="Release" src="https://img.shields.io/github/v/release/yuruyuzhong-cloud/plainfish-helper?label=release&color=10B981"></a>
  <img alt="Platform" src="https://img.shields.io/badge/platform-Android%209%2B-3DDC84">
  <img alt="License" src="https://img.shields.io/badge/license-MIT-blue">
</p>

**快来当领主钓鱼助手** 是一个开源的安卓辅助工具，用于「快来当领主」的**普通海港钓鱼**，并附带**试验性主线自动**。它通过截屏识别界面并自动点击；钓鱼可设目标次数，主线用于推进关卡。

提供两个版本，按设备情况二选一即可：

| 版本 | 安装包 | 工作方式 | 适合谁 | 最低系统 |
| --- | --- | --- | --- | --- |
| **无障碍版** | `快来当领主钓鱼助手-无障碍版-v2.1.1.apk` | 系统无障碍服务 + 屏幕截取授权 | 不想额外安装 Shizuku 的用户 | Android 11 |
| **Shizuku 版** | `快来当领主钓鱼助手-Shizuku版-v2.1.1.apk` | 通过 [Shizuku](https://shizuku.rikka.app/) 执行点击 | 已经在用 Shizuku、或不想开启无障碍的用户 | Android 9 |

两个版本的钓鱼功能和界面一致，共用 `common` 模块。

## ✨ 功能

> **主线自动为试验性功能，仅供配置较高的设备通过主线。**

- 🎣 **普通海港钓鱼**：自动完成抛竿 → 等待咬钩 → 收线 → 结算的循环，不涉及钓鱼大赛
- ⚔️ **试验性主线自动**：悬浮窗可切换「钓鱼 / 主线(试验)」。Boss 三选一识别与结算确认仍可能不稳定，请自行盯着；请勿在付费弹窗出现时放任自动点击
- 🔢 **目标次数**：可设置要钓的次数，达到后自动停止，并通过通知 / 震动提醒
- 🫧 **悬浮球 + 磨砂玻璃悬浮窗**：显示当前状态、已钓次数和目标，可随时暂停或停止
- 🛑 **异常自动停止**：出现「选择鱼饵」弹窗或抛竿超时会自动停止
- 🪟 **纯色玻璃 UI**：青绿柔光玻璃（默认）和深色烟熏玻璃两套纯色玻璃主题，不含任何角色立绘
- 📱 **手机 / 平板横屏适配**：手机竖屏与平板横屏（`layout-w600dp`）两套界面
- 🟢 **绿色纯色原创图标**：祖母绿 → 玉绿 → 薄荷绿的渐变，带一点几何玻璃高光

## ⬇️ 下载

前往 [**Releases**](https://github.com/yuruyuzhong-cloud/plainfish-helper/releases) 下载最新版本的安装包，选择无障碍版或 Shizuku 版其中一个安装即可。

> 安装时如提示「未知来源」，请允许当前浏览器或文件管理器安装应用。

## 🚀 使用方法

### 无障碍版

1. 打开应用，按提示在系统设置中开启「快来当领主钓鱼助手」的**无障碍服务**。
2. 回到应用，点 **②** 开启**高速截屏权限**（系统会弹出屏幕截取授权）。
3. 启动悬浮球，切到游戏的普通钓鱼界面（竖屏），点悬浮球展开后选择「钓鱼」或「主线(试验)」，再点「**开始**」。

### Shizuku 版

1. 安装并启动 [Shizuku](https://shizuku.rikka.app/)，按 Shizuku 的说明完成激活。
2. 打开应用，授予 Shizuku 权限，然后启动悬浮球。
3. 切到游戏的普通钓鱼界面（竖屏），点悬浮球展开后选择「钓鱼」或「主线(试验)」，再点「**开始**」。

可以在悬浮窗里设置目标次数（不限 / 10 / 30 / 50 / 100 或自定义），点「停止」结束。

## 🛠️ 从源码构建

需要 JDK 17 和 Android SDK（compileSdk 34）。

```bash
git clone https://github.com/yuruyuzhong-cloud/plainfish-helper.git
cd plainfish-helper

# 指向你的 Android SDK
echo "sdk.dir=/path/to/android-sdk" > local.properties

./gradlew :app-a11y:assembleRelease
./gradlew :app-shizuku:assembleRelease
```

生成的安装包：

- `app-a11y/build/outputs/apk/release/app-a11y-release.apk`
- `app-shizuku/build/outputs/apk/release/app-shizuku-release.apk`

release 构建默认使用本机的 debug 签名，方便本地安装测试；正式分发请自行配置签名。

### 项目结构

```
plainfish-helper/
├── app-a11y/      无障碍版
├── app-shizuku/   Shizuku 版
└── common/        识别逻辑、悬浮窗与主题
```

## ⚠️ 声明

- 本项目**不含任何游戏原画或商业素材**：没有角色立绘、游戏截图、游戏图标或其它美术资源，图标与背景均为原创纯色绘制。
- 本项目与游戏开发商、发行商无关，也未获得其认可或授权；名称中的游戏名仅用于说明适用范围。
- **仅用于学习交流与普通海港钓鱼**。使用自动化工具可能违反游戏用户协议，请自行判断并承担风险，请勿用于商业用途。

## 📄 许可证

[MIT License](LICENSE)
