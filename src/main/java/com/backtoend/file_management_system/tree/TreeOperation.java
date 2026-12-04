package com.backtoend.file_management_system.tree;

import com.backtoend.file_management_system.error_handling.OperationResult;
import com.backtoend.file_management_system.model.IItemInformation;

import java.util.UUID;

/// Record class tracking information on queued or ongoing tree operation
/// @param affectedItem either {@link com.backtoend.file_management_system.model.ScanLocation} or {@link com.backtoend.file_management_system.model.ItemRow}
///                     of the target item
/// @param priority priority of this operation
/// @param scope operation scope
/// @param operation what operation to execute
/// @param uuid operation UUID; all operations can be identified through this
/// @param callback what to do when the operation concludes
/// @author Rogue049
public record TreeOperation(
        IItemInformation affectedItem,
        Priority priority,
        Scope scope,
        Operations operation,
        UUID uuid,
        ITreeOperationCallback callback
) {
    /// Record class storing information on an operation request.
    /// @param affectedItem either {@link com.backtoend.file_management_system.model.ScanLocation} or {@link com.backtoend.file_management_system.model.ItemRow}
    ///                     of the target item
    /// @param operation what operation to execute
    /// @param callback what to do when the operation concludes
    /// @author Rogue049
    public record OperationRequest(
            IItemInformation affectedItem,
            Operations operation,
            ITreeOperationCallback callback
    ) {}

    /// Enum defining all operation priorities:
    /// - `REBUILD`: priority of 0, which is the highest priority. This operation affects the entire tree.
    /// - `RESCAN`: priority of 1. Affects one "starting item" and all of its children, direct or recursive.
    /// - `TRANSFORM`: priority of 2. Affects one "target item" and all of its direct children.
    /// - `LOAD`: priority of 3, which is the lowest priority. Lazy-loads the previously unloaded children of the target.
    /// @author Rogue049
    public enum Priority {
        REBUILD (0),
        RESCAN (1),
        TRANSFORM(2),
        LOAD(3);
        private final int priority;
        Priority(int priority) {
            this.priority = priority;
        }
        public int getPriority() {
            return this.priority;
        }
    }

    /// Enum defining all operation scopes:
    /// - `TREE`: scope of 0, which is the widest scope. This operation affects the entire tree.
    /// - `ALL_DESCENDANTS`: scope of 1. Recursively affects all descendants.
    /// - `DIRECT_CHILDREN`: scope of 2. Affects direct children only.
    /// - `NONEXISTENT_CHILDREN`: scope of 3, which is the narrowest scope. Lazy-loads previously unloaded children.
    /// @author Rogue049
    public enum Scope {
        TREE (0),
        ALL_DESCENDANTS (1),
        DIRECT_CHILDREN (2),
        NONEXISTING_CHILDREN (3);
        private final int priority;
        Scope(int priority) { this.priority = priority; }
        public int getPriority() { return this.priority; }
    }

    /// Enum defining all possible operations that can be performed:
    /// - `NUKE`: operation priority of 0, which is the highest priority. Rebuilds the entire tree from the root,
    /// does not retain expansion states.
    /// - `REBUILD_TREE`: operation priority of 1. Rebuilds the entire tree, but retains expansion states.
    /// - `RECURSIVE_REBUILD`: operation priority of 2. Recursively rebuilds an entire branch.
    /// - `REBUILD_BRANCH`: operation priority of 3. Rebuilds the target's direct children.
    /// - `LOAD_CHILDREN`: operation priority of 4. Lazy-loads the children of the target.
    /// - `TRANSFORM_SELF`: operation priority of 5, which is the lowest priority. Updates only the target item.
    /// @author Rogue049
    public enum Operations {
        NUKE (0),
        REBUILD_TREE (1),
        RECURSIVE_REBUILD (2),
        REBUILD_BRANCH (3),
        LOAD_CHILDREN (4),
        TRANSFORM_SELF (5);
        private final int priority;
        Operations(int priority) { this.priority = priority; }
        public int getPriority() { return this.priority; }
    }

    /// Tree operation callback interface that applies an update with all obtained data to the overview tree.
    /// @author Rogue049
    @FunctionalInterface
    public interface ITreeOperationCallback {
        void update(TreeData result, UUID responsible);
    }

    // === Methods === \\

    /// Creates a `TreeOperation` from an `OperationRequest`.
    /// @param request requested operation
    /// @return resulting operation
    public static TreeOperation create(
            OperationRequest request
    ) {
        Priority priority;
        Scope scope = switch (request.operation()) {
            case NUKE, REBUILD_TREE -> {
                priority = Priority.REBUILD;
                yield Scope.TREE;
            }
            case REBUILD_BRANCH -> {
                priority = Priority.RESCAN;
                yield Scope.DIRECT_CHILDREN;
            }
            case RECURSIVE_REBUILD -> {
                priority = Priority.RESCAN;
                yield Scope.ALL_DESCENDANTS;
            }
            case TRANSFORM_SELF -> {
                priority = Priority.TRANSFORM;
                yield Scope.DIRECT_CHILDREN;
            }
            case LOAD_CHILDREN -> {
                priority = Priority.LOAD;
                yield Scope.DIRECT_CHILDREN;
            }
            case null, default -> throw new IllegalStateException(
                    "Unknown operation type: " + request.operation()
            );
        };
        UUID uuid = UUID.randomUUID();
        return new TreeOperation(
                request.affectedItem, priority, scope,
                request.operation(), uuid, request.callback()
        );
    }

    /// Shortcut to retrieve the affected item ID
    /// @return either the ID of the affected item, or -1 if the operation affects the entire tree and
    /// no {@link com.backtoend.file_management_system.model.ItemRow} was passed.
    public int itemId() {
        return (this.affectedItem != null) ? this.affectedItem.getItem().id() : -1;
    }

    /// Shortcut to check whether this operation processes items recursively.\
    /// This is not the same thing as {@link #affectsRecursively()}, this method
    /// only checks which items are *processed* by this operation, based on scope
    /// and operation type.
    /// @return `true` if the operation processes children of children (has a {@link Scope} of `ALL_DESCENDANTS`,
    /// or is a tree-wide rebuild), otherwise `false`
    public boolean processesRecursively() {
        return switch(this.scope) {
            case TREE -> {
                yield this.operation == Operations.REBUILD_TREE;
            }
            case ALL_DESCENDANTS -> {
                yield true;
            }
            case null, default -> {
                yield false;
            }
        };
    }

    /// Shortcut to check whether this operation affects items recursively.\
    /// This is not the same thing as {@link #processesRecursively()}, this method
    /// only checks which items are *affected* by this operation, based on scope, and scope alone.
    /// @return `true` if the operation has an effect on children of children (has a {@link Scope} of `ALL_DESCENDANTS`
    /// or `TREE`), otherwise `false`
    public boolean affectsRecursively() {
        return switch(this.scope) {
            case TREE, ALL_DESCENDANTS -> {
                yield true;
            }
            case null, default -> {
                yield false;
            }
        };
    }

    /// Determines the maximum scope an ascending operation may have to consume this one.
    /// @return the maximum scope an operation may have to consume this one, based on {@link #scope}
    public int maxScopeToConsume() {
        return switch (this.scope) {
            case TREE -> {
                yield 0;
            }
            case ALL_DESCENDANTS, DIRECT_CHILDREN -> {
                yield 1;
            }
            case NONEXISTING_CHILDREN -> {
                yield 2;
            }
        };
    }

    /// Determines the minimum scope a descending operation may have to be consumed by this one.
    /// @return the minimum scope an operation may have to be consumed by this one, based on {@link #scope}
    public int minConsumableScope() {
        return switch (this.scope) {
            case TREE -> {
                yield 0;
            }
            case ALL_DESCENDANTS -> {
                yield 1;
            }
            case DIRECT_CHILDREN -> {
                yield 3;
            }
            case NONEXISTING_CHILDREN -> {
                yield 4;    // Yup, this is an invalid number, but new NONEXISTENT_CHILDREN operations cannot consume anything
            }
        };
    }
}
