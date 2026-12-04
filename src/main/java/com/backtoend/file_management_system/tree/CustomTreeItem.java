package com.backtoend.file_management_system.tree;

import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.IItemInformation;
import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.model.ScannedItem;
import javafx.scene.control.TreeItem;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.HashSet;

/// Custom implementation of `TreeItem` to better match the requirements of this application.
/// @author Rogue049
public class CustomTreeItem extends TreeItem<ItemRow> {
    /// Logger instance
    private final AppLogger logger = AppLogger.getLogger(CustomTreeItem.class);
    /// Contained scan location instance
    private ScanLocation scanLocation;
    /// Children status; relevant for updating and lazy-loading
    private TreeChildrenStatus childrenStatus;
    /// Item status; relevant for updating
    private TreeItemStatus itemStatus;

    /// Enum defining all possible item states:
    /// - `PROCESSING`: a running operation affects this item; no additional
    /// operation affecting it can begin.
    /// - `PENDING`: this item has at least one operation pending in the queue.
    /// - `READY`: this item has no operations queued and is not currently being processed.
    /// @author Rogue049
    public enum TreeItemStatus {
        PROCESSING,
        PENDING,
        READY
    }
    /// Enum defining all possible parental states an item can have:
    /// - `LEAF`: this item has no children and is not eligible for lazy-loading.
    /// - `NOT_LOADED`: this item has children in the database, but they are not loaded yet.
    /// Children will be loaded as soon as the item is expanded.
    /// - `LOADING`: this item is expanded and its children currently being loaded from the database.
    /// - `READY`: this item has children, and all of its children have already been fetched.
    public enum TreeChildrenStatus {
        LEAF,
        NOT_LOADED,
        LOADING,
        READY
    }

    /// Default constructor. Creates a new `CustomTreeItem` instance with `null` value.
    public CustomTreeItem() {
        super();
    }

    /// Custom constructor. Can receive either a  {@link ScanLocation} or {@link ItemRow} as parameter,
    /// and will define its value, {@link #scanLocation}, {@link #itemStatus}, and {@link #childrenStatus} accordingly.
    /// @param item `ItemRow` or `ScanLocation`
    /// @throws AssertionError if an instance of {@link ScannedItem} is passed as argument
    public CustomTreeItem (IItemInformation item) {
        super(item.getItem());
        assert !(item instanceof ScannedItem) : "Cannot create tree item from scanned item";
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

    /// Scan location getter
    /// @return {@link #scanLocation}
    public ScanLocation getScanLocation() { return this.scanLocation; }

    /// Scan location setter
    /// @param scanLocation new scan location
    public void setScanLocation(ScanLocation scanLocation) {
        this.scanLocation = scanLocation;
    }

    /// Fetches item information based on contained value (`ItemRow`) and {@link #scanLocation}. If the latter is
    /// `null`, the former is returned.
    /// @return either `ItemRow` or `ScanLocation` contained within this item
    public IItemInformation getItemInfo() {
        return (this.scanLocation == null) ? this.getValue() : this.scanLocation;
    }
    // Child status

    /// Children status getter
    /// @return {@link #childrenStatus}
    public TreeChildrenStatus getChildrenStatus() { return this.childrenStatus; }

    /// Children status setter
    /// @param status new children status
    public void setChildrenStatus(TreeChildrenStatus status) { this.childrenStatus = status; }

    /// Checks whether this item has loaded children
    /// @return `true` if {@link #childrenStatus} is either `READY` or `LOADING`, otherwise `false`
    public boolean childrenLoaded() {
        return this.childrenStatus == TreeChildrenStatus.READY || this.childrenStatus == TreeChildrenStatus.LOADING;
    }
    // Item status

    /// Item status getter
    /// @return {@link #itemStatus}
    public TreeItemStatus getItemStatus() { return this.itemStatus; }

    /// Shortcut to check if this item is currently being processed
    /// @return `true` if {@link #itemStatus} is `PROCESSING`, otherwise `false`
    public boolean isBeingProcessed() { return this.itemStatus == TreeItemStatus.PROCESSING; }
    /// Shortcut to check if this item currently has an operation queued
    /// @return `true` if {@link #itemStatus} is `PENDING`, otherwise `false`
    public boolean isQueued() { return this.itemStatus == TreeItemStatus.PENDING; }
    /// Shortcut to check if this item is not being processed or has an operation queued
    /// @return `true` if {@link #itemStatus} is `READY`, otherwise `false`
    public boolean isReady() { return this.itemStatus == TreeItemStatus.READY; }

    /// Item status setter
    /// @param status new item status
    public void setItemStatus(TreeItemStatus status) { this.itemStatus = status; }
    /// Shortcut to set this item's {@link #itemStatus} to `PROCESSING`
    public void process() { setItemStatus(TreeItemStatus.PROCESSING); }
    /// Shortcut to set this item's {@link #itemStatus} to `PENDING`
    public void queue() { setItemStatus(TreeItemStatus.PENDING); }
    /// Shortcut to set this item's {@link #itemStatus} to `READY`
    public void ready() { setItemStatus(TreeItemStatus.READY); }

    /// Updates this item's value and {@link #scanLocation}, as well as {@link #itemStatus}.
    /// @param newItem the new item information
    /// @param newScan the new scan location settings, or `null`
    /// @param isPending `true` if this item still has an operation pending in the queue, otherwise `false`
    public void updateSelf(ItemRow newItem, ScanLocation newScan, boolean isPending) {
        super.setValue(newItem);
        this.scanLocation = newScan;
        this.itemStatus = (isPending) ? TreeItemStatus.PENDING : TreeItemStatus.READY;
    }

    /// Iterates over all direct children and collects each child's ID
    /// @return all children's IDs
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
