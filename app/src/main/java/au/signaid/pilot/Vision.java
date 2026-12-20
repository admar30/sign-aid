package au.signaid.pilot;

import android.content.Context;
import android.graphics.*;
import androidx.camera.core.ImageProxy;
import com.google.mediapipe.framework.image.*;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector;
import com.google.mediapipe.tasks.vision.holisticlandmarker.*;
import java.util.List;

final class Vision implements AutoCloseable {
    private final FaceDetector faces;
    private final HolisticLandmarker body;
    private long previous;
    static final class Frame extends LiveTurns.Frame {
        float[] sparse,marks;
        int width,height;
    }

    Vision(Context c){
        faces=FaceDetector.createFromFile(c,"faces.tflite");
        try{
            body=HolisticLandmarker.createFromOptions(c,HolisticLandmarker.HolisticLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("holistic.task").build())
                .setRunningMode(RunningMode.VIDEO).build());
        }catch(RuntimeException|LinkageError ex){faces.close();throw ex;}
    }
    Frame scan(ImageProxy proxy,boolean personal,boolean connected,boolean supplemental){
        Bitmap bitmap=proxy.toBitmap();
        int angle=proxy.getImageInfo().getRotationDegrees();
        if(angle!=0){
            Matrix m=new Matrix();
            m.postRotate(angle);
            Bitmap upright=Bitmap.createBitmap(bitmap,0,0,bitmap.getWidth(),bitmap.getHeight(),m,false);
            if(bitmap!=upright)bitmap.recycle();
            bitmap=upright;
        }
        MPImage image=new BitmapImageBuilder(bitmap).build();
        try{
            Frame f=new Frame();
            int count=faces.detect(image).detections().size();
            if(count>1){f.crowded=true;f.advice="More than one face. Please sign alone.";return f;}
            if(count==0)return f;
            previous=Math.max(previous+1,proxy.getImageInfo().getTimestamp()/1000000);
            HolisticLandmarkerResult r=body.detectForVideo(image,previous);
            List<NormalizedLandmark> pose=r.poseLandmarks();
            if(pose.size()<17 || r.faceLandmarks().isEmpty())return f;
            int w=bitmap.getWidth(),h=bitmap.getHeight();
            float[] xy=new float[Pose.POINTS];
            int n=0;
            for(int i:new int[]{0,11,12,13,14,15,16}){
                NormalizedLandmark p=pose.get(i);
                if(i<=12 && (!inside(p) || p.visibility().orElse(1f)<.55))return f;
                xy[n++]=p.x()*w;xy[n++]=p.y()*h;
            }
            f.faceVisible=true;
            f.handsPresent=!r.leftHandLandmarks().isEmpty() || !r.rightHandLandmarks().isEmpty();
            f.advice="Bring your hands into view";
            for(int side=0;side<2;side++){
                List<NormalizedLandmark> points=side==0?r.leftHandLandmarks():r.rightHandLandmarks();
                if(!points.isEmpty() && points.size()!=21)return f;
                for(int i=0;i<21;i++){
                    NormalizedLandmark p=points.isEmpty()?pose.get(15+side):points.get(i);
                    if(!points.isEmpty() && !inside(p))return f;
                    xy[n++]=p.x()*w;xy[n++]=p.y()*h;
                }
            }
            if(!f.handsPresent)return f;
            f.features=personal?Pose.sparse(xy):Pose.frame(xy);
            if(supplemental)f.sparse=Pose.sparse(xy);
            if(connected && r.faceLandmarks().size()>334){
                float[] face=new float[20];
                int k=0;
                for(int id:new int[]{33,263,105,334,1,61,291,0,17,152}){
                    NormalizedLandmark point=r.faceLandmarks().get(id);
                    face[k++]=point.x()*w;
                    face[k++]=point.y()*h;
                }
                f.connected=Connected.frame(xy,face);
                if(f.connected!=null){
                    f.width=w;f.height=h;
                    f.marks=java.util.Arrays.copyOf(xy,xy.length+face.length);
                    System.arraycopy(face,0,f.marks,xy.length,face.length);
                }
            }
            if(f.features!=null)f.advice="Ready  ·  One signer in view";
            return f;
        }finally{image.close();}
    }
    private boolean inside(NormalizedLandmark p){return p.x()>0 && p.x()<1 && p.y()>0 && p.y()<1;}
    @Override public void close(){body.close();faces.close();}
}
