#!/usr/bin/env python3
# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Actual IME tap tests on the disposable 1080 × 2184, 420 dpi QingyanMitLab AVD."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as XML

package = "org.qingyan.ink"
service = package + "/.QingyanService"
shots = Path(__file__).resolve().parents[1] / "build/screens"
serial = os.environ.get("ANDROID_SERIAL", "")


def coords(value):
    return tuple(int(v) for v in value.split(","))


def arguments():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rows", type=coords, default=(1546,1682,1818), metavar="Y1,Y2,Y3")
    parser.add_argument("--rows9", type=coords, default=(1546,1682,1818), metavar="Y1,Y2,Y3")
    parser.add_argument("--columns9", type=coords, default=(282,527,771), metavar="X1,X2,X3")
    for name, default in (("space",(540,1953)), ("lang",None), ("layout",None), ("delete",None),
                          ("space9",(527,1953)), ("lang9",None), ("retype9",None),
                          ("delete9",None), ("bank",None), ("hello",None), ("reading",None),
                          ("wan-shang",None)):
        parser.add_argument("--"+name, type=coords, default=default, metavar="X,Y")
    parser.add_argument("--features",action="store_true",help="Check gestures, mixed input and local tools")
    parser.add_argument("--limits",action="store_true",help="Only run long input and rollback checks")
    args = parser.parse_args()
    for name, point in vars(args).items():
        if name not in ("features","limits") and point is not None and len(point) != (3 if name in ("rows","rows9","columns9") else 2):
            parser.error("wrong number of coordinates for " + name)
    return args


def adb(*args):
    return subprocess.check_output(["adb", "-s", serial, *args], timeout=32)


def shell(*args):
    return adb("shell", *args).decode().strip()


def screen():
    tree = adb("exec-out", "uiautomator", "dump", "/dev/tty")
    return XML.fromstring(tree.split(b"</hierarchy>")[0] + b"</hierarchy>")


def bounds(root, selector):
    node = root.find(f".//node[@package='{package}'][{selector}]")
    if node is None:
        raise AssertionError("Missing preview control " + selector)
    return tuple(map(int, re.findall(r"-?\d+", node.get("bounds"))))


def center(rect):
    left, top, right, bottom = rect
    return (left+right)//2, (top+bottom)//2


def snap(title):
    (shots/(title+".png")).write_bytes(adb("exec-out", "screencap", "-p"))


def keyboard(args, root):
    # On this adjustResize activity the visible content ends at the actual IME top.
    # The 26dp composition controls appear above the 40dp toolbar.
    top = bounds(root, "@resource-id='android:id/content'")[3]
    if not 1000 < top < min(args.rows[0], args.rows9[0]):
        raise AssertionError(f"Unexpected keyboard top {top}")
    preview = top - round(13*420/160)
    candidate = top + round(20*420/160)
    bottom = args.space[1]
    keys = {" ": args.space, "<": args.delete or (990,args.rows[2]),
            "!": args.layout or (88,top+round(20*420/160)), "=": (957,bottom),
            "_": args.space9, "L": args.lang9 or (800,args.space9[1]),
            "C": args.retype9 or (975,args.rows9[1]),
            "*": args.lang or (819,bottom), "#": (78,bottom), "%": (252,bottom),
            "-": args.delete9 or (975,args.rows9[0]), "B": args.bank or (300,candidate),
            "H": args.hello or (86,candidate), "R": args.reading or (120,preview),
            "W": args.wan_shang or (548,candidate)}
    for y, letters in zip(args.rows, ("qwertyuiop","asdfghjkl","zxcvbnm")):
        for col, letter in enumerate(letters):
            keys[letter] = (round(540+(col-(len(letters)-1)/2)*105.4), y)
    for i, digit in enumerate("123456789"):
        keys[digit] = (args.columns9[i%3], args.rows9[i//3])
    for name, (x,y) in keys.items():
        if not (0 <= x < 1080 and top-round(26*420/160) <= y < 2184):
            raise AssertionError(f"Key {name!r} outside IME bounds at {(x,y)}")
    print(f"IME top={top} rows={args.rows} rows9={args.rows9} space={args.space} "
          f"layout={keys['!']} candidates={keys['B']},{keys['H']},{keys['W']}", flush=True)
    return keys


def main():
    args = arguments()
    if not re.fullmatch(r"emulator-[0-9]+", serial):
        raise SystemExit("Test AVD required")
    if shell("getprop ro.boot.qemu.avd_name") != "QingyanMitLab" or shell("getprop ro.kernel.qemu") != "1":
        raise SystemExit("Only the disposable QingyanMitLab AVD is allowed")
    if not shell("wm size").endswith("1080x2184") or not shell("wm density").endswith("420"):
        raise SystemExit("Test display mismatch")
    if shell("settings get secure default_input_method") != service:
        raise SystemExit("Select the preview IME on the disposable AVD first")
    shots.mkdir(exist_ok=True, parents=True)
    shell("am start -W -n " + package + "/.MainActivity")
    initial = screen()
    clear = initial.find(f".//node[@package='{package}'][@text='清空']")
    field = center(bounds(initial, "@class='android.widget.EditText'"))
    keys = {}
    passed = 0

    def tap(*items):
        cmd = []
        for item in items:
            points = [keys[c] for c in item] if isinstance(item, str) else [item]
            for x,y in points:
                if isinstance(item,str) and (x,y)==keys.get('!'):
                    cmd.append(f"input tap {x} {y}; sleep .15; input tap 174 {args.rows[1]}")
                else:
                    cmd.append(f"input tap {x} {y}")
        shell("; ".join(cmd))
        time.sleep(.14)

    def expect(step, value):
        nonlocal passed
        root = screen()
        edit = root.find(f".//node[@package='{package}'][@class='android.widget.EditText']")
        actual = None if edit is None else edit.get("text")
        if actual != value:
            snap("failure")
            raise AssertionError(f"FAIL {step} expected {value!r}, got {actual!r}")
        passed += 1
        print(f"PASS {step} {actual!r}", flush=True)

    if clear is not None:
        tap(center(bounds(initial, "@text='清空'")))
    tap(field)
    visible = screen()
    if "mInputShown=true" not in shell("dumpsys input_method"):
        raise SystemExit("No visible keyboard")
    keys = keyboard(args, visible)
    clear = center(bounds(visible, "@text='清空'"))
    # Start in Chinese full keyboard mode and restore it at the end.
    menu=((1025,keys["H"][1]),(123,keys["H"][1]))  # Expand, then choose single characters / prefixes.
    if args.features:
        shell(f"input tap 300 {args.space[1]}; input swipe 300 {args.space[1]} 300 {args.space[1]-150} 140")
        expect("comma tap and period swipe", "，。")
        y=args.space[1]
        shell(f"input swipe 260 {y} 260 {y} 700; input swipe 540 {y} 540 {y} 700")
        expect("Chinese comma hold and unconfigured space hold", "，。。 ")
        tap(clear,"*")
        shell(f"input swipe 260 {y} 260 {y} 700; input swipe 260 {y} 260 {y-150} 145")
        expect("English comma hold and swipe", "..")
        tap("*",clear,"#%")
        for tab in range(6):
            tap((90+tab*180,keys["H"][1]),(60,args.rows[0]))
        tap("#")
        expect("six symbol tabs bind fresh characters", "，！!＋①★")
        tap(clear,"n")
        x,y=keys["i"]
        shell(f"input swipe {x} {y-49} {x} {y-83} 85")
        tap("hao ")
        expect("short upward drift preserves letter", "你好")
        tap(clear,"n",(keys["i"][0],(args.rows[0]+args.rows[1])//2+4),"hao ")
        expect("downward row bias", "你好")
        tap(clear,"ni",(keys["n"][0],(args.rows[2]+args.space[1])//2+4),"=")
        expect("space edge protects N", "nin")
        tap(clear,"ni",(913,args.rows[2]),"=")
        expect("delete edge protects M", "nim")
        tap(clear,"okde wifimima app ")
        expect("mixed English and Chinese", "ok的WiFi密码App")
        tap(clear)
        x,y=keys["q"]
        shell(f"input swipe {x} {y} {x} {y-130} 135")
        tap("nihao")
        x,y=keys["<"]
        shell(f"input swipe {x} {y} {x-265} {y} 150")
        tap("xiexie ")
        expect("symbol swipe and clear only preedit", "1谢谢")
        tap(clear,"!",(638,args.rows9[1]),"4426",(250,1425))
        expect("nine key 5/6 edge adds alternate", "你好")
        tap(clear,"92674264",(84,1630),(84,1630),"_")
        expect("rail wan then shang", "晚上")
        tap("92674264",(84,1630),(84,1529),"_")
        expect("rail undo", "晚上早上")
        tap("64426")
        x,y=keys["-"]
        shell(f"input swipe {x} {y} {x-265} {y} 150")
        tap("64426_!")
        expect("nine key swipe keeps committed words", "晚上早上你好")
        tap((88,1424))
        tap((675,1682))
        tap((67,1682))
        tap((945,1546))
        expect("emoji and return", "晚上早上你好😀")
        print(f"{passed} feature checks passed")
        return
    if args.limits:
        tap("nihao ", "nihao"*10+"n")
        expect("26 key 49 never commits part of a syllable", "你好")
        tap("< ")
        expect("26 backspace then commit", "你好"*11)
        tap(clear,"!64426_", "92674264"+"64426"*9, *menu,(405,args.rows9[0]))
        expect("9 prefix selection past 48 keys stays local", "你好")
        tap("_")
        expect("9 commit long tail once", "你好晚上"+"你好"*9)
        tap(clear,"64426_","2"*65, "2"*63+"3")
        snap("limit")
        expect("9 overflow never commits silently", "你好")
        tap("-", "4",(965,args.space9[1]),"!")
        expect("9 overflow can be edited and original keys preserved", "你好"+"2"*127+"4")
        print(f"{passed} long input checks passed")
        return
    tap("zhaoshang")
    snap("26")
    tap("B")
    expect("26 second candidate", "招商银行")
    tap("nihaq<o ", "xiexie ")
    expect("26 edit preedit and commit", "招商银行你好谢谢")
    tap("<")
    expect("26 delete committed text", "招商银行你好谢")
    tap(clear, "!", "64426")
    snap("9")
    tap("H", "64_", "426_")
    expect("9 candidate and segments", "你好你好")
    tap("9426742649464264_")
    expect("9 long phrase", "你好你好招商银行")
    tap("64429-6_")
    expect("9 delete preedit digit", "你好你好招商银行你好")
    tap(clear, "9426C64426_")
    expect("9 retype clears preedit", "你好")
    tap("Lok*64426_")
    expect("9 English and return", "你好ok你好")
    tap("!", clear, "mit=", "*", "ok", "#12#")
    expect("raw, English, digits", "mitok12")
    tap("*", "#%r#", "qingyanshurufa ")
    expect("symbols and return to Chinese", "mitok12！轻言输入法")
    snap("mixed")
    tap(clear,"!",(82,1722),(82,1819),(973,1804))
    expect("9 punctuation and tall return", "？！\n")
    tap("!",clear)
    tap(clear, "!", "92674264", "R")
    snap("readings")
    tap("W")
    snap("selected")
    tap("_")
    expect("9 select wan shang", "晚上")
    tap(clear,"92674264RW64426_")
    expect("9 pinned reading then continue", "晚上你好")
    tap(clear,"92674264RW64426-----_")
    expect("9 pinned reading after erasing tail", "晚上")
    tap(clear,"92674264RW------674264_")
    expect("9 deleting inside first syllable releases lock", "早上")
    tap(clear,"64426")
    top = keys["R"][1]
    y = keys["H"][1]
    tap((915,top))
    snap("revise")
    tap((60,y))
    snap("variants")
    # For 64426 the sentence alternatives put 米 first in the revision strip.
    tap((60,y))
    snap("revised")
    tap("943943_")
    expect("9 revise the first character and continue", "米好谢谢")
    tap("!",clear,"nihao")
    tap((915,top),(60,y),(302,y))
    tap(" ")
    expect("26 revise a homophone", "泥好")
    tap(clear,"nihap ")
    expect("26 adjacent key", "你好")
    # No delay between selecting nine-key and the very first digit.
    # Check every commit so a later successful tap cannot mask a lost key.
    tap(clear)
    for i in range(8):
        tap("!64426H!")
        expect(f"fast layout change {i+1}", "你好"*(i+1))
    tap(clear, "nihoaxiexie nihapxiexie ")
    expect("26 keep typing after a typo", "你好谢谢你好谢谢")
    evening=(405,args.rows9[0])
    tap(clear,"!64426_9267426494264244",*menu)
    snap("prefix-grid")
    tap(evening)
    snap("picked-prefix")
    expect("9 prefix stays in preedit", "你好")
    tap("-_")
    expect("9 undo prefix in one key", "你好早上想吃")
    tap(clear,"9267426494264244",*menu,evening,"_")
    expect("9 selected prefix keeps its continuation", "晚上想吃")
    tap(clear,"54326",*menu,(1015,y))
    snap("more-characters")
    tap((80,y),(569,y))
    snap("filtered-ji")
    tap((675,args.space9[1]),*menu,(675,args.rows9[1]))
    expect("9 page back, filter, compose manually", "鸡蛋")
    tap(clear,"92674264",*menu,(350,y),(915,top),"_")
    expect("9 cancel filter leaves original order", "早上")
    tap(clear,"64426",(1015,y))
    snap("sentence-grid")
    tap((315,args.rows9[0]))
    expect("9 expanded sentence grid selects second word", "你好啊")
    tap(clear,"641426_!")
    expect("9 manual boundary using key 1", "你好")
    print(f"{passed} editor checks passed")


if __name__ == "__main__":
    main()
