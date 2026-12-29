package com.waink.auto;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.util.Arrays;

public final class BarcodeTest {
    private static final String SAMPLE = "1HGCM82633A004352";
    private static void expect(String name, String actual, String expected) {
        if (!expected.equals(actual)) throw new AssertionError(name);
    }
    private static void scan(BarcodeFormat format, String text, int angle, boolean invert,
                             String expected) throws Exception {
        long t = System.nanoTime();
        boolean square = format == BarcodeFormat.QR_CODE || format == BarcodeFormat.DATA_MATRIX;
        BitMatrix bits = new MultiFormatWriter().encode(text, format, square ? 420 : 900, square ? 420 : 84);
        int w = 1300, h = 1300;
        byte[] data = new byte[w*h];
        Arrays.fill(data, invert ? 0 : (byte)255);
        double cos = Math.cos(Math.toRadians(angle)), sin = Math.sin(Math.toRadians(angle));
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double dx = x - w * .49, dy = y - h * .43;
                int u = (int)Math.round(dx * cos - dy * sin + bits.getWidth()/2.);
                int v = (int)Math.round(dx * sin + dy * cos + bits.getHeight()/2.);
                if (u < 0 || u >= bits.getWidth() || v < 0 || v >= bits.getHeight()) continue;
                data[x+y*w] = (bits.get(u,v) ^ invert) ? (byte)0 : (byte)255;
            }
        }
        String name = format+" "+angle+"°"+(invert?" inverted":"");
        expect(name, Barcode.readLuma(data, w, h), expected);
        System.out.println("Passed " + name + " (" + (System.nanoTime()-t)/1000000 + " ms)");
    }
    public static void main(String[] args) throws Exception {
        expect("missing frame", Barcode.read(null), "");
        expect("arbitrary text", Barcode.extract("https://example.net/"), "");
        expect("ambiguous", Barcode.extract(SAMPLE + " 1M8GDM9AXKP042788"), "");
        expect("whitespace", Barcode.extract(" 1hgcm826-33a004352 "), SAMPLE);
        expect("blank image", Barcode.readLuma(new byte[640*480],640,480),"");
        scan(BarcodeFormat.CODE_39,SAMPLE,0,false,SAMPLE);
        scan(BarcodeFormat.CODE_39,"I"+SAMPLE,10,false,SAMPLE);
        scan(BarcodeFormat.CODE_128,SAMPLE,90,false,SAMPLE);
        scan(BarcodeFormat.CODE_128,SAMPLE,180,true,SAMPLE);
        scan(BarcodeFormat.CODE_93,SAMPLE,270,true,SAMPLE);
        scan(BarcodeFormat.QR_CODE,"https://example.org/?vin="+SAMPLE+"&x=1",14,false,SAMPLE);
        scan(BarcodeFormat.DATA_MATRIX,SAMPLE,0,false,SAMPLE);
        scan(BarcodeFormat.PDF_417,"VIN: "+SAMPLE,0,false,SAMPLE);
        scan(BarcodeFormat.CODE_39,"1HGCM82633A004353",0,false,"");
    }
}
