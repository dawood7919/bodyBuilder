#!/usr/bin/env python3
"""Builds app/src/main/assets/exercises.json from free-exercise-db (public domain, Unlicense).

Usage:
    curl -sSLo /tmp/exercises.json https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/dist/exercises.json
    python3 tools/build_catalog.py /tmp/exercises.json app/src/main/assets/exercises.json

Only strength and powerlifting exercises are kept. Images are referenced by their raw GitHub URL
(public domain, so the app may also download them for offline use). Coaching content for the core
exercises comes from tools/coaching.py; the rest receive conservative generic guidance.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from coaching import C, PRESS_B, PULL_B, ISO_B, LEG_B  # noqa: E402

IMG_BASE = "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/exercises/"
KEEP_CATEGORIES = {"strength", "powerlifting"}
SKIP_EQUIPMENT = {"foam roll"}

MUSCLE = {
    "chest": "CHEST", "lats": "BACK", "middle back": "BACK", "lower back": "LOWER_BACK", "shoulders": "SHOULDERS",
    "biceps": "BICEPS", "triceps": "TRICEPS", "forearms": "FOREARMS", "quadriceps": "QUADRICEPS",
    "hamstrings": "HAMSTRINGS", "glutes": "GLUTES", "abductors": "GLUTES", "adductors": "GLUTES",
    "calves": "CALVES", "abdominals": "ABDOMINALS", "traps": "TRAPS", "neck": "TRAPS",
}
LEG_MUSCLES = {"QUADRICEPS", "HAMSTRINGS", "GLUTES"}


def main(src, dst):
    data = json.load(open(src))
    kept = [x for x in data if x.get("category") in KEEP_CATEGORIES and x.get("equipment") not in SKIP_EQUIPMENT]
    ids = {x["id"] for x in kept}
    missing = sorted(k for k in C if k not in {x["id"] for x in data})
    if missing:
        raise SystemExit("coaching ids not in dataset: %s" % missing)
    # Curated ids must survive the category filter even if the dataset classifies them otherwise.
    for x in data:
        if x["id"] in C and x["id"] not in ids:
            kept.append(x)
            ids.add(x["id"])

    def primary(x):
        if x["id"] in C and "p" in C[x["id"]]:
            return C[x["id"]]["p"]
        pm = (x.get("primaryMuscles") or ["full body"])[0]
        return MUSCLE.get(pm, "FULL_BODY")

    by_muscle = {}
    for x in kept:
        by_muscle.setdefault(primary(x), []).append(x)

    out = []
    for x in kept:
        c = C.get(x["id"])
        p = primary(x)
        sec = sorted({MUSCLE.get(m, "FULL_BODY") for m in (x.get("secondaryMuscles") or [])} - {p})
        compound = x.get("mechanic") == "compound"
        force = x.get("force")
        if c:
            breathing = c["b"]
            mistakes, cv, safety = c.get("m", []), c.get("cv", []), c.get("safe", [])
            sets, (rmin, rmax), rest = c["s"], c["r"], c["rest"]
            inc = c.get("inc")
            alts = [a for a in c.get("alt", []) if a in ids and a != x["id"]]
            start = c.get("start")
        else:
            if p in LEG_MUSCLES and compound:
                breathing = LEG_B
            elif force == "push":
                breathing = PRESS_B
            elif force == "pull":
                breathing = PULL_B
            elif force == "static":
                breathing = "Breathe slowly and steadily while keeping your core braced."
            else:
                breathing = ISO_B
            mistakes = [
                "Using momentum instead of controlled reps",
                "Cutting the range of motion short to lift heavier",
                "Adding load before the technique is consistent",
            ]
            cv = []
            safety = [
                "Warm up with one or two lighter sets first",
                "Stop the set if you feel sharp or joint pain rather than muscle effort",
            ]
            sets, rmin, rmax, rest = (3, 8, 12, 120) if compound else (3, 10, 15, 75)
            inc = None
            same = [y for y in by_muscle.get(p, []) if y["id"] != x["id"]]
            same.sort(key=lambda y: (y["id"] not in C, y.get("equipment") != x.get("equipment"), y["name"]))
            alts = [y["id"] for y in same[:4]]
            start = None
        out.append({
            "id": x["id"],
            "name": x["name"],
            "primary": p,
            "secondary": sec,
            "equipment": x.get("equipment") or "body only",
            "level": x.get("level") or "beginner",
            "mechanic": x.get("mechanic"),
            "force": force,
            "instructions": x.get("instructions") or [],
            "images": [IMG_BASE + i for i in (x.get("images") or [])],
            "start": start,
            "breathing": breathing,
            "mistakes": mistakes,
            "cv": cv,
            "safety": safety,
            "sets": sets,
            "repMin": rmin,
            "repMax": rmax,
            "rest": rest,
            "inc": inc,
            "alt": alts,
            "curated": bool(c),
        })
    out.sort(key=lambda e: (not e["curated"], e["name"]))
    with open(dst, "w") as f:
        json.dump({"source": "free-exercise-db", "license": "Unlicense (public domain)",
                   "url": "https://github.com/yuhonas/free-exercise-db", "exercises": out}, f, separators=(",", ":"), ensure_ascii=False)
    print("wrote %d exercises (%d curated) to %s" % (len(out), sum(e["curated"] for e in out), dst))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
