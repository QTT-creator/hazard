# ONNX Runtime Android AAR

本目录的 `onnxruntime-android-1.32.0.aar` 约 57MB，**不随仓库分发**。

获取方式：在仓库根目录运行：

```bash
# WSL / macOS / Linux
bash scripts/fetch_assets.sh
```

```powershell
# Windows PowerShell
powershell -ExecutionPolicy Bypass -File scripts\fetch_assets.ps1
```

- 来源：Maven Central（备用阿里云镜像）
- 许可：MIT
- SHA256：`8e8dbb412ed4939675a157702f0c1e3621b436a645af7f7244536ac20bfad628`
- 期望路径：`app/libs/onnxruntime-android-1.32.0.aar`

若下载失败，可手动下载后放到本目录，再运行校验：

```bash
bash scripts/fetch_assets.sh --verify-only
```
