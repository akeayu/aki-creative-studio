package com.aki.creative.ucd

data class ValidationIssue(val code: String, val path: String, val message: String)
data class ValidationReport(val issues: List<ValidationIssue>) {
    val isValid: Boolean get() = issues.isEmpty()
}

object DocumentValidator {
    fun validate(project: ProjectDocument): ValidationReport {
        val issues = mutableListOf<ValidationIssue>()
        fun issue(code: String, path: String, message: String) { issues += ValidationIssue(code, path, message) }
        if (project.schemaVersion != 1) issue("SCHEMA_UNSUPPORTED", "schemaVersion", "Only schema version 1 is supported")
        if (project.title.isBlank()) issue("TITLE_EMPTY", "title", "Project title must not be blank")
        val ids = mutableSetOf<EntityId>()
        fun register(id: EntityId, path: String) {
            if (!ids.add(id)) issue("ID_DUPLICATE", path, "Entity ID is not unique within the project")
        }
        register(project.id, "id")
        project.assets.forEachIndexed { i, asset ->
            val path = "assets[$i]"
            register(asset.id, "$path.id")
            if (asset.uri.isBlank()) issue("ASSET_URI_EMPTY", "$path.uri", "Asset URI must not be blank")
            if (asset.sha256 != null && !asset.sha256.matches(Regex("[a-fA-F0-9]{64}")))
                issue("ASSET_CHECKSUM_INVALID", "$path.sha256", "SHA-256 must contain 64 hexadecimal characters")
        }
        val assetIds = project.assets.map { it.id }.toSet()
        val sequenceIds = project.sequences.map { it.id }.toSet()
        if (project.defaultSequenceId !in sequenceIds)
            issue("DEFAULT_SEQUENCE_MISSING", "defaultSequenceId", "Default sequence does not exist")
        project.sequences.forEachIndexed { si, sequence ->
            val sp = "sequences[$si]"
            register(sequence.id, "$sp.id")
            if (sequence.name.isBlank()) issue("SEQUENCE_NAME_EMPTY", "$sp.name", "Sequence name must not be blank")
            if (sequence.width <= 0 || sequence.height <= 0)
                issue("DIMENSIONS_INVALID", sp, "Sequence dimensions must be positive")
            sequence.tracks.forEachIndexed { ti, track ->
                val tp = "$sp.tracks[$ti]"
                register(track.id, "$tp.id")
                if (track.order < 0) issue("TRACK_ORDER_INVALID", "$tp.order", "Track order must be non-negative")
                track.clips.forEachIndexed { ci, clip ->
                    val cp = "$tp.clips[$ci]"
                    register(clip.id, "$cp.id")
                    if (clip.assetId !in assetIds) issue("ASSET_REFERENCE_MISSING", "$cp.assetId", "Clip references an unknown asset")
                    if (clip.timelineStartTicks < 0) issue("TIMELINE_START_NEGATIVE", "$cp.timelineStartTicks", "Timeline start must be non-negative")
                    if (clip.sourceInTicks < 0 || clip.sourceOutTicks <= clip.sourceInTicks)
                        issue("SOURCE_RANGE_INVALID", cp, "Source range must be non-negative and have positive duration")
                }
            }
        }
        return ValidationReport(issues)
    }
}
