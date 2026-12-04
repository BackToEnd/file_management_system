package com.backtoend.file_management_system.service;

import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.ScannedItem;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;

/// Directory handler helper class. Responsible for file interactions, not file operations.
/// Provides methods related to directory parsing and path normalization/comparison.
public class DirectoryHandler {
    /// Logger instance
    private static final AppLogger logger = AppLogger.getLogger(DirectoryHandler.class);
    /// Last directory chosen by the user. Initialized as the user's home directory.
    private String lastDir;

    /// Constructor. Initializes {@link #lastDir} as `System.getProperty("user.home");`.
    public DirectoryHandler() {
        this.lastDir = System.getProperty("user.home");
    }

    // Getters, Setters

    /// Last directory getter
    /// @return {@link #lastDir}
    public String getLastDir() {
        return this.lastDir;
    }

    /// Last directory setter
    /// @param lastDir last selected directory
    public void setLastDir(String lastDir) {
        this.lastDir = lastDir;
    }

    // === Utility Methods === \\

    /// Normalizes the path of a file to ensure universal file path structures everywhere.
    /// @param path a file with a path
    /// @return String normalization of the file path
    public static String normalizePath(File path) {
        return path.toPath()
                .toAbsolutePath()
                .normalize()
                .toString();
    }

    /// Normalizes the path of a file and transforms it into lower case based on root locale.
    /// @param path a file with a path
    /// @return String normalization of the file path, ready for comparison between file paths
    public static String toComparison(File path) {
        return normalizePath(path).toLowerCase(Locale.ROOT);
    }

    /// Prepares the given path to be used in an SQL query. Escapes `%` into `\%` and `_` into `\_`.
    /// Does not append or prefix %-symbols.
    /// @param path the path to be escaped
    /// @return the escaped path
    public static String escapePath(String path) {
        return path
//                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    /// Parses the content of the given directory and retrieves all child items
    /// @param path a directory path to parse
    /// @return a list of all identified child items
    /// @throws IOException if the file operation cannot conclude
    public ArrayList<ScannedItem> parseDirectory(String path) throws IOException {
        logger.info("Parsing directory: " + path);
        ArrayList<ScannedItem> items = new ArrayList<>();
        Path absolutePath = Path.of(path);
        try (DirectoryStream<Path> children = Files.newDirectoryStream(absolutePath)) {
            for (Path item : children) {
                File f = item.toFile();
                String filePath = normalizePath(f);
                String fileType = (isDir(filePath)) ? "Folder" : "File";
                long lastModified = f.lastModified();
                long size = f.length();
                items.add(new ScannedItem(
                        f.getAbsoluteFile().getName(), filePath, fileType, lastModified, size, false
                ));
            }
        }
        return items;
    }

    /// Retrieves information on the parent path of a scan-import
    /// @param path parent path
    /// @return information on the scanned parent
    public ScannedItem parseParent(String path) {
        logger.info("Getting info on parent path: " + path);
        File f = new File(path);
        String fileType = (isDir(path)) ? "Folder" : "File";
        long lastModified = f.lastModified();
        long size = f.length();
        String[] content = f.list();
        String normalizedPath = normalizePath(f);
        String name = normalizedPath.substring(normalizedPath.lastIndexOf('\\') + 1);
        boolean isParent = (content != null && content.length > 0);
        return new ScannedItem(
                name, normalizedPath, fileType, lastModified, size, isParent
        );
    }

    // === Private Helper Methods === \\

    /// Checks whether the provided path is a directory or a file
    /// @param path path
    /// @return `true` if the path points to a directory, otherwise `false`
    private boolean isDir(String path) {
        File f = new File(path);
        return f.isDirectory();
    }
}
