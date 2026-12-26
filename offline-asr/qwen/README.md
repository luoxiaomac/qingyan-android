# Qwen 本机增量听写

完整版 `qingyan-qwen-arm64-preview.apk` 内含两套 ARM64 引擎和选行位图，模型权重按需下载。要求 Android 9 及以上、FP16 和 dotprod 等 CPU 特性。支持 i8mm 时优先使用对应版本。基线库先检查能力，条件不符或安装了轻量版时，完全离线档提供 Paraformer。只有 vivo V2337A / SM8650 采用专门的线程调度。其他设备由系统调度，速度和内存压力需要分别验证。

在「语音输入 → 完全离线」点下载。只接受 Qwen.txt 记录的固定源版本。QwenPack 核对头部指纹后按 `rows.txt` 的位图保留 73,728 行（原始 token ID 从低位起，每字节 8 个）。同步更新词表、合并规则、特殊 ID 和张量偏移。原件和精简文件均按流计算 SHA-256。仅在两份摘要均匹配时将私有临时文件替换为 `voice/qwen-73728.gguf` 并启用。之前已安装的相同精简版可继续使用。用户取消或切换输入框会让本轮听写作废。

## 备用下载

默认沿用「词典与增强 → 下载线路、本地导入与链接」的线路偏好。国内优先时先试 Sufy 和 HF Mirror，再试官方源。官方优先时先试官方源，再试 Sufy 和 HF Mirror。连接失败、传输中断或文件校验失败会从下一条线路重新下载。点取消会停止尝试。

在「语音输入 → 完全离线 → 备用线路与本地导入」可单独指定本次优先使用的线路。三条线路都指向相同版本的 `Qwen3-ASR-0.6B-Q8_0.gguf`，最终可能共用 CDN。

| 下载入口 | 固定版本原件，约 803 MiB |
| --- | --- |
| Sufy 镜像 | [hf-cdn.sufy.com](https://hf-cdn.sufy.com/sakasegawa/Qwen3-ASR-0.6B-GGUF/resolve/e6744a19008a6296a361d58868077101e85d210b/Qwen3-ASR-0.6B-Q8_0.gguf) |
| HF Mirror | [hf-mirror.com](https://hf-mirror.com/sakasegawa/Qwen3-ASR-0.6B-GGUF/resolve/e6744a19008a6296a361d58868077101e85d210b/Qwen3-ASR-0.6B-Q8_0.gguf) |
| Hugging Face | [huggingface.co](https://huggingface.co/sakasegawa/Qwen3-ASR-0.6B-GGUF/resolve/e6744a19008a6296a361d58868077101e85d210b/Qwen3-ASR-0.6B-Q8_0.gguf) |

手机无法直连时，可以用电脑下载上面的原件，复制到手机，点「导入本地 Q8_0 原件（.gguf）」。本地导入失败不会联网重试。只接受上述原件，其他量化版和已精简的文件均不能导入。导入成功后可自行删除原件。

开发验证可将 `QY_QWEN_SOURCE` 指向原件的绝对路径，再执行 `python3 tests/download.py`，在本机模拟前两条线路失败、第三条成功以及本地导入。

## 构建完整版

在项目根目录准备专用源码副本。脚本会在副本内给音频编码器增加分块接口。使用工程 JDK、Android SDK、CMake、Ninja 和 macOS NDK 28.0.13004108。已准备的源码目录可跳过前四条命令。

```sh
git clone --no-checkout https://github.com/nyosegawa/speech.cpp.git build/qwen/src
git -C build/qwen/src checkout --detach d4b53e6091d28e0f127e718aec06eaa433f407dd
git -C build/qwen/src submodule update --init ggml
git -C build/qwen/src/ggml rev-parse HEAD
bash offline-asr/qwen/build.sh
python3 tools/build.py release
(cd build && shasum -a 256 -c QWEN-SHA256SUMS)
```

二进制摘要对应本机试验环境。换编译器或修改后端后需要核对产物与真机表现。默认按 8 秒注意力窗口编码，缓存完整卷积块，较早尝试计算候选断句。最终切点和草稿仍需验证。启动时重排 Q8 权重，空闲约一分钟解绑。模型文件、依赖源码树、编译产物、密钥均不在源码归档中。

speech.cpp 和 ggml 适用各自 MIT 声明，packed.cpp 基于前者修改。权重沿用单独的 Apache 2.0 许可，未包含在 APK 中。版本、校验值和上游许可见同目录声明。

## 换气停顿与编码复用

每个未定稿片段最多提前分隔一次声学窗口。停顿至少 220 ms，中点不早于 4 秒，6.6 秒前恢复讲话，观察后续 320 ms 并检查有效语音。两段独立归一化和编码，音频全部保留，合在同一轮解码中生成文字。没有合适停顿时沿用原窗口。单段音频超过 8 秒加 180 ms 收尾时，恢复原有长窗口并触发一次重算，避免长句沿用较短的声学上下文。切换附近可能增加延迟。该策略改变声学上下文，可能改变转写，不能把缓存校验等同于识别结果不变。

这一步只决定哪些音频可以提前计算。实际断句仍由 pause.h 决定，预览仍需校验，松手收尾时长不变。只在同一次录音中复用逐字节相等的特征和嵌入前缀。修改后用连续说话、句尾静音、换气后短噪声及中英混说做回归。从仓库根目录运行边界测试。

```sh
mkdir -p build
c++ -std=c++17 -fsanitize=address,undefined offline-asr/qwen/native/acoustic_test.cpp -o build/qwen-acoustic-test
build/qwen-acoustic-test
```

## 增量计算与回归

- 录音追加时，按实际 PCM 前缀复用不再接触右边界的频谱帧。会被镜像填充影响的末帧重新计算。每次按整段峰值重新归一化，后半句突然变响时也会重新核对卷积输入。
- 末块不足一秒时，按三层卷积的感受野保留必要补零。按四个输出位置一组计算，最后只返回真实音频需要的位置。保留完整录音和松手后的尾音。
- 遇到停顿且超过 7 秒时，若仍在等下一轮预览，额外准备一次原始时间轴上的完整块。跨过长句保护线后，只有每个浮点输入都匹配才会命中。没有改动停顿条件、文字提交时机和草稿校验。
- 这些缓存只属于当前片段。确认切段、结束、取消和推理异常时释放。连续 60 秒不分段的极端情况下，额外保存的 PCM 和双精度频谱有效数据约 9.5 MiB，实际占用还包括容器容量和临时计算空间。

可选的一致性检查在本机执行，使用私有模型，检查 1～100 帧卷积和多种追加、截短、突发大音量及前缀变化。沿用上面的专用源码副本，从仓库根目录运行以下命令。测试程序不会进入 APK。

```sh
python3 offline-asr/qwen/split.py build/qwen/src
cmake -S offline-asr/qwen -B build/qwen/hostcheck -G Ninja -DCMAKE_BUILD_TYPE=Release -DGGML_OPENMP=OFF -DGGML_ACCELERATE=OFF
cmake --build build/qwen/hostcheck --target qy-convolution-check -j 4
build/qwen/hostcheck/qy-convolution-check "$QWEN_MODEL"
```

其中 `QWEN_MODEL` 指向已校验的私有 GGUF。测试输出中的耗时只对应计算片段。键盘延迟需要从松手事件一直量到独立编辑框提交最终帧。模拟器无法验证真机的温度、调度、实际麦克风和显示面板延迟。
