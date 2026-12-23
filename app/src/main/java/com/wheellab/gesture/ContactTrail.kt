package com.wheellab.gesture

import kotlin.math.hypot

/** Display-only history. It is never used by the gesture recognizer. Keep a
 * complete contact path, downsample stationary/noisy points and compact the
 * oldest detail only at a generous bound instead of chopping off its start. */
internal class ContactTrail(private val limit:Int=8192,private val spacing:Double=.9){
    enum class Change { NONE, APPEND, REBUILD }
    private val samples=ArrayList<Point>()
    val points:List<Point> get()=samples
    init { require(limit>=8&&spacing>0) }
    fun clear(){samples.clear()}
    fun begin(p:Point){samples.clear();samples.add(p)}
    fun add(p:Point):Change{
        if(samples.isEmpty()){begin(p);return Change.REBUILD}
        val last=samples.last()
        if(hypot(p.x-last.x,p.y-last.y)<spacing)return Change.NONE
        if(samples.size<limit){samples.add(p);return Change.APPEND}
        // Keep both ends and representative interior samples. No synthetic
        // break and no unbounded memory even for a very long debug session.
        val compact=ArrayList<Point>(limit/2+2)
        for(i in samples.indices step 2)compact.add(samples[i])
        if(compact.last()!=last)compact.add(last)
        compact.add(p)
        samples.clear();samples.addAll(compact)
        return Change.REBUILD
    }
}
