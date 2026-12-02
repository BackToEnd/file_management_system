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
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableView;
import com.backtoend.file_management_system.tree.TreeOperation.Operations;
import com.backtoend.file_management_system.tree.TreeOperation.ITreeOperationCallback;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;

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
    private TreeTableColumn<ItemRow, String> typeCol;
    @FXML
    private TreeTableColumn<ItemRow, String> pathCol;
    /// Database singleton instance
    private final Database db;
    /// I18n instance
    private final I18n i = I18n.getInstance();
    private final HashMap<Integer, CustomTreeItem> treeItems;
    private final HashMap<Integer, UUID> affectedByOperation;
    private final TreeOperationScheduler scheduler;
    private boolean isFrozen;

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
        typeCol.textProperty().bind(i.bind("overview.table.header.type"));
        typeCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                (cellData.getValue().getValue() != null) ? cellData.getValue().getValue().fileType() : "..."
        ));
        pathCol.textProperty().bind(i.bind("overview.table.header.path"));
        pathCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                (cellData.getValue().getValue() != null) ? cellData.getValue().getValue().path() : "..."
        ));
        treeView.setRoot(new CustomTreeItem());
    }

    public OverviewController() {
        this.db = MainApplication.getDbInstance();
        this.treeItems = new HashMap<>();
        this.affectedByOperation = new HashMap<>();
        this.scheduler = new TreeOperationScheduler(this, 1);
        this.isFrozen = false;
    }

    public TreeOperationScheduler scheduler() {
        return this.scheduler;
    }

    // === Build Operations === \\
    public boolean isDescendantOf(int beingProcessed, int potentialChild) {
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
    public boolean isDirectChildOf(int beingProcessed, int potentialChild) {
        CustomTreeItem cursor = treeItems.get(potentialChild);
        assert cursor != null : "Child ID not registered in item tree map";
        return cursor.getValue().parentId() == beingProcessed;
    }
    public boolean exists(int beingProcessed) {
        return treeItems.get(beingProcessed) != null;
    }
    public boolean matchTreeItemStatus(CustomTreeItem.TreeItemStatus status, int id) {
        return treeItems.get(id).getItemStatus() == status;
    }
    public boolean reloadIncludesChildren(int id) {
        return treeItems.get(id).reloadIncludesChildren();
    }
    public void updateStateOwner(int id, UUID newStateOwner) {
        affectedByOperation.put(id, newStateOwner);
        assert this.treeItems.containsKey(id) : "Tree items does not contain item ID";
        this.treeItems.get(id).process();
    }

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

    public void markAllProcessing(CustomTreeItem root, UUID responsible, boolean recursive) {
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

    public void markPending(int id) {
        CustomTreeItem treeItem = this.treeItems.get(id);
        if (treeItem != null) {
            treeItem.queue();
        }
    }

    public void updateAfterScanImport(ScanLocation newDirectory) {
        logger.debug("Updating overview tree after scan-import");
        int itemId = newDirectory.item().id();
        int parentId = (newDirectory.item().parentId() != null) ? newDirectory.item().parentId() : -1;
        int target;
        if (this.treeItems.get(itemId) != null) {
            logger.debug(MessageFormat.format("Item {0} found in tree map, or is base item", itemId));
            target = itemId;
        } else if (this.treeItems.get(parentId) != null) {
            logger.debug(MessageFormat.format("Parent of item {0} (ID {1}) found in tree map", itemId, parentId));
            target = parentId;
        } else {
            logger.debug(MessageFormat.format("Neither item (ID {0}) nor parent (ID {1}) found in tree map", itemId, parentId));
            this.scheduler.requestOperation(
                    new TreeOperation.OperationRequest(newDirectory, Operations.REBUILD_BRANCH, this::initBuildProcess)
            );
            return;
        }
        this.queueOperation(Operations.REBUILD_BRANCH, target, this::initBuildProcess);
    }

    public void enableOverview() {
        logger.debug("Attempting to load base overview");
        this.queueOperation(Operations.NUKE, -1, this::nukeTree);
    }

    public void finalizeTreeUpdates() {
        this.treeView.getRoot().getChildren().forEach(child -> {
            if (child.getValue() != null && child.getValue().parentId() != null) {
                CustomTreeItem parentItem = this.treeItems.get(child.getValue().parentId());
                if (parentItem != null) {
                    this.treeView.getRoot().getChildren().remove(child);
                    parentItem.getChildren().add(child);
                }
            }
        });
    }

    // === Private Helper Methods === \\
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

    private void updateAndTraverse(TreeData data, UUID responsible) {
        assert data.item() != null : "Tried to update root element";
        CustomTreeItem root = this.treeItems.get(data.item().id());
        assert root != null : "Unable to fetch tree item";
        root.setChildrenStatus(data.childrenStatus());
        root.updateSelf(data.item(), data.scanLocation(), this.scheduler.isPending(data.item().id()));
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
                    logger.debug("Updating child with ID " + child);
                    this.updateAndTraverse(child, responsible);
                } else {
                    logger.debug("Creating child with ID " + child);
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
        }
    }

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

    // #region Actually building UI things
    private void initBuildProcess(TreeData data, UUID responsible) {
        logger.debug("Starting new tree building process");
        if (this.treeItems.containsKey(data.item().id())) {
            logger.debug("Found item in tree map: " + data.item().id());
            this.updateAndTraverse(data, responsible);
        } else {
            logger.debug("Unable to find item in tree map: " + data.item().id());
            this.createAndTraverse(data, responsible);
        }
    }

    private void nukeTree(TreeData data, UUID responsible) {
        logger.info("Tree NUKE initialized - killing all existing items");
        this.treeView.setRoot(new CustomTreeItem());
        this.treeItems.clear();
        data.children().forEach(item -> {
            this.createAndTraverse(item, responsible);
        });
        this.isFrozen = false;
    }
}
