# Clips Long-Press Preview Scroll Test Cases

These cases verify the APK-matched long-press preview in Foxboard. Run them on a debug APK with Clipboard History enabled. Use a clip containing at least 40 lines so that the preview is taller than the available Clips panel.

## Preconditions

1. Open any text field that accepts input.
2. Copy a long multiline value containing identifiable markers:
   - first line: `CLIP-START`
   - middle line: `CLIP-MIDDLE`
   - last line: `CLIP-END`
3. Open **Clips** from the keyboard toolbar.
4. Confirm the long clip is visible in the Clips list.

## Test cases

| ID | Scenario | Steps | Expected result |
|---|---|---|---|
| CLIP-SCROLL-001 | Open preview with long press | Long-press the long clip card. | The selected preview/action view opens. The full clip is still available; it is not replaced by a 100-character ellipsis. Pin/Unpin and Delete actions are visible. |
| CLIP-SCROLL-002 | Scroll preview downward | In the selected preview, swipe upward several times inside the text area. | The preview scrolls vertically. `CLIP-MIDDLE` and then `CLIP-END` become visible. The action buttons remain available. |
| CLIP-SCROLL-003 | Scroll preview back to the top | Swipe downward inside the text area until the top is reached. | `CLIP-START` is visible again. The preview does not close and the selected clip does not change. |
| CLIP-SCROLL-004 | Scroll boundary behavior | Swipe upward after reaching the bottom, then downward after reaching the top. | The preview stays within its scroll bounds. No crash, jump to another clip, or accidental action occurs. |
| CLIP-SCROLL-005 | Short clip behavior | Copy `short clip`, open Clips, and long-press it. | The preview opens without unnecessary scrolling. The text is readable and the same Pin/Unpin and Delete actions are shown. |
| CLIP-SCROLL-006 | Long-press does not paste | Long-press a clip, scroll its preview, and return to the text field. | No clip text is inserted merely by long-pressing or scrolling. Pasting happens only when the normal clip-tap/paste action is used. |
| CLIP-SCROLL-007 | Pin action after scrolling | Long-press the long clip, scroll to the middle or bottom, then tap Pin/Unpin. | The clip pin state changes once. The preview closes, the list refreshes, and the clip moves into or out of the `Pinned` section without changing other clips. |
| CLIP-SCROLL-008 | Delete action after scrolling | Long-press the long clip, scroll to the bottom, then tap Delete. | The clip disappears from the active list and is moved to **Clips Recycle Bin**. Other clips remain unchanged and keep their relative order. |
| CLIP-SCROLL-009 | Reopen preview after list refresh | Long-press a long clip, close the preview, refresh/open Clips again, and long-press the same clip. | The preview starts at the top and remains vertically scrollable. No stale selected text from the previous clip is shown. |
| CLIP-SCROLL-010 | Rotation/recreation resilience | With a long clip preview open and scrolled, recreate the activity/device configuration if supported by the test device. | The app does not crash. The clip remains stored. If the preview is recreated, it may return to the top, but the complete clip remains available. |

## Pass/fail notes

Record device model, Android version, app version/commit, and the failed case ID. For a failure, capture a screen recording showing the long-press, the swipe location, and the resulting preview state. A pass requires both visible marker checks (`CLIP-MIDDLE` and `CLIP-END`) and no unintended paste/delete/pin action.
