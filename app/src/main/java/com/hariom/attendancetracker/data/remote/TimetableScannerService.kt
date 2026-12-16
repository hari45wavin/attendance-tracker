package com.hariom.attendancetracker.data.remote

/**
 * Raw image or PDF payload selected by the user for timetable extraction.
 */
data class TimetableFilePayload(
    val displayName: String,
    val mimeType: String,
    val bytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TimetableFilePayload) return false
        return displayName == other.displayName &&
            mimeType == other.mimeType &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = displayName.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

/**
 * Abstraction for extracting structured weekly timetable slots from a timetable file.
 */
interface TimetableScannerService {
    suspend fun extractTimetable(
        file: TimetableFilePayload,
        apiKey: String
    ): List<ExtractedClassSlot>
}
