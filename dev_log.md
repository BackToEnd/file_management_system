# Scan-Import Rewrite
**Branch:** rewrite/scan-import
**Started:** 2026-12-08
**Status:** Ongoing
## Overview
Improving the scan-import workflow to allow multiple active scans running concurrently, also doing some general bug fixes along the way.
## Changes
### 2026-12-10
- Defined the core goal of the shut-down process better:
	- `MainApplication` should handle the shut-down process by terminating the JVM after every service has shut down
	- `MainController` initiates the shut-down process by marking itself for termination, then initiating all executors to shut down as well, dealing with any throws or exceptional completions of various executor services if a shut-down is not possible, forcing an immediate shut-down after a max shut-down timer was exceeded
	- The UI continues to work as it should while a shut-down is in progress, but no further operations may be queued with `ScanImportService` or `TreeOperationScheduler`, or any other non-critical executors, while `Database` and `DirectoryHandler` remain active until dependent processes have shut down
	- Shutdown begins with non-critical systems (`TreeOperationScheduler`), then attempts to shut down critical systems one by one (`ScanImportService`, then `Database` and `DirectoryHandler`), waiting for each service to conclude
		- If `ScanImportService`
### 2026-12-09
- Fixed tree table view on the overview not sorting properly
	- Introduced a `defaultComparator` that sorts tree items with children first, then case-insensitively alphabetically
	- Defined a custom sort policy based on the comparator
	- Added `treeView.sort()` calls at every major tree-altering method
	- Fixed `Database#initialize()` executing on the FX thread by creating the method `#initAsync` instead, which returns a `CompletableFuture<OperationResult<Void>>`, to the completion of which `MainController` can respond on the FX thread without blocking
	- Began centralizing the shut-down process
		- Renamed `IExecutorService` to `IRequiresShutdown` to better represent the meaning behind the interface
		- Relocated `ScanImportService`'s `AvailabilityStatus` into `IRequiresShutdown` and implemented it across all other classes implementing `IRequiresShutdown`
### 2026-12-08
- Thoroughly commented every class and method
- Marked a few methods as `@Deprecated`:
	- `DirectoryHandler#parseDirectory`: to be replaced with `DirectoryHandler#asynchronouslyParseDirectory`
	- `DirectoryHandler#parseParent`: to be replaced with `DirectoryHandler#asynchronouslyParseParent`