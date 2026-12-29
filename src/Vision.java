package com.waink.auto;

import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import org.json.JSONArray;
import org.json.JSONObject;
import org.tensorflow.lite.Interpreter;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** All calls, including close(), belong to the same background thread.
 *  The caller owns the input images and limits preview calls to about 1.7 fps.
 */
public final class Vision implements Closeable {
    private static final int DET = 320, SIZE = 384, N = 897, BACKGROUND = 896;
    private final AssetManager assets;
    private final JSONArray labels;
    private Interpreter detector, classifier;
    private final Bitmap small = Bitmap.createBitmap(DET, DET, Bitmap.Config.ARGB_8888);
    private final Bitmap square = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
    private final Canvas detCanvas = new Canvas(small);
    private final Canvas clsCanvas = new Canvas(square);
    private final Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final int[] pixels = new int[SIZE * SIZE];
    private final ByteBuffer detPixels = direct(DET * DET * 3);
    private final ByteBuffer clsPixels = direct(SIZE * SIZE * 3 * 4);
    private final Object[] inputs = {detPixels};
    private final float[][][] boxes = new float[1][25][4];
    private final float[][] categories = new float[1][25];
    private final float[][] scores = new float[1][25];
    private final float[] count = new float[1];
    private final Map<Integer, Object> outputs = new HashMap<>();
    private final float[][] logits = new float[1][N];

    public Vision(AssetManager assets) throws Exception {
        this.assets = assets;
        try (InputStream in = assets.open("class_mapping.json")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int length;
            while ((length = in.read(buf)) != -1) bytes.write(buf, 0, length);
            labels = new JSONArray(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        }
        if (labels.length() != N) throw new IOException("Unexpected classifier label count");
        for (int i = 0; i < N; i++) {
            JSONObject row = labels.getJSONObject(i);
            if (row.getInt("index") != i || "BACKGROUND".equals(row.optString("rarity")) != (i == BACKGROUND)) {
                throw new IOException("Mismatched model labels");
            }
        }
        outputs.put(0, boxes);
        outputs.put(1, categories);
        outputs.put(2, scores);
        outputs.put(3, count);
        detector = interpreter("detector.tflite", 2);
    }

    private static ByteBuffer direct(int capacity) {
        return ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder());
    }

    private Interpreter interpreter(String name, int threads) throws IOException {
        ByteBuffer weights;
        try (AssetFileDescriptor file = assets.openFd(name);
             FileInputStream in = file.createInputStream()) {
            weights = in.getChannel().map(FileChannel.MapMode.READ_ONLY,
                    file.getStartOffset(), file.getLength());
        } catch (IOException notMapped) {
            // A compressed asset has no file descriptor. AssetInputStream reports its exact size.
            try (InputStream in = assets.open(name)) {
                weights = direct(in.available());
                byte[] chunk = new byte[65536];
                int length;
                while ((length = in.read(chunk)) != -1) weights.put(chunk, 0, length);
                weights.flip();
            }
        }
        return new Interpreter(weights, new Interpreter.Options().setNumThreads(threads));
    }

    private static Bitmap readable(Bitmap frame) throws IOException {
        if (frame == null || frame.isRecycled()) throw new IOException("Image unavailable");
        if (frame.getConfig() != Bitmap.Config.HARDWARE) return frame;
        Bitmap software = frame.copy(Bitmap.Config.ARGB_8888, false);
        if (software == null) throw new IOException("Could not read photo");
        return software;
    }

    public RectF find(Bitmap frame) throws Exception {
        Bitmap bitmap = readable(frame);
        try {
            return detect(bitmap);
        } finally {
            if (bitmap != frame) bitmap.recycle();
        }
    }

    private static float clamp(float value) {
        return Math.min(1f, Math.max(0f, value));
    }

    private RectF detect(Bitmap frame) {
        if (detector == null) throw new IllegalStateException("Vision closed");
        // Preserve aspect ratio, and undo the letterbox transform before reporting coordinates.
        float scale = (float) DET / Math.max(frame.getWidth(), frame.getHeight());
        float width = frame.getWidth() * scale, height = frame.getHeight() * scale;
        float dx = (DET - width) * 0.5f, dy = (DET - height) * 0.5f;
        detCanvas.drawColor(0xff7f7f7f);
        detCanvas.drawBitmap(frame, null, new RectF(dx, dy, dx + width, dy + height), filter);
        small.getPixels(pixels, 0, DET, 0, 0, DET, DET);
        detPixels.rewind();
        for (int i = 0; i < DET * DET; i++) {
            int rgb = pixels[i];
            detPixels.put((byte) (rgb >>> 16)).put((byte) (rgb >>> 8)).put((byte) rgb);
        }
        detPixels.rewind();
        detector.runForMultipleInputsOutputs(inputs, outputs);

        RectF best = null;
        float bestRank = 0f;
        for (int i = 0; i < Math.min(25, (int) count[0]); i++) {
            int category = Math.round(categories[0][i]);
            float confidence = scores[0][i];
            if ((category != 2 && category != 7) || confidence < 0.33f) continue;
            float[] box = boxes[0][i];
            RectF r = new RectF(clamp((DET * box[1] - dx) / width),
                    clamp((DET * box[0] - dy) / height),
                    clamp((DET * box[3] - dx) / width),
                    clamp((DET * box[2] - dy) / height));
            if (r.isEmpty() || Math.min(r.width() * width, r.height() * height) < 10f) continue;
            float x = r.centerX() - 0.5f, y = r.centerY() - 0.5f;
            float center = 1f / (1f + 10f * (x * x + y * y));
            float size = (float) Math.sqrt(r.width() * r.height());
            float rank = confidence * center * (0.32f + size);
            if (rank > bestRank) {
                bestRank = rank;
                best = r;
            }
        }
        return best;
    }

    public JSONObject identify(Bitmap frame) throws Exception {
        Bitmap bitmap = readable(frame);
        try {
            RectF box = detect(bitmap);
            if (classifier == null) classifier = interpreter("car_classifier.tflite", 3);
            int w = bitmap.getWidth(), h = bitmap.getHeight();
            int side = Math.min(w, h);
            float cx = w * 0.5f, cy = h * 0.5f;
            if (box != null) {
                // Include a small amount of context around the vehicle, without leaving the photo.
                side = Math.min(side, Math.max(1, Math.round(1.10f * Math.max(box.width() * w, box.height() * h))));
                cx = box.centerX() * w;
                cy = box.centerY() * h;
            }
            int x = Math.max(0, Math.min(w - side, Math.round(cx - side * 0.5f)));
            int y = Math.max(0, Math.min(h - side, Math.round(cy - side * 0.5f)));
            clsCanvas.drawColor(0xff7f7f7f);
            clsCanvas.drawBitmap(bitmap, new Rect(x, y, x + side, y + side), new Rect(0, 0, SIZE, SIZE), filter);
            square.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE);
            clsPixels.rewind();
            for (int rgb : pixels) {
                clsPixels.putFloat((((rgb >>> 16) & 255) / 255f - 0.485f) / 0.229f);
                clsPixels.putFloat((((rgb >>> 8) & 255) / 255f - 0.456f) / 0.224f);
                clsPixels.putFloat(((rgb & 255) / 255f - 0.406f) / 0.225f);
            }
            clsPixels.rewind();
            classifier.run(clsPixels, logits);
            return results(box != null);
        } finally {
            if (bitmap != frame) bitmap.recycle();
        }
    }

    private static double threshold(String rarity) {
        switch (rarity) {
            case "COMMON": return 0.40;
            case "RARE": return 0.60;
            case "ULTRA_RARE": return 0.65;
            case "EPIC": return 0.67;
            case "LEGENDARY": return 0.70;
            default: return 0.50;
        }
    }

    private JSONObject results(boolean detected) throws Exception {
        JSONArray matches = new JSONArray();
        JSONObject answer = new JSONObject().put("matches", matches).put("uncertain", true);
        float[] raw = logits[0];
        float peak = Float.NEGATIVE_INFINITY;
        int[] top = {-1, -1, -1};
        for (int i = 0; i < N; i++) {
            if (!Float.isFinite(raw[i])) return answer;
            peak = Math.max(peak, raw[i]);
            if (i == BACKGROUND) continue;
            for (int j = 0; j < top.length; j++) {
                if (top[j] == -1 || raw[i] > raw[top[j]]) {
                    for (int k = top.length - 1; k > j; k--) top[k] = top[k - 1];
                    top[j] = i;
                    break;
                }
            }
        }
        if (raw[BACKGROUND] >= peak) return answer;
        // Softmax over all 897 logits, including the background class.
        double sum = 0;
        for (float value : raw) sum += Math.exp(value - peak);
        double best = 1 / sum;
        String rarity = labels.getJSONObject(top[0]).getString("rarity");
        // A close crop can hide the outline from EfficientDet. In that case require
        // strong classifier evidence, and still flag the match for confirmation.
        if (best < 0.05 || (!detected && best < Math.max(0.55, threshold(rarity)))) return answer;
        double next = Math.exp(raw[top[1]] - peak) / sum;
        answer.put("uncertain", !detected || best < threshold(rarity) || best - next < 0.15);
        for (int i : top) {
            double score = Math.exp(raw[i] - peak) / sum;
            if (score < 0.005) break;
            JSONObject label = labels.getJSONObject(i);
            matches.put(new JSONObject()
                    .put("make", label.getString("make"))
                    .put("model", label.getString("model"))
                    .put("generation", label.isNull("generation") ? "" : label.getString("generation"))
                    .put("start", label.getInt("year_start"))
                    .put("end", label.getInt("year_end"))
                    .put("rarity", label.getString("rarity"))
                    .put("score", score));
        }
        return answer;
    }

    @Override public void close() {
        try {
            if (classifier != null) classifier.close();
        } finally {
            classifier = null;
            try {
                if (detector != null) detector.close();
            } finally {
                detector = null;
                if (!small.isRecycled()) small.recycle();
                if (!square.isRecycled()) square.recycle();
            }
        }
    }
}
