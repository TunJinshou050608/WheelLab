import com.wheellab.gesture.*; import java.lang.reflect.*;
public class ContinuousGain{
 static Point p(double distance){return new Point(205.5-distance,600);}
 public static void main(String[] args)throws Exception{
  for(boolean fastFirst:new boolean[]{false,true}){
   WheelEngine e=new WheelEngine(new WheelConfig());e.open(p(0),300);
   Method m=WheelEngine.class.getDeclaredMethod("setPosition",double.class);m.setAccessible(true);m.invoke(e,100d);
   e.begin(p(0),0,false,null);
   for(int i=1;i<=12;i++)e.move(p(i),i*10);
   long t=120;double d=12,base=e.getPosition();
   for(int phase=0;phase<2;phase++){
    boolean fast=(phase==0)==fastFirst;int duration=fast?80:400;
    for(int k=8;k<=duration;k+=8)e.move(p(d+40*k/(double)duration),t+k);
    t+=duration;d+=40;double now=e.getPosition();
    System.out.printf("%s %s while held: %.3f slots / 40dp%n",fastFirst?"fast-slow":"slow-fast",fast?"fast":"slow",now-base);base=now;
   }
   for(int i=1;i<=15;i++)e.move(p(d),t+16*i);
   System.out.printf("stationary drift %.6f%n",e.getPosition()-base);
  }
 }
}
