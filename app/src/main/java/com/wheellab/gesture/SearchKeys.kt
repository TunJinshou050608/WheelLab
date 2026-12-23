package com.wheellab.gesture
import java.text.Normalizer
import java.util.Locale
data class SearchKeys(val display:String,val pinyin:String,val initials:String){
    fun matches(query:String):Boolean{
        val q=compact(query)
        return q.isEmpty()||display.contains(q)||pinyin.contains(q)||initials.contains(q)
    }
}
private fun normalized(s:String)=Normalizer.normalize(s.lowercase(Locale.ROOT),Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"),"")
private fun compact(s:String)=normalized(s).replace(Regex("\\s+"),"")
fun searchKeys(name:String,latin:String):SearchKeys{
    val parts=normalized(latin).split(Regex("[^a-z0-9]+")).filter{it.isNotEmpty()}
    return SearchKeys(compact(name),parts.joinToString(""),parts.joinToString(""){it.take(1)})
}
