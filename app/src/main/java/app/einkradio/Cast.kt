package app.einkradio

import android.content.Context
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.Executors

/** Settings the Cast framework reads from the manifest. Songs play on Google's standard media receiver. */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
        .setStopReceiverApplicationWhenEndingSession(true)
        // The app has its own media session and notification; the framework's would be a second one.
        .setCastMediaOptions(
            CastMediaOptions.Builder().setMediaSessionEnabled(false).setNotificationOptions(null).build(),
        )
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/**
 * Finds cast devices and hands the queue to one. The list of devices is drawn by the app itself, so it
 * matches the e-ink themes. Needs Google Play services; without them [available] stays false and no
 * cast button is shown.
 */
object Cast {
    val available = MutableStateFlow(false)

    /** The name of the device being cast to, or null when playing on this phone. */
    val deviceName = MutableStateFlow<String?>(null)

    /** The devices found while the picker is open. */
    val devices = MutableStateFlow<List<MediaRouter.RouteInfo>>(emptyList())

    private var castContext: CastContext? = null
    private var router: MediaRouter? = null
    private var castPlayer: CastPlayer? = null

    private val selector = MediaRouteSelector.Builder()
        .addControlCategory(
            CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID),
        )
        .build()

    private val routerCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()
    }

    fun init(context: Context) {
        val app = context.applicationContext
        val executor = Executors.newSingleThreadExecutor()
        // Fails on phones without Google Play services; casting is then simply not offered.
        runCatching {
            CastContext.getSharedInstance(app, executor)
                .addOnSuccessListener { setUp(app, it) }
                .addOnCompleteListener { executor.shutdown() }
        }
    }

    private fun setUp(context: Context, cast: CastContext) {
        castContext = cast
        router = MediaRouter.getInstance(context)
        val player = CastPlayer(cast)
        castPlayer = player
        player.setSessionAvailabilityListener(object : SessionAvailabilityListener {
            override fun onCastSessionAvailable() = Radio.switchPlayer(player)
            override fun onCastSessionUnavailable() = Radio.switchPlayer(null)
        })
        cast.sessionManager.addSessionManagerListener(sessions, CastSession::class.java)
        // A session left over from before the app was restarted is picked straight up.
        cast.sessionManager.currentCastSession?.takeIf { it.isConnected }?.let {
            connected(it)
            Radio.switchPlayer(player)
        }
        available.value = true
    }

    /** Looks for devices while the picker is open. */
    fun startDiscovery() {
        router?.addCallback(selector, routerCallback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        publish()
    }

    fun stopDiscovery() {
        router?.removeCallback(routerCallback)
    }

    fun connect(device: MediaRouter.RouteInfo) {
        router?.selectRoute(device)
    }

    fun disconnect() {
        castContext?.sessionManager?.endCurrentSession(true)
    }

    private fun publish() {
        devices.value = router?.routes.orEmpty()
            .filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }
    }

    private var client: RemoteMediaClient? = null
    private var failedItem = 0

    /** The receiver reports a song it couldn't load only as "idle because of an error". */
    private val clientCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            val status = client?.mediaStatus ?: return
            if (status.playerState != MediaStatus.PLAYER_STATE_IDLE) return
            if (status.idleReason != MediaStatus.IDLE_REASON_ERROR || status.loadingItemId == failedItem) return
            failedItem = status.loadingItemId
            Radio.onCastError()
        }
    }

    private fun connected(session: CastSession) {
        deviceName.value = session.castDevice?.friendlyName ?: "Cast device"
        client?.unregisterCallback(clientCallback)
        client = session.remoteMediaClient?.also { it.registerCallback(clientCallback) }
    }

    private fun disconnected() {
        client?.unregisterCallback(clientCallback)
        client = null
        deviceName.value = null
    }

    private val sessions = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(session: CastSession, sessionId: String) = connected(session)
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = connected(session)
        override fun onSessionEnded(session: CastSession, error: Int) = disconnected()
        override fun onSessionStartFailed(session: CastSession, error: Int) {
            disconnected()
            Radio.error.value = "Couldn't connect to the cast device"
        }
        override fun onSessionResumeFailed(session: CastSession, error: Int) = disconnected()
        override fun onSessionStarting(session: CastSession) = Unit
        override fun onSessionEnding(session: CastSession) = Unit
        override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
        override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
    }
}
