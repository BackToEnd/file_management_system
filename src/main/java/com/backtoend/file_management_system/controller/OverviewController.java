package com.backtoend.file_management_system.controller;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.IItemInformation;
import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.tree.CustomTreeItem;
import com.backtoend.file_management_system.tree.TreeData;
import com.backtoend.file_management_system.tree.TreeOperation;
import com.backtoend.file_management_system.tree.TreeOperationScheduler;
import com.backtoend.file_management_system.util.I18n;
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
        nameCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                cellData.getValue().getValue().displayName()
        ));
        typeCol.textProperty().bind(i.bind("overview.table.header.type"));
        typeCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                cellData.getValue().getValue().fileType()
        ));
        pathCol.textProperty().bind(i.bind("overview.table.header.path"));
        pathCol.setCellValueFactory(cellData -> new ReadOnlyStringWrapper(
                cellData.getValue().getValue().path()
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
    public TreeData getBranchInfo(int id, boolean recursive) {
        TreeData result;
        CustomTreeItem root;
        if (id == -1) {
            result = new TreeData(null, null, new ArrayList<TreeData>(), null, null);
            root = (CustomTreeItem) this.treeView.getRoot();
        } else {
            result = getSingleInfo(id);
            root = (CustomTreeItem) this.treeItems.get(id);
        }
        if (result == null) {
            return null;
        }
        assert root != null : "Unable to fetch root item";
        for (TreeItem<ItemRow> child : root.getChildren()) {
            int childId = child.getValue().id();
            TreeData childData = (recursive) ? getBranchInfo(childId, true) : getSingleInfo(childId);
            if (childData == null) {
                return null;
            }
            result.children().add(childData);
        }
        return result;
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
            CustomTreeItem custom = (CustomTreeItem) child;
            this.updateStateOwner(custom.getValue().id(), responsible);
            if (recursive) {
                markAllProcessing(custom, responsible, true);
            }
        }
    }

    public void markPending(int id) {
        CustomTreeItem treeItem = this.treeItems.get(id);
        treeItem.queue();
    }

    public void updateAfterScanImport(ScanLocation newDirectory) {
        logger.debug("Updating overview tree after scan-import");
        int itemId = newDirectory.item().id();
        int parentId = (newDirectory.item().parentId() != null) ? newDirectory.item().parentId() : -1;
        Operations operation = Operations.REBUILD_BRANCH;
        int target;
        if (this.treeItems.get(itemId) != null) {
            logger.debug(MessageFormat.format("Item {0} found in tree map", itemId));
            target = itemId;
        } else if (this.treeItems.get(parentId) != null) {
            logger.debug(MessageFormat.format("Parent of item {0} (ID {1}) found in tree map", itemId, parentId));
            target = parentId;
        } else {
            logger.debug(MessageFormat.format("Neither item (ID {0}) nor parent (ID {1}) found in tree map", itemId, parentId));
            return;
        }
        this.queueOperation(operation, target, this::reloadBranch);
    }

    public void enableOverview() {
        logger.debug("Attempting to load base overview");
        this.queueOperation(Operations.NUKE, -1, this::buildBaseTree);
    }

    // === Private Helper Methods === \\
    private void configureItem(CustomTreeItem item) {
        this.treeItems.put(item.getValue().id(), item);
        item.expandedProperty().addListener(
                (observable, wasExpanded, isExpanded) -> {
                    if (isExpanded && !item.childrenLoaded()) {
                        item.setChildrenStatus(CustomTreeItem.TreeChildrenStatus.LOADING);
                        this.queueOperation(
                                Operations.LOAD_CHILDREN, item.getValue().id(), this::loadChildrenOf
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

    private CustomTreeItem updateAndTraverse(TreeData data, UUID responsible) {
        assert data.item() != null : "Tried to update root element";
        CustomTreeItem root = this.treeItems.get(data.item().id());
        assert root != null : "Unable to fetch tree item";
        this.confirmParent(root);
        if (this.affectedByOperation.get(data.item().id()) == responsible) {
            root.updateSelf(data.item(), data.scanLocation());
            this.affectedByOperation.remove(data.item().id());
        }
    }

    private CustomTreeItem createAndTraverse(TreeData data, UUID responsible) {
        assert data.item() != null : "Tried to create root element";
        IItemInformation itemInfo = (data.scanLocation() != null) ? data.scanLocation() : data.item();
        CustomTreeItem root = new CustomTreeItem(itemInfo);
        this.confirmParent(root);
        this.configureItem(root);
        data.children().forEach(child -> {
            CustomTreeItem childTreeItem = (this.treeItems.containsKey(child.item().id())) ?
                    updateAndTraverse(child, responsible) : createAndTraverse(child, responsible);
        });
        return root;
    }

    private void confirmParent(CustomTreeItem item) {
        CustomTreeItem currentParent = (CustomTreeItem) item.getParent();
        CustomTreeItem parent = (item.getValue().parentId() == null) ?
                (CustomTreeItem) this.treeView.getRoot() : this.treeItems.get(item.getValue().id());
        assert parent != null : "Unable to get parent item";
        if (!currentParent.equals(parent)) {
            currentParent.getChildren().remove(item);
            parent.getChildren().add(item);
        }
    }

    private CustomTreeItem recurseBranch(TreeData data, UUID responsible) {
        HashSet<Integer> knownIds;
        // Figuring out if this branch already exists
        CustomTreeItem root;
        if (data.item() == null) {
            logger.trace("Rebuilding branch: Base tree");
            root = (CustomTreeItem) this.treeView.getRoot();
        } else if (this.treeItems.containsKey(data.item().id())) {
            logger.trace("Rebuilding existing branch: ID " + data.item().id());
            root = this.treeItems.get(data.item().id());
        } else {
            logger.trace("Creating new branch: ID " + data.item().id());
            IItemInformation itemInfo = (data.scanLocation() != null) ? data.scanLocation() : data.item();
            root = new CustomTreeItem(itemInfo);
        }

        // Figuring out if the branch has the correct parent
        if (data.item() != null) {
            CustomTreeItem parent = (data.item().parentId() == null)
                    ? (CustomTreeItem) this.treeView.getRoot() : this.treeItems.get(data.item().parentId());
            assert parent != null : "Parent item does not exist";
            CustomTreeItem currentParent = (CustomTreeItem) root.getParent();
            if (!currentParent.equals(parent)) {
                currentParent.getChildren().remove(root);
                parent.getChildren().add(root);
            }
        }
    }
    // #region Actually building UI things
    private void loadChildrenOf(TreeData target, UUID responsible) {
        // Voiding operation if a NUKE operation is queued
        if (this.isFrozen) {
            logger.warning("Voiding result of operation " + responsible + " because overview is frozen");
            return;
        }
        // Obtaining
    }

    private void reloadBranch(TreeData target, UUID responsible) {

    }

    private void buildBaseTree(TreeData baseItems, UUID responsible) {
        logger.info("Attempting to (re-)build base tree");
        CustomTreeItem root = new CustomTreeItem();
        baseItems.children().forEach(item -> {
            assert item.scanLocation() != null : "Somehow obtained base tree item without scan location";
            CustomTreeItem newChild = new CustomTreeItem(item.scanLocation());
            this.configureItem(newChild);
            root.getChildren().add(newChild);
        });
        this.treeView.setRoot(root);
        this.isFrozen = false;
    }
}
