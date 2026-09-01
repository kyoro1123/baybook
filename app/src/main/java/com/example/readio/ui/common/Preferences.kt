package com.example.readio.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/**
 * A preference write, fired and not waited on.
 *
 * Every setting in the app is stored the same way and none of them has anything to
 * report: the screen is already rendering the value from the stored flow, so it updates
 * when the write lands and there is no success to announce or failure to recover from.
 *
 * Not called `edit`, which is what DataStore calls the operation one layer down — two
 * meanings for one word across two adjacent layers is how a codebase starts needing a
 * glossary.
 */
fun ViewModel.persist(write: suspend () -> Unit) {
    viewModelScope.launch { write() }
}
