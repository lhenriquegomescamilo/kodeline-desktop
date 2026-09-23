package io.kodeline.app

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists

// ~/.kodeline. The first start after the rename from Performance Tracker moves the old
// ~/.performance-tracker there and its perf.db to kodeline.db, so no data is left behind.
object DataDirectory {
    const val DATABASE = "kodeline.db"

    fun resolve(home: Path = Path(System.getProperty("user.home"))): Path {
        val dir = home.resolve(".kodeline")
        val legacy = home.resolve(".performance-tracker")
        if (!dir.exists() && legacy.exists()) {
            Files.move(legacy, dir)
            dir.resolve("perf.db").takeIf { it.exists() }?.let { Files.move(it, dir.resolve(DATABASE)) }
        }
        return dir
    }
}
