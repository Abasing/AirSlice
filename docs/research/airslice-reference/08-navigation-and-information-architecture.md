# 08 — Navigation and information architecture

## Surface map (all platforms)

```
Connect/Pair  →  Browse (root)
Browse         ↕ folder navigation (breadcrumb/one-level), search (Ctrl+K web)
Browse  →  Player (video/audio)  →  back restores browse state exactly
Browse  →  Detail/Preview (image, doc)
Home (Android host): server status → connected devices → activity
Settings: reachable from host + guest header; changes apply live
Live Camera (host + Windows viewer): entry from Home / title bar
```

## Rules

1. **Back returns, never restarts.** Web: history entries per folder +
   overlay states (sheet open = history state). Android: back closes
   overlay → pops folder → exits; predictive-back previews the pop.
   Desktop: Esc pops the topmost overlay; no nested windows.
2. **Context survives.** Scroll positions, filters, expanded folders are
   preserved across overlay open/close and across reconnection
   (cache-first browsing implemented in the guest client).
3. **One primary path per screen.** Each screen states its purpose in its
   title area and offers one dominant action; secondary actions tuck into
   the overflow menu (desktop context menu, Android overflow, web kebab).
4. **Depth is shallow.** Nothing productive is >3 taps from the connect
   screen; search shortcuts deep folders.
5. **No dead ends.** Every error/empty state offers the next action
   (retry, go back, open settings).

## Labels & semantics

Same action, same name everywhere: "Connect", "Approve", "Send to host",
"Save", "Download". Android/Windows/web string tables keep feature parity
(the EN + AR string pairs live in `values-ar/` and the web locale arrays);
the same event names appear in the device audit log regardless of platform.

## Deep links & state encoding

Web URLs carry folder scope (`#/browse?path=...`) so refresh/re-share
returns to context; QR/PIN entry encodes host+port+pairing hint; Android
deeplinks come only from its own QR screen.

## Anti-patterns

- Hidden navigation behind unlabeled icons only (labels beside icons on all
  first-level surfaces).
- Menu trees deeper than 2 levels (flatten into sections).
- Modal-on-modal chains (max 1 overlay on web/desktop; sheets stack max 1
  on Android via bottom-sheet nesting rules).
