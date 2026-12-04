package app.mountx.ui.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.mountx.data.model.UpdateInfo
import app.mountx.util.UpdateChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AboutViewModel @Inject constructor(
    private val updateChecker: UpdateChecker,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context
) : ViewModel() {

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    private val _updateInfo = MutableStateFlow<UpdateInfo?>(null)
    val updateInfo: StateFlow<UpdateInfo?> = _updateInfo.asStateFlow()

    private val _checkError = MutableStateFlow<String?>(null)
    val checkError: StateFlow<String?> = _checkError.asStateFlow()

    private val _isInstallingUpdate = MutableStateFlow(false)
    val isInstallingUpdate: StateFlow<Boolean> = _isInstallingUpdate.asStateFlow()

    private val _updateStatusText = MutableStateFlow<String?>(null)
    val updateStatusText: StateFlow<String?> = _updateStatusText.asStateFlow()

    fun checkForUpdate() {
        viewModelScope.launch {
            _isChecking.value = true
            _checkError.value = null
            val result = updateChecker.checkForUpdate(force = true)
            _isChecking.value = false
            if (result.isSuccess) {
                _updateInfo.value = result.getOrNull()
            } else {
                _checkError.value = result.exceptionOrNull()?.message ?: context.getString(app.mountx.R.string.update_check_failed)
            }
        }
    }

    fun installUpdate(info: UpdateInfo, onFallbackOpenBrowser: (String) -> Unit) {
        if (_isInstallingUpdate.value) return
        viewModelScope.launch {
            _isInstallingUpdate.value = true
            _checkError.value = null
            val res = updateChecker.downloadAndInstallUpdate(context, info) { status ->
                _updateStatusText.value = status
            }
            _isInstallingUpdate.value = false
            if (res.isSuccess) {
                _updateStatusText.value = context.getString(app.mountx.R.string.update_install_success, info.latestVersion)
            } else {
                val err = res.exceptionOrNull()?.message ?: "error"
                _checkError.value = context.getString(app.mountx.R.string.update_install_failed_fallback, err)
                _updateStatusText.value = null
                onFallbackOpenBrowser(info.downloadUrl)
            }
        }
    }
}
