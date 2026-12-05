# wow-gamenative

WoW Forever 启动器（Windows ARM64 客户端直跑在骁龙设备上）的 GameNative 集成套件。

- `integrate.py` + `anchors.json` + `overlay/`：把 WoW 定制层嵌入 `utkarshdalal/GameNative`（钉在 `UPSTREAM`）。
- `overlay/app/.../wow/input/`：DroidDeck 输入层移植（37 文件：31 个跟踪上游 main 的补丁文件 + 6 个适配层文件），
  虚拟 pad 与物理手柄全部走原生手柄事件（`gamepad_shm` → evshim SDL 虚拟摇杆 → XInput），无键盘映射。
- `patches/droiddeck/` + `tools/sync_droiddeck.sh`：上游同步三层架构（上游 checkout / 补丁 / 适配层），
  跟踪 `Droid-Deck/DroidDeck` 的 main 分支（当前 `b072ced`，见 `patches/droiddeck/droiddeck.ref`）。
- `tests/`：输入层与启动器套件测试；`tools/`：组件抓取、性能采样、NPU 验证、布局对比。

CI（`.github/workflows/build.yml`）：push main → 克隆上游 → 集成 overlay → 拉组件 → 单测 → 打 APK →
发布预发布 release（`build-<run>-<attempt>-vc323`）。本机构建走 `./build.sh`（见 `docs/BUILD.md`、
`DEVICE-RUN.md`）。
