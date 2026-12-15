package com.homerallen.pulsedirectemailer
import android.widget.*
import android.view.View
import android.text.InputType
import androidx.appcompat.app.AlertDialog
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
class TrackingScreen(private val a:MainActivity,private val changed:()->Unit) {
    private fun toast(s:String)=Toast.makeText(a,s,Toast.LENGTH_LONG).show()
    private fun stamp(e:TrackEntry)=Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, HH:mm z"))
    private fun label(e:TrackEntry)=when(e.kind){
        TrackKind.WATER -> "${e.amount} mL"
        TrackKind.CHECK_IN -> TrackingRules.energyLabel(e.amount?:0)+(if(e.text.isBlank())"" else " · "+e.text)
        TrackKind.FOOD -> e.text+(e.amount?.let{" · $it kcal"}?:"")
        TrackKind.WORKOUT -> e.text+(e.amount?.let{" · $it min"}?:"")
        TrackKind.MEDICATION -> e.text+" · self-reported taken"
    }+"\n"+stamp(e)
    private fun rows()=TrackingStore.entries(a).also{if(it==null)toast("Private log unavailable; existing records preserved.")}
    private fun new(kind:TrackKind,text:String="",amount:Int?=null)=TrackEntry(UUID.randomUUID().toString(),kind,System.currentTimeMillis(),text,amount)
    private fun result(ok:Boolean){toast(if(ok)"Saved locally" else "Not saved. Check entry or storage; duplicate medication records within one minute are blocked.");if(ok)changed()}
    fun menu(){
        val options=TrackKind.entries.map{it.label}+"Hydration settings"
        AlertDialog.Builder(a).setTitle("Track your day · private").setItems(options.toTypedArray()){_,i->if(i==TrackKind.entries.size)settings()else category(TrackKind.entries[i])}.setNegativeButton("Close",null).show()
    }
    fun waterSummary():String {
        val now=System.currentTimeMillis();val zone=ZoneId.systemDefault();val today=Build39Policy.localDay(now,zone)
        val entries=TrackingStore.entries(a)?:return "Hydration log unavailable"
        val total=Build39Policy.waterTotal(entries.filter{it.kind==TrackKind.WATER&&Build39Policy.localDay(it.time,zone)==today&&it.time<=now}.mapNotNull{it.amount})?:0L
        return "$total / ${TrackingStore.hydration(a).targetMl} mL logged today"
    }
    fun category(kind:TrackKind){
        val all=rows()?:return
        val items=all.filter{it.kind==kind}.sortedByDescending{it.time}
        val extra=when(kind){TrackKind.WATER->waterSummary()+"\nGlass: ${TrackingStore.hydration(a).glassMl} mL";TrackKind.MEDICATION->"Secondary personal record only. No dosage or timing advice. Unrecorded does not mean missed. Last recorded: "+(items.firstOrNull()?.let(::label)?:"None");else->"Private local log. No automatic sharing."}
        AlertDialog.Builder(a).setTitle(kind.label).setMessage(extra)
            .setPositiveButton(if(kind==TrackKind.WATER)"Log one glass" else "Add entry"){_,_->if(kind==TrackKind.WATER){result(TrackingStore.add(a,new(kind,amount=TrackingStore.hydration(a).glassMl)));category(kind)}else editor(kind,null)}
            .setNeutralButton("History"){_,_->history(kind)}.setNegativeButton("Close",null).show()
    }
    private fun history(kind:TrackKind){
        val items=rows()?.filter{it.kind==kind}?.sortedByDescending{it.time}?:return
        if(items.isEmpty()){toast("No entries yet");return}
        AlertDialog.Builder(a).setTitle(kind.label+" history").setItems(items.map(::label).toTypedArray()){_,i->
            val e=items[i];AlertDialog.Builder(a).setTitle("Recorded entry").setMessage(label(e)).setPositiveButton("Correct"){_,_->editor(kind,e)}.setNeutralButton("Delete"){_,_->AlertDialog.Builder(a).setTitle("Delete this record?").setMessage("Only the local log is affected.").setNegativeButton("Cancel",null).setPositiveButton("Delete"){_,_->result(TrackingStore.delete(a,e.id))}.show()}.setNegativeButton("Close",null).show()
        }.setNegativeButton("Close",null).show()
    }
    private fun input(h:String,v:String="",number:Boolean=false)=EditText(a).apply{hint=h;setSingleLine(true);isSaveEnabled=false;importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO;inputType=if(number)InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT;setText(v)}
    private fun panel()=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(32,8,32,8)}
    private fun editor(kind:TrackKind,old:TrackEntry?){
        if(kind==TrackKind.CHECK_IN){energy(old);return}
        val p=panel()
        val title=when(kind){TrackKind.MEDICATION->"Medication name / label";TrackKind.FOOD->"Meal (protein or other details optional)";TrackKind.WORKOUT->"Activity, sets, reps, load or swim distance";else->""}
        val text=input(title,old?.text.orEmpty())
        val amount=input(when(kind){TrackKind.WATER->"Volume in mL";TrackKind.FOOD->"Calories (optional)";TrackKind.WORKOUT->"Duration in minutes (optional)";else->""},old?.amount?.toString().orEmpty(),true)
        if(kind!=TrackKind.WATER)p.addView(text)
        if(kind!=TrackKind.MEDICATION)p.addView(amount)
        val dialog=AlertDialog.Builder(a).setTitle(if(old==null)"Log "+kind.label else "Correct "+kind.label)
            .setMessage(if(kind==TrackKind.MEDICATION)"Record only medication you already took. This is a secondary log, not a dosing guide. Verify against your primary medication routine.\n"+(rows()?.filter{it.kind==kind}?.maxByOrNull{it.time}?.let{"Last recorded: "+label(it)}?:"No prior entry.") else "Saved privately on this device.")
            .setView(ScrollView(a).apply{addView(p)}).setNegativeButton("Cancel",null).setPositiveButton(if(kind==TrackKind.MEDICATION&&old==null)"Confirm already taken" else "Save",null).create()
        dialog.setOnShowListener{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val raw=amount.text.toString();val n=raw.toIntOrNull()
            if(raw.isNotBlank()&&n==null){amount.error="Enter a whole number";return@setOnClickListener}
            val e=(old?:new(kind)).copy(text=if(kind==TrackKind.WATER)"" else text.text.toString().trim(),amount=if(kind==TrackKind.MEDICATION)null else n)
            if(!TrackingRules.valid(e)){toast("Check the required fields and values");return@setOnClickListener}
            val ok=if(old==null)TrackingStore.add(a,e)else TrackingStore.edit(a,e)
            result(ok);if(ok)dialog.dismiss()
        }};dialog.show()
    }
    fun energy(old:TrackEntry?=null){
        val p=panel();val mood=input("Mood (optional)",old?.text.orEmpty());p.addView(mood)
        val choices=RadioGroup(a).apply{orientation=RadioGroup.VERTICAL}
        val labels=listOf("🐢 Very low","Low","Steady","Good","🐇 High")
        labels.forEachIndexed{i,s->choices.addView(RadioButton(a).apply{id=View.generateViewId();text=s;tag=i+1;isChecked=old?.amount==i+1;minHeight=(48*a.resources.displayMetrics.density).toInt()})}
        p.addView(choices)
        val d=AlertDialog.Builder(a).setTitle("How is your energy?").setMessage("Your own assessment, not a sensor estimate.").setView(p).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
        d.setOnShowListener{d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val n=choices.findViewById<RadioButton>(choices.checkedRadioButtonId)?.tag as? Int
            if(n==null){toast("Choose an energy level");return@setOnClickListener}
            val e=(old?:new(TrackKind.CHECK_IN)).copy(text=mood.text.toString().trim(),amount=n)
            val ok=if(old==null)TrackingStore.add(a,e)else TrackingStore.edit(a,e);result(ok);if(ok)d.dismiss()
        }};d.show()
    }
    private fun settings(){
        val s=TrackingStore.hydration(a);val p=panel();val glass=input("Glass volume (mL)",s.glassMl.toString(),true);val target=input("Daily target (mL)",s.targetMl.toString(),true);p.addView(glass);p.addView(target)
        val d=AlertDialog.Builder(a).setTitle("Hydration preferences").setMessage("Convenience defaults, not a medical recommendation. Set your own target.").setView(p).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
        d.setOnShowListener{d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{val g=glass.text.toString().toIntOrNull();val t=target.text.toString().toIntOrNull();if(g==null||t==null||!TrackingStore.setHydration(a,HydrationSettings(g,t))){toast("Invalid volume or target");return@setOnClickListener};result(true);d.dismiss()}};d.show()
    }
}
