package com.smartdukaan.pos

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.util.UUID

class Repository(private val context:Context,val dao:DukaanDao){
 val api=Api(context)
 private val prefs=context.getSharedPreferences("workspace",Context.MODE_PRIVATE)
 private val syncLock=Mutex()
 fun identity():JSONObject?=prefs.getString("identity",null)?.let{JSONObject(it)}?.takeIf{System.currentTimeMillis()-prefs.getLong("last-auth",0)<12*60*60*1000}
 private fun remember(user:JSONObject){require(user.getString("role")!="SUPER_ADMIN"){"Use the web console for platform administration."};prefs.edit().putString("identity",user.toString()).putLong("last-auth",System.currentTimeMillis()).apply();api.csrf=user.optString("csrfToken")}
 suspend fun login(email:String,password:String):JSONObject{val u=JSONObject(api.request("auth/login","POST",JSONObject().put("email",email).put("password",password)));remember(u);return u}
 suspend fun restore():JSONObject?{return try{val u=JSONObject(api.request("auth/me"));remember(u);u}catch(e:ApiFailure){if(e.status==401){prefs.edit().remove("identity").apply();null}else throw e}catch(_:IOException){identity()}}
 suspend fun changePassword(current:String,next:String){api.request("auth/password","POST",JSONObject().put("currentPassword",current).put("newPassword",next));logoutLocal()}
 suspend fun logout(){api.request("auth/logout","POST");logoutLocal()}
 private fun logoutLocal(){api.clear();prefs.edit().remove("identity").apply()}
 fun scope(user:JSONObject,branch:String)="${user.getString("businessId")}:${user.getString("id")}:$branch"
 suspend fun branches(user:JSONObject):JSONArray{val key="branches:${user.getString("id")}";return try{val value=api.request("branches");prefs.edit().putString(key,value).apply();JSONArray(value)}catch(_:IOException){JSONArray(prefs.getString(key,"[]"))}}
 suspend fun refresh(user:JSONObject,branch:String){val scope=scope(user,branch);var page=1;val all=mutableListOf<LocalProduct>();do{val data=JSONObject(api.request("products?branchId=$branch&page=$page"));val items=data.getJSONArray("items");for(i in 0 until items.length()){val p=items.getJSONObject(i);all+=LocalProduct(scope,p.getString("id"),p.getString("name"),p.getString("sku"),if(p.isNull("barcode"))"" else p.getString("barcode"),p.getString("unit"),p.get("selling_price").toString(),p.get("tax_rate").toString(),p.get("quantity").toString(),p.toString())};if(all.size>=data.getInt("total"))break;page++}while(page<=1000);dao.replaceProducts(scope,all);register(user)}
 private fun device(user:JSONObject):String{val key="device:${user.getString("id")}";return prefs.getString(key,null)?:UUID.randomUUID().toString().also{prefs.edit().putString(key,it).commit()}}
 suspend fun register(user:JSONObject):String{val id=device(user);api.request("devices","POST",JSONObject().put("id",id).put("name","Android · ${android.os.Build.MODEL}"));prefs.edit().putBoolean("registered:$id",true).apply();return id}
 suspend fun checkout(user:JSONObject,branch:String,cart:List<AndroidCartLine>,customerId:String?,payments:JSONArray):PendingSale=withContext(Dispatchers.IO){
  require(cart.isNotEmpty()){"Add products first."};val id=UUID.randomUUID().toString();val device=try{register(user)}catch(e:IOException){require(prefs.getBoolean("registered:${device(user)}",false)){"Register this device online before offline billing."};device(user)}
  val items=JSONArray();val receiptItems=JSONArray();var total=java.math.BigDecimal.ZERO;var subtotal=java.math.BigDecimal.ZERO;var discount=java.math.BigDecimal.ZERO;var tax=java.math.BigDecimal.ZERO
  cart.forEach{l->val amount=Money.line(l.product.price,l.quantity,l.discount,l.product.tax);items.put(JSONObject().put("productId",l.product.id).put("quantity",l.quantity).put("discount",l.discount).put("expectedPrice",l.product.price).put("expectedTaxRate",l.product.tax));receiptItems.put(JSONObject().put("name",l.product.name).put("quantity",l.quantity).put("unit",l.product.unit).put("unit_price",l.product.price).put("total",amount.total.toPlainString()));total+=amount.total;subtotal+=amount.subtotal;discount+=amount.discount;tax+=amount.tax}
  var paid=java.math.BigDecimal.ZERO;for(i in 0 until payments.length())paid+=payments.getJSONObject(i).getString("amount").toBigDecimal();require(paid<=total){"Payment cannot exceed total."};require(paid>=total||customerId!=null){"Select a customer for unpaid credit."}
  val now=Instant.now().toString();val request=JSONObject().put("branchId",branch).put("deviceId",device).put("customerId",customerId?:JSONObject.NULL).put("occurredAt",now).put("items",items).put("payments",payments)
  val receipt=JSONObject().put("invoice_number","LOCAL-$id").put("total",total.toPlainString()).put("paid",paid.toPlainString()).put("subtotal",subtotal.toPlainString()).put("discount",discount.toPlainString()).put("tax",tax.toPlainString()).put("outstanding",(total-paid).toPlainString()).put("cashier",user.getString("name")).put("occurred_at",now).put("items",receiptItems).put("provisional",true)
  val entry=PendingSale(id,user.getString("id"),user.getString("businessId"),branch,request.toString(),receipt.toString());dao.reserve(entry,scope(user,branch));WorkManager.getInstance(context).enqueueUniqueWork("dukaan-sync-now",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build());entry
 }
 suspend fun sync(force:Boolean=false)=syncLock.withLock{
  val original=identity()?:return@withLock
  val current=JSONObject(api.request("auth/me"));require(current.getString("id")==original.getString("id")){"Sign in as the original cashier to sync."};remember(current)
  for(sale in dao.pending(current.getString("id"),current.getString("businessId"))){if(!force&&sale.state!="pending")continue;try{val acknowledgement=api.request("sync/sales","POST",JSONObject(sale.request),sale.id);dao.update(sale.copy(state="acknowledged",acknowledgement=acknowledgement,error=""))}catch(e:Exception){val state=when{e is ApiFailure&&e.status in listOf(400,409)->"conflict";e is ApiFailure&&e.status in listOf(401,403)->"blocked";else->"pending"};dao.update(sale.copy(state=state,attempts=sale.attempts+1,error=e.message?:"Synchronization failed"));if(state!="conflict")throw e}}
 }
 suspend fun dashboard(branch:String,from:String,to:String)=JSONObject(api.request("reports/summary?branchId=$branch&from=$from&to=$to"))
}
data class AndroidCartLine(val product:LocalProduct,val quantity:String="1",val discount:String="0.00")
