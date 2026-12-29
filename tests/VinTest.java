package com.waink.auto;
import java.io.IOException;

public class VinTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    private static void invalid(String vin) {
        check(Vin.validate(vin) != null);
    }
    public static void main(String[] args) throws Exception {
        // Example from 49 CFR 565.15 Table VI. Also exercise an X check character.
        check(Vin.validate("1G4AH59H45G118341") == null);
        check(Vin.validate("1M8GDM9AXKP042788") == null);
        String example = "1HGCM82633A004352";
        check(Vin.validate(" 1hgcm-826 33a 004352\n") == null);
        check(Vin.descriptor(example).equals("1HGCM826*3A"));
        check(Vin.descriptor("1A9ABCDEXGJ123456").equals("1A9ABCDE*GJ123"));
        invalid(null);
        invalid("");
        invalid("1HGCM82633A00435");
        invalid("1HGCM8263OA004352");
        invalid("1HGCM82633A004353");
        invalid("1HGCM82630A004352");
        invalid("1HGCM82633A00435Z");
        invalid("1111111111111111/");
        invalid("00000000000000000");
        String partial = "1HGCM826*3A";
        String json = "{\"Results\":[{\"VIN\":\"1HGCM826*3A\",\"ErrorCode\":\"6\","
                + "\"ModelYear\":\"2003\",\"Make\":\"HONDA\",\"Model\":\"Accord\",\"Trim\":null,"
                + "\"DisplacementL\":\"2.998832712\",\"EngineConfiguration\":\"V-Shaped\",\"EngineCylinders\":\"6\"}]}";
        Vin.Result r = Vin.parse(partial, json);
        check(r.year == 2003 && r.make.equals("Honda") && r.model.equals("Accord"));
        check(r.engine.equals("3.0 L V6") && r.trim.isEmpty() && r.country.isEmpty());
        for (String bad : new String[]{"", "[]", "{}", json.replace("2003","2005"),
                json.replace("\"6\"", "\"6,8\""), json.replace("Accord",""), json.replace("3A","4A")}) {
            try { Vin.parse(partial, bad); throw new AssertionError(); }
            catch (IOException expected) { }
        }
        System.out.println("VIN validation, redaction and parser tests passed.");
        if (args.length > 0 && args[0].equals("live")) {
            Vin.Result car = Vin.decode(example);
            check(car.make.equals("Honda") && car.year == 2003 && car.model.equals("Accord"));
            System.out.println(car.year + " " + car.make + " " + car.model + " " + car.trim
                + " / " + car.body + " / " + car.engine + " / " + car.transmission + " / " + car.country);
        }
    }
}
