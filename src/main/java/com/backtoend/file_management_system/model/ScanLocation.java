package com.backtoend.file_management_system.model;

import java.text.MessageFormat;
import java.time.Instant;

public record ScanLocation(
        ItemRow item, int scanDepth, IItemInformation.UpdateMode updateMode, IItemInformation.ScanSource scanSource,
        int generation, IItemInformation.ItemStatus status
) implements IItemInformation {

    @Override
    public ItemRow getItem() {
        return item;
    }

    public String display() {
        return MessageFormat.format(
                "",
                new Object[] {}
        );
    }
    // Because the interface demands it
    @Override
    public long lastModified() {
        return this.item.lastModified();
    }

    // Providing a way to add an item row to an existing scan location, somewhat
    public ScanLocation mergeItemRow(ItemRow item) {
        return new ScanLocation(item, this.scanDepth, this.updateMode, this.scanSource, this.generation, this.status);
    }
}
