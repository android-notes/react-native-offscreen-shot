package com.offscreenshot;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import android.widget.FrameLayout;
import androidx.test.annotation.UiThreadTest;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class OffscreenViewCaptureTest {
  private static final int SIZE = 40;
  private final Context mContext = ApplicationProvider.getApplicationContext();

  @Test
  @UiThreadTest
  public void viewOutsideHardwareWindowFallsBack() {
    Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
    View view = layout(colorView(Color.RED), SIZE, SIZE);

    assertFalse(OffscreenViewCapture.drawIfSupported(view, new Canvas(bitmap)));
    assertEquals(Color.TRANSPARENT, bitmap.getPixel(SIZE / 2, SIZE / 2));
  }

  @Test
  @UiThreadTest
  @SdkSuppress(minSdkVersion = 29)
  public void rendersTheScrolledViewportOfTheView() {
    FrameLayout container = new FrameLayout(mContext);
    container.addView(colorView(Color.RED), new FrameLayout.LayoutParams(SIZE, SIZE));
    FrameLayout.LayoutParams lower = new FrameLayout.LayoutParams(SIZE, SIZE);
    lower.topMargin = SIZE;
    container.addView(colorView(Color.BLUE), lower);
    layout(container, SIZE, SIZE);
    container.scrollTo(0, SIZE);

    Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
    assertTrue(OffscreenViewCapture.draw(container, new Canvas(bitmap)));
    assertEquals(Color.BLUE, bitmap.getPixel(SIZE / 2, SIZE / 2));
  }

  @Test
  @UiThreadTest
  @SdkSuppress(minSdkVersion = 29)
  public void tilesKeepEveryPixelAcrossTileBoundaries() {
    final int width = 50;
    final int height = 70;
    View view = layout(new CellView(mContext), width, height);
    Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);

    assertTrue(OffscreenViewCapture.draw(view, new Canvas(bitmap), 16, 12));
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        assertEquals(
            "pixel (" + x + ", " + y + ")", CellView.colorAt(x, y), bitmap.getPixel(x, y));
      }
    }
  }

  private View colorView(int color) {
    View view = new View(mContext);
    view.setBackgroundColor(color);
    return view;
  }

  private static View layout(View view, int width, int height) {
    view.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
    view.layout(0, 0, width, height);
    return view;
  }

  private static final class CellView extends View {
    private final Paint mPaint = new Paint();

    CellView(Context context) {
      super(context);
    }

    static int colorAt(int x, int y) {
      int cx = x / 10;
      int cy = y / 10;
      return Color.rgb((cx * 47 + 30) & 0xFF, (cy * 31 + 50) & 0xFF, ((cx + cy) * 23 + 80) & 0xFF);
    }

    @Override
    protected void onDraw(Canvas canvas) {
      for (int y = 0; y < getHeight(); y += 10) {
        for (int x = 0; x < getWidth(); x += 10) {
          mPaint.setColor(colorAt(x, y));
          canvas.drawRect(x, y, x + 10, y + 10, mPaint);
        }
      }
    }
  }
}
