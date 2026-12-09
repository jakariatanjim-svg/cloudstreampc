package com.lagradost.cloudstream4

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock

/**
 * Two copies of the app would fight over the update folder and the same cache
 * files, so a second launch bows out while the first one holds the lock.
 */
object SingleInstance {
    private var lock: FileLock? = null

    @Suppress("unused")
    private var handle: RandomAccessFile? = null

    /** Returns false when another instance already runs. */
    fun acquire(): Boolean {
        val lockFile = File(AppPaths.dataDir, "app.lock")
        return runCatching {
            val file = RandomAccessFile(lockFile, "rw")
            val acquired = file.channel.tryLock()
            if (acquired == null) {
                file.close()
                false
            } else {
                handle = file
                lock = acquired
                true
            }
        }.getOrDefault(true) // An unwritable data folder is not worth refusing to start over.
    }
}
