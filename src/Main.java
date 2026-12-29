package com.waink.auto;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.hardware.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.json.*;

public final class Main extends Activity implements SensorEventListener {
    static final String HOME="https://appassets.androidplatform.net/";
    static final int PERMISSION=3, PICK=5;
    final ExecutorService eyes=Executors.newSingleThreadExecutor(), network=Executors.newSingleThreadExecutor(),
        data=Executors.newSingleThreadExecutor();
    final Handler ui=new Handler(Looper.getMainLooper());
    final AtomicBoolean finding=new AtomicBoolean();
    volatile boolean foreground,dead;
    boolean loaded,tracking,asking,pausedByUser;
    int pickId;
    boolean pickVin;
    volatile int currentId;
    volatile byte[] still;
    volatile Valuation prices;
    Vision vision;
    SensorManager sensors;
    Lens lens;
    WebView web;
    SharedPreferences prefs;
    public static JSONObject obj(Object... args){
        JSONObject o=new JSONObject();
        try{for(int i=0;i<args.length;i+=2)o.put((String)args[i],args[i+1]);}catch(JSONException ignored){}
        return o;
    }
    void event(String name,Object arg){
        String json=new JSONArray().put(arg).toString()+"[0]";
        ui.post(()->{
            if(dead||!loaded)return;
            web.evaluateJavascript("window.receive("+JSONObject.quote(name)+","+json+");", null);
        });
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("private",MODE_PRIVATE);
        sensors=(SensorManager)getSystemService(SENSOR_SERVICE);
        FrameLayout root=new FrameLayout(this); root.setBackgroundColor(0xff101018);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,i)->{
                Insets s=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(s.left,s.top,s.right,s.bottom); return WindowInsets.CONSUMED;
            });
        }
        lens=new Lens(this);
        web=new WebView(this);web.setBackgroundColor(Color.TRANSPARENT);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings s=web.getSettings();
        s.setJavaScriptEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);s.setDomStorageEnabled(false);s.setTextZoom(100);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                Uri u=r.getUrl();
                String path=u.getPath();
                if(u.toString().startsWith(HOME)&&path!=null){
                    try{
                        String f=path.substring(1), mime="text/plain";
                        InputStream in;
                        if(f.equals("frame.jpg")){
                            byte[] img=still;
                            in=new ByteArrayInputStream(img==null?new byte[0]:img);
                            mime="image/jpeg";
                        } else if(f.matches("[0-9]{12,16}\\.jpg")){
                            in=openFileInput(f);mime="image/jpeg";
                        } else if(f.matches("(index\\.html|app\\.js|style\\.css|BarlowCondensed-[A-Za-z]+\\.ttf|legal/[a-zA-Z0-9.\\-]+\\.txt)")){
                            if(f.endsWith(".html"))mime="text/html";
                            if(f.endsWith(".css"))mime="text/css";
                            if(f.endsWith(".js"))mime="application/javascript";
                            if(f.endsWith(".ttf"))mime="font/ttf";
                            in=getAssets().open(f);
                        } else throw new FileNotFoundException();
                        Map<String,String> h=new HashMap<>();h.put("Cache-Control","no-store");
                        return new WebResourceResponse(mime,mime.startsWith("image")||mime.startsWith("font")?null:"UTF-8",200,"OK",h,in);
                    }catch(Exception ignored){}
                }
                return new WebResourceResponse("text/plain","utf-8",404,"Not Found",null,new ByteArrayInputStream(new byte[0]));
            }
        });
        web.addJavascriptInterface(new Controller(),"Native");
        root.addView(lens.view,-1,-1);root.addView(web,-1,-1);setContentView(root);
        data.execute(()->{
            try{ prices=new Valuation(getAssets().open("prices.tsv"));event("data",true); }
            catch(Exception e){ event("data",false); }
        });
        web.loadUrl(HOME+"index.html");
        ui.postDelayed(track,750);
    }
    boolean granted(){return checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;}
    void camera(boolean userAction){
        if(!foreground||!loaded||pausedByUser)return;
        if(granted()){lens.requested=true;lens.start();return;}
        if(asking)return;
        if(!prefs.getBoolean("asked",false)||userAction){
            if(prefs.getBoolean("asked",false)&&!shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)){
                try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){}
                return;
            }
            prefs.edit().putBoolean("asked",true).apply();asking=true;
            requestPermissions(new String[]{Manifest.permission.CAMERA},PERMISSION);
        }else lens.state("denied");
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==PERMISSION){asking=false;if(granted())camera(false);else lens.state("denied");}
    }
    @Override protected void onResume(){
        super.onResume();foreground=true;web.onResume();camera(false);
        Sensor r=sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if(r!=null)sensors.registerListener(this,r,120000);
    }
    @Override protected void onPause(){
        foreground=false;lens.stop();sensors.unregisterListener(this);event("pause",true);
        web.onPause();super.onPause();
    }
    @Override public void onConfigurationChanged(Configuration c){
        super.onConfigurationChanged(c);lens.stop();ui.postDelayed(()->camera(false),120);
    }
    @Override protected void onDestroy(){
        dead=true;ui.removeCallbacksAndMessages(null);lens.stop();eyes.execute(()->{if(vision!=null)vision.close();});
        eyes.shutdown();network.shutdownNow();data.shutdown();web.destroy();super.onDestroy();
    }
    @Override public void onBackPressed(){
        if(!loaded)finish();else web.evaluateJavascript("window.back && window.back()",s->{if(!"true".equals(s))finish();});
    }
    @Override public void onSensorChanged(SensorEvent e){
        if(!loaded||!foreground||pausedByUser)return;
        float[] r=new float[9]; SensorManager.getRotationMatrixFromVector(r,e.values);
        float x=-r[2],y=-r[5];
        if(x*x+y*y<.06){x=r[1];y=r[4];}
        event("bearing",((int)Math.round(Math.toDegrees(Math.atan2(x,y)))+360)%360);
    }
    @Override public void onAccuracyChanged(Sensor s,int a){}
    Vision engine() throws Exception{
        if(vision==null)vision=new Vision(getAssets());return vision;
    }
    final Runnable track=new Runnable(){
        public void run(){
            if(dead)return;
            ui.postDelayed(this,650);
            if(!loaded||!tracking||!foreground||!lens.running||!finding.compareAndSet(false,true))return;
            Bitmap b=null;
            try{b=lens.snapshot(560);}catch(Exception ignored){}
            if(b==null){finding.set(false);return;}
            final Bitmap frame=b;
            eyes.execute(()->{
                try{RectF q=engine().find(frame);event("box",q==null?new JSONObject():obj("x",q.left,"y",q.top,"w",q.width(),"h",q.height()));}
                catch(Exception|LinkageError ex){ui.post(()->tracking=false);}
                finally{frame.recycle();finding.set(false);}
            });
        }
    };
    Bitmap gallery(Uri u) throws IOException{
        if(Build.VERSION.SDK_INT>=28){
            ImageDecoder.Source src=ImageDecoder.createSource(getContentResolver(),u);
            return ImageDecoder.decodeBitmap(src,(d,info,s)->{
                int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                float k=Math.min(1,1920f/Math.max(w,h));
                d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                d.setTargetSize(Math.max(1,Math.round(w*k)),Math.max(1,Math.round(h*k)));
                d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
            });
        }
        int angle=0;
        try(InputStream in=getContentResolver().openInputStream(u)){int orient=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);angle=orient==6?90:orient==3?180:orient==8?270:0;}catch(Exception ignored){}
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
        try(InputStream in=getContentResolver().openInputStream(u)){BitmapFactory.decodeStream(in,null,o);}
        o.inJustDecodeBounds=false;o.inSampleSize=1;
        while(Math.max(o.outWidth,o.outHeight)>o.inSampleSize*2200)o.inSampleSize*=2;
        try(InputStream in=getContentResolver().openInputStream(u)){
            Bitmap b=BitmapFactory.decodeStream(in,null,o);if(angle==0)return b;
            Matrix m=new Matrix();m.postRotate(angle);return Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);
        }
    }
    void problem(int id,String why){event("problem",obj("id",id,"message",why));}
    void analyze(Bitmap shot,Uri file,boolean vin,int id){
        eyes.execute(()->{
            Bitmap frame=shot;
            try{
                if(file!=null)frame=gallery(file);
                if(frame==null || frame.getWidth()<32 || frame.getHeight()<32)throw new IOException();
                if(currentId!=id)return;
                if(vin){
                    String code=Barcode.read(frame);
                    event("barcode",obj("id",id,"value",code));
                }else{
                    float k=Math.min(1,1280f/Math.max(frame.getWidth(),frame.getHeight()));
                    Bitmap small=Bitmap.createScaledBitmap(frame,Math.round(k*frame.getWidth()),Math.round(k*frame.getHeight()),true);
                    ByteArrayOutputStream out=new ByteArrayOutputStream();small.compress(Bitmap.CompressFormat.JPEG,89,out);
                    if(small!=frame)small.recycle();
                    if(currentId!=id)return;
                    still=out.toByteArray();event("freeze",id);
                    JSONObject result=engine().identify(frame);result.put("id",id);event("found",result);
                }
            }catch(Exception|LinkageError|OutOfMemoryError ex){problem(id,"Can’t analyze that frame. Try another photo or enter the vehicle.");}
            finally{if(frame!=null)frame.recycle();}
        });
    }
    @Override protected void onActivityResult(int request,int result,Intent intent){
        super.onActivityResult(request,result,intent);
        if(request==PICK){
            Uri uri=(intent==null)?null:intent.getData();
            if(result==RESULT_OK && uri!=null && "content".equals(uri.getScheme()))analyze(null,uri,pickVin,pickId);
            else problem(pickId,"");
        }
    }
    void initiate(String method,boolean vin,int id){
        currentId=id; tracking=false;
        if(method.equals("gallery")){
            pickId=id;pickVin=vin;
            try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),PICK);}
            catch(Exception ex){problem(id,"No photo picker was found.");}
        }else{
            try{
                Bitmap b=lens.snapshot(1920);
                if(b==null){problem(id,"Wait for a live camera view or choose a photo.");return;}
                web.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                analyze(b,null,vin,id);
            }catch(Exception ex){ problem(id,"Couldn’t capture the camera view. Try again."); }
        }
    }
    final class Controller {
        @JavascriptInterface public void ready(){
            ui.post(()->{loaded=true;camera(false);event("data",prices!=null);});
        }
        @JavascriptInterface public void preview(boolean active,boolean detect){
            ui.post(()->{
                tracking=detect&&active;
                if(pausedByUser==!active)return;
                pausedByUser=!active;
                if(active)camera(false);else lens.stop();
            });
        }
        @JavascriptInterface public void control(String which){
            ui.post(()->{if("allow".equals(which)){pausedByUser=false;camera(true);}else lens.adjust(which);});
        }
        @JavascriptInterface public void capture(String source,boolean vin,int id){ui.post(()->initiate(source,vin,id));}
        @JavascriptInterface public void clear(int id){currentId=id;still=null;}
        @JavascriptInterface public void lookup(String raw,int id){
            network.execute(()->{
                try{
                    Vin.Result v=Vin.decode(raw);
                    event("vin",obj("id",id,"make",v.make,"model",v.model,"year",v.year,"factoryTrim",v.trim,
                        "body",v.body,"drive",v.drive,"engine",v.engine,"transmission",v.transmission,"fuel",v.fuel,"country",v.country));
                }catch(IllegalArgumentException|IOException e){event("vfail",obj("id",id,"error",e.getMessage()));}
                catch(Exception e){event("vfail",obj("id",id,"error","VIN lookup unavailable. Try again later."));}
            });
        }
        @JavascriptInterface public String credits(){return Valuation.CREDITS;}
        @JavascriptInterface public boolean available(){return prices!=null;}
        @JavascriptInterface public String list(String field,String make,String model,int year){
            if(prices==null)return "[]";
            try{
                switch(field){
                    case "make":return new JSONArray(prices.makes()).toString();
                    case "model":return new JSONArray(prices.models(make)).toString();
                    case "year":return new JSONArray(prices.years(make,model)).toString();
                    case "trim":return new JSONArray(prices.trims(make,model,year)).toString();
                }
            }catch(Exception ignored){}
            return "[]";
        }
        @JavascriptInterface public String value(String make,String model,int year,int miles,String trim){
            if(prices==null)return "null";
            Valuation.Result r=prices.estimate(make,model,year,miles,trim);
            if(r==null)return "null";
            return obj("low",r.low,"mid",r.mid,"high",r.high,"count",r.count,"note",r.note,"miles",r.miles,
                "make",r.make,"model",r.model,"trim",r.trim,"year",r.year,"matched",r.mileageMatched).toString();
        }
        @JavascriptInterface public String collection(){return prefs.getString("cars","[]");}
        @JavascriptInterface public String save(String raw,boolean withPhoto){
            try{
                if(raw==null||raw.length()>50000)return "";
                JSONObject car=new JSONObject(raw);
                String id=car.optString("saved","");
                boolean fresh=id.isEmpty();
                if(fresh)id=""+System.currentTimeMillis();
                if(!id.matches("[0-9]{12,16}"))return "";
                JSONArray records=new JSONArray(collection()),output=new JSONArray();
                byte[] photo=still;
                if(fresh&&withPhoto&&photo!=null){
                    try(FileOutputStream out=openFileOutput(id+".jpg",MODE_PRIVATE)){out.write(photo);}
                }
                car.put("saved",id).put("hasPhoto",getFileStreamPath(id+".jpg").exists());
                output.put(car);
                for(int i=0;i<records.length();i++)if(!id.equals(records.getJSONObject(i).optString("saved")))output.put(records.get(i));
                if(!prefs.edit().putString("cars",output.toString()).commit()){
                    if(fresh)deleteFile(id+".jpg");
                    return "";
                }
                return id;
            }catch(Exception ex){return "";}
        }
        @JavascriptInterface public boolean remove(String id){
            if(id==null||!id.matches("[0-9]{12,16}"))return false;
            try{
                JSONArray records=new JSONArray(collection()),output=new JSONArray();
                for(int i=0;i<records.length();i++)if(!id.equals(records.getJSONObject(i).optString("saved")))output.put(records.get(i));
                if(!prefs.edit().putString("cars",output.toString()).commit())return false;
                deleteFile(id+".jpg");return true;
            }catch(Exception ex){return false;}
        }
    }
}
