import com.wheellab.gesture.*;
public class QuickConfirm{
 static Point o=new Point(205.5,600);
 static Point p(int m,double a){return new Point(o.getX()+m*(8+29*Math.cos(a)),o.getY()+6+36*Math.sin(a));}
 static WheelEngine positioned(){WheelEngine e=new WheelEngine(new WheelConfig());e.open(o,168);
 for(int j=0;j<10;j++){long t=j*300;e.begin(o,t,false,null);for(int i=1;i<=20;i++)e.move(new Point(o.getX()-i*5,o.getY()),t+i*10);e.release(t+210);for(int i=0;i<150;i++)e.tick(.016);}return e;}
 public static void main(String[] args){
 for(int m:new int[]{-1,1})for(int dt:new int[]{4,8,16})for(boolean jitter:new boolean[]{false,true}){
  WheelEngine e=positioned(); Point start=p(m,0);e.begin(start,4000,false,null);
  for(int t=dt;t<960;t+=dt)e.move(p(m,-2*Math.PI*t/960),4000+t);
  e.move(start,4960);int before=e.getSelected();long s=4960;
  if(jitter){for(int t=dt;t<=160;t+=dt)e.move(new Point(start.getX()+1.2*Math.sin(t*.08),start.getY()+1.2*Math.cos(t*.09)),s+t);s+=160;}
  int latestPreview=-1; Outcome outcome=Outcome.None.INSTANCE;double distance=0;
  for(int t=dt;t<=500;t+=dt){double f=t/500.0;distance=90*f;outcome=e.move(new Point(start.getX()+.7*Math.sin(6*Math.PI*f),start.getY()-distance),s+t);
   if(!(outcome instanceof Outcome.None))break;if(e.getIntentProgress()>.75)latestPreview=e.getSelected();}
  System.out.printf("m=%d dt=%d jitter=%s before=%d outcome=%s distance=%.1f predicted=%d%n",m,dt,jitter,before,outcome,distance,latestPreview);
 }
 }
}
