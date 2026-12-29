package ru.combogame.yamusicx

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import coil3.imageLoader
import kotlinx.coroutines.*
import ru.combogame.yamusicx.playback.localItem
import ru.combogame.yamusicx.playback.AudioState
import ru.combogame.yamusicx.data.yandex.*
import java.io.*
import java.security.MessageDigest

internal const val MIB = 1024L * 1024
internal val limits = listOf(128,512,1024,4096,8192)
internal data class CopyEntry(val key: String, val item: MediaItem, val size: Long)
internal fun copyKey(uri: Uri) = MessageDigest.getInstance("SHA-256")
    .digest(uri.toString().toByteArray()).joinToString("") { "%02x".format(it) }

internal class OutOfSpace(val quota: Boolean) : IOException()

internal suspend fun copyLimited(input: InputStream, output: OutputStream, remaining: Long,
                                 free: () -> Long, progress: (Long) -> Unit): Long {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    var last = 0L
    var space = free()
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = input.read(buffer)
        if (count < 0) break
        if (total + count > remaining) throw OutOfSpace(true)
        if (space - count < 8 * MIB) throw OutOfSpace(false)
        output.write(buffer,0,count)
        total += count
        space -= count
        if (total - last >= MIB) {
            progress(total)
            last = total
            space = free()
        }
    }
    if (total == 0L) throw EOFException()
    return total
}

class OfflineModel(private val app: Application) : AndroidViewModel(app) {
    private val dir = File(app.filesDir,"offline")
    private val prefs = app.getSharedPreferences("offline",0)
    var limit by mutableIntStateOf(prefs.getInt("limit",1024))
        private set
    internal var entries by mutableStateOf(emptyList<CopyEntry>())
        private set
    val used get() = entries.sumOf { it.size }
    var cache by mutableLongStateOf(0L)
        private set
    var busy by mutableStateOf(true)
        private set
    var copying by mutableStateOf<String?>(null)
        private set
    var bytes by mutableLongStateOf(0)
        private set
    var notice by mutableStateOf<String?>(null)
    private var job: Job? = null

    init { runOperation {} }

    suspend fun refreshProfile() {
        job?.join()
        runOperation {}
    }

    fun setQuota(mb: Int) {
        if (mb !in limits || busy) return
        limit=mb
        prefs.edit().putInt("limit",mb).apply()
    }

    private fun scan(): List<CopyEntry> {
        val folders = dir.listFiles().orEmpty()
        folders.filter { it.name.endsWith(".part") }.forEach { it.deleteRecursively() }
        return folders.filter { it.name.matches(Regex("[a-f0-9]{64}")) }
            .sortedByDescending { it.lastModified() }.mapIndexedNotNull { i,folder ->
                val owner=File(folder,"owner")
                if(owner.isFile && owner.readText()!=MusicApi.profile) return@mapIndexedNotNull null
                val audio=File(folder,"audio")
                val label=File(folder,"title")
                if (!audio.isFile || !label.isFile) return@mapIndexedNotNull null
                val uri=FileProvider.getUriForFile(app,app.packageName+".offline",audio)
                CopyEntry(folder.name,localItem(uri,label.readText(),i),audio.length())
            }
    }

    private fun runOperation(operation: suspend () -> Unit) {
        if(job?.isCompleted==false) return
        busy=true
        notice=null
        job=viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { operation() }
            } catch (e: CancellationException) {
                notice="Копирование отменено"
                throw e
            } catch (_: Exception) {
                notice="Ошибка файла. Проверьте доступ и свободное место."
            } finally {
                withContext(NonCancellable) {
                    try {
                        entries=withContext(Dispatchers.IO) { scan() }
                        updateCache()
                    } catch (_: Exception) { notice="Не удалось обновить хранилище" }
                    copying=null
                    busy=false
                }
            }
        }
    }

    suspend fun updateCache() {
        cache=withContext(Dispatchers.IO) { app.imageLoader.diskCache?.size ?: 0L }
    }

    fun clearCovers() = runOperation {
        app.imageLoader.diskCache?.clear()
        app.imageLoader.memoryCache?.clear()
    }

    fun copy(item:MediaItem) = copyAll(listOf(item))

    fun copyAll(items:List<MediaItem>) {
        if(busy || items.isEmpty()) return
        val sources=items.distinctBy { it.requestMetadata.mediaUri }.filter {
            val uri=it.requestMetadata.mediaUri
            uri?.scheme=="content" && uri.authority!=app.packageName+".offline"
        }
        if(sources.isEmpty()) return
        var remaining=limit*MIB-used
        var saved=0
        var skipped=0
        var failed=0
        copying="Подготовка"
        bytes=0
        runOperation {
            for ((index,item) in sources.withIndex()) {
                currentCoroutineContext().ensureActive()
                val uri=requireNotNull(item.requestMetadata.mediaUri)
                val title=item.mediaMetadata.title.toString()
                val key=copyKey(uri)
                val final=File(dir,key)
                if(final.exists()) { skipped++; continue }
                copying=if(sources.size==1) title else "${index+1}/${sources.size} · $title"
                bytes=0
                try {
                    (app.contentResolver.openInputStream(uri) ?: throw IOException()).use { input ->
                        remaining-=writeCopy(input,title,final,remaining)
                    }
                    saved++
                } catch(e:CancellationException) {
                    throw e
                } catch(e:OutOfSpace) {
                    val reason=if(e.quota) "Не хватает лимита" else "Недостаточно места на устройстве"
                    notice="$reason. Сохранено $saved · ошибок $failed · осталось ${sources.size-index}"
                    return@runOperation
                } catch(_:IOException) {
                    failed++
                } catch(_:SecurityException) {
                    failed++
                }
            }
            notice=if(failed>0) "Сохранено $saved · пропущено $skipped · нет доступа или ошибка файла $failed"
                else if(sources.size>1 || skipped>0) "Сохранено $saved · уже в офлайне $skipped" else "Сохранено в офлайне"
        }
    }

    internal fun download(song: Song) {
        if(busy) return
        val mode=AudioState.downloads
        val profile=MusicApi.profile ?: return
        val final=File(dir,copyKey(Uri.parse("ymx://offline/$profile/${song.id}/${mode.name}")))
        copying=song.title
        bytes=0
        runOperation {
            if(final.exists()) { notice="Уже в офлайне"; return@runOperation }
            try {
                MusicApi.download(song.id,mode) { input,codec ->
                    if(profile!=MusicApi.profile) throw MusicFailure("Аккаунт изменился")
                    writeCopy(input,"${song.artist} — ${song.title}",final,limit*MIB-used,profile)
                    notice="Сохранено в офлайне · $codec"
                }
            } catch(e:MusicFailure) { notice=e.reason }
              catch(_:OutOfSpace) { notice="Недостаточно места для загрузки" }
        }
    }

    private suspend fun writeCopy(input:InputStream,title:String,final:File,remaining:Long,owner:String?=null):Long {
        val temp=File(dir,final.name+".part")
        if(!temp.mkdirs()) throw IOException()
        try {
            if(owner!=null) File(temp,"owner").writeText(owner)
            File(temp,"title").writeText(title)
            val size=File(temp,"audio").outputStream().use { out ->
                copyLimited(input,out,remaining,{dir.usableSpace}) { bytes=it }
            }
            currentCoroutineContext().ensureActive()
            if(!temp.renameTo(final)) throw IOException()
            return size
        } finally {
            temp.deleteRecursively()
        }
    }

    fun cancel() { if(copying!=null) job?.cancel() }

    internal fun remove(entry: CopyEntry) {
        if (busy || entry !in entries) return
        runOperation {
            val folder=File(dir,entry.key)
            val trash=File(dir,entry.key+".part")
            check(folder.renameTo(trash))
            check(trash.deleteRecursively())
        }
    }
}
