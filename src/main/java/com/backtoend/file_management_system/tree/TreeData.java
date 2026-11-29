package com.backtoend.file_management_system.tree;

import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

public record TreeData(
        ItemRow item,
        ScanLocation scanLocation,
        ArrayList<TreeData> children,
        CustomTreeItem.TreeItemStatus itemStatus,
        CustomTreeItem.TreeChildrenStatus childrenStatus
) {
    public HashSet<Integer> loadChildrenOf() {
        HashSet<Integer> result = new HashSet<>();
        this.children.forEach(child -> {
            if (child.hasRelevantChildren()) {
                result.add(child.item().id());
                if (!child.children().isEmpty()) {
                    result.addAll(child.loadChildrenOf());
                }
            }
        });
        return result;
    }
    public boolean hasRelevantChildren() {
        return !this.children.isEmpty() || this.childrenStatus == CustomTreeItem.TreeChildrenStatus.LOADING;
    }
}
