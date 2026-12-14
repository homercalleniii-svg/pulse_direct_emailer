package com.homerallen.pulsedirectemailer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class TimestampedText(val text:String,val appliedAt:Long?=null)
data class ManualFields(val status:TimestampedText?=null,val notes:TimestampedText?=null,val journal:List<JournalEntry> = emptyList())
object TimestampedTextRules {
    const val MAX_NOTES=500
    fun normalizeNotes(raw:String):String? {
        if(raw.any{Character.isISOControl(it)||it=='\u2028'||it=='\u2029'||Character.getType(it)==Character.FORMAT.toInt()})return null
        return raw.trim().takeIf{it.length<=MAX_NOTES}
    }
    fun timestamp(entry:TimestampedText?,now:Long,zone:ZoneId):String? =
        entry?.appliedAt?.takeIf{it>0&&it<=now}?.let{
            Instant.ofEpochMilli(it).atZone(zone).format(DateTimeFormatter.ofPattern("MMM d, uuuu HH:mm z",Locale.US))
        }
    fun line(label:String,entry:TimestampedText?,now:Long,zone:ZoneId):String? {
        val text=entry?.text?.let{if(label=="Status")ManualStatusRules.normalize(it) else normalizeNotes(it)}?.takeIf{it.isNotEmpty()}?:return null
        val stamp=timestamp(entry,now,zone)
        return "$label: $text"+(stamp?.let{" ($it)"}?:"")
    }
}
