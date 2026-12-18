package com.zephyrgraphic.musenexus.ui.proxy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zephyrgraphic.musenexus.data.local.ProxyPoolEntity
import com.zephyrgraphic.musenexus.data.repository.ProxyPoolRepository
import com.zephyrgraphic.musenexus.proxy.PoolTestReport
import com.zephyrgraphic.musenexus.proxy.ProxyTestResult
import com.zephyrgraphic.musenexus.proxy.ProxyTester
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for Router Proxy Pool & Dynamic IP Rotation Manager (v3.0).
 */
@HiltViewModel
class ProxyPoolViewModel @Inject constructor(
    private val repository: ProxyPoolRepository,
    private val tester: ProxyTester
) : ViewModel() {

    val pools: StateFlow<List<ProxyPoolEntity>> = repository.observePools()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _testingPoolId = MutableStateFlow<String?>(null)
    val testingPoolId: StateFlow<String?> = _testingPoolId.asStateFlow()

    private val _lastReport = MutableStateFlow<PoolTestReport?>(null)
    val lastReport: StateFlow<PoolTestReport?> = _lastReport.asStateFlow()

    private val _singleTestResult = MutableStateFlow<ProxyTestResult?>(null)
    val singleTestResult: StateFlow<ProxyTestResult?> = _singleTestResult.asStateFlow()

    private val _isTestingSingle = MutableStateFlow(false)
    val isTestingSingle: StateFlow<Boolean> = _isTestingSingle.asStateFlow()

    fun savePool(id: String? = null, name: String, nodesText: String, dynamicRotation: Boolean) {
        if (name.isBlank() || nodesText.isBlank()) return
        viewModelScope.launch {
            repository.savePool(id, name, nodesText, dynamicRotation)
        }
    }

    fun deletePool(id: String) {
        viewModelScope.launch {
            repository.deletePool(id)
        }
    }

    fun testPool(pool: ProxyPoolEntity) {
        if (_testingPoolId.value != null) return
        viewModelScope.launch {
            _testingPoolId.value = pool.id
            try {
                val report = tester.testPool(pool)
                _lastReport.value = report
                repository.updateTestSummary(pool.id, report.summary)
            } finally {
                _testingPoolId.value = null
            }
        }
    }

    fun testSingleProxy(rawUrl: String) {
        if (_isTestingSingle.value) return
        viewModelScope.launch {
            _isTestingSingle.value = true
            try {
                _singleTestResult.value = tester.testSingleUrl(rawUrl)
            } finally {
                _isTestingSingle.value = false
            }
        }
    }

    fun clearReports() {
        _lastReport.value = null
        _singleTestResult.value = null
    }
}
