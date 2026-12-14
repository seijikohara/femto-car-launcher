package io.github.seijikohara.femto.i18n

import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * JUnit category of the translation lock's writer. The regular unit-test tasks exclude it and only
 * `updateTranslationLock` includes it (both wired in app/build.gradle.kts), so `./gradlew test` never rewrites the lock.
 */
internal interface TranslationLockRefresh

/**
 * Rewrite the translation lock from the current English text. It runs as a test so that the lock is written by the
 * same code [TranslationLockTest] checks it with; run it through [UPDATE_TRANSLATION_LOCK_TASK] once every language
 * folder carries the new text.
 */
@Category(TranslationLockRefresh::class)
class TranslationLockWriter {
    @Test
    fun write_the_lock_from_the_current_english_text() =
        TranslationLockFile
            .apply { parentFile?.mkdirs() }
            .writeText(translationLockText(currentTranslationLock()))
}
