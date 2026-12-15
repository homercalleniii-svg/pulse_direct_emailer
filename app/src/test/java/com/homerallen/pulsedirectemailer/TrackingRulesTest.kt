package com.homerallen.pulsedirectemailer
import org.junit.Test
import org.junit.Assert.*
class TrackingRulesTest {
    private fun row(kind:TrackKind=TrackKind.WATER,time:Long=100000,id:String="a",text:String="",amount:Int?=237)=TrackEntry(id,kind,time,text,amount)
    @Test fun waterValid(){assertTrue(TrackingRules.valid(row()));assertFalse(TrackingRules.valid(row(amount=0)))}
    @Test fun medicationRequiresName(){assertFalse(TrackingRules.valid(row(TrackKind.MEDICATION,amount=null)));assertTrue(TrackingRules.valid(row(TrackKind.MEDICATION,text="Example",amount=null)))}
    @Test fun duplicateMedication(){val a=row(TrackKind.MEDICATION,text="Example",amount=null);assertFalse(TrackingRules.canAdd(listOf(a),a.copy(id="b",time=110000,text="example")));assertTrue(TrackingRules.canAdd(listOf(a),a.copy(id="b",time=170000)))}
    @Test fun noDuplicateId(){val a=row();assertFalse(TrackingRules.canAdd(listOf(a),a))}
    @Test fun checkInBounds(){assertTrue(TrackingRules.valid(row(TrackKind.CHECK_IN,amount=5)));assertFalse(TrackingRules.valid(row(TrackKind.CHECK_IN,amount=6)))}
    @Test fun rejectsControlCharacters(){assertFalse(TrackingRules.valid(row(TrackKind.FOOD,text="a\nb",amount=null)))}
    @Test fun optionalCalories(){assertTrue(TrackingRules.valid(row(TrackKind.FOOD,text="Lunch",amount=null)));assertFalse(TrackingRules.valid(row(TrackKind.FOOD,text="Lunch",amount=-1)))}
    @Test fun workoutDuration(){assertTrue(TrackingRules.valid(row(TrackKind.WORKOUT,text="Swim 200 yd",amount=20)));assertFalse(TrackingRules.valid(row(TrackKind.WORKOUT,text="Swim",amount=0)))}
    @Test fun timestampMustBePositive(){assertFalse(TrackingRules.valid(row(time=0)))}
    @Test fun energyLabels(){assertEquals("Very low",TrackingRules.energyLabel(1));assertEquals("High",TrackingRules.energyLabel(5))}
    @Test fun editPreservesIdentity(){val a=row();assertNull(TrackingRules.replace(listOf(a),a.copy(time=200000)));assertEquals(300,TrackingRules.replace(listOf(a),a.copy(amount=300))!!.single().amount!!)}
    @Test fun medicationEditCannotDuplicate(){val a=row(TrackKind.MEDICATION,text="A",amount=null);val b=a.copy(id="b",time=110000,text="B");assertNull(TrackingRules.replace(listOf(a,b),b.copy(text="A")))}
}
