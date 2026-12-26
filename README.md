# 平平无奇助手 · 普通海港钓鱼辅助（开源版）

一个用于安卓设备上「普通海港钓鱼」玩法的辅助工具，通过截屏识别抛竿、收线、结算等画面，并自动完成点击与长按。提供两个版本：

| 版本 | 模块 | 依赖 | 最低系统 |
| --- | --- | --- | --- |
| 无障碍版 | `app-a11y` | 系统无障碍服务 + 屏幕截取授权 | Android 11 (API 30) |
| Shizuku 版 | `app-shizuku` | [Shizuku](https://shizuku.rikka.app/) | Android 9 (API 28) |

两个版本共用 `common` 模块中的识别与界面逻辑。

## 功能

- 自动识别普通钓鱼流程：抛竿、等待咬钩、收线、结算，并循环执行
- 可设置目标钓鱼次数，达到后自动停止并提醒（通知 / 震动）
- 悬浮球 + 可展开的磨砂玻璃悬浮窗，显示状态与统计
- 出现「选择鱼饵」弹窗或抛竿超时会自动停止
- 手机竖屏与平板横屏（`layout-w600dp`）两套界面

## 外观

开源版只保留两套**纯色玻璃**主题，不含任何角色立绘或插画：

- 清爽靛蓝（默认）
- 深色烟熏玻璃

应用图标为原创的绿色混合纯色渐变图标（祖母绿 → 玉绿 → 薄荷绿），带一点几何玻璃高光。

## 构建

需要 JDK 17 和 Android SDK（compileSdk 34）。

```bash
# 在项目根目录创建 local.properties，指向你的 Android SDK
echo "sdk.dir=/path/to/android-sdk" > local.properties

./gradlew :app-a11y:assembleRelease
./gradlew :app-shizuku:assembleRelease
```

生成的安装包位于：

- `app-a11y/build/outputs/apk/release/app-a11y-release.apk`
- `app-shizuku/build/outputs/apk/release/app-shizuku-release.apk`

release 构建默认使用本机的 debug 签名，仅方便本地安装测试；正式分发请自行配置签名。

## 使用提示

- 无障碍版：在系统设置中开启本应用的无障碍服务，再在应用内开启截屏权限，切到游戏的普通钓鱼界面后点悬浮球「开始」。
- Shizuku 版：先启动并授权 Shizuku，再在应用内启动悬浮球。
- 使用自动化工具可能违反游戏的用户协议，请自行判断并承担风险。

## 声明

- 本项目**不包含任何游戏素材**：没有角色立绘、游戏截图、游戏图标或其它美术资源，所有图标与背景均为原创纯色绘制。
- 本项目与任何游戏开发商或发行商无关，也未获得其认可或授权；文中提到的游戏名称仅用于说明适用范围。
- 仅供学习交流与个人研究普通海港钓鱼流程使用，请勿用于商业用途或破坏游戏公平性的场景。

## 许可证

[MIT License](LICENSE)
