package com.wheellab.gesture
import org.junit.Assert.*
import org.junit.Test
class WheelOrderTest {
    @Test fun sourceDuplicatePreservesPinnedPositionAndDeduplicatesTail(){
        val result=orderedSlots(listOf("a","b","c","d","e","a"),"c",listOf("b","c","d"))
        assertEquals(listOf("c","b","c","d","a","e"),result.map{it.id})
        assertEquals(listOf(SlotRole.SOURCE,SlotRole.PIN,SlotRole.PIN,SlotRole.PIN,SlotRole.NORMAL,SlotRole.NORMAL),result.map{it.role})
    }
    @Test fun removedSourceAndPinsAreOmittedSafely(){
        assertEquals(listOf(Slot("b",SlotRole.PIN),Slot("a",SlotRole.NORMAL)),orderedSlots(listOf("a","b"),"deleted",listOf("b","deleted","b")))
        assertTrue(orderedSlots(emptyList(),"deleted",listOf("b")).isEmpty())
    }
}
