### 方式一：GitHub Actions 云端自动编译（无需安装 Android Studio）
1. 在 GitHub 新建一个私有或公开仓库，将本压缩包解压后的全部文件（包含 `.github/workflows/build-apk.yml`）上传到仓库根目录。
2. 进入仓库的 **Actions** 页面，等待 `Build Android APK` 任务运行完成（约 1-2 分钟）。
3. 点击该次运行记录，在底部 **Artifacts** 处下载 `HonorWatchStockPush-APK`，解压即可得到 `app-debug.apk` 安装到手机。
