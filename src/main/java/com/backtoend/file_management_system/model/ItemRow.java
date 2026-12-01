package com.backtoend.file_management_system.model;

import java.text.MessageFormat;

public record ItemRow(
        int id, String name, String path, String displayName, String fileType, long lastModified,
        double size, IItemInformation.ItemStatus status, Integer parentId, boolean hasChildren
) implements IItemInformation {
    // Constructor from ScannedItem
    public static ItemRow create(ScannedItem item, int id, Integer parent) {
        return new ItemRow(
                id, item.name(), item.path(), item.name(), item.fileType(), item.lastModified(),
                item.size(), ItemStatus.ACTIVE, parent, item.hasChildren()
        );
    }

    @Override
    public ItemRow getItem() {
        return this;
    }

    @Override
    public String display() {
        return MessageFormat.format(
                "Item with ID [{0}] >> name: {1} | path: {2} | display name: {3} | file type: {4} | " +
                        "last modified: {5} | size on disk: {6} | status: {7} | parent ID: {8} | is parent: {9}",
                this.id, this.name, this.path, this.displayName, this.fileType, this.lastModified, this.size, this.status,
                this.parentId, this.hasChildren
        );
    }

    public int unboxParentId() {
        return (this.parentId == null) ? -1 : this.parentId;
    }
}
