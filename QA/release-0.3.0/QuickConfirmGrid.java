import com.wheellab.gesture.*;
import java.util.*;
public class QuickConfirmGrid {
 static Point o=new Point(205.5,600);
 static WheelEngine positioned(){WheelEngine e=new WheelEngine(new WheelConfig());e.open(o,168);
 for(int j=0;j<10;j++){long t=j*300;e.begin(o,t,false,null);for(int i=1;i<=20;i++)e.move(new Point(o.getX()-i*5,o.getY()),t+i*10);e.release(t+210);for(int i=0;i<150;i++)e.tick(.016);}return e;}
 public static void main(String[]args){Random rng=new Random(72531);int n=0,curvingFalse=0,good=0,within1=0,previewMismatch=0,miss=0,wrong=0,exact=0;double sum=0;
 for(int dt:new int[]{4,8,16})for(int run=0;run<25;run++){
  int m=run%2==0?1:-1;double rx=21+rng.nextDouble()*15,ry=26+rng.nextDouble()*17,cx=rng.nextDouble()*9,cy=rng.nextDouble()*16-8;
  long dur=800+rng.nextInt(500);Point start=new Point(o.getX()+m*(cx+rx),o.getY()+cy);if(Math.hypot(start.getX()-o.getX(),start.getY()-o.getY())>46)continue;
  WheelEngine e=positioned();e.begin(start,4000,false,null);Outcome a=Outcome.None.INSTANCE;
  double f;
  for(long t=dt;t<=dur+dt;t+=dt){f=Math.min(1,t/(double)dur);double q=-2*Math.PI*f;double rr=1+.04*Math.sin(3*q);a=e.move(new Point(o.getX()+m*(cx+rx*rr*Math.cos(q)),o.getY()+cy+ry*rr*Math.sin(q)),4000+t);if(!(a instanceof Outcome.None))break;}
  n++;if(!(a instanceof Outcome.None)){curvingFalse++;continue;}
  int before=e.getSelected(),lastPreview=-1;double distance=88+rng.nextDouble()*12,drift=rng.nextDouble()*4-2; long dep=320+rng.nextInt(220);
  for(long t=dt;t<=dep+dt;t+=dt){f=Math.min(1,t/(double)dep);a=e.move(new Point(start.getX()+drift*f+.8*Math.sin(6*Math.PI*f),start.getY()-distance*f),4000+dur+dt+t);
   if(!(a instanceof Outcome.None)){sum+=distance*f;break;} if(e.getIntentProgress()>.75)lastPreview=e.getSelected();}
  if(a instanceof Outcome.Launch){int x=((Outcome.Launch)a).getIndex();good++;if(x==before)exact++;if(Math.abs(x-before)<=1)within1++;if(lastPreview!=x)previewMismatch++;if(Math.abs(x-before)>1)wrong++;}else if(a instanceof Outcome.None)miss++;
 }
 System.out.printf("cases=%d loopFalse=%d confirm=%d exact=%d withinOne=%d miss=%d previewMismatch=%d >1Off=%d meanCommitTravel=%.1f%n",n,curvingFalse,good,exact,within1,miss,previewMismatch,wrong,sum/Math.max(1,good));
 }
}
