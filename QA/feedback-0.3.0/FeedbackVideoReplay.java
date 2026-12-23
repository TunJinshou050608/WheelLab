import com.wheellab.gesture.*;
import java.nio.file.*;
import java.util.*;
public class FeedbackVideoReplay {
 public static void main(String[] args)throws Exception{
  Point o=new Point(205.5,600);
  WheelEngine e=new WheelEngine(new WheelConfig());e.open(o,300);
  for(int j=0;j<12;j++){long t=j*500;e.begin(o,t,false,null);for(int i=1;i<=20;i++)e.move(new Point(o.getX()-5*i,o.getY()),t+i*10);e.release(t+350);for(int i=0;i<150;i++)e.tick(.016);}
  long start=args.length>1?Long.parseLong(args[1]):0; int n=0, actions=0, wrong=0, good=0; double wrongDistance=0,goodDistance=0,lastX=0,lastY=0,lastP=0,initial=0; 
  for(String line:Files.readAllLines(Path.of(args[0]))){
   String[] v=line.split(",");long time=Long.parseLong(v[0]);double x=Double.parseDouble(v[1]),y=Double.parseDouble(v[2]); if(time<start)continue;
   Point p=new Point(o.getX()+x,o.getY()+y);
   if(n++==0){
    // The recorded section starts after the user has been rotating. Pre-roll
    // a controlled small loop ending at the first digitised contact point.
    e.begin(p,10000+time-1440,false,null);
    for(int i=1;i<=120;i++){
     double a=-i*2*Math.PI/120;
     Outcome a0=e.move(new Point(p.getX()+27*(Math.cos(a)-1),p.getY()+32*Math.sin(a)),10000+time-1440+i*12);
     if(!(a0 instanceof Outcome.None))throw new IllegalStateException("synthetic pre-roll "+a0);
    }
    initial=e.getPosition();
   }
   else{
    Outcome a=e.move(p,10000+time);if(!(a instanceof Outcome.None)){actions++;System.out.println("action at "+time+" "+a);}
    double delta=e.getPosition()-lastP,dx=x-lastX,dy=y-lastY;
    if(time>=6600 && Math.abs(dx)>=3 && Math.abs(dx)>=2*Math.abs(dy)){
     if(delta*dx>0.03){wrong++;wrongDistance+=Math.abs(delta);}else if(delta*dx< -0.03){good++;goodDistance+=Math.abs(delta);}
    }
   }
   lastX=x;lastY=y;lastP=e.getPosition();
  }
  System.out.printf("samples=%d actionCount=%d horizontalRightDirection=%d wrongDirection=%d rightTravel=%.3f wrongTravel=%.3f totalPos=%.3f%n",n,actions,good,wrong,goodDistance,wrongDistance,lastP-initial);
 }
}
