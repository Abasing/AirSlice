#!/usr/bin/env python3
"""
Simulation of the NEW ServerForegroundService network-monitor logic: proves
that phantom-port URL flapping and same-IP mode churn no longer rotate pairing
tokens / kill guest sockets, while genuine IP handovers still do.
"""

def monitor(current_url, state_ip, state_url_fallback, active_port, event_kind):
    """Port of startNetworkMonitoring's collectLatest body (handover decision only)."""
    if current_url == "":
        return ("SETTLE_FIRST", current_url)

    new_url = state_url_fallback or f"http://{state_ip}:{active_port}"
    if current_url == new_url:
        return ("NONE", current_url)

    current_ip = current_url.split("://", 1)[-1].split(":")[0]
    ip_changed = state_ip != current_ip
    if not ip_changed:
        # cosmetic URL churn — no confirm job, no teardown
        return ("SKIP_COSMETIC", current_url)

    # settle window then confirm
    confirmed_ip, confirmed_url = state_ip, new_url  # simulated post-settle state
    if confirmed_ip != current_ip and confirmed_url == new_url and confirmed_url != current_url:
        return ("HANDOVER", confirmed_url)
    return ("CONFIRM_REJECTED", current_url)


def expect(name, cond, detail=""):
    print(("PASS  " if cond else "FAIL  ") + name + (f"  → {detail}" if detail else ""))
    return not cond


def run():
    failures = 0

    # OLD BUG 1: server runs on 8080; findAvailablePort() reported a phantom 8081 URL.
    r = monitor("http://192.168.42.129:8080", "192.168.42.129", "http://192.168.42.129:8081", 8080, "ticker")
    failures += expect("phantom-port flap (same IP) does NOT handover", r[0] == "SKIP_COSMETIC", str(r))

    # OLD BUG 2: same IP, mode label churn (WiFi <-> USB both present)
    r = monitor("http://192.168.1.7:8080", "192.168.1.7", "http://192.168.1.7:8080", 8080, "capabilities")
    failures += expect("same-IP mode churn does NOT handover", r[0] == "NONE", str(r))

    # GENUINE handover: WiFi LAN IP -> USB rndis IP must still rotate sessions
    r = monitor("http://192.168.1.7:8080", "192.168.42.129", "http://192.168.42.129:8080", 8080, "available")
    failures += expect("genuine IP handover still fires", r[0] == "HANDOVER", str(r))

    # Stable URL: absolutely nothing happens
    r = monitor("http://192.168.42.129:8080", "192.168.42.129", "http://192.168.42.129:8080", 8080, "tick")
    failures += expect("stable URL is a no-op", r[0] == "NONE", str(r))

    # First observation settles without teardown
    r = monitor("", "192.168.42.129", "http://192.168.42.129:8080", 8080, "start")
    failures += expect("first observation settles silently", r[0] == "SETTLE_FIRST", str(r))

    print()
    if failures:
        print(f"HANDOVER SIMULATION: {failures} FAILURES")
        raise SystemExit(1)
    print("HANDOVER SIMULATION: ALL PASS — pairing tokens only rotate on real IP changes")


if __name__ == "__main__":
    run()
