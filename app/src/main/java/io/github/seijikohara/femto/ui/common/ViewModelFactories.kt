package io.github.seijikohara.femto.ui.common

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras

/**
 * Return the [Application] that `viewModel()` passes in the creation extras.
 *
 * Every host is a `ComponentActivity`, whose default extras carry the key, so
 * a missing key is a programming error, as the platform's own
 * `AndroidViewModelFactory` treats it.
 */
internal fun CreationExtras.application(): Application =
    checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
        "CreationExtras must hold the application under APPLICATION_KEY"
    }
