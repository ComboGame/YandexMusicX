package ru.combogame.yamusicx

import kotlinx.coroutines.CancellationException
import ru.combogame.yamusicx.data.yandex.Song

internal data class TransferPlan(val songs:List<Song>, val repeats:Int, val liked:Int)
internal fun planTransfer(source:List<Song>, likedIds:Collection<String>): TransferPlan {
    val distinct=source.distinctBy { it.id }
    val liked=likedIds.toHashSet()
    val missing=distinct.filterNot { it.id in liked }
    return TransferPlan(missing, source.size-distinct.size, distinct.size-missing.size)
}

internal data class TransferReport(val added:Int,val skipped:Int,val failed:List<Song>,val remaining:Int)

internal suspend fun addMissing(plan:TransferPlan, current:Collection<String>, stop:()->Boolean,
                                progress:(Int)->Unit, add:suspend (Song)->Unit): TransferReport {
    val pending=planTransfer(plan.songs,current).songs
    val skipped=plan.songs.size-pending.size
    val failed=mutableListOf<Song>()
    var added=0
    progress(skipped)
    for (song in pending) {
        if (stop()) break
        try {
            add(song)
            added++
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { failed.add(song) }
        progress(skipped+added+failed.size)
    }
    return TransferReport(added,skipped,failed,pending.size-added-failed.size)
}
