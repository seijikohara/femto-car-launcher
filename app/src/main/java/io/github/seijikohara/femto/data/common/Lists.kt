package io.github.seijikohara.femto.data.common

/**
 * Return this list typed without nulls when it holds none, else null: all or nothing. A list with a silent gap would
 * let a reader skip an element it should have seen; an empty list holds no null and stays empty.
 */
internal fun <T : Any> List<T?>.allOrNull(): List<T>? = takeIf { null !in it }?.requireNoNulls()
