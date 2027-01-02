# Patterns — Menus

Anchored menus (context menus, overflow) must fit and flip.

## Web recipe
```js
function place(menu, anchor) {
  const r = anchor.getBoundingClientRect();
  const m = { w: menu.offsetWidth, h: menu.offsetHeight };
  let x = Math.min(r.left, innerWidth - m.w - 8);
  let y = r.bottom + 6;
  if (y + m.h > innerHeight - 8) y = Math.max(8, r.top - m.h - 6); // flip up
  menu.style.left = x + "px"; menu.style.top = y + "px";
}
```
- Open: 150 ms fade + 4 px rise; close on outside click, Escape, scroll of
  the anchor's ancestors, or window resize (re-measure instead of reflow).
- Keyboard: ↑/↓ move, Enter select, Esc close; focus returns to the anchor.
- Long-press opens the same menu on touch (guest web), `contextmenu`
  suppressed on coarse pointers.

## Desktop recipe (egui)
`egui::popup_below_widget` handles fit; menus render in a single overlay
pass so clip rects can't cut them; Esc/outside-click close; items ≤ 1
level deep; separators between verb groups.

## Android recipe
Long-press → `DropdownMenu` anchored to the item; the framework fits/flip;
items are labeled verbs; destructive item red + confirm.

## Rules
- Max 8 items; overflow into a sub-dialog, not nested menus.
- Disabled items stay visible with the disabled state (`05`).
- The invoking control keeps its selected state while the menu is open.
