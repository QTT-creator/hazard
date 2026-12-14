# GitHub 发布操作说明

> 版本：v1.0　日期：2026-12-10  
> 状态：操作手册（发布前文件已落地，git 提交/推送尚未执行）  
> 目标：将 `hazard` 项目首次发布为**公开** GitHub 仓库，代码采用 **Apache-2.0**；ONNX Runtime AAR、YOLO 模型与 SHWD 样图**不随仓库分发**，由脚本获取并校验。  
> 关联：`docs/01-技术方案.md`、`docs/02-预研结果.md`、`docs/03-数据与训练迭代方案.md`。

## 0. 当前状态

| 项 | 现状 |
|---|---|
| Git 仓库 | 已 `git init`，0 次提交，分支 `master`，无远端 |
| GitHub CLI | 未安装；`winget` 可用；Git Credential Manager 与 OpenSSH 可用 |
| Git 身份 | `Terry <qttyau1123@163.com>`（公开仓库会暴露该邮箱） |
| 待提交规模 | `.gitignore` 已就位，模型/AAR/技能目录/IDE 将被忽略；`scripts/` 与文档已创建 |
| 暂存区 | `LICENSE`、`NOTICE`、`.gitattributes`、`README.md` 暂存区仍是 0 行旧版本，提交前需重新 `git add` |
| 密钥扫描 | 未发现 `.jks`、`.keystore`、`.env`、`google-services.json` 等敏感文件 |
| 现有许可证 | 已创建 `LICENSE`（Apache-2.0）、`NOTICE`、`README.md`（工作区） |
| 测试图片 | `app/src/main/assets/test/*.jpg` 来自 SHWD，许可不明确，已加入 `.gitignore` |

大文件与校验和（用于 `scripts/assets.lock.json`）：

| 文件 | 字节数 | SHA256 |
|---|---|---|
| `app/libs/onnxruntime-android-1.32.0.aar` | 59,335,382 | `8e8dbb412ed4939675a157702f0c1e3621b436a645af7f7244536ac20bfad628` |
| `app/src/main/assets/ppe_yolov8.onnx` | 12,272,535 | `acb83e8c9d17eb56cd3d3d343291d753f62cbed150ff8c983ff9b6211d1c836c` |
| `app/src/main/assets/yolo26n_int8w.tflite` | 3,349,280 | `7e38138140fada47534e1a8b409f9a7f66913c4fd0d65fc374de9a160f677357` |

AAR 下载源已验证（均返回 200，59,335,382 字节）：

- Maven Central：`https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.32.0/onnxruntime-android-1.32.0.aar`
- 阿里云镜像：`https://maven.aliyun.com/repository/central/com/microsoft/onnxruntime/onnxruntime-android/1.32.0/onnxruntime-android-1.32.0.aar`

## 1. 发布前决策确认

- [ ] 仓库名：`hazard`（若被占用，改用 `hazard-android` 或 `hazard-identification`）
- [ ] 可见性：Public
- [ ] 代码许可证：Apache-2.0
- [ ] 版权人：`Terry`（如需改为其他名称，先修改 `LICENSE` 与 `NOTICE`）
- [ ] AAR、模型、SHWD 样图不随仓库分发
- [ ] `.agents/`、`.claude/` 全部忽略
- [ ] 公开提交使用 GitHub noreply 邮箱（推荐）

## 2. 文件调整

### 2.1 重写 `.gitignore`

用以下内容替换根目录 `.gitignore`：

```gitignore
# Android / Gradle / IDE
.gradle/
build/
app/build/
.kotlin/
captures/
.externalNativeBuild/
.cxx/
local.properties
*.iml
.idea/
.DS_Store
Thumbs.db

# Local AI skills (not part of the app; .claude/skills is a junction)
.agents/
.claude/

# Binary dependencies fetched by scripts/fetch_assets.*
app/libs/*.aar
app/src/main/assets/*.onnx
app/src/main/assets/*.tflite
app/src/main/assets/test/

# Signing / secrets
*.jks
*.keystore
keystore.properties
.env
*.pem
*.p12

# Build outputs
*.apk
*.aab
*.ap_
*.dex

# Python training artifacts (future training/)
training/.venv/
training/data/
training/runs/
training/weights/
__pycache__/
.pytest_cache/
*.pt
*.onnx
*.tflite
*.engine
*.log
```

说明：

- `*.onnx` / `*.tflite` 为全局忽略，未来训练产物也不会误提交。
- `labels/*.json`、`scenes/*.json`、`model_config*.json` 仍正常入库。
- `app/src/main/assets/test/` 整目录忽略，样图由 fetch 脚本按需复制。

### 2.2 新增 `.gitattributes`

```
* text=auto
gradlew text eol=lf
*.sh text eol=lf
*.bat text eol=crlf
*.ps1 text eol=crlf
*.jar binary
*.aar binary
*.onnx binary
*.tflite binary
*.jpg binary
*.jpeg binary
*.png binary
*.webp binary
```

`gradlew` 必须保持 LF，否则在 Linux/macOS 克隆后可能无法执行。

### 2.3 新增 `LICENSE`

使用 Apache-2.0 官方全文，并在末尾追加版权行：

```bash
# Git Bash / WSL
curl -L https://www.apache.org/licenses/LICENSE-2.0.txt -o LICENSE
printf '\nCopyright 2026 Terry\n' >> LICENSE
```

```powershell
# PowerShell
Invoke-WebRequest -Uri https://www.apache.org/licenses/LICENSE-2.0.txt -OutFile LICENSE
Add-Content -Path LICENSE -Value "`nCopyright 2026 Terry"
```

### 2.4 新增 `NOTICE`

```text
hazard — 工地危险因素识别 Android App
Copyright 2026 Terry

本产品包含或依赖以下第三方组件：

- AndroidX、CameraX、Material Components
  许可证：Apache License 2.0

- LiteRT（Google AI Edge）
  许可证：Apache License 2.0

- ONNX Runtime
  许可证：MIT
  说明：onnxruntime-android AAR 不随本仓库分发，由 scripts/fetch_assets.* 从 Maven Central 下载。

- Ultralytics YOLO
  许可证：AGPL-3.0
  说明：训练/导出工具与模型权重不随本仓库分发。

- Arm YOLO26n INT8 权重
  许可证：AGPL-3.0
  说明：模型不随本仓库分发；来源 https://huggingface.co/Arm/yolo26n-int8w-litert

- camthink PPE YOLOv8 权重
  许可证：未明确
  说明：模型不随本仓库分发；来源信息见 docs/02-预研结果.md。

- SHWD（Safety Helmet Wearing Dataset）样图
  许可证：未明确
  说明：样图不随本仓库分发，使用者需自行确认许可。
```

### 2.5 新增 `README.md`

README 至少包含以下章节与内容：

1. **标题与一句话简介**：工地危险因素识别 Android App，CameraX 抓拍/相册选图 → 端侧 YOLO 推理 → 画框 → PPE 三态判定。
2. **重要提示（首屏）**：
   > 本仓库不包含 ONNX Runtime AAR、YOLO 模型和 SHWD 样图。克隆后请先运行 `scripts/fetch_assets.ps1`（Windows）或 `scripts/fetch_assets.sh`（WSL/macOS/Linux），否则无法编译或推理。
3. **功能**：抓拍识别、相册识别、LiteRT/ONNX Runtime 双后端、PPE 规则（确认/疑似/无法判定）、离线端侧。
4. **技术栈**：Kotlin、XML ViewBinding、CameraX 1.7、LiteRT 2.2、ONNX Runtime 1.32、YOLOv8/YOLO26、AGP 9.3.3。
5. **目录结构**：`app/`、`docs/`、`scripts/`、`gradle/`。注明 `docs/03` 是训练迭代方案，`training/` 工程尚未创建。
6. **快速开始**：
   - 环境：Android Studio（推荐，使用内置 JDK）、Android SDK 37、minSdk 24。
   - 运行 `scripts/fetch_assets.ps1` 或 `scripts/fetch_assets.sh`。
   - 打开工程或执行 `./gradlew assembleDebug`。
   - 安装：`adb install -r app/build/outputs/apk/debug/app-debug.apk`。
   - 识别测试：
     - 若 fetch 时提供了样图源目录：`adb shell am start -n com.qin.hazard/.MainActivity --es image asset:test/shwd_6.jpg`
     - 也可在 App 内点击“相册识别”选择任意图片（无需存储权限）。
7. **模型配置**：`app/src/main/assets/model_config.json` 字段表；`modelVersion` 更换模型时必须递增。
8. **不随仓库分发的资产**：AAR、`ppe_yolov8.onnx`、`yolo26n_int8w.tflite`、`assets/test/`；获取方式、SHA256、许可。
9. **隐私与限制**：端侧推理、不联网；预研 Demo，不替代监管；无真实工地数据。
10. **许可证**：Apache-2.0；第三方声明见 `NOTICE`。
11. **文档链接**：`docs/01`、`docs/02`、`docs/03`。

### 2.6 新增 `scripts/assets.lock.json`

```json
{
  "version": 1,
  "defaultModel": "app/src/main/assets/ppe_yolov8.onnx",
  "assets": [
    {"path":"app/libs/onnxruntime-android-1.32.0.aar","size":59335382,"sha256":"8e8dbb412ed4939675a157702f0c1e3621b436a645af7f7244536ac20bfad628","kind":"aar","required":true,"license":"MIT","source":"Maven Central / Aliyun mirror","urls":["https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.32.0/onnxruntime-android-1.32.0.aar","https://maven.aliyun.com/repository/central/com/microsoft/onnxruntime/onnxruntime-android/1.32.0/onnxruntime-android-1.32.0.aar"]},
    {"path":"app/src/main/assets/ppe_yolov8.onnx","size":12272535,"sha256":"acb83e8c9d17eb56cd3d3d343291d753f62cbed150ff8c983ff9b6211d1c836c","kind":"model","required":false,"license":"未明确（camthink）","source":"camthink.ai（见 docs/02-预研结果.md）","urls":[]},
    {"path":"app/src/main/assets/yolo26n_int8w.tflite","size":3349280,"sha256":"7e38138140fada47534e1a8b409f9a7f66913c4fd0d65fc374de9a160f677357","kind":"model","required":false,"license":"AGPL-3.0","source":"https://huggingface.co/Arm/yolo26n-int8w-litert","urls":[]}
  ]
}
```

说明：每个资产对象占一行，便于 shell 脚本在无 Python/jq 的环境下解析；修改时保持字段名与“一行一对象”格式。模型标记为 `required: false`，保证没有模型时仍可编译；默认模型缺失时脚本会给出警告，`--require-models` 模式下则以非 0 退出。

### 2.7 新增 `scripts/fetch_assets.ps1` 与 `scripts/fetch_assets.sh`

两个脚本行为一致：

- 读取 `scripts/assets.lock.json`。
- **AAR**：
  - 缺失时依次尝试 Maven Central、阿里云镜像下载到临时文件。
  - 用 SHA256 校验后移动到 `app/libs/onnxruntime-android-1.32.0.aar`。
  - 已存在但哈希不匹配时报错，不覆盖。
- **模型**：
  - 从 `-SourceDir`（PowerShell）或 `$HAZARD_ASSET_SOURCE` / `--source-dir`（shell）指定目录复制。
  - 本地源目录布局：
    ```text
    <asset-source>/
    ├── onnxruntime-android-1.32.0.aar   # 可选，脚本可自动下载
    ├── ppe_yolov8.onnx
    ├── yolo26n_int8w.tflite
    └── test/
        ├── shwd_2.jpg
        ├── shwd_4.jpg
        ├── shwd_5.jpg
        ├── shwd_6.jpg
        ├── shwd_7.jpg
        ├── shwd_8.jpg
        ├── shwd_10.jpg
        └── test1.jpg
    ```
  - 模型缺失时打印“期望路径 + 来源 + 许可”，默认只警告；`--require-models` 仅对默认模型缺失以非 0 退出。
  - 若源目录存在 `test/`，复制 `*.jpg` 到 `app/src/main/assets/test/`（该目录已被 gitignore）。
- **校验模式**：`--verify-only` / `-VerifyOnly` 只校验已有文件的 SHA256，不下载、不复制。
- **退出码**：`0` 成功（允许模型缺失）；`2` 必需资产缺失或校验失败；`3` 下载/网络失败。

PowerShell 用法：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\fetch_assets.ps1
powershell -ExecutionPolicy Bypass -File scripts\fetch_assets.ps1 -SourceDir D:\hazard-assets
powershell -ExecutionPolicy Bypass -File scripts\fetch_assets.ps1 -VerifyOnly
powershell -ExecutionPolicy Bypass -File scripts\fetch_assets.ps1 -SourceDir D:\hazard-assets -RequireModels
```

WSL/macOS/Linux 用法：

```bash
bash scripts/fetch_assets.sh
HAZARD_ASSET_SOURCE=/mnt/d/hazard-assets bash scripts/fetch_assets.sh
bash scripts/fetch_assets.sh --verify-only
bash scripts/fetch_assets.sh --source-dir /mnt/d/hazard-assets --require-models
```

### 2.8 新增 `app/libs/README.md`

```markdown
# ONNX Runtime Android AAR

本目录的 `onnxruntime-android-1.32.0.aar` 约 57MB，**不随仓库分发**。

获取方式：在仓库根目录运行：

```bash
bash scripts/fetch_assets.sh          # WSL/macOS/Linux
```
```powershell
powershell -ExecutionPolicy Bypass -File scripts\fetch_assets.ps1
```

- 来源：Maven Central / 阿里云镜像
- 许可：MIT
- SHA256：`8e8dbb412ed4939675a157702f0c1e3621b436a645af7f7244536ac20bfad628`
```

### 2.9 更新 `CLAUDE.md`、`AGENTS.md`、`docs/02`

- `CLAUDE.md` 与 `AGENTS.md` 的“仓库约定”：
  - 将“`.agents/skills/` 是随仓库携带的技能库……”改为：
    > `.agents/`、`.claude/` 为本地技能目录，已加入 `.gitignore`，不随仓库分发；如本地存在，不要删除或编辑其内容。
  - 修正 `AGENTS.md` 中 `.Codex/skills` 的笔误。
- `CLAUDE.md` / `AGENTS.md` 的 ONNX Runtime 说明：
  > ONNX Runtime 1.32.0 以本地 AAR 引入（`app/libs/onnxruntime-android-1.32.0.aar`）；AAR 不随仓库分发，由 `scripts/fetch_assets.*` 下载。
- `CLAUDE.md` / `AGENTS.md` 的测试命令：
  > 仓库不含 `assets/test/` 样图；运行 fetch 脚本时如提供样图源目录会复制到 `assets/test/`；也可在 App 内用相册选图。
- `docs/02-预研结果.md` 的“附：Demo 使用说明”：
  - 在构建命令前增加 fetch 步骤。
  - 说明 `asset:test/*` 样图需由 fetch 脚本从本地 SHWD 样图目录复制，或使用相册选图。

### 2.10 可选：在 `app/build.gradle.kts` 增加 AAR 缺失提示

在 `app/build.gradle.kts` 的 `android { ... }` 块之后、`dependencies { ... }` 之前加入：

```kotlin
tasks.named("preBuild") {
    val aar = layout.projectDirectory.file("libs/onnxruntime-android-1.32.0.aar")
    doFirst {
        check(aar.asFile.exists()) {
            "ONNX Runtime AAR is missing: run scripts/fetch_assets.ps1 (Windows) or scripts/fetch_assets.sh (WSL/macOS/Linux) first."
        }
    }
}
```

说明：路径必须放在 `tasks.named("preBuild")` 块内作为局部变量，避免 `doFirst` 闭包捕获脚本对象导致 Gradle 配置缓存（`org.gradle.configuration-cache=true`）报错；该检查在任务执行阶段进行。提示使用英文，避免 Windows 控制台中文编码乱码。

### 2.11 测试图片策略

`app/src/main/assets/test/*.jpg` 来自 SHWD，许可不明确，**默认不入库**。如后续确认许可，可单独提交并在 README 中注明来源；在此之前由 fetch 脚本从本地目录复制，保持 `.gitignore` 忽略。

## 3. Git 与 GitHub 操作

> **两种方式任选其一**：推荐使用 Android Studio 图形界面（见 3.7），无需命令行；3.1–3.6 为命令行流程，供参考或排错。

### 3.1 提交前预览

在仓库根目录执行：

```bash
git add -n .
git status --short
```

预期：不出现 `.agents/`、`.claude/`、`.idea/`、`.kotlin/`、`app/libs/*.aar`、`*.onnx`、`*.tflite`、`app/src/main/assets/test/`、`local.properties`。

也可用 `git check-ignore` 抽查：

```bash
git check-ignore -v .agents .claude .idea .kotlin \
  app/libs/onnxruntime-android-1.32.0.aar \
  app/src/main/assets/ppe_yolov8.onnx \
  app/src/main/assets/yolo26n_int8w.tflite \
  app/src/main/assets/test/shwd_6.jpg
```

### 3.2 （推荐）改用 GitHub noreply 邮箱

公开仓库会暴露提交邮箱。首次提交前执行：

```powershell
winget install --id GitHub.cli
# 安装后重开终端，使 gh 进入 PATH
gh auth login
```

登录后获取 noreply 地址并配置：

```bash
gh api user --jq '"\(.id)+\(.login)@users.noreply.github.com"'
git config user.email "<上一步输出>"
```

如不在意邮箱公开，可跳过本节。

### 3.3 首次提交并改主分支名

```bash
git add .
git status --short
# 确认无误后：
git commit -m "Initial commit: 工地危险因素识别 Android App" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
git branch -M main
```

`git status --short` 在提交前应只显示预期文件；如出现大文件或技能目录，停止并检查 `.gitignore`。

### 3.4 创建公开仓库并推送

```bash
gh repo create hazard --public --source=. --remote=origin --push \
  --description "工地危险因素识别 Android App：CameraX + LiteRT/ONNX Runtime 端侧 YOLO 推理与 PPE 三态规则判定"
```

若仓库名被占用，改用：

```bash
gh repo create hazard-android --public --source=. --remote=origin --push
```

### 3.5 不使用 gh 的替代方式

1. 在 GitHub 网页创建**空**仓库（不要勾选 README、.gitignore、LICENSE）。
2. 在本地执行：

```bash
git remote add origin https://github.com/<你的用户名>/hazard.git
git push -u origin main
```

首次推送会由 Git Credential Manager 弹出登录或令牌输入；令牌需要 `repo` 权限。

### 3.6 可选：仓库信息

```bash
gh repo edit --add-topic android,kotlin,yolo,ppe,camerax,onnxruntime,litert,on-device-ai
```

### 3.7 Android Studio 图形界面操作（推荐）

不需要安装 `gh` 或使用命令行；方式 A 全程在 Android Studio 内完成，方式 B 仅需在 GitHub 网页创建空仓库。不同版本菜单名称略有差异。

#### 3.7.1 前提

- `File → Settings → Version Control → Git` 中 Git 可执行文件路径有效，点击 **Test** 显示版本号。
- 仓库内容与 `.gitignore` 均在工作区；`.gitignore` 已生效（未跟踪文件按规则忽略）。

#### 3.7.2 修正暂存区并暂存全部文件

如果暂存区仍是之前 0 行的旧版本（`.gitattributes`、`LICENSE`、`NOTICE`、`README.md`），需要重新暂存：

1. 打开 **Project** 视图（`Alt+1`），右键项目根目录 `hazard` → **Git → Add**（或 **Add to VCS**）。该操作会按 `.gitignore` 排除 AAR、模型、技能目录与 `assets/test/`，并把上述 4 个文件刷新为工作区最新内容。
2. 打开 **Commit** 工具窗口（`Alt+0`，或 `View → Tool Windows → Commit`），检查列表：
   - **应出现**：`.gitignore`、`.gitattributes`、`LICENSE`、`NOTICE`、`README.md`、`AGENTS.md`、`CLAUDE.md`、`docs/`、`scripts/`、`app/libs/README.md`、源码、资源、Gradle wrapper。
   - **不应出现**：`.agents/`、`.claude/`、`.idea/`、`.kotlin/`、`local.properties`、`app/libs/*.aar`、`*.onnx`、`*.tflite`、`app/src/main/assets/test/`。
3. 依次点开 `.gitattributes`、`LICENSE`、`NOTICE`、`README.md`，确认 Diff 预览有内容；若显示为空，右键 → **Unstage**，再重新勾选或再执行一次 **Git → Add**。
4. 若右键根目录找不到 **Git → Add**：在 Commit 窗口工具栏启用 **Show Unversioned Files**，勾选全部应提交文件；或在 Project 视图逐个右键 → **Git → Add**。

#### 3.7.3 首次提交

在 Commit 窗口输入：

```text
Initial commit: 工地危险因素识别 Android App
```

点击 **Commit**（不要点 **Commit and Push**，此时分支名还没有改成 `main`）。

#### 3.7.4 把 master 改名为 main

- 点击右下角状态栏 **Git: master** → 分支列表 → 右键 `master` → **Rename...** → 输入 `main`；或
- 打开 **Git** 工具窗口（`Alt+9`）→ **Branches** → **Local** → 右键 `master` → **Rename**。

#### 3.7.5 配置 GitHub 账号

1. `File → Settings → Version Control → GitHub` → 点击 `+`：
   - **Sign in with GitHub**：浏览器授权；或
   - **Use token**：粘贴 GitHub Personal Access Token（需要 `repo` 权限）。
2. 若设置中没有 GitHub 选项：`Settings → Plugins → Marketplace` 安装 **GitHub** 插件。
3. 使用 HTTPS 推送时，Git Credential Manager 也可能弹出登录/令牌输入，按提示完成。

#### 3.7.6 创建公开仓库并推送

**方式 A（Android Studio 内直接分享）**

1. 菜单 **Git → GitHub → Share Project on GitHub**（旧版路径：`VCS → Import into Version Control → Share Project on GitHub`）。
2. 登录 GitHub，仓库名填 `hazard`，可见性选择 **Public**（若对话框没有可见性选项，创建后在 GitHub 仓库 Settings 改为 Public）。
3. 填写描述，点击 **Share / Push**。
4. 若 `hazard` 已被占用，改用 `hazard-android` 或 `hazard-identification`。

**方式 B（网页建空仓库 + Android Studio 推送，更可控）**

1. 在 GitHub 网页 **New repository**：名称 `hazard`、可见性 **Public**，**不要**勾选 README、.gitignore、License（保持空仓库）。
2. 复制仓库地址 `https://github.com/<你的用户名>/hazard.git`。
3. 回到 Android Studio：**Git → Manage Remotes...** → `+` → Name 填 `origin`，URL 粘贴上面的地址 → **OK**。
4. 菜单 **Git → Push...**（`Ctrl+Shift+K`）→ 选择 `origin`、分支 `main` → **Push**。
5. 首次推送如提示认证，按提示登录 GitHub 或输入令牌。

#### 3.7.7 验证

- **Git** 工具窗口 → **Log**：应看到 `Initial commit`。
- **Branches**：本地与远端分支均为 `main`。
- 打开 GitHub 仓库页面：
  - 仓库为 Public；
  - README、LICENSE 正常显示；
  - 文件列表中没有 `.agents/`、`.claude/`、`.idea/`、AAR、模型、`assets/test/`。

#### 3.7.8 关于提交邮箱

当前 Git 邮箱为 `qttyau1123@163.com`，公开仓库会显示在提交记录中。Android Studio 通常不提供修改 Git 用户邮箱的界面；如介意，可编辑 `C:\Users\qin\.gitconfig` 中 `[user]` 的 `email` 为 GitHub noreply 地址，或跳过此步。

## 4. 推送后验证

### 4.1 禁止文件检查

```bash
git ls-files | grep -E '^(\.agents|\.claude|\.idea|\.kotlin|build|app/build)/' \
  || echo "OK: no local/tool dirs"

git ls-files | grep -E '(\.aar|\.onnx|\.tflite)$|^local\.properties$|^app/src/main/assets/test/' \
  || echo "OK: no large/local assets"
```

两条都应输出 `OK`。

### 4.2 仓库体积与最大文件

```bash
git count-objects -vH
git ls-files -z | xargs -0 du -k | sort -rn | head -10
```

预期：最大文件为 `gradle/wrapper/gradle-wrapper.jar`（约 45KB）、文档与图标；仓库应在几 MB 以内。

### 4.3 全新克隆验证

```bash
git clone https://github.com/<你的用户名>/hazard.git /tmp/hazard-clone
cd /tmp/hazard-clone

# Windows Git Bash:
powershell -ExecutionPolicy Bypass -File scripts/fetch_assets.ps1 -SourceDir <模型/样图目录>
# 或 WSL/macOS/Linux:
# HAZARD_ASSET_SOURCE=<模型/样图目录> bash scripts/fetch_assets.sh

./gradlew assembleDebug
```

说明：

- 若只验证构建，可只获取 AAR；模型缺失时脚本默认只警告。
- 命令行无 SDK 路径时，设置 `ANDROID_HOME` 或创建 `local.properties`（Android Studio 打开工程会自动生成）。
- 期望产物：`app/build/outputs/apk/debug/app-debug.apk`。

### 4.4 App 端验证（可选）

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.qin.hazard/.MainActivity --es image asset:test/shwd_6.jpg
```

前提：fetch 时已从本地样图目录复制 `test/` 图片；否则改用 App 内“相册识别”。

### 4.5 GitHub 页面检查

- README 正常渲染，首屏可见“先运行 fetch_assets”的提示。
- License 被识别为 Apache-2.0。
- 仓库为 Public，文件列表中无 `.agents/`、`.claude/`、`.idea/`、AAR、模型、`assets/test/`。
- `NOTICE` 中第三方许可说明完整。

## 5. 排错

| 现象 | 原因 | 处理 |
|---|---|---|
| `git add -n .` 仍出现 `.claude/skills/...` | `.gitignore` 未生效或路径写错 | 确认 `.claude/` 在 `.gitignore`；`git check-ignore -v .claude` |
| 提交中出现 58MB AAR | 忽略了 `app/libs/*.aar` 但已 `git add -f` | `git rm --cached app/libs/*.aar` 后重新提交；若已推送，删除远端仓库重建 |
| `gradlew` 在 macOS/Linux 无执行权限 | 行尾或权限问题 | 确认 `.gitattributes` 的 `gradlew text eol=lf`；`chmod +x gradlew` 后提交权限位 |
| AAR 下载失败 | 网络/镜像不可用 | 手动下载 URL 放入 `app/libs/`，运行 `--verify-only` 校验；或换阿里云镜像 |
| AAR SHA256 不匹配 | 下载不完整或被替换 | 删除文件重新下载；核对 `assets.lock.json` 中的哈希 |
| 模型缺失导致运行时“模型加载失败” | 仓库不包含模型 | 用 `-SourceDir` 指向本地模型目录重新 fetch；或修改 `model_config.json` 指向已有模型 |
| `gh` 安装后命令不存在 | PATH 未刷新 | 关闭并重开终端；或使用 `gh` 的绝对路径 |
| `gh auth login` 无浏览器 | 终端环境限制 | 选择粘贴 token 的方式，或改用网页创建仓库 + `git push` |
| `push` 提示 403/认证失败 | 令牌权限不足/账号无仓库权限 | 重新登录，确保 `repo` 权限；检查远端地址 |
| 推送后仓库体积过大 | 误提交模型/AAR/技能库 | 首次发布可直接删除远端仓库重建；后续用 `git rm --cached` + 历史清理工具 |
| GitHub 页面未识别 License | LICENSE 不是标准 Apache-2.0 全文 | 重新下载官方全文，勿删改正文 |
| Windows 下 `powershell -File` 被策略阻止 | ExecutionPolicy 限制 | 使用命令中的 `-ExecutionPolicy Bypass`，或改用 `bash scripts/fetch_assets.sh` |
| Android Studio 的 Commit 窗口看不到 `.gitignore`/`scripts/` | 未启用显示未跟踪文件 | 在 Commit 窗口工具栏勾选 **Show Unversioned Files**，或在 Project 视图右键 → **Git → Add** |
| 右键项目根目录没有 `Git → Add` | 菜单版本差异/目录已跟踪 | 用 Commit 窗口勾选全部应提交文件；或在 Project 视图逐个右键 → **Git → Add** |
| `Settings` 中没有 GitHub 选项 | GitHub 插件未安装 | `Settings → Plugins → Marketplace` 安装 GitHub 插件 |
| 找不到 `Share Project on GitHub` | 版本菜单路径不同 | 用 `VCS → Import into Version Control → Share Project on GitHub`，或改用 3.7.6 方式 B |
| 分支列表没有 Rename | 入口差异 | 右下角 `Git: master` 右键分支，或 `Git` 工具窗口 → `Branches → Local` 右键 `master` → `Rename` |
| 推送后发现仓库是 Private | 分享对话框未设置可见性 | GitHub 仓库 `Settings → Danger Zone → Change visibility → Public` |

## 6. 附录

### 6.1 资产来源与许可

| 资产 | 来源 | 许可 | 是否入库 |
|---|---|---|---|
| ONNX Runtime AAR | Maven Central / 阿里云 | MIT | 否（脚本下载） |
| `ppe_yolov8.onnx` | camthink.ai（见 docs/02） | 未明确 | 否 |
| `yolo26n_int8w.tflite` | `https://huggingface.co/Arm/yolo26n-int8w-litert` | AGPL-3.0 | 否 |
| SHWD 样图 | `https://github.com/njvisionpower/Safety-Helmet-Wearing-Dataset` | 未明确 | 否 |
| LiteRT / CameraX / AndroidX | Google Maven | Apache-2.0 | 由 Gradle 拉取 |
| Ultralytics | PyPI / GitHub | AGPL-3.0 | 训练工程未来引入，不入库 |

### 6.2 相关链接

- Apache License 2.0：<https://www.apache.org/licenses/LICENSE-2.0>
- GitHub CLI 安装：<https://cli.github.com/>
- GitHub 大文件限制：<https://docs.github.com/en/repositories/working-with-files/managing-large-files/about-large-files-on-github>
- Git Credential Manager：<https://github.com/git-ecosystem/git-credential-manager>

### 6.3 发布后建议

- 在 GitHub 仓库设置中开启 Secret Scanning（公开仓库免费）与 Dependabot alerts。
- 定期运行 `git ls-files | grep -E '\.(aar|onnx|tflite)$'` 确认没有大文件误入库。
- 若后续把 `training/` 工程提交，先确认 `training/data/`、`training/runs/`、`*.pt` 等仍被忽略。
- 若模型许可后续明确，可评估是否通过 GitHub Releases 分发（仍需遵守对应许可证）。
