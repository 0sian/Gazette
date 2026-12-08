package dev.osianj.gazette

object TestResources {
    fun text(path: String): String =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream(path)) { "missing fixture $path" }
            .bufferedReader().use { it.readText() }

    fun stream(path: String) =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream(path)) { "missing fixture $path" }
}
