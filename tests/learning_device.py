# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Opt-in, disposable Android 14 AVD only. Never clears user data."""
import os, re, subprocess, time
import xml.etree.ElementTree as ET

serial=os.environ.get("ANDROID_SERIAL","")
if not re.fullmatch(r"emulator-\d+",serial):
    raise SystemExit("Select the disposable emulator")
pkg="org.qingyan.ink"

def shell(cmd):
    return subprocess.check_output(["adb","-s",serial,"shell",cmd],timeout=25,text=True).strip()

if (shell("getprop ro.boot.qemu.avd_name") not in ("QingyanAssocLab", "QingyanMenu") or
        shell("id -u")!="0" or shell("settings get global airplane_mode_on")!="1" or
        not shell("wm size").endswith("1080x2184") or not shell("wm density").endswith("420") or
        shell("settings get secure default_input_method")!=pkg+"/.QingyanService"):
    raise SystemExit("Requires offline, rooted QingyanAssocLab or QingyanMenu, default preview IME, 1080x2184/420")

def disk():
    root=ET.fromstring(shell("cat /data/user/0/"+pkg+"/shared_prefs/cloud.xml"))
    return (root.findtext("string[@name='personal']") or "").strip()

def screen():
    return ET.fromstring(subprocess.check_output(["adb","-s",serial,"exec-out","uiautomator","dump","/dev/tty"],timeout=25).decode().split("</hierarchy>")[0]+"</hierarchy>")

def tap(label=None):
    match="@class='android.widget.EditText'" if label is None else f"@text='{label}'"
    node=screen().find(f".//node[@package='{pkg}'][{match}]")
    assert node is not None,label
    l,t,r,b=map(int,re.findall(r"\d+",node.get("bounds")))
    shell(f"input tap {(l+r)//2} {(t+b)//2}")

def home():
    shell(f"am force-stop {pkg}; am start -W -n {pkg}/.MainActivity; ime enable {pkg}/.QingyanService; ime set {pkg}/.QingyanService")
    time.sleep(.6)

def privacy():
    shell("input swipe 600 1770 600 410 380; sleep .6")
    tap("学习与隐私")
    time.sleep(.6)
    tap("管理已学词")

def pick(index):
    # Single characters are intentionally excluded from code-frequency learning.
    # With the bundled v8 lexicon, bei'jing starts with 北京、备降、被禁、背景.
    points=[(648,1820),(270,1568),(808,1568),(750,1705),(806,1568),(698,1820),(540,1705)]
    press="; ".join(f"input swipe {x} {y} {x} {y} 40" for x,y in points)
    shell(press+f"; sleep .25; input tap {[86,255,418,575][index]} 1435; sleep 1")
    field=screen().find(f".//node[@package='{pkg}'][@class='android.widget.EditText']")
    assert field is not None and field.get("text").endswith("背景"), index
    print(f"Confirmed 背景 at #{index+1}",flush=True)

if disk(): raise SystemExit("Requires a fresh learning store")
home()
tap()
time.sleep(.7)
pick(3)
assert not disk()
pick(3)
assert "beijing 2:背景" in disk()
shell("input tap 985 1825; sleep 1")
assert not disk()
home()
privacy()
assert screen().find(".//node[@text='选择要忘记的词']") is None
home()
tap()
time.sleep(.7)
pick(3)
pick(3)
home()
tap()
time.sleep(.7)
pick(1)
assert "beijing 3:背景" in disk()
home()
tap()
time.sleep(.7)
pick(0)
assert "beijing 4:背景" in disk()
home()
privacy()
tap("背景")
tap("忘记 1 个词")
time.sleep(1)
assert not disk()
print("IME tap, confirmation, backspace, restart, promotion and settings deletion OK")
