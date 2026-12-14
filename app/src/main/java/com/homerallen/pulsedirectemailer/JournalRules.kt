package com.homerallen.pulsedirectemailer
import java.time.ZoneId

data class JournalEntry(val id:String,val text:String,val appliedAt:Long?,val included:Boolean=true) {
    fun timestamped()=TimestampedText(text,appliedAt)
}
object JournalRules {
    const val MAX_ENTRIES=200
    fun legacy(value:TimestampedText?):List<JournalEntry> =
        value?.text?.let{TimestampedTextRules.normalizeNotes(it)}?.takeIf{it.isNotEmpty()}?.let{listOf(JournalEntry("legacy-note",it,value?.appliedAt))}.orEmpty()
    fun valid(e:JournalEntry)=e.id.isNotBlank()&&e.id.length<=100&&TimestampedTextRules.normalizeNotes(e.text)==e.text&&e.text.isNotEmpty()&&(e.appliedAt==null||e.appliedAt>0)
    fun append(entries:List<JournalEntry>,raw:String,now:Long,id:String,included:Boolean=true):List<JournalEntry>? {
        val text=TimestampedTextRules.normalizeNotes(raw)?.takeIf{it.isNotEmpty()}?:return null
        val next=JournalEntry(id,text,now,included)
        if(entries.size>=MAX_ENTRIES||entries.any{it.id==id}||!valid(next))return null
        return entries+next
    }
    fun include(entries:List<JournalEntry>,id:String,included:Boolean):List<JournalEntry>? =
        if(entries.none{it.id==id})null else entries.map{if(it.id==id)it.copy(included=included) else it}
    fun remove(entries:List<JournalEntry>,id:String):List<JournalEntry>? =
        if(entries.none{it.id==id})null else entries.filterNot{it.id==id}
    fun reportLines(entries:List<JournalEntry>,now:Long,zone:ZoneId):List<String> =
        entries.filter{it.included&&valid(it)}.mapNotNull{TimestampedTextRules.line("Notes",it.timestamped(),now,zone)}
}
