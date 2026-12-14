package com.homerallen.pulsedirectemailer
import javax.mail.internet.InternetAddress
import java.util.Locale

// BCC addresses are SMTP envelope recipients, not message headers.
object RecipientRules {
    const val MAX_BCC=10
    fun parseBcc(raw:String):List<InternetAddress>? {
        if(raw.any{it=='\r'||it=='\n'||it=='\u0000'}||raw.length>4096)return null
        if(raw.isBlank())return emptyList()
        return try {
            val parsed=InternetAddress.parse(raw.trim(),true)
            if(parsed.isEmpty()||parsed.size>MAX_BCC)return null
            parsed.forEach{it.validate();if(it.isGroup||it.personal!=null||it.address.isNullOrBlank())return null}
            parsed.distinctBy{it.address.lowercase(Locale.ROOT)}
        }catch(_:Exception){null}
    }
    fun normalizedBcc(raw:String):String?=parseBcc(raw)?.joinToString(", "){it.address}
    fun envelope(to:String,bcc:String):Array<InternetAddress> {
        val primary=InternetAddress.parse(to.trim(),true)
        require(primary.size==1&&!primary[0].isGroup)
        primary[0].validate()
        val hidden=requireNotNull(parseBcc(bcc))
        return (primary.toList()+hidden).distinctBy{it.address.lowercase(Locale.ROOT)}.toTypedArray()
    }
}
