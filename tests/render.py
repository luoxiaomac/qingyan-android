# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Replay page switches from the default full keyboard in the offline test editor."""
import csv
import math
import os
from pathlib import Path
import re
import statistics
import subprocess
import sys

def report(path):
    frames = path.read_text().split('Window: InputMethod')[-1].split('---PROFILEDATA---')[1]
    rows = list(csv.DictReader(frames.strip().splitlines()))
    for start, end in [('DrawStart','SyncQueued'), ('PerformTraversalsStart','SyncQueued'),
                       ('IntendedVsync','FrameCompleted')]:
        values = sorted((int(r[end])-int(r[start]))/1e6 for r in rows
                        if r['Flags']=='0' and 0<int(r[end])-int(r[start])<1_000_000_000)
        if not values:
            raise RuntimeError('No valid input-method frames')
        print(path.name, start, end, len(values), 'frames, median %.2f ms, P95 %.2f ms' %
              (statistics.median(values), values[math.ceil(.95*len(values))-1]))

def capture():
    serial = os.getenv('ANDROID_SERIAL','')
    def shell(command):
        return subprocess.check_output(['adb','-s',serial,'shell',command],timeout=35,text=True).strip()
    app = 'org.qingyan.ink'
    if not (re.fullmatch(r'emulator-\d+',serial)
            and shell('getprop ro.boot.qemu.avd_name')=='QingyanMitLab'
            and shell('getprop ro.kernel.qemu')=='1'
            and shell('settings get global airplane_mode_on')=='1'
            and shell('wm size').endswith('1080x2184') and shell('wm density').endswith('420')
            and shell('settings get secure default_input_method')==app+'/.QingyanService'
            and 'mInputShown=true' in shell('dumpsys input_method')
            and app+'/.MainActivity' in shell('dumpsys window | grep mCurrentFocus')):
        raise SystemExit('Need the offline QingyanMitLab test editor with the keyboard visible')
    cycle = ''.join('input tap %d %d; sleep .16;' % xy for xy in
                    [(88,1441),(174,1698)]*2+[(814,1969)]*2+[(85,1969),(280,1969),(80,1969)])
    shell(cycle)
    shell('dumpsys gfxinfo '+app+' reset')
    shell(cycle*5)
    path = Path(__file__).resolve().parents[1]/'build'/'switch.stats'
    path.parent.mkdir(exist_ok=True)
    path.write_text(shell('dumpsys gfxinfo '+app+' framestats'))
    report(path)

if __name__=='__main__':
    if len(sys.argv)==1:
        capture()
    else:
        for path in sys.argv[1:]:
            report(Path(path))
