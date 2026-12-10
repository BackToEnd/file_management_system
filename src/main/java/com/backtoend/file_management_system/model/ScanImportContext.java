package com.backtoend.file_management_system.model;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.UUID;

/// Modal class keeping track of scan-import data.
/// This is not a record class because contained information is updated occasionally.
/// @author Rogue049
public class ScanImportContext {
    private final UUID id;
    private final String path;
    private final ScanLocation settings;
    private final IItemInformation parentItem;
    private final ArrayList<IItemInformation> children;
    private final ImportMode mode;
    private final Throwable encounteredError = null;
    private final String errorKey = null;

    /// Enum tracking all possible import modes:
    /// - `NEW`: this directory is not yet known to the DB
    /// - `TRANSFORM`: this directory is known as an item, but not as a scan location
    /// - `RESCAN`: this directory is already a known scan location
    /// @author Rogue049
    enum ImportMode {
        NEW,
        TRANSFORM,
        RESCAN
    }

    public ScanImportContext(UUID id, String path) {
        this.id = id;
        this.path = path;
        this.settings = null;
        this.parentItem = null;
        this.children = new ArrayList<>();
        this.mode = ImportMode.NEW;
    }
}
