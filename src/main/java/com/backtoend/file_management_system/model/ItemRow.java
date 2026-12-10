package com.backtoend.file_management_system.model;

import java.text.MessageFormat;
import java.util.ArrayList;

/// Record class storing database output on scanned items.
/// @param id database ID; no two items have the same ID, meaning that any item can be identified through this ID
/// @param name the actual name of the file/folder
/// @param path formatted file/folder path
/// @param displayName a custom display name that can be set by the user
/// @param fileType what kind of file this is. Currently only supports "File" or "Folder".
/// @param lastModified when this file/folder was last modified. Use {@link #formatLastModified()} to display.
/// @param size file/folder size on disk
/// @param status what status this file/folder has
/// @param parentId nullable parent ID. When interacting with this class, please properly
///                 handle cases in which the parent ID is null.
/// @param hasChildren `true` if this folder has known DB children, otherwise `false`.
///                          This should **not** be used to determine whether an item is a file or a folder.
/// @author Rogue049
public record ItemRow(
        int id, String name, String path, String displayName, String fileType, long lastModified,
        double size, IItemInformation.ItemStatus status, Integer parentId, boolean hasChildren
) implements IItemInformation {
    // Constructor from ScannedItem
    /// Shortcut for creating an `ItemRow` from a `ScannedItem`, item ID, and parent ID.
    /// @param item scanned item
    /// @param id database ID, obtained after inserting the item
    /// @param parent database ID of the parent; can be `null`
    /// @return the resulting `ItemRow`
    public static ItemRow create(ScannedItem item, int id, Integer parent) {
        return new ItemRow(
                id, item.name(), item.path(), item.name(), item.fileType(), item.lastModified(),
                item.size(), ItemStatus.ACTIVE, parent, item.hasChildren()
        );
    }

    /// Implemented interface method to retrieve an `ItemRow`.
    /// @return this instance
    @Override
    public ItemRow getItem() {
        return this;
    }

    /// Implemented interface method to transform this instance
    /// into a formatted, readable String
    /// @return formatted, readable String representation of this instance
    @Override
    public String display() {
        return MessageFormat.format(
                "Item with ID [{0}] >> name: {1} | path: {2} | display name: {3} | file type: {4} | " +
                        "last modified: {5} | size on disk: {6} | status: {7} | parent ID: {8} | is parent: {9}",
                this.id, this.name, this.path, this.displayName, this.fileType, this.lastModified, this.size, this.status,
                this.parentId, this.hasChildren
        );
    }

    /// Unboxing the parent `Integer` into a regular `int`. If the parent ID
    /// is `null`, -1 will be returned instead.
    /// @return the unboxed parent ID
    public int unboxParentId() {
        return (this.parentId == null) ? -1 : this.parentId;
    }
}
