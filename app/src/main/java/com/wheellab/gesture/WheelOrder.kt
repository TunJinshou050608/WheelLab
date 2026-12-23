package com.wheellab.gesture
enum class SlotRole { SOURCE, PIN, NORMAL }
data class Slot(val id:String,val role:SlotRole)
/** Input must already be sorted by display name or transliteration. */
fun orderedSlots(available:List<String>, source:String?, pins:List<String>):List<Slot>{
    val result=mutableListOf<Slot>()
    val present=available.toSet()
    if(source!=null&&source in present)result.add(Slot(source,SlotRole.SOURCE))
    pins.distinct().take(4).filter{it in present}.forEach{result.add(Slot(it,SlotRole.PIN))}
    val used=result.map{it.id}.toSet()
    available.distinct().filterNot{it in used}.forEach{result.add(Slot(it,SlotRole.NORMAL))}
    return result
}
