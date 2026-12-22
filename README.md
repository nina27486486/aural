# Aural

个人自用的 Android 音声播放测试版。参考 Neiro 的主站接口与收听流程，使用 Kotlin、Jetpack Compose 和 Media3 重写。

这不是 Neiro 官方客户端，也不使用 Neiro 的名称、图标或视觉资产。

## 测试版能力

- 主站浏览、搜索、作品详情、目录树、点播
- 后台播放、通知栏控制、断点续播、镜像回退
- 最小登录
- 字幕导入、显示、手动绑定
- 本地音频、文件夹、ZIP/7z 导入
- 作品内视频播放、全屏、系统画中画
- 收听统计与热力图
- EQ、增益、声道、低切、限制器、交叉馈送
- JASMR 与 AList 目录源（RainyASMR / ASMR Moon）

## 构建

```bash
./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

需要 JDK 17+、Android SDK 35。
