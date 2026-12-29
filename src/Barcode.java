package com.waink.auto;

import android.graphics.Bitmap;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.BitArray;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.oned.MultiFormatOneDReader;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local-only VIN label recognition. Never follows a URL embedded in a symbol. */
public final class Barcode {
    private Barcode() {}

    private static final int MAX_EDGE = 2304;
    private static final Pattern VIN = Pattern.compile(
        "(?<![A-Z0-9])(?:VIN|I)?([A-HJ-NPR-Z0-9]{17})(?![A-Z0-9])");
    private static final int[] SKEW = {0, 7, -7, 15, -15, 25, -25};

    /** Worker thread. Returns a locally checked VIN or an empty string. Preserves frame. */
    public static String read(Bitmap frame) {
        if (frame == null || frame.isRecycled()) return "";
        Bitmap b = frame;
        try {
            int edge = Math.max(frame.getWidth(), frame.getHeight());
            if (edge > MAX_EDGE) {
                float scale = (float) MAX_EDGE / edge;
                b = Bitmap.createScaledBitmap(frame, Math.max(1, Math.round(frame.getWidth() * scale)),
                        Math.max(1, Math.round(frame.getHeight() * scale)), true);
            }
            // Hardware bitmaps cannot be sampled with getPixels().
            if (android.os.Build.VERSION.SDK_INT >= 26 && b.getConfig() == Bitmap.Config.HARDWARE) {
                Bitmap copy = b.copy(Bitmap.Config.ARGB_8888, false);
                if (b != frame) b.recycle();
                b = copy;
                if (b == null) return "";
            }
            int w = b.getWidth(), h = b.getHeight();
            byte[] luma = new byte[w * h];
            // Use a small strip buffer instead of duplicating the full ARGB bitmap.
            int[] strip = new int[w * Math.min(32, h)];
            for (int y = 0; y < h; y += 32) {
                int rows = Math.min(32, h - y);
                b.getPixels(strip, 0, w, 0, y, w, rows);
                for (int i = 0; i < w * rows; i++) {
                    int c = strip[i];
                    luma[w * y + i] = (byte) (((c >> 16 & 255) + 2 * (c >> 8 & 255) + (c & 255)) >> 2);
                }
            }
            return readLuma(luma, w, h);
        } catch (RuntimeException badFrame) {
            return "";
        } finally {
            if (b != null && b != frame) b.recycle();
        }
    }

    static String extract(String payload) {
        if (payload == null || payload.length() > 16384) return "";
        String text = payload.toUpperCase(Locale.US);
        String candidate = "";
        Matcher m = VIN.matcher(text);
        while (m.find()) {
            String v = m.group(1);
            if (Vin.validate(v) == null) {
                if (!candidate.isEmpty() && !v.equals(candidate)) return "";
                candidate = v;
            }
        }
        if (!candidate.isEmpty()) return candidate;
        String compact = Vin.normalize(text);
        return Vin.validate(compact) == null ? compact : "";
    }

    static String readLuma(byte[] luma, int w, int h) {
        if (w < 16 || h < 16) return "";
        BinaryBitmap image = new BinaryBitmap(new HybridBinarizer(
                new PlanarYUVLuminanceSource(luma, w, h, 0, 0, w, h, false)));
        EnumMap<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS,
                EnumSet.of(BarcodeFormat.CODE_39, BarcodeFormat.CODE_128, BarcodeFormat.CODE_93));
        MultiFormatOneDReader linear = new MultiFormatOneDReader(hints);

        // Whole-line contrast is often best for a flat, evenly lit door sticker.
        BitArray row = new BitArray(w);
        for (int i = 0; i < 65; i++) {
            int y = centerOut(i, h, 66);
            try {
                row = image.getBlackRow(y, row);
                String found = scanRow(linear, row, y);
                if (!found.isEmpty()) return found;
            } catch (NotFoundException noContrast) { /* continue to the next line */ }
        }

        // QR, Data Matrix and PDF417 can include VIN fields among other text.
        hints.put(DecodeHintType.POSSIBLE_FORMATS,
                EnumSet.of(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.PDF_417,
                        BarcodeFormat.AZTEC));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.ALSO_INVERTED, Boolean.TRUE);
        try {
            Result result = new MultiFormatReader().decode(image, hints);
            String found = extract(result.getText());
            if (!found.isEmpty()) return found;
        } catch (NotFoundException none) { /* try angled linear scans */ }

        // Local adaptive contrast tolerates shadows. Sample both orientations and
        // several angles directly from the bitmap without resampling the whole frame.
        try {
            BitMatrix bits = image.getBlackMatrix();
            for (int slope : SKEW) {
                if (Thread.currentThread().isInterrupted()) return "";
                for (int axis = 0; axis < 2; axis++) {
                    int width = axis == 0 ? w : h;
                    int height = axis == 0 ? h : w;
                    if (width < 180) continue;
                    row = new BitArray(width);
                    for (int i = 0; i < 41; i++) {
                        int y = centerOut(i, height, 42);
                        row.clear();
                        for (int x = 0; x < width; x++) {
                            int v = y + (x - width / 2) * slope / 100;
                            if (v >= 0 && v < height && (axis == 0 ? bits.get(x, v) : bits.get(v, x)))
                                row.set(x);
                        }
                        String found = scanRow(linear, row, y);
                        if (!found.isEmpty()) return found;
                    }
                }
            }
        } catch (NotFoundException noContrast) { /* empty frame */ }
        return "";
    }

    private static int centerOut(int i, int height, int steps) {
        int offset = ((i + 1) / 2) * height / steps;
        return height / 2 + ((i & 1) == 0 ? -offset : offset);
    }

    private static String scanRow(MultiFormatOneDReader reader, BitArray row, int y) {
        // Forward, reversed, and the corresponding light-on-dark variants.
        for (int attempt = 0; attempt < 4; attempt++) {
            if (attempt == 2) {
                int[] words = row.getBitArray();
                for (int i = 0; i < words.length; i++) words[i] = ~words[i];
            } else if (attempt != 0) row.reverse();
            if (row.getNextSet(0) == row.getSize()) continue;
            try {
                String value = extract(reader.decodeRow(y, row, null).getText());
                if (!value.isEmpty()) return value;
            } catch (NotFoundException miss) { /* try the next orientation */ }
        }
        return "";
    }
}
