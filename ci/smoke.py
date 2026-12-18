"""Drives the app on an emulator: update from 1.2, migration, main screens. Writes screenshots and fails on a crash."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

PKG = "com.smartir.remote"
OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)


def adb(*a, check=True, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=180)
    if check and r.returncode != 0:
        print("adb", a, r.stdout[-500:], r.stderr[-500:])
        raise SystemExit("adb failed")
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")


def shell(cmd, check=True):
    return adb("shell", cmd, check=check)


def nodes():
    for _ in range(6):
        shell("uiautomator dump /sdcard/u.xml", check=False)
        t = adb("exec-out", "cat", "/sdcard/u.xml", check=False)
        if "<hierarchy" in t:
            return [n.attrib for n in ET.fromstring(t[t.index("<hierarchy"):]).iter("node")]
        time.sleep(1)
    return []


def center(n):
    a, b, c, d = map(int, re.findall(r"\d+", n["bounds"]))
    return (a + c) // 2, (b + d) // 2


def find(text, exact=False):
    for n in nodes():
        for v in (n.get("text", ""), n.get("content-desc", "")):
            if (v == text) if exact else (text.lower() in v.lower() and v):
                return n
    return None


def wait(text, seconds=40, exact=False):
    end = time.time() + seconds
    while time.time() < end:
        n = find(text, exact)
        if n:
            return n
        time.sleep(1)
    shot("FAILED")
    print("visible:", [n.get("text") or n.get("content-desc") for n in nodes() if n.get("text") or n.get("content-desc")])
    raise SystemExit(f"not found on screen: {text}")


def tap(text, seconds=40, exact=False):
    x, y = center(wait(text, seconds, exact))
    shell(f"input tap {x} {y}")
    time.sleep(1.2)


def swipe(up=True):
    shell("input swipe 500 1500 500 600 300" if up else "input swipe 500 600 500 1500 300")
    time.sleep(0.8)


def shot(name):
    with open(os.path.join(OUT, name + ".png"), "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))


def back():
    shell("input keyevent 4")
    time.sleep(1)


def alive(step):
    log = adb("logcat", "-d", "-b", "crash", check=False)
    if PKG in log:
        print(log[-6000:])
        raise SystemExit("CRASH during: " + step)
    print("SMOKE ok:", step)


def launch():
    shell(f"am start -W -n {PKG}/.MainActivity")


def sql(q):
    return shell(f"sqlite3 /data/data/{PKG}/databases/smart_ir.db \"{q}\"")


mode = sys.argv[2]
if mode == "upgrade":
    old, new = sys.argv[3], sys.argv[4]
    adb("root"); time.sleep(3); adb("wait-for-device")
    adb("install", "-r", old)
    launch(); time.sleep(12)
    shell(f"am force-stop {PKG}")
    print("old version profiles:", sql("select count(*) from profiles"), "user_version:", sql("pragma user_version"))
    # a saved remote with one replaced button, a macro, and 3 downloaded profiles (one of them in use)
    cols = "id,brand,model,categories,protocol,address,subAddress,bits,commandsJson,source,license,notes,isUser"
    for pid in ("old_used", "old_override", "old_unused"):
        sql(f"insert into profiles({cols}) values('{pid}','LG','x','TV,SMART_TV','NEC',4,0,0,'{{\\\"MUTE\\\":{{\\\"code\\\":9,\\\"frequency\\\":null,\\\"raw\\\":null}},\\\"VOLUME_UP\\\":{{\\\"code\\\":2}}}}','irdb','','',0)")
    sql("insert into remotes(id,name,category,brand,model,protocol,profileId,status,verified,hidden,overrides,favorite,lastUsed,createdAt) values(5,'Zaldagi LG','TV','LG','x','NEC','old_used','FULL','MUTE','','{\\\"MUTE\\\": \\\"old_override\\\"}',1,0,1)")
    sql("insert into macros(remoteId,name,steps,delayMs) values(5,'Kino','MUTE,VOLUME_UP',500)")
    shell(f"chown -R $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/databases", check=False)
    adb("install", "-r", new)
    adb("logcat", "-b", "all", "-c", check=False)
    t = time.time(); launch(); tap("Got it", 60); wait("Zaldagi LG", 60)
    end = time.time() + 120
    while time.time() < end and "5450" not in (n := sql("select count(*) from profiles")) and int(n or 0) < 5400:
        time.sleep(1)
    print("new version profiles:", sql("select count(*) from profiles"), "after %.0f s" % (time.time() - t), "user_version:", sql("pragma user_version"))
    print("kept old profiles:", sql("select group_concat(id) from profiles where id like 'old_%'"))
    print("macros:", sql("select count(*) from macros"), "remotes:", sql("select count(*) from remotes"))
    assert "old_unused" not in sql("select group_concat(id) from profiles where id like 'old_%'")
    assert "old_override" in sql("select group_concat(id) from profiles where id like 'old_%'")
    alive("upgrade from 1.2 with a saved remote")
    shot("up_home")
    tap("Zaldagi LG"); wait("Volume +"); shot("up_remote"); alive("open remote saved by 1.2")
else:
    adb("root"); time.sleep(3); adb("wait-for-device")
    adb("install", "-r", sys.argv[3])
    adb("logcat", "-b", "all", "-c", check=False)
    launch(); wait("Xush kelibsiz", 60); shot("01_welcome"); tap("Tushunarli")
    time.sleep(25); shot("02_home"); alive("first launch")
    tap("Televizor, Smart TV", exact=True); wait("Mashhur"); time.sleep(1); shot("03_brands")
    tap("Samsung", exact=True); wait("Yoki modelni"); shot("04_models")
    tap("Samsung kodlarini"); wait("ta pult uchun"); time.sleep(1); shot("05_scan_setup")
    back(); back()
    tap("Hamma kodni sinash"); wait("ta pult uchun"); time.sleep(1); shot("06_scan_all")
    tap("Turbo"); tap("START", exact=True); time.sleep(4); shot("07_scanning")
    tap("TOPDIM!"); time.sleep(1); shot("08_found"); alive("scan and found")
    tap("Yo'q, keyingisi"); time.sleep(0.5); tap("Ha, ishladi"); wait("Tugmalarni tekshirish"); time.sleep(3); shot("09_confirm")
    tap("Ishlaydi", exact=True); tap("Pultni saqlash"); time.sleep(1); shot("10_save"); tap("Saqlash", exact=True)
    wait("Yoqish/o'chirish", 30); time.sleep(1); shot("11_remote"); alive("save and open remote")
    n = wait("Ovoz +"); x, y = center(n); shell(f"input tap {x} {y}"); shell(f"input swipe {x} {y} {x} {y} 900"); time.sleep(0.5)
    swipe(); shot("12_remote_bottom"); swipe(up=False); alive("press and hold keys")
    tap("Yana", exact=True); time.sleep(0.5); shot("13_menu"); tap("Taymer", exact=True); wait("Tugmani keyinroq"); shot("14_timer"); tap("Boshlash", exact=True)
    wait("qoldi"); shot("15_timer_running"); alive("timer")
    tap("Yana", exact=True); tap("Tugmalarni tuzatish"); time.sleep(1); shot("16_edit")
    tap("Ovoz +", exact=True); wait("Boshqa kodlar"); shot("17_fix"); tap("Boshqa kodni sinash"); time.sleep(1); tap("Ishladi, saqlash"); alive("replace a button")
    shell("input keyevent 24"); shell("input keyevent --longpress 25"); time.sleep(1); alive("volume keys")
    tap("Yana", exact=True); tap("Pultni ulashish"); time.sleep(3); shot("27_share"); alive("share"); back()
    if not find("Yana", exact=True): back()
    back(); time.sleep(1); shot("18_home_saved"); wait("Pultlarim", 5)
    swipe(); time.sleep(0.5); shot("19_home_bottom"); swipe(up=False)
    tap("Konditsioner", exact=True); wait("Mashhur"); tap("Hamma kodni sinash"); wait("ta pult uchun"); time.sleep(1); shot("20_ac_scan"); back(); back(); alive("air conditioner")
    tap("Model bo'yicha"); wait("Masalan"); tap("Masalan"); shell("input text 'samsung%sue'"); time.sleep(3); shot("21_search"); back(); back()
    if not find("Pultlarim"): back()
    tap("Sozlamalar", exact=True); wait("Mavzu"); shot("22_settings"); tap("Qorong'i"); time.sleep(1); swipe(); shot("23_settings_dark"); alive("settings")
    tap("Qo'shimcha kodlar"); tap("Yuklab olish", exact=True); time.sleep(1); wait("Qo'shildi", 240); shot("28_irdb"); print("irdb rows:", sql("select count(*) from profiles where id like 'i_%'")); alive("irdb download")
    swipe(up=False); swipe(up=False); tap("Русский"); time.sleep(3); shot("29_russian"); wait("Настройки"); tap("O'zbekcha"); time.sleep(3); wait("Sozlamalar"); alive("language switch")
    back(); time.sleep(1); shot("24_home_dark")
    x, y = center(wait("Televizor")); tap("Samsung") if find("Samsung") else None; time.sleep(2); shot("25_remote_dark")
    shell("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); shot("26_landscape"); alive("rotation")
    shell("settings put system user_rotation 0"); time.sleep(2)
    shell("input keyevent 3"); time.sleep(1)
    fire = sql("select id from timers limit 1").strip(); print("timer id", fire)
    print("alarm registered:", PKG + "/.timer.TimerReceiver" in shell("dumpsys alarm") or "com.smartir.remote.TIMER" in shell("dumpsys alarm"))
    shell(f"am broadcast -a com.smartir.remote.TIMER -n {PKG}/.timer.TimerReceiver --el timerId {fire}"); time.sleep(4)
    print("timers left after firing:", sql("select count(*) from timers")); alive("timer fires in background")
    shell(f"am broadcast -a android.intent.action.MY_PACKAGE_REPLACED -n {PKG}/.timer.TimerReceiver", check=False); time.sleep(2); alive("boot receiver")
print("SMOKE done")
