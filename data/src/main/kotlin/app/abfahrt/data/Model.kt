package app.abfahrt.data

enum class Mode { SUBURBAN, SUBWAY, TRAM, BUS }

/** [replacement] marks a bus that stands in for the rail line of the same name. */
data class Line(val id: Int, val name: String, val mode: Mode, val color: Int, val textColor: Int, val sort: Int, val replacement: Boolean)

data class Station(val id: Int, val name: String, val norm: String, val lat: Double, val lon: Double, val modes: Int, val lineCount: Int, val apiIds: List<String>) {
    fun serves(mode: Mode) = modes and (1 shl mode.ordinal) != 0
}

/** A place at a station where vehicles stop. [index] is unique within the station. */
data class Platform(val index: Int, val gtfsId: String, val name: String)

/**
 * One side of a line at one station, named after its most common terminus from there.
 * [termini] holds the normalised names of every terminus on this side, so short workings match too.
 */
data class LineDirection(val id: Int, val side: Int, val line: Line, val terminus: String, val terminusNorm: String, val termini: Set<String>)

/** Everything static about one station that the UI and the real-time matcher need. */
class StationDetail(val station: Station, val directions: List<LineDirection>, val platforms: List<Platform>) {
    val byDirection: Map<Int, LineDirection> = directions.associateBy { it.id }
}

/**
 * A departure from the timetable. Times are epoch seconds.
 * [key] is stable across queries: the same trip at the same station always gets the same key.
 */
data class ScheduledDeparture(val key: Long, val direction: LineDirection, val time: Long, val terminus: String, val terminusNorm: String, val platform: Platform)

data class NearbyStation(val station: Station, val distance: Int)

data class FeedInfo(val version: String, val validFrom: java.time.LocalDate, val validTo: java.time.LocalDate, val license: String, val attribution: String, val buildDate: String) {
    fun expiresSoon(today: java.time.LocalDate): Boolean = !today.isBefore(validTo.minusDays(7))
}
