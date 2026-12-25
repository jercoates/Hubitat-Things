# Hubitat Things

Hubitat Elevation drivers and apps by Jeremy Coates (namespace `jercoates`).

| What | Files | Status |
|---|---|---|
| [Aeotec HEM Gen2 Dual Clamp](#aeotec-hem-gen2-dual-clamp) | `drivers/aeotec-hem-gen2-dual.groovy` | Per-leg readings verified on hardware; rollups (1.1.0) not yet run |
| [LinknLink eMotion Ultra / Pro + IR remotes](#linknlink-emotion-ultra--ir-remotes) | `apps/linknlink-device-service.groovy`, `drivers/linknlink-mqtt-listener.groovy`, `drivers/linknlink-emotion-ultra.groovy`, `drivers/linknlink-ir-remote.groovy` | Tested on real hardware (eMotion Ultra) on a production hub; eMotion Pro untested |

## Installing code (any of these)

**Drivers:** Drivers Code → New Driver → paste the file → Save.
**Apps:** Apps Code → New App → paste the file → Save.

---

# Aeotec HEM Gen2 Dual Clamp

Driver for the Aeotec / Aeon Labs Home Energy Meter **Gen2 (DSB28)**, 2-clamp version. It reports each leg separately, plus daily and monthly kWh totals.

## Install
**Manual:** Drivers Code → New Driver → paste `drivers/aeotec-hem-gen2-dual.groovy` → Save. On the meter's device page set Type to **Aeotec HEM Gen2 Dual Clamp** → Save Device → Save Preferences → Configure.

**Hubitat Package Manager:** Install → From a URL → `https://raw.githubusercontent.com/jercoates/Hubitat-Things/main/packageManifest-aeotec.json`

Recommended: Device Info → **Event history size** ≈ 400 so a full year of daily totals is kept.

## Attributes
| Attribute | Meaning |
|---|---|
| `power`, `energy` | Whole house W / kWh (meter counter) |
| `power1`, `power2` | Leg 1 / leg 2 W |
| `energy1`, `energy2` | Leg 1 / leg 2 kWh (meter counter) |
| `energyToday`, `energyYesterday`, `energyThisMonth`, `energyLastMonth` | Whole-house rollups |
| `energy1…`, `energy2…` (same four) | Per-leg rollups |

## Commands
- **Configure**: sends report settings to the meter
- **Refresh**: polls all readings
- **Reset Energy**: zeroes the meter's kWh counters and the Today/ThisMonth rollups
- **Create Children / Remove Children**: optional per-leg child devices (Generic Component Energy Meter)

## Preferences
- Group 1/2/3 report masks (params 101–103) and intervals (111–113). Defaults: watts every 30 s (mask 772), kWh every 300 s (mask 6152).
- Change-triggered reporting (params 3–6), off by default.
- Max watts filter (drops Gen2 garbage readings).
- Child devices, description text and debug logging.

### Report mask bits (Gen2)
4 = W whole · 8 = kWh whole · 256 = W clamp 1 · 512 = W clamp 2 · 2048 = kWh clamp 1 · 4096 = kWh clamp 2

## Notes
- Gen2 does not report voltage or current.
- Rollups count the change between readings, so meter resets don't corrupt totals. The day rolls at 00:00:05, the month on the 1st.

## Changelog
- **1.1.2** (2026-12-12): if the meter stops sending its own whole-house readings (seen on real hardware), whole-house power, energy, Today and This Month are calculated from clamp 1 + clamp 2. The meter's own values are used again as soon as they return.
- **1.1.1** (2026-11-25): negative kWh readings are ignored, so they can no longer inflate totals. Day/month rollover now checks the date on every report, so a missed midnight job (hub down) no longer merges two days or months.
- **1.1.0** (2026-11-22): daily/monthly kWh rollups, Reset Energy clears rollups, `updated()` clears stale scheduled jobs.
- **1.0.0** (2026-11-22): initial version with per-leg W/kWh, configurable report groups, spike filter and optional child devices.

---

# LinknLink eMotion Ultra + IR remotes

Connects the **LinknLink eMotion Ultra** (60 GHz mmWave presence sensor with temperature, humidity, light and an IR blaster) and the **eMotion Pro** (24 GHz, same features; temperature/humidity with LinknLink's add-on) to Hubitat:

- **Sensors over MQTT:** presence, 4 zones, people counts, temperature, humidity, lux, Wi-Fi signal, plus the Ultra's settings.
- **Full IR remotes:** each remote (TV, soundbar, fan, AC…) becomes its own Hubitat device. **Every button is a command**, usable from dashboards, Rule Machine and webCoRE.
- Before a remote is created, you test its codes against your real device, because brands and models use different codes.

Structure follows Albert Mulder's InvisOutlet Device Service ([almulder/Hubitat-Drivers](https://github.com/almulder/Hubitat-Drivers)).

## The four pieces (install all four)

| File | Type | What it does |
|---|---|---|
| `apps/linknlink-device-service.groovy` | App | Broker settings, picks which eMotion sensors (Ultra/Pro) become devices, and the **Add a remote** wizard |
| `drivers/linknlink-mqtt-listener.groovy` | Driver | The one MQTT connection to the broker. The app creates it automatically. |
| `drivers/linknlink-emotion-ultra.groovy` | Driver | One device per eMotion Ultra: sensors, settings and the IR blaster |
| `drivers/linknlink-ir-remote.groovy` | Driver | One device per IR remote: every button is a command |

## What you need
- An MQTT broker the sensor publishes to. In the LinknLink app: device → ⋯ → **MQTT Connection**, enter the broker, and check it says Connected.
- For IR: the Ultra must be **unlocked** in the LinknLink app (device settings → unlock / local control), and it needs a fixed IP address (a DHCP reservation).
- The Ultra and Hubitat must be able to reach each other on the network: MQTT to the broker, and UDP port 80 from Hubitat to the Ultra for IR.

## Setup
1. Install the code, either way:
   - **Hubitat Package Manager:** Install → From a URL → `https://raw.githubusercontent.com/jercoates/Hubitat-Things/main/packageManifest-linknlink.json`
   - **Manual:** add the 3 drivers (Drivers Code) and the app (Apps Code).
2. Apps → Add User App → **LinknLink Device Service**.
3. Enter the broker IP, port, username and password and press **Save and connect**. Reopen the page after a few seconds: the Listener line should say connected. (On a brand-new install the page may ask you to press **Done** once first.)
   - Using Hubitat's built-in broker? The password is on Integrations → MQTT Export Integration.
4. **Choose sensors:** tick your sensor(s), pick each one's **Model** (eMotion Ultra or eMotion Pro), type its IP address (needed for IR), and press **Save sensors**. A device is created for each one.
   - Ultras are found from their MQTT messages. If none is listed, wait a minute and open Choose sensors again, or restart the Ultra so it announces itself.
   - Give each Ultra a fixed IP (a DHCP reservation in your router) so the IP you typed stays right.

## eMotion Ultra device

| Attribute | Meaning |
|---|---|
| `motion` / `presence` | Anyone in the sensor's area |
| `zone1`…`zone4` | Each drawn zone: active / inactive / not configured |
| `targetCount`, `fencedCount`, `zone1Count`…`zone4Count` | People counts |
| `temperature`, `humidity`, `illuminance`, `rssi` | Environment and Wi-Fi signal |
| `healthStatus` | online / offline (no messages for a while) |
| `model` | The model picked in the app |
| `parts` | The sensors this unit has actually reported, e.g. `radar, light, temperature/humidity` |
| `irStatus`, `lastIr`, `learnStatus` | IR blaster status |
| `xMin`…`zMax`, `reverseXAxis`, thresholds, intervals | The Ultra's current settings |

**Commands:** Refresh (re-reads current values from the Ultra), `sendIrCode(hex)`, `learnIr`, `setDetectionRange(axis, min, max)`, `setReverseXAxis`, `setTargetCoordinatesUpload`, `setTempThreshold`, `setHumidityThreshold`, `setLuxThreshold`, `setTempHumidityInterval`, `setLuxInterval`.

**Preferences:** Ultra IP address (for IR), info logging, debug logging (turns off after 30 min).

Zones are drawn in the LinknLink phone app. Hubitat shows them but can't draw them.

## Adding a remote

In the app: **➕ Add a remote**. It has 4 pages, and **Next** always goes forward:

1. **What is it:** device type and brand. The codes come from [Flipper-IRDB](https://github.com/Lucaslhm/Flipper-IRDB). If your brand isn't there, switch to the second database, [IRDB](https://github.com/probonopd/irdb). If your device isn't in either, choose "I'll teach the buttons from its own remote".
2. **One test:** the brand's code files are grouped by the codes they actually use (for LG TVs, 35 of 37 models share Group A). Press **Test Power** on a group. If your device reacts, pick that group. **Nothing is sent unless you press a Test button.**
3. **Your buttons:** every button of that group is already included. Test any of them, switch on **leave out** for any that don't work, and add missing buttons by:
   - **Teach it:** type a name, press Teach, then within 30 s press that button on the real remote, aimed at the Ultra.
   - **Paste a code:** Broadlink hex, Pronto hex, or raw timings in µs.
4. **Name it:** **Next** creates the remote and shows a link to it.

To change a remote later, open it from the app's main page. That opens the same button page, and Next updates the existing remote instead of making a new one.

## Importing remotes you already made in the LinknLink phone app

If you've already built a remote in the LinknLink phone app, you don't have to rebuild it: the eMotion announces it over MQTT and Hubitat can copy it. Hubitat only sends the button's **name** (for example `mute`); the eMotion keeps the IR codes and sends them itself, so there's nothing to test, learn or paste. The Hubitat remote uses the same driver as the database remotes, so on/off, volume, channel and `push(n)` work the same.

**1. Make the remote in the phone app the "Home Assistant" way.** When you add a remote in the LinknLink phone app it asks how it will be used: for the app or for Home Assistant. Choose the **Home Assistant** option. The phone app then syncs the remote to the gateway (the eMotion), which publishes each button over MQTT. A remote made the "app only" way isn't announced, so Hubitat can't see it. Wait for the sync to finish before going on.

**2. Make the eMotion announce its remotes.** The eMotion announces a remote only when it's created and each time it connects to the broker, and the broker doesn't keep the announcement. If you made the remote before the Hubitat app was running (or Hubitat didn't hear it), do an **MQTT reset**:
1. In the LinknLink phone app open the eMotion → **⋯** → **MQTT Connection**.
2. Press **Save** without changing anything, then reopen it and check it says **Connected**. The eMotion goes quiet for a few seconds, then announces its sensors and every remote again.

(Renaming a remote in the phone app does **not** make it announce again. Power-cycling the eMotion also works.)

**3. Import in Hubitat.** In the app: **Import remotes from the LinknLink phone app**, tick the remotes, press **Import / update the ticked remotes**. Each one becomes a device named after the phone-app remote (rename it freely). Pressing a button on it sends `home/<remote id>/press_command` with the button's name.

To refresh a remote after you change its buttons in the phone app: press **Clear Catalog** on the MQTT Listener device, do the MQTT reset (step 2), then import again. The app never deletes imported remotes; to remove one, use Remove device.

**If the list says "None heard yet":** check the Listener says connected, that the remote was made the Home Assistant way, and repeat the MQTT reset. Turning on **Log every LinknLink MQTT message** on the Listener (it turns itself off after 30 minutes) shows what the eMotion announces.

## IR Remote device

**Using it:**
- **Device page:** every button is a command tile. Click it to send.
  `On`, `Off`, `Power`, `Volume Up/Down`, `Mute`, `Channel Up/Down`, `Input Source`, `Up`, `Down`, `Left`, `Right`, `Ok`, `Back`, `Exit`, `Home`, `Menu`, `Guide`, `Show Info`, `Play`, `Pause`, `Play Pause`, `Stop`, `Fast Forward`, `Rewind`, `Next`, `Previous`, `Record`, `Digit` (0–9).
- **Any other button** (Netflix, HDMI 1, Red, …): **Push Button** with its name, exactly as listed in the `buttons` attribute.
- **By number:** **Push** with the number from the `buttonMap` attribute, which also makes button tiles work.
- **Rule Machine / webCoRE:** pick the remote and run any command, e.g. `volumeUp`, `ok`, `pushButton("Netflix")`, `push(66)`.
- **As a switch:** `on`/`off` use the discrete Power On/Off codes when the remote has them. With only a Power toggle, on/off skip sending if the switch already shows that state. The state is then a best guess, because IR can't report back.

| Attribute | Meaning |
|---|---|
| `switch` | on / off (see above) |
| `buttons` | Every button this remote has |
| `buttonMap` | Button number → name, for `push(n)` |
| `numberOfButtons`, `pushed` | PushableButton |
| `lastButton` | Last button sent |
| `blaster` | Which Ultra sends it |

A standard command the remote has no code for logs a warning and does nothing.

## Safeguards (no log spam, no loops)
- MQTT reconnects back off from 30 s to 10 min. The backoff only resets after 5 minutes of stable connection, so a broker that keeps dropping the connection can't cause a reconnect loop.
- Duplicate MQTT messages are dropped. Events only fire when a value changes.
- IR: one retry for login and one resend at most. Commands older than 15 s are dropped instead of sent late. Error handlers never retry by themselves.
- Repeating errors and warnings are limited to one every 10 minutes (or once until things recover).
- Code downloads run at most 4 at a time, and a failed download is retried only when you press "Check again".
- Debug and raw-message logging turn themselves off after 30 minutes.

## Known limits
- The eMotion Pro is a different, simpler sensor than the Ultra, and this package hasn't been tested on a real Pro. Pro support is built from LinknLink's published specs and may be incomplete. The battery eMotion Air (Bluetooth/Zigbee) isn't covered.
- RC5/RC6 codes always use toggle bit 0. A few devices ignore a repeated press because of it; teach that button from the real remote instead.
- The Test page shows at most 6 code groups per brand.
- Flipper-IRDB browsing uses GitHub's API, which allows 60 requests an hour without login. Browsing many brands quickly can hit that limit for an hour.
- The Ultra only publishes presence, zone and count changes, so a newly made device reads its current values from the Ultra's web page (needs the IP).
- Imported phone-app remotes (below) only work while the eMotion that holds them is online, and a button deleted in the phone app stays on the Hubitat remote until you clear the catalog and import again.

## Changelog
- **1.3.0** (2026-12-24): the IR Remote has a `setHue(code)` command that presses a button by a fixed code that's the same on every remote. It powers the [universal Skypane card](skypane-cards/), which works with any remote without editing.
- **1.2.1** (2026-12-23): the IR Remote has a `setLevel(n)` command that presses button n, for dashboards (such as Skypane cards) that won't send `push(n)`.
- **1.2.0** (2026-12-11): **Import remotes from the LinknLink phone app.** Remotes you build in the phone app are announced by the eMotion over MQTT; open the app → *Import remotes from the LinknLink phone app*, tick them, and each becomes a Hubitat remote. A press sends only the button's name; the eMotion sends its own stored code. If a remote isn't listed, re-save the eMotion's *MQTT Connection* in the phone app so it announces again. The existing code-database way is unchanged. (Listener 1.0.3, app 1.2.0.)
- **1.1.2** (2026-11-25): saving the app no longer reconnects MQTT unless the broker settings changed; Refresh respects the reconnect wait; editing a remote keeps its button numbers; a code file that keeps failing no longer blocks its brand; double-clicking Next can't make two remotes; `parts` fills in on older devices; a remote's switch no longer changes when the send failed, so it can be retried.
- **1.1.1** (2026-11-25): the app never deletes sensor devices by itself. Unticking a sensor in Choose sensors only stops managing it; to delete one, use Remove device on its device page.
- **1.1.0** (2026-11-25): eMotion Pro support with a Model picker per sensor; `model` and `parts` attributes. Save and connect / Save sensors buttons, so setup goes forward without pressing Done and coming back in. Unique MQTT client id per hub. Zones drawn after the sensor connected now show up.
- **1.0.0** (2026-11-24): initial version. App, MQTT Listener, eMotion Ultra and IR Remote.

# LinknLink Remote Import (standalone, UNTESTED)

> **Untested.** This is a small separate package for people who only want their LinknLink phone-app remotes in Hubitat, for example with an **eRemote** (LinknLink's IR universal remote). The same idea is verified on an eMotion Ultra in the full LinknLink package above, but the eRemote's messages are assumed to match and have **not** been tried. It is not in `repository.json` (the Package Manager search list) until someone confirms it works.
>
> Already using the full LinknLink package? Use its **Import remotes from the LinknLink phone app** page instead. Don't install both on the same broker unless you want two connections.

| File | Type | What it does |
|---|---|---|
| `apps/linknlink-remote-import.groovy` | App | Broker settings and the import page |
| `drivers/linknlink-remote-listener.groovy` | Driver | The MQTT connection; remembers the remotes it hears about. The app creates it. |
| `drivers/linknlink-app-remote.groovy` | Driver | One device per imported remote: every button is a command |

## Install (try it before it's listed)
Hubitat Package Manager → Install → **From a URL** → `https://raw.githubusercontent.com/jercoates/Hubitat-Things/main/packageManifest-linknlink-remotes.json`. Or add the two drivers and the app by hand.

## Use
1. In the LinknLink phone app: device → ⋯ → **MQTT Connection**, enter your broker, check it says Connected.
2. Make the remote in the phone app the **Home Assistant** way (the phone app asks how the remote will be used).
3. Hubitat: Apps → Add User App → **LinknLink Remote Import**. Enter the broker, press **Save and connect**, reopen after a few seconds (the listener line should say connected).
4. If the remote isn't listed under *Import remotes*: do the **MQTT reset**: phone app → device → ⋯ → MQTT Connection → **Save** without changing anything → check Connected. The device announces its remotes again. Reopen the Hubitat page.
5. Tick the remotes, press **Import / update the ticked remotes**. Each becomes a Hubitat device; every button is a command, and `push(n)` / Button tiles work.

## If it doesn't work (please report)
On the **LinknLink Remote Listener** device, turn on **Log every LinknLink announcement**, press **Disconnect** then **Connect** (it only reads everything after it reconnects), do the MQTT reset in the phone app, and send the `ANNOUNCE` lines from Logs (remove your broker password if it appears). It switches itself off after 30 minutes.

## Changelog
- **0.1.0** (2026-12-11): first standalone version. Untested on an eRemote.
