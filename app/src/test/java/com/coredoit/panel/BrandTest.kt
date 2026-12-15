package com.coredoit.panel

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class BrandTest {
    private fun xml(file: String) = DocumentBuilderFactory.newInstance()
        .newDocumentBuilder().parse(File(file))
    private val res = "src/main/res"

    @Test fun defaultThemeAndNewFormatRoundTrip() {
        val layout = Layout()
        val json = layout.export()
        assertEquals(7, layout.theme)
        assertEquals(1, json.getInt("coredoitPanel"))
        assertFalse(json.has("droidPanel"))
        assertEquals(layout, Layout.parse(json))
    }

    @Test fun oldLayoutFormatRetainsAllThemeIds() {
        for (id in 0..6) {
            val layout = Layout(theme=id, textScale=110, bars=true)
            val json = layout.export()
            json.put("droidPanel",json.remove("coredoitPanel"))
            assertEquals(layout,Layout.parse(json))
        }
    }

    @Test fun launcherUsesOfficialNameAndAdaptiveIcon() {
        val manifest = xml("src/main/AndroidManifest.xml")
        val app = manifest.getElementsByTagName("application").item(0) as Element
        assertEquals("@string/app_name",app.getAttribute("android:label"))
        assertEquals("@mipmap/ic_launcher",app.getAttribute("android:icon"))
        assertEquals("@mipmap/ic_launcher",app.getAttribute("android:roundIcon"))
        val icon = xml("$res/mipmap-anydpi/ic_launcher.xml")
        for ((layer, resource) in mapOf(
            "background" to "@color/coredoit_yellow",
            "foreground" to "@drawable/ic_panel",
            "monochrome" to "@drawable/ic_panel_mono"
        )) {
            val tag = icon.getElementsByTagName(layer).item(0) as Element
            assertEquals(resource,tag.getAttribute("android:drawable"))
        }
        val strings = xml("$res/values/brand.xml").getElementsByTagName("string")
        val name = (0 until strings.length).map { strings.item(it) as Element }
            .single { it.getAttribute("name")=="app_name" }
        assertEquals("Coredoit Panel",name.textContent)
    }

    @Test fun inAppAndNotificationMarksUseOriginalSvgPath() {
        val svg = xml("../branding/logo.svg")
        val path = (svg.getElementsByTagName("path").item(0) as Element).getAttribute("d")
        assertTrue(path.isNotBlank())
        for (name in listOf("ic_coredoit_logo", "ic_stat_coredoit")) {
            val paths = xml("$res/drawable/$name.xml").getElementsByTagName("path")
            assertTrue(name,(0 until paths.length).any {
                (paths.item(it) as Element).getAttribute("android:pathData")==path
            })
        }
    }
}
