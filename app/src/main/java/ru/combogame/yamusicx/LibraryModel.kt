package ru.combogame.yamusicx

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.combogame.yamusicx.data.yandex.*
import ru.combogame.yamusicx.playback.LocalPlayer

const val PERSONAL = "user:onyourwave"
val stations = linkedMapOf(PERSONAL to "Моя волна","mood:energetic" to "Энергично","mood:calm" to "Спокойно",
    "mood:sad" to "Грустно","mood:happy" to "Весело","activity:driving" to "За рулём",
    "activity:workout" to "Тренировка","activity:study-background" to "Учёба","activity:fall-asleep" to "Перед сном",
    "genre:pop" to "Поп","genre:rap" to "Хип-хоп","genre:rock" to "Рок","genre:electronics" to "Электроника")

suspend fun <T> fetch(action: () -> T): T = withContext(Dispatchers.IO) { action() }
fun Exception.hint(): String = when (this) {
    is CancellationException -> throw this
    is MusicFailure -> reason
    is java.io.IOException -> "Проверьте подключение и повторите"
    else -> "Не удалось загрузить музыку"
}

class LibraryModel : ViewModel() {
    var uid by mutableStateOf<String?>(null)
        private set
    internal val detail=mutableStateOf<Section?>(null)
    internal val artistParents=ArrayDeque<Section>()
    internal val settings=mutableStateOf("")
    internal val query=mutableStateOf("")
    var releases by mutableStateOf(emptyList<Section>())
    var loadingReleases by mutableStateOf(false)
        private set
    var loadingLists by mutableStateOf(false)
        private set
    var chart by mutableStateOf(emptyList<Song>())
    var likes by mutableStateOf(emptyList<Song>())
    var likedIds by mutableStateOf(emptyList<String>())
    internal var followedArtists by mutableStateOf<Set<String>?>(null)
        private set
    internal var pendingFollows by mutableStateOf(emptySet<String>())
        private set
    private var readingArtists = false
    var playlists by mutableStateOf(emptyList<Section>())
    var chartError by mutableStateOf<String?>(null)
    var likesError by mutableStateOf<String?>(null)
    var listsError by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)
    var mix by mutableStateOf(PERSONAL)
    var mixesOpen by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var waveBusy by mutableStateOf(false)
    var history by mutableStateOf(emptyList<Song>())
    private var loaded by mutableIntStateOf(0)
    private var mixJob: Job? = null
    private val pending = mutableSetOf<String>()
    private val likesLock = Mutex()
    var ready by mutableStateOf(false)
        private set
    internal var preview by mutableStateOf<TransferPlan?>(null)
    internal var report by mutableStateOf<TransferReport?>(null)
    internal var transferred by mutableIntStateOf(0)
    internal var transferring by mutableStateOf(false)
    internal var stopTransfer by mutableStateOf(false)

    internal fun confirmTransfer() {
        val account=uid ?: return
        val plan=preview ?: return
        if (!ready || transferring || plan.songs.isEmpty()) return
        val epoch=generation
        transferring=true
        stopTransfer=false
        transferred=0
        viewModelScope.launch {
            try {
                likesLock.withLock {
                    val current=fetch { MusicApi.likedIds(account) }
                    report=addMissing(plan,current,{ stopTransfer },{ transferred=it }) { song ->
                        fetch { MusicApi.like(account,song.id,true) }
                        if(song.id !in likedIds) {
                            likedIds=listOf(song.id)+likedIds
                            likes=listOf(song)+likes
                            loaded++
                        }
                    }
                }
            } catch (e:Exception) { message=e.hint() }
            finally {
                if(epoch==generation) {
                    preview=null
                    transferring=false
                    if(report!=null) loadLikes()
                }
            }
        }
    }
    private var generation=0L
    private var waveRequest=0L
    var starting by mutableStateOf<String?>(null)
        private set
    var failedWave by mutableStateOf<Pair<String,String>?>(null)
        private set
    var mixName by mutableStateOf("Моя волна")

    fun connect(account: String?) {
        generation++
        detail.value=null
        artistParents.clear()
        settings.value=""
        query.value=""
        preview=null
        report=null
        transferring=false
        cancelMix()
        ready=false
        loaded=0
        mixesOpen=false
        mixName="Моя волна"
        message=null
        viewModelScope.coroutineContext.cancelChildren()
        MusicApi.selectAccount(account)
        uid = account
        history = emptyList()
        likes = emptyList()
        playlists = emptyList()
        likedIds = emptyList()
        followedArtists = null
        pendingFollows = emptySet()
        readingArtists = false
        pending.clear()
        releases = emptyList()
        loadingReleases = account != null
        loadingLists = false
        chart = emptyList()
        mix = PERSONAL
        waveBusy = false
        loading = false
        chartError = null
        likesError = null
        listsError = null
        if (account == null) return
        refresh()
        loadLikes()
        loadLists()
        val epoch = generation
        viewModelScope.launch {
            try { releases=fetch { MusicApi.releases() } }
            catch(e: Exception) { if(e is CancellationException) throw e }
            finally { if (epoch == generation) loadingReleases = false }
        }
    }

    fun refresh() {
        chartError = null
        viewModelScope.launch {
            try {
                chart = fetch { MusicApi.chart() }
                if(chart.isEmpty()) chartError="Чарт пока пуст"
            } catch (e: Exception) { chartError = e.hint() }
        }
    }

    fun loadLikes(more: Boolean = false) {
        val account = uid ?: return
        if (loading) return
        loading = true
        val epoch=generation
        likesError = null
        viewModelScope.launch {
            try {
                likesLock.withLock {
                    val ids=if(more && ready) likedIds else fetch { MusicApi.likedIds(account).distinct() }
                    val start=if(more && ready) loaded else 0
                    val next=ids.drop(start).take(100)
                    val page=fetch { MusicApi.tracks(next) }
                    likedIds=ids
                    likes=if(start>0) (likes+page).distinctBy { it.id } else page
                    loaded=start+next.size
                    ready=true
                }
            } catch (e: Exception) { likesError = e.hint() }
            finally { if(epoch==generation) loading = false }
        }
    }

    val moreLikes get() = loaded < likedIds.size

    internal fun loadFollowedArtists() {
        val account = uid ?: return
        if (readingArtists || followedArtists != null) return
        val epoch = generation
        readingArtists = true
        viewModelScope.launch {
            try { followedArtists = fetch { MusicApi.followedArtists(account) } }
            catch (e: Exception) {
                // This account may have read access to the catalog only.
                if (e is CancellationException) throw e
            } finally { if (epoch == generation) readingArtists = false }
        }
    }

    internal fun toggleArtist(id: String) {
        val account = uid ?: return
        val following = followedArtists?.contains(id) ?: return
        if (id in pendingFollows) return
        val epoch = generation
        pendingFollows += id
        viewModelScope.launch {
            try {
                fetch { MusicApi.followArtist(account,id,!following) }
                val current = followedArtists ?: return@launch
                followedArtists = if (following) current - id else current + id
            } catch (e: Exception) { if (epoch == generation) message = e.hint() }
            finally { if (epoch == generation) pendingFollows -= id }
        }
    }

    fun loadLists() {
        val account = uid ?: return
        if (loadingLists) return
        val epoch = generation
        loadingLists = true
        listsError = null
        viewModelScope.launch {
            try { playlists = fetch { MusicApi.playlists(account) } } catch (e: Exception) { listsError = e.hint() }
            finally { if (epoch == generation) loadingLists = false }
        }
    }

    fun like(song: Song, onAdded: () -> Unit = {}) {
        val account = uid ?: run { message = "Войдите в Яндекс ID"; return }
        if (!pending.add(song.id)) return
        val epoch=generation
        viewModelScope.launch {
            try {
                likesLock.withLock {
                    if(!ready) { message="Сначала обновите библиотеку"; return@withLock }
                    val index=likedIds.indexOf(song.id)
                    val add=index<0
                    fetch { MusicApi.like(account,song.id,add) }
                    likedIds = if (add) listOf(song.id) + likedIds else likedIds - song.id
                    likes = if (add) listOf(song) + likes else likes.filterNot { it.id == song.id }
                    loaded += when { add -> 1; index<loaded -> -1; else -> 0 }
                    if(add) onAdded()
                    message = if (add) "Добавлено в «Мне нравится»" else "Удалено из «Мне нравится»"
                }
            } catch (e: Exception) { message = e.hint() }
            finally { if(epoch==generation) pending.remove(song.id) }
        }
    }

    fun cancelMix() {
        waveRequest++
        starting=null
        failedWave=null
        mixJob?.cancel()
        waveBusy=false
    }

    fun wave(local: LocalPlayer, key: String = mix, name: String = stations[key] ?: "Моя волна", restart: Boolean = false) {
        if (uid == null) { message = "Войдите в Яндекс ID для персональной волны"; return }
        val player = local.controller ?: run { message="Плеер ещё подключается. Попробуйте снова"; return }
        if(starting==key && waveBusy) return
        cancelMix()
        if (!restart && local.playback?.station == key && player.playbackState != androidx.media3.common.Player.STATE_ENDED) {
            local.playback?.toggle()
            waveBusy = false
            return
        }
        val wasPlaying = player.currentMediaItem?.mediaId
        val request=waveRequest
        starting=key
        mixJob = viewModelScope.launch {
            waveBusy = true
            try {
                val songs = withContext(Dispatchers.IO) { MusicApi.wave(key).distinctBy { it.id } }
                if (request!=waveRequest || player.currentMediaItem?.mediaId != wasPlaying) return@launch
                if (songs.isEmpty()) throw MusicFailure("Волна не вернула треки")
                mix=key
                mixName=name
                local.play(songs,0,name,key)
            } catch (e: Exception) {
                if(request==waveRequest) { message=e.hint(); failedWave=key to name }
            } finally {
                if(request==waveRequest) {
                    waveBusy=false
                    starting=null
                }
            }
        }
    }
}
