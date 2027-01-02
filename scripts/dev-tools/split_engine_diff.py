#!/usr/bin/env python3
"""Split the LocalServerEngine diff into topic patches for staged commits.

Topic 1 (thumbnail framing): sendFileNioChannelResponse CRLF fix, finishRequest
drain, findHeaderEnd delegation, companion END_OF_HEADER.
Topic 2 (security): blocklist gate/page, server-info truth, storage move.
"""
import subprocess, re, sys

DIFF = subprocess.run(
    ["git", "diff", "-U3", "--", "app/src/main/java/com/abasing/airslice/data/LocalServerEngine.kt"],
    capture_output=True, text=True, cwd="/home/z/my-project/AirSlice"
).stdout

lines = DIFF.splitlines(keepends=True)
header = []
hunks = []
cur = None
for ln in lines:
    if ln.startswith("@@"):
        if cur: hunks.append(cur)
        cur = [ln]
    elif cur is None:
        header.append(ln)
    else:
        cur.append(ln)
if cur: hunks.append(cur)

def classify(hunk):
    text = "".join(hunk)
    if ("headerSb" in text or "finishRequest" in text or "findHeaderEnd" in text
            or "END_OF_HEADER" in text or "trimIndent" in text or "buildFileResponseHeaders" in text):
        # security hunks never reference framing internals; framing hunks do not
        # mention blocking/server-info/storage. Disambiguate by content:
        if "DEVICE_BLOCKED" not in text and "storage" not in text and "server-info" not in text \
                and "realAuthState" not in text and "blocked" not in text.lower():
            return "framing"
    if "DEVICE_BLOCKED" in text or "blocked" in text.lower() or "server-info" in text or "realAuthState" in text or "/api/storage" in text or "getStorageStatsJson" in text or "sendBlockedDevicePage" in text or "rawPathSafeIsPageRequest" in text:
        return "security"
    return None

assign = {}
for h in hunks:
    assign[id(h)] = classify(h)

print("Hunk classification:")
for h in hunks:
    print(f"  {h[0].strip()[:60]}  ->  {assign[id(h)]}")

def build_patch(topic):
    out = []
    out.extend(header)
    for h in hunks:
        if assign[id(h)] == topic:
            out.extend(h)
    return "".join(out)

# Adjust hunk headers: git apply is tolerant of correct @@ headers only if line
# numbers remain valid — they are, since we keep original numbering (apply --cached
# recomputes nothing; it applies by position). Mixed-topic adjacency is handled by git.
open("/tmp/topic_framing.patch", "w").write(build_patch("framing"))
open("/tmp/topic_security.patch", "w").write(build_patch("security"))
print("wrote /tmp/topic_framing.patch and /tmp/topic_security.patch")
