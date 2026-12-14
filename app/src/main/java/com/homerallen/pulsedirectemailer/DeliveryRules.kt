package com.homerallen.pulsedirectemailer
import javax.mail.Address
import javax.mail.SendFailedException
import javax.mail.internet.InternetAddress
import java.util.Locale

data class DeliveryResult(val primaryAccepted:Boolean,val bccAccepted:Int,val bccExpected:Int) {
    val anyAccepted:Boolean get()=primaryAccepted||bccAccepted>0
    val complete:Boolean get()=primaryAccepted&&bccAccepted==bccExpected
    fun label():String="SMTP "+(if(complete)"accepted" else if(anyAccepted)"partial delivery" else "not accepted")+": TO "+(if(primaryAccepted)"accepted" else "not confirmed")+"; BCC $bccAccepted/$bccExpected accepted"
}
object DeliveryRules {
    private fun key(a:Address):String?=(a as? InternetAddress)?.address?.lowercase(Locale.ROOT)
    fun result(envelope:Array<InternetAddress>,accepted:Array<out Address>):DeliveryResult {
        require(envelope.isNotEmpty())
        val sent=accepted.mapNotNull(::key).toSet()
        val primary=key(envelope.first()) in sent
        val hidden=envelope.drop(1)
        return DeliveryResult(primary,hidden.count{key(it) in sent},hidden.size)
    }
    fun partial(envelope:Array<InternetAddress>,failure:SendFailedException):DeliveryResult=result(envelope,failure.validSentAddresses?:emptyArray<Address>())
}
