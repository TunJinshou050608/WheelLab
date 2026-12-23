package com.wheellab.gesture

import kotlin.math.*
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

/** Seeded trajectory grid: reproducible synthetic evidence, not user-device accuracy. */
class GestureStressTest {
    private val o=Point(205.5,600.0)
    private fun e(n:Int=500)=WheelEngine().apply{open(o,n)}
    private fun p(x:Double,y:Double)=Point(o.x+x,o.y+y)
    private fun sample(e:WheelEngine,start:Long,duration:Long,interval:Long,path:(Double)->Point):List<Outcome>{
        val out=mutableListOf<Outcome>()
        var i=interval
        while(i<duration){val a=e.move(path(i.toDouble()/duration),start+i);if(a!=Outcome.None)out+=a;i+=interval}
        val a=e.move(path(1.0),start+duration);if(a!=Outcome.None)out+=a
        return out
    }
    private fun easing(t:Double)=t*t*(3-2*t)

    @Test fun variedThumbSwipesAndSelectionSafety(){
        val rng=Random(2841)
        var count=0;val failures=mutableListOf<String>()
        for(interval in listOf(17L,8L,4L))repeat(40){run->
            val engine=e();engine.begin(o,0)
            val prior=if(run%2==0)0.0 else 44+rng.nextDouble()*40
            if(prior>0) sample(engine,0,280,interval){t->p(-prior*t,1.5*sin(PI*t))}
            val before=engine.selected
            val sign=if(run%3==0)1.0 else -1.0
            val distance=65+rng.nextDouble()*23
            val drift=(rng.nextDouble()-.5)*15
            val tremor=.4+rng.nextDouble()*2.0
            val phase=rng.nextDouble()*2*PI
            val duration=(120+rng.nextDouble()*460).toLong()
            val start=if(prior==0.0)0 else 280L
            val actions=sample(engine,start,duration,interval){t->
                val phaseNoise=tremor*(sin(7*PI*t+phase)-sin(phase))
                p(-prior+drift*easing(t)+phaseNoise,sign*(distance*easing(t)+.7*sin(5*PI*t)))
            }
            val want=listOf(if(sign<0)Outcome.Launch(before) else Outcome.Close)
            if(actions!=want)failures+="dt=$interval run=$run before=$before actual=$actions"
            count++
        }
        assertEquals(120,count)
        assertTrue(failures.take(12).joinToString("; ")+" total="+failures.size,failures.isEmpty())
    }

    @Test fun jitterDiagonalAndOrbitDoNotAccidentallyLaunch(){
        val rng=Random(3982); val failures=mutableListOf<String>();var count=0
        for(interval in listOf(17L,8L,4L)) repeat(45){run->
            val engine=e()
            val duration=(180+rng.nextDouble()*550).toLong()
            val phase=rng.nextDouble()*2*PI
            val r=30+rng.nextDouble()*80
            val direction=if(run%2==0)1.0 else -1.0
            val a=when(run%3){
                0->{engine.begin(o,0);sample(engine,0,duration,interval){t->p(2.5*sin(20*PI*t),2.0*sin(17*PI*t))}}
                1->{engine.begin(o,0);sample(engine,0,duration,interval){t->p(direction*(55*t+2*sin(8*PI*t)),70*t+1.0*sin(6*PI*t))}}
                else->{engine.begin(p(r*cos(phase),r*sin(phase)),0);sample(engine,0,duration,interval){t->
                    val angle=phase+direction*2*PI*t; val rad=r+2.1*sin(5*(angle-phase))
                    p(rad*cos(angle),rad*sin(angle))
                }}
            }
            if(a.isNotEmpty())failures+="dt=$interval run=$run actual=$a"
            count++
        }
        assertEquals(135,count)
        assertTrue(failures.take(12).joinToString("; "),failures.isEmpty())
    }

    @Test fun pauseThenChangeIntentRetainsChosenApp(){
        for(interval in listOf(17L,8L,4L)){
            val engine=e();engine.begin(p(65.0,0.0),0)
            assertTrue(sample(engine,0,500,interval){t->p(65*cos(-2*PI*t),65*sin(-2*PI*t))}.isEmpty())
            val before=engine.selected
            val actions=sample(engine,620,310,interval){t->p(65+1.3*sin(5*PI*t),-90*t)}
            assertEquals(listOf(Outcome.Launch(before)),actions)
        }
    }
}
