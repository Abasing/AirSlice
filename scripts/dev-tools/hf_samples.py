#!/usr/bin/env python3
"""Dump full sample rows from an HF dataset for real inspection.

python3 hf_samples.py <dataset_id> <config> <split> <count> [offset]
Saves each row's text fields to /tmp/hf_research/<safe>/<config>_<split>_<i>/
and prints a compact structural summary.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from hf_probe import get, safe, OUT


def dump(dataset_id, config, split, count, offset=0):
    base = os.path.join(OUT, safe(dataset_id))
    os.makedirs(base, exist_ok=True)
    url = (f"https://datasets-server.huggingface.co/rows?dataset={dataset_id}"
           f"&config={config}&split={split}&offset={offset}&length={count}")
    data = json.loads(get(url, tries=4))
    for i, entry in enumerate(data.get("rows", [])):
        row = entry.get("row", {})
        out_dir = os.path.join(base, f"{config}_{split}_o{offset}_{i}")
        os.makedirs(out_dir, exist_ok=True)
        print(f"--- row {i} ---")
        for k, v in row.items():
            if isinstance(v, dict):  # image blob or similar
                print(f"  {k}: <dict keys={list(v.keys())}>")
                continue
            if isinstance(v, str):
                print(f"  {k}: str[{len(v)}] head={v[:120]!r}")
                ext = "html" if k == "html" else "css" if k == "css" else "js" if k == "js" else "txt"
                with open(os.path.join(out_dir, f"{k}.{ext}"), "w") as f:
                    f.write(v)
            elif isinstance(v, list):
                s = json.dumps(v, ensure_ascii=False)
                print(f"  {k}: list[{len(v)}] {s[:200]}")
                with open(os.path.join(out_dir, f"{k}.json"), "w") as f:
                    f.write(s)
            else:
                print(f"  {k}: {v!r}")
                with open(os.path.join(out_dir, f"{k}.txt"), "w") as f:
                    f.write(str(v))


if __name__ == "__main__":
    dump(sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]),
         int(sys.argv[5]) if len(sys.argv) > 5 else 0)
