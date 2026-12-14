package com.homerallen.pulsedirectemailer
object AlarmRecoveryRules {
    enum class Action { NONE, ARM_NEXT, REARM_EXISTING, RECOVER_DUE }
    fun decide(enabled:Boolean,slot:Long,now:Long,modeChanged:Boolean):Action=when {
        !enabled -> Action.NONE
        slot<=0 -> Action.ARM_NEXT
        slot>now -> if(modeChanged) Action.REARM_EXISTING else Action.NONE
        now-slot<=ScheduleRules.MAX_LATENESS_MS -> Action.RECOVER_DUE
        else -> Action.ARM_NEXT
    }
}
