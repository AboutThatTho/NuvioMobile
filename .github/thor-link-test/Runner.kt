// Runs every @Test in the classes named on the command line and fails the build on any failure.
fun main(args: Array<String>) {
    var failed = 0; var passed = 0
    for (name in args) {
        val cls = Class.forName(name)
        for (m in cls.declaredMethods.filter { it.isAnnotationPresent(kotlin.test.Test::class.java) }.sortedBy { it.name }) {
            val inst = cls.getDeclaredConstructor().newInstance()
            try { m.invoke(inst); passed++; println("  ok   ${m.name}") }
            catch (e: java.lang.reflect.InvocationTargetException) { failed++; println("  FAIL ${m.name}: ${e.targetException}") }
        }
    }
    println("$passed passed, $failed failed"); if (failed > 0) kotlin.system.exitProcess(1)
}
