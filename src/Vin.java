package com.waink.auto;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * U.S. VIN checking (49 CFR 565.15) and NHTSA vPIC partial decoding.
 * https://vpic.nhtsa.dot.gov/api/ (Decode VIN, flat format).
 * No local cache, analytics or full-VIN transmission.
 */
public final class Vin {
    private Vin() {}

    private static final String ENDPOINT =
        "https://vpic.nhtsa.dot.gov/api/vehicles/DecodeVinValues/";
    private static final int[] WEIGHTS = {8,7,6,5,4,3,2,10,0,9,8,7,6,5,4,3,2};
    private static final String LETTER_VALUES = "12345678012345070923456789";
    private static final String YEARS = "ABCDEFGHJKLMNPRSTVWXY123456789";
    private static final String NO_MATCH =
        "NHTSA couldn’t identify a single year, make and model. Check the VIN or select the car manually.";

    public static String normalize(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[\\s\\p{Zs}-]", "").toUpperCase(Locale.US);
    }

    /** Returns null on success, or a user-facing validation message. */
    public static String validate(String raw) {
        String vin = normalize(raw);
        if (vin.length() != 17) return "Enter all 17 characters of a U.S. VIN.";
        if (!vin.matches("[A-HJ-NPR-Z0-9]{17}"))
            return "Use letters and digits only. A VIN never contains I, O or Q.";
        if (YEARS.indexOf(vin.charAt(9)) == -1)
            return "Check the model year code at position 10.";
        if (!vin.substring(13).matches("[0-9]{4}"))
            return "The last four characters of a U.S. VIN must be digits.";
        int sum = 0;
        for (int i = 0; i < vin.length(); i++) {
            char c = vin.charAt(i);
            int n = c <= '9' ? c - '0' : LETTER_VALUES.charAt(c - 'A') - '0';
            sum += n * WEIGHTS[i];
        }
        if (vin.charAt(8) != "0123456789X".charAt(sum % 11))
            return "VIN check digit mismatch. Verify all 17 characters or rescan the label.";
        return null;
    }

    // Position 9 is always suppressed. Low-volume manufacturers identify
    // themselves with positions 12–14 too. Never send the serial number.
    static String descriptor(String vin) {
        return vin.substring(0, 8) + "*" + vin.substring(9, vin.charAt(2) == '9' ? 14 : 11);
    }

    /** Blocking. Invoke on a worker thread, after the user chooses VIN lookup. */
    public static Result decode(String raw) throws IOException {
        String vin = normalize(raw);
        String error = validate(vin);
        if (error != null) throw new IllegalArgumentException(error);
        String id = descriptor(vin);
        String json;
        HttpsURLConnection request = null;
        try {
            request = (HttpsURLConnection) new URL(ENDPOINT + id + "?format=json").openConnection();
            request.setInstanceFollowRedirects(false);
            request.setUseCaches(false);
            request.setConnectTimeout(8000);
            request.setReadTimeout(12000);
            request.setRequestProperty("Accept", "application/json");
            request.setRequestProperty("User-Agent", "WAiNK-Android/1.0");
            if (request.getResponseCode() != 200) throw new IOException();
            try (InputStream in = request.getInputStream();
                 InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                StringBuilder data = new StringBuilder(8192);
                char[] buffer = new char[4096];
                for (int n; (n = reader.read(buffer)) != -1; ) {
                    if (data.length() + n > 262144) throw new IOException();
                    data.append(buffer, 0, n);
                }
                json = data.toString();
            }
        } catch (IOException | SecurityException problem) {
            throw new IOException("Couldn’t reach NHTSA. Check your connection and try again, or select a car manually.");
        } finally {
            if (request != null) request.disconnect();
        }
        return parse(id, json);
    }

    static Result parse(String id, String json) throws IOException {
        try {
            JSONObject root = new JSONObject(json);
            if (root.getJSONArray("Results").length() != 1) throw new IOException(NO_MATCH);
            JSONObject data = root.getJSONArray("Results").getJSONObject(0);
            // Code 6 is expected because we intentionally omit the serial number.
            if (!id.equals(data.optString("VIN")) || !data.optString("ErrorCode").matches("[06]"))
                throw new IOException(NO_MATCH);
            Result result = new Result(data);
            if (result.make.isEmpty() || result.model.isEmpty() || result.year < 1981
                    || result.year > 2099 || YEARS.charAt((result.year - 1980) % 30) != id.charAt(9))
                throw new IOException(NO_MATCH);
            return result;
        } catch (JSONException badResponse) {
            throw new IOException(NO_MATCH);
        }
    }

    private static String read(JSONObject row, String key) {
        if (row.isNull(key)) return "";
        String s = row.optString(key, "").trim();
        return s.equalsIgnoreCase("Not Applicable") || s.equalsIgnoreCase("Unknown")
                || s.equalsIgnoreCase("Other") || s.equalsIgnoreCase("null") ? "" : s;
    }

    private static String displayName(String s) {
        if (s.matches("BMW|GMC|MINI|FIAT|RAM|BYD|MG|AC|AM GENERAL|USA|GEO|AMC|TVR")) return s;
        if (s.equals("UNITED STATES (USA)")) return "USA";
        if (s.equals("KOREA (SOUTH)")) return "South Korea";
        if (s.equals("MCLAREN")) return "McLaren";
        StringBuilder name = new StringBuilder();
        boolean title = true;
        for (char c : s.toLowerCase(Locale.US).toCharArray()) {
            name.append(title ? Character.toUpperCase(c) : c);
            title = c == ' ' || c == '-' || c == '(';
        }
        return name.toString();
    }

    private static String motor(JSONObject row) {
        double displacement = row.optDouble("DisplacementL", 0);
        String liters = displacement > 0 && displacement < 100
                ? String.format(Locale.US, "%.1f L", displacement) : "";
        String cylinders = read(row, "EngineCylinders");
        if (!cylinders.matches("[1-9][0-9]?")) return liters;
        String config = read(row, "EngineConfiguration");
        String layout;
        if ("V-Shaped".equalsIgnoreCase(config)) layout = "V" + cylinders;
        else if ("In-Line".equalsIgnoreCase(config)) layout = "I" + cylinders;
        else if (config.toLowerCase(Locale.US).contains("opposed")) layout = "Flat-" + cylinders;
        else layout = cylinders + " cyl";
        return (liters + " " + layout).trim();
    }

    public static final class Result {
        public final int year;
        public final String make, model, trim, body, drive, engine, transmission, fuel, country;

        private Result(JSONObject row) {
            year = row.optInt("ModelYear", 0);
            make = displayName(read(row, "Make"));
            model = read(row, "Model");
            trim = read(row, "Trim");
            String type = read(row, "BodyClass");
            if (type.contains("[SUV]") && type.contains("[MPV]")) type = "SUV / MPV";
            else if (type.equals("Sedan/Saloon")) type = "Sedan";
            else if (type.contains("[CUV]")) type = "Crossover";
            else if (type.equals("Hatchback/Liftback/Notchback")) type = "Hatchback / Liftback";
            body = type;
            drive = read(row, "DriveType").replaceFirst("^(AWD|4WD|FWD|RWD|2WD)/.*$", "$1");
            engine = motor(row);
            String speeds = read(row, "TransmissionSpeeds");
            String style = read(row, "TransmissionStyle");
            transmission = speeds.matches("[1-9][0-9]?") ? (speeds + "-speed " + style).trim() : style;
            fuel = read(row, "FuelTypePrimary");
            country = displayName(read(row, "PlantCountry"));
        }
    }
}
