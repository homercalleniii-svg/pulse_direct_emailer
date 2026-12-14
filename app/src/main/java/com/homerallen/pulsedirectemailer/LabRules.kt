package com.homerallen.pulsedirectemailer
import java.time.Instant
import java.time.ZoneId
import java.time.LocalTime

enum class LabScenario(val title:String) {
    RESTED("Rested and awake"), ACTIVE("Active day"), ASLEEP("Likely asleep"), CONFLICT("Conflicting evidence"), STALE("Stale readings"), EMPTY("No available data"), JOURNAL("Journal only"), CHECKIN("Self-report only")
}
data class LabResult(val name:String,val passed:Boolean)
object LabRules {
    fun report(scenario:LabScenario,now:Instant,zone:ZoneId):HudReport {
        val wall=now.toEpochMilli()
        val empty=PulseSummary(null,0,"unknown","LAB","none","synthetic","LAB only")
        val h=RecoveryRules.HOUR
        val bpm=when(scenario){LabScenario.RESTED->68;LabScenario.ACTIVE->138;LabScenario.ASLEEP->54;LabScenario.CONFLICT->85;LabScenario.STALE->78;else->null}
        val time=if(scenario==LabScenario.STALE)wall-20*60000 else wall
        val evidence=when(scenario){
            LabScenario.RESTED,LabScenario.ACTIVE,LabScenario.STALE->StateEvidence(recentUnlock=true,recentSteps=true)
            LabScenario.ASLEEP->StateEvidence(reportedStage="asleep")
            LabScenario.CONFLICT->StateEvidence(reportedStage="asleep",recentSteps=true)
            else->StateEvidence()
        }
        val night=if(scenario in listOf(LabScenario.RESTED,LabScenario.ACTIVE,LabScenario.ASLEEP,LabScenario.STALE))NightRecovery(wall-10*h,wall-2*h,450,94,100,94,"LAB")else null
        val points=if(bpm!=null)listOf(MetricPoint("HR",time,bpm.toDouble(),"LAB"))else emptyList()
        val energy=if(scenario==LabScenario.CHECKIN)DailyRules.blend(null,EnergyCheckIn(wall,8,8,2,3,4),wall)
            else EnergyModel.estimate(night,listOfNotNull(night),if(scenario==LabScenario.ACTIVE)9000L else 500L,null,null,points,time,zone)
        val summary=empty.copy(avgBpm=bpm,sampleCount=if(bpm==null)0 else 1,latestSampleIso=if(bpm==null)"none" else Instant.ofEpochMilli(time).toString(),likelihood=StateFusion.likelihood(evidence),stateObservedWall=time,recovery=energy)
        val fields=if(scenario==LabScenario.JOURNAL)ManualFields(journal=listOf(JournalEntry("lab-1","Synthetic entry one",wall-60000),JournalEntry("lab-2","Synthetic entry two",wall),JournalEntry("lab-private","PRIVATE LAB NOTE",wall,false)))else ManualFields()
        val weight=if(scenario==LabScenario.RESTED)DailyWeight(150.0,DailyRules.day(wall,zone))else null
        return EmailHud.render(summary,"3.3","Lab",now,zone,"",dailyWeight=weight,manualFields=fields)
    }
    fun run(now:Instant,zone:ZoneId):List<LabResult> {
        val wall=now.toEpochMilli()
        val results=mutableListOf<LabResult>()
        fun check(name:String,test:()->Boolean){results.add(LabResult(name,runCatching(test).getOrDefault(false)))}
        fun body(s:LabScenario)=report(s,now,zone).body
        check("Fresh heart rate"){body(LabScenario.RESTED).contains("Pulse: 68 bpm")}
        check("Active scenario"){body(LabScenario.ACTIVE).contains("Pulse: 138 bpm")}
        check("Sleep state"){body(LabScenario.ASLEEP).contains("Awake: false")}
        check("Conflict omitted"){!body(LabScenario.CONFLICT).contains("Awake:")}
        check("Stale fields omitted"){!report(LabScenario.STALE,now,zone).hasContent}
        check("Empty report blocked"){!report(LabScenario.EMPTY,now,zone).hasContent}
        check("Self-report energy"){body(LabScenario.CHECKIN).contains("Energy Level")&&!body(LabScenario.CHECKIN).contains("Pulse:")}
        check("Journal timestamps and privacy"){val b=body(LabScenario.JOURNAL);b.lines().size==2&&!b.contains("PRIVATE")&&b.contains("Synthetic entry two")}
        check("Journal create, edit, delete"){val a=JournalRules.append(emptyList(),"One",wall,"a")!!;val b=JournalRules.update(a,"a","Two",wall+1)!!;b.single().text=="Two"&&b.single().appliedAt==wall&&JournalRules.remove(b,"a")!!.isEmpty()}
        check("Weight date and bounds"){DataManagementRules.validWeightDay(DailyRules.day(wall,zone),DailyRules.day(wall,zone))&&DailyRules.weight("150")==150.0&&DailyRules.weight("-1")==null}
        check("Recipient groups and dedup"){val p=RecipientRules.plan("a@example.com,b@example.com","b@example.com;c@example.com","d@example.com")!!;p.to.size==2&&p.cc.size==1&&p.bcc.size==1}
        check("Partial SMTP acceptance"){val p=RecipientRules.plan("a@example.com","b@example.com","c@example.com")!!;val r=DeliveryRules.result(p,arrayOf(p.to[0],p.cc[0]));r.anyAccepted&&!r.complete&&r.bccAccepted==0}
        check("BCC header privacy"){val p=RecipientRules.plan("a@example.com","b@example.com","c@example.com")!!;val m=SmtpMailer.message(javax.mail.Session.getInstance(java.util.Properties()),"sender@example.com",p,"LAB","synthetic");m.getRecipients(javax.mail.Message.RecipientType.BCC)==null&&p.envelope.size==3}
        check("Snapshot opt-in"){SnapshotRules.create(report(LabScenario.RESTED,now,zone),emptySet(),now,zone).items.isEmpty()}
        check("Snapshot journal excluded"){SnapshotRules.available(report(LabScenario.JOURNAL,now,zone)).isEmpty()}
        check("Schedule next slot"){ScheduleRules.next(now.atZone(zone),listOf(LocalTime.of(6,1),LocalTime.of(22,1)))?.isAfter(now.atZone(zone))==true}
        check("Cancelled schedule guard"){!ScheduleRules.current(false,wall,1,1,wall)}
        return results
    }
    const val SMTP_SUBJECT="[PULSE LAB] Delivery test"
    const val SMTP_BODY="Synthetic delivery test. No personal health data. This is not a scheduled pulse report."
}
