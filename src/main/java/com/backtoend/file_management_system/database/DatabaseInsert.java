package com.backtoend.file_management_system.database;

import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.IItemInformation;
import com.backtoend.file_management_system.model.ItemRow;
import com.backtoend.file_management_system.model.ScanLocation;
import com.backtoend.file_management_system.model.ScannedItem;

import java.sql.*;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;

/// Database insert helper class. Provides methods for all sorts of `INSERT` operations.
/// @author Rogue049
public class DatabaseInsert {
    /// Logger instance
    private static final AppLogger logger = AppLogger.getLogger(DatabaseInsert.class);

    /// Inserts all scanned child items, using the provided parent ID as `parent_id`, and resolving known child items
    /// @param parentId the ID of the parent item
    /// @param children a list of all newly scanned children
    /// @param descendants String-Integer map of previously fetched descendants
    /// @param conn Database connection
    /// @throws SQLException if the SQL operation cannot conclude
    public static void insertChildrenOf(Integer parentId, ArrayList<ScannedItem> children, HashMap<String, Integer> descendants, Connection conn)
            throws SQLException {
        logger.info(MessageFormat.format(
                "Attempting to format {0} children of parent with ID {1}", children.size(), parentId
        ));
        for (ScannedItem child : children) {
            Integer existingId = descendants.get(child.path());
            if (existingId != null) {
                ItemRow childItem = ItemRow.create(child, existingId, parentId);
                updateItem(existingId, childItem, conn);
            } else {
                insertChildOf(parentId, child, conn);
            }
        }
        logger.info("Successfully inserted all children");
    }

    /// Inserts a single child item into the DB.
    /// @param parentId ID of the parent item. Can be `null` for base items
    /// @param child scanned information about the child to be inserted
    /// @param conn Database connection
    /// @return the database ID of the inserted child
    /// @throws SQLException if the SQL operation cannot conclude, the operation affects more or less than exactly 1 row, or
    /// returns no ID
    public static int insertChildOf(Integer parentId, ScannedItem child, Connection conn) throws SQLException {
        String query = """
        INSERT INTO item(
                         name, path, display_name, file_type, last_modified, size, status, parent
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?);
        """;
        try (PreparedStatement stmt = conn.prepareStatement(
                query, PreparedStatement.RETURN_GENERATED_KEYS
        )) {
            stmt.setString(1, child.name());
            stmt.setString(2, child.path());
            stmt.setString(3, child.name());
            stmt.setString(4, child.fileType());
            stmt.setLong(5, child.lastModified());
            stmt.setDouble(6, child.size());
            stmt.setString(7, IItemInformation.ItemStatus.ACTIVE.toString());
            stmt.setObject(8, parentId, Types.INTEGER);
            int affectedRows = stmt.executeUpdate();
            if (affectedRows != 1) {
                throw new SQLException(MessageFormat.format(
                        "Expected to insert one row, got {0} affected rows", affectedRows
                ));
            }
            ResultSet result = stmt.getGeneratedKeys();
            if (!result.next()) {
                throw new SQLException(
                        "Expected to receive ID of inserted item, but no ID was returned"
                );
            }
            int newId = result.getInt(1);
            if (result.wasNull()) {
                throw new SQLException(
                        "Expected to receive a valid database ID, but received NULL"
                );
            }
            return newId;
        }
    }

    /// Updates or creates database entries for scanned items. If the path of a child is contained within `dbDescendants`,
    /// the mapped ID will be used. Otherwise, if the path of a child is contained within `potentialDescendants`, *that* ID is used.
    /// If the path is not known, a new record is created.
    /// @param parentId ID of the parent item
    /// @param children a list of scanned children
    /// @param potentialDescendants String-Integer map of all DB records whose paths are descendants of the parent path
    /// @param dbDescendants String-Integer map of all DB records whose parent ID is `parentId`
    /// @param conn Database connection
    /// @throws SQLException if the SQL operation cannot conclude
    public static void updateItems(
            int parentId, ArrayList<ScannedItem> children, HashMap<String, Integer> potentialDescendants, HashMap<String, Integer> dbDescendants,
            Connection conn
            ) throws SQLException {
        HashSet<String> seen = new HashSet<>();
        for (ScannedItem item : children) {
            String path = item.path();
            seen.add(path);
            Integer dbId = dbDescendants.get(path);
            Integer potentialId = potentialDescendants.get(path);
            if (dbId != null) {
                updateItem(ItemRow.create(item, dbId, parentId), conn);
            } else if (potentialId != null) {
                updateItem(ItemRow.create(item, potentialId, parentId), conn);
            } else {
                insertChildOf(parentId, item, conn);
            }
        }
        for (var entry : dbDescendants.entrySet()) {
            if (!seen.contains(entry.getKey())) {
                markDisabled(entry.getValue(), conn);
            }
        }
    }

    /// Updates a known item record with newly scanned information
    /// @param id the ID of the item to update
    /// @param item all new information on the item - this includes a parent ID, but does not have to include a valid item ID
    /// @param conn Database connection
    /// @throws SQLException if the SQL operation cannot conclude, or the operation affected more or less
    /// than exactly one row
    public static void updateItem(int id, ItemRow item, Connection conn) throws SQLException {
        String query = """
                UPDATE item
                SET name = ?,
                    path = ?,
                    display_name = ?,
                    file_type = ?,
                    last_modified = ?,
                    size = ?,
                    status = ?,
                    parent = ?
                WHERE id = ?;
                """;
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            stmt.setString(1, item.name());
            stmt.setString(2, item.path());
            stmt.setString(3, item.displayName());
            stmt.setString(4, item.fileType());
            stmt.setLong(5, item.lastModified());
            stmt.setDouble(6, item.size());
            stmt.setString(7, item.status().toString());
            stmt.setObject(8, item.parentId(), Types.INTEGER);
            stmt.setInt(9, id);
            int rowsAffected = stmt.executeUpdate();
            if (rowsAffected != 1) {
                throw new SQLException(
                        "Inserted one item, expected one affected row, got: " + rowsAffected
                );
            }
        }
    }

    /// Updates a known item record with newly scanned information
    /// @param item all new information on the item - this includes a parent ID, and also has to include a valid item ID.
    ///             When updating an item *without* a valid ID, use {@link #updateItem(int, ItemRow, Connection)} instead.
    /// @param conn Database connection
    /// @throws SQLException if the SQL operation cannot conclude
    public static void updateItem(ItemRow item, Connection conn) throws SQLException {
        updateItem(item.id(), item, conn);
    }

    /// Sets the item status of the item with the given ID to `DISABLED`, essentially marking it for deletion.\
    /// Disabled items are not shown in overviews unless explicitly enabled in filter options.
    /// @param id ID of the item that should be disabled
    /// @param conn Database connection
    /// @throws SQLException if the SQL operation cannot conclude, or the operation affects more or less than
    /// exactly one row
    public static void markDisabled(int id, Connection conn) throws SQLException {
        String query = """
                UPDATE item
                SET status = ?
                WHERE id = ?;
                """;
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            stmt.setString(1, IItemInformation.ItemStatus.DISABLED.toString());
            stmt.setInt(2, id);
            int rowsAffected = stmt.executeUpdate();
            if (rowsAffected != 1) {
                throw new SQLException(
                        "Updated status of one item, expected one affected row, got " + rowsAffected
                );
            }
        }
    }

    // TODO: This method does not update scan locations if their item has changed ID;
    //  items changing DB IDs should never be possible anyways
    /// Updates the information about an item's scan location.\
    /// Note that scan locations use their item's ID as identifier (primary key). It is not,
    /// and will never be possible to change the item ID of a scan location.\
    /// If, under any circumstances, this is desired, the "relocated" scan location must be deleted from
    /// the `scan_location` table, and a new one must be inserted with the new ID.\
    /// There really isn't a single situation in which this would ever happen though, because items
    /// *can* be reattached to a new parent. If it is genuinely necessary to attach an existing scan location
    /// to a different item, instead replace the item you wish to attach the scan location to with the item
    /// already attached to the scan location. Messing with PKs in any way is never a good idea or safe practice.
    /// @param item the item's new scan location settings
    /// @param conn Database connection
    /// @throws SQLException if the SQL operation cannot conclude, or the operation affects more or less than
    /// exactly one row
    public static void updateScanLocation(ScanLocation item, Connection conn) throws SQLException {
        String query = """
                UPDATE scan_location
                SET scan_depth = ?,
                    update_mode = ?,
                    scan_source = ?,
                    generation = ?,
                    status = ?
                WHERE item_id = ?
                """;
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            stmt.setInt(1, item.scanDepth());
            stmt.setString(2, item.updateMode().toString());
            stmt.setString(3, item.scanSource().toString());
            stmt.setInt(4, item.generation());
            stmt.setString(5, item.status().toString());
            stmt.setInt(6, item.item().id());
            int rowsAffected = stmt.executeUpdate();
            if (rowsAffected != 1) {
                throw new SQLException(
                        "Updated one row, expected one affected row, got: " + rowsAffected
                );
            }
            updateItem(item.item(), conn);
        }
    }

    /// Creates a new scan location for an existing item that previously was not a scan location.
    /// @param itemId ID of the target item
    /// @param scanLocation the item's scan location settings
    /// @param conn Database connection
    /// @throws SQLException if the SQL operation cannot conclude, or the operation affects more or less than
    /// exactly one row
    public static void createScanLocation(int itemId, ScanLocation scanLocation, Connection conn) throws SQLException {
        String query = """
                INSERT INTO scan_location (
                                           item_id, scan_depth, update_mode, scan_source, generation,status
                ) VALUES (?, ?, ?, ?, ?, ?);
                """;
        try (PreparedStatement stmt = conn.prepareStatement(query)) {
            stmt.setInt(1, itemId);
            stmt.setInt(2, scanLocation.scanDepth());
            stmt.setString(3, scanLocation.updateMode().toString());
            stmt.setString(4, scanLocation.scanSource().toString());
            stmt.setInt(5, scanLocation.generation());
            stmt.setString(6, scanLocation.status().toString());
            int rowsAffected = stmt.executeUpdate();
            if (rowsAffected != 1) {
                throw new SQLException(
                        "Expected to insert one scan location, expected one affected row, got: " + rowsAffected
                );
            }
        }
    }
}
