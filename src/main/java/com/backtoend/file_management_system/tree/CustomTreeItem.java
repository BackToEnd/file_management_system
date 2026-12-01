package com.backtoend.file_management_system.tree;

import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.IItemInformation;
import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;
import javafx.scene.control.TreeItem;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.HashSet;

public class CustomTreeItem extends TreeItem<ItemRow> {
    private final AppLogger logger = AppLogger.getLogger(CustomTreeItem.class);
    private ScanLocation scanLocation;
    private TreeChildrenStatus childrenStatus;
    private TreeItemStatus itemStatus;

    public enum TreeItemStatus {
        PROCESSING,
        PENDING,
        READY
    }
    public enum TreeChildrenStatus {
        LEAF,
        NOT_LOADED,
        LOADING,
        READY
    }
    public CustomTreeItem() {
        super();
    }
    public CustomTreeItem (IItemInformation item) {
        super(item.getItem());
        if (item instanceof ScanLocation) {
            this.scanLocation = (ScanLocation) item;
        } else {
            this.scanLocation = null;
        }
        // Determining status
        ItemRow itemRow = item.getItem();
        this.itemStatus = TreeItemStatus.READY;
        if (itemRow.hasChildren()) {
            this.childrenStatus = TreeChildrenStatus.NOT_LOADED;
            super.getChildren().add(new CustomTreeItem());
        }
    }

    // Getters, setters
    public ScanLocation getScanLocation() {
        return this.scanLocation;
    }
    public void setScanLocation(ScanLocation scanLocation) {
        this.scanLocation = scanLocation;
    }
    public IItemInformation getItemInfo() {
        return (this.scanLocation == null) ? this.getValue() : this.scanLocation;
    }
    // Child status
    public TreeChildrenStatus getChildrenStatus() { return this.childrenStatus; }
    public void setChildrenStatus(TreeChildrenStatus status) { this.childrenStatus = status; }
    public boolean reloadIncludesChildren() {
        return this.childrenStatus == TreeChildrenStatus.LOADING
                || this.childrenStatus == TreeChildrenStatus.READY;
    }
    public boolean childrenLoaded() {
        return this.childrenStatus == TreeChildrenStatus.READY || this.childrenStatus == TreeChildrenStatus.LOADING;
    }
    // Item status
    public TreeItemStatus getItemStatus() { return this.itemStatus; }
    public boolean isBeingProcessed() { return this.itemStatus == TreeItemStatus.PROCESSING; }
    public boolean isQueued() { return this.itemStatus == TreeItemStatus.PENDING; }
    public boolean isReady() { return this.itemStatus == TreeItemStatus.READY; }
    public void setItemStatus(TreeItemStatus status) { this.itemStatus = status; }
    public void process() { setItemStatus(TreeItemStatus.PROCESSING); }
    public void queue() { setItemStatus(TreeItemStatus.PENDING); }
    public void ready() { setItemStatus(TreeItemStatus.READY); }

    // FIXME: everything
    public void updateSelf(ItemRow newItem, ScanLocation newScan, boolean isPending) {
        super.setValue(newItem);
        this.scanLocation = newScan;
        this.itemStatus = (isPending) ? TreeItemStatus.PENDING : TreeItemStatus.READY;
        switch (this.childrenStatus) {
            case LEAF:
                logger.trace("Tree item is now LEAF");
                if (!super.getChildren().isEmpty()) {
                    throw new IllegalStateException(MessageFormat.format(
                            "Item with ID {0} has status LEAF, but {1} child items",
                            this.getValue().id(), super.getChildren().size()
                    ));
                }
                break;
            case NOT_LOADED:
                logger.trace("Tree item is now NOT_LOADED");
                if (!super.getChildren().isEmpty()) {
                    throw new IllegalStateException(MessageFormat.format(
                            "Item with ID {0} has status LEAF, but {1} child items",
                            this.getValue().id(), super.getChildren().size()
                    ));
                }
                super.getChildren().add(new CustomTreeItem());
                break;
            case LOADING:
                logger.trace("Tree item is now READY");
                this.childrenStatus = TreeChildrenStatus.READY;
                super.getChildren().clear();
                break;
        }
    }

    public HashSet<Integer> getChildrenIds() {
        HashSet<Integer> result = new HashSet<>();
        super.getChildren().forEach(child -> {
            if (child.getValue() != null) {
                result.add(child.getValue().id());
            }
        });
        return result;
    }
}
