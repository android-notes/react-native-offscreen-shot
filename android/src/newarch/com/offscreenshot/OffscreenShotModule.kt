package com.offscreenshot

import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableMap

class OffscreenShotModule(reactContext: ReactApplicationContext) :
  NativeOffscreenShotSpec(reactContext) {

  override fun getName(): String = OffscreenShotModuleImpl.NAME

  override fun captureRef(viewTag: Double, options: ReadableMap, promise: Promise) {
    OffscreenShotModuleImpl.captureRef(reactApplicationContext, viewTag.toInt(), options, promise)
  }

  override fun captureScreen(options: ReadableMap, promise: Promise) {
    OffscreenShotModuleImpl.captureScreen(reactApplicationContext, options, promise)
  }
}
