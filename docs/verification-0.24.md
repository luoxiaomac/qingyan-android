# 轻言 0.24.0 预览版发布文件核验

> 这份记录只适用于 0.24.0。新版文件见[发布说明](release.md)。

检查对象为 [GitHub Release 的 ARM64 安装包和配套源码包](https://github.com/luoxiaomac/qingyan-android/releases/tag/v0.24.0-preview)，对应 [ade642a](https://github.com/luoxiaomac/qingyan-android/commit/ade642a)。本次检查未发现内置的翻译、语音 API 密钥、签名私钥或用户私有配置文件。

| 文件 | SHA-256 |
|---|---|
| qingyan-arm64-preview.apk | `022053612d108f0dfd11534f2fed18962c381a8b56587476aa04c3859855280d` |
| qingyan-source.zip | `0b4e60e15c733de8a832e463acbf7f0b3cd017f1ab07fcadd58faea17cd8677e` |

## 核验方法

1. 从 GitHub 重新下载两个文件和 SHA256SUMS。在 macOS 的下载目录中可运行 `shasum -a 256 -c SHA256SUMS`。这一步只能确认文件和清单一致。
2. 逐项核对 APK 内的 assets/legal/SOURCE.sha256、源码包内的 SOURCE.sha256 和发布标签。清单所列 145 个文件与该标签下的文件逐字节一致。
3. 解包检查 APK 的 34 个条目及配套源码，扫描常见凭据格式、私钥标头、配置文件和可疑字符串，复核接口鉴权与密钥保存逻辑。程序需要使用服务地址和授权请求头名称，这些名称本身不能用于调用服务。
4. 在独立目录中用下载的源码包重新构建。逐项解压比较，仅 META-INF/PREVIEW.RSA 不同，因为独立构建使用了新生成的签名密钥。程序代码、原生库、词库及资源均相同。APK 中的签名证书可公开，签名私钥不随包分发。

检查范围限本次发布文件及其对应源码，未覆盖全部 Git 历史或第三方重新打包的版本。扫描无法排除所有可能的隐藏形式。密钥的本机保存、移除方法与联网范围见[使用手册](../GUIDE.md#隐私与许可)。
