package com.waink.auto;

import android.app.Activity;
import android.graphics.*;
import android.hardware.Camera;
import android.view.*;
import java.util.List;
import org.json.*;

@SuppressWarnings("deprecation")
final class Lens implements TextureView.SurfaceTextureListener {
    final Main app;
    final TextureView view;
    Camera hardware;
    boolean requested, running, torch, hasTorch;
    int w,h, turn, zoom=100, max=100;
    Lens(Main a){
        app=a;view=new TextureView(a);view.setSurfaceTextureListener(this);
        view.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->fit());
    }
    void fit(){
        if(w==0||h==0||view.getWidth()==0||view.getHeight()==0)return;
        int vw=view.getWidth(),vh=view.getHeight();
        float s=Math.max((float)vw/w,(float)vh/h);
        Matrix m=new Matrix();
        m.setScale(s*w/vw,s*h/vh,vw*0.5f,vh*0.5f);
        view.setTransform(m);
    }
    void state(String status){
        app.event("camera",Main.obj("state",status,"torch",torch,"flash",hasTorch,"zoom",zoom,"max",max));
    }
    void start(){
        if(!app.foreground||app.pausedByUser||!requested||!app.granted()||!view.isAvailable())return;
        if(hardware!=null){state("on");return;}
        try{
            Camera.CameraInfo info = new Camera.CameraInfo();
            int id=0;
            for(;id<Camera.getNumberOfCameras();id++){
                Camera.getCameraInfo(id,info);
                if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK)break;
            }
            if(id>=Camera.getNumberOfCameras())throw new IllegalStateException();
            turn=app.getWindowManager().getDefaultDisplay().getRotation();
            int angle=(info.orientation-90*turn+360)%360;
            hardware=Camera.open(id);
            hardware.setDisplayOrientation(angle);
            Camera.Parameters p=hardware.getParameters();
            double best=Double.MAX_VALUE;
            Camera.Size size=p.getPreviewSize();
            for(Camera.Size s:p.getSupportedPreviewSizes()){
                double score=Math.abs(1920-s.width)+Math.abs(1080-s.height)*.75;
                if(score<best){best=score;size=s;}
            }
            p.setPreviewSize(size.width,size.height);
            w=angle%180==0?size.width:size.height;
            h=angle%180==0?size.height:size.width;
            List<String> focuses=p.getSupportedFocusModes();
            if(focuses!=null && focuses.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            else if(focuses!=null && focuses.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);
            hasTorch=p.getSupportedFlashModes()!=null && p.getSupportedFlashModes().contains(Camera.Parameters.FLASH_MODE_TORCH);
            max=p.isZoomSupported()?p.getZoomRatios().get(p.getMaxZoom()):100;
            hardware.setParameters(p);
            hardware.setPreviewTexture(view.getSurfaceTexture());
            hardware.setErrorCallback((n,c)->{ if(c==hardware){stop();state("error");} });
            fit(); hardware.startPreview();
            state("on");
        }catch(Exception ex){stop();state("error");}
    }
    void stop(){
        Camera old=hardware;hardware=null;running=false;
        if(old!=null){
            try{old.stopPreview();}catch(Exception ignored){}
            try{old.release();}catch(Exception ignored){}
        }
        torch=false;zoom=100;
    }
    void adjust(String op){
        if(hardware==null)return;
        try{
            Camera.Parameters p=hardware.getParameters();
            if(op.equals("torch") && hasTorch) {
                p.setFlashMode(torch?Camera.Parameters.FLASH_MODE_OFF:Camera.Parameters.FLASH_MODE_TORCH);
                hardware.setParameters(p);torch=!torch;
            }
            if(op.equals("zoom") && max>100){
                int aim=zoom<150?Math.min(200,max):zoom<250&&max>=300?300:100;
                if(zoom==max)aim=100;
                int idx=0,dist=10000;
                List<Integer> ratios=p.getZoomRatios();
                for(int i=0;i<ratios.size();i++){
                    int d=Math.abs(ratios.get(i)-aim);
                    if(d<dist){idx=i;dist=d;}
                }
                p.setZoom(idx);hardware.setParameters(p);zoom=ratios.get(idx);
            }
            state("on");
        }catch(Exception e){app.event("toast","Camera setting unavailable");}
    }
    Bitmap snapshot(int maxEdge){
        if(!running||hardware==null||!view.isAvailable())return null;
        int a=view.getWidth(),b=view.getHeight();
        float f=Math.min(1f,(float)maxEdge/Math.max(a,b));
        return view.getBitmap(Math.max(1,Math.round(a*f)), Math.max(1,Math.round(b*f)));
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int h){start();}
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){
        if(hardware!=null&&turn!=app.getWindowManager().getDefaultDisplay().getRotation()){stop();start();}
        fit();
    }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s){stop();return true;}
    @Override public void onSurfaceTextureUpdated(SurfaceTexture s){running=hardware!=null;}
}
