# 设备侧执行清单（V2546A / Adreno 840）

本仓库的构建机就是 V2546A，但当前 shell 是 Termux 内的 **非特权容器**：`/data` 未挂载、binder 身份为
`u0a307`、无 adb，因此不能在这里安装/启动 App 或读 GPU sysfs。下面的命令需要在 **有 adb 的电脑** 或
**Termux 里经 Magisk `su` 的 shell** 执行。

APK 已复制到共享存储：`/storage/emulated/0/Download/wow.apk`（构建机内为 `/sd/Download/wow.apk`）。

## 1. 安装与启动

```bash
adb install -r /storage/emulated/0/Download/wow.apk
adb shell dumpsys package app.wowforever | grep -E 'versionName|versionCode'
adb shell am start -n app.wowforever/app.gamenative.MainActivity
```

无 adb 时，在 Termux 里：

```bash
su -c 'pm install -r /storage/emulated/0/Download/wow.apk'
su -c 'am start -n app.wowforever/app.gamenative.MainActivity'
```

## 2. 直启与 NPU

```bash
adb logcat -c
# 启动游戏后
adb logcat -d | grep -E 'direct launch|winhandler.exe|FSR 4\.1|NeuralScale|GN_FSR4'
```

- 出现 `direct launch:` 且**没有** `winhandler.exe "Wow-ARM64.exe"`。
- 出现 `FSR 4.1.2 Lite INT8 Hexagon HTP v81 NPU graph READY!`。
- 或直接跑 `tools/verify_neuralscale_device.sh`（需要 adb/root）。

## 3. root 锁频与恢复

```bash
adb shell su -c 'cat /sys/class/kgsl/kgsl-3d0/min_pwrlevel'   # 期望 0
adb shell su -c 'cat /sys/class/kgsl/kgsl-3d0/force_clk_on'   # 期望 1
adb shell su -c 'cat /proc/sys/vm/max_map_count'              # 期望 1048576
# 退出游戏后逐项读回 baseline；再 force-stop 后等 watchdog 恢复后复查
adb shell am force-stop app.wowforever
```

## 4. X11 vs gamescope / root A/B

按 `PERF-RESULTS.md` 的协议，每轮用：

```bash
tools/perf_ab.sh A1 600            # 采样温度/电流；FPS/1% low 读 DXVK_HUD
```

把结果填回 `PERF-RESULTS.md` 的表格，再据此修改 `WoWForeverScreen.kt` 的 `displayServer` 默认值与
root 性能模式默认开关。

## 5. wow24 手柄验收（pad-first，无键盘映射）

wow24 起虚拟 pad 与物理手柄都走原生手柄事件（`gamepad_shm` → evshim SDL 虚拟摇杆 → XInput），
默认布局不再映射任何键盘键。游戏内需开启手柄支持（WoW 自带 Gamepad 模式）。

```bash
adb shell su -c 'pm install -r /storage/emulated/0/Download/wow.apk'
adb shell su -c 'am start -n app.wowforever/app.gamenative.MainActivity'
# 检查手柄写入路径活着：
adb logcat -d | grep -E 'wow input|gamepad|notifyStateChanged|WinHandler'
```

验收点：

1. **虚拟 pad**：左摇杆移动、右摇杆视角（不再是鼠标指针）、A/B/X/Y、L1/R1、L2/R2、D-pad 全部是手柄事件；按键动画正常。
2. **编辑与预设**：QuickMenu → 编辑按键 → 面板底部「Layout」行出现两个 FilterChip：
   「WoW touch」与「DroidDeck gamepad」。切到「DroidDeck gamepad」→ 自动生成可编辑副本、
   元素落在 DroidDeck 原版位置；切回「WoW touch」生效。`Reset positions` 恢复到预设几何。
3. **物理手柄**：插上 USB/BT 手柄，游戏直接响应（上游 PhysicalControllerHandler → slot 0）。
   手柄在场时不要同时碰屏幕虚拟 pad（两者都写 slot 0，逐字段最后写入者胜，混用会抖动）。
4. **`.icp` 导入/导出**：启动器设置 → 输入设置（InputSettingsDialog）→ Export .icp / 导入入口可用；
   pad 布局无法用 .icp 表示（格式只有键盘布局），导出空布局属预期。
5. **聊天打字**：虚拟 pad 的 ⌨ 键仍打开软键盘（这是宿主命令，不是游戏按键映射）。

## 6. 布局 QA（对照截图修正坐标）

编辑器面板「Debug: export layout」把当前布局每个元素的屏幕像素 rect 写到
`/storage/emulated/0/Download/wow-layout-debug/wow-layout-debug.txt`（附 overlay 位图）。
主机侧：

```bash
# 参考截图坐标用同一 TSV 格式（id name x y w h，1568x713 参考帧）
python3 tools/compare_layout.py wow-layout-debug.txt reference.txt --scale 2.02
```

报告给出越界元素的归一化修正量；改 `InputLibraries.defaultElements()` 后 `LAYOUT_VERSION` +1
并重发。
