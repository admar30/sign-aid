package au.signaid.pilot;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import androidx.camera.core.ImageProxy;
import androidx.camera.view.PreviewView;

/** Map upright analysis coordinates through the sensor to the mirrored front preview. */
final class Landmarks extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    final PreviewView preview;
    private float[] points;
    private Matrix sensor;
    private final float unit;

    public Landmarks(Context context){
        super(context);
        preview=new PreviewView(context);
        unit=getResources().getDisplayMetrics().density;
        paint.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    static Matrix toSensor(ImageProxy image,Vision.Frame frame){
        if(frame.marks==null)return null;
        Matrix inverse=new Matrix();
        if(!image.getImageInfo().getSensorToBufferTransformMatrix().invert(inverse))return null;
        Matrix m=new Matrix();
        m.setTranslate(-frame.width*.5f,-frame.height*.5f);
        m.postRotate(-image.getImageInfo().getRotationDegrees());
        m.postTranslate(image.getWidth()*.5f,image.getHeight()*.5f);
        m.postConcat(inverse);
        return m;
    }
    void show(float[] marks,Matrix mapping){
        points=marks;sensor=mapping;invalidate();
    }
    private void link(Canvas c,float[] p,int a,int b){
        c.drawLine(p[2*a],p[2*a+1],p[2*b],p[2*b+1],paint);
    }
    @Override protected void onDraw(Canvas canvas){
        if(points==null || sensor==null)return;
        Matrix view=preview.getSensorToViewTransform();
        if(view==null)return;
        float[] p=points.clone();
        sensor.mapPoints(p);
        view.mapPoints(p);
        paint.setStrokeWidth(unit*1.4f);
        paint.setColor(0xb3b4ffe7);
        link(canvas,p,1,2);
        for(int side=0;side<2;side++){
            link(canvas,p,1+side,3+side);
            link(canvas,p,3+side,5+side);
            int base=7+21*side;
            for(int finger=0;finger<5;finger++){
                int start=base+1+4*finger;
                link(canvas,p,base,start);
                for(int k=start;k<start+3;k++)link(canvas,p,k,k+1);
            }
        }
        paint.setColor(0xffebffce);
        for(int i=0;i<p.length;i+=2)canvas.drawCircle(p[i],p[i+1],i<14?2.2f*unit:1.55f*unit,paint);
    }
}
