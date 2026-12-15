package com.homerallen.pulsedirectemailer
enum class TrackKind(val label:String) { WATER("Hydration"), MEDICATION("Medication taken"), FOOD("Food"), WORKOUT("Workout / swim"), CHECK_IN("Energy check-in") }
data class TrackEntry(val id:String,val kind:TrackKind,val time:Long,val text:String="",val amount:Int?=null)
object TrackingRules {
    const val LIMIT=2000
    fun valid(e:TrackEntry):Boolean {
        if(e.id.isBlank()||e.id.length>100||e.time<=0||TimestampedTextRules.normalizeNotes(e.text)!=e.text)return false
        return when(e.kind){
            TrackKind.WATER -> e.text.isEmpty()&&e.amount?.let{it in 1..5000}==true
            TrackKind.MEDICATION -> e.text.isNotBlank()&&e.amount==null
            TrackKind.FOOD -> e.text.isNotBlank()&&(e.amount==null||e.amount in 0..20000)
            TrackKind.WORKOUT -> e.text.isNotBlank()&&(e.amount==null||e.amount in 1..1440)
            TrackKind.CHECK_IN -> e.amount?.let{it in 1..5}==true
        }
    }
    fun canAdd(rows:List<TrackEntry>,e:TrackEntry):Boolean =
        rows.size<LIMIT&&valid(e)&&rows.none{it.id==e.id||(e.kind==TrackKind.MEDICATION&&it.kind==e.kind&&it.text.equals(e.text,true)&&kotlin.math.abs(it.time-e.time)<60000L)}
    fun replace(rows:List<TrackEntry>,e:TrackEntry):List<TrackEntry>? {
        val old=rows.firstOrNull{it.id==e.id}?:return null
        if(old.time!=e.time||old.kind!=e.kind||!canAdd(rows.filterNot{it.id==e.id},e))return null
        return rows.map{if(it.id==e.id)e else it}
    }
    fun energyLabel(n:Int)=listOf("Very low","Low","Steady","Good","High").getOrElse(n-1){"Unknown"}
}
