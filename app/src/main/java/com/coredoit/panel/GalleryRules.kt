package com.coredoit.panel

internal fun galleryDestination(r:Rules,page:Page,was:Boolean?,power:Boolean,level:Int?,hour:Int,
    idle:Boolean,playing:Boolean,nightReturn:Boolean):Page? {
    val low=r.galleryLow && !power && level!=null && level<=15
    val night=r.galleryNight && r.copy(night=true).darkAt(hour)
    if(playing || (page==Page.Night && nightReturn)) {
        if(low || (was==true && !power && r.galleryUnplug)) return Page.Dash
        if(playing && night) return Page.Night
        if(page==Page.Night && !night) return Page.Gallery
    }
    if(low || night || page !in listOf(Page.Dash,Page.Power,Page.Device,Page.Net,Page.Launcher,Page.Desk)) return null
    if(r.galleryCharge && power && was!=true) return Page.Gallery
    if(idle && r.galleryIdle) return Page.Gallery
    return null
}
