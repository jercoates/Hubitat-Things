"""Builds the Skypane remote cards and a preview.html to look at them in a browser.
Button numbers come from each remote's buttonMap attribute in Hubitat.
Run:  python make_cards.py"""
import html as htmllib
import json
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))

CSS = "".join([
    "*{box-sizing:border-box}",
    ".wrap{height:100%;display:flex;flex-direction:column;padding:2.2vmin 4vmin 4vmin}",
    ".head{text-align:center;color:var(--muted,#a99fd0);font-size:1.9vh;letter-spacing:.08em;text-transform:uppercase;"
    "white-space:nowrap;overflow:hidden;text-overflow:ellipsis;margin-bottom:1vmin}",
    ".body{flex:1;min-height:0;display:flex}",
    ".col{flex:1;min-width:0;display:flex;flex-direction:column;align-items:center;justify-content:space-between}",
    ".col+.col{margin-left:5vmin;padding-left:5vmin;border-left:1px solid rgba(128,128,128,.25)}",
    ".row{width:100%;display:flex;justify-content:space-between;align-items:center}",
    "button{display:flex;align-items:center;justify-content:center;margin:0;padding:0;border:1px solid rgba(160,160,190,.28);"
    "background:rgba(160,160,190,.14);color:var(--text,#f3efff);font-family:inherit;font-weight:600;cursor:pointer;"
    "touch-action:manipulation;-webkit-tap-highlight-color:transparent}",
    "button:active{background:var(--accent,#8b5cf6);transform:scale(.95)}",
    "svg{width:46%;height:46%;fill:currentColor;pointer-events:none}",
    # sizes are tied to both height and width so circles stay round at any card shape
    ".rnd{width:8.6vh;height:8.6vh;max-width:21vw;max-height:21vw;border-radius:50%;font-size:2.1vh}",
    ".pill{width:30%;height:6vh;border-radius:6vh;font-size:2.1vh}",
    ".pow{background:#dc2626;border-color:#f87171;color:#fff}",
    ".pad{position:relative;width:36vh;height:36vh;max-width:84vw;max-height:84vw;border-radius:50%;"
    "background:rgba(160,160,190,.12);border:1px solid rgba(160,160,190,.28)}",
    ".pad button{position:absolute;background:transparent;border:0;border-radius:50%;width:31%;height:31%}",
    ".u{left:34.5%;top:1%}.d{left:34.5%;bottom:1%}.l{left:1%;top:34.5%}.r{right:1%;top:34.5%}",
    ".pad .ok{left:30%;top:30%;width:40%;height:40%;background:rgba(0,0,0,.28);border:2px solid var(--accent,#8b5cf6);font-size:2.8vh}",
    ".pad .ok:active{background:var(--accent,#8b5cf6)}",
    ".rock{width:10vh;height:25vh;max-width:25vw;border-radius:10vh;background:rgba(160,160,190,.14);"
    "border:1px solid rgba(160,160,190,.28);display:flex;flex-direction:column;align-items:center;overflow:hidden}",
    ".rock button{width:100%;height:38%;border:0;background:transparent;font-size:3.4vh}",
    ".rock button:active{background:var(--accent,#8b5cf6)}",
    ".rock span{height:24%;display:flex;align-items:center;font-size:1.8vh;letter-spacing:.1em;color:var(--muted,#a99fd0)}",
    ".stack{display:flex;flex-direction:column;justify-content:space-around;align-items:center;height:25vh}",
    ".bar{width:100%;display:flex;border-radius:6vh;overflow:hidden;border:1px solid rgba(160,160,190,.28);background:rgba(160,160,190,.14)}",
    ".bar button{flex:1;min-width:0;height:6.4vh;border:0;background:transparent;border-radius:0}",
    ".bar button:active{background:var(--accent,#8b5cf6)}",
    ".bar svg{height:42%;width:80%}",
    ".num{width:100%;display:flex;flex-direction:column;align-items:center}",
    ".num .row{justify-content:space-around;margin:.8vh 0}",
    ".num button{font-size:3vh}",
    ".sp{display:block;width:8.6vh;max-width:21vw}",
])


def svg(d):
    return '<svg viewBox="0 0 24 24"><path d="%s"/></svg>' % d


ICON = {
    "power": svg("M11 2h2v10h-2zM6.6 5.2L8 6.6A7 7 0 1 0 16 6.6l1.4-1.4A9 9 0 1 1 6.6 5.2z"),
    "up": svg("M12 7l8 9H4z"),
    "down": svg("M12 17l-8-9h16z"),
    "left": svg("M7 12l9-8v16z"),
    "right": svg("M17 12l-9 8V4z"),
    "mute": svg("M3 9h4l5-5v16l-5-5H3zM15 9.4l1.4-1.4 2.1 2.1L20.6 8 22 9.4 19.9 11.5 22 13.6 20.6 15l-2.1-2.1L16.4 15 15 13.6l2.1-2.1z"),
    "back": svg("M10 4L2 11l8 7v-4.5c6 0 9 1.800 11 6.500 0-7-3.500-11.500-11-12z"),
    "home": svg("M12 3l10 9h-3v9h-5v-6h-4v6H5v-9H2z"),
    "menu": svg("M4 5h16v2.6H4zM4 10.7h16v2.6H4zM4 16.4h16V19H4z"),
    "play": svg("M7 4l13 8-13 8z"),
    "pause": svg("M6 4h4v16H6zM14 4h4v16h-4z"),
    "stop": svg("M5 5h14v14H5z"),
    "ff": svg("M3 5l9 7-9 7zM12 5l9 7-9 7z"),
    "rw": svg("M21 5l-9 7 9 7zM12 5l-9 7 9 7z"),
}


# Commands Skypane sends by name. Skypane drops "push", so other buttons use setLevel:<button number>.
DIRECT = ("mute", "play", "pause", "stop", "on", "off")


class Remote:
    def __init__(self, numbers):
        self.n = numbers

    def command(self, key):
        number = self.n[key]   # fails loudly if the remote has no such button
        return key if key in DIRECT else "setLevel:%d" % number

    def btn(self, key, face, cls="rnd", label=None):
        cmd = self.command(key)
        return '<button type="button" class="%s" title="%s" data-cmd="dev:%s">%s</button>' % (
            cls, label or key, cmd, face)

    def pad(self):
        return ('<div class="pad">' + self.btn("up", ICON["up"], "u") + self.btn("left", ICON["left"], "l")
                + self.btn("ok", "OK", "ok") + self.btn("right", ICON["right"], "r")
                + self.btn("down", ICON["down"], "d") + "</div>")

    def rocker(self, plus, minus, name, top="+", bottom="−"):
        return ('<div class="rock">' + self.btn(plus, top, "t") + "<span>" + name + "</span>"
                + self.btn(minus, bottom, "b") + "</div>")

    def bar(self, items):
        return '<div class="bar">' + "".join(self.btn(k, ICON[i], "k") for k, i in items) + "</div>"


def row(*items):
    return '<div class="row">' + "".join(items) + "</div>"


def stack(*items):
    return '<div class="stack">' + "".join(items) + "</div>"


def col(*items):
    return '<div class="col">' + "".join(items) + "</div>"


def numbered(names):
    return {n: i + 1 for i, n in enumerate(names.split())}


TV = Remote(numbered(
    "power on off volumeUp volumeDown mute channelUp channelDown up down left right ok back home menu "
    "play pause stop fastForward fast_backward tv_av"))
AMP = Remote(numbered(
    "power on off volumeUp volumeDown mute up down left right ok back menu play pause fastForward fast_backward"))
LG = Remote(numbered(
    "power volumeUp volumeDown mute channelUp channelDown input up down left right ok back exit home menu info "
    "guide play pause stop fastForward rewind next previous record "
    "digit0 digit1 digit2 digit3 digit4 digit5 digit6 digit7 digit8 digit9"))


class Universal(Remote):
    """Sends the driver's fixed codes (setHue), so it works with any remote."""
    def command(self, key):
        return "setHue:%d" % self.n[key]


# must match the order of UNIVERSAL in linknlink-ir-remote.groovy
ANY = Universal(numbered(
    "power on off volumeUp volumeDown mute channelUp channelDown up down left right ok back exit home menu info "
    "guide input play pause stop fastForward rewind next previous record "
    "digit0 digit1 digit2 digit3 digit4 digit5 digit6 digit7 digit8 digit9"))


def tv_card():
    r = TV
    return col(
        row(r.btn("power", ICON["power"], "rnd pow"), r.btn("on", "On", "pill"), r.btn("off", "Off", "pill")),
        r.pad(),
        row(r.btn("back", ICON["back"]), r.btn("home", ICON["home"]), r.btn("menu", ICON["menu"])),
        row(r.rocker("volumeUp", "volumeDown", "VOL"),
            stack(r.btn("mute", ICON["mute"]), r.btn("tv_av", "TV/AV", "rnd", "TV/AV")),
            r.rocker("channelUp", "channelDown", "CH", ICON["up"], ICON["down"])),
        r.bar([("fast_backward", "rw"), ("play", "play"), ("pause", "pause"), ("stop", "stop"), ("fastForward", "ff")]),
    )


def amp_card():
    r = AMP
    return col(
        row(r.btn("power", ICON["power"], "rnd pow"), r.btn("on", "On", "pill"), r.btn("off", "Off", "pill")),
        row(r.btn("mute", ICON["mute"]), r.rocker("volumeUp", "volumeDown", "VOL"), r.btn("menu", ICON["menu"])),
        r.pad(),
        row('<span class="sp"></span>', r.btn("back", ICON["back"]), '<span class="sp"></span>'),
        r.bar([("fast_backward", "rw"), ("play", "play"), ("pause", "pause"), ("fastForward", "ff")]),
    )


def lg_card(r=LG):
    main = col(
        row(r.btn("power", ICON["power"], "rnd pow"), r.btn("input", "Input", "pill"), r.btn("info", "Info", "pill")),
        r.pad(),
        row(r.btn("back", ICON["back"]), r.btn("home", ICON["home"]), r.btn("menu", ICON["menu"])),
        r.bar([("rewind", "rw"), ("play", "play"), ("pause", "pause"), ("stop", "stop"), ("fastForward", "ff")]),
    )
    digits = [["digit1", "digit2", "digit3"], ["digit4", "digit5", "digit6"], ["digit7", "digit8", "digit9"]]
    pad = '<div class="num">' + "".join(row(*[r.btn(k, k[-1]) for k in line]) for line in digits)
    pad += row(r.btn("guide", "Guide"), r.btn("digit0", "0"), r.btn("exit", "Exit")) + "</div>"
    side = col(
        pad,
        row(r.rocker("volumeUp", "volumeDown", "VOL"), r.btn("mute", ICON["mute"]),
            r.rocker("channelUp", "channelDown", "CH", ICON["up"], ICON["down"])),
    )
    return main + side


# id, name, description, body, grid size, preview pixel size
CARDS = [
    ("remote-tv", "TV remote", "A remote for the imported TV.", tv_card(), (3, 8), (330, 720)),
    ("remote-amplifier", "Amplifier remote", "A remote for the imported amplifier.", amp_card(), (3, 8), (330, 720)),
    ("remote-lg-tv", "LG TV remote", "A remote for the LG TV, with a number pad.", lg_card(), (6, 8), (660, 720)),
    ("remote-universal-tv", "Universal TV remote", "Works with any LinknLink IR Remote (driver 1.1.0+).",
     lg_card(ANY), (6, 8), (660, 720)),
]
NAMES = {"remote-tv": "TV", "remote-amplifier": "Amplifier", "remote-lg-tv": "Main LG TVs", "remote-universal-tv": "Any remote"}

def used_commands(markup):
    return sorted(set(re.findall(r'data-cmd="dev:([A-Za-z]+)', markup)))


frames = []
for card_id, name, about, body, size, px in CARDS:
    markup = '<div class="wrap"><div class="head">{{dev.name}}</div><div class="body">' + body + "</div></div>"
    out = {
        "id": card_id, "name": name, "version": "1.0.1" if card_id == "remote-universal-tv" else "1.0.2", "author": "jercoates",
        "description": about, "tier": "template", "size": {"w": size[0], "h": size[1]},
        "slots": [{"key": "dev", "label": "Remote", "attributes": ["switch"], "commands": used_commands(markup)}],
        "settings": [], "html": markup, "css": CSS, "js": "",
    }
    with open(os.path.join(HERE, card_id + ".json"), "w", encoding="utf-8") as f:
        json.dump(out, f, indent=1, ensure_ascii=False)
    print(card_id, len(markup), "html,", len(CSS), "css characters")

    doc = ("<!doctype html><meta charset='utf-8'><style>html,body{margin:0;height:100%;background:transparent;"
           "color:#f3efff;font:16px system-ui,sans-serif}" + CSS + "</style>"
           + markup.replace("{{dev.name}}", NAMES[card_id]))
    frames.append("<iframe width='%d' height='%d' srcdoc=\"%s\"></iframe>" % (px[0], px[1], htmllib.escape(doc, quote=True)))

with open(os.path.join(HERE, "preview.html"), "w", encoding="utf-8") as f:
    f.write("<!doctype html><meta charset='utf-8'><title>Remote cards preview</title>"
            "<style>body{margin:0;padding:20px;background:#17132b;display:flex;flex-wrap:wrap;gap:20px}"
            "iframe{border:1px solid #3b3460;border-radius:18px;background:#221c3d}</style>" + "".join(frames))
