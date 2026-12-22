# react-native-offscreen-shot

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](./LICENSE)

[English](./README.md)

基于 **Android 10+ 离屏硬件渲染**（`RenderNode` + `HardwareRenderer` + `ImageReader`）的高性能 React Native Android 截图库，内置大图分块拼接与软件 `Canvas` 自动回退。

## 实测对比（TextureView / 圆角裁剪 / RenderEffect 模糊）

同一个目标 View 内同时包含基于 `SurfaceTexture` 绘制的 `TextureView`、通过 `View.setClipToOutline(true)` 实现的圆角裁剪，以及 Android 12+ `RenderEffect` 高斯模糊。以下为在 Android 模拟器（React Native 0.89，Fabric + TurboModule）上直接导出的原始 PNG 截图对比：

| `react-native-offscreen-shot`（`useOffscreenHardware: true`） | Software Canvas（`useOffscreenHardware: false`） |
| :---: | :---: |
| <img src="./docs/compare-offscreen.png" width="380" alt="离屏硬件渲染截图输出" /> | <img src="./docs/compare-software.png" width="380" alt="软件 Canvas 截图输出" /> |
| `TextureView` 画面、圆角轮廓裁剪（保留透明外角）与 `RenderEffect` 模糊全部完整保留 | `TextureView` 画面缺失（黑屏）；圆角轮廓裁剪失效呈直角；`RenderEffect` 模糊丢失 |

<details>
<summary>查看 Android 模拟器完整演示界面截图</summary>
<p align="center">
  <img src="./docs/demo-screenshot.png" width="360" alt="Android 模拟器完整演示界面截图" />
</p>
</details>

## 为什么选择离屏硬件渲染？

| 方案 | `TextureView` | 硬件位图 / `RenderEffect` / 圆角轮廓裁剪 | 超出窗口区域与滚动后长图 | 超大 View（> 4096 px） |
| --- | --- | --- | --- | --- |
| 软件 `view.draw(canvas)` | 缺失 / 黑屏 | 丢失硬件特效，遇到 `HARDWARE` Bitmap 直接崩溃 | 支持 | 单张超大软件画布 |
| `PixelCopy` | 支持（仅窗口内） | 支持（会混入父级/窗口背景） | 仅截取窗口上一帧，窗口外空白，刚 `scrollTo()` 后易截到旧帧 | 不支持 |
| **离屏 `RenderNode` + `HardwareRenderer`** | **完整保留渲染帧** | **完整保留 GPU 效果与透明背景** | **直接录制当前 DisplayList，无需等待下一帧** | **自动分块拼接，内存受控** |

### 核心特性

- **高效 CPU 读回**：`ImageReader` 使用 `USAGE_GPU_COLOR_OUTPUT | USAGE_GPU_SAMPLED_IMAGE | USAGE_CPU_READ_OFTEN`，按行步长（`stride / 4`）复用单张 `Bitmap` 直接拷贝像素（行尾未对齐时复用 Direct `ByteBuffer`，无法映射 CPU 时回退到 `HardwareBuffer`）。
- **分块拼接控内存**：单边超过 `4096` px 或总像素超过 `4M`（单块 RGBA 上限 16 MiB）时自动分块渲染，全程复用同一个 `HardwareRenderer`、`ImageReader` 和读回 `Bitmap`，且不主动查询 `GL_MAX_TEXTURE_SIZE` 以避免 RenderThread 无 GPU 上下文时 HWUI 崩溃。
- **帧同步与动画去旧帧**：每个分块传入独立 `System.nanoTime()` vsync 时间戳；遇到 `SYNC_FRAME_DROPPED` 时自动清空旧帧并轮询等待当前帧，避免截到上一个分块的画面。
- **滚偏与 Z 轴顺序还原**：自动抵消目标 View 自身的 `scrollX`/`scrollY`，在 Android 10–11 上开启 `enableZ()` 保留直接子 View 的层级顺序，并在完成后恢复 `dirty` 标记。
- **新旧架构双兼容**：支持 React Native Autolinking，同时兼容 **New Architecture（TurboModule + Fabric）** 和 **Legacy Architecture**。

## 安装

```bash
npm install react-native-offscreen-shot
# 或
yarn add react-native-offscreen-shot
```

> 当前仅支持 Android（`minSdk >= 24`，Android 10 / API 29+ 启用离屏硬件渲染，低版本或非硬件加速 View 自动回退到软件 `Canvas`）。

## 使用示例

### 1. 截取指定 View（`captureRef`）

```tsx
import React, { useRef } from 'react';
import { Button, Text, View } from 'react-native';
import { captureRef } from 'react-native-offscreen-shot';

export function CardDemo() {
  const cardRef = useRef<View>(null);

  const handleCapture = async () => {
    const uri = await captureRef(cardRef, {
      format: 'png',
      quality: 0.9,
      result: 'tmpfile',
    });
    console.log('截图路径:', uri);
  };

  return (
    <View>
      <View
        ref={cardRef}
        collapsable={false}
        style={{ padding: 24, borderRadius: 16, overflow: 'hidden' }}
      >
        <Text>硬件渲染内容</Text>
      </View>
      <Button title="截图" onPress={handleCapture} />
    </View>
  );
}
```

### 2. 使用包裹组件（`<OffscreenShot>`）

自动设置 `collapsable={false}`，防止 Android 视图扁平化导致找不到原生 View：

```tsx
import React, { useRef } from 'react';
import { Button, Text } from 'react-native';
import OffscreenShot, { type OffscreenShotRef } from 'react-native-offscreen-shot';

export function WrapperDemo() {
  const shotRef = useRef<OffscreenShotRef>(null);

  return (
    <>
      <OffscreenShot ref={shotRef} options={{ format: 'jpg', quality: 0.9 }}>
        <Text>可直接截图的内容</Text>
      </OffscreenShot>
      <Button
        title="截图"
        onPress={async () => {
          const uri = await shotRef.current?.capture();
          console.log(uri);
        }}
      />
    </>
  );
}
```

### 3. 截取 `ScrollView` 完整长图

```tsx
const uri = await captureRef(scrollViewRef, {
  snapshotContentContainer: true,
  format: 'png',
});
```

### 4. 截取当前屏幕（`captureScreen`）

```tsx
import { captureScreen } from 'react-native-offscreen-shot';

const uri = await captureScreen({ format: 'jpg', quality: 0.85 });
```

## 参数说明（`CaptureOptions`）

| 参数 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `format` | `'png' \| 'jpg' \| 'webp'` | `'png'` | 输出图片格式 |
| `quality` | `number`（`0`–`1`） | `0.9` | 压缩质量（PNG 忽略） |
| `result` | `'tmpfile' \| 'base64' \| 'data-uri'` | `'tmpfile'` | 返回临时文件 URI、纯 Base64 或 Data URI |
| `width` | `number` | `undefined` | 目标输出宽度（物理像素；仅填宽或高时按原比例缩放） |
| `height` | `number` | `undefined` | 目标输出高度（物理像素） |
| `snapshotContentContainer` | `boolean` | `false` | 传入 `ScrollView` / `HorizontalScrollView` 时截取完整滚动内容 |
| `useOffscreenHardware` | `boolean` | `true` | 是否启用 Android 10+ 离屏硬件渲染（不支持时自动回退软件绘制） |

## 构建与发布

```bash
npm install
npm run typecheck
npm run prepare
npm publish
```

## 许可协议

[MIT + NO CLAUDE License (MITNC-1.0)](./LICENSE)（`LicenseRef-MITNC-1.0`，源码可用协议）。
