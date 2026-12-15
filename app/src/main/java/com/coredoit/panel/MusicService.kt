package com.coredoit.panel

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MusicService:MediaSessionService() {
    private var session:MediaSession?=null
    override fun onCreate() {
        super.onCreate()
        val deck=MusicHub.get(this)
        val launch=PendingIntent.getActivity(this,17,Intent(this,MainActivity::class.java)
            .setAction("com.coredoit.panel.MUSIC").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session=MediaSession.Builder(this,deck.player).setSessionActivity(launch).build()
        deck.session=session
        addSession(checkNotNull(session))
    }
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaSession? =
        session?.takeIf { controllerInfo.packageName==packageName || controllerInfo.isTrusted }
    override fun onDestroy() {
        MusicHub.current?.let { deck ->
            deck.session=null
            deck.player.pause()
            deck.player.stop()
        }
        session?.release()
        session=null
        super.onDestroy()
    }
}
