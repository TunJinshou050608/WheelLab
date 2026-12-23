import com.wheellab.gesture.*;
public class GainMeasure{
 public static void main(String[]args){
  Point o=new Point(205.5,600);WheelConfig cfg=new WheelConfig();
  RingTrack tr=RingTrack.Companion.layout(411,846,o,cfg,846);
  for(long duration:new long[]{720,300,140,90}){
   WheelEngine e=new WheelEngine(cfg); e.open(o,168);e.begin(tr.getApex(),0,true,tr);
   for(long t=8;t<duration;t+=8)e.move(tr.slot(-2.0*t/duration).getCenter(),t);
   e.move(tr.slot(-2).getCenter(),duration);double p=e.getPosition();e.release(duration+10);for(int i=0;i<180;i++)e.tick(.016);
   System.out.printf("%d ms, finger distance=2 slots, actual=%.3f, final=%.2f%n",duration,p,e.getPosition());
  }
 }
}
