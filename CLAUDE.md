# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目概述

工地危险因素识别 Android App（预研 Demo）：CameraX 抓拍或相册选图 → 端侧推理 → 成片画框 → PPE 规则判定（确认/疑似/无法判定）。离线优先，目前为单 `:app` 模块按包分层。设计与预研结论见 `docs/01-技术方案.md`、`docs/02-预研结果.md`（中文，是架构决策的主要依据）。

## 常用命令

```bash
./gradlew assembleDebug        # 构建调试 APK
./gradlew installDebug         # 安装到已连接设备
./gradlew test                 # 单元测试（JVM）
./gradlew :app:testDebugUnitTest --tests "com.qin.hazard.ExampleUnitTest.addition_isCorrect"   # 单个测试
./gradlew connectedAndroidTest # 仪器测试（需设备）
./gradlew lint                 # Android Lint
```

无真机交互时，可用 ad-hoc intent 直接跑指定图片（样图不随仓库分发；fetch 脚本可从本地样图目录复制到 `assets/test/`，模型就绪后自动识别）：

```bash
adb shell am start -n com.qin.hazard/.MainActivity --es image asset:test/shwd_6.jpg
```

`--es image` 也接受本地文件路径；也可在 App 内用“相册识别”选择图片。

## 架构与数据流

抓拍/相册 Bitmap → 质量门控（短边 ≥ 400px、亮度 40–220）→ `YoloDecoder.preprocess`（letterbox、NCHW/NHWC、0..1 或 0..255）→ `DetectorApi.detect` → `YoloDecoder.decode`（end2end 直出，或 yolov8 输出 + NMS，坐标还原到原图像素）→ `PpeRules.evaluate` → `OverlayView` 画框 + 结果文案。

包结构（`app/src/main/java/com/qin/hazard/`）：

- `inference/`：`DetectorApi` 后端抽象；`Detector`（LiteRT/.tflite）、`OnnxDetector`（ONNX Runtime/.onnx）；`YoloDecoder` 预处理、解码、NMS；`ModelConfig` / `LabelMap` 读取 assets JSON。
- `rules/`：`PpeRules` 纯 Kotlin 判定（不依赖 android.*，可单测）；`SceneConfig` 从 `assets/scenes/construction.json` 读取各类别别名集合。
- `data/`：`Detection`、`Finding`、`FindingState` 三态。
- `ui/OverlayView`：在成片 Bitmap 上绘制检测框，保证框与照片严格对齐。
- `MainActivity`：CameraX 绑定、权限、质量门控、单线程 worker 调度；无 ViewModel/DI，Activity 直接驱动。

推理关键约束：

- 每个推理器持有独享单线程 executor：模型创建、推理、关闭必须在同一后台线程；`TensorBuffer` 创建一次复用且先于模型关闭；加载后 warm-up 一次。
- LiteRT `Environment` 为进程级单例；GPU 初始化失败自动回退 CPU，`acceleratorName` 反映实际后端。
- 推理只在后台线程，UI 更新统一 `runOnUiThread`。
- 模型 asset 首次使用复制到 `noBackupFilesDir`（临时文件 + rename），按版本命名。

## 模型配置（换模型不改代码）

运行时只读取 `app/src/main/assets/model_config.json`。`model_config_ppe.json`、`model_config_coco.json`、`model_config_ppe_tflite.json` 是模板，不会被自动加载；切换时覆盖 `model_config.json`（或改 `ModelConfig.load` 的 assetName）。

| 字段 | 取值与作用 |
|---|---|
| `runtime` | `litert` / `onnxruntime`，决定使用哪个后端 |
| `outputFormat` | `end2end`（YOLO26，无 NMS）/ `yolov8`（需 NMS） |
| `outputCoordinates` | `pixels` / `normalized` |
| `inputLayout` | `nchw` / `nhwc` |
| `normalize` | 0..1 或 0..255 归一化 |

**更换模型内容时必须递增 `modelVersion`**：缓存文件名为 `<modelVersion>-<modelFile>`，同名复用旧缓存（另有 asset 大小比对兜底，但同大小内容变更无法识别）。

标签文件格式为 `{"类别名": 索引}`。新增危险类别时同步更新 `OverlayView.DANGER_LABELS`（红框着色）和 `scenes/construction.json` 的类别集合。

## PPE 判定语义（`PpeRules`）

- 以 person 框为基准：helmet/head 用中心点是否落在 person 框内；vest/no_vest 用与 person 框交叠比 > 0.2。
- 有负类证据（head / no_vest）→ `CONFIRMED`；只有 person 且无任何 PPE 证据 → `SUSPECTED`（置信度 0.5，交人工复核）；模型完全不含 PPE 类别 → `UNKNOWN`，不做误报。
- 结果仅辅助提示、不自动定责；低置信度必须人工复核。

## 构建兼容性（勿随意升级）

- AGP 9.3.3 内置 Kotlin 2.2.0（未应用 Kotlin 插件）。LiteRT 锁 2.2.0：2.3.0+ 的 API jar 使用 Kotlin 2.4.0 metadata，当前无法读取。
- LiteRT 2.2.0 + AGP 9 依赖 `gradle.properties` 的 `android.uniquePackageNames=false`；升级到 LiteRT 2.3.0+ 后应移除。
- ONNX Runtime 1.32.0 以本地 AAR 引入（`app/libs/onnxruntime-android-1.32.0.aar`）；AAR 不随仓库分发，由 `scripts/fetch_assets.*` 下载。
- `noCompress += ["tflite", "onnx"]` 保证模型可直接 mmap，勿移除。
- AGP 9 新 DSL：`compileSdk { version = release(37) }`、release 用 `optimization { enable = false }`；compile/target SDK 37、minSdk 24、Java 11、Gradle 9.5.0。

## 仓库约定

- 文档与回答使用中文；代码标识符用英文。
- `.agents/`、`.claude/` 为本地技能目录，已加入 `.gitignore`，不随仓库分发；如本地存在，不要删除或编辑其内容。
