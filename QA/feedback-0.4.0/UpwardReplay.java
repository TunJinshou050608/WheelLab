import com.wheellab.gesture.*;
import java.nio.file.*;
public class UpwardReplay{
 public static void main(String[] args)throws Exception{
  double scale=args.length>1?Double.parseDouble(args[1]):1.46;
  Point o=new Point(205.5,600);WheelEngine e=new WheelEngine(new WheelConfig());e.open(o,168);
  int n=0,launches=0;double maxProgress=0;Outcome a=Outcome.None.INSTANCE;
  for(String line:Files.readAllLines(Path.of(args[0]))){
   String[] c=line.split(",");long t=Long.parseLong(c[0]); Point p=new Point(o.getX()+Double.parseDouble(c[1])/scale,o.getY()+Double.parseDouble(c[2])/scale);
   if(n++==0)e.begin(p,t,false,null);
   else{
    a=e.move(p,t);if(t>=1500)maxProgress=Math.max(maxProgress,e.getIntentProgress());
    if(!(a instanceof Outcome.None)){launches++;System.out.printf("action at %.3f s, %s%n",t/1000.0+.5,a);break;}
   }
  }
  System.out.printf("scale %.2f, moves=%d, action=%s, maximum late progress=%.3f, selected=%d%n",scale,n,a,maxProgress,e.getSelected());
 }
}
