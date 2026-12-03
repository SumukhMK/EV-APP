#!/usr/bin/env python3
"""Generate the Phase 2 target architecture as .excalidraw (editable) and .svg (embedded in docs).

One layout, two outputs, so the picture in the plan and the editable scene never drift apart.
Run from this folder:  python3 build_phase2_diagram.py
"""
import json, random, string
from html import escape

random.seed(20261203)
NOW = 1796300000000
W, H = 1600, 1200

# (fill, stroke)
OLD   = ("#e7f5ff", "#1971c2")   # exists today
NEW   = ("#fff4e6", "#e8590c")   # new in Phase 2
DATA  = ("#ebfbee", "#2f9e44")   # where data lives
EXT   = ("#f3f0ff", "#6741d9")   # outside services
GROUP = ("#f8f9fa", "#adb5bd")   # container
USER  = ("#ffffff", "#343a40")   # people
INK, MUTED, ARROW = "#212529", "#495057", "#495057"

shapes, arrows, labels = [], [], []


def box(key, x, y, w, h, text, role, size=15, bold_first=True, dashed=False, align="center"):
    shapes.append(dict(key=key, x=x, y=y, w=w, h=h, text=text, role=role, size=size,
                       bold_first=bold_first, dashed=dashed, align=align))


def label(x, y, text, size=14, color=MUTED, anchor="start", bold=False):
    labels.append(dict(x=x, y=y, text=text, size=size, color=color, anchor=anchor, bold=bold))


def arrow(x1, y1, x2, y2, text=None, both=False, tx=None, ty=None):
    arrows.append(dict(x1=x1, y1=y1, x2=x2, y2=y2, text=text, both=both, tx=tx, ty=ty))


# ---------------------------------------------------------------- layout
label(W / 2, 44, "FleeTech — where we want to be at the end of Phase 2", 26, INK, "middle", True)
label(W / 2, 74, "Orange = new in Phase 2   ·   Blue = exists today   ·   Green = where data lives   ·   Purple = outside services",
      14, MUTED, "middle")

# People
box("u_rider", 60, 100, 330, 56, "Riders\non their phone", USER, 15)
box("u_staff", 420, 100, 330, 56, "Field staff and mechanics\non their phone", USER, 15)
box("u_office", 800, 100, 740, 56, "Office staff · fleet admins · super admin\nin a browser (riders can use it too, from a WhatsApp/SMS link)", USER, 15)

# Apps
box("rider_app", 60, 196, 330, 128,
    "Rider app\nReact Native (Expo) · Android, then iOS\nWhat I owe · pay · receipts\nmy bike · report a breakdown\nOwner: Abhiram", NEW, 14)
box("staff_app", 420, 196, 330, 128,
    "Staff app\nReact Native (Expo) · Android, then iOS\nEvery staff screen, field work first\nscan Aadhaar · scan chassis\nOwner: Abhiram", NEW, 14)
box("web", 800, 196, 740, 128,
    "Web app — React + MUI on Netlify\nStaff screens (today)\n+ Rider view (new, Sanjay) · + Fleet picker (new, Sanjay)\n+ Super admin dashboard (new) · + Aadhaar / chassis photo upload (new, Sumukh)",
    OLD, 14)

box("phone", 60, 340, 690, 50,
    "On the phone: camera (OCR scans, job photos) · GPS (breakdown location) · push notifications · safe login storage",
    NEW, 13, bold_first=False)
box("shared", 60, 406, 1480, 50,
    "Shared code (packages/shared) — used by web and both apps: data types · server calls · form rules · money formatting · Aadhaar and chassis checks",
    NEW, 13, bold_first=False)

# Server
box("srv", 60, 520, 1100, 320, "", GROUP, 14)
label(80, 546, "Server — Spring Boot · Java 21 · two copies · AWS Mumbai (on Render until the move)", 17, INK, "start", True)
label(80, 570, "Every request: check login → lock to the fleet (and to the rider, for riders) → check role → write to the audit log",
      13, MUTED)

old_mods = ["Login", "Users", "Bikes", "Riders", "Assign", "Payments", "Service", "Dashboard", "Audit"]
x0, mw, gap = 80, 110, 7
for i, m in enumerate(old_mods):
    box(f"m_old_{i}", x0 + i * (mw + gap), 588, mw, 44, m, OLD, 13, bold_first=False)

new_mods = [
    ("Rider login\n(OTP) · Sanjay", 142),
    ("Fleet switching\n+ data locks · Sanjay", 172),
    ("OCR: Aadhaar\n+ chassis · Sumukh", 160),
    ("Messages\n(WhatsApp, SMS, push)", 168),
    ("Online payments\n(gateway)", 138),
    ("Super admin", 112),
    ("Parts stock", 104),
]
x = 80
for i, (m, w) in enumerate(new_mods):
    box(f"m_new_{i}", x, 646, w, 56, m, NEW, 13, bold_first=False)
    x += w + 8

box("jobs", 80, 718, 1060, 104,
    "Background jobs — each runs once, even with two server copies\nMessage sender (retries until delivered) · due and overdue reminders · billing day · bulk-import clean-up\n"
    "A message is saved in the same step as the payment it is about, so a receipt is never lost or sent for a payment that failed",
    NEW, 13)

# Outside services
box("ext", 1190, 520, 350, 320, "", GROUP, 14)
label(1210, 546, "Outside services", 17, INK, "start", True)
label(1370, 546, "we send, they confirm back", 12, MUTED)
ext = [
    "MSG91 — SMS + WhatsApp\nOTPs, receipts, reminders",
    "Firebase / Apple push\nalerts on staff and rider phones",
    "Razorpay or Cashfree\nUPI payments, confirmed to us",
    "KYC vendor — DigiLocker\nAadhaar OCR, PAN, bank check",
    "Email — Resend now, SES on AWS",
]
for i, t in enumerate(ext):
    box(f"ext_{i}", 1210, 562 + i * 54, 310, 46, t, EXT, 12)

# Data
box("db", 60, 900, 560, 92,
    "PostgreSQL — AWS Mumbai (Neon until the move)\nEvery table locked per fleet (and per rider)\nmessage queue · payments ledger · stock lines", DATA, 14)
box("files", 650, 900, 300, 92,
    "File storage — Amazon S3 Mumbai\nprivate and encrypted\njob photos · masked Aadhaar · receipts", DATA, 13)
box("secrets", 980, 900, 180, 92, "Secret store\nkeys and passwords\nnever in code", DATA, 13)

# Running it
box("ci", 60, 1050, 560, 92,
    "GitHub Actions\ntest everything on every push\nweb → Netlify · server image → staging → production", OLD, 13)
box("eas", 650, 1050, 300, 92,
    "Expo EAS (new)\nbuild the apps → Play Store / App Store\nquick fixes straight to phones", NEW, 13)
box("mon", 980, 1050, 180, 92, "Sentry + uptime\nchecks (new)\nalerts on errors", NEW, 13)

box("owners", 1190, 900, 350, 242,
    "Who owns what\n\nSumukh — OCR for Aadhaar\nand chassis numbers\n\nAbhiram — React Native apps,\ncamera, notifications and GPS\npermissions\n\nSanjay — rider view on the web,\nmulti-fleet, data isolation",
    USER, 13, align="left")

# Arrows
arrow(225, 156, 225, 196)
arrow(585, 156, 585, 196)
arrow(1170, 156, 1170, 196)
arrow(225, 456, 225, 520)
arrow(585, 456, 585, 520)
arrow(1000, 456, 1000, 520)
label(1020, 486, "HTTPS to api.fleetech.in", 13, MUTED)
label(1020, 504, "our own address, so the host can change without an app update", 12, MUTED)
arrow(1160, 640, 1190, 640, both=True)
arrow(340, 840, 340, 900, both=True)
arrow(800, 840, 800, 900)
arrow(1070, 840, 1070, 900)
label(80, 1036, "How it is built, shipped and watched", 15, INK, "start", True)


# ---------------------------------------------------------------- SVG
def svg():
    out = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}" '
           f'font-family="Helvetica, Arial, sans-serif">',
           '<defs><marker id="a" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="8" markerHeight="8" orient="auto-start-reverse">'
           f'<path d="M0,0 L10,5 L0,10 z" fill="{ARROW}"/></marker></defs>',
           f'<rect width="{W}" height="{H}" fill="#ffffff"/>']
    for s in shapes:
        fill, stroke = s["role"]
        dash = ' stroke-dasharray="6 4"' if s["dashed"] else ""
        out.append(f'<rect x="{s["x"]}" y="{s["y"]}" width="{s["w"]}" height="{s["h"]}" rx="10" '
                   f'fill="{fill}" stroke="{stroke}" stroke-width="2"{dash}/>')
        if not s["text"]:
            continue
        lines = s["text"].split("\n")
        lh = s["size"] * 1.3
        top = s["y"] + (s["h"] - lh * len(lines)) / 2 + s["size"]
        if s["align"] == "left":
            tx, anchor = s["x"] + 16, "start"
        else:
            tx, anchor = s["x"] + s["w"] / 2, "middle"
        for i, ln in enumerate(lines):
            weight = "bold" if (i == 0 and s["bold_first"]) else "normal"
            out.append(f'<text x="{tx}" y="{top + i * lh:.1f}" font-size="{s["size"]}" fill="{INK}" '
                       f'text-anchor="{anchor}" font-weight="{weight}">{escape(ln)}</text>')
    for a in arrows:
        start = ' marker-start="url(#a)"' if a["both"] else ""
        out.append(f'<line x1="{a["x1"]}" y1="{a["y1"]}" x2="{a["x2"]}" y2="{a["y2"]}" stroke="{ARROW}" '
                   f'stroke-width="2" marker-end="url(#a)"{start}/>')
    for l in labels:
        weight = "bold" if l["bold"] else "normal"
        out.append(f'<text x="{l["x"]}" y="{l["y"]}" font-size="{l["size"]}" fill="{l["color"]}" '
                   f'text-anchor="{l["anchor"]}" font-weight="{weight}">{escape(l["text"])}</text>')
    out.append("</svg>")
    return "\n".join(out)


# ---------------------------------------------------------------- Excalidraw
def rid():
    return "".join(random.choices(string.ascii_letters + string.digits, k=21))


def base(x, y, w, h):
    return dict(x=x, y=y, width=w, height=h, angle=0, strokeWidth=2, strokeStyle="solid", roughness=0,
                opacity=100, groupIds=[], frameId=None, seed=random.randint(1, 2**31 - 1), version=1,
                versionNonce=random.randint(1, 2**31 - 1), isDeleted=False, boundElements=[], updated=NOW,
                link=None, locked=False)


def text_el(x, y, w, h, t, size, color=INK, align="center", container=None):
    el = dict(id=rid(), type="text", **base(x, y, w, h))
    el.update(strokeColor=color, backgroundColor="transparent", fillStyle="solid", text=t, originalText=t,
              fontSize=size, fontFamily=2, textAlign=align, verticalAlign="middle", containerId=container,
              lineHeight=1.25, baseline=int(size * 0.9), autoResize=container is None)
    return el


def excalidraw():
    els = []
    for s in shapes:
        fill, stroke = s["role"]
        r = dict(id=rid(), type="rectangle", **base(s["x"], s["y"], s["w"], s["h"]))
        r.update(backgroundColor=fill, strokeColor=stroke, fillStyle="solid", roundness={"type": 3})
        els.append(r)
        if s["text"]:
            n = s["text"].count("\n") + 1
            th = s["size"] * 1.25 * n
            t = text_el(s["x"] + 10, s["y"] + (s["h"] - th) / 2, s["w"] - 20, th, s["text"], s["size"],
                        align="left" if s["align"] == "left" else "center", container=r["id"])
            r["boundElements"] = [{"type": "text", "id": t["id"]}]
            els.append(t)
    for a in arrows:
        el = dict(id=rid(), type="arrow", **base(a["x1"], a["y1"], a["x2"] - a["x1"], a["y2"] - a["y1"]))
        el.update(strokeColor=ARROW, backgroundColor="transparent", fillStyle="solid", roundness=None,
                  points=[[0, 0], [a["x2"] - a["x1"], a["y2"] - a["y1"]]], lastCommittedPoint=None,
                  startBinding=None, endBinding=None, startArrowhead="arrow" if a["both"] else None,
                  endArrowhead="arrow", elbowed=False)
        els.append(el)
    for l in labels:
        w = len(l["text"]) * l["size"] * 0.55
        x = l["x"] - (w / 2 if l["anchor"] == "middle" else 0)
        els.append(text_el(x, l["y"] - l["size"], w, l["size"] * 1.25, l["text"], l["size"], l["color"],
                           align="center" if l["anchor"] == "middle" else "left"))
    return dict(type="excalidraw", version=2, source="https://excalidraw.com", elements=els,
                appState=dict(gridSize=None, viewBackgroundColor="#ffffff"), files={})


if __name__ == "__main__":
    with open("phase2-target-architecture.svg", "w") as f:
        f.write(svg())
    with open("phase2-target-architecture.excalidraw", "w") as f:
        json.dump(excalidraw(), f, indent=1)
    print("wrote phase2-target-architecture.svg and .excalidraw")
