"""Builds the sample tree on the PC for seed.py. All names and content are invented."""
import colorsys
import math
import os
import random
import shutil
import struct
import subprocess
import sys
import venv
import wave
import zipfile
from collections import Counter
from datetime import timedelta, timezone
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

MB = 1024 * 1024
WA = "Android/media/com.whatsapp/WhatsApp"
WB = "Android/media/com.whatsapp.w4b/WhatsApp Business"


def find_ffmpeg(work):
    """ffmpeg is not assumed to be installed: a private venv brings its own binary."""
    if shutil.which("ffmpeg"):
        return shutil.which("ffmpeg")
    python = work / "venv" / ("Scripts/python.exe" if os.name == "nt" else "bin/python")
    ask = [str(python), "-c", "import imageio_ffmpeg as f; print(f.get_ffmpeg_exe())"]
    if not python.exists() or subprocess.run(ask, capture_output=True).returncode:
        print("  installing imageio-ffmpeg into a private venv ...")
        venv.create(work / "venv", with_pip=True)
        subprocess.check_call([str(python), "-m", "pip", "install", "-q", "imageio-ffmpeg"])
    return subprocess.check_output(ask, text=True).strip()


# ---------------------------------------------------------------- pictures

def colour(rng, saturation=0.65, value=0.9, alpha=255):
    rgb = colorsys.hsv_to_rgb(rng.random(), saturation, value)
    return (*(int(c * 255) for c in rgb), alpha)


def scene(rng, w, h):
    """A background plus big overlapping circles and fine dots (the dots show sharpness)."""
    shapes = [(rng.uniform(0, w), rng.uniform(0, h), rng.uniform(h / 14, h / 4), colour(rng, alpha=165))
              for _ in range(14)]
    shapes += [(rng.uniform(0, w), rng.uniform(0, h), rng.uniform(2, 6), colour(rng, 0.9, 0.3))
               for _ in range(220)]
    return colour(rng, 0.45, 0.85)[:3], shapes


def render(picture, size, shift=(0, 0)):
    background, shapes = picture
    image = Image.new("RGB", size, background)
    draw = ImageDraw.Draw(image, "RGBA")
    for x, y, r, fill in shapes:
        x, y = x + shift[0], y + shift[1]
        draw.ellipse((x - r, y - r, x + r, y + r), fill=fill, outline=(255, 255, 255, 200))
    return image


def screen(rng):
    """Something that looks like an app screen: bars, cards and lines of text."""
    image = Image.new("RGB", (720, 1600), (244, 244, 248))
    draw = ImageDraw.Draw(image)
    accent = colour(rng, 0.7, 0.75)[:3]
    draw.rectangle((0, 0, 720, 150), fill=accent)
    draw.text((40, 70), rng.choice(["Catatan", "Jadwal", "Belanja", "Cuaca", "Pesan"]), fill="white", font_size=44)
    for row in range(6):
        top = 190 + row * 225
        draw.rounded_rectangle((30, top, 690, top + 200), 24, fill="white")
        draw.ellipse((55, top + 40, 175, top + 160), fill=colour(rng)[:3])
        for line in range(3):
            draw.rectangle((210, top + 48 + line * 42, 210 + rng.randrange(200, 440), top + 68 + line * 42),
                           fill=(150, 150, 160))
    return image


def jpeg(image, path, taken=None):
    exif = Image.Exif()
    if taken:
        stamp, zone = taken.strftime("%Y:%m:%d %H:%M:%S"), taken.strftime("%z")
        exif[0x0132] = stamp
        details = exif.get_ifd(0x8769)
        details[0x9003] = stamp  # DateTimeOriginal
        details[0x9011] = f"{zone[:3]}:{zone[3:5]}"  # without it MediaStore has to guess the zone
    image.save(path, "JPEG", quality=85, exif=exif)


# ---------------------------------------------------------------- video, audio, documents

def run(ffmpeg, *args):
    subprocess.run([ffmpeg, "-v", "error", "-y", *map(str, args)], check=True)


def loop_video(ffmpeg, path, rng, w, h, fps=15, seconds=10):
    """Circles orbiting on a plain background; one seamless loop, later repeated without re-encoding."""
    background = colour(rng, 0.5, 0.55)[:3]
    balls = [(rng.uniform(0, w), rng.uniform(0, h), rng.uniform(20, w / 4), rng.uniform(w / 16, w / 6),
              rng.choice([-2, -1, 1, 2]), rng.uniform(0, 6.3), colour(rng, alpha=180)) for _ in range(7)]
    encoder = subprocess.Popen(
        [ffmpeg, "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{w}x{h}", "-r", str(fps),
         "-i", "-", "-c:v", "libx264", "-preset", "veryfast", "-bf", "0", "-g", str(fps),
         "-pix_fmt", "yuv420p", str(path)], stdin=subprocess.PIPE)
    for frame in range(fps * seconds):
        image = Image.new("RGB", (w, h), background)
        draw = ImageDraw.Draw(image, "RGBA")
        for x, y, orbit, r, turns, phase, fill in balls:
            angle = phase + turns * 2 * math.pi * frame / (fps * seconds)
            cx, cy = x + orbit * math.cos(angle), y + orbit * math.sin(angle)
            draw.ellipse((cx - r, cy - r, cx + r, cy + r), fill=fill)
        encoder.stdin.write(image.tobytes())
    encoder.stdin.close()
    if encoder.wait():
        sys.exit("ffmpeg could not encode the sample video.")


def free_box(path, size):
    """Grow an MP4 to `size` bytes with a trailing `free` box; players skip it."""
    extra = size - path.stat().st_size
    with open(path, "ab") as out:
        out.write(struct.pack(">I4s", extra, b"free"))
        for left in range(extra - 8, 0, -4 * MB):
            out.write(bytes(min(left, 4 * MB)))


def tone_wav(path, seconds, pitch):
    rate = 22050
    wave_cycle = b"".join(struct.pack("<h", int(6000 * math.sin(2 * math.pi * i / (rate // pitch))))
                          for i in range(rate // pitch))
    with wave.open(str(path), "wb") as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(rate)
        out.writeframes(wave_cycle * int(seconds * rate / (rate // pitch)))


def pdf(title, rng, size):
    """A valid one-page PDF of exactly `size` bytes."""
    def assemble(filler):
        text = f"BT /F1 20 Tf 60 760 Td ({title}) Tj ET\n%{filler}\n".encode()
        objects = [b"<</Type/Catalog/Pages 2 0 R>>", b"<</Type/Pages/Kids[3 0 R]/Count 1>>",
                   b"<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]/Contents 4 0 R"
                   b"/Resources<</Font<</F1 5 0 R>>>>>>",
                   b"<</Length %d>>stream\n%sendstream" % (len(text), text),
                   b"<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>"]
        body, offsets = b"%PDF-1.4\n", []
        for number, item in enumerate(objects, 1):
            offsets.append(len(body))
            body += b"%d 0 obj\n%s\nendobj\n" % (number, item)
        table = b"xref\n0 6\n0000000000 65535 f \n" + b"".join(b"%010d 00000 n \n" % o for o in offsets)
        return body + table + b"trailer\n<</Size 6/Root 1 0 R>>\nstartxref\n%d\n%%%%EOF\n" % len(body)

    filler = rng.randbytes(size // 2).hex()
    length = len(filler)
    for _ in range(3):  # offsets gain a digit now and then, so settle on the exact length
        length += size - len(assemble(filler[:length]))
    return assemble(filler[:length])


def docx(path, text):
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as out:
        out.writestr("[Content_Types].xml", '<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/'
                     'package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxml'
                     'formats-package.relationships+xml"/><Default Extension="xml" ContentType="application/vnd.'
                     'openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>')
        out.writestr("_rels/.rels", '<?xml version="1.0"?><Relationships xmlns="http://schemas.openxmlformats.org/'
                     'package/2006/relationships"><Relationship Id="r1" Type="http://schemas.openxmlformats.org/'
                     'officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>')
        out.writestr("word/document.xml", '<?xml version="1.0"?><w:document xmlns:w="http://schemas.openxmlformats.'
                     f'org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>{text}</w:t></w:r></w:p></w:body>'
                     '</w:document>')


# ---------------------------------------------------------------- the tree

class Tree:
    def __init__(self, root, now):
        self.root, self.now = root, now
        self.counts, self.videos, self.trash = Counter(), [], []
        self.size = self.empty_folders = 0

    def ago(self, days=0, **extra):
        return self.now - timedelta(days=days, **extra)

    def path(self, rel):
        target = self.root / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        return target

    def done(self, category, rel, when):
        """Stamp the modification time and count the file."""
        target = self.root / rel
        os.utime(target, (when.timestamp(), when.timestamp()))
        self.counts[category] += 1
        self.size += target.stat().st_size

    def put(self, category, rel, data, when):
        self.path(rel).write_bytes(data)
        self.done(category, rel, when)

    def copy(self, category, source, rel, when):
        shutil.copyfile(source, self.path(rel))
        self.done(category, rel, when)


def build(root, profile, now, work, apk):
    full = profile == "full"
    rng = random.Random(2026)
    tree = Tree(root, now)
    ffmpeg = find_ffmpeg(work)

    loops = work / "loops"
    loops.mkdir(exist_ok=True)
    wide = [loops / f"wide{i}.mp4" for i in range(8)]
    tall = [loops / f"tall{i}.mp4" for i in range(5)]
    for path in wide:
        loop_video(ffmpeg, path, rng, 640, 360)
    for path in tall:
        loop_video(ffmpeg, path, rng, 360, 780)

    def video(category, rel, start, seconds, loop, size=0, visible=True):
        """`start` is when recording began; the file time is when it ended."""
        target = tree.path(rel)
        made = start.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.000000Z")
        run(ffmpeg, "-stream_loop", "-1", "-i", loop, "-t", seconds, "-c", "copy",
            "-metadata", f"creation_time={made}", "-movflags", "+faststart", target)
        if size:
            free_box(target, size * MB)
        tree.done(category, rel, start + timedelta(seconds=seconds))
        if visible:
            tree.videos.append((rel, seconds))

    def photo(category, rel, taken, picture=None, blur=0, shift=(0, 0), size=(1200, 900)):
        image = render(picture or scene(rng, *size), size, shift)
        if blur:
            image = image.filter(ImageFilter.GaussianBlur(blur))
        jpeg(image, tree.path(rel), taken)
        tree.done(category, rel, taken)

    # --- camera photos: four makers' naming styles, spread over three years, then two bursts
    def camera_name(t, style):
        return [f"IMG{t:%Y%m%d%H%M%S}.jpg", f"{t:%Y%m%d_%H%M%S}.jpg", f"IMG_{t:%Y%m%d_%H%M%S}.jpg",
                f"PXL_{t:%Y%m%d_%H%M%S}{rng.randrange(1000):03}.jpg"][style]

    singles = []
    for i in range(52):
        taken = tree.ago(2 + i * 21, seconds=rng.randrange(60000))
        rel = f"DCIM/Camera/{camera_name(taken, i % 4)}"
        photo("camera photos", rel, taken)
        singles.append(rel)
    for days, sharp in ((6, 2), (140, 1)):
        base, start = scene(rng, 1200, 900), tree.ago(days, hours=3)
        for i in range(4):
            taken = start + timedelta(seconds=i)
            photo("camera photos", f"DCIM/Camera/{camera_name(taken, 2)}", taken, base,
                  blur=0 if i == sharp else 3 + i, shift=(i * 6, i * 3))

    # --- screenshots: OPPO and Samsung style names in two folders, and one burst
    def screenshot(taken, oppo, folder):
        name = (f"Screenshot_{taken:%Y-%m-%d-%H-%M-%S}-{rng.randrange(100):02}_{rng.randbytes(16).hex()}.jpg"
                if oppo else f"Screenshot_{taken:%Y%m%d_%H%M%S}_{rng.choice(['Catatan', 'Peramban', 'Galeri'])}.jpg")
        jpeg(screen(rng), tree.path(f"{folder}/{name}"), taken)
        tree.done("screenshots", f"{folder}/{name}", taken)

    for i in range(21):
        screenshot(tree.ago(1 + i * 17, seconds=rng.randrange(60000)), i % 2 == 0,
                   "Pictures/Screenshots" if i % 3 else "DCIM/Screenshots")
    burst = tree.ago(4, hours=2)
    for i in range(4):
        screenshot(burst + timedelta(seconds=i), True, "DCIM/Screenshots")

    # --- camera videos: (days old, seconds, size in MB for full, for small)
    camera = [(1, 8, 0, 0), (3, 12, 0, 0), (9, 90, 400, 130), (16, 45, 130, 0), (30, 15, 0, 0),
              (44, 22, 0, 0), (75, 61, 0, 0), (120, 34, 0, 0), (200, 18, 0, 0), (330, 52, 0, 0),
              (500, 27, 0, 0), (800, 10, 0, 0)]
    for i, (days, seconds, big, little) in enumerate(camera):
        start = tree.ago(days, hours=1, seconds=rng.randrange(30000))
        name = [f"VID{start:%Y%m%d%H%M%S}", f"{start:%Y%m%d_%H%M%S}", f"VID_{start:%Y%m%d_%H%M%S}",
                f"PXL_{start:%Y%m%d_%H%M%S}{rng.randrange(1000):03}"][i % 4]
        video("camera videos", f"DCIM/Camera/{name}.mp4", start, seconds, wide[i % 8], big if full else little)

    # --- screen recordings: a moment with 4 takes, one with 2, three lone very short clips
    def record(start, seconds, loop):
        name = f"Record_{start:%Y-%m-%d-%H-%M-%S}_{rng.randbytes(16).hex()}.mp4"
        video("screen recordings", f"Movies/ScreenRecord/{name}", start, seconds, tall[loop % 5])

    first = tree.ago(2, hours=5)
    for i, (offset, seconds) in enumerate(((0, 9), (12, 22), (37, 6), (45, 48))):
        record(first + timedelta(seconds=offset), seconds, i)
    second = tree.ago(11, hours=4)
    for i, (offset, seconds) in enumerate(((0, 14), (19, 33))):
        record(second + timedelta(seconds=offset), seconds, i + 2)
    for i, (days, seconds) in enumerate(((5, 1), (23, 2), (61, 3))):
        record(tree.ago(days, hours=6), seconds, i + 1)

    long_name = ("Rekaman rapat koordinasi panitia pentas seni akhir tahun bagian kedua "
                 "setelah istirahat siang versi belum dipotong untuk diarsipkan.mp4")
    video("other videos", f"Movies/{long_name}", tree.ago(70), 40, wide[3])
    video("other videos", "Movies/Jum'at santai \U0001F389.mp4", tree.ago(25), 24, wide[5])

    # --- WhatsApp
    def pictures(category, folder, days, first_number=1, size=(800, 600)):
        for number, age in enumerate(days, first_number):
            when = tree.ago(age, hours=2, minutes=number)
            photo(category, f"{folder}/IMG-{when:%Y%m%d}-WA{number:04}.jpg", when, size=size)

    def clips(folder, items, visible=True):
        for number, (days, seconds, big) in enumerate(items, 1):
            when = tree.ago(days, hours=3, minutes=number)
            video("WhatsApp", f"{folder}/VID-{when:%Y%m%d}-WA{number:04}.mp4", when, seconds,
                  wide[number % 8], big if full else 0, visible)

    def documents(category, folder, names):
        for i, (name, days, kb) in enumerate(names):
            tree.put(category, f"{folder}/{name}", pdf(name[:-4], rng, kb * 1024), tree.ago(days, minutes=i))

    def hide(folder):
        tree.put("WhatsApp", f"{folder}/.nomedia", b"", tree.ago(200))

    media = f"{WA}/Media"
    clips(f"{media}/WhatsApp Video", [(2, 20, 14), (15, 45, 22), (60, 11, 0), (320, 30, 9)])
    clips(f"{media}/WhatsApp Video/Sent", [(4, 16, 8), (90, 25, 0)], visible=False)
    pictures("WhatsApp", f"{media}/WhatsApp Images", [1, 2, 3, 8, 13, 21, 40, 95, 180, 400])
    pictures("WhatsApp", f"{media}/WhatsApp Images/Sent", [5, 18, 77, 210])
    documents("WhatsApp", f"{media}/WhatsApp Documents",
              [("Undangan rapat warga.pdf", 6, 240), ("Jadwal ronda.pdf", 33, 90),
               ("Proposal kegiatan.pdf", 150, 1400), ("Daftar harga katering.pdf", 340, 600)])
    documents("WhatsApp", f"{media}/WhatsApp Documents/Sent",
              [("Laporan kas bulanan.pdf", 12, 320), ("Surat izin.pdf", 64, 120)])
    for folder in ("WhatsApp Video", "WhatsApp Images", "WhatsApp Documents"):
        hide(f"{media}/{folder}/Sent")

    voice = tree.ago(7)
    week = f"{voice.isocalendar().year}{voice.isocalendar().week:02}"
    for i, seconds in enumerate((3, 8, 21, 5, 40, 12, 6, 17), 1):
        rel = f"{media}/WhatsApp Voice Notes/{week}/PTT-{voice:%Y%m%d}-WA{i:04}.opus"
        run(ffmpeg, "-f", "lavfi", "-i", f"sine=frequency={200 + i * 45}:duration={seconds}",
            "-c:a", "libopus", "-b:a", "24k", tree.path(rel))
        tree.done("WhatsApp", rel, voice + timedelta(minutes=i))
    for i in range(1, 7):
        sticker = Image.new("RGBA", (512, 512))
        draw = ImageDraw.Draw(sticker)
        draw.ellipse((40, 40, 472, 472), fill=colour(rng), outline="white", width=20)
        draw.ellipse((160, 170, 210, 220), fill="black")
        draw.ellipse((300, 170, 350, 220), fill="black")
        draw.arc((150, 200, 360, 380), 20, 160, fill="black", width=16)
        rel = f"{media}/WhatsApp Stickers/STK-{voice:%Y%m%d}-WA{i:04}.webp"
        sticker.save(tree.path(rel), "WEBP")
        tree.done("WhatsApp", rel, tree.ago(9 + i))

    statuses = f"{media}/.Statuses"
    for i in range(2):
        photo("WhatsApp", f"{statuses}/{rng.randbytes(16).hex()}.jpg", tree.ago(hours=3 + i), size=(600, 800))
        video("WhatsApp", f"{statuses}/{rng.randbytes(16).hex()}.mp4", tree.ago(hours=6 + i), 9 + i,
              tall[i], visible=False)

    def backups(category, folder, megabytes, older):
        tree.put(category, f"{folder}/msgstore.db.crypt15", rng.randbytes(megabytes * MB), tree.ago(hours=2))
        for day in range(1, older + 1):
            when = tree.ago(day, hours=1)
            tree.put(category, f"{folder}/msgstore-{when:%Y-%m-%d}.1.db.crypt15",
                     rng.randbytes(megabytes * MB), when)

    backups("WhatsApp", f"{WA}/Databases", 8, 3)

    business = f"{WB}/Media"
    pictures("WhatsApp Business", f"{business}/WhatsApp Business Images", [3, 27, 111])
    pictures("WhatsApp Business", f"{business}/WhatsApp Business Images/Sent", [14])
    documents("WhatsApp Business", f"{business}/WhatsApp Business Documents", [("Faktur pesanan 017.pdf", 19, 180)])
    tree.put("WhatsApp Business", f"{business}/WhatsApp Business Images/Sent/.nomedia", b"", tree.ago(200))
    backups("WhatsApp Business", f"{WB}/Databases", 2, 1)

    # --- exact duplicates, and a same-size pair that differs
    original = singles[3]
    taken = tree.ago(2 + 3 * 21)
    tree.copy("duplicates", root / original, f"Download/{Path(original).name}", tree.ago(20))
    tree.copy("duplicates", root / original, f"{media}/WhatsApp Images/IMG-{taken:%Y%m%d}-WA0099.jpg",
              tree.ago(30))
    for first_rel, second_rel, kb in (("Download/Tagihan listrik.pdf", "Download/Tagihan listrik (1).pdf", 350),
                                      ("Documents/Kerja/Kontrak sewa.pdf",
                                       "Documents/Arsip/Kontrak sewa.pdf", 900)):
        tree.put("duplicates", first_rel, pdf("Salinan", rng, kb * 1024), tree.ago(48))
        tree.copy("duplicates", root / first_rel, second_rel, tree.ago(41))
    for letter in "AB":
        tree.put("same size pair", f"Download/Daftar hadir {letter}.pdf",
                 pdf(f"Daftar hadir {letter}", rng, 512 * 1024), tree.ago(35))

    # --- Download
    documents("downloads", "Download",
              [("Panduan pendaftaran.pdf", 2, 800), ("Modul praktikum 3.pdf", 14, 2200),
               ("Tiket acara.pdf", 90, 150), ("Resep masakan rumahan.pdf", 240, 1100)])
    for name, days, extracted in (("Materi pelatihan", 8, True), ("Foto acara kantor", 26, False)):
        rel = f"Download/{name}.zip"
        with zipfile.ZipFile(tree.path(rel), "w") as archive:
            for i in range(1, 6):
                inner = f"{name} {i:02}.pdf"
                data = pdf(inner[:-4], rng, 600 * 1024)
                archive.writestr(inner, data)
                if extracted:
                    tree.put("downloads", f"Download/{name}/{inner}", data, tree.ago(days, hours=-1))
        tree.done("downloads", rel, tree.ago(days))
    tree.put("downloads", "Download/video.mp4.crdownload", rng.randbytes(MB) * 15, tree.ago(5))
    tree.put("downloads", "Download/materi-kuliah.mp4.crdownload", rng.randbytes(MB) * 8, tree.ago(minutes=20))
    tree.copy("downloads", apk, "Download/Aplikasi Contoh v1.2.apk", tree.ago(52))
    for name, megabytes, days in (("Pemasang editor lama.zip", 30 if full else 22, 300),
                                  ("Cadangan proyek lama.zip", 25 if full else 21, 310)):
        with zipfile.ZipFile(tree.path(f"Download/{name}"), "w") as archive:
            archive.writestr("isi.bin", bytes(megabytes * MB))
        tree.done("downloads", f"Download/{name}", tree.ago(days))
    video("downloads", "Download/Webinar lama.mp4", tree.ago(300, hours=4), 75, wide[6], 22 if full else 0)
    documents("downloads", "Download", [("Brosur pameran.pdf", 300, 2600), ("Formulir lama.pdf", 298, 70)])

    # --- Documents, hidden folder, leftovers of a removed app
    semester = "Documents/Kuliah/Semester 5"
    documents("documents", semester,
              [("Basis Data - Tugas 1.pdf", 100, 420), ("Jaringan Komputer - Rangkuman.pdf", 75, 980),
               ("Statistika - Latihan.pdf", 51, 310), ("Rekayasa Perangkat Lunak - SRS.pdf", 17, 1500)])
    for i, name in enumerate(("Proposal magang.docx", "Catatan rapat kelompok.docx")):
        docx(tree.path(f"{semester}/{name}"), name[:-5])
        tree.done("documents", f"{semester}/{name}", tree.ago(30 + i))
    tree.put("documents", f"{semester}/nilai sementara.csv",
             "mata kuliah,nilai\nBasis Data,85\nStatistika,78\n".encode(), tree.ago(4))
    for i in range(1, 5):
        tree.put("hidden folder", f"Download/.sementara/potongan-{i}.tmp", rng.randbytes(MB), tree.ago(33 + i))

    gone = "Android/media/com.contoh.dihapus"
    tree.put("leftover app", f"{gone}/cache/peta.bin", rng.randbytes(MB) * 9, tree.ago(130))
    tree.put("leftover app", f"{gone}/konfigurasi.json", b'{"versi": 3, "tema": "gelap"}\n', tree.ago(130))
    tree.put("leftover app", f"{gone}/log.txt", b"sinkronisasi selesai\n" * 4000, tree.ago(128))
    photo("leftover app", f"{gone}/sampul.jpg", tree.ago(160), size=(600, 600))

    # --- music
    for i, (title, seconds) in enumerate((("Hujan Pagi", 190), ("Jalan Pulang", 215), ("Senja di Dermaga", 172)), 1):
        rel = f"Music/{title}.m4a"
        run(ffmpeg, "-f", "lavfi", "-i", f"sine=frequency={220 * i}:duration={seconds}", "-c:a", "aac",
            "-b:a", "128k", "-metadata", f"title={title}", "-metadata", "artist=Kelompok Contoh", tree.path(rel))
        tree.done("music", rel, tree.ago(100 * i))
    for i, (title, seconds) in enumerate((("Nada dering buatan", 30), ("Latihan vokal", 75)), 1):
        tone_wav(tree.path(f"Music/{title}.wav"), seconds, 150 * i)
        tree.done("music", f"Music/{title}.wav", tree.ago(45 * i))

    if full:
        rel = "Backup lama/arsip.zip"
        with zipfile.ZipFile(tree.path(rel), "w") as archive, archive.open("cadangan.img", "w") as out:
            for _ in range(700):
                out.write(bytes(MB))
        tree.done("old backup", rel, tree.ago(380))

    # --- two files that seed.py moves to Android's trash afterwards
    for days, prefix, padding in ((3, "IMG", 0), (12, "PANO", 45 if full else 25)):
        taken = tree.ago(days, hours=7)
        rel = f"DCIM/Camera/{prefix}_{taken:%Y%m%d_%H%M%S}.jpg"
        jpeg(render(scene(rng, 1200, 900), (1200, 900)), tree.path(rel), taken)
        with open(root / rel, "ab") as out:  # JPEG readers stop at the end marker
            out.write(bytes(padding * MB))
        tree.done("trash", rel, taken)
        tree.trash.append(rel)

    for folder in ("Documents/Proyek baru", "Documents/Arsip 2023/Januari/Nota", "Download/Folder baru",
                   "Pictures/Album liburan", "Movies/Draf/Mentah"):
        (root / folder).mkdir(parents=True, exist_ok=True)
        tree.empty_folders += 1
    shutil.rmtree(loops)
    return tree
