package com.smartdukaan.pos

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.hardware.usb.*
import android.os.Build
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

object EscPos {
 fun receipt(text:String,width:Int=80):ByteArray {require(width==58||width==80);val clean=text.map{if(it=='\n'||it.code in 32..126)it else '?'}.joinToString("");return byteArrayOf(27,64,27,97,0)+"$clean\n${"-".repeat(if(width==58)32 else 48)}\n\n\n".toByteArray(Charsets.US_ASCII)+byteArrayOf(29,86,65,3)}
 fun drawer()=byteArrayOf(27,112,0,25,250.toByte())
}
class PrinterHardware(private val context:Context){
 private val usb=context.getSystemService(Context.USB_SERVICE)as UsbManager
 @SuppressLint("MissingPermission")
 fun bluetoothLabel(device:android.bluetooth.BluetoothDevice):String {
  if(Build.VERSION.SDK_INT>=31&&ContextCompat.checkSelfPermission(context,Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)return "Bluetooth permission required"
  return device.address
 }
 fun usbDevices()=usb.deviceList.values.filter{d->(0 until d.interfaceCount).any{d.getInterface(it).interfaceClass==UsbConstants.USB_CLASS_PRINTER}}
 fun requestUsb(device:UsbDevice){val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT;usb.requestPermission(device,PendingIntent.getBroadcast(context,0,Intent("com.smartdukaan.pos.USB_PERMISSION").setPackage(context.packageName),flags))}
 suspend fun printUsb(device:UsbDevice,data:ByteArray)=withContext(Dispatchers.IO){require(usb.hasPermission(device)){"Grant USB permission, then print again."};val connection=usb.openDevice(device)?:error("USB device unavailable");try{val intf=(0 until device.interfaceCount).map{device.getInterface(it)}.first{it.interfaceClass==UsbConstants.USB_CLASS_PRINTER};require(connection.claimInterface(intf,true)){"Printer interface is in use"};try{val endpoint=(0 until intf.endpointCount).map{intf.getEndpoint(it)}.first{it.direction==UsbConstants.USB_DIR_OUT&&it.type==UsbConstants.USB_ENDPOINT_XFER_BULK};var offset=0;while(offset<data.size){val sent=connection.bulkTransfer(endpoint,data,offset,minOf(1024,data.size-offset),5000);check(sent>0){"USB printer transfer failed"};offset+=sent}}finally{connection.releaseInterface(intf)}}finally{connection.close()}}
 @SuppressLint("MissingPermission")
 fun pairedBluetooth():List<android.bluetooth.BluetoothDevice>{if(Build.VERSION.SDK_INT>=31&&ContextCompat.checkSelfPermission(context,Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)return emptyList();return(context.getSystemService(Context.BLUETOOTH_SERVICE)as BluetoothManager).adapter?.bondedDevices?.toList().orEmpty()}
 @SuppressLint("MissingPermission")
 suspend fun printBluetooth(device:android.bluetooth.BluetoothDevice,data:ByteArray)=withContext(Dispatchers.IO){if(Build.VERSION.SDK_INT>=31)require(ContextCompat.checkSelfPermission(context,Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED){"Bluetooth permission required"};device.createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")).use{socket->socket.connect();socket.outputStream.write(data);socket.outputStream.flush()}}
}
