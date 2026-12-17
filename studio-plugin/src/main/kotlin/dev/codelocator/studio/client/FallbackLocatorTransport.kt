package dev.codelocator.studio.client

class FallbackLocatorTransport(
    private val primary: LocatorTransport,
    private val switchToFallback: () -> Boolean,
    private val fallback: LocatorTransport,
) : LocatorTransport {
    private var fallbackEnabled = false

    override fun hitTest(x: Int, y: Int): String = request { hitTest(x, y) }

    override fun snapshot(): String? = request { snapshot() }

    private fun <T> request(call: LocatorTransport.() -> T): T {
        if (fallbackEnabled) {
            return fallback.call()
        }
        return runCatching {
            primary.call()
        }.getOrElse { primaryError ->
            if (!switchToFallback()) {
                throw primaryError
            }
            fallbackEnabled = true
            fallback.call()
        }
    }
}
