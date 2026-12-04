package com.backtoend.file_management_system.model;

import java.time.Instant;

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

    /// Default implementation.\
    /// Retrieves the last modified date via {@link #lastModified()} and transforms it into
    /// an `Instant`.
    /// @return properly formated last-modified date
    default Instant formatLastModified() {
        return Instant.ofEpochMilli(lastModified());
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
