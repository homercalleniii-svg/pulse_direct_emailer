package com.homerallen.pulsedirectemailer
object ManualStatusRules {
    const val MAX_LENGTH=120
    fun normalize(raw:String):String? {
        if(raw.any{Character.isISOControl(it)||it=='\u2028'||it=='\u2029'||Character.getType(it)==Character.FORMAT.toInt()})return null
        return raw.trim().takeIf{it.length<=MAX_LENGTH}
    }
}
