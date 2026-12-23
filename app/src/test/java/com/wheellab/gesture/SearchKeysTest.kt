package com.wheellab.gesture
import org.junit.Assert.*
import org.junit.Test
class SearchKeysTest {
    @Test fun chinesePinyinAndInitials(){
        val k=searchKeys("微信","wēi xìn")
        for(q in listOf("微信","微","weixin","wei xin","WX","wēi")) assertTrue(q,k.matches(q))
        assertFalse(k.matches("QQ"))
    }
    @Test fun mixedLatin(){
        val k=searchKeys("Google 地图","Google dì tú")
        for(q in listOf("地图","google","ditu","gdt","Google 地图")) assertTrue(q,k.matches(q))
        assertFalse(k.matches("map"))
    }
}
