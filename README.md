# react-native-offscreen-shot

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](./LICENSE)

[中文文档](./README.zh-CN.md)

High-performance Android View screenshot library for React Native powered by **offscreen hardware rendering** (`RenderNode` + `HardwareRenderer` + `ImageReader` on Android 10+ / API 29+), with automatic **tiled stitching** for long views and graceful software `Canvas` fallback.

## Comparison in Action

The same target View contains a `TextureView` rendering on `SurfaceTexture`, a gradient clipped via `View.setClipToOutline(true)`, and an Android 12+ `RenderEffect` blur. Below are the original PNG outputs captured on an Android emulator (React Native 0.89, Fabric + TurboModule):

| `react-native-offscreen-shot` (`useOffscreenHardware: true`) | Software Canvas (`useOffscreenHardware: false`) |
| :---: | :---: |
| <img src="./docs/compare-offscreen.png" width="380" alt="Offscreen hardware output" /> | <img src="./docs/compare-software.png" width="380" alt="Software Canvas output" /> |
| `TextureView` frame, rounded outline clipping (with transparent corners), and `RenderEffect` blur all preserved | `TextureView` frame missing; square corners (outline clipping ignored); `RenderEffect` blur ignored |

<details>
<summary>Full Android Emulator Demo Screenshot</summary>
<p align="center">
  <img src="./docs/demo-screenshot.png" width="360" alt="Android emulator demo screenshot" />
</p>
</details>

## Why Offscreen Hardware Rendering?

| Approach | `TextureView` | `HARDWARE` Bitmaps / `RenderEffect` / Outline Clipping | Off-Window & Post-Scroll Content | Long Views (> 4096 px) |
| --- | --- | --- | --- | --- |
| Software `view.draw(canvas)` | Blank / missing | Drops hardware effects & crashes on `HARDWARE` bitmaps | Supported | Single huge software canvas |
| `PixelCopy` | Supported (on-screen only) | Supported (includes ancestor background) | Only copies last window frame; off-window clipped & stale after `scrollTo()` | Not supported |
| **Offscreen `RenderNode` + `HardwareRenderer`** | **Full frame preserved** | **Full GPU fidelity & transparent background preserved** | **Renders live display lists immediately** | **Bounded-memory tiled stitching** |

### Key Implementation Highlights

- **Zero-copy-friendly CPU read-back**: Allocates `ImageReader` with `USAGE_GPU_COLOR_OUTPUT | USAGE_GPU_SAMPLED_IMAGE | USAGE_CPU_READ_OFTEN`, copying padded rows directly into a single stride-wide reused `Bitmap` (with a reusable direct `ByteBuffer` staging fallback and `HardwareBuffer` fallback).
- **Bounded-memory tiling**: Views exceeding `4096` px per side or `4M` pixels (`16 MiB` RGBA per tile) are automatically rendered in tiles reusing a single `HardwareRenderer`, `ImageReader`, and read-back `Bitmap`—never querying `GL_MAX_TEXTURE_SIZE` before RenderThread has a GPU context.
- **HWUI frame sync correctness**: Assigns a fresh `System.nanoTime()` vsync timestamp per tile and drains stale animation frames when `SYNC_FRAME_DROPPED` occurs.
- **Accurate layout & Z-order**: Removes the View's own scroll offset (`-scrollX`, `-scrollY`), enables Z-reordering for direct children on Android 10–11, and restores `view.postInvalidate()` if the View was dirty.
- **Dual-architecture support**: Works out of the box with React Native Autolinking on both **New Architecture (TurboModule + Fabric)** and **Legacy Architecture**.

## Installation

```bash
npm install react-native-offscreen-shot
# or
yarn add react-native-offscreen-shot
```

> **Note**: Currently Android-only (`minSdk >= 24`, offscreen hardware rendering active on Android 10 / API 29+, automatic software `Canvas` fallback on Android 7–9 or non-hardware-accelerated views).

## Usage

### 1. Capture a View Ref (`captureRef`)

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
    console.log('Screenshot URI:', uri);
  };

  return (
    <View>
      <View
        ref={cardRef}
        collapsable={false}
        style={{ padding: 24, borderRadius: 16, overflow: 'hidden' }}
      >
        <Text>Hardware-rendered content</Text>
      </View>
      <Button title="Capture View" onPress={handleCapture} />
    </View>
  );
}
```

### 2. Wrapper Component (`<OffscreenShot>`)

Automatically applies `collapsable={false}` so Android does not flatten the view node:

```tsx
import React, { useRef } from 'react';
import { Button, Text } from 'react-native';
import OffscreenShot, { type OffscreenShotRef } from 'react-native-offscreen-shot';

export function WrapperDemo() {
  const shotRef = useRef<OffscreenShotRef>(null);

  return (
    <>
      <OffscreenShot ref={shotRef} options={{ format: 'jpg', quality: 0.9 }}>
        <Text>Ready to capture</Text>
      </OffscreenShot>
      <Button
        title="Capture"
        onPress={async () => {
          const uri = await shotRef.current?.capture();
          console.log(uri);
        }}
      />
    </>
  );
}
```

### 3. Capture Full `ScrollView` Content

```tsx
const uri = await captureRef(scrollViewRef, {
  snapshotContentContainer: true,
  format: 'png',
});
```

### 4. Capture Current Screen (`captureScreen`)

```tsx
import { captureScreen } from 'react-native-offscreen-shot';

const uri = await captureScreen({ format: 'jpg', quality: 0.85 });
```

## API Reference

### `CaptureOptions`

| Option | Type | Default | Description |
| --- | --- | --- | --- |
| `format` | `'png' \| 'jpg' \| 'webp'` | `'png'` | Output image format |
| `quality` | `number` (`0`–`1`) | `0.9` | Compression quality (ignored for PNG) |
| `result` | `'tmpfile' \| 'base64' \| 'data-uri'` | `'tmpfile'` | Output type (`file://...`, raw Base64, or `data:image/...;base64,...`) |
| `width` | `number` | `undefined` | Optional target width in physical px (keeps aspect ratio if `height` omitted) |
| `height` | `number` | `undefined` | Optional target height in physical px (keeps aspect ratio if `width` omitted) |
| `snapshotContentContainer` | `boolean` | `false` | Capture the full child content of a `ScrollView` / `HorizontalScrollView` |
| `useOffscreenHardware` | `boolean` | `true` | Enable Android 10+ offscreen hardware rendering (auto-falls back to software `Canvas` when unsupported) |

## Development & Publishing

```bash
npm install
npm run typecheck
npm run prepare
npm publish
```

## License

[MIT + NO CLAUDE License (MITNC-1.0)](./LICENSE) (`LicenseRef-MITNC-1.0`, source-available).
