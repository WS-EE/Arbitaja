---
name: tasklist-management
description: Maintain structured Markdown task lists to track implementation progress. Use when creating, updating, or managing task lists in documentation files, or when the user asks about tracking project progress.
---

# Task List Management

Guidelines for creating and managing task lists in markdown files to track project progress.

## Task List Structure

In this repository a task list lives **inside the spec it implements**, in `.ai/specs/NNNN.status.name.md` (finished specs are in `.ai/specs/inactive/`), not in a separate file in `docs/`. The spec's status is part of its file name (see `.ai/specs/README.md`). Add the task list as sections of the spec, one heading level below the spec's other sections when it is part of a larger section. A task list on its own looks like this:

```markdown
# Feature Name Implementation

Brief description of the feature and its purpose.

## Completed Tasks

- [x] Task 1 that has been completed
- [x] Task 2 that has been completed

## In Progress Tasks

- [ ] Task 3 currently being worked on
- [ ] Task 4 to be completed soon

## Future Tasks

- [ ] Task 5 planned for future implementation
- [ ] Task 6 planned for future implementation

## Implementation Plan

Detailed description of how the feature will be implemented.

### Relevant Files

- `app/backend/src/main/java/com/arbitaja/backend/scoring/...` - Description of purpose
- `docs/app/add_history.md` - Description of purpose
```

## Maintenance Rules

1. **Update as you progress**:
   - Mark tasks completed: `[ ]` -> `[x]`
   - Add new tasks as identified
   - Move tasks between sections as appropriate

2. **Keep "Relevant Files" updated** with:
   - File paths created or modified
   - Brief descriptions of each file's purpose
   - Status indicators for completed components

3. **Add implementation details**:
   - Architecture decisions
   - Data flow descriptions
   - Technical components needed
   - Environment configuration

## AI Workflow

1. Regularly update the task list file after implementing significant components
2. Mark completed tasks with `[x]` when finished
3. Add new tasks discovered during implementation
4. Maintain the "Relevant Files" section with accurate paths and descriptions
5. When implementing tasks one by one, first check which task to implement next
6. After implementing a task, update the file to reflect progress

## Example Update

Before:

```markdown
## In Progress Tasks

- [ ] Implement database schema
- [ ] Create API endpoints for data access

## Completed Tasks

- [x] Set up project structure
- [x] Configure environment variables
```

After completing "Implement database schema":

```markdown
## In Progress Tasks

- [ ] Create API endpoints for data access

## Completed Tasks

- [x] Set up project structure
- [x] Configure environment variables
- [x] Implement database schema
```

## In This Repository

- **Starting work on a spec:** rename the spec from `ready` to `in-progress` and add the task list.
- **Finishing:** when every task is done, move remaining ideas to "Future Tasks" or a new `draft` spec, fill in the spec's Deviations, rename it to `done` and move it to `.ai/specs/inactive/` (`git mv`). Then update `.ai/specs/README.md`.
- **Reopening a `done` spec:** move it back from `inactive/` to `.ai/specs/`, rename it to `in-progress`, and add a new task list section that explains why it was reopened. Spec 0001 shows an example.
- **Tasks found along the way** that are outside the spec go in a new `draft` spec. Don't widen the current one.
- **Relevant Files** lists repository-relative paths in backticks.
