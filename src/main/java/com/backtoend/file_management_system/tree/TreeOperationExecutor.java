package com.backtoend.file_management_system.tree;

import com.backtoend.file_management_system.MainApplication;
import com.backtoend.file_management_system.database.Database;
import com.backtoend.file_management_system.database.DatabaseSelect;
import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.IItemInformation;
import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.tree.CustomTreeItem.TreeItemStatus;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import com.backtoend.file_management_system.tree.CustomTreeItem.TreeChildrenStatus;
import javafx.application.Platform;

public class TreeOperationExecutor implements Runnable {
    private final AppLogger logger = AppLogger.getLogger(TreeOperationExecutor.class);
    private final TreeOperation operation;
    private final TreeData data;
    private final HashMap<Integer, TreeData> treeDataMap;
    private final Database db;
    private final Consumer<UUID> next;

    public TreeOperationExecutor(TreeOperation operation, TreeData data, Consumer<UUID> next) {
        this.operation = operation;
        if (data != null) {
            this.data = data;
        } else {
            IItemInformation affected = operation.affectedItem();
            ScanLocation scan = (affected instanceof ScanLocation) ? (ScanLocation) affected : null;
            ItemRow item = affected.getItem();
            this.data = new TreeData(item, scan, new ArrayList<TreeData>(), null, null);
        }
        this.db = MainApplication.getDbInstance();
        this.treeDataMap = new HashMap<>();
        this.next = next;
        translateTreeData(this.data);
    }

    @Override
    public void run() {
        TreeData root;
        if (this.operation.affectedItem() == null) {
            logger.info("Processing tree-wide operation");
            root = fetchBaseItems();
        } else {
            logger.info("Processing operation affecting ID " + this.operation.affectedItem().getItem().id());
            root = fetchItemInfo(this.data);
        }
        if (root == null) {
            logger.error("Something went wrong - unable to conclude operation");
        } else {
            logger.info("Successfully concluded operation; updating overview");
            Platform.runLater(() -> { this.operation.callback().update(root, operation.uuid()); });
        }
        Platform.runLater(() -> this.next.accept(this.operation.uuid()));
    }

    // === Private Helper Methods === \\
    private TreeData fetchBaseItems() {
        logger.debug("Fetching base items");
        try {
            TreeData root = new TreeData(null, null, new ArrayList<>(), null, null);
            ArrayList<ScanLocation> baseItems = db.read(DatabaseSelect::getBaseItems).get();
            logger.debug("Found " + baseItems.size() + " base items");
            baseItems.forEach(item -> {
                root.children().add(this.format(item));
            });
            return root;
        } catch (ExecutionException e) {
            logger.error("Fetching base DB items was not possible:", e.getCause());
        } catch (InterruptedException e) {
            logger.error("Thread was interrupted while fetching base items:", e);
            Thread.currentThread().interrupt();
        }
        return null;
    }

    private TreeData fetchItemInfo(TreeData item) {
        logger.debug("Fetching info on item " + item.item().id());
        try {
            IItemInformation itemInfo = db.read(conn -> DatabaseSelect.getAllInfo(item.item().id(), conn)).get();
            return this.format(itemInfo);
        } catch (ExecutionException e) {
            logger.error("Fetching info on item " + item.item().id() + "failed:", e.getCause());
        } catch(InterruptedException e) {
            logger.error(("Thread was interrupted while fetching info on item " + item.item().id() + ":"), e);
            Thread.currentThread().interrupt();
        }
        return null;
    }

    private ArrayList<TreeData> fetchChildrenInfo(TreeData item) {
        logger.trace("Fetching child info for item " + item.item().id());
        try {
            ArrayList<TreeData> result = new ArrayList<>();
            ArrayList<IItemInformation> children = db.read(conn -> DatabaseSelect.getChildrenOf(item.item().id(), conn)).get();
            logger.trace("Found " + children.size() + " child items");
            children.forEach(i -> {
                TreeData newChild = this.format(i);
                if (newChild == null) {
                    logger.info("Something went wrong; unable to format child item " + i.getItem().id());
                }
                result.add(newChild);
            });
            return result;
        } catch (ExecutionException e) {
            logger.error("Fetching children of item " + item.item().id() + "failed:", e.getCause());
        } catch (InterruptedException e) {
            logger.error("Thread was interrupted while fetching children of item " + item.item().id() + ":", e);
            Thread.currentThread().interrupt();
        }
        return null;
    }

    private void translateTreeData(TreeData item) {
        if (item.item() != null) {
            this.treeDataMap.put(item.item().id(), item);
        }
        item.children().forEach(this::translateTreeData);
    }

    private TreeData format(IItemInformation itemInfo) {
        TreeData original = this.treeDataMap.get(itemInfo.getItem().id());
        ArrayList<TreeData> children;
        TreeChildrenStatus childrenStatus;
        TreeItemStatus itemStatus;
        ItemRow itemRow = itemInfo.getItem();
        ScanLocation scan = (itemInfo instanceof ScanLocation) ? (ScanLocation) itemInfo : null;
        if (original == null) {
            logger.trace("Item is newly discovered and was not previously loaded");
            children = new ArrayList<>();
            childrenStatus = (itemRow.hasChildren()) ? TreeChildrenStatus.NOT_LOADED : TreeChildrenStatus.LEAF;
            itemStatus = TreeItemStatus.READY;
        } else if (original.hasRelevantChildren()) {
            logger.trace("Item was previously loaded and required reload of its own children");
            children = fetchChildrenInfo(original);
            childrenStatus = TreeChildrenStatus.READY;
            itemStatus = original.itemStatus();
        } else {
            logger.trace("Item was previously loaded, but does not require children reload");
            children = new ArrayList<>();
            childrenStatus = (itemInfo.getItem().hasChildren()) ? TreeChildrenStatus.NOT_LOADED : original.childrenStatus();
            itemStatus = original.itemStatus();
        }
        logger.trace("Finished processing and formatting item " + itemInfo.getItem().id());
        if (children == null) {
            logger.warning("Something went wrong; child items could not be obtained");
            return null;
        }
        return new TreeData(itemRow, scan, children, itemStatus, childrenStatus);
    }
}
