package com.hariom.attendancetracker.data.local

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM verification that exported Room schema `1.json` and `2.json` match the v1 -> v2 upgrade
 * and [AttendanceDatabase.MIGRATION_1_2] target version.
 */
class AttendanceSchemaMigrationVerificationTest {

    private fun resolveSchemaFile(version: Int): File {
        val relative = "schemas/com.hariom.attendancetracker.data.local.AttendanceDatabase/$version.json"
        val candidates = listOf(
            File(relative),
            File("app/$relative")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate schema file $relative from ${File(".").absolutePath}")
    }

    @Test
    fun exportedSchemas_v1AndV2_containExpectedColumnsAndDefaults() {
        val json = Json { ignoreUnknownKeys = true }
        val v1Root = json.parseToJsonElement(resolveSchemaFile(1).readText()).jsonObject["database"]!!.jsonObject
        val v2Root = json.parseToJsonElement(resolveSchemaFile(2).readText()).jsonObject["database"]!!.jsonObject

        assertEquals(1, v1Root["version"]!!.jsonPrimitive.int)
        assertEquals(2, v2Root["version"]!!.jsonPrimitive.int)
        assertEquals(1, AttendanceDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, AttendanceDatabase.MIGRATION_1_2.endVersion)

        val v2Entities = v2Root["entities"]!!.jsonArray.associateBy {
            it.jsonObject["tableName"]!!.jsonPrimitive.content
        }

        val subjectFields = v2Entities["subjects"]!!.jsonObject["fields"]!!.jsonArray.associateBy {
            it.jsonObject["columnName"]!!.jsonPrimitive.content
        }
        listOf("initialAttended", "initialTotal", "initialCancelled").forEach { col ->
            val field = subjectFields[col]!!.jsonObject
            assertEquals("INTEGER", field["affinity"]!!.jsonPrimitive.content)
            assertTrue(field["notNull"]!!.jsonPrimitive.boolean)
            assertEquals("0", field["defaultValue"]!!.jsonPrimitive.content)
        }

        val logFields = v2Entities["attendance_logs"]!!.jsonObject["fields"]!!.jsonArray.associateBy {
            it.jsonObject["columnName"]!!.jsonPrimitive.content
        }
        val isExtraField = logFields["isExtra"]!!.jsonObject
        assertEquals("INTEGER", isExtraField["affinity"]!!.jsonPrimitive.content)
        assertTrue(isExtraField["notNull"]!!.jsonPrimitive.boolean)
        assertEquals("0", isExtraField["defaultValue"]!!.jsonPrimitive.content)

        val slotIdField = logFields["scheduleSlotId"]!!.jsonObject
        assertEquals("INTEGER", slotIdField["affinity"]!!.jsonPrimitive.content)
        assertFalse(slotIdField["notNull"]?.jsonPrimitive?.boolean ?: false)
        assertNull(slotIdField["defaultValue"]?.jsonPrimitive?.contentOrNull)
    }
}
