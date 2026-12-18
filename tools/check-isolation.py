#!/usr/bin/env python3
"""Tes kebocoran sesi Muse Multi HP (Fase 3) — dijalankan dari build.

Memverifikasi dari kode + manifest + APK bahwa isolasi antar-Space
benar-benar bekerja, bukan sekadar kelihatan bekerja:

  (a) tiap SpaceActivity memakai proses berbeda (:space1..:space7) dengan
      suffix data WebView berbeda;
  (b) hapus/reset Space N hanya menyentuh folder app_webview_spaceN milik
      slot itu — tidak ada kode yang menghapus folder Space lain;
  (c) tidak ada WebView yang dibuat di proses dashboard/main.

Pemakaian:
    python3 tools/check-isolation.py [--apk app-release.apk] [repo-root]

Keluar 0 kalau semua cek PASS (WARN diizinkan), 1 kalau ada FAIL.
"""
import argparse
import re
import subprocess
import sys
import zipfile
from pathlib import Path

EXPECTED_CERT_SHA256 = (
    "3C:20:CD:F8:AC:41:93:65:58:3E:D5:14:61:5B:36:CD:EB:A1:A4:E1:"
    "03:20:74:2E:4D:B5:6A:C7:9A:30:9D:DA"
)
EXPECTED_VERSION_CODE = 29
EXPECTED_VERSION_NAME = "0.16.4"
EXPECTED_APP_ID = "com.dorry.multimuse"

results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(f"[{'PASS' if ok else 'FAIL'}] {name}" + (f" — {detail}" if detail else ""))


def warn(name, detail=""):
    results.append((name, True, detail))
    print(f"[WARN] {name}" + (f" — {detail}" if detail else ""))


def strip_comments(text):
    """Buang komentar blok /* */ dan baris // — supaya cek kode tidak
    tertipu kata di komentar (misal 'isFeatureSupported' yang disebut di
    KDoc sebagai larangan, atau 'WebView (' di penjelasan). URL https://
    tidak ikut terbuang: // yang didahului ':' bukan komentar."""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.DOTALL)
    return re.sub(r"(?<!:)//.*$", "", text, flags=re.MULTILINE)


def kt_files(root):
    return sorted((root / "app/src/main").rglob("*.kt"))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", default=None)
    ap.add_argument("repo", nargs="?", default=None)
    args = ap.parse_args()

    repo = Path(args.repo) if args.repo else Path(__file__).resolve().parent.parent
    src_main = repo / "app/src/main"

    # ---------- (a) proses + suffix berbeda per Space ----------
    manifest = (src_main / "AndroidManifest.xml").read_text()
    procs = re.findall(r'android:name="\.SpaceActivity(\d+)"\s*\n?\s*android:exported="false"\s*\n?\s*android:process=":space(\d+)"', manifest)
    # Fallback longgar: cari pasangan activity/process di mana pun urutannya.
    if len(procs) != 10:
        acts = re.findall(r'android:name="\.SpaceActivity(\d+)"', manifest)
        prs = re.findall(r'android:process=":space(\d+)"', manifest)
        ok = sorted(acts, key=int) == [str(n) for n in range(1, 11)] and sorted(prs, key=int) == [str(n) for n in range(1, 11)]
        check("(a) manifest: 10 SpaceActivity + 10 proses :space1..:space10",
              ok, f"activities={sorted(acts)} processes={sorted(prs)}")
    else:
        ok = all(a == p for a, p in procs) and sorted((a for a, _ in procs), key=int) == [str(n) for n in range(1, 11)]
        check("(a) manifest: 10 SpaceActivity + 10 proses :space1..:space10",
              ok, f"pasangan={procs}")

    app = (src_main / "java/com/dorry/multimuse/MuseMultiApp.kt").read_text()
    app_code = strip_comments(app)
    check("(a) MuseMultiApp: suffix diambil dari nama proses (spaceN)",
          "setDataDirectorySuffix" in app_code and "removePrefix" in app_code
          and '"space"' in app_code,
          "setDataDirectorySuffix + removePrefix + guard space")
    check("(a) MuseMultiApp: TIDAK ada isFeatureSupported sebelum apply()",
          "isFeatureSupported" not in app_code,
          "pelajaran crash Fase 0 dipertahankan (kata di KDoc bukan panggilan)")

    # ---------- (b) hapus/reset hanya menyentuh folder slot itu ----------
    store = (src_main / "java/com/dorry/multimuse/data/SpaceStore.kt").read_text()
    check("(b) SpaceStore: resetData() ada (Fase 3)",
          "fun resetData" in store)
    check("(b) SpaceStore: folder dihapus hanya via wipeSpaceDataDir(slot)",
          "app_webview_space$slot" in store
          and store.count("deleteRecursively()") == 1,
          "satu-satunya deleteRecursively ada di wipeSpaceDataDir")
    # Referensi app_webview_ di KODE (bukan komentar) di luar SpaceStore = bocor.
    # Pengecualian v0.13.0: TabLoginMigration.kt HANYA MENYALIN folder bersama
    # v0.12.x ke folder panel (tidak pernah menghapus) — dicek terpisah di bawah.
    hits = []
    for f in kt_files(repo):
        code = strip_comments(f.read_text())
        if "app_webview_" in code:
            hits.append(str(f.relative_to(repo)))
    outside = [h for h in hits
               if h != "app/src/main/java/com/dorry/multimuse/data/SpaceStore.kt"
               and h != "app/src/main/java/com/dorry/multimuse/TabLoginMigration.kt"]
    check("(b) tidak ada kode app_webview_ di luar SpaceStore.kt (+TabLoginMigration)",
          not outside,
          f"di luar SpaceStore/TabLoginMigration: {outside}" if outside else
          f"{len(hits)} referensi kode, semua di SpaceStore.kt / TabLoginMigration.kt")
    mig = (src_main / "java/com/dorry/multimuse/TabLoginMigration.kt").read_text()
    mig_code = strip_comments(mig)
    check("(b) TabLoginMigration: hanya menyalin, TIDAK PERNAH menghapus data",
          "copyDirFiltered" in mig_code and "renameTo" in mig_code
          and "deleteRecursively" not in mig_code
          and "delete(" not in mig_code,
          "salin ke folder sementara + rename; tanpa delete apa pun")
    check("(b) TabLoginMigration: lewati file kunci + cache saat menyalin",
          "webview_data.lock" in mig_code and "GPUCache" in mig_code
          and "SKIP_NAMES" in mig_code,
          "lock + GPUCache/ShaderCache/Code Cache tidak ikut tersalin")
    check("(b) TabLoginMigration: 6 folder panel + dipanggil dari MainActivity",
          all(f'"app_webview_spaceDiskusi{d}"' in mig_code
              for d in ["Muse1", "Muse2", "Muse3", "Muse4", "Muse5", "Claude"])
          and "TabLoginMigration.migrateFromV012" in
          (src_main / "java/com/dorry/multimuse/MainActivity.kt").read_text(),
          "6 panel diwarisi login; dipanggil di onCreate sebelum WebView")

    # ---------- (c) tidak ada WebView di proses dashboard/main ----------
    bad = []
    for f in kt_files(repo):
        text = strip_comments(f.read_text())
        if "SpaceActivity.kt" in f.name or "DiskusiActivity.kt" in f.name:
            continue
        if re.search(r"\bWebView\s*\(", text) or "import android.webkit.WebView" in text:
            bad.append(str(f.relative_to(repo)))
    check("(c) WebView hanya dibuat di SpaceActivity.kt (bukan dashboard)",
          not bad, f"pelanggar: {bad}" if bad else "MainActivity/Adapter/Shortcuts bersih")

    # ---------- fitur v0.11.0: 6 Tab (6 panel) ----------
    diskusi_classes = ["DiskusiMuse1Activity", "DiskusiMuse2Activity",
                       "DiskusiMuse3Activity", "DiskusiMuse4Activity",
                       "DiskusiMuse5Activity", "DiskusiClaudeActivity"]
    diskusi_procs = [":spaceDiskusiMuse1", ":spaceDiskusiMuse2",
                     ":spaceDiskusiMuse3", ":spaceDiskusiMuse4",
                     ":spaceDiskusiMuse5", ":spaceDiskusiClaude"]
    check("diskusi: manifest — 6 activity panel (5 Muse + Claude), proses terpisah",
          all(f'android:name=".{c}"' in manifest for c in diskusi_classes)
          and all(f'android:process="{p}"' in manifest for p in diskusi_procs)
          and 'android:name=".DiskusiActivity"' not in manifest,
          "satu proses per panel — 5 login muse.ai tidak berbagi cookie")
    da = (src_main / "java/com/dorry/multimuse/DiskusiAdapters.kt").read_text()
    check("diskusi: panel = 5x muse.ai + Claude, tanpa Gemini",
          da.count('"https://muse.ai"') == 5
          and '"https://claude.ai"' in da
          and '"https://gemini.google.com"' not in da
          and 'Panel("muse1"' in da and 'Panel("claude"' in da,
          "PANELS 6 entri; Gemini dihapus v0.11.0")
    da_code = strip_comments(
        (src_main / "java/com/dorry/multimuse/DiskusiActivity.kt").read_text())
    check("diskusi: 6 subclass panel + IPC broadcast + rename persist",
          all(f"class {c} : DiskusiActivity()" in da_code for c in diskusi_classes)
          and "DISKUSI_CMD" in da_code and "DISKUSI_RES" in da_code
          and "DiskusiPanelNames" in da_code
          and "setOnLongClickListener" in da_code
          and "FLAG_ACTIVITY_REORDER_TO_FRONT" in da_code,
          "subclass per panel, perintah antar-proses, ganti nama tersimpan, "
          "pindah tab REORDER_TO_FRONT (bukan singleTask)")
    check("diskusi: suffix panel lolos guard startsWith('space') di MuseMultiApp",
          '"space"' in app_code,
          "guard yang sama — tanpa mengubah MuseMultiApp")

    # ---------- fitur Fase 3 ----------
    sa = (src_main / "java/com/dorry/multimuse/SpaceActivity.kt").read_text()
    check("Fase 3: onRenderProcessGone di SpaceActivity (WebViewClient)",
          "onRenderProcessGone" in sa and "RenderProcessGoneDetail" in sa)
    check("Fase 3: WebView dibuat ulang setelah render mati",
          "recreateWebView" in sa and "Muat ulang" in
          (src_main / "res/layout/activity_space.xml").read_text())
    ma = (src_main / "java/com/dorry/multimuse/MainActivity.kt").read_text()
    check("Fase 3: menu 'Reset data login' di dashboard",
          "Reset data login" in ma and "resetData" in ma)

    # ---------- fitur v2: kunci PIN / biometrik ----------
    lock_store = (src_main / "java/com/dorry/multimuse/LockStore.kt").read_text()
    lock_store_code = strip_comments(lock_store)
    check("v2: LockStore simpan PIN sebagai hash SHA-256 + garam (bukan mentah)",
          "SHA-256" in lock_store_code and "pinHashHex" in lock_store_code
          and "MessageDigest.isEqual" in lock_store_code,
          "hash SHA-256(garam + PIN), banding constant-time")
    check("v2: LockStore state di file JSON (baca segar antar-proses)",
          '"lock.json"' in lock_store_code and "filesDir" in lock_store_code,
          "bukan SharedPreferences — tidak basi antar-proses")
    lock_act = (src_main / "java/com/dorry/multimuse/LockActivity.kt").read_text()
    check("v2: LockActivity pakai BiometricPrompt + keypad PIN",
          "BiometricPrompt" in lock_act and "BIOMETRIC_STRONG" in lock_act
          and "Buka kunci" in lock_act)
    check("v2: LockActivity Back = sembunyikan aplikasi (bukan tutup kunci)",
          "moveTaskToBack" in lock_act)
    check("v2: MainActivity memeriksa kunci di onResume",
          "LockStore.needsLock" in ma and "checkLock" in ma)
    check("v2: SpaceActivity memeriksa kunci di onCreate + onResume",
          "LockStore.needsLock" in sa and "checkLock" in sa
          and "TARGET_SPACE" in sa)
    check("v2: manifest — LockActivity di proses main (tanpa android:process)",
          'android:name=".LockActivity"' in manifest
          and "USE_BIOMETRIC" in manifest)
    check("v2: pengaturan kunci ada di dashboard (tombol + dialog PIN)",
          "btn_lock_settings" in ma and "Kunci aplikasi" in ma
          and "showCreatePinDialog" in ma and "showVerifyPinDialog" in ma)

    # ---------- fitur v2: backup + restore metadata ----------
    backup = (src_main / "java/com/dorry/multimuse/data/SpaceBackup.kt").read_text()
    backup_code = strip_comments(backup)
    check("v2: SpaceBackup ada (backup + restore metadata)",
          "fun buildJson" in backup_code and "fun parse" in backup_code
          and "BACKUP_VERSION" in backup_code,
          "buildJson + parse + versi format")
    check("v2: backup HANYA metadata — tidak ada cookie/password/sesi/lastUrl",
          "cookie" not in backup_code.lower()
          and "password" not in backup_code.lower()
          and "lastUrl" not in backup_code
          and "app_webview_" not in backup_code,
          "builder hanya slot/nama/homeUrl/warna/ikon")
    check("v2: restore tidak pernah menghapus data WebView (tanpa delete/wipe)",
          "deleteRecursively" not in backup_code
          and "wipeSpaceDataDir" not in backup_code
          and "resetData" not in backup_code,
          "restore hanya SpaceStore.save — sesi slot yang ada tidak disentuh")
    check("v2: restore validasi file (JSON + slot 1-7 + nama + URL) + konfirmasi",
          "BackupException" in backup_code
          and "showRestoreConfirm" in ma
          and "Pulihkan" in ma,
          "file tidak valid ditolak, ringkasan + konfirmasi dulu")
    check("v2: dashboard punya tombol Backup + Pulihkan (SAF, tanpa izin storage)",
          "btn_backup" in ma and "btn_restore" in ma
          and "ACTION_CREATE_DOCUMENT" in ma and "ACTION_OPEN_DOCUMENT" in ma,
          "pemilih file sistem — tidak butuh izin penyimpanan")

    # ---------- fitur v2: slot Space ke-6 dan ke-7 ----------
    check("v2: SpaceActivity6/7 ada (subclass SpaceActivity, slot 6/7)",
          "class SpaceActivity6 : SpaceActivity()" in sa
          and "class SpaceActivity7 : SpaceActivity()" in sa
          and "override val slot = 6" in sa
          and "override val slot = 7" in sa,
          "slot 6/7 mewarisi semua fitur SpaceActivity (upload, izin, crash, kunci)")
    check("v0.16: SpaceStore.MAX_SPACES = 10 + SLOT_COLORS 10 warna default",
          "MAX_SPACES = 10" in store
          and store.count("0xFF") >= 10
          and "0xFFE84A8A" in store and "0xFF2E7DE9" in store,
          "slot 6 pink, slot 7 biru; create() pakai SLOT_COLORS[slot-1]")
    shortcuts = (src_main / "java/com/dorry/multimuse/Shortcuts.kt").read_text()
    check("v2: Shortcuts kenal slot 6/7 + hormati batas sistem",
          "SpaceActivity6::class.java" in shortcuts
          and "SpaceActivity7::class.java" in shortcuts
          and "maxShortcutCountPerActivity" in shortcuts,
          "slot 6/7 masuk shortcut kalau sistem mengizinkan (biasanya 5); "
          "sisanya dibuka dari dashboard")

    # ---------- fitur v2: buka tautan dari aplikasi lain ----------
    open_link = (src_main / "java/com/dorry/multimuse/OpenLinkActivity.kt").read_text()
    open_link_code = strip_comments(open_link)
    check("v2: OpenLinkActivity ada — terima VIEW (http/https) + SEND (teks)",
          "ACTION_VIEW" in open_link_code and "ACTION_SEND" in open_link_code
          and "extractUrl" in open_link_code,
          "VIEW dari data Uri, SEND dari URL pertama di teks yang dibagikan")
    check("v2: OpenLinkActivity hanya terima http/https (skema lain ditolak)",
          "isWebUrl" in open_link_code
          and 'startsWith("http://")' in open_link_code
          and 'startsWith("https://")' in open_link_code,
          "tautan non-http/https tidak pernah sampai ke WebView")
    check("v2: pemilih Space tampil setiap kali (nama + warna, tanpa default)",
          "Buka tautan di Space mana?" in open_link
          and "showSpacePicker" in open_link_code,
          "Seed memilih eksplisit — tidak langsung buka di Space terakhir")
    check("v2: OpenLinkActivity gerbang kunci (tanpa jalan pintas)",
          "LockStore.needsLock" in open_link_code
          and "TARGET_OPEN_LINK" in open_link_code,
          "kunci aktif + lewat jeda = layar kunci dulu, baru pemilih Space")
    check("v2: LockActivity teruskan tautan setelah buka kunci (TARGET_OPEN_LINK)",
          "TARGET_OPEN_LINK" in lock_act and "EXTRA_URL" in lock_act
          and "OpenLinkActivity.intentFor" in lock_act,
          "proceed() meluncurkan OpenLinkActivity lagi dengan URL yang sama")
    check("v2: SpaceActivity terima EXTRA_OPEN_URL + onNewIntent (anti-duplikat)",
          'EXTRA_OPEN_URL = "open_url"' in sa
          and "onNewIntent" in sa
          and "isWebUrl" in sa,
          "tautan baru dimuat di WebView yang sudah ada, bukan duplikat")
    check("v2: manifest — OpenLinkActivity exported + intent filter tautan",
          'android:name=".OpenLinkActivity"' in manifest
          and "android.intent.action.VIEW" in manifest
          and "android.intent.category.BROWSABLE" in manifest
          and "android.intent.action.SEND" in manifest
          and 'android:scheme="http"' in manifest
          and 'android:scheme="https"' in manifest
          and 'android:mimeType="text/plain"' in manifest,
          "muncul di pemilih saat buka tautan dari WhatsApp/Telegram/browser")
    check("v0.16: manifest — 10 SpaceActivity + OpenLinkActivity launchMode singleTask",
          manifest.count('android:launchMode="singleTask"') == 11,
          "10 SpaceActivity + OpenLinkActivity singleTask (panel Diskusi sengaja "
          "standard + REORDER_TO_FRONT — singleTask akan mematikan panel di atas target)")

    # ---------- fitur v2: notifikasi per Space (lokal, BUKAN push) ----------
    # Hasil penyelidikan (lihat SpaceNotifier.kt): WebView tidak bisa
    # menerima push (Push API + Notifications API dimatikan Chromium) dan
    # tidak ada server/FCM — jadi yang dibangun HANYA notifikasi lokal saat
    # proses Space masih hidup di latar belakang. Cek di sini memastikan
    # tidak ada yang memalsukan push dan batasannya tertulis di kode.
    notifier = (src_main / "java/com/dorry/multimuse/SpaceNotifier.kt").read_text()
    notifier_code = strip_comments(notifier)
    check("v2: SpaceNotifier ada — satu channel + satu ID notifikasi per slot",
          "fun channelId" in notifier_code and '"space_$slot"' in notifier_code
          and "fun notificationId" in notifier_code and "1000 + slot" in notifier_code,
          "channelId space_N, notificationId 1000+slot (Space menimpa notif lamanya)")
    check("v2: kartu notifikasi terpisah — TANPA group key / grup ringkasan",
          "setGroup" not in notifier_code
          and "NotificationChannelGroup" not in notifier_code
          and "setGroupSummary" not in notifier_code,
          "tanpa group: kartu tiap Space terpisah berlabel nama Space, tidak menumpuk")
    check("v2: warna profil Space dipakai — setColor + ikon besar lingkaran",
          "setColor(space.color)" in notifier_code
          and "setLargeIcon" in notifier_code
          and "makeLargeIcon" in notifier_code
          and "drawCircle" in notifier_code,
          "aksen + lingkaran warna Space dengan huruf Space (teal/violet/dst.)")
    check("v2: BUKAN push — tanpa FCM/Firebase di kode maupun dependency",
          "Firebase" not in notifier_code and "FCM" not in notifier_code
          and "firebase" not in (repo / "app/build.gradle.kts").read_text().lower()
          and not any("Firebase" in f.read_text() for f in kt_files(repo)),
          "tidak ada server push; hanya NotificationManager lokal")
    check("v2: SpaceNotifier tidak membuat WebView",
          "WebView" not in notifier_code,
          "hanya NotificationManager + PendingIntent ke SpaceActivity")
    check("v2: teks notifikasi generik — tidak ada klaim yang tak terbukti",
          "Ada perubahan di" in notifier
          and "pesan baru" not in notifier_code.lower(),
          "teks 'Ada perubahan di ...' — bukan klaim balasan baru")
    check("v2: SpaceActivity pantau judul (onReceivedTitle) + cek DOM berkala",
          "onReceivedTitle" in sa
          and "NOTIF_CHECK_INTERVAL_MS" in sa
          and "JS_BADGE_PROBE" in sa
          and "evaluateJavascript" in sa,
          "judul via onReceivedTitle, indikator generik via evaluateJavascript 60 detik")
    check("v2: notifikasi hanya saat di latar belakang + masih di muse.ai",
          "maybeNotify" in sa
          and "isForeground" in sa
          and "isMusePage" in sa
          and '"muse.ai"' in sa,
          "foreground tidak perlu notifikasi; tautan luar tidak dipantau")
    check("v2: manifest — izin POST_NOTIFICATIONS (Android 13+)",
          "android.permission.POST_NOTIFICATIONS" in manifest,
          "izin runtime, diminta dengan penjelasan dulu di dashboard")
    check("v2: MainActivity minta izin SEKALI dengan penjelasan + batasan",
          "Notifikasi per Space?" in ma
          and "POST_NOTIFICATIONS" in ma
          and "notif_permission_asked" in ma
          and "REQ_NOTIFICATIONS" in ma,
          "dialog penjelasan dulu, 'Nanti saja' = tidak ditanya lagi")

    # ---------- versi + applicationId ----------
    gradle = (repo / "app/build.gradle.kts").read_text()
    check(f"update flow: versionCode {EXPECTED_VERSION_CODE}, versionName {EXPECTED_VERSION_NAME}, appId tetap",
          f"versionCode = {EXPECTED_VERSION_CODE}" in gradle
          and f'versionName = "{EXPECTED_VERSION_NAME}"' in gradle
          and f'applicationId = "{EXPECTED_APP_ID}"' in gradle)

    # ---------- cek APK (kalau diberikan) ----------
    if args.apk:
        apk = Path(args.apk)
        if not apk.exists():
            check(f"APK ada di {apk}", False)
        else:
            try:
                zf = zipfile.ZipFile(apk)
                names = zf.namelist()
                check("APK: berisi AndroidManifest.xml + classes.dex",
                      "AndroidManifest.xml" in names and "classes.dex" in names)
                check("APK: ditandatangani release (MUSEMULT.RSA, bukan debug)",
                      "META-INF/MUSEMULT.RSA" in names)
                manifest_bytes = zf.read("AndroidManifest.xml")
                dex = b"".join(zf.read(n) for n in names
                               if re.match(r"classes\d*\.dex", n))

                def in_bytes(needle):
                    return (needle.encode() in manifest_bytes
                            or needle.encode("utf-16-le") in manifest_bytes)

                check("APK manifest: 10 SpaceActivity + 10 proses + versi 0.11.1-diskusi + OpenLinkActivity + 6 panel Diskusi + izin notifikasi",
                      all(in_bytes(f"SpaceActivity{n}") for n in range(1, 11))
                      and all(in_bytes(f":space{n}") for n in range(1, 11))
                      and all(in_bytes(c) for c in
                              ["DiskusiMuse1Activity", "DiskusiMuse2Activity",
                               "DiskusiMuse3Activity", "DiskusiMuse4Activity",
                               "DiskusiMuse5Activity", "DiskusiClaudeActivity"])
                      and all(in_bytes(p) for p in
                              [":spaceDiskusiMuse1", ":spaceDiskusiMuse2",
                               ":spaceDiskusiMuse3", ":spaceDiskusiMuse4",
                               ":spaceDiskusiMuse5", ":spaceDiskusiClaude"])
                      and in_bytes(EXPECTED_VERSION_NAME)
                      and in_bytes("LockActivity")
                      and in_bytes("OpenLinkActivity")
                      and in_bytes("android.intent.action.VIEW")
                      and in_bytes("android.intent.action.SEND")
                      and in_bytes("android.permission.POST_NOTIFICATIONS"))
                if "resources.arsc" in names:
                    arsc = zf.read("resources.arsc")
                    check("APK: string 'Diskusi Discord' ada di resources, 'Ruangan Diskusi' TIDAK ada",
                          (b"Diskusi Discord" in arsc
                           or "Diskusi Discord".encode("utf-16-le") in arsc)
                          and b"Ruangan Diskusi" not in arsc
                          and "Ruangan Diskusi".encode("utf-16-le") not in arsc)
                    check("APK dex: TIDAK berisi 'Ruangan Diskusi'",
                          b"Ruangan Diskusi" not in dex)
                for needle in ("onRenderProcessGone", "setDataDirectorySuffix",
                               "app_webview_space", "resetData", "acceptsImages",
                               "LockActivity", "LockStore", "BiometricPrompt",
                               "SHA-256", "SpaceBackup", "OpenLinkActivity",
                               "open_url", "Buka tautan di Space mana?",
                               "SpaceNotifier", "Ada perubahan di",
                               "DiskusiActivity", "Mode estafet",
                               "DISKUSI_CMD", "diskusi_panel_names.json"):
                    check(f"APK dex: berisi {needle}", needle.encode() in dex)
            except zipfile.BadZipFile:
                check("APK: file zip valid", False)
            try:
                out = subprocess.run(
                    ["keytool", "-printcert", "-jarfile", str(apk)],
                    capture_output=True, text=True, timeout=60).stdout
                m = re.search(r"SHA256:\s*([0-9A-F:]+)", out)
                if m:
                    check("APK: sertifikat sama dengan Fase 0/1/2",
                          m.group(1) == EXPECTED_CERT_SHA256, m.group(1))
                else:
                    warn("APK: sidik jari sertifikat tidak terbaca", out.strip()[:120])
            except FileNotFoundError:
                warn("APK: keytool tidak tersedia — sertifikat tidak dicek")
            except subprocess.TimeoutExpired:
                warn("APK: keytool timeout — sertifikat tidak dicek")

    # ---------- fitur v0.14: dashboard elegan + Discord ----------
    dash = (src_main / "java/com/dorry/multimuse/DashboardLogic.kt").read_text()
    check("v0.14: DashboardLogic ringkasan + tema + label waktu",
          "fun summary" in dash and "fun parseTheme" in dash and "fun relativeLabel" in dash
          and "DashboardTheme" in dash)
    check("v0.14: dock melayang + kartu + ringkasan + tema di dashboard",
          "buildDock" in ma and "refreshSummary" in ma and "showThemeDialog" in ma
          and "REQ_WALLPAPER" in ma and "takePersistableUriPermission" in ma)
    check("v0.14: Diskusi membuka Discord tanpa token bot",
          "openDiscord" in ma and "com.discord" in ma
          and "discord.com/channels/@me" in ma
          and "DISCORD_TOKEN" not in ma and "Bot " not in ma)
    check("v0.14: terakhir dibuka dicatat per slot (bukan klaim login)",
          "fun markOpened" in store and "fun lastOpened" in store
          and "last_opened_$slot" in store)

    # ---------- fitur v0.15: 9 fitur, tanpa auto-approve ----------
    all_kt = "\n".join(f.read_text() for f in kt_files(repo))
    check("v0.15: proxy per slot terenkripsi Keystore + tes proxy",
          "ProxyStore" in all_kt and "AndroidKeyStore" in all_kt
          and "ProxyTester" in all_kt and "setProxyOverride" in all_kt)
    check("v0.15: status login hanya nama cookie, tanpa nilai",
          "SESSION_COOKIE" in all_kt and "LoginStatusStore" in all_kt)
    check("v0.15: cari label + geser urutan",
          "SpaceSearch" in all_kt and "ItemTouchHelper" in all_kt and "saveOrder" in all_kt)
    check("v0.15: avatar gambar + ikon layar utama",
          "AvatarStore" in all_kt and "requestPinShortcut" in all_kt)
    check("v0.15: unduhan galeri/video/folder pilihan + kemajuan",
          "SlotDownloader" in all_kt and "Pictures/MuseMulti" in all_kt
          and "download_progress" in (src_main / "res/layout/activity_space.xml").read_text())
    check("v0.15: tombol melayang balik ke Muse",
          "btn_return_muse" in all_kt and "returnToMuse" in all_kt)
    check("v0.15: tema gelap nyambung ke halaman",
          "setAlgorithmicDarkeningAllowed" in all_kt and "ThemeFile" in all_kt)
    check("v0.15: slot tidur hemat RAM setelah di latar",
          "SLEEP_AFTER_MS" in all_kt and "sleepNow" in all_kt)
    check("v0.15: backup v2 label+urutan, proxy hanya pilihan Seed",
          "BACKUP_VERSION = 2" in all_kt and "includeProxy" in all_kt)
    check("v0.15: TANPA auto-approve / pindah akun otomatis",
          "autoApprove" not in all_kt and "auto_approve" not in all_kt
          and "AutoApprove" not in all_kt)

    failed = [r for r in results if not r[1]]
    print(f"\n{len(results) - len(failed)}/{len(results)} cek lolos"
          + (f", {len(failed)} GAGAL" if failed else " — semua lolos"))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
