#!/usr/bin/env python3
# Copyright (c) 2026 sunium_ion
# Licensed under the MIT License.
"""Ensure Godan+ palatal cluster shortcuts exist in Mozc's godan-hiragana.tsv."""

import pathlib
import sys

GODAN_PLUS_RULES = [
    ("ky#", "", "きゃ"),
    ("ky^", "", "きゅ"),
    ("ky|", "", "きょ"),
    ("gy#", "", "ぎゃ"),
    ("gy^", "", "ぎゅ"),
    ("gy|", "", "ぎょ"),
    ("sh#", "", "しゃ"),
    ("sh^", "", "しゅ"),
    ("sh|", "", "しょ"),
    ("ch#", "", "ちゃ"),
    ("ch^", "", "ちゅ"),
    ("ch|", "", "ちょ"),
    ("ny#", "", "にゃ"),
    ("ny^", "", "にゅ"),
    ("ny|", "", "にょ"),
    ("ry#", "", "りゃ"),
    ("ry^", "", "りゅ"),
    ("ry|", "", "りょ"),
]


def main() -> int:
    if len(sys.argv) != 2:
        print("Usage: patch_godan_tsv.py <mozc_src_dir>", file=sys.stderr)
        return 1

    tsv_path = pathlib.Path(sys.argv[1]) / "data" / "preedit" / "godan-hiragana.tsv"
    lines = tsv_path.read_text(encoding="utf-8").splitlines()
    existing_keys = {line.split("\t", 1)[0] for line in lines if "\t" in line}

    added = 0
    for key, out, pending in GODAN_PLUS_RULES:
        if key not in existing_keys:
            lines.append(f"{key}\t{out}\t{pending}")
            existing_keys.add(key)
            added += 1

    if added > 0:
        tsv_path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"patch_godan_tsv: added {added} rules to {tsv_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
