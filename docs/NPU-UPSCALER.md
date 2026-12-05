# NPU 超分（FSR 4.1 Lite）调研与接入

## 结论

GameNative 1.4.2 自带完整的 NeuralScale 引擎（`app/gamenative/neuralscale/`），提供 AMD FSR 4.1 Lite
（INT8 神经网络）在 **Hexagon HTP NPU** 与 **Adreno DP4a GPU** 两条路径上运行，另有 FSR 3.1 / XeSS 3 /
SGSR 2 作为回退。它由三部分组成：

| 组成 | 文件 | 作用 |
| :--- | :--- | :--- |
| Vulkan 层 | `layer/libVkLayer_gamescope_npu.so` | 挂在游戏 Vulkan 实例上，按 `GN_FSR4_*` 环境变量把 swapchain 画面放大到输出分辨率 |
| Windows 桥 | `dll/nvngx.dll`、`amd_fidelityfx_*.dll`、`ffx_fsr*_x64.dll`、`libxess.dll` | 供调用 DLSS/FSR/XeSS 的游戏直接替换上采样器 |
| NPU 运行时 | `libQnnHtp*.so` + `adsp/libQnnHtpV79/V81Skel.so` | Qualcomm QAIRT，图在设备端编译 |

整个包是一个 66.5 MB 的 `neuralscale-20261203.2.tzst`（解压 199 MB），可从
`https://downloads.gamenative.app/` 下载；上游 `XServerScreen` 在容器启用 NeuralScale 时调用
`NeuralScalePayload.ensure()` 解包到 `filesDir/neuralscale`。

## 对 WoW ARM64 客户端的可用性

WoW 客户端不调用 DLSS/FSR/XeSS，所以 **Windows 桥那部分对它是惰性的**；真正起作用的是 Vulkan 层：

- 上游的 `NeuralscaleSettings.enabled()` 只有在 `gameCanUpscale(file_detection.json) == false` 时才拦截。
  WoW 容器没有 `file_detection.json`，`gameApisCsv` 为空 → 视为未知 → 放行。
- `effectiveBackend()` 在包可用时选择 `fsr4_1_lite_npu`；包缺失或 `fastrpc` 节点不可用时自动降级到
  `fsr4_1_lite_gpu`。
- FSR 4 分支要求容器 `screenSize` 恰为 **1920x1080**（`NeuralscaleSettings.resolutionOk`）。因此本 App
  在启用超分时把 **显示** 固定为 1080p，而把 **游戏内渲染** 留在用户选择的分辨率（默认 720p），
  放大由层完成。
- 设备侧前提：`/dev/fastrpc-cdsp` 等节点可打开（Adreno 840 / Hexagon v81 满足），且 payload 里存在
  `libQnnHtp.so` 与 `adsp/libQnnHtpV81Skel.so`。

## 本集成做了什么

1. `WoWUpscaler`（`ui/screen/wow/WoWUpscaler.kt`）：
   - 保存用户选择（`wow_upscaler` 偏好），默认在 NPU 设备上选 `fsr4_1_lite_npu`，否则关闭。
   - 把选择写进容器 extras（`neuralscaleBackend/Sync/Sharpness/Spoof/Power`），与 QuickMenu 的
     “超分辨率”页共用同一份状态。
   - `ensurePayload()` 在启动前把组件准备好，失败只降级、不阻塞启动。
2. `WoWForeverScreen`：
   - 启用超分时 `displaySize = 1920x1080`、`renderSize = 720p`（按窗口比例收缩），作为容器与
     `Config.wtf` 的两个不同分辨率。
   - “性能与超分”区提供后端选择、组件下载状态、NPU 可用性说明。
   - 游戏内 QuickMenu 的“超分辨率”页（上游自带）可直接实时切换后端、锐度、NPU 同步/功耗。
3. 构建侧：`tools/fetch_neuralscale.sh` 可把 payload 放进 APK assets（离线构建用）；不放时沿用上游的
   首次启动下载路径。`NeuralScalePayloadDownloadTest`（上游）校验下载地址与包结构。

## 实测注意

- 层拦截的是 **Vulkan present**，因此 X11 与 gamescope 两种显示都适用；本 App 默认 `displayServer=x11`，
  gamescope 的 A/B 结果写入 `PERF-RESULTS.md` 后再决定默认值。
- 若日志出现 `GN_FSR4_DIR is not set`、`layer missing from the payload` 或 `FSR 4.1.2 Lite NPU init failed`，
  说明组件或 HTP 运行时未就绪：超分不生效，游戏仍按原生分辨率运行。
- 功耗：默认 `turbo`，可在 QuickMenu 切到 `balanced`/`low`；`ultraperf` 预设会进一步降低内部渲染比例。
