package com.coredoit.panel

private const val extra = "`1234567890-=" + "\\;',./"
private const val baseSymbols = extra + "[]"
private const val shiftedSymbols = "~!@#\$%^&*()_+" + "|:\"<>?{}"
private const val letters = "QWERTYUIOPASDFGHJKLZXCVBNM"
private const val hangul = "ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔㅁㄴㅇㄹㅎㅗㅓㅏㅣㅋㅌㅊㅍㅠㅜㅡ"
private const val shiftedHangul = "ㅃㅉㄸㄲㅆㅛㅕㅑㅒㅖㅁㄴㅇㄹㅎㅗㅓㅏㅣㅋㅌㅊㅍㅠㅜㅡ"

internal fun requiresExtendedKeys(code:String) = code.length == 1 && code[0] in extra

internal fun keyLegend(code:String,shift:Boolean):String {
    val letter = letters.indexOf(code)
    if (letter >= 0) return (if(shift) shiftedHangul else hangul)[letter].toString()
    val symbol = baseSymbols.indexOf(code)
    return if (symbol < 0) "" else shiftedSymbols[symbol].toString()
}

internal data class MacCap(
    val code:String,
    val label:String=code,
    val units:Float=1f,
    val bit:Int=0,
)

private fun caps(keys:String) = keys.map { MacCap(it.toString()) }
private val shift = MacCap("Shift","⇧",2.25f,8)
private val back = MacCap("Backspace","⌫",2f)
private val enter = MacCap("Enter","return",2.25f)
private val arrows = listOf(MacCap("Left","←"),MacCap("Up","↑"),MacCap("Down","↓"),MacCap("Right","→"))
private val bottom = listOf(
    MacCap("Layout","한/영",1.5f), MacCap("Ctrl","⌃",1.3f,4), MacCap("Opt","⌥",1.3f,2),
    MacCap("Cmd","⌘",1.5f,1), MacCap("Space","space",4f), MacCap("Cmd","⌘",1.4f,1)
) + arrows
private val nav = listOf(MacCap("Home"),MacCap("End"),MacCap("PageUp","PgUp"),MacCap("PageDown","PgDn"),MacCap("Delete","Del"))
private val functions = (1..12).map { MacCap("F$it") }

internal fun keyboardRows(narrow:Boolean, alternate:Boolean):List<List<MacCap>> {
    val top = listOf(MacCap("Esc","esc",1.2f))
    val tab = MacCap("Tab","tab",1.5f)
    if(narrow) return listOf(
        top + tab + nav,
        if(alternate) functions.take(6) else caps("1234567890"),
        if(alternate) functions.drop(6) else caps("QWERTYUIOP"),
        if(alternate) caps("`-=[]\\;',./") else caps("ASDFGHJKL") + back.copy(units=1.4f),
        if(alternate) listOf(shift,back,enter) else listOf(shift.copy(units=1.4f)) + caps("ZXCVBNM") + enter.copy(label="↵",units=1.5f),
        bottom.filterIndexed { i,_ -> i!=5 }.map { if(it.code=="Space") it.copy(label="␣",units=1.8f) else it.copy(units=1f) }
    )
    return listOf(
        top + (if(alternate) nav else functions + MacCap("Delete","Del")),
        caps("`1234567890-=") + back,
        listOf(tab) + caps("QWERTYUIOP[]") + MacCap("\\",units=1.5f),
        listOf(MacCap("Layout","한/영",1.75f)) + caps("ASDFGHJKL;'") + enter,
        listOf(shift) + caps("ZXCVBNM,./") + shift.copy(units=2.75f),
        listOf(MacCap("Fn","fn",1.5f)) + bottom.drop(1)
    )
}
