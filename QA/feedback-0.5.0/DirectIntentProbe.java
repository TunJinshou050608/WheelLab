import com.wheellab.gesture.*;
import java.lang.reflect.*;
public class DirectIntentProbe{
 public static void main(String[] args)throws Exception{
  Point o=new Point(205.5,600);WheelEngine e=new WheelEngine(new WheelConfig());e.open(o,300);
  Method m=WheelEngine.class.getDeclaredMethod("setPosition",double.class);m.setAccessible(true);m.invoke(e,110.0);
  RingTrack track=RingTrack.Companion.layout(411,846,o,new WheelConfig(),846);
  Point start=track.getApex(); e.begin(start,0,true,track);
  double y=0,prior=e.getVisualPosition();int holds=0,reversals=0,launches=0;
  for(int i=1;i<=24;i++){
   Point q=track.slot(-i/12.0).getCenter();
   y+=i%6<3?1.0:5.0;
   Outcome a=e.move(new Point(q.getX(),q.getY()+y),8*i);
   if(!(a instanceof Outcome.None))launches++;
   if(e.getMode()==GestureMode.VERTICAL)holds++;
   double d=e.getVisualPosition()-prior; if(d<-.003)reversals++;prior=e.getVisualPosition();
  }
  System.out.printf("direct diagonal: vertical-hold samples=%d/24 reversals=%d launches=%d heldTravel=%.3f%n",holds,reversals,launches,e.getVisualPosition()-110);
 }
}
