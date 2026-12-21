package com.offscreenshot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.UiThreadUtil
import com.facebook.react.uimanager.UIManagerHelper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Shared implementation used by both New Architecture (TurboModule) and Legacy Architecture
 * module wrappers.
 */
object OffscreenShotModuleImpl {
  const val NAME = "OffscreenShot"

  private const val ERR_VIEW_NOT_FOUND = "E_VIEW_NOT_FOUND"
  private const val ERR_NO_ACTIVITY = "E_NO_ACTIVITY"
  private const val ERR_CAPTURE_FAILED = "E_CAPTURE_FAILED"

  private val encodeExecutor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "OffscreenShotEncoder").apply { isDaemon = true }
  }

  fun captureRef(
    reactContext: ReactApplicationContext,
    viewTag: Int,
    options: ReadableMap?,
    promise: Promise
  ) {
    UiThreadUtil.runOnUiThread {
      try {
        val uiManager = UIManagerHelper.getUIManagerForReactTag(reactContext, viewTag)
        val rawView = uiManager?.resolveView(viewTag)
        if (rawView == null) {
          promise.reject(ERR_VIEW_NOT_FOUND, "No view found for reactTag: $viewTag")
          return@runOnUiThread
        }
        captureViewOnUiThread(reactContext, rawView, options, promise)
      } catch (t: Throwable) {
        promise.reject(ERR_CAPTURE_FAILED, "Failed to resolve view: ${t.message}", t)
      }
    }
  }

  fun captureScreen(
    reactContext: ReactApplicationContext,
    options: ReadableMap?,
    promise: Promise
  ) {
    UiThreadUtil.runOnUiThread {
      try {
        val activity = reactContext.currentActivity
        if (activity == null) {
          promise.reject(ERR_NO_ACTIVITY, "No current Activity attached to ReactContext.")
          return@runOnUiThread
        }
        val rootView = activity.window?.decorView?.rootView
        if (rootView == null) {
          promise.reject(ERR_VIEW_NOT_FOUND, "Current Activity has no decorView/rootView.")
          return@runOnUiThread
        }
        captureViewOnUiThread(reactContext, rootView, options, promise)
      } catch (t: Throwable) {
        promise.reject(ERR_CAPTURE_FAILED, "Failed to capture screen: ${t.message}", t)
      }
    }
  }

  private fun captureViewOnUiThread(
    reactContext: ReactApplicationContext,
    rawView: View,
    options: ReadableMap?,
    promise: Promise
  ) {
    val formatStr = (options?.getStringOrDefault("format", "png") ?: "png").lowercase(Locale.US)
    val quality = (options?.getDoubleOrDefault("quality", 0.9) ?: 0.9).coerceIn(0.0, 1.0)
    val resultType = (options?.getStringOrDefault("result", "tmpfile") ?: "tmpfile").lowercase(Locale.US)
    val targetWidth = options?.getIntOrNull("width")
    val targetHeight = options?.getIntOrNull("height")
    val snapshotContentContainer = options?.getBooleanOrDefault("snapshotContentContainer", false) ?: false
    val useOffscreenHardware = options?.getBooleanOrDefault("useOffscreenHardware", true) ?: true

    val targetView = resolveTargetView(rawView, snapshotContentContainer)
    val width = targetView.width
    val height = targetView.height
    if (width <= 0 || height <= 0) {
      promise.reject(
        ERR_CAPTURE_FAILED,
        "Target view has invalid dimensions (${width}x${height}). Ensure it is laid out."
      )
      return
    }

    val capturedBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(capturedBitmap)

    val capturedByHardware =
      useOffscreenHardware && OffscreenViewCapture.drawIfSupported(targetView, canvas)

    if (!capturedByHardware) {
      val saveCount = canvas.save()
      canvas.translate(-targetView.scrollX.toFloat(), -targetView.scrollY.toFloat())
      targetView.draw(canvas)
      canvas.restoreToCount(saveCount)
    }

    encodeExecutor.execute {
      var finalBitmap = capturedBitmap
      try {
        finalBitmap = maybeScaleBitmap(capturedBitmap, targetWidth, targetHeight)
        val compressFormat = parseCompressFormat(formatStr)
        val qualityInt = (quality * 100.0).roundToInt().coerceIn(0, 100)

        when (resultType) {
          "base64" -> {
            val bytes = compressToBytes(finalBitmap, compressFormat, qualityInt)
            promise.resolve(Base64.encodeToString(bytes, Base64.NO_WRAP))
          }
          "data-uri" -> {
            val bytes = compressToBytes(finalBitmap, compressFormat, qualityInt)
            val mime = mimeTypeFor(formatStr)
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            promise.resolve("data:$mime;base64,$b64")
          }
          else -> {
            val ext = extensionFor(formatStr)
            val outFile = File.createTempFile("offscreen-shot-", ".$ext", reactContext.cacheDir)
            FileOutputStream(outFile).use { fos ->
              if (!finalBitmap.compress(compressFormat, qualityInt, fos)) {
                throw IllegalStateException("Bitmap.compress returned false")
              }
            }
            promise.resolve(Uri.fromFile(outFile).toString())
          }
        }
      } catch (t: Throwable) {
        promise.reject(ERR_CAPTURE_FAILED, "Failed to encode screenshot: ${t.message}", t)
      } finally {
        if (finalBitmap !== capturedBitmap && !finalBitmap.isRecycled) {
          finalBitmap.recycle()
        }
        if (!capturedBitmap.isRecycled) {
          capturedBitmap.recycle()
        }
      }
    }
  }

  private fun resolveTargetView(view: View, snapshotContentContainer: Boolean): View {
    if (!snapshotContentContainer) {
      return view
    }
    if (view is ScrollView || view is HorizontalScrollView) {
      val vg = view as ViewGroup
      if (vg.childCount > 0) {
        return vg.getChildAt(0)
      }
    }
    return view
  }

  private fun maybeScaleBitmap(source: Bitmap, reqW: Int?, reqH: Int?): Bitmap {
    if (reqW == null && reqH == null) {
      return source
    }
    val srcW = source.width
    val srcH = source.height
    val dstW = when {
      reqW != null && reqW > 0 -> reqW
      reqH != null && reqH > 0 -> (srcW.toDouble() * reqH / srcH).roundToInt().coerceAtLeast(1)
      else -> srcW
    }
    val dstH = when {
      reqH != null && reqH > 0 -> reqH
      reqW != null && reqW > 0 -> (srcH.toDouble() * reqW / srcW).roundToInt().coerceAtLeast(1)
      else -> srcH
    }
    if (dstW == srcW && dstH == srcH) {
      return source
    }
    return Bitmap.createScaledBitmap(source, dstW, dstH, true)
  }

  @Suppress("DEPRECATION")
  private fun parseCompressFormat(format: String): Bitmap.CompressFormat {
    return when (format) {
      "jpg", "jpeg" -> Bitmap.CompressFormat.JPEG
      "webp" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
      } else {
        Bitmap.CompressFormat.WEBP
      }
      else -> Bitmap.CompressFormat.PNG
    }
  }

  private fun mimeTypeFor(format: String): String = when (format) {
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    else -> "image/png"
  }

  private fun extensionFor(format: String): String = when (format) {
    "jpg", "jpeg" -> "jpg"
    "webp" -> "webp"
    else -> "png"
  }

  private fun compressToBytes(
    bitmap: Bitmap,
    format: Bitmap.CompressFormat,
    quality: Int
  ): ByteArray {
    val baos = ByteArrayOutputStream()
    if (!bitmap.compress(format, quality, baos)) {
      throw IllegalStateException("Bitmap.compress returned false")
    }
    return baos.toByteArray()
  }

  private fun ReadableMap.getStringOrDefault(key: String, defaultValue: String): String {
    return if (hasKey(key) && !isNull(key)) getString(key) ?: defaultValue else defaultValue
  }

  private fun ReadableMap.getDoubleOrDefault(key: String, defaultValue: Double): Double {
    return if (hasKey(key) && !isNull(key)) getDouble(key) else defaultValue
  }

  private fun ReadableMap.getBooleanOrDefault(key: String, defaultValue: Boolean): Boolean {
    return if (hasKey(key) && !isNull(key)) getBoolean(key) else defaultValue
  }

  private fun ReadableMap.getIntOrNull(key: String): Int? {
    return if (hasKey(key) && !isNull(key)) getDouble(key).roundToInt() else null
  }
}
