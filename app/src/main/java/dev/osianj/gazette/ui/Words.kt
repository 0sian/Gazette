package dev.osianj.gazette.ui

/** "story" for one, "stories" for any other count. */
fun plural(n: Int, word: String, plural: String = word + "s") = if (n == 1) word else plural
