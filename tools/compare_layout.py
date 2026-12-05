#!/usr/bin/env python3
"""Compare a device layout dump against reference screenshot coordinates.

Device side: the launcher's debug export writes every element of the current layout as one
tab-separated line per element, in final on-screen pixels after the display scaling:

    <element-id>\t<name>\t<x>\t<y>\t<w>\t<h>

Reference side: the same format, coordinates measured from the reference screenshot
(1568x713 at the 2.02x scale the build machine uses). The first argument is the device dump,
the second the reference; either file may use '#' comments and blank lines.

Output: per-element deviation table (delta x/y/w/h in reference pixels), the elements
outside the tolerance, and the normalized corrections to apply in InputLibraries.defaultElements().
"""

import argparse
import sys
from pathlib import Path


def read_dump(path):
    rows = {}
    for raw in Path(path).read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        fields = line.split("\t")
        if len(fields) < 6:
            print(f"{path}: bad line (need id<TAB>name<TAB>x<TAB>y<TAB>w<TAB>h): {raw}", file=sys.stderr)
            continue
        element_id, name = fields[0], fields[1]
        x, y, w, h = (float(v) for v in fields[2:6])
        rows[element_id] = (name, x, y, w, h)
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("device", help="device layout dump (device pixels)")
    parser.add_argument("reference", help="reference screenshot coordinates (same format)")
    parser.add_argument("--tolerance", type=float, default=10.0,
                        help="max accepted deviation in reference pixels per edge (default 10)")
    parser.add_argument("--scale", type=float, default=2.02,
                        help="device pixel -> reference pixel scale of the build machine screenshots")
    parser.add_argument("--frame", default="1568x713",
                        help="reference frame WIDTHxHEIGHT for the normalized correction hints")
    args = parser.parse_args()

    device = read_dump(args.device)
    reference = read_dump(args.reference)
    if not device or not reference:
        print("error: empty dump(s)", file=sys.stderr)
        return 2

    frame_w, frame_h = (int(v) for v in args.frame.split("x"))
    print(f"{'id':<20} {'name':<12} {'dx':>7} {'dy':>7} {'dw':>7} {'dh':>7}  status")
    outside = []
    for element_id, (name, dx, dy, dw, dh) in sorted(device.items()):
        if element_id not in reference:
            print(f"{element_id:<20} {name:<12} {'—':>7} {'—':>7} {'—':>7} {'—':>7}  missing in reference")
            continue
        rname, rx, ry, rw, rh = reference[element_id]
        sx, sy, sw, sh = dx / args.scale, dy / args.scale, dw / args.scale, dh / args.scale
        ddx, ddy = sx - rx, sy - ry
        ddw, ddh = sw - rw, sh - rh
        worst = max(abs(ddx), abs(ddy), abs(ddw), abs(ddh))
        status = "OK" if worst <= args.tolerance else "OFF"
        print(f"{element_id:<20} {name:<12} {ddx:>7.1f} {ddy:>7.1f} {ddw:>7.1f} {ddh:>7.1f}  {status}")
        if status == "OFF":
            outside.append((element_id, ddx, ddy, ddw, ddh))

    if outside:
        print("\nelements outside tolerance (fix InputLibraries.defaultElements() by this many"
              " normalized units, then bump LAYOUT_VERSION):")
        for element_id, ddx, ddy, ddw, ddh in outside:
            print(f"  {element_id:<20} x {ddx / frame_w:+.4f}  y {ddy / frame_h:+.4f}"
                  f"  w {ddw / frame_w:+.4f}  h {ddh / frame_h:+.4f}")
        return 1
    print("\nall elements within tolerance")
    return 0


if __name__ == "__main__":
    sys.exit(main())
