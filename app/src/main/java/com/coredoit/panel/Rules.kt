package com.coredoit.panel

import org.json.JSONObject

// No grants, running services or HOME ownership are stored in user layouts.
data class Rules(
    val chargeView: Boolean = false,
    val night: Boolean = false,
    val from: Int = 22,
    val until: Int = 7,
    val saver: Boolean = false,
    val idleMinutes: Int = 0,
    val chargeLimit: Int = 80,
    val warm: Int = 42,
    val start: String = "Dash",
    val galleryIdle:Boolean=false,val galleryCharge:Boolean=false,val galleryUnplug:Boolean=false,
    val galleryNight:Boolean=false,val galleryLow:Boolean=true
) {
    fun encode(): JSONObject = JSONObject()
        .put("chargeView",chargeView).put("night",night).put("from",from).put("until",until)
        .put("saver",saver).put("idleMinutes",idleMinutes).put("chargeLimit",chargeLimit)
        .put("galleryIdle",galleryIdle).put("galleryCharge",galleryCharge).put("galleryUnplug",galleryUnplug)
        .put("galleryNight",galleryNight).put("galleryLow",galleryLow)
        .put("warm",warm).put("start",start)

    fun darkAt(hour:Int):Boolean = night && from != until &&
        (if(from<until) hour in from until until else hour>=from || hour<until)
    companion object {
        fun decode(obj:JSONObject?):Rules {
            obj ?: return Rules()
            return Rules(obj.optBoolean("chargeView"),obj.optBoolean("night"),
                obj.optInt("from",22).coerceIn(0,23),obj.optInt("until",7).coerceIn(0,23),
                obj.optBoolean("saver"),obj.optInt("idleMinutes").takeIf { it in listOf(0,1,2,5,10,30) } ?: 0,
                obj.optInt("chargeLimit",80).coerceIn(50,100),obj.optInt("warm",42).coerceIn(35,50),
                obj.optString("start","Dash"),obj.optBoolean("galleryIdle"),obj.optBoolean("galleryCharge"),
                obj.optBoolean("galleryUnplug"),obj.optBoolean("galleryNight"),obj.optBoolean("galleryLow",true))
        }
    }
}
internal fun intervalFor(base:Int, saver:Boolean, level:Int?, plugged:Boolean) =
    if (saver && !plugged && level != null && level<=20) 10 else base

internal fun Rules.alertsFor(level:Int?, plugged:Boolean, temperature:Double?): List<String> = buildList {
    if(temperature!=null && temperature.isFinite() && temperature>=warm) add("배터리 온도 "+warm+"°C 이상")
    if(plugged && level!=null && level in chargeLimit..100) add("충전량 "+chargeLimit+"% 도달")
}

internal fun chargingDestination(was:Boolean?, now:Boolean, page:Page):Page? = when {
    was == now -> null
    now && page in listOf(Page.Dash,Page.Desk,Page.Night) -> Page.Power
    was == true && !now && page in listOf(Page.Power,Page.Desk,Page.Night) -> Page.Dash
    else -> null
}
