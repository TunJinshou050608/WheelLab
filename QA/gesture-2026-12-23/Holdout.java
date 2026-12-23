import com.wheellab.gesture.*;
import kotlin.random.Random;
import kotlin.random.RandomKt;
import java.util.*;import java.util.function.DoubleFunction;
public class Holdout {
 static Point p(double x,double y){return new Point(205.5+x,600+y);}
 static double ease(double t){return t*t*(3-2*t);}
 static WheelEngine e(){WheelEngine e=new WheelEngine(new WheelConfig());e.open(p(0,0),500);return e;}
 static List<Outcome> trace(WheelEngine e,long start,long duration,long interval,DoubleFunction<Point> path){
  List<Outcome> a=new ArrayList<>();
  for(long t=interval;t<duration;t+=interval){Outcome b=e.move(path.apply(t/(double)duration),start+t);if(!(b instanceof Outcome.None))a.add(b);}
  Outcome b=e.move(path.apply(1),start+duration);if(!(b instanceof Outcome.None))a.add(b);return a;
 }
 public static void main(String[] args){
  int success=0,wrong=0,miss=0,extras=0,non=0,falseAct=0; List<String> fail=new ArrayList<>();
  for (int seed:new int[]{7143,15831,28041}){
   Random rng=RandomKt.Random(seed);
   for(long dt:new long[]{17,8,4})for(int run=0;run<40;run++){
    WheelEngine e=e();e.begin(p(0,0),0,false,null);
    double prior=run%2==0?0:44+rng.nextDouble()*40;
    if(prior>0)trace(e,0,280,dt,t->p(-prior*t,1.5*Math.sin(Math.PI*t)));
    int before=e.getSelected();double sign=run%3==0?1:-1,dist=65+rng.nextDouble()*23,drift=(rng.nextDouble()-.5)*15,tremor=.4+rng.nextDouble()*2,phase=rng.nextDouble()*2*Math.PI;
    long duration=(long)(120+rng.nextDouble()*460);
    List<Outcome> a=trace(e,prior>0?280:0,duration,dt,t->p(-prior+drift*ease(t)+tremor*(Math.sin(7*Math.PI*t+phase)-Math.sin(phase)), sign*(dist*ease(t)+.7*Math.sin(5*Math.PI*t))));
    Outcome want=sign<0?new Outcome.Launch(before):Outcome.Close.INSTANCE;
    if(a.size()==1&&a.get(0).equals(want))success++;
    else {if(a.isEmpty())miss++;else if(a.size()>1)extras++;else wrong++;if(fail.size()<16)fail.add("seed="+seed+" dt="+dt+" run="+run+" expected="+want+" actual="+a);}
   }
   Random n=RandomKt.Random(seed+39);
   for(long dt:new long[]{17,8,4})for(int run=0;run<45;run++){
    WheelEngine e=e();long duration=(long)(180+n.nextDouble()*550);double phase=n.nextDouble()*2*Math.PI,r=30+n.nextDouble()*80,direction=run%2==0?1:-1;
    List<Outcome> a;
    if(run%3==0){e.begin(p(0,0),0,false,null);a=trace(e,0,duration,dt,f->p(2.5*Math.sin(20*Math.PI*f),2*Math.sin(17*Math.PI*f)));}
    else if(run%3==1){e.begin(p(0,0),0,false,null);a=trace(e,0,duration,dt,f->p(direction*(55*f+2*Math.sin(8*Math.PI*f)),70*f+Math.sin(6*Math.PI*f)));}
    else {e.begin(p(r*Math.cos(phase),r*Math.sin(phase)),0,false,null);a=trace(e,0,duration,dt,f->{double q=phase+direction*2*Math.PI*f,rad=r+2.1*Math.sin(5*(q-phase));return p(rad*Math.cos(q),rad*Math.sin(q));});}
    non++; if(!a.isEmpty()){falseAct++; if(fail.size()<16)fail.add("negative seed="+seed+" dt="+dt+" run="+run+" actual="+a);}
   }
  }
  System.out.printf("positive correct=%d wrong=%d miss=%d multiple=%d; negative count=%d false=%d%n",success,wrong,miss,extras,non,falseAct);
  fail.forEach(System.out::println);
 }
}
