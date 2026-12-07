package com.smartdukaan.pos

import android.app.Application
import android.content.Context
import androidx.room.*
import androidx.work.*
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject
import java.util.concurrent.TimeUnit

@Entity(tableName="products", primaryKeys=["scope","id"])
data class LocalProduct(val scope:String,val id:String,val name:String,val sku:String,val barcode:String,val unit:String,val price:String,val tax:String,val quantity:String,val raw:String)
@Entity(tableName="pending_sales")
data class PendingSale(@PrimaryKey val id:String,val userId:String,val businessId:String,val branchId:String,val request:String,val receipt:String,val state:String="pending",val attempts:Int=0,val error:String="",val acknowledgement:String?=null,val createdAt:Long=System.currentTimeMillis())
@Dao
interface DukaanDao {
 @Query("SELECT * FROM products WHERE scope=:scope ORDER BY name") fun products(scope:String):Flow<List<LocalProduct>>
 @Query("SELECT * FROM products WHERE scope=:scope") suspend fun productList(scope:String):List<LocalProduct>
 @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun cache(products:List<LocalProduct>)
 @Query("DELETE FROM products WHERE scope=:scope") suspend fun clearProducts(scope:String)
 @Transaction suspend fun replaceProducts(scope:String,products:List<LocalProduct>){clearProducts(scope);cache(products)}
 @Query("SELECT * FROM pending_sales WHERE userId=:user AND businessId=:business ORDER BY createdAt") fun sales(user:String,business:String):Flow<List<PendingSale>>
 @Query("SELECT * FROM pending_sales WHERE userId=:user AND businessId=:business AND state!='acknowledged' ORDER BY createdAt") suspend fun pending(user:String,business:String):List<PendingSale>
 @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun enqueue(sale:PendingSale)
 @Update suspend fun update(sale:PendingSale)
 @Transaction suspend fun reserve(sale:PendingSale,scope:String){
  val products=productList(scope).associateBy{it.id};val items=JSONObject(sale.request).getJSONArray("items");val reserved=mutableMapOf<String,java.math.BigDecimal>()
  pending(sale.userId,sale.businessId).filter{it.branchId==sale.branchId}.forEach{old->val list=JSONObject(old.request).getJSONArray("items");for(i in 0 until list.length()){val line=list.getJSONObject(i);val id=line.getString("productId");reserved[id]=(reserved[id]?:java.math.BigDecimal.ZERO)+line.getString("quantity").toBigDecimal()}}
  for(i in 0 until items.length()){val line=items.getJSONObject(i);val id=line.getString("productId");val available=products[id]?.quantity?.toBigDecimal()?:error("Product not cached");require(line.getString("quantity").toBigDecimal()+(reserved[id]?:java.math.BigDecimal.ZERO)<=available){"Cached stock projection is insufficient. Refresh or review pending transactions."}}
  enqueue(sale)
 }
}
@Database(entities=[LocalProduct::class,PendingSale::class],version=1,exportSchema=false)
abstract class DukaanDatabase:RoomDatabase(){abstract fun dao():DukaanDao}
class DukaanApp:Application(){
 lateinit var database:DukaanDatabase
 lateinit var repository:Repository
 override fun onCreate(){super.onCreate();database=Room.databaseBuilder(this,DukaanDatabase::class.java,"smart-dukaan.db").build();repository=Repository(this,database.dao());val work=PeriodicWorkRequestBuilder<SyncWorker>(15,TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build();WorkManager.getInstance(this).enqueueUniquePeriodicWork("dukaan-sync",ExistingPeriodicWorkPolicy.KEEP,work)}
}
class SyncWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters){override suspend fun doWork():Result {val repository=(applicationContext as DukaanApp).repository;return try{repository.sync();Result.success()}catch(_:Exception){Result.retry()}}}
