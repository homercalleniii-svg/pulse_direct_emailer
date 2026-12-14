package com.homerallen.pulsedirectemailer
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

object SnapshotShare {
    private const val WIDTH=1080
    private const val MARGIN=84
    private fun color(s:String)=Color.parseColor(s)
    private fun layout(text:String,size:Float,bold:Boolean=false,tint:String="#E4F1F2"):StaticLayout {
        val p=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{color=color(tint);textSize=size;typeface=Typeface.create("sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL)}
        return StaticLayout.Builder.obtain(text,0,text.length,p,WIDTH-2*MARGIN).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).setLineSpacing(5f,1f).build()
    }
    fun bitmap(snapshot:ShareSnapshot):Bitmap {
        val blocks=snapshot.items.map{layout(it.value,43f)}
        val content=blocks.sumOf{it.height+44}
        val height=maxOf(1350,670+content)
        val bmp=Bitmap.createBitmap(WIDTH,height,Bitmap.Config.ARGB_8888)
        val c=Canvas(bmp)
        c.drawColor(color("#101719"))
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=color("#82D4DB")}
        c.drawRoundRect(MARGIN.toFloat(),80f,(WIDTH-MARGIN).toFloat(),94f,7f,7f,paint)
        fun draw(l:StaticLayout,y:Float){c.save();c.translate(MARGIN.toFloat(),y);l.draw(c);c.restore()}
        draw(layout("PULSE",52f,true,"#82D4DB"),145f)
        draw(layout(if(snapshot.synthetic)"LAB • Synthetic snapshot" else "My wellness snapshot",if(snapshot.synthetic)48f else 66f,true),238f)
        draw(layout(snapshot.date,33f,false,"#B2CBD0"),338f)
        var y=445f
        if(blocks.isEmpty())draw(layout("A moment to check in.",52f,true),y)
        else blocks.forEach{l->draw(l,y);y+=l.height+44}
        draw(layout("Pulse Direct Emailer • Android",36f,true,"#82D4DB"),height-150f)
        draw(layout("Personal snapshot; not a medical assessment.",27f,false,"#B2CBD0"),height-92f)
        return bmp
    }
    fun imageIntent(context:Context,snapshot:ShareSnapshot):Intent {
        val dir=File(context.cacheDir,"pulse_share").apply{mkdirs()}
        val now=System.currentTimeMillis()
        dir.listFiles()?.filter{now-it.lastModified()>86400000L}?.forEach{it.delete()}
        val file=File(dir,"pulse-${UUID.randomUUID()}.png")
        val bmp=bitmap(snapshot)
        try{file.outputStream().use{check(bmp.compress(Bitmap.CompressFormat.PNG,100,it))}}finally{bmp.recycle()}
        val uri=FileProvider.getUriForFile(context,context.packageName+".snapshots",file)
        return Intent(Intent.ACTION_SEND).apply{
            type="image/png";putExtra(Intent.EXTRA_STREAM,uri);clipData=ClipData.newUri(context.contentResolver,"Pulse snapshot",uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    fun textIntent(snapshot:ShareSnapshot)=Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,snapshot.text())}
    fun clear(context:Context){File(context.cacheDir,"pulse_share").listFiles()?.forEach{it.delete()}}
}
