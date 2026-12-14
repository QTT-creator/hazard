    # hazard · 工地危险因素识别

> 端侧 YOLO 推理 + PPE 三态规则判定的 Android 预研 Demo。

![License](https://img.shields.io/badge/license-Apache--2.0-blue)
![minSdk](https://img.shields.io/badge/minSdk-24-green)
![targetSdk](https://img.shields.io/badge/targetSdk-37-green)

## 项目简介

`hazard` 通过手机摄像头抓拍或相册选图，在设备本地识别画面中的人员与 PPE（安全帽、反光服），输出带位置框的检测结果和“确认 / 疑似 / 无法判定”三态违规提示，辅助安全员复核。

- **离线优先**：模型在端侧运行，图片不出手机。
- **双推理后端**：LiteRT（`.tflite`）与 ONNX Runtime（`.onnx`），由 `model_config.json` 切换。
- **规则可解释**：以 person 框为基准判定 PPE，负类证据判“确认”，证据不足判“疑似”，模型无 PPE 类别时判“无法判定”。
- **预研性质**：仅辅助提示，不自动定责，不替代现场监管。

> **重要：本仓库不包含 ONNX Runtime AAR、YOLO 模型和 SHWD 样图。** 克隆后请先按“快速开始 → 准备资产”操作，否则无法编译或推理。

## 功能

| 功能 | 说明 |
|---|---|
| 抓拍识别 | CameraX 预览 + `ImageCapture`，旋转校正后推理 |
| 相册识别 | 系统图片选择器导入图片 |
| 画框与列表 | 在成片 Bitmap 上绘制检测框；结果区展示三态判定与证据 |
| 双后端 | LiteRT（GPU→CPU 自动回退）与 ONNX Runtime（CPU） |
| 质量门控 | 短边 ≥400px、亮度 40–220，不合格提示重拍 |
| 自动化入口 | `am start --es image ...` 直接跑指定图片 |

## 技术栈

- Kotlin，XML ViewBinding（无 Compose、无 ViewModel/DI）
- CameraX 1.7.0
- LiteRT 2.2.0（bundled，含 GPU 加速器）
- ONNX Runtime 1.32.0（本地 AAR）
- AGP 9.3.3 / Gradle 9.5.0，compileSdk/targetSdk 37，minSdk 24，Java 11

## 架构与数据流

```text
CameraX 抓拍 / 相册选图
        ↓
Bitmap 质量门控（短边、亮度）
        ↓
YoloDecoder.preprocess（letterbox 640、NCHW/NHWC、0..1 或 0..255）
        ↓
DetectorApi.detect
  ├─ Detector（LiteRT，GPU→CPU 回退）
  └─ OnnxDetector（ONNX Runtime）
        ↓
YoloDecoder.decode（end2end 直出 / yolov8 + NMS，坐标还原到原图）
        ↓
PpeRules.evaluate（确认 / 疑似 / 无法判定）
        ↓
OverlayView 画框 + 结果列表
```

包结构（`app/src/main/java/com/qin/hazard/`）：

| 包 | 职责 |
|---|---|
| `inference/` | `DetectorApi` 抽象、LiteRT/ONNX 后端、预处理/解码/NMS、模型与标签配置 |
| `rules/` | `PpeRules` 纯 Kotlin 判定、`SceneConfig` 场景类别别名 |
| `data/` | `Detection`、`Finding`、`FindingState` |
| `ui/` | `OverlayView`，在成片 Bitmap 上绘制检测框 |
| 根包 | `MainActivity`：相机、权限、质量门控、后台线程调度 |

推理线程模型：每个推理器持有独享单线程 executor；模型创建、推理、关闭在同一后台线程；`TensorBuffer` 复用；加载后 warm-up；LiteRT `Environment` 进程级复用。

## 目录结构

```text
hazard/
├── app/
│   ├── src/main/java/com/qin/hazard/   # 源码
│   ├── src/main/assets/                # labels、scenes、model_config；模型文件不入库
│   ├── src/main/res/                   # 布局、主题、图标
│   └── libs/                           # ONNX Runtime AAR（不入库，脚本下载）
├── docs/
│   ├── 01-技术方案.md
│   ├── 02-预研结果.md
│   ├── 03-数据与训练迭代方案.md         # 训练迭代方案；training/ 工程尚未创建
│   └── 04-GitHub发布操作说明.md
├── gradle/                             # Gradle wrapper
├── scripts/                            # 资产获取/校验脚本
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
└── README.md
```

## 快速开始

### 1. 环境

- Android Studio（推荐，使用其内置 JDK）
- Android SDK 37
- 已连接 Android 设备或模拟器（minSdk 24）

### 2. 准备资产

仓库不包含以下文件，需要本地准备：

| 文件 | 大小 | SHA256 | 来源 / 许可 |
|---|---|---|---|
| `app/libs/onnxruntime-android-1.32.0.aar` | 59,335,382 | `8e8dbb412ed4939675a157702f0c1e3621b436a645af7f7244536ac20bfad628` | Maven Central / MIT |
| `app/src/main/assets/ppe_yolov8.onnx` | 12,272,535 | `acb83e8c9d17eb56cd3d3d343291d753f62cbed150ff8c983ff9b6211d1c836c` | camthink.ai / 许可未明确 |
| `app/src/main/assets/yolo26n_int8w.tflite` | 3,349,280 | `7e38138140fada47534e1a8b409f9a7f66913c4fd0d65fc374de9a160f677357` | [Arm YOLO26n INT8](https://huggingface.co/Arm/yolo26n-int8w-litert) / AGPL-3.0 |

**方式 A：使用脚本（推荐）**

```powershell
# Windows PowerShell
powershell -ExecutionPolicy Bypass -File scripts\fetch_assets.ps1 -SourceDir D:\hazard-assets
```

```bash
# WSL / macOS / Linux
HAZARD_ASSET_SOURCE=/path/to/hazard-assets bash scripts/fetch_assets.sh
```

脚本会从 Maven Central（失败回退阿里云）下载 AAR，复制本地源目录中的模型与样图，并按上表 SHA256 校验。本地源目录布局：

```text
hazard-assets/
├── ppe_yolov8.onnx
├── yolo26n_int8w.tflite
└── test/
    ├── shwd_6.jpg
    └── ...
```

**方式 B：手动准备**

```bash
# AAR（约 57MB）
curl -L -o app/libs/onnxruntime-android-1.32.0.aar \
  https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.32.0/onnxruntime-android-1.32.0.aar
```

然后把 `ppe_yolov8.onnx`（默认模型）放到 `app/src/main/assets/`；如需备用模型，再放 `yolo26n_int8w.tflite`。SHWD 样图可选，放到 `app/src/main/assets/test/` 后重新构建，才可使用 `asset:test/...` 启动命令。

模型文件已被 `.gitignore` 忽略，请勿提交。

### 3. 构建与安装

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Windows `cmd`/PowerShell 使用 `gradlew.bat assembleDebug`。若命令行找不到 SDK，设置 `ANDROID_HOME` 或用 Android Studio 打开工程生成 `local.properties`。

### 4. 识别测试

- **抓拍**：打开 App，授予相机权限，点击“抓拍识别”。
- **相册**：点击“相册识别”，选择任意图片（无需存储权限）。
- **自动化跑内置样图**（需先把样图放入 `assets/test/` 并重新构建）：

```bash
adb shell am start -n com.qin.hazard/.MainActivity --es image asset:test/shwd_6.jpg
```

## 模型配置

运行时只读取 `app/src/main/assets/model_config.json`。`model_config_ppe.json`、`model_config_coco.json`、`model_config_ppe_tflite.json` 是模板，不会被自动加载。

| 字段 | 取值与作用 |
|---|---|
| `runtime` | `litert` / `onnxruntime`，决定推理后端 |
| `modelFile` | assets 内模型路径 |
| `labelsFile` | `{"类别名": 索引}` 格式的标签文件 |
| `inputWidth` / `inputHeight` | 模型输入尺寸，默认 640×640 |
| `inputLayout` | `nchw` / `nhwc` |
| `normalize` | `true`：0..1；`false`：0..255 |
| `outputFormat` | `end2end`（YOLO26，无 NMS）/ `yolov8`（需 NMS） |
| `outputCoordinates` | `pixels` / `normalized` |
| `confidenceThreshold` | 全局置信度阈值 |
| `modelVersion` | 模型缓存版本 |

**更换模型内容时必须递增 `modelVersion`**：模型会复制到 `noBackupFilesDir`，缓存文件名为 `<modelVersion>-<modelFile>`，同名会复用旧缓存。

当前默认模型为 `ppe_yolov8.onnx`（10 类，含 Person / Hardhat / NO-Hardhat / Safety Vest / NO-Safety Vest）。备用 `yolo26n_int8w.tflite` 为 COCO 80 类，不含 PPE 类别，仅用于通用检测与链路验证；使用它时规则引擎会输出“无法判定”。

## 隐私与限制

- 推理完全在设备本地完成，App 不联网、不上传图片。
- 本仓库为预研 Demo，模型为第三方公开权重，**无真实工地数据**，精度不代表现场表现。
- 抽烟、脚手架休息等行为类识别未实现。
- 规则引擎只有全局置信度阈值；比例阈值硬编码，低置信度结果必须人工复核。
- 识别结果仅作辅助提示，不自动定责，不替代安全监管。

## 文档

- [技术方案](docs/01-技术方案.md)
- [预研结果与已知限制](docs/02-预研结果.md)
- [数据与训练迭代方案](docs/03-数据与训练迭代方案.md)（方案已定，`training/` 工程尚未创建）
- [GitHub 发布操作说明](docs/04-GitHub发布操作说明.md)

## 许可证与第三方声明

本项目代码采用 [Apache License 2.0](LICENSE)。第三方组件与外部资产的许可说明见 [NOTICE](NOTICE)。

仓库不随附分发的资产：

| 资产 | 许可 | 说明 |
|---|---|---|
| ONNX Runtime AAR | MIT | 由脚本从 Maven Central 下载 |
| camthink PPE YOLOv8 权重 | 未明确 | 使用者自行获取并确认许可 |
| Arm YOLO26n INT8 权重 | AGPL-3.0 | 使用者自行获取并遵守 AGPL |
| SHWD 样图 | 未明确 | 不随仓库分发 |

## 参考

- [Ultralytics LiteRT 导出](https://docs.ultralytics.com/integrations/litert)
- [LiteRT Android 文档](https://ai.google.dev/edge/litert/android)
- [Arm YOLO26n INT8 模型](https://huggingface.co/Arm/yolo26n-int8w-litert)
- [SHWD 数据集](https://github.com/njvisionpower/Safety-Helmet-Wearing-Dataset)
- [CameraX](https://developer.android.com/media/camera/camerax)
