package ru.combogame.yamusicx

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import ru.combogame.yamusicx.data.yandex.Song
import ru.combogame.yamusicx.ui.theme.visibleTabs

class Stage11Test {
    @Test fun preferredStartIsUsedOnceAndRestoredTabWins() {
        val saved=androidx.lifecycle.SavedStateHandle()
        val model=DemoModel(saved)
        model.startAt(3)
        assertEquals(3,model.tab.value)
        model.switchTab(4)
        model.startAt(1)
        assertEquals(4,model.tab.value)
        val restored=DemoModel(saved)
        restored.startAt(1)
        assertEquals(4,restored.tab.value)
    }

    @Test fun tabsRecoverProfileAndKeepOrder() {
        assertEquals(listOf(4),visibleTabs(""))
        assertEquals(listOf(3,4,0),visibleTabs("3,4,3,x,-1,0,9"))
    }

    private val songs=listOf("1","1","2","3","4","5").map { Song(it,it,"Автор") }

    @Test fun previewAndPartialFailure() = runBlocking {
        val plan=planTransfer(songs,listOf("2"))
        assertEquals(1,plan.repeats)
        assertEquals(1,plan.liked)
        val sent=mutableListOf<String>()
        val report=addMissing(plan,listOf("3"),{false},{}) {
            sent+=it.id
            if(it.id=="4") error("failed")
        }
        assertEquals(listOf("1","4","5"),sent)
        assertEquals(TransferReport(2,1,listOf(songs[4]),0),report)
    }

    @Test fun stopTransferBetweenRequests() = runBlocking {
        var done=0
        val report=addMissing(planTransfer(songs,emptyList()),emptyList(),{done>0},{ done=it }) {}
        assertEquals(4,report.remaining)
        assertEquals(1,report.added)
    }

    @Test fun importHonorsDiskAndQuota() = runBlocking {
        val data=ByteArray(70000) { it.toByte() }
        suspend fun run(quota:Long,free:Long):Throwable? {
            val out=ByteArrayOutputStream()
            return runCatching {
                copyLimited(data.inputStream(),out,quota,{free}) {}
                assertArrayEquals(data,out.toByteArray())
            }.exceptionOrNull()
        }
        assertNull(run(70000,16*MIB))
        assertTrue((run(69999,16*MIB) as OutOfSpace).quota)
        assertFalse((run(70000,8*MIB) as OutOfSpace).quota)
    }

    @Test fun cancellationStopsCopy() = runBlocking {
        val out=ByteArrayOutputStream()
        val job=launch {
            copyLimited(ByteArray(2*1024*1024).inputStream(),out,4*MIB,{32*MIB}) { cancel() }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(MIB,out.size().toLong())
    }
}
