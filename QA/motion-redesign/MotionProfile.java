import com.wheellab.gesture.*;
public class MotionProfile {
 public static void main(String[] args){
  Point o=new Point(205.5,600);WheelConfig cfg=new WheelConfig();
  RingTrack track=RingTrack.Companion.layout(411,846,o,cfg,846);
  WheelEngine e=new WheelEngine(cfg);e.open(o,300);e.begin(o,0,false,null);
  for(int i=1;i<=120;i++)e.move(new Point(o.getX()-i*5.0,o.getY()),i*12L);
  e.release(1600);for(int i=0;i<180;i++)e.tick(.016);
  e.begin(track.getApex(),2000,true,track);
  for(int t=8;t<=256;t+=8)e.move(track.slot(-2.5*t/256.0).getCenter(),2000+t);
  e.release(2262);double p=e.getPosition();System.out.println("ms,relativePosition,mode");
  System.out.printf("0,%.9f,%s%n",0.0,e.getMode());
  for(int i=1;i<=300;i++){
   e.tick(.005);
   System.out.printf("%d,%.9f,%s%n",i*5,e.getPosition()-p,e.getMode());
  }
 }
}
