import com.wheellab.gesture.*;
import java.util.Random;
public class VariableLoopHoldout {
 public static void main(String[] args){
  Random rng=new Random(128812);int n=0,falseActions=0,pausedOk=0;
  for(int dt:new int[]{4,8,16})for(int j=0;j<80;j++){
   Point o=new Point(205.5,600);WheelEngine e=new WheelEngine(new WheelConfig());e.open(o,500);
   e.begin(o,0,false,null);for(int i=1;i<=80;i++)e.move(new Point(o.getX()-i*5,o.getY()),i*10L);
   e.release(1000);for(int i=0;i<180;i++)e.tick(.016);
   double rx=20+14*rng.nextDouble(),ry=23+14*rng.nextDouble(),cx=rng.nextDouble()*16-8,cy=rng.nextDouble()*16-8,phase=2*Math.PI*rng.nextDouble();
   double direction=j%2==0?1:-1;int duration=1400+rng.nextInt(1400);double growth=.1+.55*rng.nextDouble();
   Point start=new Point(o.getX()+cx+rx*Math.cos(phase),o.getY()+cy+ry*Math.sin(phase));e.begin(start,2000,false,null);
   Point last=start;Outcome a=Outcome.None.INSTANCE;long time=0;
   for(long t=dt;t<=duration+dt;t+=dt){
    double f=Math.min(1,t/(double)duration),angle=phase+direction*4*Math.PI*f;
    double scale=1+growth*f+.04*Math.sin(5*(angle-phase));
    last=new Point(o.getX()+cx+rx*scale*Math.cos(angle),o.getY()+cy+ry*scale*Math.sin(angle));
    a=e.move(last,2000+t);time=t;if(!(a instanceof Outcome.None))break;
   }
   n++;if(!(a instanceof Outcome.None)){falseActions++;System.out.printf("false dt=%d case=%d rx=%.1f ry=%.1f growth=%.2f t=%d %s%n",dt,j,rx,ry,growth,time,a);continue;}
   int chosen=e.getSelected();
   for(int i=1;i<=16;i++){a=e.move(new Point(last.getX()+.65*Math.sin(i*.6),last.getY()-5*i),2000+duration+180+i*12);if(!(a instanceof Outcome.None))break;}
   if(a.equals(new Outcome.Launch(chosen)))pausedOk++;
  }
  System.out.printf("variable two-loop samples=%d false=%d pausedConfirm=%d/%d%n",n,falseActions,pausedOk,n-falseActions);
 }
}
