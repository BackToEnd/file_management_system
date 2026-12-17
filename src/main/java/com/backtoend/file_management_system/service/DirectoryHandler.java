package com.backtoend.file_management_system.service;

import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.model.ScannedItem;
import com.backtoend.file_management_system.util.IRequiresShutdown;
import javafx.application.Platform;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.*;

/// Directory handler helper class. Responsible for file interactions, not file operations.
/// Provides methods related to directory parsing and path normalization/comparison.
public class DirectoryHandler implements IRequiresShutdown {
    /// Logger instance
    private static final AppLogger logger = AppLogger.getLogger(DirectoryHandler.class);
    /// Last directory chosen by the user. Initialized as the user's home directory.
    private String lastDir;
    /// Directory browsing executor service
    private final ExecutorService pool;
    /// Availability status of this class
    private AvailabilityStatus availability;
    /// Keeps track of when this service has shut down. Will be completed as soon
    /// as all executors have been shut down.
    private final CompletableFuture<Void> shutdownComplete = new CompletableFuture<>();
    /// How long to wait before the shutdown of an executor service is deemed
    /// failed and throw
    private final int maxShutDownTime;
    private boolean isShuttingDown;

    /// Constructor. Initialize {@link #lastDir} as `System.getProperty("user.home");` and defines
    /// {@link #pool} as a new fixed thread pool with `threadCount` threads.
    public DirectoryHandler(int threadCount, int shutdownTimeout) {
        this.lastDir = System.getProperty("user.home");
        ThreadFactory factory = Thread.ofPlatform().name("directory_parser_", 1).factory();
        this.pool = Executors.newFixedThreadPool(threadCount, factory);
        this.availability = AvailabilityStatus.AVAILABLE;
        this.maxShutDownTime = shutdownTimeout;
        markTerminated();
    }

    // region Getters, Setters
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
    // endregion

    // region Interface Implementation
    @Override
    public void setStatus(AvailabilityStatus status) {
        this.availability = status;
    }

    @Override
    public CompletableFuture<Void> getShutdownFuture() { return this.shutdownComplete; }

    @Override
    public void initiateShutdown() {
        logger.info("Directory handler shutdown requested");
        this.pool.shutdown();
        this.availability = AvailabilityStatus.SHUTTING_DOWN;
    }

    @Override
    public boolean timedAwaitTermination() throws InterruptedException {
        boolean poolTerminated = this.pool.awaitTermination(this.maxShutDownTime, TimeUnit.SECONDS);
        logger.info("Directory executor: " + ((poolTerminated) ? "terminated" : "running"));
        if (poolTerminated) {
            this.shutdownComplete.complete(null);
        }
        return poolTerminated;
    }

    @Override
    public void unlimitedAwaitTermination(ExecutorService executor) {
        CompletableFuture<Void> terminated = CompletableFuture.supplyAsync(() -> {
            try {
                awaitExecutorTermination(pool);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CompletionException(e);
            }
            return null;
        }, executor);
        terminated.whenCompleteAsync((result, error) -> {
            if (error == null) {
                shutdownComplete.complete(null);
            }
        }, Platform::runLater);
    }

    @Override
    public AvailabilityStatus getAvailability() {
        return this.availability;
    }

    @Override
    public void forceShutdown() {
        logger.warning("Directory handler shutdown was forced. Terminating executor immediate.y");
        this.pool.shutdownNow();
    }

    @Override
    public int getShutdownTimeout() {
        return this.maxShutDownTime;
    }

    @Override
    public boolean isTerminated() {
        boolean isTerminated = this.pool.isTerminated();
        if (isTerminated) {
            this.shutdownComplete.complete(null);
        }
        return isTerminated;
    }
    // endregion

    // === Utility Methods === \\

    /// Normalizes the path of a file to ensure universal file path structures everywhere.
    /// @param path a file with a path
    /// @return String normalization of the file path
    public static String normalizePath(File path) {
        if (path == null) {
            return null;
        }
        return path.toPath()
                .toAbsolutePath()
                .normalize()
                .toString();
    }

    /// Normalizes the path of a file and transforms it into lower case based on root locale.
    /// @param path a file with a path
    /// @return String normalization of the file path, ready for comparison between file paths
    public static String toComparison(File path) {
        if (path == null) {
            return null;
        }
        return normalizePath(path).toLowerCase(Locale.ROOT);
    }

    /// Prepares the given path to be used in an SQL query. Escapes `%` into `\%` and `_` into `\_`.
    /// Does not append or prefix %-symbols.
    /// @param path the path to be escaped
    /// @return the escaped path
    public static String escapePath(String path) {
        if (path == null) {
            return null;
        }
        return path
//                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    /// Parses the content of the given directory and retrieves all child items
    /// @param path a directory path to parse
    /// @return a list of all identified child items
    /// @throws IOException if the file operation cannot conclude
    /// @deprecated use {@link #asynchronouslyParseDirectory(String)}
    @Deprecated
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
                long size = Files.size(item);
                items.add(new ScannedItem(
                        f.getAbsoluteFile().getName(), filePath, fileType, lastModified, size, false
                ));
            }
        }
        return items;
    }

    /// Queues a directory parse with {@link #pool}.
    /// @param path the path to parse
    /// @return a `CompletableFuture` of the parsed directory content
    public CompletableFuture<ArrayList<ScannedItem>> asynchronouslyParseDirectory(String path) {
        logger.info("Asynchronously queueing directory parse: " + path);
        return CompletableFuture.supplyAsync(() -> {
            try {
                return this.parseDirectory(path);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, this.pool);
    }

    /// Retrieves information on the parent path of a scan-import
    /// @param path parent path
    /// @return information on the scanned parent
    /// @deprecated use {@link #asynchronouslyParseParent(String)}
    @Deprecated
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

    /// Queues an information fetch about the parent directory
    /// @param path parent directory
    /// @return a `CompletableFuture` of the received information
    public CompletableFuture<ScannedItem> asynchronouslyParseParent(String path) {
        logger.debug("Asynchronously queueing parent parse: " + path);
        return CompletableFuture.supplyAsync(() -> {
            return this.parseParent(path);
        }, this.pool);
    }

    // === Private Helper Methods === \\
    private void shutdown() {
        this.pool.shutdown();
        this.isShuttingDown = true;
    }

    /// Checks whether the provided path is a directory or a file
    /// @param path path
    /// @return `true` if the path points to a directory, otherwise `false`
    private boolean isDir(String path) {
        File f = new File(path);
        return f.isDirectory();
    }
}
