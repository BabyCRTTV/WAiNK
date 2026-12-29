package com.waink.auto;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Offline quartiles of comparable US asking prices. No network or Android dependencies. */
public final class Valuation {
    public static final String CREDITS =
        "U.S. used listings · October 17, 2026\n\n"
        + "Estimates show the median and middle 50% of asking prices for a model year. "
        + "These are historical asking prices. Actual sales, trade-ins, local prices, condition and options can vary. "
        + "Some model names cover multiple versions. Select a version or trim when available.\n\n"
        + "When you enter mileage, the app looks for similar readings, widening the range up to 25,000 miles either way. "
        + "If fewer than three remain, it shows the all-mileage range and flags the fallback. "
        + "Small samples can be unreliable.\n\n"
        + "Price data adapted from USA Used Car Market Dataset (Cars.com), AutoMarketAPI (KTHESAT STUDIO), 2026. "
        + "Filtered to used listings, deduplicated by VIN and grouped by model, year and trim. "
        + "Mileage rounded to 100 miles and prices to $50. Identifiers removed.\n"
        + "https://huggingface.co/datasets/KTHESAT/usa-used-car-market-cars-com\n"
        + "CC BY 4.0 · https://creativecommons.org/licenses/by/4.0/";

    public static final class Result {
        public final String make, model, trim, note;
        public final int low, mid, high, count, miles, year;
        public final boolean mileageMatched;

        private Result(Series s, int yr, String t, int[] mileage, int[] prices, int n,
                       boolean requested, boolean matched) {
            make = s.make;
            model = s.model;
            trim = t;
            year = yr;
            count = n;
            mileageMatched = matched;
            Arrays.sort(mileage, 0, n);
            Arrays.sort(prices, 0, n);
            miles = percentile(mileage, n, 2, 100);
            low = percentile(prices, n, 1, 50);
            mid = percentile(prices, n, 2, 50);
            high = percentile(prices, n, 3, 50);
            note = (requested && !matched ? "No close mileage match. All mileages. " : "")
                 + String.format(Locale.US, "%,d listings · median %,d mi", n, miles)
                 + (n < 10 ? " · Small sample" : "");
        }

        // Linearly interpolated quartile, rounded to the source precision.
        private static int percentile(int[] a, int n, int quartile, int unit) {
            double position = (n - 1) * quartile / 4.0;
            int left = (int)position;
            double value = a[left] + (position - left) * (a[Math.min(left + 1, n - 1)] - a[left]);
            return unit * (int)Math.round(value / unit);
        }
    }

    private static final class Brand {
        final String name;
        final Map<String,Series> models = new HashMap<>();
        Brand(String name) { this.name = name; }
    }
    private static final class Series {
        final String make, model;
        final TreeMap<Integer,String> byYear = new TreeMap<>(Collections.reverseOrder());
        Series(String make, String model) { this.make = make; this.model = model; }
    }
    private final Map<String,Brand> brands = new HashMap<>();

    /** Consumes and closes the stream. Parse only the year/vehicle index on startup. */
    public Valuation(InputStream input) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8), 65536)) {
            String row;
            while ((row = reader.readLine()) != null) {
                if (row.isEmpty()) continue;
                int i = row.indexOf('\t'), j = row.indexOf('\t', i+1), k = row.indexOf('\t', j+1);
                if (i < 1 || j <= i+1 || k <= j+1) throw new IOException("Invalid price record");
                String make = row.substring(0,i), model = row.substring(i+1,j);
                int year = Integer.parseInt(row.substring(j+1,k));
                String a = key(make), b = key(model);
                Brand brand = brands.get(a);
                if (brand == null) brands.put(a, brand = new Brand(make));
                Series series = brand.models.get(b);
                if (series == null) brand.models.put(b, series = new Series(make, model));
                if (series.byYear.put(year, row.substring(k+1)) != null)
                    throw new IOException("Duplicate model year in price index");
            }
        }
        if (brands.isEmpty()) throw new IOException("Empty price index");
    }

    private static String key(String value) {
        if (value == null) return "";
        StringBuilder result = new StringBuilder(value.length());
        for (int i=0; i<value.length(); i++) {
            char c = Character.toLowerCase(value.charAt(i));
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '+') result.append(c);
        }
        return result.toString();
    }

    private static String brandKey(String make) {
        String a = key(make);
        switch (a) {
            case "mercedes": case "mercedesamg": case "mb": return "mercedesbenz";
            case "vw": return "volkswagen";
            case "chevy": return "chevrolet";
            default: return a;
        }
    }

    private Series series(String make, String model) {
        String a = brandKey(make), b = key(model);
        Brand brand = brands.get(a);
        if (brand == null || b.isEmpty()) return null;
        if (key(make).equals("mercedesamg") && !b.startsWith("amg")) b = "amg" + b;
        if (brand.models.containsKey(b)) return brand.models.get(b);
        // Deliberately conservative aliases. Do not guess an unrelated trim, model or year.
        switch (a + "/" + b) {
            case "acura/nsx2ndgen": b = "nsx"; break;
            case "audi/a4b9": b = "a4"; break;
            case "audi/a5b9": b = "a5"; break;
            case "audi/a74g": b = "a7"; break;
            case "audi/a8d4": b = "a8"; break;
            case "audi/etronsuv": b = "etron"; break;
            case "bmw/i4": b = "i4grancoupe"; break;
            case "bmw/2seriescoupe": b = "2series"; break;
            case "bmw/3seriese92": b = "3series"; break;
            case "bmw/4seriescoupe": b = "4series"; break;
            case "bmw/6seriesf12f13": b = "6series"; break;
            case "chevrolet/aveosedan": case "chevrolet/aveot250hatchback": b = "aveo"; break;
            case "ford/mustangshelbygt500": b = "shelbygt500"; break;
            case "ford/f250superduty": b = "f250"; break;
            case "ford/f350superduty": b = "f350"; break;
            case "ford/f450superduty": b = "f450"; break;
            case "hyundai/elantraavantehd": b = "elantra"; break;
            case "jaguar/xk2006": b = "xk"; break;
            case "landrover/freelander": b = "lr2"; break;
            case "mazda/mazda62ndgenfacelift": b = "mazda6"; break;
            case "mazda/miata": case "mazda/mx5": b = "mx5miata"; break;
            case "mercedesbenz/clsc218": b = "clsclass"; break;
            case "mercedesbenz/eclasscabriolet": case "mercedesbenz/eclasscoupe": b = "eclass"; break;
            case "mercedesbenz/gl": b = "glclass"; break;
            case "mercedesbenz/glk": b = "glkclass"; break;
            case "mercedesbenz/maybachsclass": b = "maybachs"; break;
            case "mercedesbenz/ml": b = "mclass"; break;
            case "mercedesbenz/slr231": b = "slclass"; break;
            case "mercedesbenz/slk": b = "slkclass"; break;
            case "tesla/modelsrefresh": b = "models"; break;
            case "volkswagen/passatcc": b = "cc"; break;
            case "volvo/c302007": b = "c30"; break;
            case "volvo/c40recharge": b = "c40rechargepureelectric"; break;
            default:
                if (a.equals("bmw") && b.matches("m?[1-8][0-9]{2}(i|xi|ixdrive|xdrive)"))
                    b = b.substring(0, b.startsWith("m") ? 4 : 3);
                else if (a.equals("mazda") && b.matches("[2356]")) b = "mazda"+b;
                else return null;
        }
        return brand.models.get(b);
    }

    public String[] makes() {
        String[] out = new String[brands.size()];
        int i = 0;
        for (Brand b : brands.values()) out[i++] = b.name;
        Arrays.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    public String[] models(String make) {
        Brand brand = brands.get(brandKey(make));
        if (brand == null) return new String[0];
        String[] out = new String[brand.models.size()];
        int i = 0;
        for (Series s : brand.models.values()) out[i++] = s.model;
        Arrays.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** Available model years in descending order. */
    public int[] years(String make, String model) {
        Series s = series(make, model);
        if (s == null) return new int[0];
        int[] out = new int[s.byYear.size()];
        int i = 0;
        for (int y : s.byYear.keySet()) out[i++] = y;
        return out;
    }

    /** Versions/trims with at least three listings. Excludes the all-trims option. */
    public String[] trims(String make, String model, int year) {
        Series s = series(make, model);
        String row = s == null ? null : s.byYear.get(year);
        if (row == null) return new String[0];
        ArrayList<String> out = new ArrayList<>();
        for (int i=0; i<row.length();) {
            int bar = row.indexOf('|',i), stop = row.indexOf('\t',bar+1);
            if (bar>i) out.add(row.substring(i,bar));
            if (stop<0) break;
            i = stop+1;
        }
        return out.toArray(new String[0]);
    }

    public Result estimate(String make, String model, int year, int miles) {
        return estimate(make, model, year, miles, null);
    }

    /** A negative mileage requests all mileages. Unsupported vehicles and trims return null. */
    public Result estimate(String make, String model, int year, int miles, String trim) {
        Series series = series(make,model);
        String row = series == null ? null : series.byYear.get(year);
        if (row == null) return null;
        String selected = trim == null ? "" : trim.trim();
        boolean any = selected.isEmpty();
        // Each pair is "mi/100:usd/50" and takes at least five characters including separator.
        int capacity = 1 + row.length()/5;
        int[] mileage = new int[capacity], prices = new int[capacity];
        int n = 0;
        for (int i=0; i<row.length();) {
            int bar = row.indexOf('|',i), stop = row.indexOf('\t',bar+1);
            if (stop<0) stop = row.length();
            if (any || row.substring(i,bar).equalsIgnoreCase(selected)) {
                if (!any) selected = row.substring(i,bar);
                int pos = bar+1;
                while (pos<stop) {
                    int m = 0, p = 0;
                    while (pos<stop && row.charAt(pos)!=':') m = m*10 + row.charAt(pos++) - '0';
                    pos++;
                    while (pos<stop && row.charAt(pos)!=',') p = p*10 + row.charAt(pos++) - '0';
                    pos++;
                    mileage[n] = m*100;
                    prices[n++] = p*50;
                }
            }
            i = stop+1;
        }
        if (n < 3) return null;
        boolean matched = false;
        if (miles >= 0) {
            int band = Math.max(5000, Math.min(15000, miles/10));
            while (true) {
                int close = 0;
                for (int i=0; i<n; i++) if (Math.abs(mileage[i]-miles) <= band) close++;
                if (close >= 10 || close == n || band == 25000) {
                    if (close >= 3) {
                        matched = true;
                        int j = 0;
                        for (int i=0; i<n; i++) {
                            if (Math.abs(mileage[i]-miles) <= band) {
                                mileage[j] = mileage[i];
                                prices[j++] = prices[i];
                            }
                        }
                        n = j;
                    }
                    break;
                }
                band = Math.min(25000, band*2);
            }
        }
        return new Result(series,year,selected,mileage,prices,n,miles >= 0,matched);
    }
}
