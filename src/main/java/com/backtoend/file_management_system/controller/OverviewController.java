package com.backtoend.file_management_system.controller;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.error_handling.OperationResult;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.IItemInformation;
import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.tree.CustomTreeItem;
import com.backtoend.file_management_system.tree.TreeData;
import com.backtoend.file_management_system.tree.TreeOperation;
import com.backtoend.file_management_system.tree.TreeOperationScheduler;
import com.backtoend.file_management_system.util.I18n;
import com.sun.source.tree.Tree;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableView;
import com.backtoend.file_management_system.tree.TreeOperation.Operations;
import com.backtoend.file_management_system.tree.TreeOperation.ITreeOperationCallback;

import java.text.MessageFormat;
import java.util.*;

/// Controller class contained within {@link MainController}.\
/// Responsible for generating and maintaining the tree overview, as well as
/// handling all user interactions with the tree.
public class OverviewController {
    /// Logger instance
    private static final AppLogger logger = AppLogger.getLogger(OverviewController.class);
    @FXML
    private TreeTableView<ItemRow> treeView;
    @FXML
    private Label placeholder;
    @FXML
    private TreeTableColumn<ItemRow, String> nameCol;
    @FXML
    private TreeTableColumn<ItemRow, String> canonNameCol;
    @FXML
    private TreeTableColumn<ItemRow, String> typeCol;
    @FXML
    private TreeTableColumn<ItemRow, String> pathCol;
    @FXML
    private TreeTableColumn<ItemRow, String> modifiedCol;
    @FXML
    private TreeTableColumn<ItemRow, String> sizeCol;
    @FXML
    private TreeTableColumn<ItemRow, String> statusCol;
    /// Database singleton instance
    private final Database db;
    /// I18n instance
    private final I18n i = I18n.getInstance();
    /// Maps database ID to custom tree item
    private final HashMap<Integer, CustomTreeItem> treeItems;
    /// Maps database IDs to operations affecting the corresponding item
    private final HashMap<Integer, UUID> affectedByOperation;
    /// Responsible for tree operations for this overview tree
    private final TreeOperationScheduler scheduler;
    /// If `true`, no operations can be queued because a complete rewrite is currently in place
    private boolean isFrozen;
    private final Comparator<ItemRow> nameComparator = Comparator.nullsFirst(
            Comparator.comparing(ItemRow::name, String.CASE_INSENSITIVE_ORDER)
    );
    private final Comparator<TreeItem<ItemRow>> defaultComparator = Comparator
            .comparing(TreeItem<ItemRow>::isLeaf)
            .thenComparing(TreeItem::getValue, nameComparator);

    /// Initializes this controller. Sets String bindings for all UI elements to their
    /// translation keys and defines cell value factories for tree table view columns. Sets the root
    /// tree table view to a null-value {@link CustomTreeItem}.\
    /// Note that all cell value factories are designed to work with null-value tree items.
    /// If a tree item has a null-value, its display name will be shown as "Pending...",
    /// and a warning will be printed in the logs (for debugging purposes).
    @FXML
    private void initialize() {
        placeholder.textProperty().bind(i.bind("overview.table.placeholder"));
        nameCol.textProperty().bind(i.bind("overview.table.header.name"));
        nameCol.setCellValueFactory(cellData -> {
            CustomTreeItem treeItem = (CustomTreeItem) cellData.getValue();
            if (treeItem == null || treeItem.getValue() == null) {
                logger.warning(MessageFormat.format(
                        "NULL TREE ITEM VALUE DETECTED! Tree item: {0} | Parent: {1} | Expanded: {2}",
                        treeItem, (treeItem == null? null : treeItem.getParent()), (treeItem != null && treeItem.isExpanded())
                ));
                return new ReadOnlyStringWrapper("Pending...");
            }
            return new ReadOnlyStringWrapper(cellData.getValue().getValue().displayName());
        });
        nameCol.setComparator(String.CASE_INSENSITIVE_ORDER);
        canonNameCol.textProperty().bind(i.bind("overview.table.header.canon"));;
        canonNameCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                (cellData.getValue().getValue() != null) ? cellData.getValue().getValue().name() : "..."
        ));
        canonNameCol.setVisible(false);
        typeCol.textProperty().bind(i.bind("overview.table.header.type"));
        typeCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                (cellData.getValue().getValue() != null) ? cellData.getValue().getValue().fileType() : "..."
        ));
        typeCol.setComparator((i1, i2) -> {
            boolean firstIsFolder = "Folder".equals(i1);
            boolean secondIsFolder = "Folder".equals(i2);
            return Boolean.compare(!firstIsFolder, !secondIsFolder);
        });
        pathCol.textProperty().bind(i.bind("overview.table.header.path"));
        pathCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                (cellData.getValue().getValue() != null) ? cellData.getValue().getValue().path() : "..."
        ));
        modifiedCol.textProperty().bind(i.bind("overview.table.header.modified"));;
        modifiedCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                (cellData.getValue().getValue() != null) ? cellData.getValue().getValue().formatLastModified().toString() : "..."
        ));
        modifiedCol.setVisible(false);
        sizeCol.textProperty().bind(i.bind("overview.table.header.size"));;
        sizeCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                (cellData.getValue().getValue() != null) ? cellData.getValue().getValue().formatSize() : "..."
        ));
        sizeCol.setVisible(false);
        statusCol.textProperty().bind(i.bind("overview.table.header.status"));;
        statusCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                (cellData.getValue().getValue() != null) ? cellData.getValue().getValue().status().toString() : "..."
        ));
        statusCol.setVisible(false);
        treeView.setRoot(new CustomTreeItem());
        treeView.setTableMenuButtonVisible(true);
        treeView.setSortPolicy(tree -> {
            defaultSort(tree.getRoot(), defaultComparator);
            return true;
        });
    }

    // TODO: This defines the tree operation scheduler with a thread count of 1.
    //  Must be made compatible with user settings.
    /// Constructor. Creates a new `OverviewController` instance, fetching the
    /// {@link Database} and {@link TreeOperationScheduler} singletons from
    /// {@link MainApplication}, and defines
    /// {@link #treeItems} and {@link #affectedByOperation} maps. Sets
    /// {@link #isFrozen} to `false`.
    public OverviewController() {
        this.db = MainApplication.getDbInstance();
        this.treeItems = new HashMap<>();
        this.affectedByOperation = new HashMap<>();
        this.scheduler = MainApplication.getTreeOperationScheduler();
        this.scheduler.assignOverviewController(this);
        this.isFrozen = false;
    }

    /// Fetches the `TreeOperationScheduler` instance; relevant for application shutdown.
    /// @return the operation scheduler
    public TreeOperationScheduler scheduler() {
        return this.scheduler;
    }

    // region === Build Operations === \\

    // TODO: Shouldn't this be a DB fetch?
    /// Checks if the ID of `potentialChild` is a direct or recursive descendant of the
    /// ID `beingProcessed`.
    /// @param beingProcessed ID of an item that might be a parent or ascendant of the other
    /// @param potentialChild ID of an item that might be a child or descendant of the other
    /// @return `true` if `beingProcessed` is an ancestor of `potentialChild`, otherwise `false`
    /// @throws AssertionError if the potential child or any of its ascendants
    /// cannot be found in {@link #treeItems}.
    public boolean isDescendantOf(int beingProcessed, int potentialChild) {
        if (!this.treeItems.containsKey(beingProcessed)) {
            return false;
        }
        CustomTreeItem cursor = treeItems.get(potentialChild);
        assert cursor != null : "Child ID not registered in item tree map";
        Integer parentId = cursor.getValue().parentId();
        while (
                parentId != null
                && parentId != beingProcessed
        ) {
            cursor = treeItems.get(parentId);
            assert cursor != null : "Parent of a child item not registered in item tree map";
            parentId = cursor.getValue().parentId();
        }
        return parentId != null;
    }

    // TODO: Shouldn't this be a DB fetch?
    /// Checks if the ID of `potentialChild` is a direct descendant of the ID `beingProcessed`.
    /// @param beingProcessed ID of an item that might be the parent of the other
    /// @param potentialChild ID of an item that might be a child of the other
    /// @return `true` if `beingProcessed` is the parent of `potentialChild`
    /// @throws AssertionError if the child item cannot be found in {@link #treeItems}.
    public boolean isDirectChildOf(int beingProcessed, int potentialChild) {
        if (!this.treeItems.containsKey(beingProcessed)) {
            return false;
        }
        CustomTreeItem cursor = treeItems.get(potentialChild);
        assert cursor != null : "Child ID not registered in item tree map";
        return cursor.getValue().parentId() == beingProcessed;
    }

    /// Updates the UUID of an operation that now owns the state of a tree item.
    /// @param id the ID of the item owned by this operation
    /// @param newStateOwner the UUID of the operation now owning the item's state
    /// @throws AssertionError if the passed ID cannot be found in {@link #treeItems}.
    public void updateStateOwner(int id, UUID newStateOwner) {
        affectedByOperation.put(id, newStateOwner);
        assert this.treeItems.containsKey(id) : "Tree items does not contain item ID";
        this.treeItems.get(id).process();
    }

    /// Fetches an existing item from {@link #treeItems} and transforms it into
    /// a `TreeData` object.
    /// @param id ID of the item
    /// @return all information about the item with the provided ID, or `null`
    /// if the item is currently being processed.
    /// @throws AssertionError if `treeItems` does not contain an item with this ID
    public TreeData getSingleInfo(int id) {
        CustomTreeItem item = this.treeItems.get(id);
        assert item != null : "getSingleInfo was given an unknown ID";
        if (item.isBeingProcessed()) {
            return null;
        }
        return new TreeData(
                item.getValue(), item.getScanLocation(), new ArrayList<TreeData>(), item.getItemStatus(), item.getChildrenStatus()
        );
    }

    /// Fetches information on all descendants (direct or recursive) of the item with the
    /// provided ID, as well as that item itself.
    /// @param id the target parent item. -1 to target the root item and thereby the whole tree.
    /// @param recursive `true` if information should be fetched recursively (the result will contain
    ///                        children-of-children), `false` if it shouldn't
    /// @return an `OperationResult` with a status and return value. The `OperationResult` will be `FAILED`
    /// if any child item or the parent themselves are currently being processed. Even if the result status
    /// is `SUCCESS`, its value can be `null` if the target item was not found in {@link #treeItems}.
    /// @throws AssertionError if no operation target can be identified, meaning if the target ID is
    /// neither -1, missing from {@link #treeItems}, or contained within `treeItems`. Really, this
    /// method should never throw, but who knows.
    public OperationResult<TreeData> getBranchInfo(int id, boolean recursive) {
        TreeData result;
        CustomTreeItem root;
        OperationResult.OperationStatus status;
        if (id == -1) {
            result = new TreeData(null, null, new ArrayList<TreeData>(), null, null);
            root = (CustomTreeItem) this.treeView.getRoot();
            status = OperationResult.OperationStatus.SUCCESS;
        } else if (!this.treeItems.containsKey(id)) {
            result = null;
            root = null;
            status = OperationResult.OperationStatus.SUCCESS;
        } else {
            result = getSingleInfo(id);
            status = (result != null) ? OperationResult.OperationStatus.SUCCESS : OperationResult.OperationStatus.FAILED;
            root = (CustomTreeItem) this.treeItems.get(id);
        }
        if (result == null) {
            return OperationResult.create(status, null, null);
        }
        assert root != null : "Unable to find root item";
        for(TreeItem<ItemRow> child : root.getChildren()) {
            if (child.getValue() != null) {
                int childId = child.getValue().id();
                TreeData childData;
                if (recursive) {
                    OperationResult<TreeData> childResult = this.getBranchInfo(childId, true);
                    if (childResult.isFailed()) {
                        status = OperationResult.OperationStatus.FAILED;
                        break;
                    }
                    childData = childResult.value();
                } else {
                    childData = this.getSingleInfo(childId);
                    if (childData == null) {
                        status = OperationResult.OperationStatus.FAILED;
                        break;
                    }
                }
                if (childData != null) {
                    result.children().add(childData);
                }
            }
        }
        return OperationResult.create(status, result, null);
    }

    /// Marks the item with the provided ID as well as all direct (and optionally recursive)
    /// children as being processed, also updating their state owner.
    /// @param id the ID of the target item. -1 to target the root item and thereby the whole tree.
    /// @param responsible the UUID of the operation responsible; this will become the new state owner.
    /// @param recursive `true` if the operation recursively affects all children, `false` if
    ///                        it only affects direct children.
    /// @throws AssertionError if it is unable to identify the target item.
    public void startProcessing(int id, UUID responsible, boolean recursive) {
        CustomTreeItem root;
        if (id == -1) {
            recursive = true;
            root = (CustomTreeItem) this.treeView.getRoot();
        } else {
            root = this.treeItems.get(id);
            this.updateStateOwner(id, responsible);
        }
        assert root != null : "Unable to fetch root item";
        markAllProcessing(root, responsible, recursive);
    }

    /// Marks the item with the given ID as pending
    /// @param id ID of an item an operation was queued on
    public void markPending(int id) {
        CustomTreeItem treeItem = this.treeItems.get(id);
        if (treeItem != null) {
            treeItem.queue();
        }
    }

    /// Handles the overview tree update after a scan-import has created a new directory.\
    /// - If the item's ID is found in {@link #treeItems}, the existing item is updated.
    /// - If the item is a new base item, a new base item (parent ID `null`) is created.
    /// - If the item's parent is found in `treeItems`, the parent is updated.
    /// - If none of the above is the case, the item is ignored and will be lazy-loaded automatically later.
    /// @param newDirectory `ScanLocation` of the newly scanned directory
    public void updateAfterScanImport(ScanLocation newDirectory) {
        logger.debug("Updating overview tree after scan-import");
        int itemId = newDirectory.item().id();
        int parentId = (newDirectory.item().parentId() != null) ? newDirectory.item().parentId() : -1;
        int target;
        if (this.treeItems.get(itemId) != null) {
            logger.debug(MessageFormat.format("Item {0} found in tree map, or is base item", itemId));
            target = itemId;
        } else if (parentId == -1) {
            logger.debug(MessageFormat.format("Item {0} is a new base item", itemId));
            this.scheduler.requestOperation(
                    new TreeOperation.OperationRequest(newDirectory, Operations.REBUILD_BRANCH, this::initBuildProcess)
            );
            return;
        } else if (this.treeItems.get(parentId) != null) {
            logger.debug(MessageFormat.format("Parent of item {0} (ID {1}) found in tree map", itemId, parentId));
            target = parentId;
        } else {
            logger.debug(MessageFormat.format("Neither item (ID {0}) nor parent (ID {1}) found in tree map", itemId, parentId));
            return;
        }
        this.queueOperation(Operations.REBUILD_BRANCH, target, this::initBuildProcess);
    }

    /// Loads or reloads the entire overview tree by queueing a `NUKE` operation, which
    /// will replace the current tree's root item and rebuild all base items.
    public void enableOverview() {
        logger.debug("Attempting to load base overview");
        this.queueOperation(Operations.NUKE, -1, this::nukeTree);
    }
    // endregion

    // === Private Helper Methods === \\
    private void defaultSort(TreeItem<ItemRow> parent, Comparator<TreeItem<ItemRow>> comparator) {
        FXCollections.sort(parent.getChildren(), comparator);
        for (TreeItem<ItemRow> child : parent.getChildren()) {
            defaultSort(child, comparator);
        }
    }

    /// Actually marks all (direct or recursive) descendants of the target item as processing, also applying
    /// the operation UUID as new state owner to all.
    /// @param root `CustomTreeItem` representing the root target of an operation. Cannot be `null`.
    /// @param responsible the UUID of the operation now owning the state of all affected items
    /// @param recursive `true` if the operation recursively affects all descendants, `false` if it only
    ///                        affects direct children.
    /// @throws AssertionError if any child item is somehow not an instance of `CustomTreeItem`
    private void markAllProcessing(CustomTreeItem root, UUID responsible, boolean recursive) {
        for (TreeItem<ItemRow> child : root.getChildren()) {
            assert child instanceof CustomTreeItem : "Child somehow is not an instance of CustomTreeItem";
            if (child.getValue() != null) {
                CustomTreeItem custom = (CustomTreeItem) child;
                this.updateStateOwner(custom.getValue().id(), responsible);
                if (recursive) {
                    markAllProcessing(custom, responsible, true);
                }
            }
        }
    }

    /// Configures a newly created tree item. This method should be called exactly once for each
    /// tree item.\
    /// It registers the item in {@link #treeItems} and applies an event listener to the item's
    /// `expandedProperty()` to lazy-load all children once the item is expanded for the first time.
    /// @param item item to be configured
    private void configureItem(CustomTreeItem item) {
        this.treeItems.put(item.getValue().id(), item);
        item.expandedProperty().addListener(
                (observable, wasExpanded, isExpanded) -> {
                    if (isExpanded && !item.childrenLoaded()) {
                        item.setChildrenStatus(CustomTreeItem.TreeChildrenStatus.LOADING);
                        this.queueOperation(
                                Operations.LOAD_CHILDREN, item.getValue().id(), this::initBuildProcess
                        );
                    }
                }
        );
    }

    /// Queues a new tree operation based on provided parameters.\
    /// Will freeze the overview (preventing any further operations from being queued) if the
    /// queued operation is `NUKE`
    /// @param operation what kind of operation to queue
    /// @param targetId ID of the item targeted by this operation
    /// @param callback what to do when the async operation concludes
    private void queueOperation(Operations operation, int targetId, ITreeOperationCallback callback) {
        if (this.isFrozen) {
            logger.warning("Attempted to queue operation " + operation + "on item " + targetId + " while overview is frozen");
        }
        IItemInformation target = (targetId == -1) ? null : this.treeItems.get(targetId).getItemInfo();
        if (operation == Operations.NUKE) {
            this.isFrozen = true;
        }
        this.scheduler.requestOperation(
                new TreeOperation.OperationRequest(target, operation, callback)
        );
    }

    /// Updates the tree item contained within the passed `TreeData` object, and traverses all of its children.
    /// Loaded children that were not contained in the `TreeData` object's children will be removed. Newly discovered
    /// children will be added.
    /// @param data the `TreeData` object to update and traverse
    /// @param responsible the UUID of the responsible operation; if this operation is not
    ///                    responsible for an item's state anymore, that item will not be altered
    /// @throws AssertionError if `data` contains a `null`-value {@link ItemRow}, or
    /// the target {@link CustomTreeItem} cannot be found via ID through {@link #treeItems}
    private void updateAndTraverse(TreeData data, UUID responsible) {
        assert data.item() != null : "Tried to update root element";
        CustomTreeItem root = this.treeItems.get(data.item().id());
        assert root != null : "Unable to fetch tree item";
        this.confirmParent(root);
        if (this.affectedByOperation.get(data.item().id()) == responsible) {
            logger.debug("Item " + data.item().id() + " affected by this operation | Found children: " + data.children().size());
            this.affectedByOperation.remove(data.item().id());
            HashSet<Integer> seenIds = new HashSet<>();
            HashSet<Integer> displayedChildren = root.getChildrenIds();
            if (displayedChildren.isEmpty() && !data.children().isEmpty()) {
                // This item was not previously a parent, but it is now
                root.getChildren().clear();
            }
            data.children().forEach(child -> {
                int childId = child.item().id();
                seenIds.add(childId);
                if (this.treeItems.containsKey(childId)) {
                    this.updateAndTraverse(child, responsible);
                } else {
                    this.createAndTraverse(child, responsible);
                }
            });
            displayedChildren.removeAll(seenIds);
            displayedChildren.forEach(id -> {
                CustomTreeItem treeItem = this.treeItems.get(id);
                treeItem.getParent().getChildren().remove(treeItem);
                this.treeItems.remove(id);
                this.affectedByOperation.remove(id);
            });
            root.updateSelf(data.item(), data.scanLocation(), this.scheduler.isPending(data.item().id()));
        }
    }

    /// Creates a new tree item for the data contained within `data`, and traverses all of its children.
    /// If the children contain an item already loaded under another parent, that item will be updated
    /// and relocated; otherwise child items are newly created.
    /// @param data the `TreeData` object to create and traverse
    /// @param responsible the UUID of the responsible operation
    private void createAndTraverse(TreeData data, UUID responsible) {
        assert data.item() != null : "Tried to create root element";
        IItemInformation itemInfo = (data.scanLocation() != null) ? data.scanLocation() : data.item();
        CustomTreeItem root = new CustomTreeItem(itemInfo);
        this.confirmParent(root);
        this.configureItem(root);
        data.children().forEach(child -> {
            if (this.treeItems.containsKey(child.item().id())) {
                this.updateAndTraverse(child, responsible);
            } else {
                this.createAndTraverse(child, responsible);
            }
        });
    }

    /// Confirms that an updated tree item still has the correct parent; relevant for
    /// relocating loaded items after their parent ID changes, and for adding newly
    /// created items to their parent item.
    /// @param item either a newly created or recently updated `CustomTreeItem`
    /// @throws AssertionError if it cannot identify the parent the passed item is supposed to have now
    private void confirmParent(CustomTreeItem item) {
        logger.debug("Confirming parent of item " + item.getValue().display());
        CustomTreeItem currentParent = (CustomTreeItem) item.getParent();
        CustomTreeItem parent = (item.getValue().parentId() == null) ?
                (CustomTreeItem) this.treeView.getRoot() : this.treeItems.get(item.getValue().parentId());
        assert parent != null : "Unable to get parent item";
        if (!parent.equals(currentParent)) {
            logger.debug("Item has an invalid parent item; adding child to parent with ID "
            + ((parent.getValue() == null) ? -1 : parent.getValue().id()));
            logger.trace("Parent item: " + ((parent.getValue() == null) ? "NULL" : parent.getValue().display()));
            if (currentParent != null) {
                currentParent.getChildren().remove(item);
            }
            parent.getChildren().add(item);
        }
    }

    /// Initiates any sort of branch rebuild across the tree, based on the provided `TreeData` object.
    /// @param data result of a tree building operation's database fetch
    /// @param responsible the UUID of the responsible operation
    private void initBuildProcess(TreeData data, UUID responsible) {
        logger.debug("Starting new tree building process");
        if (this.treeItems.containsKey(data.item().id())) {
            logger.debug("Found item in tree map: " + data.item().id());
            this.updateAndTraverse(data, responsible);
        } else {
            logger.debug("Unable to find item in tree map: " + data.item().id());
            this.createAndTraverse(data, responsible);
        }
        treeView.sort();
    }

    /// Initiates a complete rebuild of the tree, consisting only of base items
    /// @param data result of a tree building operation's base item fetch; contains only children
    /// @param responsible the UUID of the responsible operation
    private void nukeTree(TreeData data, UUID responsible) {
        logger.info("Tree NUKE initialized - killing all existing items");
        this.treeView.setRoot(new CustomTreeItem());
        this.treeItems.clear();
        data.children().forEach(item -> {
            this.createAndTraverse(item, responsible);
        });
        this.isFrozen = false;
        treeView.sort();
    }
}
