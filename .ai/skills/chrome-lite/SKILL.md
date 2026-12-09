---
name: chrome-lite
description: Low-cost Claude in Chrome workflow on Haiku. Run only when the user types /chrome-lite.
model: haiku
disable-model-invocation: true
---

# Chrome, low cost

Use the mcp__claude-in-chrome__* tools with as few calls as possible.

## Setup: two calls

1. If only `enable__mcp__claude-in-chrome` exists, call it.
2. Load the tools in ONE ToolSearch call:
   `select:mcp__claude-in-chrome__tabs_context_mcp,mcp__claude-in-chrome__tabs_create_mcp,mcp__claude-in-chrome__navigate,mcp__claude-in-chrome__get_page_text,mcp__claude-in-chrome__find,mcp__claude-in-chrome__read_page,mcp__claude-in-chrome__computer,mcp__claude-in-chrome__form_input`
3. Call `tabs_context_mcp`, then open a new tab with `tabs_create_mcp`. Reuse an existing tab only if the user asks for it.

## Read as text, not pictures

- To read content, use `get_page_text`. To locate an element, use `find`. Use `read_page` only when you need element refs.
- Take a screenshot (`computer`) only when the layout itself matters or text tools failed. Never take one just to confirm that a click worked.
- Fill forms with `form_input`, not by clicking and typing.

## Stop early

- If the same action fails twice, stop and tell the user what you tried.
- If the extension doesn't respond, or a site needs permission, tell the user and wait. Don't retry.
- Don't click anything likely to open a JavaScript alert or confirm dialog without warning the user first, because it blocks the extension.
- Stay on the task: no browsing to unrelated pages.
- Close the tabs you opened before finishing.
