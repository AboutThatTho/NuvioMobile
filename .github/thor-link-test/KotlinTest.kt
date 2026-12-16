// A stand-in for kotlin.test, so the Thor Link tests compile without the app's test dependencies.
package kotlin.test
annotation class Test
fun assertEquals(expected: Any?, actual: Any?, message: String? = null) { if (expected != actual) throw AssertionError("${message ?: ""} expected <$expected> but was <$actual>") }
fun assertTrue(actual: Boolean, message: String? = null) { if (!actual) throw AssertionError(message ?: "expected true") }
fun assertFalse(actual: Boolean, message: String? = null) { if (actual) throw AssertionError(message ?: "expected false") }
fun assertNull(actual: Any?, message: String? = null) { if (actual != null) throw AssertionError("${message ?: ""} expected null but was <$actual>") }
fun <T : Any> assertNotNull(actual: T?, message: String? = null): T = actual ?: throw AssertionError(message ?: "expected not null")
