package ani.dantotsu.connections.handoff.transport

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionOptions
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy

/**
 * Primary transport: Google Nearby Connections.
 *
 * To avoid force-enabling the user's radios (a plain advertise/discover call makes GMS silently
 * switch on Bluetooth *and* Wi-Fi), this transport:
 *  - runs in [AdvertisingOptions.Builder.setLowPower] / [DiscoveryOptions.Builder.setLowPower]
 *    mode, restricting Nearby to BLE so it never touches Wi-Fi (the [LanTransport] is the
 *    high-bandwidth path when Wi-Fi is already on); and
 *  - is gated on Bluetooth *and* Wi-Fi already being enabled — when either is off we simply
 *    don't start Nearby rather than have GMS turn it on, leaving LAN/QR/sharing-code as the
 *    fallback; and
 *  - stops the moment either radio is switched off while it runs, and picks up again once both
 *    are back. Left running, GMS switched Wi-Fi straight back on after the user turned it off
 *    (low power alone didn't stop that), which, with receiving running whenever the app is in
 *    the foreground, meant the app kept forcing Wi-Fi on while it was open.
 */
class NearbyTransport(private val context: Context) : HandoffTransport {

    override val tag = TAG

    private val client by lazy { Nearby.getConnectionsClient(context) }
    private val displayName: String =
        "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifEmpty { "Dantotsu device" }
    // What we advertise: our stable device id + display name, so the sender can dedupe across
    // transports and still show a friendly name. Nearby's endpoint name has ample room for this.
    private val localName: String = "${HandoffDevice.id}$NAME_SEP$displayName"

    private val endpoints = LinkedHashMap<String, HandoffEndpoint>()
    private var listener: TransportListener? = null
    private var sending = false
    private var pendingJson: String? = null
    private var stopped = false

    private val main = Handler(Looper.getMainLooper())
    private var retriedDiscovery = false
    private var retriedAdvertising = false

    /** Whether advertising/discovery is meant to run: set by start, cleared by [stop]. */
    private var wanted = false
    /** Whether a Nearby session is live right now (both radios were on when it started). */
    private var running = false
    private var radioWatch: BroadcastReceiver? = null

    override fun startSending(listener: TransportListener) {
        this.listener = listener
        sending = true
        retriedDiscovery = false
        wanted = true
        watchRadios()
        // Don't force the radios on; with one off, let LAN/QR/sharing-code handle the send.
        resumeIfRadiosOn()
    }

    /** Starts the session for the current mode if it isn't running and both radios are on. */
    private fun resumeIfRadiosOn() {
        if (stopped || !wanted || running || !radiosOn()) return
        running = true
        if (sending) startDiscoveryInternal() else startAdvertisingInternal()
    }

    /** Ends the live session (the transport stays wanted, to resume once the radios are back). */
    private fun pause() {
        if (!running) return
        running = false
        main.removeCallbacksAndMessages(null)
        runCatching { client.stopDiscovery() }
        runCatching { client.stopAdvertising() }
        runCatching { client.stopAllEndpoints() }
        if (endpoints.isNotEmpty()) {
            endpoints.clear()
            listener?.onEndpointsChanged(TAG, emptyList())
        }
    }

    /**
     * Follows Bluetooth and Wi-Fi being switched on and off. Off (or going off) pauses at once, so
     * GMS has no session left to turn the radio back on for.
     */
    private fun watchRadios() {
        if (radioWatch != null) return
        val watch = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val off = when (intent.action) {
                    WifiManager.WIFI_STATE_CHANGED_ACTION ->
                        when (intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, -1)) {
                            WifiManager.WIFI_STATE_ENABLED -> false
                            WifiManager.WIFI_STATE_DISABLING, WifiManager.WIFI_STATE_DISABLED -> true
                            else -> return
                        }

                    BluetoothAdapter.ACTION_STATE_CHANGED ->
                        when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                            BluetoothAdapter.STATE_ON -> false
                            BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> true
                            else -> return
                        }

                    else -> return
                }
                if (off) pause() else resumeIfRadiosOn()
            }
        }
        val filter = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                context.applicationContext, watch, filter,
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
            )
            radioWatch = watch
        }
    }

    private fun startDiscoveryInternal() {
        if (stopped || !running) return
        val options = DiscoveryOptions.Builder().setStrategy(STRATEGY).setLowPower(true).build()
        client.startDiscovery(SERVICE_ID, discoveryCallback, options)
            .addOnFailureListener { e ->
                // A leftover discovery session (e.g. from a previous transport instance GMS still
                // holds) makes this fail with ALREADY_DISCOVERING and would silently leave us not
                // scanning. Clear it and retry once so this instance owns the live session.
                if ((e as? ApiException)?.statusCode ==
                    ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING
                ) {
                    if (!retriedDiscovery) {
                        retriedDiscovery = true
                        runCatching { client.stopDiscovery() }
                        main.postDelayed({ startDiscoveryInternal() }, RETRY_DELAY_MS)
                    }
                } else {
                    listener?.onError(e.localizedMessage ?: "Nearby discovery failed")
                }
            }
    }

    override fun connectAndSend(endpointId: String, json: String) {
        pendingJson = json
        // Kept on Bluetooth: a handoff is a few bytes, and a bandwidth upgrade is what makes GMS
        // reach for (and switch on) Wi-Fi.
        val options = ConnectionOptions.Builder().setLowPower(true).setDisruptiveUpgrade(false).build()
        client.requestConnection(localName, endpointId.removePrefix("$TAG:"), connectionCallback, options)
            .addOnFailureListener { listener?.onError(it.localizedMessage ?: "Could not connect") }
    }

    override fun startReceiving(listener: TransportListener) {
        this.listener = listener
        sending = false
        retriedAdvertising = false
        wanted = true
        watchRadios()
        // Don't force the radios on just to stay discoverable; LAN advertising still runs.
        resumeIfRadiosOn()
    }

    private fun startAdvertisingInternal() {
        if (stopped || !running) return
        val options = AdvertisingOptions.Builder().setStrategy(STRATEGY).setLowPower(true).build()
        client.startAdvertising(localName, SERVICE_ID, connectionCallback, options)
            .addOnFailureListener { e ->
                // ALREADY_ADVERTISING means a stale session is still registered in GMS (often from
                // an activity transition that recreated this transport). That old session is wired
                // to a dead callback, so we'd look discoverable but silently drop connections.
                // Clear it and retry once so incoming connections reach this instance.
                if ((e as? ApiException)?.statusCode ==
                    ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING
                ) {
                    if (!retriedAdvertising) {
                        retriedAdvertising = true
                        runCatching { client.stopAdvertising() }
                        runCatching { client.stopAllEndpoints() }
                        main.postDelayed({ startAdvertisingInternal() }, RETRY_DELAY_MS)
                    }
                } else {
                    listener?.onError(e.localizedMessage ?: "Nearby advertising failed")
                }
            }
    }

    /**
     * Whether Bluetooth and Wi-Fi are both already on. Reading either state needs no runtime
     * permission (ACCESS_WIFI_STATE is a normal one).
     */
    private fun radiosOn(): Boolean = runCatching {
        val bluetooth = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)
            ?.adapter?.isEnabled == true
        val wifi = (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
            ?.isWifiEnabled == true
        bluetooth && wifi
    }.getOrDefault(false)

    override fun stop() {
        stopped = true
        wanted = false
        running = false
        radioWatch?.let { runCatching { context.applicationContext.unregisterReceiver(it) } }
        radioWatch = null
        listener = null
        main.removeCallbacksAndMessages(null)
        runCatching { client.stopDiscovery() }
        runCatching { client.stopAdvertising() }
        runCatching { client.stopAllEndpoints() }
        endpoints.clear()
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            // Advertised name is "deviceIddisplayName"; split it back out (tolerating an
            // un-stamped name from an older/other build).
            val parts = info.endpointName.split(NAME_SEP, limit = 2)
            val deviceId = if (parts.size == 2) parts[0] else null
            val name = if (parts.size == 2) parts[1] else info.endpointName
            endpoints["$TAG:$endpointId"] = HandoffEndpoint("$TAG:$endpointId", name, deviceId)
            listener?.onEndpointsChanged(TAG, endpoints.values.toList())
        }

        override fun onEndpointLost(endpointId: String) {
            endpoints.remove("$TAG:$endpointId")
            listener?.onEndpointsChanged(TAG, endpoints.values.toList())
        }
    }

    private val connectionCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            // Handoff is an explicit user action between co-located devices, so auto-accept.
            client.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, resolution: ConnectionResolution) {
            when (resolution.status.statusCode) {
                ConnectionsStatusCodes.STATUS_OK ->
                    if (sending) pendingJson?.let {
                        client.sendPayload(endpointId, Payload.fromBytes(it.toByteArray()))
                    }

                ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED ->
                    listener?.onError("Connection rejected")

                else -> if (!stopped) listener?.onError("Connection failed")
            }
        }

        override fun onDisconnected(endpointId: String) {}
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val bytes = payload.asBytes() ?: return
            listener?.onReceived(String(bytes))
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            if (sending && update.status == PayloadTransferUpdate.Status.SUCCESS) listener?.onSent()
        }
    }

    companion object {
        const val TAG = "nearby"
        private const val SERVICE_ID = "ani.dantotsu.handoff"
        // Unit Separator: delimits the device id from the display name in the advertised name;
        // it won't occur in a real device name.
        private const val NAME_SEP = '\u001f'
        private const val RETRY_DELAY_MS = 600L
        private val STRATEGY = Strategy.P2P_POINT_TO_POINT

        /** Permissions Nearby Connections needs at runtime, by platform version. */
        fun requiredPermissions(): Array<String> = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(android.Manifest.permission.BLUETOOTH_ADVERTISE)
                add(android.Manifest.permission.BLUETOOTH_CONNECT)
                add(android.Manifest.permission.BLUETOOTH_SCAN)
            } else {
                add(android.Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(android.Manifest.permission.NEARBY_WIFI_DEVICES)
            }
        }.toTypedArray()
    }
}
