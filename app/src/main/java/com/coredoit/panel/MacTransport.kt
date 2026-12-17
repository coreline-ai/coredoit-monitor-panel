package com.coredoit.panel

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.net.Proxy
import java.net.InetAddress
import java.net.Socket
import javax.net.SocketFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import okhttp3.*
import org.json.JSONObject

private const val DEVICE_KEY="panel.mac.device.1"
internal fun eraseMacKey() {
    KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(DEVICE_KEY) }
}

internal fun signMac(pin:String,nonce:String,ticket:String):Pair<String,String> {
    val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    if (!store.containsAlias(DEVICE_KEY)) {
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC,"AndroidKeyStore").apply {
            initialize(KeyGenParameterSpec.Builder(DEVICE_KEY,KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256).build())
            generateKeyPair()
        }
    }
    val public=store.getCertificate(DEVICE_KEY).publicKey.encoded
    val key=Base64.encodeToString(public.copyOfRange(public.size-65,public.size),Base64.NO_WRAP)
    val proof=macProof(pin,nonce,key)
    val sig=Signature.getInstance("SHA256withECDSA").run {
        initSign(store.getKey(DEVICE_KEY,null) as java.security.PrivateKey)
        update(proof)
        Base64.encodeToString(sign(),Base64.NO_WRAP)
    }
    val packet=JSONObject().put("v",1).put("type","auth").put("signature",sig)
        .put("key",key).put("ticket",ticket)
    return packet.toString() to macHash(proof).take(12).uppercase()
}

// A first manual pairing is provisional until BOTH ends compare the proof.
// Later handshakes must match the enrolled leaf before sending any device proof.
internal class MacTrust(val expected:String):X509TrustManager {
    @Volatile var verifiedPin=""
        private set
    override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
    override fun checkClientTrusted(chain:Array<out X509Certificate>,authType:String):Unit =
        throw CertificateException("client")
    override fun checkServerTrusted(chain:Array<out X509Certificate>,authType:String) {
        val cert=chain.singleOrNull() ?: throw CertificateException("chain")
        cert.checkValidity()
        if (cert.publicKey.algorithm != "RSA" || cert.sigAlgOID != "1.2.840.113549.1.1.11" ||
            (cert.publicKey as? java.security.interfaces.RSAPublicKey)?.modulus?.bitLength()!=2048)
            throw CertificateException("unsupported credential")
        if (cert.subjectX500Principal.name!="CN=Coredoit Panel" ||
            (expected.isNotEmpty() && macHash(cert.encoded)!=expected)) throw CertificateException("identity")
        try { cert.verify(cert.publicKey) } catch(e:Exception) {throw CertificateException(e)}
        verifiedPin=macHash(cert.encoded)
    }
}

// Avoid holding small pointer and key frames behind unacknowledged data.
internal object PanelSocketFactory:SocketFactory(){
    private fun Socket.interactive()=apply{tcpNoDelay=true}
    override fun createSocket()=Socket().interactive()
    override fun createSocket(host:String,port:Int)=Socket(host,port).interactive()
    override fun createSocket(host:InetAddress,port:Int)=Socket(host,port).interactive()
    override fun createSocket(host:String,port:Int,local:InetAddress?,localPort:Int)=
        Socket(host,port,local,localPort).interactive()
    override fun createSocket(host:InetAddress,port:Int,local:InetAddress?,localPort:Int)=
        Socket(host,port,local,localPort).interactive()
}

internal fun macSocket(host:String,pin:String,listener:(()->String)->WebSocketListener):WebSocket {
    require(macAddress(host))
    val trust=MacTrust(pin)
    val ssl=SSLContext.getInstance("TLS").apply { init(null,arrayOf(trust),null) }
    val client=OkHttpClient.Builder().socketFactory(PanelSocketFactory).sslSocketFactory(ssl.socketFactory,trust)
        .hostnameVerifier { name,session ->
            name==host && session.peerCertificates.size==1 &&
                (pin.isEmpty() || macHash(session.peerCertificates[0].encoded)==pin)
        }.proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).connectTimeout(6,TimeUnit.SECONDS)
        .pingInterval(6,TimeUnit.SECONDS).build()
    return client.newWebSocket(Request.Builder().url("wss://$host:$MAC_PORT/").build(),listener {trust.verifiedPin})
}

// No device proof or remote input is sent on a standby path. Only switch
// after loopback presents the enrolled Mac's certificate.
internal fun registeredUsbAvailable(pin:String):Boolean {
    if(pin.length!=64)return false
    return runCatching {
        Socket().use { tcp ->
            tcp.connect(java.net.InetSocketAddress(USB_HOST,MAC_PORT),400)
            tcp.soTimeout=900
            val trust=MacTrust(pin)
            val ssl=SSLContext.getInstance("TLS").apply{init(null,arrayOf(trust),null)}
            (ssl.socketFactory.createSocket(tcp,USB_HOST,MAC_PORT,true) as javax.net.ssl.SSLSocket).use {
                it.startHandshake()
                trust.verifiedPin==pin
            }
        }
    }.getOrDefault(false)
}
