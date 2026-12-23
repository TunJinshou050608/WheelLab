import com.wheellab.gesture.*;
import java.util.*;
public class EccentricDirection{
 public static void main(String[]args){
  Random rng=new Random(981122); int cases=0,falseAct=0,small=0,wrongDirection=0,correctDeparture=0,expectedDeparture=0; double maxStep=0;
  for(int dt:new int[]{4,8,17})for(int run=0;run<90;run++){
    double cx=rng.nextDouble()*36-18,cy=rng.nextDouble()*30-15,rx=24+rng.nextDouble()*24,ry=21+rng.nextDouble()*29;
    double phase=rng.nextDouble()*2*Math.PI,sign=run%2==0?1:-1; long duration=800+rng.nextInt(1000);
    Point origin=new Point(200,600);
    WheelEngine e=new WheelEngine(new WheelConfig());e.open(origin,168);
    // Start away from list boundary to test both rotation directions.
    for(int j=0;j<15;j++){
     long base=j*300; e.begin(origin,base,false,null);
     for(int i=1;i<=20;i++) e.move(new Point(200-5*i,600),base+i*10);
     e.release(base+210); for(int i=0;i<150;i++)e.tick(.016);
    }
    int before=e.getSelected();
    Point p0=new Point(200+cx+rx*Math.cos(phase),600+cy+ry*Math.sin(phase));
    if(Math.hypot(p0.getX()-200,p0.getY()-600)>46.0)continue; e.begin(p0,5000,false,null); Point last=p0; double previous=e.getPosition(); Outcome action=Outcome.None.INSTANCE;
    for(long t=dt;t<=duration+dt;t+=dt){
      double f=Math.min(1,t/(double)duration),a=phase+sign*f*2*Math.PI;
      double mod=1+.085*Math.sin(3*a+.7)+.035*Math.sin(7*a);
      Point p=new Point(200+cx+rx*mod*Math.cos(a),600+cy+ry*mod*Math.sin(a));
      action=e.move(p,5000+t);last=p;maxStep=Math.max(maxStep,Math.abs(e.getPosition()-previous));previous=e.getPosition();
      if(!(action instanceof Outcome.None))break;
    }
    cases++;
    if(!(action instanceof Outcome.None)){falseAct++;if(falseAct<18)System.out.printf("false dt=%d run=%d rx=%.1f ry=%.1f phase=%.2f %s%n",dt,run,rx,ry,phase,action);continue;}
    if(Math.abs(e.getPosition()-before)<1)small++; if((e.getPosition()-before)*sign>=0){wrongDirection++;System.out.printf("wrong direction dt=%d run=%d sign=%.0f delta=%.2f%n",dt,run,sign,e.getPosition()-before);}
    // Deliberate new vertical stroke after a pause, same touch, not a release.
    int chosen=e.getSelected();expectedDeparture++; Outcome actual=Outcome.None.INSTANCE;
    for(int i=1;i<=14;i++){
      actual=e.move(new Point(last.getX()+.5*Math.sin(i*.4),last.getY()-i*5),5000+duration+160+i*12);
      if(!(actual instanceof Outcome.None))break;
    }
    if(actual.equals(new Outcome.Launch(chosen)))correctDeparture++;
    else if(expectedDeparture-correctDeparture<15)System.out.printf("departure missed dt=%d run=%d chosen=%d actual=%s%n",dt,run,chosen,actual);
  }
  System.out.printf("ellipses=%d false=%d low movement=%d wrongDirection=%d maxStep=%.2f; after-pause confirm=%d/%d%n",cases,falseAct,small,wrongDirection,maxStep,correctDeparture,expectedDeparture);
 }
}
