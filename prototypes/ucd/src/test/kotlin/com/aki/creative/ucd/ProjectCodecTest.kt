package com.aki.creative.ucd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProjectCodecTest {
    private fun fixture(): ProjectDocument {
        val assetId = EntityId.new()
        val sequenceId = EntityId.new()
        val trackId = EntityId.new()
        return ProjectDocument(
            id = EntityId.new(),
            title = "Prototype cut",
            defaultSequenceId = sequenceId,
            assets = listOf(Asset(assetId, "project://assets/shot.mp4", MediaKind.VIDEO)),
            sequences = listOf(SequenceDocument(
                id = sequenceId, name = "Main", frameRate = RationalTime(30000, 1001),
                timebase = RationalTime(30000, 1), width = 1920, height = 1080,
                tracks = listOf(Track(trackId, TrackKind.VIDEO, 0, clips = listOf(
                    Clip(EntityId.new(), assetId, 0, 0, 90000)
                )))
            ))
        )
    }

    @Test fun roundTripPreservesDocumentAndIsDeterministic() {
        val project = fixture()
        val encoded = ProjectCodec.encode(project)
        assertEquals(project, ProjectCodec.decode(encoded))
        assertEquals(encoded, ProjectCodec.encode(ProjectCodec.decode(encoded)))
    }
    @Test fun rationalFactoryReducesValues() {
        assertEquals(RationalTime(30000, 1001), RationalTime.of(60000, 2002))
    }
    @Test fun duplicateIdsAreRejected() {
        val project = fixture()
        val duplicate = project.copy(assets = project.assets + project.assets.first())
        val report = DocumentValidator.validate(duplicate)
        assertFalse(report.isValid)
        assertTrue(report.issues.any { it.code == "ID_DUPLICATE" })
        assertFailsWith<InvalidProjectDocument> { ProjectCodec.encode(duplicate) }
    }
    @Test fun missingAssetReferenceIsRejected() {
        val project = fixture()
        val sequence = project.sequences.single()
        val track = sequence.tracks.single()
        val badClip = track.clips.single().copy(assetId = EntityId.new())
        val bad = project.copy(sequences = listOf(sequence.copy(tracks = listOf(track.copy(clips = listOf(badClip))))))
        assertTrue(DocumentValidator.validate(bad).issues.any { it.code == "ASSET_REFERENCE_MISSING" })
    }
    @Test fun unsupportedSchemaIsRejected() {
        val payload = ProjectCodec.encode(fixture()).replace("\"schemaVersion\":1", "\"schemaVersion\":99")
        assertFailsWith<InvalidProjectDocument> { ProjectCodec.decode(payload) }
    }
    @Test fun unknownFieldsAreNotSilentlyDiscarded() {
        val payload = ProjectCodec.encode(fixture()).dropLast(1) + ",\"unexpected\":true}"
        assertFailsWith<IllegalArgumentException> { ProjectCodec.decode(payload) }
    }
}
