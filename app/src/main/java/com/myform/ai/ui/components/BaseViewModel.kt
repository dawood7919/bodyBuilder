package com.myform.ai.ui.components

import com.myform.ai.domain.i18n.tr
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Shared plumbing: one-shot user messages and failure-safe launches. */
abstract class BaseViewModel : ViewModel() {
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun say(text: String) { _message.value = text }
    fun consumeMessage() { _message.value = null }

    /** Runs [block]; any exception becomes a readable message instead of a crash. */
    protected fun launchSafe(showBusy: Boolean = false, block: suspend CoroutineScope.() -> Unit): Job = viewModelScope.launch {
        if (showBusy) _busy.value = true
        try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _message.value = e.message ?: tr("Something went wrong", "حدث خطأ ما")
        } finally {
            if (showBusy) _busy.value = false
        }
    }

    protected fun <T> Flow<T>.state(initial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}

/** Shows the view model's pending message in [host] and clears it. */
@Composable
fun MessageEffect(vm: BaseViewModel, host: SnackbarHostState) {
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) {
        msg?.let { host.showSnackbar(it); vm.consumeMessage() }
    }
}
