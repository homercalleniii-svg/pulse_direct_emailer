package com.homerallen.pulsedirectemailer
import javax.mail.internet.InternetAddress
import java.util.Locale

data class RecipientPlan(val to:List<InternetAddress>,val cc:List<InternetAddress>,val bcc:List<InternetAddress>) {
    val envelope:Array<InternetAddress> get()=(to+cc+bcc).toTypedArray()
}
object RecipientRules {
    const val MAX_BCC=10
    const val MAX_PER_FIELD=10
    private fun parse(raw:String,required:Boolean):List<InternetAddress>? {
        if(raw.any{Character.isISOControl(it)||it=='\u2028'||it=='\u2029'}||raw.length>4096)return null
        if(raw.isBlank())return if(required)null else emptyList()
        return try {
            // Accept comma and semicolon separators, not group syntax or display names.
            if(raw.contains(':')||raw.contains('<')||raw.contains('>'))return null
            val parts=raw.split(',', ';').map{it.trim()}
            if(parts.any{it.isEmpty()}||parts.size>MAX_PER_FIELD)return null
            val parsed=parts.map{part->
                val a=InternetAddress.parse(part,true)
                require(a.size==1)
                a.first().also{it.validate();require(!it.isGroup&&it.personal==null&&!it.address.isNullOrBlank())}
            }
            parsed.distinctBy{it.address.lowercase(Locale.ROOT)}
        }catch(_:Exception){null}
    }
    fun parseTo(raw:String)=parse(raw,true)
    fun parseCc(raw:String)=parse(raw,false)
    fun parseBcc(raw:String)=parse(raw,false)
    fun normalizedTo(raw:String)=parseTo(raw)?.joinToString(", "){it.address}
    fun normalizedCc(raw:String)=parseCc(raw)?.joinToString(", "){it.address}
    fun normalizedBcc(raw:String)=parseBcc(raw)?.joinToString(", "){it.address}
    fun plan(to:String,cc:String,bcc:String):RecipientPlan? {
        val primary=parseTo(to)?:return null
        val copy=parseCc(cc)?:return null
        val hidden=parseBcc(bcc)?:return null
        val seen=mutableSetOf<String>()
        fun unique(list:List<InternetAddress>)=list.filter{seen.add(it.address.lowercase(Locale.ROOT))}
        return RecipientPlan(unique(primary),unique(copy),unique(hidden))
    }
    fun envelope(to:String,bcc:String):Array<InternetAddress> = requireNotNull(plan(to,"",bcc)).envelope
}
