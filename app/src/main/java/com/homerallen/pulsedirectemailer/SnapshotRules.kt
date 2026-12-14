package com.homerallen.pulsedirectemailer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class SnapshotField(val prefix:String,val label:String) {
    PULSE("Pulse: ","Heart rate"), ENERGY("Energy Level (","Energy estimate"), AWAKE("Awake: ","Awake estimate"), WEIGHT("Weight: ","Weight"), STATUS("Status: ","Manual status")
}
data class SnapshotItem(val field:SnapshotField,val value:String)
data class ShareSnapshot(val date:String,val items:List<SnapshotItem>,val synthetic:Boolean=false) {
    fun text():String = (listOf(if(synthetic)"PULSE LAB — synthetic example" else "My Pulse",date)+items.map{it.value}+listOf("PULSE • Personal wellness","Pulse Direct Emailer • Android","Personal snapshot; not a medical assessment.")).joinToString("\n")
}
object SnapshotRules {
    // Strict allowlist. Journal, recipient addresses, raw sensor data and diagnostics never enter a card.
    fun available(report:HudReport):List<SnapshotItem> = SnapshotField.entries.mapNotNull{field->
        report.body.lineSequence().firstOrNull{it.startsWith(field.prefix)&&it.length>field.prefix.length}?.let{SnapshotItem(field,it)}
    }
    fun create(report:HudReport,selected:Set<SnapshotField>,now:Instant,zone:ZoneId):ShareSnapshot {
        val date=now.atZone(zone).format(DateTimeFormatter.ofPattern("MMM d, uuuu",Locale.US))
        return ShareSnapshot(date,available(report).filter{it.field in selected})
    }
}
