#!/usr/bin/env python3
"""Probe Hugging Face dataset cards, file trees and streamed row samples.

Usage: python3 hf_probe.py <dataset_id> [--rows N]
Outputs JSON reports under /tmp/hf_research/<safe_name>/.
Network to huggingface.co is flaky in this sandbox: every request retries.
"""
import json
import os
import re
import sys
import time
import urllib.request

OUT = "/tmp/hf_research"
TOKEN = None  # HF datasets here are public; no token needed.


def get(url, tries=4, timeout=30):
    last = None
    for i in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "airslice-research/1.0"})
            with urllib.request.urlopen(req, timeout=timeout) as r:
                return r.read()
        except Exception as e:  # transient sandbox network failures
            last = e
            time.sleep(1.5 * (i + 1))
    raise RuntimeError(f"GET failed after {tries} tries: {url}: {last}")


def safe(name):
    return re.sub(r"[^A-Za-z0-9_.-]+", "_", name)


def probe(dataset_id, n_rows=3):
    base = os.path.join(OUT, safe(dataset_id))
    os.makedirs(base, exist_ok=True)
    report = {"dataset": dataset_id}

    # 1. dataset card metadata
    card = json.loads(get(f"https://huggingface.co/api/datasets/{dataset_id}"))
    report["license"] = [t.split(":", 1)[1] for t in card.get("tags", []) if t.startswith("license:")]
    report["size_tag"] = [t.split(":", 1)[1] for t in card.get("tags", []) if t.startswith("size_categories")]
    report["downloads"] = card.get("downloads")
    report["last_modified"] = card.get("lastModified")
    report["card_data"] = card.get("cardData")
    siblings = card.get("siblings", [])
    report["n_files"] = len(siblings)
    report["files_head"] = [s["rfilename"] for s in siblings[:60]]

    # 2. file tree with sizes (top level, two pages deep enough for big repos)
    try:
        tree = json.loads(get(f"https://huggingface.co/api/datasets/{dataset_id}/tree/main?recursive=false"))
        sizes = []
        for node in tree[:80]:
            if node.get("type") == "file":
                sizes.append({"path": node["path"], "size": node.get("size")})
            else:
                sizes.append({"path": node["path"], "type": "directory"})
        report["tree_top"] = sizes
    except Exception as e:
        report["tree_top"] = f"error: {e}"

    # 3. splits/config listing from the datasets-server
    try:
        splits = json.loads(get(f"https://datasets-server.huggingface.co/splits?dataset={dataset_id}"))
        report["splits"] = splits.get("splits", [])
    except Exception as e:
        report["splits"] = f"error: {e}"

    # 4. streamed sample rows
    report["rows"] = []
    for entry in (report["splits"] if isinstance(report["splits"], list) else [])[:2]:
        cfg, split = entry.get("config"), entry.get("split")
        try:
            rows = json.loads(get(
                f"https://datasets-server.huggingface.co/rows?dataset={dataset_id}"
                f"&config={cfg}&split={split}&offset=0&length={n_rows}", tries=3))
            for row in rows.get("rows", []):
                r = row.get("row", {})
                slim = {}
                for k, v in r.items():
                    if isinstance(v, str) and len(v) > 1200:
                        slim[k] = v[:1200] + f"...[truncated {len(v)} chars]"
                    elif isinstance(v, dict) and "bytes" in str(v)[:200]:
                        slim[k] = "<binary/image>"
                    else:
                        slim[k] = v
                report["rows"].append({"config": cfg, "split": split, "row": slim})
        except Exception as e:
            report["rows"].append({"config": cfg, "split": split, "error": str(e)})

    with open(os.path.join(base, "probe.json"), "w") as f:
        json.dump(report, f, indent=1, ensure_ascii=False)
    return report


def summarize(report):
    print(f"=== {report['dataset']} ===")
    print("license:", report["license"], "| size:", report["size_tag"], "| downloads:", report["downloads"])
    print("files:", report["n_files"])
    if isinstance(report.get("splits"), list):
        print("splits:", [(s.get("config"), s.get("split")) for s in report["splits"][:6]])
    for r in report["rows"][:2]:
        if "row" in r:
            keys = list(r["row"].keys())
            print("row keys:", keys)
        else:
            print("rows error:", r.get("error"))


if __name__ == "__main__":
    ds = sys.argv[1]
    n = int(sys.argv[sys.argv.index("--rows") + 1]) if "--rows" in sys.argv else 3
    rep = probe(ds, n)
    summarize(rep)
