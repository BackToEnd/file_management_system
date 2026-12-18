package com.backtoend.file_management_system.database;

import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.IItemInformation;
import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.model.ScannedItem;
import com.backtoend.file_management_system.service.DirectoryHandler;

import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;

/// Database select helper class. Provides methods for retrieving information from the database.
/// @author Rogue049
public class DatabaseSelect {
    /// Logger instance
    private static final AppLogger logger = AppLogger.getLogger(DatabaseSelect.class);

    /// Retrieves the ID of the ID with the given path
    /// @param path directory path to look for in the database
    /// @param conn database connection
    /// @return the ID of the item with the provided path, or -1 if the path was not found
    /// @throws SQLException if the SQL operation fails, or the path is found in the database but
    /// has a NULL-value ID
    public static int getItemId(String path, Connection conn) throws SQLException {
        int id = -1;
        String query = """
                SELECT id FROM item
                WHERE path = ?;
                """;
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            stmt.setString(1, path);
            ResultSet result = stmt.executeQuery();
            if (result.next()) {
                id = result.getInt("id");
                if (result.wasNull()) {
                    throw new SQLException(
                            "Attempting to retrieve ID of item " + path + " returned a null-value ID"
                    );
                }
            }
            return id;
        }
    }

    /// Checks if a provided item ID is also known as a scan location
    /// @param itemId database ID of the item to check
    /// @param conn database connection
    /// @return `true` if the item's ID is also known as a scan location, otherwise `false`
    /// @throws SQLException if the SQL operation fails
    public static boolean isScanLocation(int itemId, Connection conn) throws SQLException {
        String query = """
                SELECT item_id FROM scan_location
                WHERE item_id = ?;
                """;
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            stmt.setInt(1, itemId);
            ResultSet result = stmt.executeQuery();
            return result.next();
        }
    }

    /// Collects all items whose parent ID matches the provided parent ID
    /// @param parentId database ID of the parent item
    /// @param conn database connection
    /// @return a list of all found child items, where regular items are {@link ItemRow}s and known
    /// scan locations are {@link ScanLocation}s
    /// @throws SQLException if the SQL operation fails
    public static ArrayList<IItemInformation> getChildrenOf(int parentId, Connection conn) throws SQLException {
        String query = """
                SELECT *, CASE
                WHEN id IN (
                SELECT DISTINCT parent
                FROM item
                ) THEN 1
                ELSE 0
                END AS has_children
                FROM item
                WHERE parent = ?;
                """;
        ArrayList<IItemInformation> list = new ArrayList<>();
        logger.debug("Fetching children of item with ID: " + parentId);
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            stmt.setInt(1, parentId);
            ResultSet result = stmt.executeQuery();
            while (result.next()) {
                ItemRow item = getItemRow(result);
                ScanLocation scan = getScanLocationOf(item, conn);
                list.add((scan != null) ? scan : item);
            }
            return list;
        }
    }

    /// Fetches a list of items to be appended to the root of {@link com.backtoend.file_management_system.controller.OverviewController}'s
    /// tree table view
    /// @param conn database connection
    /// @return a list of all scan locations with NULL-value parent IDs
    /// @throws SQLException if the SQL operation fails
    public static ArrayList<ScanLocation> getBaseItems(Connection conn) throws SQLException {
        String query = """
                SELECT *, CASE
                WHEN id IN (
                    SELECT DISTINCT parent
                    FROM item
                ) THEN 1
                ELSE 0
                END AS has_children
                FROM item
                INNER JOIN scan_location ON item.id = scan_location.item_id
                WHERE item.parent IS NULL;
                """;
        ArrayList<ScanLocation> list = new ArrayList<>();
        try (Statement stmt = conn.createStatement();
        ResultSet result = stmt.executeQuery(query)) {
            logger.debug("Result set obtained");
            while (result.next()) {
                ItemRow item = getItemRow(result);
                logger.trace("Obtained info: " + item.display());
                list.add(getScanLocation(item, result));
            }
            return list;
        }
    }

    /// Fetches information of a provided `ItemRow`'s scan location
    /// @param item the item whose scan location to fetch
    /// @param conn database connection
    /// @return a `ScanLocation` containing all information on the item's scan location, or `null` if the
    /// item is not a known scan location
    /// @throws SQLException if the SQL operation fails
    public static ScanLocation getScanLocationOf(ItemRow item, Connection conn) throws SQLException {
        String query = """
                SELECT * FROM scan_location
                WHERE item_id = ?;
                """;
        logger.debug("Fetching scan location of: " + item.display());
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            stmt.setInt(1, item.id());
            ResultSet result = stmt.executeQuery();
            logger.debug("Result set obtained");
            if (result.next()) {
                return getScanLocation(item, result);
            }
            return null;
        }
    }

    /// Fetches ID and parent ID of the provided scanned item and transforms the scanned item\
    /// Note that this method retains all information stored within `item` and only applies
    /// database ID and parent ID from the database output to the returned `ItemRow`. If the item is
    /// already known to the database, its entry may be outdated; `item` is assumed to contain newer information.
    /// into an `ItemRow`
    /// @param item information of a newly scanned item
    /// @param conn database connection
    /// @return an `ItemRow` of information provided by `item` and database output, or `null` if the
    /// item is not known.
    /// @throws SQLException if the SQL operation fails
    public static ItemRow getInfo(ScannedItem item, Connection conn) throws SQLException {
        String query = """
                SELECT id, parent FROM item
                WHERE path = ?;
                """;
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            stmt.setString(1, item.path());
            ResultSet result = stmt.executeQuery();
            if (result.next()) {
                int id = result.getInt("id");
                Integer parent = result.getInt("parent");
                if (result.wasNull()) {
                    parent = null;
                }
                return ItemRow.create(item, id, parent);
            }
            return null;
        }
    }

    /// Retrieves all information on a database item ID.\
    /// Note that passing this method an invalid item ID may result in unforeseeable
    /// {@link NullPointerException}s or `SQLException`s.
    /// @param id database ID of the item to fetch
    /// @param conn database connection
    /// @return `ItemRow` of the provided item ID, or `ScanLocation` if the item is also
    /// a scan location
    /// @throws SQLException if the SQL operation fails
    public static IItemInformation getAllInfo(int id, Connection conn) throws SQLException {
        String itemRowQuery = """
                SELECT *, CASE
                WHEN id IN (
                    SELECT DISTINCT parent
                    FROM item
                ) THEN 1
                ELSE 0
                END AS has_children
                FROM item
                WHERE id = ?;
                """;
        try (PreparedStatement stmt = conn.prepareStatement(itemRowQuery)) {
            stmt.setInt(1, id);
            ResultSet result = stmt.executeQuery();
            ItemRow itemRow = getItemRow(result);
            ScanLocation scanLocation = getScanLocationOf(itemRow, conn);
            return (scanLocation != null) ? scanLocation : itemRow;
        }
    }

    /// Fetches all items from the DB whose paths may be descendants of the provided parent path
    /// by first formatting the path using {@link DirectoryHandler#escapePath(String)} and appending
    /// a '%', SQL's pattern for matching an undefined number of symbols in its place.\
    /// Providing the parent path of 'C:\Users\YourName\Documents\' will cause the following items
    /// to be included in the database fetch:
    /// - 'C:\Users\YourName\Documents\PersonalNotes.txt'
    /// - 'C:\Users\YourName\Documents\SubFolder'
    /// - 'C:\Users\YourName\Documents\SubFolder\ProjectNotes.txt'
    /// The fetch returns all recursive children of the provided path, including grandchildren and higher generations.
    /// Treat the output of this method accordingly and match exact paths of child items to avoid confusing
    /// recursive children of `parentPath` with direct children.
    /// @param parentPath path whose potential children to fetch
    /// @param conn database connection
    /// @return a `HashMap` of paths and their database IDs. IDs are used as values and paths as keys due to aforementioned behavior
    /// of including higher-generation recursive children in the output; this mapping allows retrieving database IDs
    /// of known child paths without having to iterate over or stream the `HashMap` excessively.
    /// @throws SQLException if the SQL operation fails
    public static HashMap<String, Integer> reverseEngineerChildrenOf(String parentPath, Connection conn) throws SQLException {
        String query = """
                SELECT id, path
                FROM item
                WHERE path LIKE ?;
                """;
        String escapedPath = DirectoryHandler.escapePath(parentPath) + "\\%";
        logger.debug("Reverse-engineering parents with path: " + escapedPath);
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            HashMap<String, Integer> pathToId = new HashMap<>();
            stmt.setString(1, escapedPath);
            ResultSet result = stmt.executeQuery();
            while(result.next()) {
                pathToId.put(result.getString("path"), result.getInt("id"));
            }
            logger.debug("Found: " + pathToId);
            return pathToId;
        }
    }

    /// Fetches all database children of the provided parent ID
    /// @param parentId database ID of the item whose children to fetch
    /// @param conn database connection
    /// @return a `HashMap` of paths and their database IDs. IDs are used as values and paths as keys to allow
    /// retrieving database IDs of specific paths as needed, without having to iterate over or stream the
    /// `HashMap` excessively.
    /// @throws SQLException If the SQL operation fails
    public static HashMap<String, Integer> getDescendantInfo(int parentId, Connection conn) throws  SQLException {
        String query = """
                SELECT id, path
                FROM item
                WHERE parent = ?;
                """;
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            HashMap<String, Integer> pathToId = new HashMap<>();
            stmt.setInt(1, parentId);
            ResultSet result = stmt.executeQuery();
            while (result.next()) {
                pathToId.put(result.getString("path"), result.getInt("id"));
            }
            return pathToId;
        }
    }

    // === Helper Methods === \\

    /// Helper method to transform a `ResultSet` into an `ItemRow` to reduce clutter and duplicate code.\
    /// Note that passing this method an empty result set may result in unforeseen `NullPointerException`s
    /// or `SQLException`s.
    /// @param result the `ResultSet` returned by an executed statement
    /// @return the `ItemRow` obtained from `result`
    /// @throws SQLException if any value relevant to `ItemRow`s cannot be retrieved from `result`
    private static ItemRow getItemRow(ResultSet result) throws SQLException {
        int id = result.getInt("id");
        String name = result.getString("name");
        String path = result.getString("path");
        String displayName = result.getString("display_name");
        String fileType = result.getString("file_type");
        long lastModified = result.getLong("last_modified");
        double size = result.getDouble("size");
        IItemInformation.ItemStatus status = IItemInformation.ItemStatus.valueOf(result.getString("status"));
        Integer parent = result.getInt("parent");
        if (result.wasNull()) {
            parent = null;
        }
        boolean hasChildren = result.getBoolean("has_children");
        return new ItemRow(
                id, name, path, displayName, fileType, lastModified, size, status, parent, hasChildren
        );
    }

    /// Helper method to transform a `ResultSet` into a `ScanLocation` containing the provided `ItemRow`.\
    /// Note that passing this method an empty result set may result in unforeseen `NullPointerException`s
    /// or `SQLException`s.
    /// @param item the `ItemRow` that should be contained in the resulting scan location
    /// @param result the `ResultSet` returned by an executed statement
    /// @return the `ScanLocation` obtained from `item` and `result`
    /// @throws SQLException if any value relevant to `ScanLocation`s cannot be retrieved from `result`
    private static ScanLocation getScanLocation(ItemRow item, ResultSet result) throws SQLException {
        int scanDepth = result.getInt("scan_depth");
        IItemInformation.UpdateMode updateMode = IItemInformation.UpdateMode.valueOf(result.getString("update_mode"));
        IItemInformation.ScanSource scanSource = IItemInformation.ScanSource.valueOf(result.getString("scan_source"));
        int generation = result.getInt("generation");
        IItemInformation.ItemStatus status = IItemInformation.ItemStatus.valueOf(result.getString("status"));
        return new ScanLocation(item, scanDepth, updateMode, scanSource, generation, status);
    }
}
