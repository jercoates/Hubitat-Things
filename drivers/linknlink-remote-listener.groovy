/**
 *  LinknLink Remote Listener  (UNTESTED - standalone remote import)
 *
 *  Hidden helper device created by the "LinknLink Remote Import" app. It holds the MQTT connection,
 *  remembers the remotes built in the LinknLink phone app (each button is announced as a Home Assistant
 *  "button" entity), and sends a button press (the button's name) when the app asks.
 *
 *  0.1.0 - 2026-12-11 - First standalone version, trimmed from the LinknLink MQTT Listener. Untested.
 */

import groovy.json.JsonSlurper
import groovy.transform.Field
import java.util.concurrent.ConcurrentHashMap

def driverVersion() { "0.1.0" }

@Field static final int RECONNECT_MIN_SECS = 30
@Field static final int RECONNECT_MAX_SECS = 600
@Field static final long STABLE_MS = 5L * 60L * 1000L
@Field static ConcurrentHashMap<String, Long> connErrAt = new ConcurrentHashMap<String, Long>()

metadata {
    definition(name: "LinknLink Remote Listener", namespace: "jercoates", author: "Jeremy Coates", singleThreaded: true) {
        capability "Initialize"
        capability "Refresh"

        command "connect"
        command "disconnect"
        command "clearRemotes"

        attribute "connectionStatus", "enum", ["connected", "disconnected"]
        attribute "remotesSeen", "number"
    }
    preferences {
        input name: "logEnable", type: "bool", title: "Debug logging (turns off after 30 minutes)", defaultValue: false
        input name: "rawEnable", type: "bool", title: "Log every LinknLink announcement, any type (turns off after 30 minutes; reconnect after switching on)", defaultValue: false
    }
}

/* ============================== Lifecycle ============================== */

def installed() { log.info "${device.displayName}: installed" }

def updated() {
    if (logEnable || rawEnable) runIn(1800, "logsOff")
}

def initialize() {
    state.reconnectDelay = RECONNECT_MIN_SECS
    state.remove("nextReconnectAt")
    runEvery1Minute("watchdog")
    if (state.broker) connect()
}

def uninstalled() {
    unschedule()
    try { interfaces.mqtt.disconnect() } catch (ignored) { }
}

def logsOff() {
    log.warn "${device.displayName}: debug and raw logging turned off"
    device.updateSetting("logEnable", [value: "false", type: "bool"])
    device.updateSetting("rawEnable", [value: "false", type: "bool"])
}

def refresh() {
    if (interfaces.mqtt.isConnected()) return
    Long next = state.nextReconnectAt as Long
    if (next && now() < next) return
    connect()
}

// Called by the app. The password is NOT kept here - it's read from the app at connect time.
def configure(Map cfg) {
    boolean changed = state.broker != cfg.broker || state.username != cfg.username || state.pwSig != cfg.pwSig
    state.broker = cfg.broker
    state.username = cfg.username
    state.pwSig = cfg.pwSig
    runEvery1Minute("watchdog")
    if (changed || !interfaces.mqtt.isConnected()) initialize()
}

def clearRemotes() {
    state.remotes = [:]
    sendEvent(name: "remotesSeen", value: 0)
}

// [remoteId: [name:, model:, buttons: [buttonName: payload], lastSeen:]]
Map getRemoteCatalog() { (state.remotes ?: [:]) as Map }

/* ================================ MQTT ================================= */

def connect() {
    unschedule("reconnectIfNeeded")
    try { interfaces.mqtt.disconnect() } catch (ignored) { }
    state.subscribed = false
    if (!state.broker) { log.warn "${device.displayName}: no broker set yet - open the LinknLink Remote Import app"; return }
    String pw = null
    try { pw = parent?.getMqttPassword() } catch (ignored) { }
    if (!state.clientTag) state.clientTag = Long.toHexString(new Random().nextLong() & 0xffffffffL)
    String clientId = "hubitat_lnremotes_${device.id}_${state.clientTag}"
    try {
        logDebug "connecting to ${state.broker} as ${clientId}"
        interfaces.mqtt.connect(state.broker, clientId, state.username ?: null, pw ?: null, cleanSession: true, keepAlive: 60)
        runInMillis(1500, "subscribeTopics")
    } catch (e) {
        Long last = connErrAt.get(device.id as String)
        if (!last || now() - last > 600000L) { connErrAt.put(device.id as String, now()); log.error "${device.displayName}: MQTT connect failed: ${e.message}" }
        else logDebug "MQTT connect failed: ${e.message}"
        setStatus("disconnected")
        scheduleReconnect()
    }
}

def disconnect() {
    unschedule("reconnectIfNeeded")
    try { interfaces.mqtt.disconnect() } catch (ignored) { }
    state.subscribed = false
    setStatus("disconnected")
}

def subscribeTopics() {
    if (!interfaces.mqtt.isConnected()) { logDebug "subscribe skipped: not connected (watchdog will retry)"; return }
    try {
        if (rawEnable) interfaces.mqtt.subscribe("homeassistant/#")      // diagnostic: every announcement, to see how a new device type does it
        else {
            interfaces.mqtt.subscribe("homeassistant/button/+/+/config")
            interfaces.mqtt.subscribe("homeassistant/button/+/config")
        }
        state.subscribed = true
        state.connectedAt = now()
        state.remove("nextReconnectAt")
        setStatus("connected")
        log.info "${device.displayName}: connected to ${state.broker}"
    } catch (e) {
        log.warn "${device.displayName}: subscribe failed: ${e.message} (will retry with backoff)"
        try { interfaces.mqtt.disconnect() } catch (ignored) { }
        state.subscribed = false
        setStatus("disconnected")
        scheduleReconnect()
    }
}

def reconnectIfNeeded() {
    if (interfaces.mqtt.isConnected() && state.subscribed) return
    connect()
}

private void scheduleReconnect() {
    Long pending = state.nextReconnectAt as Long
    if (pending && now() < pending) return
    int delay = Math.max(RECONNECT_MIN_SECS, Math.min(RECONNECT_MAX_SECS, (state.reconnectDelay ?: RECONNECT_MIN_SECS) as int))
    state.nextReconnectAt = now() + delay * 1000L
    state.reconnectDelay = Math.min(RECONNECT_MAX_SECS, delay * 2)
    runIn(delay, "reconnectIfNeeded")
    logDebug "reconnect in ${delay}s"
}

def mqttClientStatus(String message) {
    logDebug "mqttClientStatus: ${message}"
    if (message?.toLowerCase()?.startsWith("error")) {
        boolean first = ((state.reconnectDelay ?: RECONNECT_MIN_SECS) as int) <= RECONNECT_MIN_SECS
        if (first) log.error "${device.displayName}: MQTT ${message}" else log.warn "${device.displayName}: MQTT ${message}"
        try { interfaces.mqtt.disconnect() } catch (ignored) { }
        state.subscribed = false
        setStatus("disconnected")
        scheduleReconnect()
    }
}

def watchdog() {
    if (!state.broker) return
    if (!interfaces.mqtt.isConnected()) {
        Long next = state.nextReconnectAt as Long
        if (!(next && now() < next)) scheduleReconnect()
        if (device.currentValue("connectionStatus") != "disconnected") setStatus("disconnected")
        return
    }
    if (!state.subscribed) { subscribeTopics(); return }
    Long ca = state.connectedAt as Long
    if (ca && now() - ca > STABLE_MS && ((state.reconnectDelay ?: RECONNECT_MIN_SECS) as int) > RECONNECT_MIN_SECS) state.reconnectDelay = RECONNECT_MIN_SECS
}

// Sends one button press: the remote's id and the button's name (what the phone app announced)
def pressButton(String remoteId, String buttonName) {
    if (!interfaces.mqtt.isConnected()) { log.warn "${device.displayName}: can't send ${buttonName}, not connected"; return false }
    interfaces.mqtt.publish("home/${remoteId}/press_command".toString(), buttonName)
    logDebug "sent ${buttonName} to ${remoteId}"
    return true
}

def parse(String description) {
    def msg = interfaces.mqtt.parseMessage(description)
    String topic = msg?.topic
    String payload = msg?.payload
    if (!topic || !topic.startsWith("homeassistant/") || !payload?.contains("LinknLink")) return
    if (rawEnable) log.debug "${device.displayName} ANNOUNCE ${topic} ${payload}"
    if (!topic.startsWith("homeassistant/button/")) return
    Map cfg
    try { cfg = new JsonSlurper().parseText(payload) as Map } catch (ignored) { return }
    Map dev = cfg?.device as Map
    if (!dev || dev.manufacturer != "LinknLink") return
    String ct = cfg.command_topic?.toString()
    String pp = cfg.payload_press?.toString()
    String rid = (dev.identifiers instanceof List && dev.identifiers) ? dev.identifiers[0]?.toString() : null
    if (!rid || !pp || ct != "home/${rid}/press_command") return
    Map remotes = (state.remotes ?: [:]) as Map
    Map r = (remotes[rid] ?: [:]) as Map
    Map buttons = (r.buttons ?: [:]) as Map
    boolean isNew = !remotes.containsKey(rid)
    String bn = cfg.name?.toString() ?: pp
    if (isNew || !buttons.containsKey(bn) || r.name != dev.name) {
        buttons[bn] = pp
        r.name = dev.name; r.model = dev.model; r.buttons = buttons; r.lastSeen = now()
        remotes[rid] = r
        state.remotes = remotes
        if (isNew) { log.info "${device.displayName}: found remote ${dev.name}"; sendEvent(name: "remotesSeen", value: remotes.size()) }
    }
}

/* =============================== Helpers ================================ */

private void setStatus(String s) {
    if (device.currentValue("connectionStatus") != s) sendEvent(name: "connectionStatus", value: s)
}

private void logDebug(String msg) { if (logEnable) log.debug "${device.displayName}: ${msg}" }
