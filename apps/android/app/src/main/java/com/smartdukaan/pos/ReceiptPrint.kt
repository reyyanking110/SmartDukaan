package com.smartdukaan.pos
import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.*
import android.print.*
import org.json.JSONObject
import java.io.FileOutputStream

fun receiptText(receipt:JSONObject):String=buildString{
 appendLine(receipt.optString("business_name","SMART DUKAAN POS"));appendLine(receipt.getString("invoice_number"));if(receipt.optBoolean("provisional"))appendLine("PROVISIONAL - NOT SYNCHRONIZED");appendLine(receipt.optString("occurred_at"));appendLine("Cashier: ${receipt.optString("cashier")}");val items=receipt.getJSONArray("items");for(i in 0 until items.length()){val item=items.getJSONObject(i);appendLine(item.getString("name"));appendLine("${item.get("quantity")} x ${item.get("unit_price")} = ${item.get("total")}")};appendLine("Subtotal: PKR ${receipt.opt("subtotal")}");appendLine("Discount: PKR ${receipt.opt("discount")}");appendLine("Tax: PKR ${receipt.opt("tax")}");appendLine("TOTAL: PKR ${receipt.get("total")}");appendLine("Paid: PKR ${receipt.get("paid")}");appendLine("Due: PKR ${receipt.opt("outstanding")?:"0"}");appendLine("Thank you for shopping with us.")
}
fun printReceipt(context:Context,receipt:JSONObject,width:Int){val text=receiptText(receipt);val points=if(width==58)164 else 227;val lines=text.lines().flatMap{it.chunked(if(width==58)28 else 40).ifEmpty{listOf("")}};val manager=context.getSystemService(Context.PRINT_SERVICE)as PrintManager;manager.print(receipt.getString("invoice_number"),object:PrintDocumentAdapter(){
 override fun onLayout(old:PrintAttributes?,new:PrintAttributes?,signal:CancellationSignal?,callback:LayoutResultCallback,extras:Bundle?){if(signal?.isCanceled==true){callback.onLayoutCancelled();return};callback.onLayoutFinished(PrintDocumentInfo.Builder("receipt.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(1).build(),true)}
 override fun onWrite(pages:Array<out PageRange>?,destination:ParcelFileDescriptor?,signal:CancellationSignal?,callback:WriteResultCallback){try{if(signal?.isCanceled==true){callback.onWriteCancelled();return};val doc=PdfDocument();try{val page=doc.startPage(PdfDocument.PageInfo.Builder(points,maxOf(300,lines.size*13+25),1).create());val paint=Paint().apply{textSize=9f;isAntiAlias=true};lines.forEachIndexed{i,line->page.canvas.drawText(line,8f,16f+i*13,paint)};doc.finishPage(page);FileOutputStream(destination!!.fileDescriptor).use{doc.writeTo(it)}}finally{doc.close()};callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))}catch(e:Exception){callback.onWriteFailed(e.message)}}
 },PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize("THERMAL","${width}mm",if(width==58)2283 else 3150,maxOf(5000,lines.size*180))).setMinMargins(PrintAttributes.Margins.NO_MARGINS).build())}
