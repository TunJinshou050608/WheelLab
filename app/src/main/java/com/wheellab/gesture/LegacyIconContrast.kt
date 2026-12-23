package com.wheellab.gesture

import kotlin.math.pow

/** Limited exception for nearly invisible transparent legacy launcher artwork.
 * Adaptive/opaque icons keep their own appearance and brand colours.
 */
object LegacyIconContrast {
    const val DARKEN_FACTOR=.54f
    private fun channel(value:Int):Double {
        val v=value/255.0
        return if(v<=.04045)v/12.92 else ((v+.055)/1.055).pow(2.4)
    }
    private fun luminance(r:Int,g:Int,b:Int)=.2126*channel(r)+.7152*channel(g)+.0722*channel(b)
    private val paperLum=luminance(250,250,249)
    fun needsContrast(samples:IntArray):Boolean {
        if(samples.isEmpty())return false
        var visible=0
        var readable=0
        for(color in samples){
            val a=(color ushr 24) and 255
            if(a<192)continue
            visible++
            val r=(color ushr 16) and 255;val g=(color ushr 8) and 255;val b=color and 255
            val l=luminance(r,g,b)
            val contrast=(maxOf(l,paperLum)+.05)/(minOf(l,paperLum)+.05)
            if(contrast>=3)readable++
        }
        // Opaque native branding is not a monochrome glyph. Do not recolour it.
        return visible>=maxOf(8,samples.size/25) && visible<samples.size*.72 && readable<visible*.15
    }
}
