package com.aki.creative.ucd

import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransactionalProjectStoreTest {
    private fun project(title: String = "Project"): ProjectDocument {
        val sequenceId = EntityId.new()
        return ProjectDocument(id = EntityId.new(), title = title, defaultSequenceId = sequenceId,
            sequences = listOf(SequenceDocument(sequenceId, "Main", RationalTime(30, 1),
                RationalTime(30, 1), 1280, 720)))
    }

    @Test fun commitPublishesSnapshotAndIncrementsRevision() {
        val store = TransactionalProjectStore(Files.createTempDirectory("aki-store"))
        val saved = store.commit(project(), 0)
        assertEquals(1L, saved.revision)
        assertEquals(saved, store.load())
        assertEquals(1L, store.currentRevision())
    }

    @Test fun staleRevisionIsRejectedWithoutOverwritingNewerProject() {
        val store = TransactionalProjectStore(Files.createTempDirectory("aki-conflict"))
        val first = store.commit(project("first"), 0)
        assertFailsWith<RevisionConflictException> { store.commit(project("stale"), 0) }
        assertEquals(first, store.load())
    }

    @Test fun interruptedCommitBeforeHeadPublicationKeepsPreviousRevision() {
        val dir = Files.createTempDirectory("aki-interrupt")
        val first = TransactionalProjectStore(dir).commit(project("committed"), 0)
        val crashing = TransactionalProjectStore(dir) { stage ->
            if (stage == TransactionalProjectStore.CommitStage.SNAPSHOT_PUBLISHED_BEFORE_HEAD) error("simulated interruption")
        }
        assertFailsWith<IllegalStateException> { crashing.commit(project("uncommitted"), first.revision) }
        val store = TransactionalProjectStore(dir)
        assertEquals(first, store.recover().snapshot)
        assertEquals(first.revision, store.currentRevision())
    }

    @Test fun corruptHeadRecoversNewestValidSnapshotAndReportsFallback() {
        val dir = Files.createTempDirectory("aki-corrupt-head")
        val saved = TransactionalProjectStore(dir).commit(project("recover me"), 0)
        Files.writeString(dir.resolve("HEAD"), "broken")
        val recovered = TransactionalProjectStore(dir).recover()
        assertTrue(recovered.recoveredFromBackup)
        assertNotNull(recovered.warning)
        assertEquals(saved, recovered.snapshot)
    }

    @Test fun autosaveDebouncesAndFlushesLatestState() {
        val store = TransactionalProjectStore(Files.createTempDirectory("aki-autosave"))
        AutosaveCoordinator(store, 60_000).use { autosave ->
            val superseded = autosave.requestSave(project("older"))
            val latest = autosave.requestSave(project("latest"))
            assertTrue(superseded.isCompletedExceptionally)
            assertEquals(1L, autosave.flush())
            assertEquals(1L, latest.get(1, TimeUnit.SECONDS))
            assertEquals("latest", store.load()?.project?.title)
        }
    }

    @Test fun missingStoreRecoversAsEmptyWithWarning() {
        val result = TransactionalProjectStore(Files.createTempDirectory("aki-empty")).recover()
        assertNull(result.snapshot)
        assertTrue(result.recoveredFromBackup)
        assertNotNull(result.warning)
    }
}
