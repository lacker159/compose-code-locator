# Compose Code Locator · Android Studio Rabbit 3 使用说明

本说明介绍如何安装适配 Android Studio Rabbit 3（`262.*`）的 Compose Code Locator 插件，并在 Android 项目中集成支持完整父子层级展示的 Debug 运行库。

## 1. 下载发布产物

前往本仓库的 [GitHub Releases](https://github.com/lacker159/compose-code-locator/releases) 下载对应版本的产物：

- `compose-code-locator-<version>-offline.zip`：完整离线包，解压后包含：
  - `studio-plugin/compose-code-locator-<version>.zip`（Android Studio 插件）
  - `runtime/locator-runtime-android.aar`（Android Debug 运行库）
  - `runtime/locator-runtime.jar`（协议与模型运行库）
- `compose-code-locator-<version>.zip`：仅包含 Android Studio 插件（只需升级 IDE 插件时可单独下载）。

## 2. 安装 Android Studio 插件

1. 在 Android Studio 打开 **Settings → Plugins**。
2. 点击右上角齿轮图标 → **Install Plugin from Disk…**。
3. 选择 `compose-code-locator-<version>.zip`，安装完成后重启 Android Studio。

## 3. 集成 Debug 运行库（启用完整布局层级）

> 旧版运行库构建的 Debug APK 仍可使用本插件抓取画面并按窗口分组查看节点；如需在右侧展示完整的 Compose **父子布局层级树**，请替换为本发布包中的 Debug 运行库并重新构建 APK。

1. 将离线包中 `runtime/` 目录下的两个文件复制到应用模块的 `libs/compose-locator/` 目录：
   - `locator-runtime-android.aar`
   - `locator-runtime.jar`
2. 在应用模块的 `build.gradle.kts` 中添加本地 Debug 依赖：

```kotlin
dependencies {
    debugImplementation(files(
        "libs/compose-locator/locator-runtime-android.aar",
        "libs/compose-locator/locator-runtime.jar",
    ))
}
```

如果项目使用 Groovy 语法的 `build.gradle`：

```groovy
dependencies {
    debugImplementation files(
        'libs/compose-locator/locator-runtime-android.aar',
        'libs/compose-locator/locator-runtime.jar'
    )
}
```

3. 避免重复引入运行库：
   - 移除或替换原有的远程 `locator-runtime-android`、`locator-runtime` 依赖，确保 Debug 包只打入一份运行库。
   - 如果项目通过自定义 Gradle 插件自动注入远程运行时依赖，请先关闭该自动注入开关。
   - 保留原有的编译器插件、源码索引生成和 Compose 相关配置。

## 4. 验证使用

1. 重新构建并安装 Debug APK 到已连接的 Android 设备。
2. 在 Android Studio 中打开 **Compose Code Locator** 工具窗口，选择设备并点击「抓取」。
3. 抓取成功后：
   - 左侧可缩放画面并点击任意区域定位对应 Compose 节点。
   - 右侧上方按窗口展示 **布局层级** 树，选中节点即可在下方查看节点属性并跳转源码。

## 5. 后续通过 GitHub Actions 发包

本仓库的 `.github/workflows/rabbit3-release.yml` 会在推送 `rabbit3-v*` 标签时自动构建并发布 GitHub Release：

1. 确保 `studio-plugin/build.gradle.kts` 与 `studio-plugin/src/main/resources/META-INF/plugin.xml` 中的 `<version>` 与目标版本号一致（例如 `0.1.4-rabbit3-local.4`）。
2. 在 `main` 分支打对应标签并推送：

```bash
git tag rabbit3-v<version>
git push origin rabbit3-v<version>
```

流水线执行完成后，会自动在 Releases 页面生成插件 ZIP、离线包和 `SHA256SUMS`。
