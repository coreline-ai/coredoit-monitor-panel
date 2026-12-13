package com.coredoit.panel

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class ScreenLockPolicyTest {
    private fun read(path:String) = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main/$path"))

    @Test fun lockIsTheOnlyPolicy() {
        val nodes=read("res/xml/lock_admin.xml").getElementsByTagName("*")
        assertEquals(listOf("device-admin","uses-policies","force-lock"),
            List(nodes.length) { nodes.item(it).nodeName })
    }

    @Test fun receiverIsProtectedAndNoAdminPermissionIsRequestedDirectly() {
        val doc=read("AndroidManifest.xml")
        val receiver=doc.getElementsByTagName("receiver").item(0) as Element
        assertEquals(".ScreenLockAdmin",receiver.getAttribute("android:name"))
        assertEquals("android.permission.BIND_DEVICE_ADMIN",receiver.getAttribute("android:permission"))
        val metadata=receiver.getElementsByTagName("meta-data").item(0) as Element
        assertEquals("@xml/lock_admin",metadata.getAttribute("android:resource"))
        val permissions=doc.getElementsByTagName("uses-permission")
        assertFalse(List(permissions.length) {
            (permissions.item(it) as Element).getAttribute("android:name")
        }.contains("android.permission.BIND_DEVICE_ADMIN"))
    }
}
