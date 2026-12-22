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

if (shell("getprop ro.boot.qemu.avd_name")!="QingyanAssocLab" or
        shell("id -u")!="0" or shell("settings get global airplane_mode_on")!="1" or
        not shell("wm size").endswith("1080x2184") or not shell("wm density").endswith("420") or
        shell("settings get secure default_input_method")!=pkg+"/.QingyanService"):
    raise SystemExit("Requires offline, rooted QingyanAssocLab, default preview IME, 1080x2184/420")

def disk():
    root=ET.fromstring(shell("cat /data/user/0/"+pkg+"/shared_prefs/cloud.xml"))
    return (root.findtext("string[@name='personal']") or "").strip()

def screen():
    return ET.fromstring(subprocess.check_output(["adb","-s",serial,"exec-out","uiautomator","dump","/dev/tty"],timeout=25).decode().split("</hierarchy>")[0]+"</hierarchy>")

def tap(label):
    node=screen().find(f".//node[@package='{pkg}'][@text='{label}']")
    assert node is not None,label
    l,t,r,b=map(int,re.findall(r"\d+",node.get("bounds")))
    shell(f"input tap {(l+r)//2} {(t+b)//2}")

def home():
    shell(f"am force-stop {pkg}; am start -W -n {pkg}/.MainActivity; ime enable {pkg}/.QingyanService; ime set {pkg}/.QingyanService")
    time.sleep(.6)

def privacy():
    tap("输入与隐私")
    for _ in range(3):
        shell("sleep .6; input swipe 600 1770 600 410 380; sleep .6")
        if screen().find(".//node[@text='管理已学词']") is not None: break
    tap("管理已学词")

def pick(index):
    # Real key and candidate gestures, including nonzero touch duration.
    shell("input swipe 750 1820 750 1820 40; input swipe 805 1570 805 1570 40; "
          f"sleep .25; input tap {70+122*index} 1435; sleep 1")
    field=screen().find(f".//node[@package='{pkg}'][@class='android.widget.EditText']")
    assert field is not None and field.get("text").endswith("泥")

if disk(): raise SystemExit("Requires a fresh learning store")
home()
tap("点这里，试试轻言")
time.sleep(.7)
pick(1)
assert not disk()
pick(1)
assert "ni 2:泥" in disk()
shell("input tap 985 1825; sleep 1")
assert not disk()
home()
privacy()
assert screen().find(".//node[@text='选择要忘记的词']") is None
home()
tap("点这里，试试轻言")
time.sleep(.7)
pick(1)
pick(1)
home()
tap("点这里，试试轻言")
time.sleep(.7)
pick(0)
assert "ni 3:泥" in disk()
home()
privacy()
tap("泥")
tap("忘记 1 个词")
time.sleep(1)
assert not disk()
print("IME tap, confirmation, backspace, restart, promotion and settings deletion OK")
