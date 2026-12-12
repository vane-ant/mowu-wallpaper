# 模屋

把任意网页变成 Android 桌面动态壁纸。

![模屋](preview/icon-512.png)

## 功能

- **网页即壁纸** — 内置示例页（HOSHI MART 雨夜街角），也可以在设置里导入手机存储中的任意自包含 HTML（Three.js / WebGL 页面）。
- **陀螺仪视差** — 原生 9 轴传感器输出四元数，用「当前姿态 × 初始姿态⁻¹」求增量，水平 / 俯仰分开映射，没有万向节锁；两个方向独立灵敏度 + 反向开关。
- **机位设置** — 每个网页单独保存相机位置：单指旋转、双指平移、双指捏合缩放；设为壁纸后严格使用保存的机位（页面自带的自动运镜会被固定住）。
- **三层接管，覆盖任意网页** — 能拿到相机对象时走真相机；打包成模块、拿不到对象的页面走 WebGL 矩阵层（拦截 `getUniformLocation` / `uniformMatrix4fv`，对 view/modelView 矩阵叠加旋转、对 projection 矩阵叠加变焦）；连矩阵都识别不了时退化为画布 CSS-3D 透视变换（canvas / iframe / video / model-viewer 都支持）。
- **帧率优化** — 壁纸默认 60 帧上限，低于 50 帧自动下调渲染精度，可手动设置精度（50–100%）与帧率上限（30–120）。
- **省电** — 壁纸不可见 / 熄屏时自动暂停渲染并注销传感器。
- **自适应图标** — 自带深色等距商店图标（`tools/make_icon.py` 可重新生成）。

## 安装

从 [Releases](https://github.com/vane-ant/mowu-wallpaper/releases) 下载 APK（debug 签名，仅供侧载）。Android 6.0+。

## 使用

1. 打开 App，预览当前网页。
2. 右下角 **设置**：灵敏度 / 反向 / 自动归位、画质与帧率、网页文件（选择 / 恢复默认 / 恢复默认机位）。
3. **调机位**：单指旋转、双指平移、捏合缩放，点「保存机位」。
4. **设为壁纸**：跳到系统动态壁纸预览，确认即可。

## 构建

不需要 Gradle。依赖：

- JDK 17
- Android platform-34 的 `android.jar`
- Ubuntu 包：`aapt` `apksigner` `zipalign` `zip` `unzip`
- R8 jar（内含 `d8`）

```bash
# 默认查找以下路径，可用环境变量覆盖
#   $ANDROID_SDK/platforms/android.jar
#   $ANDROID_SDK/lib/r8.jar
export ANDROID_SDK=/opt/android-sdk
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
./build.sh
# 产物：build/mowu.apk（debug 签名）
```

构建流程：`javac --release 8` → `d8` → `aapt package` → 塞入 `classes.dex` → `zipalign` → `apksigner`。

## 目录

```
AndroidManifest.xml    清单（Activity + WallpaperService）
build.sh               无 Gradle 构建脚本
src/com/hoshi/wallpaper/
  MainActivity.java    预览 / 设置 / 文件选择 / 调机位
  RainWallpaper.java   VirtualDisplay + Presentation + WebView 壁纸服务
  GyroBridge.java      传感器 → 四元数（JS 接口 Native.getGyro）
  PageStore.java       导入网页、注入适配层、编码嗅探
  Prefs.java           偏好与按页机位存储
  Toggle.java          自绘拨动开关
tools/
  adapter.js           注入到网页的适配层（陀螺仪 / 相机机位 / 自适应画质 / 帧率）
  inject.py            内置示例页构建时注入
  make_icon.py         图标生成（rsvg-convert + Pillow）
orig/hoshi.html        内置示例网页
res/                   图标、壁纸描述、字符串
```

## 实现要点

- 壁纸用 `WallpaperService.Engine` 的 Surface 作为 `VirtualDisplay` 输出，在上面开 `Presentation` 承载 WebView —— 网页因此能以 60 fps 直接合成到桌面。
- 适配层在导入时会以 `<script src="adapter.js"></script>` 形式插到页面 `<head>` 最前面（只做 ASCII 字节级插入，不改动页面编码），这样能赶在页面初始化之前挂上 WebGL 钩子；同时 App 在页面加载后还会用 `evaluateJavascript` 再注入一次兜底（CSP 限制外部脚本时仍有效）。
- 识别顺序：页面自带调试接口 → 全局/嵌套对象里的 `WebGLRenderer`（含 `window.THREE` 原型挂钩）→ WebGL 矩阵层（按 uniform 名字识别 view/projection）→ 画布 CSS-3D 透视变换。每帧施加偏移后还原，不影响页面自身的控制器。
- 机位同理：每帧把相机覆盖到保存的位置再渲染，所以页面动画照常播放、相机保持用户设定。

## 已知限制

- 壁纸层合成依赖机型（VirtualDisplay + Presentation + WebView），个别 ROM 可能只显示黑屏。
- 导入网页只复制 HTML 本身，相对路径引用的素材不会跟随；建议使用单文件页面。
- 机位按**文件名**保存，重命名会被视为新页面。
- 矩阵层的识别是启发式的：uniform 名字里要有 view / projection / camera 这类词（Three.js 及多数引擎符合），自定义命名的 shader 可能识别不到；此时退化为画布透视变换。
- 切换模式后已保存的机位参数语义会按新模式解释，必要时重新调一次机位。
- 仅 Android；本仓库只在 Android 14 / Adreno 735 上实测过。

## License

MIT
