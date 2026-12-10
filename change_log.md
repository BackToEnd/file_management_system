# Unreleased
## Merge: main + rewrite branches
**Date:** 2026-12-03
**Major Milestones:**
- Merged rewrite branch into main
- Partially made scan-import asynchronous/multi-threaded
	- Directory parsing and DB bulk write is handled on background threads
- DB interactions are now handled entirely through `Database`
	- `Database` uses `ExecutorService` fields to perform reads and writes
	- Write executor is single-threaded; SQLite does not support multiple writes at the same time
	- Read executor is, at this time, bi-threaded
- Overview tree building now performs database reads asynchronously
	- Introduced `TreeOperationScheduler`, which performs tree building operations through an executor service
	- Executor service is, at this time, single-threaded; `Database` read executor should ideally always have more threads available than this executor in order to perform tree building and scan-import reads concurrently
- Overview tree can now deal with a variety of edge cases
	- Scanning a directory previously picked up as a sub-directory will correctly replace the corresponding tree item if it was already loaded
	- Scanning the parent of a displayed base item will, upon lazy-loading the parent's children, append the child "base item" to the parent
**Known Issues/Pending Fixes:**
- Overview tree loading does not automatically append a base directory to a newly scanned parent until said parent's children are loaded. This can theoretically be fixed, and it will be fixed in the future, but is not currently the top priority.
- Scan-import: Users cannot adjust scan location settings yet.
- Scan-import + overview: re-scans have not yet been tested.
- Source code is not yet properly commented.
**Future To-Dos:**
- Settings (not implemented at this time): introduce an option for users to adjust thread count available to `Database`'s read executor and `TreeOperationScheduler`'s executor
**Other Updates/Changes:**
- Expanding Javadoc comments