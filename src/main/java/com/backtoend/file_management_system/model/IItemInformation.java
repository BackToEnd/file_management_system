package com.backtoend.file_management_system.model;

import java.time.Instant;
import java.util.ArrayList;

/// Interface unifying different model classes and providing universal methods to all of them.
/// @author  Rogue049
/// @see ItemRow
/// @see ScanLocation
/// @see ScannedItem
public interface IItemInformation {
    /// Abstract method to display an instance of a class extending `IItemInformation` as a readable String
    /// @return readable String
    String display();

    /// Abstract method to retrieve the date on which a file or directory was last modified
    /// @return the date on which a scanned or retrieved file/directory was last edited
    long lastModified();

    /// Abstract method to retrieve an `ItemRow` instance
    /// @return `ItemRow` instance
    ItemRow getItem();

    /// Abstract method to retrieve the size of a file
    /// @return file size
    double size();

    /// Default implementation.\
    /// Retrieves the last modified date via {@link #lastModified()} and transforms it into
    /// an `Instant`.
    /// @return properly formated last-modified date
    default Instant formatLastModified() {
        return Instant.ofEpochMilli(lastModified());
    }

    /// Default implementation.\
    /// Retrieves the size via {@link #size()} and transforms it into
    /// readable values by dividing by 1000 repeatedly and appending the correct unit.
    /// Units include KB, MB, and GB
    /// @return the formatted size
    default String formatSize() {
        double kByte = size() / 1000;
        String result;
        if (kByte >= 1000) {
            double mByte = kByte / 1000;
            if (mByte >= 1000) {
                double gByte = mByte / 1000;
                result = gByte + " GB";
            } else {
                result = mByte + " MB";
            }
        } else {
            result = kByte + " KB";
        }
        return result;
    }

    /// Record for tracking recursive relationships of `IItemInformation` instances
    /// @param parentItem a parent item
    /// @param children all associated children
    record RecursiveItemInformation(
            IItemInformation parentItem, ArrayList<IItemInformation> children
    ) implements IItemInformation {
        @Override
        public String display() {
            return parentItem.display() + " | Children: " + children.size();
        }

        @Override
        public long lastModified() {
            return parentItem.getItem().lastModified();
        }

        @Override
        public ItemRow getItem() {
            return this.parentItem.getItem();
        }

        @Override
        public double size() { return this.parentItem.size(); }
    }

    /// Enum defining all possible states an item can have:
    /// - `ACTIVE`: this item still exists on the user's disk and should show up in searches and filtered results.
    /// - `DISABLED`: this item is either no longer found on the user's disk, or marked for deletion.
    /// It does not show up in searches and filtered results.
    /// - `NOT_FOUND`: during the last scan, this item was not found, and is now pending manual review.
    /// - `DIRTY`: currently unused
    /// @author Rogue049
    enum ItemStatus {
        ACTIVE,
        DISABLED,
        NOT_FOUND,
        DIRTY
    }

    /// Disclaimer: automatic re-scanning is not currently supported.
    /// Enum defining all possible update modes a scan location can have:
    /// - `AUTOMATIC`: this scan location should be re-scanned each time this app is started
    /// - `MANUAL`: this scan location is not automatically re-scanned
    /// @author Rogue049
    enum UpdateMode {
        AUTOMATIC,
        MANUAL
    }

    /// Disclaimer: this enum is not currently properly implemented.
    /// Enum defining all possible ways a scan location could be discovered:
    /// - `USER_INPUT`: the user selected this path through a scan-import process.
    /// - `RECURSIVE`: this scan location was discovered through a recursive scan.
    /// - `USER_UPDATE`: this scan location previously existed as an item,
    /// and was transformed into a scan location later.
    /// @author Rogue049
    enum ScanSource {
        USER_INPUT,
        RECURSIVE,
        USER_UPDATE
    }
}
