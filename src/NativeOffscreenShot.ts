import type { TurboModule } from 'react-native';
import { TurboModuleRegistry } from 'react-native';

export interface CaptureOptionsSpec {
  format?: string;
  quality?: number;
  result?: string;
  width?: number;
  height?: number;
  snapshotContentContainer?: boolean;
  useOffscreenHardware?: boolean;
}

export interface Spec extends TurboModule {
  captureRef(viewTag: number, options: CaptureOptionsSpec): Promise<string>;
  captureScreen(options: CaptureOptionsSpec): Promise<string>;
}

export default TurboModuleRegistry.getEnforcing<Spec>('OffscreenShot');
