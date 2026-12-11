/**
 *  LinknLink Remote Import  (UNTESTED - standalone)
 *
 *  Copies remotes you built in the LinknLink phone app into Hubitat as remote devices (every button is a
 *  command). The LinknLink device (eMotion Ultra/Pro, eRemote...) announces each remote over MQTT and keeps
 *  the IR codes; a button press here just sends the button's name back over MQTT.
 *
 *  This package is ONLY the import. It does not add the LinknLink presence sensors or the code-database
 *  remote wizard - those are in "LinknLink Device Service". If you already use that app, use its
 *  "Import remotes from the LinknLink phone app" page instead of this one.
 *
 *  UNTESTED on an eRemote: the eMotion Ultra's announcements are verified, the eRemote's are assumed to
 *  match. Turn on "Log every LinknLink announcement" on the listener device and report what you see.
 *
 *  0.1.0 - 2026-12-11 - First standalone version. Untested.
 */

import groovy.transform.Field

def appVersion() { "0.1.0" }

@Field static final String NS = "jercoates"

@Field static final List STD_ORDER = ["power", "on", "off", "volumeUp", "volumeDown", "mute", "channelUp", "channelDown",
    "input", "up", "down", "left", "right", "ok", "back", "exit", "home", "menu", "info", "guide",
    "play", "pause", "playPause", "stop", "fastForward", "rewind", "next", "previous", "record",
    "digit0", "digit1", "digit2", "digit3", "digit4", "digit5", "digit6", "digit7", "digit8", "digit9"]

// Database button names -> standard keys (names are upper-cased, "_" -> " ", spaces collapsed)
@Field static final List STD_PATTERNS = [
    ["on",          /^(POWER ?ON|ON|DISCRETE ON|PWR ?ON)$/],
    ["off",         /^(POWER ?OFF|OFF|DISCRETE OFF|PWR ?OFF)$/],
    ["power",       /^(POWER|POWER TOGGLE|PWR|POWER ON\/OFF|ON\/OFF|ON ?OFF|POWER ?ONOFF|TOGGLE POWER|STANDBY)$/],
    ["volumeUp",    /^(VOL(UME)? ?(\+|UP)|VOL\+|VOLUP)$/],
    ["volumeDown",  /^(VOL(UME)? ?(-|DOWN|DN)|VOL-|VOLDOWN|VOLDN)$/],
    ["mute",        /^(MUTE|VOLUME MUTE|MUTING)$/],
    ["channelUp",   /^(CH(ANNEL)? ?(\+|UP|NEXT)|PR(OG(RAM)?)? ?(\+|UP)|CH\+|CHUP)$/],
    ["channelDown", /^(CH(ANNEL)? ?(-|DOWN|DN|PREV(IOUS)?)|PR(OG(RAM)?)? ?(-|DOWN|DN)|CH-|CHDOWN|CHDN)$/],
    ["input",       /^(INPUT|SOURCE|INPUT SOURCE|TV\/AV|TV\/VIDEO|AV|INPUT SELECT)$/],
    ["up",          /^(UP|ARROW UP|CURSOR UP|NAV UP|DPAD UP)$/],
    ["down",        /^(DOWN|ARROW DOWN|ARROW DN|CURSOR DOWN|NAV DOWN|DPAD DOWN)$/],
    ["left",        /^(LEFT|ARROW LEFT|ARROW LT|CURSOR LEFT|NAV LEFT|DPAD LEFT)$/],
    ["right",       /^(RIGHT|ARROW RIGHT|ARROW RT|CURSOR RIGHT|NAV RIGHT|DPAD RIGHT)$/],
    ["ok",          /^(OK|ENTER|SELECT|CURSOR OK|CURSOR ENTER|CENTER|DPAD CENTER)$/],
    ["back",        /^(BACK|RETURN)$/],
    ["exit",        /^(EXIT|EXIT\/RETURN)$/],
    ["home",        /^(HOME|SMART ?HOME|SMART)$/],
    ["menu",        /^(MENU|SETUP|SETTINGS|SETTING)$/],
    ["info",        /^(INFO|INFORMATION|DISPLAY)$/],
    ["guide",       /^(GUIDE|EPG)$/],
    ["playPause",   /^(PLAY ?\/ ?PAUSE|PLAY PAUSE|PLAYPAUSE)$/],
    ["play",        /^(PLAY)$/],
    ["pause",       /^(PAUSE)$/],
    ["stop",        /^(STOP)$/],
    ["fastForward", /^(FF|FAST ?FORWARD|FWD|FORWARD|>>)$/],
    ["rewind",      /^(REW|REWIND|<<)$/],
    ["next",        /^(NEXT|SKIP ?\+|SKIP FWD|>>\|)$/],
    ["previous",    /^(PREV|PREVIOUS|SKIP ?-|SKIP BACK|\|<<)$/],
    ["record",      /^(REC|RECORD)$/]
]

definition(
    name: "LinknLink Remote Import",
    namespace: "jercoates",
    author: "Jeremy Coates",
    description: "UNTESTED. Copies remotes built in the LinknLink phone app into Hubitat.",
    category: "Integrations",
    menu: "Integrations",
    iconUrl: "", iconX2Url: "",
    singleInstance: true,
    oauth: false
)

preferences {
    page(name: "mainPage")
}

def mainPage() {
    Map found = getAppRemotes()
    Map opts = [:]
    found.each { id, r -> opts[id] = "${r.name} (${(r.buttons ?: [:]).size()} buttons)" }
    dynamicPage(name: "mainPage", title: "LinknLink Remote Import v${appVersion()} (UNTESTED)", install: true, uninstall: true) {
        section("<b>1. MQTT broker</b>") {
            paragraph "The broker your LinknLink device publishes to (LinknLink phone app: device → ⋯ → MQTT Connection, then check it says Connected)."
            input "brokerIp", "text", title: "Broker IP", required: true, submitOnChange: true
            input "brokerPort", "number", title: "Port", required: true, defaultValue: 1883, submitOnChange: true
            input "brokerUser", "text", title: "Username", required: false, submitOnChange: true
            input "brokerPassword", "password", title: "Password", required: false, submitOnChange: true
            input "saveBroker", "button", title: "Save and connect"
            if (state.brokerMsg) paragraph "<i>${state.brokerMsg}</i>"
            def l = getListener()
            paragraph "Listener: ${l ? (l.currentValue('connectionStatus') ?: 'starting') : 'not created yet - press Save and connect'}"
        }
        section("<b>2. Import remotes</b>") {
            paragraph "In the LinknLink phone app, make the remote the <b>Home Assistant</b> way. If it isn't listed below, open the device → ⋯ → <b>MQTT Connection</b> → Save (without changing anything), check it says Connected, and reopen this page after a few seconds."
            if (!opts) paragraph "<b>None heard yet.</b>"
            input "importIds", "enum", title: "Remotes to import (or update)", options: opts, multiple: true, required: false, submitOnChange: true
            input "importNow", "button", title: "Import / update the ticked remotes"
            if (state.importMsg) paragraph "<i>${state.importMsg}</i>"
            getRemotes().each { cd -> paragraph "${cd.displayName} (${cd.currentValue('numberOfButtons') ?: 0} buttons)" }
            if (getRemotes()) paragraph "To delete a remote, open it from Devices and use Remove device."
        }
    }
}

def appButtonHandler(String btn) {
    if (btn == "saveBroker") {
        if (!settings.brokerIp) { state.brokerMsg = "Enter the broker IP first."; return }
        String err = null
        try { initialize() } catch (e) { err = e.message; log.error "LinknLink Remote Import: save failed: ${e.message}" }
        state.brokerMsg = err ? "Couldn't save: ${err}" :
            (getListener() ? "Saved - connecting. Reopen this page in a few seconds to see the status." :
                             "Couldn't create the listener - press Done once to finish installing the app, then open it again.")
        return
    }
    if (btn == "importNow") {
        try { importRemotes() } catch (e) { state.importMsg = "Couldn't import: ${e.message}" }
    }
}

private void importRemotes() {
    Map found = getAppRemotes()
    List ids = (settings.importIds ?: []) as List
    if (!ids) { state.importMsg = "Tick at least one remote first."; return }
    List done = []
    ids.each { id ->
        Map r = (found[id] ?: [:]) as Map
        if (!r.buttons) return
        Map raw = [:]
        (r.buttons as Map).each { name, payload ->
            String k = stdKey(name.toString()) ?: name.toString()
            if (!raw.containsKey(k)) raw[k] = payload.toString()       // standard name -> the button name the device announced
        }
        Map ordered = [:]
        STD_ORDER.each { k -> if (raw.containsKey(k)) ordered[k] = raw[k] }
        raw.each { k, v -> if (!ordered.containsKey(k)) ordered[k] = v }
        String dni = "linknlink-appremote-${id}".toString()
        def cd = getChildDevice(dni)
        if (!cd) {
            try { cd = addChildDevice(NS, "LinknLink App Remote", dni, [label: r.name?.toString() ?: "LinknLink remote", name: "LinknLink App Remote"]) }
            catch (e) { log.error "LinknLink Remote Import: couldn't create ${r.name}: ${e.message} (is the 'LinknLink App Remote' driver installed?)"; return }
        }
        cd.setButtons(ordered, id, "${r.model ?: 'LinknLink'}")
        log.info "LinknLink Remote Import: imported ${cd.displayName} (${ordered.size()} buttons)"
        done << "${cd.displayName} (${ordered.size()} buttons)"
    }
    state.importMsg = done ? "Imported: ${done.join(', ')}." : "Couldn't import - see the app's log."
}

/* ================================ Devices ================================ */

def installed() { initialize() }
def updated() { initialize() }

def initialize() {
    def l = ensureListener()
    if (settings.brokerIp) l?.configure([broker: "tcp://${settings.brokerIp}:${settings.brokerPort ?: 1883}", username: settings.brokerUser,
                                         pwSig: (settings.brokerPassword ?: "").hashCode().toString()])
}

def uninstalled() {
    getChildDevices().each { try { deleteChildDevice(it.deviceNetworkId) } catch (ignored) { } }
}

private String listenerDni() { "linknlink-remote-listener" }
def getListener() { getChildDevice(listenerDni()) }

private def ensureListener() {
    def l = getListener()
    if (l) return l
    try { l = addChildDevice(NS, "LinknLink Remote Listener", listenerDni(), [label: "LinknLink Remote Listener", isComponent: true]) }
    catch (e) { log.error "LinknLink Remote Import: couldn't create the listener (is its driver installed?): ${e.message}" }
    return l
}

List getRemotes() { getChildDevices().findAll { it.typeName == "LinknLink App Remote" } }
Map getAppRemotes() { getListener()?.getRemoteCatalog() ?: [:] }

/* ===================== Called by the listener / remotes ===================== */

String getMqttPassword() { settings.brokerPassword }

// remoteId + the button name the device announced. Returns false when it couldn't be sent.
def pressButton(String remoteId, String buttonName, String label) {
    boolean ok = getListener()?.pressButton(remoteId, buttonName) ?: false
    if (!ok) log.warn "LinknLink Remote Import: couldn't send ${label} - the listener isn't connected"
    return ok
}

/* ============================ Standard button names ============================ */

private static String stdKey(String name) {
    String n = name?.toUpperCase()?.replace("_", " ")?.replaceAll(/\s+/, " ")?.trim()
    if (!n) return null
    String exact = STD_ORDER.find { it.equalsIgnoreCase(name.trim()) }      // a driver command name typed as-is
    if (exact) return exact
    if (n == "INPUTSOURCE") return "input"
    if (n == "SHOWINFO" || n == "SHOW INFO") return "info"
    def d = (n =~ /^(DIGIT |NUM |NUMBER |KEY |BTN )?([0-9])$/)
    if (d.matches()) return "digit${d[0][2]}"
    for (List p : STD_PATTERNS) { if (n ==~ p[1]) return p[0] }
    return null
}

