package com.homerallen.pulsedirectemailer
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
object TrackingStore {
    private fun prefs(c:Context)=c.getSharedPreferences("pulse_daily_private",Context.MODE_PRIVATE)
    private const val KEY="tracking_encrypted_v1"
    @Synchronized fun entries(c:Context):List<TrackEntry>? = try {
        val raw=prefs(c).getString(KEY,null)
        if(raw==null)emptyList() else {
            val j=JSONArray(CredentialVault.open(raw))
            require(j.length()<=TrackingRules.LIMIT)
            (0 until j.length()).map{i->val o=j.getJSONObject(i);TrackEntry(o.getString("id"),TrackKind.valueOf(o.getString("kind")),o.getLong("time"),o.getString("text"),if(o.isNull("amount"))null else o.getInt("amount"))}.also{require(it.all(TrackingRules::valid)&&it.map{e->e.id}.distinct().size==it.size)}
        }
    }catch(_:Exception){null}
    private fun write(c:Context,rows:List<TrackEntry>):Boolean=try {
        val j=JSONArray();rows.forEach{e->j.put(JSONObject().put("id",e.id).put("kind",e.kind.name).put("time",e.time).put("text",e.text).put("amount",e.amount?:JSONObject.NULL))}
        prefs(c).edit().putString(KEY,CredentialVault.seal(j.toString())).commit()
    }catch(_:Exception){false}
    @Synchronized fun add(c:Context,e:TrackEntry):Boolean {val rows=entries(c)?:return false;return TrackingRules.canAdd(rows,e)&&write(c,rows+e)}
    @Synchronized fun edit(c:Context,e:TrackEntry):Boolean {val rows=entries(c)?:return false;return TrackingRules.replace(rows,e)?.let{write(c,it)}?:false}
    @Synchronized fun delete(c:Context,id:String):Boolean {val rows=entries(c)?:return false;return rows.any{it.id==id}&&write(c,rows.filterNot{it.id==id})}
    fun hydration(c:Context)=HydrationSettings(prefs(c).getInt("glass_ml",237),prefs(c).getInt("water_target_ml",1896)).takeIf{it.valid()}?:HydrationSettings()
    fun setHydration(c:Context,s:HydrationSettings)=s.valid()&&prefs(c).edit().putInt("glass_ml",s.glassMl).putInt("water_target_ml",s.targetMl).commit()
}
