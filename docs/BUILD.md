# 构建与验证

## 正常 x86_64 开发机

```bash
cd /root/wowarm/wow-gamenative
python3 -m py_compile integrate.py
WOW_FETCH_COMPONENTS=1 ./build.sh v1.4.2-prerelease /path/to/GameNative-checkout
# APK: <checkout>/app/build/outputs/apk/modern/debug/app-modern-debug.apk
```

无网络/受限环境可加 `WOW_SDK_DOWNLOAD=false`（禁止 AGP 自动下载缺失 SDK 组件）和
`WOW_GRADLE_ARGS="--offline"`。

`build.sh` 会：校验 `anchors.json`（`--check`）、复制 overlay、应用锚点、写 `local.properties`、
（`WOW_FETCH_COMPONENTS=1` 时）拉取 Proton/DXVK/Turnip 组件，最后执行
`:app:assembleModernDebug`。额外 Gradle 参数用 `WOW_GRADLE_ARGS` 传入。

单测：

```bash
cd <checkout>
./gradlew :app:testModernDebugUnitTest -PwowNoNative
```

## 本次沙箱实际执行的命令

```bash
python3 integrate.py --upstream-dir <checkout> --check
env WOW_NDK_VERSION=27.0.12077973 \
  gradle :app:compileModernDebugKotlin :app:testModernDebugUnitTest \
    -PwowNoNative -Pandroid.builder.sdkDownload=false \
    -Pandroid.aapt2FromMavenOverride=<aapt2-shim> --offline --no-configuration-cache --no-parallel
gradle :app:assembleModernDebug <same flags>   # + 上面记录的沙箱 jniLibs/依赖镜像补丁
```

单元测试用 `--tests 'app.gamenative.powercontrol.*' --tests 'app.gamenative.wow.input.*'
--tests 'app.gamenative.ui.screen.xserver.PeMachineTest'` 运行时 41 个用例全部通过。

## 本次沙箱实际产物（记录）

- `app/build/outputs/apk/modern/debug/app-modern-debug.apk`（258 MB）构建成功。
- `aapt2 dump badging`：`package='app.wowforever' versionCode='300' versionName='3.0.0-wow'`。
- `apksigner verify --print-certs`：签名为套件内 `keystores/debug.keystore`（SHA-256 `6014D8…0D84`），即 pinned stableDebug。
- APK 内含 `lib/arm64-v8a/libevshim.so`、`libsnappyjava.so`、`assets/curseforge-index.json`、`assets/inputcontrols/*`。
- 沙箱为 arm64，无法运行 x86_64 NDK：本次用 `-PwowNoNative` 跳过 snappy 的 CMake 构建，并把上游发布 APK 里的
  `lib/arm64-v8a/libsnappyjava.so`（aarch64 ELF）放进 `app/src/modern/jniLibs/arm64-v8a/` 作为构建输入；
  正常 x86_64 构建机会按原样编译该库，不需要这一步。
- 另外 `~/.gradle/init.gradle`（沙箱外部，不属于套件）为手工预置的 KMP 依赖加了 variant 替换和资源排除，
  只为绕过本机依赖镜像产生的重复类/重复元数据；正常环境不需要。

## 本沙箱的限制（已验证）

- 主机是 **arm64**，而 Android SDK 的 aapt2/cmake/NDK 工具链只有 x86_64 版本；本机用
  `qemu-x86_64-static` 跑 aapt2（`/opt/aapt2shim/aapt2`），CMake/NDK 的完整 native 编译不可行，
  因此 APK 用 `-PwowNoNative` 依赖预置 `.so` 构建（已验证可产出并打包 `bundled_components`）。
- 依赖解析在本机会在 `:app:generateModernDebugFeatureTransitiveDeps` 处卡住（Gradle 8.12 + 该
  网络环境）；`-Pandroid.builder.sdkDownload=false` 修掉了 SDK 组件自动下载造成的挂起，但没有网络
  缓存时仍会卡在依赖图。为此本机把缺失构件手工落到 `/root/m2` 并用 `--offline` 构建。
- 在这个环境下实际完成的验证：
  - `integrate.py --check` 通过，重复应用幂等（第二次无改动）。
  - 用 kotlinc 2.1.21 单独编译新模块（Power/SuShell/PeMachine/输入引擎）并以 JUnit 运行 41 个用例，
    全部通过；过程中修复了两个真实缺陷：
    - `PeMachine` 的 PE 头读取偏移错误（把已读的 0x40 又跳过 0x40）以及 machine 字段按 4 字节读取越界。
    - `SuShell` 缺少 `java.io.File` 导入。
- NeuralScale 组件包结构已用 `tools/verify_neuralscale.sh` 校验（layer、QNN、v79/v81 skel、
  `fsr4_v07_i8.wpack`、14 个 `fsr412_lite` SPIR-V），设备侧仍需确认日志
  `FSR 4.1.2 Lite INT8 Hexagon HTP v81 NPU graph READY!`。
- 设备侧（V2546A / Adreno 840）：`tools/verify_neuralscale_device.sh`（root、fastrpc、payload、HTP skel、
  logcat 的 `FSR 4.1.2 Lite … READY!`）与 `tools/perf_ab.sh`（10 分钟温度/电流采样）已就绪；本机没有 adb/设备，
  未执行。完整步骤见 `PERF-RESULTS.md`。

## Bundled components (required for a working APK)

`assembleModernDebug` needs `app/src/main/assets/bundled_components/`:

| File | Size | Source |
| :--- | ---: | :--- |
| `proton-11.0-90624-arm64ec.wcp` | 126 MB | `components-v1` release |
| `dxvk-3.1.1-wow-aarch64.wcp` | 3.8 MB | built by `tools/build_dxvk_wcp.sh` from the pinned ARM64 DLLs |
| `dxvk-2.4.1-wow-aarch64-test.wcp` | 2.2 MB | `components-v1` release (fallback) |
| `turnip-*.zip` | ~6 MB | release / `wow-forever-a840` |

Fetch them with:

```bash
WOW_FETCH_COMPONENTS=1 ./build.sh
# or, against an existing tree:
WOW_UPSTREAM=/root/wowarm/src/wow-arm/upstream tools/fetch_components.sh
```

An APK assembled without them installs fine but fails at launch with
`Failed to extract Proton or graphics components.`; `build.sh` now refuses to assemble such an APK unless
`WOW_ALLOW_MISSING_COMPONENTS=1` is set.
