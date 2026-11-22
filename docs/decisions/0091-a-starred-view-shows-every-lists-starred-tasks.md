# 0091: A starred view shows every list's starred tasks

Date: 2026-11-22. Status: accepted.

## Context

Starred tasks were only visible inside their own list. A tab across lists makes the star useful
without adding a real list or a new field.

## Decision

- The first tab, a filled star without a name, is a synthetic view: no record, read from the
  projection only (`TodoState.starred()`). It is a 48 dp square at the start of the tab row, after an
  8 dp edge padding; the other tabs keep the default minimum width.
- Open starred tasks show list by list in tab order, each list's by its own `(position, id)`; then
  the done ones, the latest done first (decision 0088), across lists.
- The view can't be reordered: its order follows the lists'. Its add button creates a starred task
  in "My Tasks" (or the first list if it's gone).
- `TodoIds.STARRED_VIEW`, a fixed UUID that never names a record, stands for the view where a list
  ID is expected, so the last open tab is remembered as before.

## Rejected

- Done starred tasks grouped by list like the open ones: inside a list done tasks already sort by
  completion time, and a mixed order would read as random.
- Dragging inside the view to reorder within a list: a move between two tasks of different lists
  has no meaning.
- A separate setting for "starred view open": two settings for one choice that must stay
  consistent.

## Consequences

Un-starring a task in the view removes it at once. A row doesn't name its list; showing it would be
the next step if the view gets long.