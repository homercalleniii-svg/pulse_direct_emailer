package com.homerallen.pulsedirectemailer
import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.atomic.AtomicBoolean

@SuppressLint("MissingPermission")
object DirectHeart {
    private val lock=Mutex()
    private val service=UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val measurement=UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    private val cccd=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private fun prefs(c:Context)=c.getSharedPreferences("pulse_direct_sensor",Context.MODE_PRIVATE)
    fun allowed(c:Context)=Build.VERSION.SDK_INT<31 || c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED
    private fun adapter(c:Context)=c.getSystemService(BluetoothManager::class.java)?.adapter
    fun bonded(c:Context):List<Pair<String,String>> = if(!allowed(c))emptyList() else try{adapter(c)?.bondedDevices?.map{(it.name?:"Paired device") to it.address}?.sortedBy{it.first}?:emptyList()}catch(_:Exception){emptyList()}
    fun selected(c:Context)=prefs(c).getString("address",null)
    fun select(c:Context,address:String?){prefs(c).edit().putString("address",address).apply()}
    suspend fun collect(c:Context,ms:Long=15_000L)=lock.withLock {
        if(!allowed(c))return@withLock
        val address=selected(c)?:return@withLock
        val device=try{adapter(c)?.takeIf{it.isEnabled}?.bondedDevices?.firstOrNull{it.address==address}}catch(_:Exception){null}?:return@withLock
        val accepting=AtomicBoolean(true)
        val points=java.util.Collections.synchronizedList(mutableListOf<MetricPoint>())
        val callback=object:BluetoothGattCallback(){
            override fun onConnectionStateChange(g:BluetoothGatt,status:Int,newState:Int){
                if(accepting.get()&&status==BluetoothGatt.GATT_SUCCESS&&newState==BluetoothProfile.STATE_CONNECTED)try{g.discoverServices()}catch(_:Exception){}
            }
            override fun onServicesDiscovered(g:BluetoothGatt,status:Int){
                if(!accepting.get()||status!=BluetoothGatt.GATT_SUCCESS)return
                try{
                    val ch=g.getService(service)?.getCharacteristic(measurement)?:return
                    if(!g.setCharacteristicNotification(ch,true))return
                    val d=ch.getDescriptor(cccd)?:return
                    if(Build.VERSION.SDK_INT>=33)g.writeDescriptor(d,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    else {d.value=BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;g.writeDescriptor(d)}
                }catch(_:Exception){}
            }
            private fun receive(value:ByteArray){
                if(!accepting.get())return
                val bpm=MetricHistoryRules.parseHeartRate(value)?:return
                if(selected(c)!=address)return
                points.add(MetricPoint("HR",System.currentTimeMillis(),bpm.toDouble(),"Direct BLE"))
            }
            override fun onCharacteristicChanged(g:BluetoothGatt,ch:BluetoothGattCharacteristic,value:ByteArray){if(ch.uuid==measurement)receive(value)}
            @Deprecated("Legacy callback")
            override fun onCharacteristicChanged(g:BluetoothGatt,ch:BluetoothGattCharacteristic){if(Build.VERSION.SDK_INT<33&&ch.uuid==measurement)ch.value?.let{receive(it)}}
        }
        val g=try{device.connectGatt(c.applicationContext,false,callback,BluetoothDevice.TRANSPORT_LE)}catch(_:Exception){null}?:return@withLock
        try{delay(ms.coerceIn(1000L,15000L))}finally{
            accepting.set(false)
            try{g.disconnect();g.close()}catch(_:Exception){}
            val snapshot=synchronized(points){points.toList()}
            if(selected(c)==address)MetricHistory.save(c,snapshot)
        }
    }
}
