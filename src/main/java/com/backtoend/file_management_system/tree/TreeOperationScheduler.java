package com.backtoend.file_management_system.tree;

import com.backtoend.file_management_system.controller.OverviewController;
import com.backtoend.file_management_system.error_handling.OperationResult;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.util.IRequiresShutdown;
import com.backtoend.file_management_system.util.VariousCallbackInterfaces;
import com.backtoend.file_management_system.util.IRequiresShutdown.AvailabilityStatus;
import javafx.application.Platform;

import javax.print.DocFlavor;
import java.text.MessageFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/// Helper class to queue and perform tree operations asynchronously. This class
/// is responsible for maintaining the queue, accepting incoming operation requests,
/// handling their effect on the tree, and initiating operation processing.
/// @author Rogue049
/// @see TreeOperationExecutor
public class TreeOperationScheduler implements IRequiresShutdown {
    /// Logger instance
    private final AppLogger logger = AppLogger.getLogger(TreeOperationScheduler.class);
    /// How many operations may be performed concurrently
    private final int MAX_OPERATION_COUNT;
    /// All currently queued operations
    private final ArrayList<TreeOperation> queue;
    /// Maps operation UUIDs to the IDs of affected items
    private final HashMap<Integer, Set<UUID>> currentlyQueued;
    /// Keeps track of which/how many operations are currently being processed
    private final Set<UUID> currentlyProcessing;
    /// Instance of the owning `OverviewController` instance
    private OverviewController overview;
    /// Operation executor service with a fixed thread count
    private final ExecutorService pool;
    /// Availability status of this service
    private AvailabilityStatus availability;
    /// How long to wait until the shutdown of an executor service is deemed failed and throw
    private final int maxShutDownTime;
    /// Keeps track of when this service has shut down. Will be completed as soon as
    /// the executor has shut down.
    private final CompletableFuture<Void> shutdownComplete = new CompletableFuture<>();

    /// Record class tracking operation and associated `TreeData` together; mostly
    /// relevant to {@link java.util.stream.Stream}-related lambda expressions.
    /// @param operation the operation
    /// @param data all retrieved information from {@link OverviewController}
    /// @author Rogue049
    private record OperationCandidate(TreeOperation operation, TreeData data) { }

    /// Constructor. Returns a new `TreeOperationScheduler`. Initiates {@link #queue} as an empty
    /// {@link ArrayList}, {@link #currentlyProcessing} as an empty {@link HashSet}, and {@link #currentlyQueued}
    /// as an empty {@link HashMap}, sets {@link #MAX_OPERATION_COUNT} to `threadCount`, and initiates
    /// {@link #pool} with a fixed thread count of the size `threadCount`.
    /// @param threadCount how many threads the tree operation executor may use. Note that {@link com.backtoend.file_management_system.database.Database}
    ///                    should have at least one more read threads than this scheduler has executor threads, otherwise tree building
    ///                    operations might block scan-imports from reading.
    /// @param shutdownTimeout how much time (in seconds) the scheduler should wait while
    ///                        shutting down the executor service before throwing
    public TreeOperationScheduler(int threadCount, int shutdownTimeout) {
        this.queue = new ArrayList<>();
        this.currentlyProcessing = new HashSet<>();
        this.currentlyQueued = new HashMap<>();
        this.overview = null;
        this.MAX_OPERATION_COUNT = threadCount;
        ThreadFactory factory = Thread.ofPlatform().name("tree_builder_", 1).factory();
        this.pool = Executors.newFixedThreadPool(threadCount, factory);
        this.availability = AvailabilityStatus.AVAILABLE;
        this.maxShutDownTime = shutdownTimeout;
        markTerminated();
    }

    /// Assigns the owning `OverviewController` instance
    public void assignOverviewController(OverviewController controller) {
        this.overview = controller;
    }

    // === Interface implementation === \\
    // region
    @Override
    public void setStatus(AvailabilityStatus status) {
        this.availability = status;
    }

    @Override
    public CompletableFuture<Void> getShutdownFuture() {
        return this.shutdownComplete;
    }

    @Override
    public void initiateShutdown() {
        logger.info("Tree operation scheduler shutdown requested");
        this.pool.shutdown();
        this.availability = AvailabilityStatus.SHUTTING_DOWN;
    }

    @Override
    public boolean timedAwaitTermination() throws InterruptedException {
        boolean poolTerminated = this.pool.awaitTermination(this.maxShutDownTime, TimeUnit.SECONDS);
        logger.info("Operation executor: " + ((poolTerminated) ? "terminated" : "running"));
        if (poolTerminated) {
            this.shutdownComplete.complete(null);
        }
        return poolTerminated;
    }

    @Override
    public void unlimitedAwaitTermination(ExecutorService executor) {
        CompletableFuture<Void> terminated = CompletableFuture.supplyAsync(() -> {
            try {
                awaitExecutorTermination(pool);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CompletionException(e);
            }
            return null;
        }, executor);
        terminated.whenCompleteAsync((result, error) -> {
            if (error == null) {
                shutdownComplete.complete(null);
            }
        }, Platform::runLater);
    }

    @Override
    public AvailabilityStatus getAvailability() {
        return this.availability;
    }

    @Override
    public void forceShutdown() {
        logger.warning("Tree operation scheduler shutdown was forced. Terminating executor immediately.");
        this.pool.shutdownNow();
    }

    @Override
    public int getShutdownTimeout() {
        return this.maxShutDownTime;
    }

    @Override
    public boolean isTerminated() {
        boolean isTerminated = this.pool.isTerminated();
        if (isTerminated) {
            this.shutdownComplete.complete(null);
        }
        return isTerminated;
    }
    // endregion


    /// Allows other components to queue tree building operations by passing
    /// an `OperationRequest`. Incoming requests are always applied, but only queued if they cannot be
    /// consumed by an existing operation.
    /// @param request an operation request
    /// @see TreeOperation
    public void requestOperation(TreeOperation.OperationRequest request) {
        TreeOperation candidate = TreeOperation.create(request);
        boolean resolvedDirectly = resolveDirectAscendants(candidate);
        boolean resolvedRecursively = resolvedDirectly || resolveRecursiveAscendants(candidate);
        if (resolvedDirectly || resolvedRecursively) {
            logger.info("Successfully merged candidate with existing operation; ignoring request");
        } else {
            logger.info("Unable to merge candidate with existing operation; queuing new operation");
            resolveAllDescendants(candidate);
            queue(candidate);
        }
        if (candidate.itemId() != -1) {
            logger.info("Marking affected tree item " + candidate.itemId() + " pending");
            this.overview.markPending(candidate.itemId());
        }
        this.processNext();
    }

    /// Provides a way for {@link OverviewController} to check whether a tree item
    /// still has an operation pending in the queue.
    /// @param id ID of an item
    /// @return `true` if the item is contained within {@link #currentlyQueued}, otherwise `false`
    public boolean isPending(int id) {
        return this.currentlyQueued.containsKey(id);
    }

    // === Private Helper Methods === \\
    /// Identifies the next operation to process. Returns if either {@link #queue} is empty, or {@link #currentlyProcessing}
    /// contains as many UUIDs as specified by {@link #MAX_OPERATION_COUNT}.\
    /// If a new operation can be processed, it first sorts the queue by operation priority (lowest to highest),
    /// then attempts to fetch information on the target item from `OverviewController` and transforms the result
    /// either into an {@link OperationCandidate}, or `null` if the operation would affect items that are currently
    /// already being processed. It then processes the first result that is not null and calls itself
    /// to fill up {@link #pool}, or returns if no operation could be found.\
    /// It is important to call this method whenever an operation is queued, and whenever one concludes -
    /// otherwise processing can get stuck.
    private void processNext() {
        if (this.queue.isEmpty() || this.currentlyProcessing.size() == MAX_OPERATION_COUNT) {
            logger.info(MessageFormat.format(
                    "Attempted to perform next operation, but {0}",
                    (this.queue.isEmpty()) ? "queue was empty" : "all workers are busy"
            ));
            return;
        }
        logger.info("Finding next most-relevant tree building operation in queue");
        // Attempting to fetch the next operation candidate
        OperationCandidate next = this.queue.stream()
                // Sorting the queue by priority, from lowest to highest
                .sorted(Comparator.comparingInt((TreeOperation op) -> op.priority().getPriority()))
                // Retrieve TreeData object for each operation to determine whether it can be executed
                .map((TreeOperation op) -> {
                    int id = op.itemId();
                    boolean recursive = op.processesRecursively();
                    OperationResult<TreeData> opResult = this.overview.getBranchInfo(id, recursive);
                    if (opResult.isSuccess()) {
                        return new OperationCandidate(op, opResult.value());
                    }
                    return null;
                })
                .filter(Objects::nonNull)   // Filtering out any null objects
                .findFirst()    // Grab the first non-null object; that's the operation to execute
                .orElse(null);  // If none was found, grab null instead
        if (next != null) {
            logger.debug("Found operation to execute");
            TreeOperation process = next.operation;
            if (next.data != null) {
                this.overview.startProcessing(process.itemId(), process.uuid(), process.affectsRecursively());
            }
            this.unQueue(process.uuid());
            this.pool.submit(
                    new TreeOperationExecutor(process, next.data, this::dropExecuted)
            );
            this.currentlyProcessing.add(process.uuid());
            // This fills up the worker in case multiple operations could not be initiated due to
            // processing state, causing worker threads to remain free
            processNext();
            return;
        }
        logger.debug("Unable to find executable operation in queue");
    }

    // TODO: what tf is finalizeTreeUpdates()? Did that ever exist?
    /// This method is to be called whenever an operation concludes, regardless of success. It removes the
    /// operation's UUID from {@link #currentlyProcessing} and should also finalize tree updates, even
    /// though this is not yet implemented. See TODO above.
    /// @param operation the UUID of the operation that concluded
    private void dropExecuted(UUID operation) {
        logger.info("Concluded operation with UUID " + operation);
        this.currentlyProcessing.remove(operation);
        //this.overview.finalizeTreeUpdates();
    }

    /// Compares the given operation candidate against all operations queued on the target specified
    /// by `candidate`.\
    /// First, any affecting UUIDs are fetched from {@link #currentlyQueued}. The corresponding operations
    /// are then retrieved from {@link #queue} and further filtered by whether their scope suffices to consume
    /// the candidate. For each remaining operation, {@link #consumeDescendant(TreeOperation, TreeOperation)} is
    /// attempted, and `candidate` marked as consumed if possible.\
    /// This method itself is not responsible for un-queueing consumed operations; `consumeDescendants()` is.
    /// @param candidate an operation candidate
    /// @return `true` if the candidate was consumed, otherwise `false`
    private boolean resolveDirectAscendants(TreeOperation candidate) {
        int effectiveId = candidate.itemId();
        logger.info("Attempting to resolve direct ascendants of operation affecting item: " + effectiveId);
        Set<UUID> directAscendants = this.currentlyQueued.get(effectiveId);
        if (directAscendants == null || directAscendants.isEmpty()) {
            logger.info("Found no directly affecting operations in queue map");
            return false;
        }
        Set<TreeOperation> ascendantOperations = this.queue.stream()
                .filter(op ->
                        directAscendants.contains(op.uuid())
                                && candidate.maxScopeToConsume() <= op.scope().getPriority())
                .collect(Collectors.toSet());
        boolean isConsumed = false;
        for (TreeOperation op : ascendantOperations) {
            if (consumeDescendant(op, candidate)) {
                isConsumed = true;
                break;
            }
        }
        return isConsumed;
    }

    /// Compares the given operation candidate against all potential recursive ascendants
    /// affecting the target specified by `candidate`.\
    /// Tree-wide operations are ignored by this method as they are not considered to be affected by recursive ascendants;
    /// they affect item ID `-1` and, if a tree-wide operation was queued, would have been resolved by {@link #resolveDirectAscendants(TreeOperation)}.\
    /// First, a set of potential ascendants with sufficient scope to consume `candidate` are selected from {@link #queue}. All retrieved
    /// operations are then iterated over and {@link OverviewController#isDescendantOf(int, int)} and {@link OverviewController#isDirectChildOf(int, int)}
    /// are used to verify whether `candidate` is a descendant of the retrieved operation. If this is the case for any operation,
    /// {@link #consumeDescendant(TreeOperation, TreeOperation)} is called on `candidate` and the identified operation.
    /// @param candidate an operation candidate
    /// @return `true` if the candidate was consumed, otherwise `false`
    private boolean resolveRecursiveAscendants(TreeOperation candidate) {
        if (candidate.affectedItem() == null) {
            logger.info("Skipping candidate; this is a tree-wide operation");
            return false;
        }
        logger.info("Attempting to resolve indirect/undiscovered connections of existing operations to item: " + candidate.itemId());
        Set<TreeOperation> recursiveAscendants = this.queue.stream()
                .filter(op -> op.scope().getPriority() <= candidate.maxScopeToConsume())
                .collect(Collectors.toSet());
        if (recursiveAscendants.isEmpty()) {
            logger.info("Found no operations with wide enough scope in queue");
            return false;
        }
        boolean isConsumed = false;
        for (TreeOperation op : recursiveAscendants) {
            if (op.scope().getPriority() > 1 && this.overview.isDirectChildOf(op.itemId(), candidate.itemId())) {
                logger.debug(MessageFormat.format(
                        "Operation on item {0} identified as a direct ascendant of item {1}",
                        op.itemId(), candidate.itemId()
                ));
                isConsumed = consumeDescendant(op, candidate);
            }
            assert op.scope().getPriority() <= 1 : "Invalid operation scope: " + op.scope();
            if (this.overview.isDescendantOf(op.itemId(), candidate.itemId())) {
                logger.debug(MessageFormat.format(
                        "Operation on item {0} identified as a recursive ascendant of item {1}",
                        op.itemId(), candidate.itemId()
                ));
                isConsumed = consumeDescendant(op, candidate);
            }
            if (isConsumed) { break; }
        }
        return isConsumed;
    }

    /// Compares the given operation candidate against all potential descendants and attempts
    /// to consume any eligible descendants.\
    /// First, all operations with a scope `candidate` can consume are filtered from {@link #queue} and iterated over,
    /// using {@link OverviewController#isDescendantOf(int, int)} and {@link OverviewController#isDirectChildOf(int, int)} to
    /// check if `candidate` can consume them. If `candidate` can consume any potential descendant, {@link #consumeDescendant(TreeOperation, TreeOperation)}
    /// is called to confirm if the descendant is consumed.
    /// @param candidate an operation candidate
    private void resolveAllDescendants(TreeOperation candidate) {
        logger.info("Attempting to resolve all descending operations");
        Set<TreeOperation> potentialDescendants = this.queue.stream()
                .filter(op -> op.scope().getPriority() >= candidate.minConsumableScope())
                .collect(Collectors.toSet());
        if (potentialDescendants.isEmpty()) {
            logger.info("Found no descending operations; proceeding");
            return;
        }
        VariousCallbackInterfaces.IBooleanBiConsumer<Integer, Integer> isDescendant = (candidate.scope().getPriority() <= 1)
                ? this.overview::isDescendantOf
                : this.overview::isDirectChildOf;
        for (TreeOperation op : potentialDescendants) {
            if (isDescendant.accept(1, 1) && consumeDescendant(candidate, op)) {
                logger.debug(MessageFormat.format(
                        "New operation on item {0} consumed existing operation on item {1}",
                        candidate.itemId(), op.itemId()
                ));
            }
        }
    }

    // TODO: does this thing handle un-queueing properly?
    /// Verifies and processes operation consuming. Order of parameters is **important** - `parent` and `descendant`
    /// **are not interchangeable**.\
    /// If `parent`'s scope is wide enough to consume `descendant`, `descendant` is consumed. It is only possible
    /// for `descendant` to consume `parent` if both are tree-wide operations or affect the same item, and `descendant`'s
    /// scope is wider than `parent`'s.\
    /// If any operation is determined to consume the other, the consumed operation is removed from the queue
    /// and its UUID in {@link #currentlyQueued} replaced with the consumer's UUID. If no operation is consumed,
    /// the queued operation remains in the queue and the new operation is queued as well.\
    /// `parent` does not have to be the queued operation; it can be a candidate as well.
    /// @param parent the operation that might be able to consume the other
    /// @param descendant the operation that might be consumed by the other
    /// @return `true` if `parent` consumes `descendant`, otherwise `false`. Also returns `false` if
    /// `descendant` consumes `parent` because the output of this method determines what to do **only**
    /// if `parent` consumes `descendant`. The caller should handle the rest.
    private boolean consumeDescendant(TreeOperation parent, TreeOperation descendant) {
        UUID consumer = parent.uuid();
        boolean consumes = false;
        // Eliminating edge case first: parent and descendant apply to the same item
        if (
                parent.affectedItem() != null && descendant.affectedItem() != null
                && parent.itemId() == descendant.itemId()
        ) {
            logger.info("Parent and descendant both target the same item");
            // Descendant actually consumes parent if its scope is wider; if the scope is equal, the descendant is consumed
            if (descendant.scope().getPriority() < parent.scope().getPriority()) {
                consumer = descendant.uuid();
                consumes = true;
            }
        } else if (descendant.scope().getPriority() >= parent.minConsumableScope()) {
            // Then ruling out that parent's scope does not suffice to contain descendant's
            logger.info("Parent scope can contain descendant scope");

            // Dealing with tree-wide operations
            if (descendant.scope().getPriority() == 0 && descendant.operation().getPriority() > parent.operation().getPriority()) {
                consumer = descendant.uuid();
                consumes = true;
            }
            // Otherwise, if the parent's scope can contain the descendant's, the descendant will be consumed
        } else {
            consumer = descendant.uuid();
        }
        if (consumer == parent.uuid()) {
            logger.info("Determined that parent consumes descendant");
            return true;
        } else if (consumes) {
            logger.info("Determined that descendant consumes parent");
            this.unQueueAndConsume(parent.uuid(), descendant.uuid());
        }
        logger.info("Determined that nobody is consumed");
        return false;
    }

    /// Inserts the candidate into {@link #queue} and, registers it and its target
    /// with {@link #currentlyQueued}.
    /// @param candidate an operation candidate
    private void queue(TreeOperation candidate) {
        logger.info("Adding candidate to queue");
        this.queue.add(candidate);
        this.currentlyQueued.computeIfAbsent(candidate.itemId(), k -> new HashSet<>());
        this.currentlyQueued.get(candidate.itemId()).add(candidate.uuid());
    }

    /// Removes the specified UUID from {@link #queue} and {@link #currentlyQueued}
    /// @param uuid UUID of the operation to be removed from the queue
    private void unQueue(UUID uuid) {
        this.currentlyQueued.entrySet().removeIf(entry -> {
            Set<UUID> queued = entry.getValue();
            queued.remove(uuid);
            return queued.isEmpty();
        });
        this.queue.removeIf(op -> op.uuid() == uuid);
    }

    /// Removes the operation behind `replace` from {@link #queue} and replaces
    /// its UUID with the UUID of `consumer` in {@link #currentlyQueued}
    /// @param consumer UUID of the operation that consumes the other
    /// @param replace UUID of the operation that is consumed
    private void unQueueAndConsume(UUID consumer, UUID replace) {
        this.currentlyQueued.forEach((key, queued) -> {
            if (queued.remove(replace)) {
                queued.add(consumer);
            }
        });
        this.queue.removeIf(op -> op.uuid() == replace);
    }
}