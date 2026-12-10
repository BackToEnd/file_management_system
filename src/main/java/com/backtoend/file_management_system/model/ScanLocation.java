package com.backtoend.file_management_system.model;

import java.text.MessageFormat;
import java.time.Instant;

/// Record class storing scan location settings
/// @param item the item this scan location is attached to. Do not pass items with invalid
///             IDs as that could lead to problems later on.
/// @param scanDepth relevant for recursive searching; defaults to 1 for direct children only, each increment represents an additional generation
/// @param updateMode whether this scan location should automatically re-scan at app launch (not currently implemented)
/// @param scanSource how this scan location became a scan location (implementation currently flawed)
/// @param generation which generation this scan location is; defaults to 0 for parents. Implementation currently
///                   flawed since generations are not properly adapted if an item is added to another item's children
/// @param status status of this scan location
/// @author Rogue049
public record ScanLocation(
        ItemRow item, int scanDepth, IItemInformation.UpdateMode updateMode, IItemInformation.ScanSource scanSource,
        int generation, IItemInformation.ItemStatus status
) implements IItemInformation {

    /// Implemented interface method to retrieve the contained `ItemRow` instance.
    /// @return the contained `ItemRow` instance
    @Override
    public ItemRow getItem() {
        return item;
    }

    @Override
    public double size() { return this.item.size(); }

    public String display() {
        return MessageFormat.format(
                "",
                new Object[] {}
        );
    }
    // Because the interface demands it

    /// Implemented interface method to retrieve the date on which the contained `ItemRow`
    /// was last modified
    /// @return date of last modification of the contained `ItemRow`
    @Override
    public long lastModified() {
        return this.item.lastModified();
    }

    // Providing a way to add an item row to an existing scan location, somewhat

    /// Provides a way to add a new `ItemRow` to an existing scan location instance
    /// by returning a new scan location with all values identical to this one, except the contained `ItemRow`
    /// @param item the new `ItemRow`
    /// @return an identical `ScanLocation` but with the new `ItemRow`
    public ScanLocation mergeItemRow(ItemRow item) {
        return new ScanLocation(item, this.scanDepth, this.updateMode, this.scanSource, this.generation, this.status);
    }
}
