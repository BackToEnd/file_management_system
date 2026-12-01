package com.backtoend.file_management_system.tree;

import com.backtoend.file_management_system.controller.OverviewController;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.util.IExecutorService;
import com.backtoend.file_management_system.util.VariousCallbackInterfaces;

import java.text.MessageFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

// TODO: I am moving away from an "active task" mechanic. OverviewController itself should track what items can currently
//  be updated and only allow updates on items that are not currently scheduled or updating
public class TreeOperationScheduler implements IExecutorService {
    private final AppLogger logger = AppLogger.getLogger(TreeOperationScheduler.class);
    private final int MAX_OPERATION_COUNT;
    private final ArrayList<TreeOperation> queue;
    private final HashMap<Integer, Set<UUID>> currentlyQueued;
    private final Set<UUID> currentlyProcessing;
    private final OverviewController overview;
    private final ExecutorService pool;

    private record OperationCandidate(TreeOperation operation, TreeData data) { }

    public TreeOperationScheduler(OverviewController overview, int threadCount) {
        this.queue = new ArrayList<>();
        this.currentlyProcessing = new HashSet<>();
        this.currentlyQueued = new HashMap<>();
        this.overview = overview;
        this.MAX_OPERATION_COUNT = threadCount;
        this.pool = Executors.newFixedThreadPool(threadCount);
    }

    @Override
    public boolean awaitTermination() {
        this.pool.shutdownNow();
        logger.debug("Operation executor status: Terminated");
        return true;
    }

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

    public boolean isPending(int id) {
        return this.currentlyQueued.containsKey(id);
    }

    // === Private Helper Methods === \\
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
                    TreeData info = this.overview.getBranchInfo(id, recursive);
                    if (info != null) {
                        return new OperationCandidate(op, info);
                    }
                    return null;
                })
                .filter(Objects::nonNull)   // Filtering out any null objects
                .findFirst()    // Grab the first non-null object; that's the operation to execute
                .orElse(null);  // If none was found, grab null instead
        if (next != null) {
            logger.debug("Found operation to execute");
            TreeOperation process = next.operation;
            this.overview.startProcessing(process.itemId(), process.uuid(), process.affectsRecursively());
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

    private void dropExecuted(UUID operation) {
        logger.info("Concluded operation with UUID " + operation);
        this.currentlyProcessing.remove(operation);
    }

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
    private boolean resolveRecursiveAscendants(TreeOperation candidate) {
        // TODO: Deal with all operations recursively affecting this one's affected item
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
    private void queue(TreeOperation candidate) {
        logger.info("Adding candidate to queue");
        this.queue.add(candidate);
        this.currentlyQueued.computeIfAbsent(candidate.itemId(), k -> new HashSet<>());
        this.currentlyQueued.get(candidate.itemId()).add(candidate.uuid());
    }
    private void unQueue(UUID uuid) {
        this.currentlyQueued.entrySet().removeIf(entry -> {
            Set<UUID> queued = entry.getValue();
            queued.remove(uuid);
            return queued.isEmpty();
        });
        this.queue.removeIf(op -> op.uuid() == uuid);
    }
    private void unQueueAndConsume(UUID consumer, UUID replace) {
        this.currentlyQueued.forEach((key, queued) -> {
            if (queued.remove(replace)) {
                queued.add(consumer);
            }
        });
        this.queue.removeIf(op -> op.uuid() == replace);
    }
}