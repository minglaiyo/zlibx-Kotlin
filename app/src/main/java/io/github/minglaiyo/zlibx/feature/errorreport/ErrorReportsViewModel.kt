package io.github.minglaiyo.zlibx.feature.errorreport

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReport
import io.github.minglaiyo.zlibx.core.errorreport.ErrorReporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class ErrorReportsViewModel @Inject constructor(
    private val errorReporter: ErrorReporter,
) : ViewModel() {

    private val _reports = MutableStateFlow<List<ErrorReport>>(emptyList())
    val reports: StateFlow<List<ErrorReport>> = _reports.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _reports.value = errorReporter.listReports()
    }

    fun delete(id: String) {
        errorReporter.deleteReport(id)
        refresh()
    }

    fun clear() {
        errorReporter.clearReports()
        refresh()
    }
}
