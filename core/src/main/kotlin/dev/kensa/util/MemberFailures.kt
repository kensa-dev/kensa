package dev.kensa.util

internal object MemberFailures {

    private val listener = ThreadLocal<(member: String, cause: Throwable) -> Unit>()

    fun <T> reportTo(onFailure: (member: String, cause: Throwable) -> Unit, block: () -> T): T {
        val previous = listener.get()
        listener.set(onFailure)
        try {
            return block()
        } finally {
            if (previous == null) listener.remove() else listener.set(previous)
        }
    }

    fun report(member: String, thrown: Throwable) {
        listener.get()?.invoke(member, thrown)
    }
}
