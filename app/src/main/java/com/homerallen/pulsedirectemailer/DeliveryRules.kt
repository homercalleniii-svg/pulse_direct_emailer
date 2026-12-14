package com.homerallen.pulsedirectemailer
import javax.mail.Address
import javax.mail.SendFailedException
import javax.mail.internet.InternetAddress
import java.util.Locale
data class DeliveryResult(val toAccepted:Int,val toExpected:Int,val ccAccepted:Int,val ccExpected:Int,val bccAccepted:Int,val bccExpected:Int) {
    val primaryAccepted:Boolean get()=toAccepted==toExpected&&toExpected>0
    val anyAccepted:Boolean get()=toAccepted+ccAccepted+bccAccepted>0
    val complete:Boolean get()=primaryAccepted&&ccAccepted==ccExpected&&bccAccepted==bccExpected
    fun label():String="SMTP "+(if(complete)"accepted" else if(anyAccepted)"partial delivery" else "not accepted")+": TO $toAccepted/$toExpected; CC $ccAccepted/$ccExpected; BCC $bccAccepted/$bccExpected accepted"
}
object DeliveryRules {
    private fun key(a:Address):String?=(a as? InternetAddress)?.address?.lowercase(Locale.ROOT)
    fun result(plan:RecipientPlan,accepted:Array<out Address>):DeliveryResult {
        val sent=accepted.mapNotNull(::key).toSet()
        fun count(list:List<InternetAddress>)=list.count{key(it) in sent}
        return DeliveryResult(count(plan.to),plan.to.size,count(plan.cc),plan.cc.size,count(plan.bcc),plan.bcc.size)
    }
    fun partial(plan:RecipientPlan,failure:SendFailedException)=result(plan,failure.validSentAddresses?:emptyArray<Address>())
    // Compatibility for original single-To tests and callers.
    fun result(envelope:Array<InternetAddress>,accepted:Array<out Address>)=result(RecipientPlan(listOf(envelope.first()),emptyList(),envelope.drop(1)),accepted)
    fun partial(envelope:Array<InternetAddress>,failure:SendFailedException)=result(envelope,failure.validSentAddresses?:emptyArray<Address>())
}
