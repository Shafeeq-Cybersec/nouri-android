package app.nouri

/** One budget shared by ZIP export and import, including journal.json. */
internal class BackupLimits {
    private var entries = 0
    private var total = 0L

    fun checkNext(bytes: Long) {
        checkEntry(bytes)
        if (entries >= ENTRY_COUNT) throw UserIssue("Backup exceeds 10,000 files. Review photo storage.")
        if (bytes > TOTAL_BYTES - total)
            throw UserIssue("Backup exceeds 512 MiB before compression. Review photo storage.")
    }

    fun add(bytes: Long) {
        checkNext(bytes)
        entries++
        total += bytes
    }

    companion object {
        const val ENTRY_BYTES = 24L * 1024 * 1024
        const val TOTAL_BYTES = 512L * 1024 * 1024
        const val ENTRY_COUNT = 10_000

        fun checkEntry(bytes: Long) {
            if (bytes !in 0L..ENTRY_BYTES)
                throw UserIssue("The diary or a photo exceeds the 24 MiB backup file limit.")
        }
    }
}
