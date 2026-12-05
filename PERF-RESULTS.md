# X11 vs gamescope / root 开关实测记录

设备：V2546A（Snapdragon 8 Elite Gen 5 / Adreno 840 / Hexagon v81），Magisk 已授权。
状态：**待特权设备会话执行**。当前构建机就是 V2546A，但 shell 位于 Termux 非特权容器（`/data` 未挂载、
binder uid `u0a307`、无 adb），无法安装/启动 App；可用 adb 或 Magisk `su` 的会话按 `DEVICE-RUN.md` 执行。构建机已完成：整树 Kotlin 编译、41 个单测、`modernDebug` APK 打包与包名/签名校验
（`app.wowforever`、`3.0.0-wow`、stableDebug）。下表留空，设备跑完后逐行填写。

## 协议（固定，不临时更改）

- 同一存档、同一地点（主城静止 + 一段固定飞行路线）、同一画质（默认 720p 渲染、1080p 显示）、冷机。
- 每轮 10 分钟；每轮前风冷/静置冷却 10 分钟；每次只改一个变量。
- 顺序：先 root 关/开（X11），再 X11/gamescope（root 开）。
- 记录：平均 FPS、1% low、`DXVK_HUD=fps,frametimes` 的编译尖峰次数、电池温度、
  `/sys/class/power_supply/battery/current_now`、是否触发 `ThermalGuard`。
- FSR 4.1 Lite 固定为 `fsr4_1_lite_npu`、sharpness 55、async、turbo；root 开时性能模式 Balanced。
- 采样用 `tools/perf_ab.sh <label> 600 [serial]`（每 10 s 写 CSV：电池温度/电流/最高热区）；
  NPU 就绪用 `tools/verify_neuralscale_device.sh [serial]`。

## 判定规则（写死）

- root on vs off：1% low 提升 ≥10% 或平均 FPS 提升 ≥5%，且 10 分钟内未触发 ThermalGuard →
  root 性能模式默认开；否则默认关、保留手动开关。
- gamescope vs X11：平均 FPS 提升 ≥5% 或 1% low 提升 ≥10%，且视角无可感知延迟退化 →
  `displayServer` 默认 gamescope；否则保持 x11。
- 任一轮出现画面错误/输入错位/启动失败 → 直接判负，保留 x11 / root off。

## 结果

| 轮次 | 显示 | root | 性能模式 | 平均 FPS | 1% low | 编译尖峰 | 电池温度 | current_now | ThermalGuard | 备注 |
| :--- | :--- | :--- | :--- | ---: | ---: | ---: | ---: | ---: | :--- | :--- |
| A1 | x11 | off | — | | | | | | | |
| A2 | x11 | on | Balanced | | | | | | | |
| B1 | gamescope | on | Balanced | | | | | | | |
| B2 | x11 | on | Balanced | | | | | | | |

## 结论

- root 性能模式默认值：**待定**
- `displayServer` 默认值：**待定**
- FSR 4.1 Lite NPU：**待定**（确认日志出现 `FSR 4.1.2 Lite INT8 Hexagon HTP v81 NPU graph READY!`）
