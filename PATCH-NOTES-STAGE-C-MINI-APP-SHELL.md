# Stage C — Mini-app shell

Each tool now opens as its own full-screen mini-app inside the single FP-ERROR404 Compose app.

## What changed

- **`ui/design/ToolPalette.kt`** (new): per-tool identity — route, module code, title, tagline, symbol and accent colour. `ToolPalettes.isToolRoute()` is the single source of truth for "is this route a mini-app".
- **`ui/design/MotionTokens.kt`** (new): shared transition durations (180–220 ms).
- **`ui/shell/ToolShell.kt`** (new): toolbar with Back button, tool icon, title and `M## · TAGLINE`; applies the tool's accent to Material `primary` for the whole subtree (buttons, checkboxes, labels) and draws a static accent glow at the top. No continuous animation.
- **`FPError404App.kt`**:
  - bottom navigation collapses while a tool is open and expands again on return;
  - tool routes are wrapped in `ToolShell`;
  - `NavHost` transitions: a tool slides in by 1/12 of the screen width while fading in; closing it slides/fades out; primary tab switches are a 160 ms cross-fade.
- **GeoLab / Spam Shield**: removed their own "← MODULE HUB" / "← Dashboard" links and the `onBack` parameters; the shell toolbar replaces them.
- **`ToolPaletteTest`** (new): every tool route has a palette; primary tabs are never mini-apps; accents, codes and routes are unique.

## Not changed on purpose

- `MainActivity` still hides the system bars (immersive). The toolbar already uses `statusBarsPadding()`, so showing the status bar later needs no layout change.
- RPC (M13) stays a primary tab with its own page.
- Each screen keeps its large in-body heading and description; per-tool layouts, animated scanner/score, expandable evidence and lazy lists are separate stages.

## Verification

Not compiled or run here. Check the CI result before treating it as verified, then check on a device: opening/closing a tool, system Back inside a tool, and opening M14/M15/M17/M18 from Home.
