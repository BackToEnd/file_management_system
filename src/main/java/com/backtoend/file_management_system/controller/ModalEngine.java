package com.backtoend.file_management_system.controller;

import com.backtoend.file_management_system.logging.AppLogger;
import javafx.application.Platform;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;

/// Main modal controller class. This one should be the only
/// class responsible for showing modal containers.\
/// It contains methods around displaying only one modal at a time, and
/// queueing any additional modals requested to be displayed while one is
/// already visible.\
/// All methods provided by this class are designed to function with any
/// sort of modal. The result should be handled by {@link IModalController}
/// and {@link IShowModal} instances respectively.\
/// Internally, modals are identified a String name,
/// obtained through {@link IShowModal#getModalName()}. This name is relevant
/// for displaying modals because it identifies modals of the same type. A
/// modal handler that defines {@link IShowModal#acceptsOwnDuplicate()} as
/// `return false;` cannot be shown if a modal of the same name is already being
/// displayed.
/// @author Rogue049
public class ModalEngine {
    private static final AppLogger logger = AppLogger.getLogger(ModalEngine.class);
    private final ArrayDeque<QueuedModal> queue;
    private QueuedModal currentModal;

    /// Record class tracking a modal handler and its associated `CompletableFuture`.
    /// @param modal a fully configured modal handler that can show its modal if
    ///              {@link IShowModal#showModal(CompletableFuture, Runnable)} is called
    /// @param result a completable future representing the completion of this modal's lifecycle
    public record QueuedModal(IShowModal modal, CompletableFuture<Void> result) { }
    public ModalEngine() {
        this.queue = new ArrayDeque<>();
        this.currentModal = null;
    }

    /// Queues a new modal to be displayed.\
    /// Currently, this method will queue any requested modal that respects the queue,
    /// and will immediately show any modal that does not. When passing a modal that
    /// cannot be shown two or more times at once, have its {@link IShowModal#respectsQueue()}
    /// method return `true`. Proper processing of such modals will be supported in future versions.
    /// @param modal a fully configured modal handler
    /// @return a completable future representing the end of the modal's lifecycle
    public CompletableFuture<Void> queueModal(IShowModal modal) {
        logger.debug("Queuing modal display");
        CompletableFuture<Void> result = new CompletableFuture<>();
        if (modal.respectsQueue()) {
            Platform.runLater(() -> {
                this.queue.offer(
                        new QueuedModal(modal, result)
                );
                logger.trace("Queued modal; finding next to display");
                this.displayNext();
            });
        } else {
            Platform.runLater(() -> modal.showModal(result, null));
        }
        return result;
    }

    // === Private Helper Methods === \\
    /// This method should be called whenever a modal is queued or closed. It picks the next modal
    /// from {@link #queue} and displays it.
    /// @throws AssertionError if this method is called on any thread other than the FX thread
    private void displayNext() {
        // Verifying that this method is **only** called on the FX thread
        assert Platform.isFxApplicationThread() : "Cannot display modals from threads other than the FX thread";
        if (this.currentModal != null) {
            logger.trace("Already displaying a modal, skipping");
            return;
        }
        QueuedModal next = this.queue.poll();
        if (next == null) {
            logger.trace("Queue is empty, skipping");
            return;
        }
        logger.debug("Displaying next modal in queue");
        this.currentModal = next;
        next.modal.showModal(next.result, this::closeModal);
    }

    /// Clears {@link #currentModal} and calls {@link #displayNext()} to show the next modal
    /// if one is available.\
    /// This method does not complete any completable futures.
    /// @throws AssertionError if this method is called on any thread other than the FX thread
    private void closeModal() {
        // Verifying that this method is **only** called on the FX thread
        assert Platform.isFxApplicationThread() : "Cannot display next modal on threads other than the FX thread";
        logger.debug("Modal closed");
        this.currentModal = null;
        displayNext();
    }
}
