package furinar.nucleo

private const val ESMAECER_MS = 30_000L

/** Volume perto da hora de dormir: cheio até os últimos 30 s, e daí até zero. */
fun fatorDoSono(restanteMs: Long): Float =
    (restanteMs.toFloat() / ESMAECER_MS).coerceIn(0f, 1f)
