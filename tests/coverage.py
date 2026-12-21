# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Reachability checks for the shipped phrase list. This is not a typing benchmark."""
import subprocess
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root/"tools"))
from lexicon import KEYPAD, read_words

for layout in ("letters", "digits"):
    cases = []
    for word, reading, _, _ in read_words():
        if len(word) < 2:
            continue
        key = reading.replace("'", "")
        cases.append((key.translate(KEYPAD) if layout == "digits" else key, word))
    output = subprocess.check_output([root/"build/core-test", *(code for code, _ in cases)], text=True)
    rows = output.splitlines()
    assert len(rows) == len(cases)
    misses = []
    for (code, word), row in zip(cases, rows):
        actual, *choices = row.split()
        assert code == actual and word in choices, (layout, word, code, choices)
        if word != choices[0]:
            misses.append((code, word, choices[0]))
    print(layout, len(cases), "reachable,", len(cases)-len(misses), "first")
    print("ambiguous:", misses[:12])
