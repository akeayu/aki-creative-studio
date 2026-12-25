package com.aki.creative.ucd

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class InvalidProjectDocument(val report: ValidationReport) : IllegalArgumentException(
    report.issues.joinToString(prefix = "Project validation failed: ") { "${it.code}@${it.path}" }
)

object ProjectCodec {
    private val json = Json {
        encodeDefaults = true
        explicitNulls = false
        prettyPrint = false
        ignoreUnknownKeys = false
        isLenient = false
    }

    fun encode(project: ProjectDocument): String {
        val report = DocumentValidator.validate(project)
        if (!report.isValid) throw InvalidProjectDocument(report)
        return json.encodeToString(ProjectDocument.serializer(), project)
    }

    fun decode(payload: String): ProjectDocument {
        val project = try {
            json.decodeFromString(ProjectDocument.serializer(), payload)
        } catch (error: SerializationException) {
            throw IllegalArgumentException("Malformed or incompatible UCD JSON", error)
        }
        val report = DocumentValidator.validate(project)
        if (!report.isValid) throw InvalidProjectDocument(report)
        return project
    }
}
