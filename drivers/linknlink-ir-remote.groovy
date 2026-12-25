/**
 *  LinknLink IR Remote
 *
 *  One IR remote (TV, soundbar, fan, AC, ...) created by the "LinknLink Device Service" app after
 *  its buttons were tested. Every confirmed button is its own command, so panels (Hubitat
 *  dashboards), Rule Machine and webCoRE can use them directly. The IR is sent through the
 *  LinknLink eMotion Ultra chosen when the remote was made.
 *
 *  - Standard buttons have their own commands (on, off, power, volumeUp, ok, digit, ...).
 *    A standard command this remote has no code for logs a warning and does nothing.
 *  - Any button (including non-standard ones like "Netflix") can be sent with pushButton(name).
 *  - PushableButton: push(n) presses button number n (see the buttonMap attribute), so button
 *    tiles/cards work too.
 *  - Switch on/off use discrete Power On/Off codes when the remote has them, otherwise Power toggle
 *    (then the switch state is a best guess).
 *
 *  1.1.0 - 2026-12-24 - setHue(code) presses a button by a fixed code that means the same thing on
 *          every remote, so one dashboard card works with any remote.
 *  1.0.2 - 2026-12-23 - setLevel(n) presses button n, for dashboards that won't send push(n).
 *  1.0.1 - 2026-11-25 - Editing a remote keeps each button's number (push(n) and button tiles keep
 *          working); new buttons get the next free number. The switch only changes when the code was
 *          handed to the blaster, so a failed send can be retried.
 *  1.0.0 - 2026-11-24 - Initial version.
 */

import groovy.json.JsonOutput
import groovy.transform.Field

def driverVersion() { "1.1.0" }

// Fixed codes for setHue(code): [button name, other names it may have]. A card built on these works
// with any remote. The code is the position in this list (1 = power), so only ever add to the END.
@Field static final List UNIVERSAL = [
    ["power"], ["on", "powerOn"], ["off", "powerOff"],
    ["volumeUp", "vol+", "volUp"], ["volumeDown", "vol-", "volDown"], ["mute"],
    ["channelUp", "ch+", "chUp"], ["channelDown", "ch-", "chDown"],
    ["up"], ["down"], ["left"], ["right"], ["ok", "enter", "select"],
    ["back", "return"], ["exit"], ["home"], ["menu"], ["info"], ["guide"],
    ["input", "source", "tv_av", "tv/av"],
    ["play"], ["pause"], ["stop"],
    ["fastForward", "forward"], ["rewind", "fast_backward", "fastBackward"],
    ["next"], ["previous", "prev"], ["record", "rec"],
    ["digit0", "0"], ["digit1", "1"], ["digit2", "2"], ["digit3", "3"], ["digit4", "4"],
    ["digit5", "5"], ["digit6", "6"], ["digit7", "7"], ["digit8", "8"], ["digit9", "9"]
]

metadata {
    definition(name: "LinknLink IR Remote", namespace: "jercoates", author: "Jeremy Coates") {
        capability "Actuator"
        capability "Switch"
        capability "PushableButton"

        attribute "buttons", "string"          // comma list of the buttons this remote has
        attribute "buttonMap", "string"        // JSON {"1":"power", "2":"volumeUp", ...} for push(n)
        attribute "lastButton", "string"
        attribute "blaster", "string"

        command "power"
        command "volumeUp"
        command "volumeDown"
        command "mute"
        command "channelUp"
        command "channelDown"
        command "up"
        command "down"
        command "left"
        command "right"
        command "ok"
        command "back"
        command "exit"
        command "home"
        command "menu"
        command "showInfo"
        command "guide"
        command "inputSource"
        command "play"
        command "pause"
        command "playPause"
        command "stop"
        command "fastForward"
        command "rewind"
        command "next"
        command "previous"
        command "record"
        command "digit", [[name: "number*", type: "NUMBER", description: "0-9"]]
        command "pushButton", [[name: "name*", type: "STRING", description: "Button name (see the buttons attribute)"]]
        // same as push(n), for dashboards that won't send push with a number (e.g. Skypane cards)
        command "setLevel", [[name: "button*", type: "NUMBER", description: "Button number to press (see the buttonMap attribute)"]]
        // fixed codes, the same on every remote (not a color) - used by the universal card
        command "setHue", [[name: "code*", type: "NUMBER", description: "Universal button code, e.g. 4 = volume up"]]
    }
    preferences {
        input name: "txtEnable", type: "bool", title: "Log button presses", defaultValue: true
    }
}

def installed() { log.info "${device.displayName}: installed" }
def updated() { }

/* ===================== Called by the app when (re)built ===================== */

// buttons: ordered [name: hexCode]; blasterDni: the Ultra that sends them
def setButtons(Map buttons, String blasterDni, String blasterName = null) {
    state.buttons = buttons
    state.blaster = blasterDni
    // keep existing numbers so push(n) rules and button tiles still press the same button after an edit
    Map old = (state.numbered ?: [:]) as Map
    Map numbered = [:]
    old.each { num, n -> if (buttons.containsKey(n)) numbered[num.toString()] = n }
    int next = (numbered.keySet().collect { it as int }.max() ?: 0) as int
    (buttons.keySet() as List).each { n -> if (!numbered.containsValue(n)) numbered[(++next).toString()] = n }
    Map sorted = [:]
    (numbered.keySet().collect { it as int }.sort()).each { sorted[it.toString()] = numbered[it.toString()] }
    numbered = sorted
    state.numbered = numbered
    sendEvent(name: "buttons", value: buttons.keySet().join(", "))
    sendEvent(name: "buttonMap", value: JsonOutput.toJson(numbered))
    sendEvent(name: "numberOfButtons", value: (numbered.keySet().collect { it as int }.max() ?: 0))
    sendEvent(name: "blaster", value: blasterName ?: blasterDni)
    log.info "${device.displayName}: ${buttons.size()} buttons set"
}

Map getButtonCodes() { (state.buttons ?: [:]) as Map }
String getBlasterDni() { state.blaster }

/* ================================ Commands ================================ */

// With discrete codes on/off always send. With only a Power toggle, sending when the switch already
// shows the wanted state would flip the device the wrong way, so that case does nothing.
// The switch only changes when the code was actually handed to the blaster, so a failed send (blaster
// removed, no IP) can be retried instead of being skipped as "already on".
def on() {
    boolean sent
    if (has("on")) sent = press("on")
    else if (has("power")) { if (device.currentValue("switch") == "on") return; sent = press("power") }
    else { warnMissing("on"); return }
    if (sent) sendEvent(name: "switch", value: "on", descriptionText: "${device.displayName} was turned on")
}

def off() {
    boolean sent
    if (has("off")) sent = press("off")
    else if (has("power")) { if (device.currentValue("switch") == "off") return; sent = press("power") }
    else { warnMissing("off"); return }
    if (sent) sendEvent(name: "switch", value: "off", descriptionText: "${device.displayName} was turned off")
}

def power() {
    if (!has("power")) {             // no toggle code: use the discrete ones based on the last known state
        if (device.currentValue("switch") == "on") off() else on()
        return
    }
    if (press("power")) sendEvent(name: "switch", value: device.currentValue("switch") == "on" ? "off" : "on")
}

def volumeUp()    { press("volumeUp") }
def volumeDown()  { press("volumeDown") }
def mute()        { press("mute") }
def channelUp()   { press("channelUp") }
def channelDown() { press("channelDown") }
def up()          { press("up") }
def down()        { press("down") }
def left()        { press("left") }
def right()       { press("right") }
def ok()          { press("ok") }
def back()        { press("back") }
def exit()        { press("exit") }
def home()        { press("home") }
def menu()        { press("menu") }
def showInfo()    { press("info") }
def guide()       { press("guide") }
def inputSource() { press("input") }
def play()        { press("play") }
def pause()       { press("pause") }
def playPause()   { has("playPause") ? press("playPause") : press("play") }
def stop()        { press("stop") }
def fastForward() { press("fastForward") }
def rewind()      { press("rewind") }
def next()        { press("next") }
def previous()    { press("previous") }
def record()      { press("record") }
def digit(number) { press("digit${(number as int)}") }

def pushButton(String name) {
    String key = state.buttons?.keySet()?.find { it.equalsIgnoreCase(name?.trim()) }
    if (!key) { warnMissing(name); return }
    if (key == "on") on() else if (key == "off") off() else if (key == "power") power() else press(key)   // keep the switch state right
}

def push(buttonNumber) {
    String name = state.numbered?.get((buttonNumber as int).toString())
    if (!name) { log.warn "${device.displayName}: there is no button ${buttonNumber}"; return }
    sendEvent(name: "pushed", value: buttonNumber as int, isStateChange: true)
    if (name == "on") on() else if (name == "off") off() else if (name == "power") power() else press(name)
}

// Not a level: presses button number n. duration is ignored (some callers add one).
def setLevel(buttonNumber, duration = null) { push(buttonNumber) }

// Not a color: presses the button that universal code n stands for, whatever this remote calls it.
def setHue(code) {
    int i = (code as int) - 1
    if (i < 0 || i >= UNIVERSAL.size()) { log.warn "${device.displayName}: there is no universal code ${code}"; return }
    List names = UNIVERSAL[i]
    String key = null
    names.find { wanted ->
        key = state.buttons?.keySet()?.find { simple(it) == simple(wanted) }
        key != null
    }
    // the standard name goes through the normal command, which also covers e.g. "power" on an on/off only remote
    if (names[0] == "power") power()
    else if (names[0] == "on") { if (key && key != "on") press(key) else on() }
    else if (names[0] == "off") { if (key && key != "off") press(key) else off() }
    else if (key) press(key)
    else warnMissing(names[0])
}

// Hubitat's standard "input" name is taken by the settings DSL, so the button key "input" is sent
// by inputSource(); pushButton("input") also works.

/* ================================ Helpers ================================ */

private String simple(name) { name.toString().toLowerCase().replace(" ", "").replace("_", "") }

private boolean has(String name) { state.buttons?.containsKey(name) }

// true when the code was handed to the blaster
private boolean press(String name) {
    String code = state.buttons?.get(name)
    if (!code) { warnMissing(name); return false }
    def r = parent?.sendIr(state.blaster, code, "${device.displayName} ${name}")
    if (r == false) return false        // blaster gone / no IP / no IR - already logged (throttled) there
    sendEvent(name: "lastButton", value: name, isStateChange: true)
    if (txtEnable) log.info "${device.displayName}: ${name}"
    return true
}

private void warnMissing(String name) {
    log.warn "${device.displayName}: this remote has no '${name}' button (it has: ${state.buttons?.keySet()?.join(', ')})"
}
