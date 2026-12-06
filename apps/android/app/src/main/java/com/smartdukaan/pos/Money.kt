package com.smartdukaan.pos
import java.math.BigDecimal
import java.math.RoundingMode
object Money {
 data class Line(val subtotal:BigDecimal,val discount:BigDecimal,val tax:BigDecimal,val total:BigDecimal)
 fun line(price:String,quantity:String,discount:String,taxRate:String):Line{
  val q=quantity.toBigDecimal();val p=price.toBigDecimal();val d=discount.toBigDecimal();val r=taxRate.toBigDecimal();require(q>BigDecimal.ZERO&&q.scale()<=3&&p>=BigDecimal.ZERO&&d>=BigDecimal.ZERO&&d.scale()<=2&&r>=BigDecimal.ZERO&&r<=BigDecimal(100));val sub=(p*q).setScale(2,RoundingMode.HALF_UP);require(d<=sub);val tax=((sub-d)*r/BigDecimal(100)).setScale(2,RoundingMode.HALF_UP);return Line(sub,d,tax,sub-d+tax)
 }
}
