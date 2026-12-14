package com.homerallen.pulsedirectemailer
import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// Versioned local storage; atomic mutation, no silent eviction. Legacy note is migrated on first write.
object JournalStore {
    private const val KEY="journal_v1"
    private fun prefs(c:Context)=c.getSharedPreferences("pulse_daily_private",Context.MODE_PRIVATE)
    internal fun read(stored:Map<String,*>):List<JournalEntry>? {
        val raw=stored[KEY]
        if(raw==null)return JournalRules.legacy((stored["manual_notes"] as? String)?.let{TimestampedText(it,(stored["manual_notes_time"] as? Long)?.takeIf{it>0})})
        return try {
            val j=JSONArray(raw as String)
            require(j.length()<=JournalRules.MAX_ENTRIES)
            val result=(0 until j.length()).map{i->
                val item=j.getJSONObject(i)
                JournalEntry(item.getString("id"),item.getString("text"),if(item.isNull("time"))null else item.getLong("time"),item.getBoolean("included"),if(item.isNull("edited"))null else item.getLong("edited"))
            }
            require(result.all(JournalRules::valid)&&result.map{it.id}.distinct().size==result.size)
            result
        }catch(_:Exception){null}
    }
    fun entries(c:Context):List<JournalEntry>?=read(prefs(c).all)
    private fun write(p:SharedPreferences,entries:List<JournalEntry>):Boolean {
        val j=JSONArray()
        entries.forEach{e->j.put(JSONObject().put("id",e.id).put("text",e.text).put("time",e.appliedAt?:JSONObject.NULL).put("included",e.included).put("edited",e.editedAt?:JSONObject.NULL))}
        return p.edit().putString(KEY,j.toString()).remove("manual_notes").remove("manual_notes_time").commit()
    }
    @Synchronized fun add(c:Context,raw:String,included:Boolean=true,now:Long=System.currentTimeMillis()):Boolean {
        val p=prefs(c);val old=read(p.all)?:return false
        return JournalRules.append(old,raw,now,UUID.randomUUID().toString(),included)?.let{write(p,it)}?:false
    }
    @Synchronized fun update(c:Context,id:String,raw:String,now:Long=System.currentTimeMillis()):Boolean {
        val p=prefs(c);val old=read(p.all)?:return false
        return JournalRules.update(old,id,raw,now)?.let{write(p,it)}?:false
    }
    @Synchronized fun include(c:Context,id:String,included:Boolean):Boolean {
        val p=prefs(c);val old=read(p.all)?:return false
        return JournalRules.include(old,id,included)?.let{write(p,it)}?:false
    }
    @Synchronized fun delete(c:Context,id:String):Boolean {
        val p=prefs(c);val old=read(p.all)?:return false
        return JournalRules.remove(old,id)?.let{write(p,it)}?:false
    }
    @Synchronized fun archiveAll(c:Context):Boolean {
        val p=prefs(c);val old=read(p.all)?:return false
        return write(p,old.map{it.copy(included=false)})
    }
    @Synchronized fun clearPrivateData(c:Context)=prefs(c).edit().clear().commit()
}
