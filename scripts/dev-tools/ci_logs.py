#!/usr/bin/env python3
"""Fetch CI job logs for a run and grep for errors.
Usage: ci_logs.py <run_id> [pattern]
Handles GitHub's 302-to-blob redirect (auth header must not be forwarded)."""
import json, re, sys, urllib.request

auth = open('/tmp/auth.txt').read().strip()
tok = auth.split(':')[1]
H = {'Authorization': 'Bearer ' + tok, 'User-Agent': 'ci'}

run = sys.argv[1]
pattern = sys.argv[2] if len(sys.argv) > 2 else r'e: |error:|FAILED|FAILURE|Caused by|Test.*failed'

d = json.load(urllib.request.urlopen(urllib.request.Request(
    f'https://api.github.com/repos/Abasing/AirSlice/actions/runs/{run}/jobs', headers=H)))
fails = [j for j in d['jobs'] if j['conclusion'] == 'failure']
if not fails:
    print("No failed jobs.")
    sys.exit(0)
for job in fails:
    print("JOB:", job['name'])
    req = urllib.request.Request(
        f'https://api.github.com/repos/Abasing/AirSlice/actions/jobs/{job["id"]}/logs', headers=H)
    class NoAuthRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, req, fp, code, msg, headers, newurl):
            return urllib.request.Request(newurl, headers={'User-Agent': 'ci'})
    opener = urllib.request.build_opener(NoAuthRedirect)
    logs = opener.open(req).read().decode('utf-8', 'replace')
    hits = [l for l in logs.splitlines() if re.search(pattern, l)]
    for l in hits[:50]:
        print(l[:250])
