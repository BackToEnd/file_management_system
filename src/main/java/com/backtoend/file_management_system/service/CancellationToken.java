package com.backtoend.file_management_system.service;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

/// Thread-safe cancellation tracker class. This allows communicating
/// task cancellation to other systems
/// @author Rogue049
public class CancellationToken {
    private final AtomicBoolean canceled = new AtomicBoolean(false);

    public void cancel() {
        canceled.set(true);
    }

    public boolean isCanceled() {
        return canceled.get();
    }

    public void throwIfCanceled() {
        if (isCanceled()) {
            throw new CancellationException();
        }
    }
}
