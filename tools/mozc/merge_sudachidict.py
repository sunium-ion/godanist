#!/usr/bin/env python3
# Copyright (c) 2026 sunium_ion
# Licensed under the MIT License.
"""Merge Apache-2.0 SudachiDict entries (mozcdic-ut-sudachidict) into Mozc OSS dictionary09.txt."""

import bz2
import pathlib
import re
import shutil
import sys

HIRAGANA_RE = re.compile(r"^[\u3041-\u3096ー]+$")
MAX_SUDACHI_ENTRIES = 350_000


def find_general_noun_id(id_def_path: pathlib.Path) -> str:
    with id_def_path.open("r", encoding="utf-8") as f:
        for line in f:
            if " 名詞,一般,*,*,*,*" in line:
                return line.split(" ", 1)[0].strip()
    raise RuntimeError(f"Could not find general noun POS ID in {id_def_path}")


def collect_existing_pairs(dict_dir: pathlib.Path) -> set[tuple[str, str]]:
    existing: set[tuple[str, str]] = set()
    for p in sorted(dict_dir.glob("dictionary*.txt")):
        with p.open("r", encoding="utf-8") as f:
            for line in f:
                parts = line.rstrip("\r\n").split("\t")
                if len(parts) >= 5:
                    existing.add((parts[0], parts[4]))
    return existing


def main() -> int:
    if len(sys.argv) != 3:
        print("Usage: merge_sudachidict.py <mozc_src_dir> <sudachi_bz2_path>", file=sys.stderr)
        return 1

    mozc_src = pathlib.Path(sys.argv[1])
    sudachi_bz2 = pathlib.Path(sys.argv[2])
    dict_dir = mozc_src / "data" / "dictionary_oss"
    dict09 = dict_dir / "dictionary09.txt"
    dict09_orig = dict_dir / "dictionary09.txt.orig"

    if dict09_orig.exists():
        shutil.copy2(dict09_orig, dict09)
    else:
        shutil.copy2(dict09, dict09_orig)

    noun_id = find_general_noun_id(dict_dir / "id.def")
    existing = collect_existing_pairs(dict_dir)

    candidates: list[tuple[int, str, str]] = []
    with bz2.open(sudachi_bz2, "rt", encoding="utf-8", errors="replace") as f:
        for line in f:
            parts = line.rstrip("\r\n").split("\t")
            if len(parts) < 5:
                continue
            yomi, _, _, raw_cost, surface = parts[:5]
            if not yomi or len(yomi) > 24 or not HIRAGANA_RE.match(yomi):
                continue
            if not surface or len(surface) > 32:
                continue
            if any(ord(c) < 0x20 for c in surface):
                continue
            pair = (yomi, surface)
            if pair in existing:
                continue
            existing.add(pair)
            try:
                cost = int(raw_cost)
            except ValueError:
                cost = 8000
            cost = max(5500, min(9500, cost))
            candidates.append((cost, yomi, surface))

    # Keep lower-cost (higher-frequency) entries first up to MAX_SUDACHI_ENTRIES.
    candidates.sort(key=lambda item: (item[0], len(item[1]), item[1], item[2]))
    selected = candidates[:MAX_SUDACHI_ENTRIES]

    with dict09.open("a", encoding="utf-8", newline="\n") as out:
        for cost, yomi, surface in selected:
            out.write(f"{yomi}\t{noun_id}\t{noun_id}\t{cost}\t{surface}\n")

    print(
        f"Merged {len(selected)} SudachiDict entries (out of {len(candidates)} unique) "
        f"into {dict09} using noun_id={noun_id}."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
