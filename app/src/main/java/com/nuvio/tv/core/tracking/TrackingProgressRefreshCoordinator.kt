package com.nuvio.tv.core.tracking

import androidx.lifecycle.Lifecycle
import com.nuvio.tv.core.network.SourceNetworkRecovery
import com.nuvio.tv.core.profile.ProfileManager
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

data class TrackingProgressRefreshFailure(
    val providerId: TrackingProviderId,
    val cause: Throwable
)

@Singleton
class TrackingProgressRefreshCoordinator @Inject constructor(
    private val providers: TrackingProgressProviderRegistry
) {
    private val networkObserverStarted = AtomicBoolean(false)

    fun onForegroundResume(
        scope: CoroutineScope,
        lifecycle: Lifecycle,
        profileManager: ProfileManager,
        networkRecovery: SourceNetworkRecovery,
        invalidate: Boolean
    ) {
        scope.launch(Dispatchers.Default) {
            profileManager.activeProfileReady.first { it }
            refreshConnected(
                if (invalidate) TrackingRefreshIntent.INVALIDATED else TrackingRefreshIntent.AUTOMATIC
            )
        }
        if (networkObserverStarted.compareAndSet(false, true)) {
            scope.launch(Dispatchers.Default) {
                var lastGeneration = networkRecovery.generation.value
                networkRecovery.generation.collect { generation ->
                    if (generation == lastGeneration) return@collect
                    lastGeneration = generation
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@collect
                    profileManager.activeProfileReady.first { it }
                    refreshConnected(TrackingRefreshIntent.INVALIDATED)
                }
            }
        }
    }

    suspend fun refreshConnected(intent: TrackingRefreshIntent): List<TrackingProgressRefreshFailure> =
        supervisorScope {
            providers.providers()
                .filter { provider -> provider.isAuthenticated.first() }
                .map { provider ->
                    async {
                        try {
                            provider.refresh(intent)
                            null
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Throwable) {
                            TrackingProgressRefreshFailure(provider.providerId, error)
                        }
                    }
                }
                .mapNotNull { operation -> operation.await() }
        }
}
