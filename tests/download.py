# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""Run the actual downloader against a temporary loopback-only TLS endpoint."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory() as folder:
    key = Path(folder)/"loopback.p12"
    subprocess.run(["keytool", "-genkeypair", "-alias", "test", "-keyalg", "EC",
                    "-keystore", key, "-storetype", "PKCS12", "-storepass", "localtest",
                    "-dname", "CN=localhost", "-ext", "SAN=ip:127.0.0.1", "-validity", "1"], check=True)
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", folder, "tests/DownloadTest.java", "tests/QwenPackTest.java", "app/src/main/java/org/qingyan/ink/QwenPack.java",
                    "tests/AcousticHintsTest.java","app/src/main/java/org/qingyan/offline/VoiceModel.java","app/src/main/java/org/qingyan/offline/AcousticHints.java",
                    "tests/OfflineStreamTest.java","app/src/main/java/org/qingyan/ink/OfflineStream.java","tests/SpeechTest.java","app/src/main/java/org/qingyan/ink/SpeechFrames.java",
                    "app/src/main/java/org/qingyan/ink/SpeechRace.java",
                    "app/src/main/java/org/qingyan/ink/Hotwords.java",
                    "app/src/main/java/org/qingyan/ink/VoiceHints.java",
                    "app/src/main/java/org/qingyan/ink/ErrorText.java",
                    "app/src/main/java/org/qingyan/ink/Personal.java",
                    "tests/SettingsTest.java","app/src/main/java/org/qingyan/ink/SettingsCatalog.java",
                    "tests/ToolsTest.java","app/src/main/java/org/qingyan/ink/Dictation.java","tests/SocketTest.java","app/src/main/java/org/qingyan/ink/SpeechSocket.java","app/src/main/java/org/qingyan/ink/CodeHint.java",
                    *(root/"app/src/main/java/org/qingyan/ink"/(name+".java")
                      for name in ("Session","Readings","Revision","RepairPolicy","NextWord")),
                    "app/src/main/java/org/qingyan/ink/Mixed.java","app/src/main/java/org/qingyan/ink/English.java",
                    "app/src/main/java/org/qingyan/ink/SpaceHold.java",
                    "app/src/main/java/org/qingyan/ink/EmojiSuggest.java",
                    "app/src/main/java/org/qingyan/ink/SpeechText.java",
                    "app/src/main/java/org/qingyan/ink/SpeechNumbers.java",
                    "app/src/main/java/org/qingyan/ink/Clips.java",
                    "app/src/main/java/org/qingyan/ink/PackDownload.java"], cwd=root, check=True)
    subprocess.run(["java", "-ea", "-cp", folder, "org.qingyan.ink.DownloadTest", key,
                    Path(folder)/"pack.part"], cwd=root, check=True, timeout=90)
    if (root/"offline-asr/qwen/rows.txt").is_file():
        subprocess.run(["java", "-ea", "-cp", folder, "org.qingyan.ink.QwenPackTest"], cwd=root, check=True)
    subprocess.run(["java", "-ea", "-cp", folder, "org.qingyan.ink.SettingsTest"], cwd=root, check=True)
    subprocess.run(["java", "-ea", "-cp", folder, "org.qingyan.ink.ToolsTest"], cwd=root, check=True)
    subprocess.run(["java", "-ea", "-cp", folder, "org.qingyan.ink.SocketTest", key], check=True, timeout=25)
    subprocess.run(["java", "-ea", "-cp", folder, "org.qingyan.ink.SpeechTest"], check=True, timeout=10)
    subprocess.run(["java", "-ea", "-cp", folder, "org.qingyan.ink.OfflineStreamTest"], check=True, timeout=10)
    subprocess.run(["java", "-ea", "-cp", folder, "org.qingyan.offline.AcousticHintsTest"], cwd=root, check=True)
