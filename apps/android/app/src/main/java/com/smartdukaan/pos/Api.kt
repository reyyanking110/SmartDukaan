package com.smartdukaan.pos

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Session material is encrypted with an Android Keystore key, never stored in Room or logs. */
class SecurePreferences(context:Context){
 private val prefs=context.getSharedPreferences("secure-session",Context.MODE_PRIVATE)
 private fun key():SecretKey{val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)};return (store.getKey("dukaan-session",null)as?SecretKey)?:KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{init(KeyGenParameterSpec.Builder("dukaan-session",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())}.generateKey()}
 @Synchronized fun write(value:String){val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());prefs.edit().putString("data",Base64.encodeToString(cipher.iv+cipher.doFinal(value.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP)).commit()}
 @Synchronized fun read():String?=runCatching{val encoded=prefs.getString("data",null)?:return@runCatching null;val data=Base64.decode(encoded,Base64.NO_WRAP);val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,data.copyOfRange(0,12)));String(cipher.doFinal(data.copyOfRange(12,data.size)),Charsets.UTF_8)}.getOrNull()
 fun clear(){prefs.edit().clear().commit()}
}
class ApiFailure(val status:Int,message:String):Exception(message)
class Api(context:Context){
 private val vault=SecurePreferences(context)
 @Volatile var csrf=""
 private val client=OkHttpClient.Builder().connectTimeout(15,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).cookieJar(object:CookieJar{
  override fun loadForRequest(url:HttpUrl):List<Cookie>{val cookie=vault.read()?.let{Cookie.parse(url,it)};return if(cookie!=null&&cookie.matches(url))listOf(cookie)else emptyList()}
  override fun saveFromResponse(url:HttpUrl,cookies:List<Cookie>){cookies.find{it.name=="sd_session"}?.let{if(it.expiresAt<=System.currentTimeMillis())vault.clear()else vault.write(it.toString())}}
 }).build()
 suspend fun request(path:String,method:String="GET",body:JSONObject?=null,key:String?=null):String=withContext(Dispatchers.IO){
  val base=BuildConfig.API_BASE_URL;require(base.startsWith("https://")&&base.endsWith('/')){"Configure an HTTPS API_BASE_URL ending in /api/v1/"}
  val builder=Request.Builder().url(base+path.removePrefix("/")).header("X-CSRF-Token",csrf);if(key!=null)builder.header("Idempotency-Key",key)
  builder.method(method,if(method=="GET"||method=="HEAD")null else (body?.toString()?:"{}").toRequestBody("application/json".toMediaType()))
  client.newCall(builder.build()).execute().use{response->val text=response.body?.string().orEmpty();if(!response.isSuccessful)throw ApiFailure(response.code,runCatching{JSONObject(text).getString("message")}.getOrDefault("Request failed (${response.code})"));text}
 }
 fun clear(){vault.clear();csrf=""}
}
