# 手表股票推送（HonorWatchStockPush）

极简零依赖 Android 应用源码，用于定时抓取腾讯财经实时股票行情并发送到系统通知栏，配合「荣耀运动健康」同步至荣耀手表 5 查看。

## 如何生成可安装的 APK

### 方式一：GitHub Actions 云端自动编译（无需安装 Android Studio）
1. 在 GitHub 新建一个私有或公开仓库，将本压缩包解压后的全部文件（包含 `.github/workflows/build-apk.yml`）上传到仓库根目录。
2. 进入仓库的 **Actions** 页面，等待 `Build Android APK` 任务运行完成（约 1-2 分钟）。
3. 点击该次运行记录，在底部 **Artifacts** 处下载 `HonorWatchStockPush-APK`，解压即可得到 `app-debug.apk` 安装到手机。

### 方式二：本地 Android Studio 编译
1. 用 Android Studio 打开解压后的根目录。
2. 等待 Gradle Sync 完成，点击顶部菜单 `Build -> Build Bundle(s) / APK(s) -> Build APK(s)` 即可生成 APK。

## 手机与荣耀手表 5 配置
1. 安装 APK 后打开，授予通知权限，填写自选股（格式 `sh600519=茅台`，每行一条）。
2. 先点「立即抓取并测试推送一条」验证手机通知栏是否弹出。
3. 打开 **荣耀运动健康 -> 荣耀手表 5 -> 消息通知**，勾选「手表股票推送」。
4. 在手机系统电池管理中，将本应用设为「允许后台高耗电 / 不受电池优化限制」。
