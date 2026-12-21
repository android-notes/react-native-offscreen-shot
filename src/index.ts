import React, {
  forwardRef,
  useImperativeHandle,
  useRef,
  type PropsWithChildren,
  type RefObject,
} from 'react';
import {
  Platform,
  View,
  findNodeHandle,
  type ViewProps,
} from 'react-native';
import NativeOffscreenShot from './NativeOffscreenShot';

export type CaptureFormat = 'png' | 'jpg' | 'webp';
export type CaptureResult = 'tmpfile' | 'base64' | 'data-uri';

export interface CaptureOptions {
  /** Output image format. Default: 'png' */
  format?: CaptureFormat;
  /** Compression quality from 0.0 to 1.0 (ignored for PNG). Default: 0.9 */
  quality?: number;
  /** Output representation. Default: 'tmpfile' */
  result?: CaptureResult;
  /** Optional output width in physical pixels (maintains aspect ratio if height omitted). */
  width?: number;
  /** Optional output height in physical pixels (maintains aspect ratio if width omitted). */
  height?: number;
  /**
   * When capturing a ScrollView / HorizontalScrollView, capture the full scrollable
   * content child instead of only the visible viewport. Default: false
   */
  snapshotContentContainer?: boolean;
  /**
   * Use Android 10+ offscreen hardware rendering (RenderNode + HardwareRenderer + ImageReader)
   * with tiled stitching for large views, falling back to software Canvas when unavailable.
   * Default: true
   */
  useOffscreenHardware?: boolean;
}

export interface OffscreenShotRef {
  capture: (options?: CaptureOptions) => Promise<string>;
}

export type OffscreenShotProps = PropsWithChildren<
  ViewProps & {
    options?: CaptureOptions;
  }
>;

function normalizeOptions(options: CaptureOptions = {}) {
  return {
    format: options.format ?? 'png',
    quality: options.quality ?? 0.9,
    result: options.result ?? 'tmpfile',
    width: options.width,
    height: options.height,
    snapshotContentContainer: options.snapshotContentContainer ?? false,
    useOffscreenHardware: options.useOffscreenHardware ?? true,
  };
}

function resolveViewTag(
  target: number | RefObject<any> | React.Component<any, any> | null
): number {
  if (typeof target === 'number') {
    return target;
  }
  const node = target && 'current' in target ? target.current : target;
  const tag = findNodeHandle(node);
  if (tag == null || tag < 0) {
    throw new Error(
      'react-native-offscreen-shot: Unable to resolve native view tag. ' +
        'Make sure the target View is mounted and has collapsable={false}.'
    );
  }
  return tag;
}

/**
 * Capture a mounted React Native View on Android using offscreen hardware rendering
 * (Android 10+) with automatic tiled rendering and software Canvas fallback.
 */
export async function captureRef(
  viewRef: number | RefObject<any> | React.Component<any, any> | null,
  options: CaptureOptions = {}
): Promise<string> {
  if (Platform.OS !== 'android') {
    throw new Error(
      'react-native-offscreen-shot currently supports Android only.'
    );
  }

  const tag = resolveViewTag(viewRef);
  return NativeOffscreenShot.captureRef(tag, normalizeOptions(options));
}

/**
 * Capture the current Activity's root view on Android using the same offscreen
 * hardware rendering pipeline (with software Canvas fallback).
 */
export async function captureScreen(
  options: CaptureOptions = {}
): Promise<string> {
  if (Platform.OS !== 'android') {
    throw new Error(
      'react-native-offscreen-shot currently supports Android only.'
    );
  }

  return NativeOffscreenShot.captureScreen(normalizeOptions(options));
}

/**
 * Convenience wrapper View that sets collapsable={false} and exposes ref.current.capture().
 */
export const OffscreenShot = forwardRef<OffscreenShotRef, OffscreenShotProps>(
  function OffscreenShot({ children, options, ...viewProps }, ref) {
    const innerRef = useRef<View>(null);

    useImperativeHandle(
      ref,
      () => ({
        capture: (overrideOptions?: CaptureOptions) =>
          captureRef(innerRef, { ...options, ...overrideOptions }),
      }),
      [options]
    );

    return React.createElement(
      View,
      {
        ...viewProps,
        ref: innerRef,
        collapsable: false,
      },
      children
    );
  }
);

export default OffscreenShot;
