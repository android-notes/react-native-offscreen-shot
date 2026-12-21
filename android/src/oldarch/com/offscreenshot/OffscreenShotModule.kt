package com.offscreenshot

import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.ReadableMap

class OffscreenShotModule(reactContext: ReactApplicationContext) :
  ReactContextBaseJavaModule(reactContext) {

  override fun getName(): String = OffscreenShotModuleImpl.NAME

  @ReactMethod
  fun captureRef(viewTag: Int, options: ReadableMap?, promise: Promise) {
    OffscreenShotModuleImpl.captureRef(reactApplicationContext, viewTag, options, promise)
  }

  @ReactMethod
  fun captureScreen(options: ReadableMap?, promise: Promise) {
    OffscreenShotModuleImpl.captureScreen(reactApplicationContext, options, promise)
  }
}
