#!/usr/bin/env python3
# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Run one fixed typing trace against the already selected keyboard on a dedicated test AVD."""
import csv
import json
import os
from pathlib import Path
import re
import subprocess
import sys

base = Path(__file__).resolve().parent
serial = os.environ["ANDROID_SERIAL"]
if not re.fullmatch("emulator-[0-9]+", serial):
    raise SystemExit("An emulator is required")


def shell(*args):
    return subprocess.check_output(["adb", "-s", serial, "shell", *args], text=True, timeout=210).strip()


if shell("getprop", "ro.boot.qemu.avd_name") != "QingyanMitLab":
    raise SystemExit("Wrong test AVD")
if not shell("wm", "size").endswith("1080x2184") or not shell("wm", "density").endswith("420"):
    raise SystemExit("Check display geometry")
layouts = {
    "light26": ["26", "66,1562,105.4", "118,1698,105.4", "224,1834,105.4", "540,1969", "988,1834"],
    "light9": ["9", "282,1562,244.5", "282,1698,244.5", "282,1834,244.5", "527,1969", "980,1562"],
    "previous26": ["26", "61,1642,106.35", "114,1798,106.35", "221,1953,106.35", "570,2100", "993,1953"],
    "previous9": ["9", "151,1642,285", "151,1798,285", "151,1953,285", "570,2100", "966,1642"],
    "wx26": ["26", "59,1553,106.8", "112,1710,106.8", "219,1870,106.8", "530,2027", "1002,1870"],
    "wx9": ["9", "315,1557,226", "315,1711,226", "315,1867,226", "539,2023", "978,1557"],
    "baidu26": ["26", "62,1612,106.35", "115,1770,106.35", "221,1926,106.35", "540,2087", "997,1926"],
    "baidu9": ["9", "305,1613,234", "305,1770,234", "305,1926,234", "540,2081", "982,1613"],
    "sogou26": ["26", "60,1597,106.67", "113,1757,106.67", "220,1917,106.67", "540,2075", "994,1917"],
    "sogou9": ["9", "306,1597,234", "306,1757,234", "306,1917,234", "540,2075", "987,1597"],
    "fcitx": ["26", "54,1610,108", "108,1775,108", "216,1930,108", "570,2100", "998,1930"],
}
services = {
    "light": "org.qingyan.ink/.QingyanService",
    "previous": "org.qingyan.ink/.QingyanService",
    "fcitx": "org.fcitx.fcitx5.android/.input.FcitxInputMethodService",
    "wx": "com.tencent.wetype/.plugin.hld.WxHldService",
    "baidu": "com.baidu.input/.ImeService",
    "sogou": "com.sohu.inputmethod.sogou/.SogouIME",
}
layout, tick = sys.argv[1], int(sys.argv[2])
if layout not in layouts or not 0 <= tick <= 1000:
    raise SystemExit("Invalid layout or key delay")
expected_ime = services[layout.rstrip("269")]
if shell("settings","get","global","airplane_mode_on") != "1" or "Active default network: none" not in shell("dumpsys","connectivity"):
    raise SystemExit("The test AVD must be offline")
if shell("settings", "get", "secure", "default_input_method") != expected_ime:
    raise SystemExit("Select the intended IME and layout before starting")
suite = sys.argv[3] if len(sys.argv)>3 else "regular"
if suite not in ("regular","heldout","fast"):
    raise SystemExit("Suite: regular, heldout or fast")
fixture = "heldout.txt" if suite == "heldout" else "cases.txt"
cases = [line.split() for line in (base/fixture).read_text().splitlines()]
if suite == "fast":
    cases = [case for case in cases if case[0] == "编辑"]
keys = ",".join(case[1] for case in cases)
if layouts[layout][0] == "9":
    keys = keys.translate(str.maketrans("abcdefghijklmnopqrstuvwxyz","22233344455566677778889999"))
if not re.fullmatch("[a-z2-9,_-]+", keys):
    raise SystemExit("Invalid trace")
params = dict(zip(["mode","r1","r2","r3","space","del"], layouts[layout]))
params.update(words=keys,ms=str(tick),pre="85",post="185",gap="100")
config = [part for k,v in params.items() for part in ("-e", k, v)]
log = shell("am", "instrument", "-w", "-r", *config, "lab.qymit.trace/.Replay")
rows = [line.split("row=",1)[1].split("\t") for line in log.splitlines() if "row=" in line]
if len(rows) != len(cases):
    raise SystemExit("Incomplete trace\n"+log[-300:])
writer = csv.writer(sys.stdout)
writer.writerow(["group","keys","target","actual","state","match"])
for i, (case, row) in enumerate(zip(cases, rows)):
    index, code, value, state, _ = row
    assert int(index) == i + 1 and code == keys.split(",")[i]
    actual = json.loads(value)
    writer.writerow([case[0],code,case[2],actual,state,actual == case[2] and state=="ok"])
