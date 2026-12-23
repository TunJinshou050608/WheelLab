import com.wheellab.gesture.*;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.*;

public class MotionTransferReplay {
 static final Point O=new Point(205.5,600);
 static final WheelConfig C=new WheelConfig();
 static final RingTrack T=RingTrack.Companion.layout(411,846,O,C,846);
 static WheelEngine start() throws Exception{
  WheelEngine e=new WheelEngine(C);e.open(O,300);
  Method m=WheelEngine.class.getDeclaredMethod("setPosition",double.class);m.setAccessible(true);m.invoke(e,110.0);return e;
 }
 record Stats(double travel,double reverse,double maxStep,int pauses,int wrong,int modeChanges,int launches,double coast,int coastMs){}
 static Stats trace(WheelEngine e,List<Point> points,List<Long> times,boolean rail,boolean free,boolean wantPositive)throws Exception{
  Point first=points.get(0);
  if(free)e.beginFreeThumb(first,times.get(0));else e.begin(first,times.get(0),rail,rail?T:null);
  double before=e.getVisualPosition(),last=before,rev=0,max=0;int pauses=0,wrong=0,switches=0,launches=0;
  GestureMode mode=e.getMode();
  for(int i=1;i<points.size();i++){
   Outcome o=e.move(points.get(i),times.get(i));if(!(o instanceof Outcome.None)){launches++;break;}
   double p=e.getVisualPosition(),dx=p-last;last=p;
   double sign=(wantPositive?1:-1);
   if(dx*sign<-.01){rev+=Math.abs(dx);if(Math.abs(dx)>.15)wrong++;}
   if(Math.hypot(points.get(i).getX()-points.get(i-1).getX(),points.get(i).getY()-points.get(i-1).getY())>2&&Math.abs(dx)<.015)pauses++;
   if(e.getMode()!=mode){switches++;mode=e.getMode();}
   max=Math.max(max,Math.abs(dx));
  }
  double touched=e.getVisualPosition()-before;double lift=e.getVisualPosition();
  e.release(times.get(times.size()-1)+5);
  int ms=0;while(ms<6000&&e.tick(.010))ms+=10;
  return new Stats(touched,rev,max,pauses,wrong,switches,launches,e.getVisualPosition()-lift,ms);
 }
 static void regular(String name, int zone, long duration)throws Exception{
  WheelEngine e=start();List<Point> p=new ArrayList<>();List<Long> t=new ArrayList<>();
  for(int i=0;i<=Math.ceil(duration/8.0);i++){long ti=Math.min(duration,i*8L);double f=(double)ti/duration;
   Point q=switch(zone){
    case 0->new Point(O.getX()-80*f,O.getY()+1.0*Math.sin(f*6.28));
    case 1->new Point(O.getX()+28*(Math.cos(-f*2*Math.PI)-1),O.getY()+22*Math.sin(-f*2*Math.PI));
    default->T.slot(-2*f).getCenter();
   };p.add(q);t.add(ti);
  }
  System.out.println(name+" "+duration+"ms "+trace(e,p,t,zone==2,false,true));
 }
 static void video(String f,double scale)throws Exception{
  WheelEngine e=start();List<Point> p=new ArrayList<>();List<Long> t=new ArrayList<>();
  for(String line:Files.readAllLines(Path.of(f))){String[] s=line.split(",");long ts=Long.parseLong(s[0]);t.add(ts);p.add(new Point(O.getX()+Double.parseDouble(s[1])/scale,O.getY()+Double.parseDouble(s[2])/scale));}
  System.out.println(Path.of(f).getFileName()+" scale="+scale+" "+trace(e,p,t,false,false,true));
 }
 public static void main(String[]args)throws Exception{
  for(int z=0;z<3;z++)for(long d:new long[]{1200,600,240,120})regular(new String[]{"horizontal","circle","rail"}[z],z,d);
  for(String f:args)for(double s:new double[]{1.4,1.46,1.55})video(f,s);
 }
}
