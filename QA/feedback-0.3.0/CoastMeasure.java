import com.wheellab.gesture.*;
public class CoastMeasure{
 static final Point o=new Point(205.5,600);
 static final WheelConfig cfg=new WheelConfig();
 static final RingTrack track=RingTrack.Companion.layout(411,846,o,cfg,846);
 static Point path(int zone,double f){
  switch(zone){
   case 0:return new Point(o.getX()-115*f,o.getY());
   case 1:return new Point(o.getX()+28*Math.cos(2*Math.PI*f),o.getY()-32*Math.sin(2*Math.PI*f));
   default:return track.slot(-2.5*f).getCenter();
  }
 }
 public static void main(String[]args){
  for(int zone=0;zone<3;zone++){
   WheelEngine e=new WheelEngine(cfg);e.open(o,300);e.begin(o,0,false,null);
   for(int i=1;i<=120;i++)e.move(new Point(o.getX()-i*5.0,o.getY()),i*12L);
   e.release(1600);for(int i=0;i<180;i++)e.tick(.016);
   double start=e.getPosition();
   e.begin(path(zone,0),2000,zone==2,zone==2?track:null);
   for(int t=8;t<=256;t+=8)e.move(path(zone,t/256.0),2000+t);
   double lift=e.getPosition();e.release(2262);
   double p100=0,p300=0,p600=0;int elapsed=0;boolean moving=true;
   while(moving&&elapsed<5000){
     moving=e.tick(.01);elapsed+=10;
     if(elapsed==100)p100=e.getPosition()-lift;
     if(elapsed==300)p300=e.getPosition()-lift;
     if(elapsed==600)p600=e.getPosition()-lift;
   }
   if(elapsed<100)p100=e.getPosition()-lift;if(elapsed<300)p300=e.getPosition()-lift;if(elapsed<600)p600=e.getPosition()-lift;
   System.out.printf("zone=%d touched=%.2f coast100ms=%.2f coast300ms=%.2f coast600ms=%.2f afterRelease=%.2f ready=%dms%n",zone,lift-start,p100,p300,p600,e.getPosition()-lift,elapsed);
  }
 }
}
