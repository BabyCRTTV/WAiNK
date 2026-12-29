package com.waink.auto;
import java.io.*;
import java.util.*;
public class CheckValuation {
    static long n = 0;
    static void check(Valuation.Result r) {
        if (r==null || r.count<3 || r.low<1000 || r.high>3000000 || r.low>r.mid || r.mid>r.high ||
            r.year>2027 || r.year<1940 || r.miles<0 || r.miles>500000)
            throw new AssertionError("Bad result #"+n);
        n++;
    }
    static void show(Valuation.Result r) {
        check(r);
        System.out.println(r.make+" "+r.model+" "+r.year+" "+r.trim+"  $"+r.mid+" ($"+r.low+"–"+r.high+") "+r.note);
    }
    public static void main(String[] args) throws Exception {
        long start = System.currentTimeMillis();
        Valuation v = new Valuation(new FileInputStream("prices.tsv"));
        System.out.println("Loaded in "+(System.currentTimeMillis()-start)+" ms");
        show(v.estimate("Honda","Odyssey",2018,135000,"Elite"));
        show(v.estimate("Honda","Odyssey",2018,135000));
        show(v.estimate("Honda","Odyssey",2018,95000));
        show(v.estimate("Honda","Odyssey",2018,-1));
        show(v.estimate("Lexus","LS",2001,-1));
        show(v.estimate("Subaru","Outback",2002,155000));
        show(v.estimate("Ford","F-150 Raptor",2022,-1));
        show(v.estimate("BMW","3 series",2023,-1));
        show(v.estimate("Chevy","Silverado",2022,65000));
        show(v.estimate("Toyota","Camry",2021,54000));
        if (v.estimate("Toyota","Camry",2021,54000,"XYZ")!=null||
            v.estimate("Honda","Civic",1800,100000)!=null||
            v.estimate("Wrong","Wrong",-1,-1)!=null||
            v.estimate("Honda","Odyssey",2018,999999).mileageMatched||
            v.estimate("Honda","Odyssey",2018,-1).count!=102) throw new AssertionError();
        int nm=0, ny=0, nt=0;
        for(String a:v.makes()) for(String b:v.models(a)) {
            nm++;
            int prev = Integer.MAX_VALUE;
            for(int y : v.years(a,b)) {
                if (y>=prev) throw new AssertionError("Years");
                prev=y;
                ny++;
                check(v.estimate(a,b,y,-1));
                check(v.estimate(a,b,y,25000));
                check(v.estimate(a,b,y,100000));
                for(String t:v.trims(a,b,y)) {
                    nt++;
                    check(v.estimate(a,b,y,-1,t));
                }
            }
        }
        System.out.println(v.makes().length+" makes, "+nm+" models, "+ny+" years, "+nt+" trims, "+n+" checked");
        if (args.length==0) return;
        int matched=0,total=0;
        try(BufferedReader br=new BufferedReader(new InputStreamReader(new FileInputStream(args[0]),"UTF-8"))) {
            for(String s; (s=br.readLine())!=null;) {
                String[] cols=s.split("\t");
                total++;
                for(int y : v.years(cols[0],cols[1])) {
                    if (y>=Integer.parseInt(cols[2]) && y<=Integer.parseInt(cols[3])) {
                        check(v.estimate(cols[0],cols[1],y,-1));
                        matched++;break;
                    }
                }
            }
        }
        System.out.println("Classifier labels with US price in year range "+matched+"/"+total);
    }
}
