package com.backtoend.file_management_system.util;

import javafx.application.Platform;

import java.util.concurrent.CompletableFuture;

/// Interface to assist with classes containing an {@link java.util.concurrent.ExecutorService};
/// provides common methods to be implemented by all of them
/// @author Rogue049
public interface IRequiresShutdown {
    /// Returns the `CompletableFuture` created by every class that requires
    /// a proper shut-down. The `CompletableFuture` is completed by the service
    /// class as soon as it has successfully shut down. This method should
    /// only be called from {@link com.backtoend.file_management_system.MainApplication},
    /// after creating all instances of classes implementing this interface.
    /// @return a `CompletableFuture` that is completed as soon as this
    /// service has shut down
    CompletableFuture<Void> awaitShutdown();

    /// Tells this class to shut down its executors or ongoing processes.
    /// @return  a completable future that completes with the value `true` if
    /// the service was shut down within the shutdown timer specified
    /// in the constructor, and otherwise completes with the value
    /// `false`. Completes exceptionally if an {@link InterruptedException}
    /// is thrown.
    CompletableFuture<Boolean> initiateShutdown();

    /// Tells this class to terminate all processes immediately.
    /// This method should never have to be called, ideally. When implementing
    /// this method, a warning should be printed in the logs.
    void forceShutDown();

    /// Updates this class's availability status
    /// @param status the new status
    void setStatus(AvailabilityStatus status);

    /// Default method that should be called in the constructor of
    /// any class implementing this interface; automatically
    /// marks the instance as `OFFLINE` if the completable future returned
    /// by {@link #awaitShutdown()} completes without exception.
    default void markTerminated() {
        awaitShutdown().whenComplete((result, error) -> {
            if (error == null) {
                Platform.runLater(() -> setStatus(AvailabilityStatus.OFFLINE));
            }
        });
    }

    /// Enum tracking all possible availability states of any class
    /// implementing this interface:
    /// - `AVAILABLE`: service is up and running, ready to perform tasks
    /// - `BUSY`: service is currently working on something and cannot be used by
    /// other classes; currently unused since all executor service classes work
    /// concurrently and can queue tasks if at maximum capacity
    /// - `SHUTTING_DOWN`: service is currently being shut down or was interrupted.
    /// This does not automatically mean that the service is no longer accepting
    /// tasks; implementation and usage of this status depend on the class
    /// - `OFFLINE`: service has shut down and is no longer available
    enum AvailabilityStatus {
        AVAILABLE,
        BUSY,
        SHUTTING_DOWN,
        OFFLINE
    }
}
