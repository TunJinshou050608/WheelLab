"""Reproduce the reported velocity/acceleration comparison using 5 ms samples."""
import csv
from pathlib import Path

HERE = Path(__file__).parent
for name in ("installed-0.3.0-flight.csv", "baseline-flight.csv", "candidate-flight.csv"):
    with (HERE / name).open() as f:
        rows = list(csv.DictReader(f))
    t = [int(row["ms"]) for row in rows]
    x = [float(row["relativePosition"]) for row in rows]
    v = [(b - a) / ((tb - ta) / 1000) for a, b, ta, tb in zip(x,x[1:],t,t[1:])]
    a = [(b - a) / .005 for a,b in zip(v,v[1:])]
    jumps = [abs(b - a) for a,b in zip(a,a[1:])]
    ready = next(t for row,t in zip(rows,t) if row["mode"] == "READY")
    j = max((j for i,j in enumerate(jumps) if 20 < i*5 < ready-25), default=0)
    print(f"{name}: ready={ready} ms travel={x[-1]:.3f} slots first_speed={v[0]:.3f} peak_speed={max(v):.3f} peak_acceleration_step_before_last_25ms={j:.3f} slots/s²")
