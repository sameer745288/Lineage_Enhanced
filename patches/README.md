# Patches

Empty on purpose: this version changes no other repository.

If an upstream change ever leaves no other way, add the smallest possible patch at
`patches/<project path>/0001-name.patch`, for example
`patches/packages/apps/Settings/0001-name.patch`, made with `git diff` in that project.

Nothing applies patches automatically. Run `tools/enhanced.py patch apply` after a sync and
`tools/enhanced.py patch revert` to undo them. Both can run again safely.
