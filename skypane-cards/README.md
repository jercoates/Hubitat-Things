# Skypane remote cards (optional)

Remote control cards for [Skypane](https://github.com/almulder/Skypane) dashboards, made for remotes created by the LinknLink package in this repo. You don't need them to use the drivers, and they aren't part of Package Manager.

| File | Layout | Size | Status |
|---|---|---|---|
| `remote-universal-tv.json` | **Any remote** (needs IR Remote driver 1.1.0+, no editing) | 6 x 8 | Works on a real tablet panel with two remotes |
| `remote-lg-tv.json` | LG TV with number pad | 6 x 8 | Works on a real tablet panel |
| `remote-amplifier.json` | Amplifier | 3 x 8 | Works on a real tablet panel |
| `remote-tv.json` | TV remote imported from the phone app | 3 x 8 | Not confirmed on a panel |

## Check the button numbers first

The universal card works by button name, so you can skip this section for it. A button your remote doesn't have does nothing.

**The other cards use the button numbers of my remotes. Yours may differ, so a button could send the wrong command.**

Open your IR Remote device in Hubitat and compare its `buttonMap` attribute with the lists in `make_cards.py` (`TV`, `AMP` and `LG`; the first name is button 1, the second is button 2, and so on). If they differ, edit the lists and run:

```
python make_cards.py
```

That rewrites the card files, plus a `preview.html` you can open in a browser to check the layout.

`mute`, `play`, `pause`, `stop`, `on` and `off` are sent by name, so their numbers don't matter. The device needs to have those commands.

## Install

1. Update the LinknLink package to 1.3.0 or later. Skypane refused `push(n)` in my testing, so the cards use `setLevel(n)` for numbered buttons, and the universal card uses `setHue(code)`. After updating, Skypane may take a minute to notice the new commands.
2. Add the card's `.json` file on the **Cards** page in Skypane Manager.
3. Put the card on a page and pick your remote device for its **Remote** slot.

If a button does nothing, look at the panel's log in Skypane (**Logs** in the Display settings).
