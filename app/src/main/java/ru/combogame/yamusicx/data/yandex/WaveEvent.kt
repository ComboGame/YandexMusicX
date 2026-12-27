package ru.combogame.yamusicx.data.yandex

import org.json.JSONObject

internal data class WaveEvent(val station: String,val batch: String,val track: String,
                              val type: String,val seconds: Double,val timestamp: Double) {
    fun json()=JSONObject().put("type",type).put("trackId",track).put("timestamp",timestamp)
        .apply { if(type!="trackStarted") put("totalPlayedSeconds",seconds) }
}

// One session per queue entry. Count actual playback time, excluding buffering, seeks and pauses.
internal class WaveSession(private val emit: (WaveEvent) -> Unit) {
    private var current: WaveEvent?=null
    private var entry: String?=null
    private var started: Long?=null
    private var elapsed=0L
    private val sent=mutableSetOf<String>()

    fun playing(id:String,station:String?,batch:String?,track:String?,playing:Boolean,now:Long) {
        if(entry!=id) finish(false,now)
        if(station==null || batch.isNullOrBlank() || track==null) return
        // A restored, paused entry can receive an explicit reaction before the first play.
        if(entry==null) {
            current=WaveEvent(station,batch,track,"trackStarted",0.0,0.0)
            entry=id
        }
        if(playing && started==null) {
            send("trackStarted",now)
            started=now
        }
        if(!playing) pause(now)
    }

    private fun pause(now:Long) {
        started?.let { elapsed+=(now-it).coerceAtLeast(0) }
        started=null
    }

    fun reaction(id:String,positive:Boolean,now:Long) {
        if(entry==id) send(if(positive) "like" else "dislike",now)
    }

    fun finish(completed:Boolean,now:Long) {
        pause(now)
        if ("trackStarted" in sent) send(if(completed) "trackFinished" else "skip",now)
        current=null
        elapsed=0
        entry=null
        sent.clear()
    }

    private fun send(type:String,now:Long) {
        val event=current ?: return
        if(!sent.add(type)) return
        val ms=elapsed+(started?.let { (now-it).coerceAtLeast(0) } ?: 0L)
        emit(event.copy(type=type,seconds=ms/1000.0,timestamp=System.currentTimeMillis()/1000.0))
    }
}
