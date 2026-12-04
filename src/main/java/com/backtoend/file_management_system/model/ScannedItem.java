package com.backtoend.file_management_system.model;

import java.text.MessageFormat;
import java.time.Instant;

/// Record class storing information on newly scanned directories and child items.
/// @param name the actual name of the file/folder
/// @param path formatted file/folder path
/// @param fileType what kind of file this is. Currently only supports "File" or "Folder".
/// @param lastModified when this file/folder was last modified. Use {@link #formatLastModified()} to display.
/// @param size file/folder size on disk
/// @param hasChildren `true` if this folder contains children scanned while this item was obtained,
///                          otherwise `false`. This should **not** be used to determine whether an item
///                          is a file or a folder.
/// @author Rogue049
public record ScannedItem(
    String name, String path, String fileType, long lastModified, double size, boolean hasChildren
) implements IItemInformation {
    /// Implemented interface method to retrieve an `ItemRow`.
    /// @return `null` - a `ScannedItem` does not contain an `ItemRow`.
    @Override
    public ItemRow getItem() {
        return null;
    }

    /// Implemented interface method to transform this instance
    /// into a formatted, readable String
    /// @return formatted, readable String representation of this instance
    @Override
    public String display() {
        return MessageFormat.format(
                "Scanned item [{0}] >> path: {1} | file type: {2} | last modified at: {3} | size on disk: {4} | has children: {5}",
                new Object[] { this.name, this.path, this.fileType, formatLastModified(), this.size, (this.hasChildren) ? "yes": "no" }
        );
    }
}
