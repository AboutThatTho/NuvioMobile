// Runs every @Test in the compiled test classes (classes named on the command line, or every *Test class
// in the folder given with --dir) and fails the build on any failure.
fun main(args: Array<String>) {
    val names = if (args.firstOrNull() == "--dir") {
        val dir = java.io.File(args[1])
        dir.walk().filter { it.isFile && it.name.endsWith("Test.class") && '$' !in it.name }
            .map { it.relativeTo(dir).path.removeSuffix(".class").replace(java.io.File.separatorChar, '.') }.sorted().toList()
    } else args.toList()
    var failed = 0
    var passed = 0
    for (name in names) {
        val cls = Class.forName(name)
        if (cls.isAnnotation || cls.isInterface) continue
        println(name)
        for (m in cls.declaredMethods.filter { it.isAnnotationPresent(kotlin.test.Test::class.java) }.sortedBy { it.name }) {
            val inst = cls.getDeclaredConstructor().newInstance()
            try { m.invoke(inst); passed++; println("  ok   ${m.name}") }
            catch (e: java.lang.reflect.InvocationTargetException) { failed++; println("  FAIL ${m.name}: ${e.targetException}") }
        }
    }
    println("$passed passed, $failed failed")
    if (failed > 0 || passed == 0) kotlin.system.exitProcess(1)
}
