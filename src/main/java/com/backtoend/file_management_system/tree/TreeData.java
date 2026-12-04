package com.backtoend.file_management_system.tree;

import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/// Record class storing information on tree items.
/// @param item information on the item this instance represents
/// @param scanLocation the item's scan location settings, or `null`
/// @param children a list of all direct children
/// @param itemStatus the item's current item status
/// @param childrenStatus the item's current children status
/// @author Rogue049
public record TreeData(
        ItemRow item,
        ScanLocation scanLocation,
        ArrayList<TreeData> children,
        CustomTreeItem.TreeItemStatus itemStatus,
        CustomTreeItem.TreeChildrenStatus childrenStatus
) {
    /// Checks if this instance is either awaiting a lazy-load of its children, or already has loaded children
    /// @return `true` if either of the above is true, otherwise `false`
    public boolean hasRelevantChildren() {
        return !this.children.isEmpty() || this.childrenStatus == CustomTreeItem.TreeChildrenStatus.LOADING;
    }
}
