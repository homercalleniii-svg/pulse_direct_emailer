package com.homerallen.pulsedirectemailer
import java.time.LocalDate

object DataManagementRules {
    fun validWeightDay(raw:String,today:String):Boolean=try {
        val day=LocalDate.parse(raw)
        val limit=LocalDate.parse(today)
        day.toString()==raw&&!day.isAfter(limit)&&day.year>=1900
    }catch(_:Exception){false}
    fun correctedCheckIn(original:EnergyCheckIn,values:List<Int>):EnergyCheckIn? {
        if(values.size!=5)return null
        return EnergyCheckIn(original.time,values[0],values[1],values[2],values[3],values[4]).takeIf(DailyRules::valid)
    }
}
