"""Siqilgan (R8) Play paketini emulyatorda foydalanuvchi kabi ishlatib ko'radi: python3 tools/emu/run.py universal.apk"""
import re, subprocess, sys, time, os, xml.etree.ElementTree as ET

PKG = "uz.qulayofis"
os.makedirs("shots", exist_ok=True); os.makedirs("emu_files", exist_ok=True)
MIME = {"docx": "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xlsx": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "pptx": "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "pdf": "application/pdf", "jpg": "image/jpeg"}


def adb(*a, t=90, b=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=t)
    return r.stdout if b else (r.stdout + r.stderr).decode("utf8", "replace")


def sh(c, t=90): return adb("shell", c, t=t)


def make():
    import docx, openpyxl, pptx
    from openpyxl.chart import BarChart, Reference
    from reportlab.pdfgen import canvas
    from PIL import Image, ImageDraw, ImageFont
    d = docx.Document(); d.add_heading("Emuword sarlavha", 0); d.add_paragraph("Emuword matni"); t = d.add_table(2, 2); t.cell(0, 0).text = "Katakword"; d.save("emu_files/a.docx")
    w = openpyxl.Workbook(); s = w.active
    for i in range(1, 6): s.append([f"Emuexcel{i}", i * 111])
    c = BarChart(); c.add_data(Reference(s, min_col=2, min_row=1, max_row=5)); s.add_chart(c, "D2"); w.save("emu_files/b.xlsx")
    p = pptx.Presentation(); l = p.slides.add_slide(p.slide_layouts[0]); l.shapes.title.text = "Emuslayd"; p.save("emu_files/c.pptx")
    v = canvas.Canvas("emu_files/d.pdf")
    for i in (1, 2): v.setFont("Helvetica", 24); v.drawString(80, 700, f"Emupdf text page {i}"); v.setFont("Helvetica", 12); [v.drawString(80, 660 - k * 18, f"Line {k}: this paragraph holds enough ordinary text for the converter.") for k in range(20)]; v.showPage()
    v.save()
    im = Image.new("RGB", (1200, 1600), "white"); g = ImageDraw.Draw(im); f = ImageFont.load_default(54)
    for i, x in enumerate(["The library opens every", "morning at nine and the", "children read many books", "about science and history.", "Teachers help them learn", "new words in the evening."]): g.text((110, 200 + i * 130), x, "black", font=f)
    im.save("emu_files/scan.pdf", resolution=150)
    # telefon surati: stolda qiya yotgan varaq, teskari olingan, bir tomoni soyada
    ph = Image.new("RGB", (2400, 3200), (92, 70, 52)); W, H = im.size; q = [(330, 380), (2090, 460), (2010, 2850), (260, 2760)]
    import numpy as np
    A = []; B = []
    for (x, y), (u, v2) in zip(q, [(0, 0), (W, 0), (W, H), (0, H)]): A += [[x, y, 1, 0, 0, 0, -u * x, -u * y], [0, 0, 0, x, y, 1, -v2 * x, -v2 * y]]; B += [u, v2]
    co = np.linalg.solve(np.array(A, float), np.array(B, float)); m = Image.new("L", im.size, 255).transform(ph.size, Image.PERSPECTIVE, co, Image.BICUBIC)
    ph.paste(im.transform(ph.size, Image.PERSPECTIVE, co, Image.BICUBIC), (0, 0), m)
    sh_ = np.linspace(1, .5, 2400)[None, :, None]; Image.fromarray((np.asarray(ph) * sh_).astype("uint8")).rotate(180).save("emu_files/foto.jpg", quality=92)


def shot(n):
    from PIL import Image
    import io
    try: Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", b=True))).convert("RGB").resize((432, 960)).save(f"shots/{n}.jpg", quality=70)
    except Exception as e: print("shot", e)


def nodes():
    for _ in range(4):
        sh("rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml")
        x = adb("exec-out", "cat", "/sdcard/w.xml")
        i = x.find("<?xml")
        if i >= 0:
            try:
                ns = [n.attrib for n in ET.fromstring(x[i:]).iter("node")]
                # emulyatorning o'z dasturi (Launcher, System UI) qotsa — "Wait"; bizning ilova qotsa oyna qoladi va sinov yiqiladi
                if any("responding" in n.get("text", "") and "QulayOfis" not in n["text"] for n in ns):
                    w = [n for n in ns if n.get("text") == "Wait"]
                    if w: click(w[0]); continue
                return ns
            except ET.ParseError: pass
        time.sleep(1)
    return []


def find(pat, ns=None):
    r = re.compile(pat, re.I)
    return [n for n in (ns if ns is not None else nodes()) if r.search(n.get("text", "")) or r.search(n.get("content-desc", ""))]


def wait(pat, t=40):
    e = time.time() + t
    while time.time() < e:
        f = find(pat)
        if f: return f
        time.sleep(1)
    raise AssertionError(f"ko'rinmadi: {pat}; ekranda: {[n['text'] for n in nodes() if n.get('text')][:25]}")


def click(n):
    a, b, c, d = map(int, re.findall(r"\d+", n["bounds"])); sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); time.sleep(1.2)


def tap(pat, t=30, last=False, scroll=False):
    for _ in range(8 if scroll else 1):
        try:
            f = wait(pat, 3 if scroll else t)
            # ro'yxatdagi band pastki menyu ostida qolsa, bosish menyuga tushadi — avval yana suramiz
            y = sum(map(int, re.findall(r"\d+", f[-1 if last else 0]["bounds"])[1::2])) // 2
            if scroll and y > 2000: raise AssertionError("menyu ostida")
            return click(f[-1 if last else 0])
        except AssertionError:
            if not scroll: raise
            sh("input swipe 500 1700 500 900 400"); time.sleep(1)
    raise AssertionError(f"topilmadi: {pat}")


def uri(name):
    for _ in range(10):
        o = sh("content query --uri content://media/external/file --projection _id:_display_name")
        m = re.search(r"_id=(\d+), _display_name=" + re.escape(name), o)
        if m: return "content://media/external/file/" + m[1]
        time.sleep(1)
    raise AssertionError("media: " + name)


def view(name): return sh(f"am start -W -a android.intent.action.VIEW -d {uri(name)} -t {MIME[name.split('.')[-1]]} --grant-read-uri-permission -n {PKG}/uz.kitobskaner.MainActivity")


def crash():
    o = adb("logcat", "-d", "-b", "crash")
    a = [l for l in adb("logcat", "-d", "-s", "ActivityManager:E").splitlines() if "ANR in " + PKG in l]
    if a: return PKG + " ANR " + a[0]
    return o if PKG in o else ""


res = []


def step(name, fn):
    if os.environ.get("ONLY") and not re.search(os.environ["ONLY"], name): return
    t = time.time(); err = ""
    try: fn()
    except Exception as e: err = f"{type(e).__name__}: {str(e)[:700]}"
    shot(name); c = crash()
    if c: err += "\nCRASH " + c[-2500:]; adb("logcat", "-b", "crash", "-c")
    res.append((name, not err)); print(f"EMU {'OK  ' if not err else 'XATO'} {name} {time.time() - t:.0f}s {err}", flush=True)


def fresh(): sh(f"am force-stop {PKG}"); sh(f"am start -W -n {PKG}/uz.kitobskaner.MainActivity"); time.sleep(2)


def pick(name):
    """Tizim fayl tanlagichida faylni topib bosadi."""
    try: wait(re.escape(name), 6)
    except AssertionError:
        tap("Show roots", 10); tap("^Downloads$", 10, last=True)
    tap(re.escape(name), 15)


def tool(t): fresh(); tap("^Tools$"); tap(t, scroll=True)


def s_open(name, word):
    def f():
        view(name)
        try: wait(word, 25)
        except AssertionError: sh("input swipe 500 900 500 800 200"); wait(word, 25)
    return f


def s_ocr():
    """Skanerlangan PDF: Tesseract (C++), WorkManager va loyiha saqlash birga ishlaydi."""
    tool("^PDF → Text$"); pick("scan.pdf"); tap("^CONVERT$", 20, last=True); tap("^Recognize text$", 60); e = time.time() + 240
    while time.time() < e:
        ns = nodes(); x = [n["text"] for n in ns if n.get("text")]
        if find(r"library|1 */ *1|ready|recognized", ns) and not find("Recognizing", ns): break
        time.sleep(4)
    print("EMU ocr ekrani", x[:30]); shot("06a_loyiha")
    # til faqat aniqlangan matndan topiladi: "English" chiqqani OCR ishlaganini bildiradi
    wait("Text ready", 5); wait("Auto: English", 5)


def pinch(d0, d1, cx=540, cy=1300, n=14):
    """Haqiqiy ikki barmoqli ishora: yadro darajasidagi hodisalar (su kerak)."""
    dev = None
    for b in sh("su 0 getevent -lp").split("add device"):
        if "ABS_MT_SLOT" not in b: continue
        name = re.search(r'name:\s+"(.*?)"', b)[1]
        # har bir ekranning o'z sensori bor: asosiysi — "..._1" ("_10", "_11" emas)
        if dev is None or name.endswith("_1"):
            dev = re.search(r"/dev/input/event\d+", b)[0]; mx = int(re.search(r"ABS_MT_POSITION_X.*?max (\d+)", b)[1]); my = int(re.search(r"ABS_MT_POSITION_Y.*?max (\d+)", b)[1]); nm = name
    X = lambda v: int(v / 1080 * mx); Y = lambda v: int(v / 2400 * my); c = []
    def ev(t, k, v): c.append(f"sendevent {dev} {t} {k} {v}")
    for i in range(n + 1):
        d = d0 + (d1 - d0) * i / n
        for f, x in ((0, cx - d / 2), (1, cx + d / 2)):
            ev(3, 47, f)
            if i == 0: ev(3, 57, 100 + f)
            ev(3, 53, X(x)); ev(3, 54, Y(cy))
            if i == 0: ev(3, 58, 512); ev(3, 48, 5)
        if i == 0: ev(1, 330, 1)
        ev(0, 0, 0)
    for f in (0, 1): ev(3, 47, f); ev(3, 57, 4294967295)
    ev(1, 330, 0); ev(0, 0, 0)
    open("pinch.sh", "w").write("\n".join(c)); adb("push", "pinch.sh", "/data/local/tmp/pinch.sh")
    print("EMU ishora", nm, dev, mx, my, sh("su 0 sh /data/local/tmp/pinch.sh").strip()[:200]); time.sleep(2)


def width(pat):
    a, _, c, _ = map(int, re.findall(r"\d+", wait(pat, 20)[0]["bounds"])); return c - a


def s_zoom():
    """Chimdib uzoqlashtirish: Excel jadvali ham, Word ham 100% dan kichrayadi, keyin qaytadi."""
    for name, word in (("b.xlsx", "Emuexcel3"), ("a.docx", "Emuword sarlavha")):
        view(name); time.sleep(3); w0 = width(word); pinch(900, 350); w1 = width(word); shot("13_" + name[-4:] + "_uzoq"); pinch(300, 900); w2 = width(word); shot("13_" + name[-4:] + "_yaqin")
        print("EMU masshtab", name, w0, w1, w2)
        if not (w1 < w0 * .75 and w2 > w1 * 1.4): raise AssertionError(f"{name}: {w0} {w1} {w2}")
    view("d.pdf"); time.sleep(3); pinch(900, 400); shot("13_pdf_uzoq"); pinch(300, 900); shot("13_pdf_yaqin")


def s_photo():
    """Oddiy skan: surat ulashiladi → kesiladi, tik qilinadi → oq-qora → skan PDF (matn olishsiz)."""
    sh(f"am force-stop {PKG}")
    sh(f"am start -W -a android.intent.action.SEND -d {uri('foto.jpg')} -t image/jpeg --eu android.intent.extra.STREAM {uri('foto.jpg')} --grant-read-uri-permission -n {PKG}/uz.kitobskaner.MainActivity")
    wait("Look — all pages", 60); time.sleep(8); shot("12a_skan")
    if find("Recognizing"): raise AssertionError("matn olish o'zi boshlandi")
    tap("^Black & white$"); time.sleep(3); shot("12b_oqqora")
    tap("^Save PDF$"); wait("^Scan PDF$"); time.sleep(3); shot("12c_eksport"); tap("^Save$|Save PDF|Export", 10, last=True); time.sleep(5); shot("12d_saqlandi")
    wait(r"\.pdf|saved|Share|Open", 30)


def s_protect():
    tool("^Password-protect PDF$"); pick("d.pdf"); wait("Set password")
    ed = [n for n in nodes() if n.get("class") == "android.widget.EditText"]; click(ed[0]); sh("input text 12345"); sh("input keyevent 4"); time.sleep(1)
    tap("^Set password$", last=True); f = wait("himoyalangan", 60); click(f[0]); time.sleep(3); ed = [n for n in nodes() if n.get("class") == "android.widget.EditText"]
    if ed: click(ed[0]); sh("input text 12345"); sh("input keyevent 66"); time.sleep(1); f = find("^OK$|^Open$|^Ok$"); f and click(f[-1])
    time.sleep(3)


def conv(t, ext):
    def f(): tool(f"^PDF → {t}$"); pick("d.pdf"); time.sleep(2); tap("^CONVERT$", 20, last=True); wait(rf"\.{ext}", 90)
    return f


def s_edit():
    """Word: tahrirga kirish, yozish, saqlash."""
    view("a.docx"); wait("Emuword matni"); tap("^Edit$"); time.sleep(3); tap("Emuword matni"); sh("input text QOSHILDI"); time.sleep(1); shot("11a_yozildi"); wait("QOSHILDI", 15)
    tap("^Save$", 10); time.sleep(3); print("EMU saqlash", [n["text"] for n in nodes() if n.get("text")][:20])
    f = find("Save as a new copy"); f and click(f[0]); time.sleep(4)


def s_new():
    fresh(); tap("^Excel$|^Sheet$|^Spreadsheet$"); tap("^Create$", last=True); time.sleep(4); wait("^A$|^Home$|^Edit$|Save", 30)


make(); print(adb("install", "-r", sys.argv[1], t=240)); sh("settings put secure immersive_mode_confirmations confirmed"); sh("settings put global hide_error_dialogs 1")  # Launcher qotgani haqidagi oyna sinovni to'smasin; ilovaning o'z ANR'i jurnaldan topiladi
for p in ("CAMERA", "POST_NOTIFICATIONS"): sh(f"pm grant {PKG} android.permission.{p}")
for f in os.listdir("emu_files"): adb("push", "emu_files/" + f, "/sdcard/Download/" + f); sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/{f}")
sh("content call --uri content://media --method scan_volume --arg external_primary"); adb("logcat", "-b", "all", "-c")
step("01_start", lambda: (fresh(), wait("^Tools$", 60)))
step("02_word", s_open("a.docx", "Emuword matni")); step("03_excel", s_open("b.xlsx", "Emuexcel3"))
step("04_ppt", s_open("c.pptx", "Emuslayd")); step("05_pdf", s_open("d.pdf", "1 / 2|d.pdf"))
step("06_ocr", s_ocr); step("07_parol", s_protect); step("08_pdf_matn", conv("Text", "txt")); step("08b_pdf_word", conv("Word", "docx")); step("08c_pdf_excel", conv("Excel", "xlsx")); step("09_yangi_excel", s_new)
step("11_word_tahrir", s_edit); step("12_oddiy_skan", s_photo); step("13_masshtab", s_zoom)
step("10_vositalar", lambda: (fresh(), tap("^Tools$"), wait("Compress PDF|Scan")))
log = adb("logcat", "-d")
for l in [l for l in log.splitlines() if re.search(r"ClassNotFound|NoSuchMethod|NoSuchField|NoClassDef|UnsatisfiedLink|Serializer for class", l)][:30]: print("EMU LOG", l[:300])
print("EMU yakun", sum(o for _, o in res), "/", len(res)); sys.exit(0 if all(o for _, o in res) else 1)
