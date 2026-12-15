package com.coredoit.panel

import org.json.JSONObject
import java.security.MessageDigest

internal const val MAC_PORT = 47181
internal fun macHash(data:ByteArray) = MessageDigest.getInstance("SHA-256").digest(data)
    .joinToString("") { "%02x".format(it.toInt() and 255) }
internal fun macProof(pin:String, nonce:String, key:String) = "Panel-v1|$pin|$nonce|$key".toByteArray()
internal fun macPacket(text:String):JSONObject? = runCatching {
    if (text.length > 192*1024) return null
    JSONObject(text).takeIf { it.opt("v")==1 && it.opt("type") is String }
}.getOrNull()

internal class MacWindow(private val session:String) {
    private var last=0L
    fun accept(p:JSONObject):Boolean {
        val n=p.optLong("seq",-1)
        if (session.isEmpty() || p.optString("session")!=session || n<=last) return false
        last=n
        return true
    }
}
