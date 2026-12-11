/**
 *  LinknLink App Remote  (UNTESTED - standalone remote import)
 *
 *  One device per remote that was built in the LinknLink phone app. Created by the "LinknLink Remote
 *  Import" app. Every button is a command; a press sends the button's NAME to the LinknLink device over
 *  MQTT and that device sends its own stored IR code. Nothing is learned or stored in Hubitat.
 *
 *  0.1.0 - 2026-12-11 - First standalone version, split from the LinknLink IR Remote driver. Untested.
 */

import groovy.json.JsonOutput

def driverVersion() { "0.1.0" }

metadata {
    definition(name: "LinknLink App Remote", namespace: "jercoates", author: "Jeremy Coates") {
        capability "Actuator"
        capability "Switch"
        capability "PushableButton"

        attribute "buttons", "string"          // comma list of the buttons this remote has
        attribute "buttonMap", "string"        // JSON {"1":"power", "2":"volumeUp", ...} for push(n)
        attribute "lastButton", "string"
        attribute "source", "string"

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
    }
    preferences {
        input name: "txtEnable", type: "bool", title: "Log button presses", defaultValue: true
    }
}

def installed() { log.info "${device.displayName}: installed" }
def updated() { }

/* ===================== Called by the app when (re)built ===================== */

// buttons: ordered [standardName: phoneAppButtonName]; remoteId: the remote's id on MQTT
def setButtons(Map buttons, String remoteId, String sourceName = null) {
    state.buttons = buttons
    state.remoteId = remoteId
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
    sendEvent(name: "source", value: sourceName ?: remoteId)
    log.info "${device.displayName}: ${buttons.size()} buttons set"
}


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

// Hubitat's standard "input" name is taken by the settings DSL, so the button key "input" is sent
// by inputSource(); pushButton("input") also works.

/* ================================ Helpers ================================ */

private boolean has(String name) { state.buttons?.containsKey(name) }

// true when the button name was sent
private boolean press(String name) {
    String code = state.buttons?.get(name)
    if (!code) { warnMissing(name); return false }
    def r = parent?.pressButton(state.remoteId, code, "${device.displayName} ${name}")
    if (r == false) return false        // not connected to the broker - already logged by the app
    sendEvent(name: "lastButton", value: name, isStateChange: true)
    if (txtEnable) log.info "${device.displayName}: ${name}"
    return true
}

private void warnMissing(String name) {
    log.warn "${device.displayName}: this remote has no '${name}' button (it has: ${state.buttons?.keySet()?.join(', ')})"
}
