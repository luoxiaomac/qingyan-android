# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Settings smoke test on a dedicated offline Android 14 AVD. No private inputs or API calls."""
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

serial = os.environ.get("ANDROID_SERIAL", "")
if not re.fullmatch(r"emulator-\d+", serial):
    raise SystemExit("Select the disposable QingyanMenu AVD")
package = "org.qingyan.ink"
service = package + "/.QingyanService"
folder = Path(__file__).resolve().parents[1] / "build/settings-lab"

def adb(*args):
    return subprocess.check_output(["adb", "-s", serial, *args], timeout=30)

def shell(command):
    return adb("shell", command).decode().strip()

if (shell("getprop ro.boot.qemu.avd_name") != "QingyanMenu"
        or shell("settings get global airplane_mode_on") != "1"
        or shell("settings get global wifi_on") == "1"
        or not shell("wm size").endswith("1080x2240")
        or not shell("wm density").endswith("440")
        or shell("settings get secure default_input_method") != service):
    raise SystemExit("Use offline QingyanMenu only, 1080x2240/440 dpi, clean full build selected")
folder.mkdir(exist_ok=True, parents=True)
launcher = f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {package}/.MainActivity"

def inspect(*labels, shot=None):
    time.sleep(.55)
    if shot:
        (folder / (shot+".png")).write_bytes(adb("exec-out","screencap","-p"))
    raw = adb("exec-out","uiautomator","dump","/dev/tty")
    tree = ET.fromstring(raw.split(b"</hierarchy>")[0]+b"</hierarchy>")
    nodes = [n for n in tree.iter("node") if n.get("package")==package]
    for label in labels:
        assert match(nodes, label) is not None, label
    return nodes

def match(nodes, prefix):
    return next((n for n in nodes if (n.get("text") or n.get("content-desc") or "").startswith(prefix)), None)

def tap(nodes, prefix):
    node = match(nodes, prefix)
    assert node is not None, prefix
    l,t,r,b = map(int,re.findall(r"\d+", node.get("bounds")))
    shell(f"input tap {(l+r)//2} {(t+b)//2}")

def back(count=1):
    for _ in range(count):
        shell("input keyevent 4; sleep .45")

# Only the emulator configuration changes, never accept system terms or enter personal data.
shell(f"am force-stop {package}; ime disable {service}; {launcher}")
try:
    ui = inspect("去系统设置开启","为什么系统会提示",shot="welcome")
    assert not any(n.get("class")=="android.widget.EditText" for n in ui)
    tap(ui,"为什么系统会提示")
    inspect("开启输入法前",shot="permission-info")
    back()
    shell(f"ime enable {service}")
    ui = inspect("选择轻言输入法",shot="choose")
    tap(ui,"选择轻言输入法")
    time.sleep(.8)
    assert "mInputMethodMenu" in shell("dumpsys input_method") or "InputMethod" in shell("dumpsys window windows")
    back()
    inspect("选择轻言输入法")
finally:
    shell(f"ime enable {service}; ime set {service}")
ui = inspect("换输入法","点这里，输入 nihao","九键拼音",shot="home")
tap(ui, "九键拼音")
try:
    ui = inspect("点这里，按 64426",shot="nine")
finally:
    tap(ui,"全拼 26 键")
print("Setup, system picker cancellation and 26/9 switch OK",flush=True)
tap(inspect("找设置"),"找设置")
time.sleep(.9)
shell("input text emoji")
tap(inspect("词语和表情联想",shot="search"),"词语和表情联想")
inspect("联想表情","联想颜文字",shot="typing")
back()
# Explicit activity starts make the rest independent of keyboard show/hide state.
def page(index):
    shell(f"am start -W -n {package}/.MainActivity --ei section {index}")
page(6)
tap(inspect("按键手感","试打",shot="feedback"),"试打")
inspect("试试刚改好的键盘",shot="try")
assert "mInputShown=true" in shell("dumpsys input_method")
back(2)
page(3)
ui = inspect("实时听写","智能整理","完全离线","没有密钥",shot="voice")
tap(ui,"没有密钥")
tap(inspect("备用线路","下载并启用离线听写",shot="offline"),"备用线路")
inspect("镜像  ·  hf-cdn.sufy.com","镜像  ·  hf-mirror.com","原站  ·  huggingface.co","导入本地",shot="mirrors")
back(2)
tap(inspect("智能整理"),"智能整理")
ui = inspect("如何获取密钥","用光标前文辅助整理",shot="cleanup")
assert match(ui,"用光标前文辅助整理").get("checked")=="false"
tap(ui,"如何获取密钥")
inspect("获取密钥 · DeepSeek","打开官方平台",shot="help")
back(2)
tap(inspect("实时听写"),"实时听写")
inspect("腾讯混元","如何获取密钥",shot="cloud")
back()
print("Search, trial, three voice options, mirrors and disabled context sharing OK",flush=True)
page(2)
ui = inspect("翻译偏好","连接翻译服务","如何获取密钥",shot="translate")
tap(ui,"如何获取密钥")
inspect("获取密钥 · Google","打开官方平台")
back()
page(4)
ui = inspect("拼音词典","一起下载",shot="packs")
tap(ui,"一起下载")
inspect("下载后自动启用",shot="packs-confirm")
back()
inspect("一起下载")
print("Translation guidance and optional pack cancellation OK")
