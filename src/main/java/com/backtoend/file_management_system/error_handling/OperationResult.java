package com.backtoend.file_management_system.error_handling;

import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.logging.SourceLocation;

import java.util.ArrayList;

/// Record class for storing information on operations, their progress, and their success.\
/// For easier usage, use `OperationResult.create()`, `OperationResult.success()`, `OperationResult.canceled()`,
/// `OperationResult.warning()`, and `OperationResult.failed()` instead.\
/// Each of these methods accepts varying numbers of arguments, greatly allowing you to reduce clutter in your code,
/// and also serve as shortcuts for creating successful, canceled, warning, and failed operation results.
/// @param status status of the operation. `SUCCESS` if it completed without any issues, `CANCELED` if it
///               was canceled before completing, `WARNING` if it did not complete, but did not encounter any
///               fatal problems either, and `FAILED` if it did encounter a fatal problem.
/// @param value the return value of the process
/// @param msgs a list of `FeedbackMsg`s documenting operation progress. Should generally speaking not be `null`,
///             but is theoretically allowed to be.
/// @param source method and class that created this `OperationResult`
/// @param error nullable `Throwable` to attach a thrown exception or error if one was encountered. Can be `null`.
/// @param <T> the return type of the process
/// @author Rogue049
public record OperationResult<T>(
        OperationStatus status,
        T value,
        ArrayList<FeedbackMsg> msgs,
        SourceLocation source,
        Throwable error
) {
    /// Enum documenting the status of an operation.
    /// - `SUCCESS`: operation concluded without any fatal issues or interruptions. Does not mean the result is usable.
    /// - `CANCELED`: operation was canceled before it was allowed to complete. Currently unused.
    /// - `WARNING`: operation was rejected before any fatal issues were encountered. Does not require recovery or user input.
    /// - `FAILED`: operation encountered a fatal issue and could not complete, or was forced to stop - e.g. to preserve DB integrity.
    /// @author Rogue049
    public enum OperationStatus {
        SUCCESS,
        CANCELED,
        WARNING,
        FAILED
    }
    
    // "Constructors"
    // region Complete constructor
    /// Creates a new `OperationResult` from all provided arguments. It's advised to use `success()`,
    /// `canceled()`, `warning()`, or `failed()` if the operation status is known when creating the `OperationResult`.\
    /// `status`, `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param status status of the operation
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param source method and class that created this `OperationResult`
    /// @param error an encountered exception or error
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> create(
            OperationStatus status, T value, ArrayList<FeedbackMsg> msgs,
            SourceLocation source, Throwable error
    ) {
        return new OperationResult<>(status, value, msgs, source, error);
    }
    /// Creates a new `OperationResult` from all provided arguments. It's advised to use `success()`,
    /// `canceled()`, `warning()`, or `failed()` if the operation status is known when creating the `OperationResult`.\
    /// `status`, `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param status status of the operation
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param source method and class that created this `OperationResult`
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> create(
            OperationStatus status, T value, ArrayList<FeedbackMsg> msgs,
            SourceLocation source
    ) {
        return new OperationResult<>(status, value, msgs, source, null);
    }
    /// Creates a new `OperationResult` from all provided arguments. It's advised to use `success()`,
    /// `canceled()`, `warning()`, or `failed()` if the operation status is known when creating the `OperationResult`.\
    /// `status`, `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param status status of the operation
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param error an encountered exception or error
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> create(
            OperationStatus status, T value, ArrayList<FeedbackMsg> msgs,
            Throwable error
    ) {
        SourceLocation source = AppLogger.getCaller();
        return new OperationResult<>(status, value, msgs, source, error);
    }
    /// Creates a new `OperationResult` from all provided arguments. It's advised to use `success()`,
    /// `canceled()`, `warning()`, or `failed()` if the operation status is known when creating the `OperationResult`.\
    /// `status`, `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param status status of the operation
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> create(
            OperationStatus status, T value, ArrayList<FeedbackMsg> msgs
    ) {
        SourceLocation source = AppLogger.getCaller();
        return new OperationResult<>(status, value, msgs, source, null);
    }
    // endregion
    // region Successful operations
    /// Creates a successful `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param source method and class that created this `OperationResult`
    /// @param error an encountered exception or error
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> success(
            T value, ArrayList<FeedbackMsg> msgs,
            SourceLocation source, Throwable error
    ) {
        return create(OperationStatus.SUCCESS, value, msgs, source, error);
    }
    /// Creates a successful `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param source method and class that created this `OperationResult`
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> success(
            T value, ArrayList<FeedbackMsg> msgs,
            SourceLocation source
    ) {
        return success(value, msgs, source, null);
    }
    /// Creates a successful `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param error an encountered exception or error
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> success(
            T value, ArrayList<FeedbackMsg> msgs,
            Throwable error
    ) {
        SourceLocation source = AppLogger.getCaller();
        return success(value, msgs, source, error);
    }
    /// Creates a successful `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> success(
            T value, ArrayList<FeedbackMsg> msgs
    ) {
        SourceLocation source = AppLogger.getCaller();
        return success(value, msgs, source, null);
    }
    // endregion
    // region Canceled operations
    /// Creates a canceled `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param source method and class that created this `OperationResult`
    /// @param error an encountered exception or error
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> canceled(
            T value, ArrayList<FeedbackMsg> msgs,
            SourceLocation source, Throwable error
    ) {
        return create(OperationStatus.CANCELED, value, msgs, source, error);
    }
    /// Creates a canceled `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param source method and class that created this `OperationResult`
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> canceled(
            T value, ArrayList<FeedbackMsg> msgs,
            SourceLocation source
    ) {
        return canceled(value, msgs, source, null);
    }
    /// Creates a canceled `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param error an encountered exception or error
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> canceled(
            T value, ArrayList<FeedbackMsg> msgs,
            Throwable error
    ) {
        SourceLocation source = AppLogger.getCaller();
        return canceled(value, msgs, source, error);
    }
    /// Creates a canceled `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> canceled(
            T value, ArrayList<FeedbackMsg> msgs
    ) {
        SourceLocation source = AppLogger.getCaller();
        return canceled(value, msgs, source, null);
    }
    // endregion
    // region Operations that resulted in warnings
    /// Creates a warning `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param source method and class that created this `OperationResult`
    /// @param error an encountered exception or error
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> warning(
            T value, ArrayList<FeedbackMsg> msgs,
            SourceLocation source, Throwable error
    ) {
        return create(OperationStatus.WARNING, value, msgs, source, error);
    }
    /// Creates a warning `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param source method and class that created this `OperationResult`
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> warning(
            T value, ArrayList<FeedbackMsg> msgs,
            SourceLocation source
    ) {
        return warning(value, msgs, source, null);
    }
    /// Creates a warning `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param error an encountered exception or error
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> warning(
            T value, ArrayList<FeedbackMsg> msgs,
            Throwable error
    ) {
        SourceLocation source = AppLogger.getCaller();
        return warning(value, msgs, source, error);
    }
    /// Creates a warning `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> warning(
            T value, ArrayList<FeedbackMsg> msgs
    ) {
        SourceLocation source = AppLogger.getCaller();
        return warning(value, msgs, source, null);
    }
    // endregion
    // region Failed operations
    /// Creates a failed `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param source method and class that created this `OperationResult`
    /// @param error an encountered exception or error
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> failed(
            T value, ArrayList<FeedbackMsg> msgs,
            SourceLocation source, Throwable error
    ) {
        return create(OperationStatus.FAILED, value, msgs, source, error);
    }
    /// Creates a failed `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param source method and class that created this `OperationResult`
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> failed(
            T value, ArrayList<FeedbackMsg> msgs,
            SourceLocation source
    ) {
        return failed(value, msgs, source, null);
    }
    /// Creates a failed `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @param error an encountered exception or error
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> failed(
            T value, ArrayList<FeedbackMsg> msgs,
            Throwable error
    ) {
        SourceLocation source = AppLogger.getCaller();
        return failed(value, msgs, source, error);
    }
    /// Creates a failed `OperationResult` from all provided arguments.
    /// `value`, and `msgs` are required at all times. `source` and `error` are optional and can be omitted.\
    /// Do not pass `null` as `source`. If you do not want to pass a `source` value, omit it. If `source` is
    /// omitted, its value is retrieved via {@link AppLogger#getCaller()}, which may produce incoherent class
    /// and method names if called from within lambda expressions. For thread- and lambda-safe logging, please
    /// do not omit `source`.\
    /// If no throwable was caught, either omit it or pass `null`.
    /// @param value return value of the operation
    /// @param msgs a list of progress messages
    /// @return the new `OperationResult`
    /// @param <T> datatype returned by the operation
    public static <T> OperationResult<T> failed(
            T value, ArrayList<FeedbackMsg> msgs
    ) {
        SourceLocation source = AppLogger.getCaller();
        return failed(value, msgs, source, null);
    }
    // endregion

    // Shortcuts to determine operation status

    /// Shortcut to check if this `OperationResult` is successful.
    /// @return `true` if it's successful, otherwise `false`
    public boolean isSuccess() {
        return this.status == OperationStatus.SUCCESS;
    }
    /// Shortcut to check if this `OperationResult` is canceled.
    /// @return `true` if it's canceled, otherwise `false`
    public boolean isCanceled() {
        return this.status == OperationStatus.CANCELED;
    }
    /// Shortcut to check if this `OperationResult` is a warning.
    /// @return `true` if it's a warning, otherwise `false`
    public boolean isWarning() {
        return this.status == OperationStatus.WARNING;
    }
    /// Shortcut to check if this `OperationResult` is failed.
    /// @return `true` if it's failed, otherwise `false`
    public boolean isFailed() {
        return this.status == OperationStatus.FAILED;
    }

    /// Iterates over all messages contained within {@link #msgs} to return a list of
    /// printable messages, which can be displayed to the user.
    /// @return a list of printable Strings
    /// @see FeedbackMsg#getMsg()
    public ArrayList<String> getPrintableMsgs() {
        if (msgs == null) { return null; }
        ArrayList<String> result = new ArrayList<>();
        msgs.forEach(m -> {
            result.add(m.getMsg());
        });
        return result;
    }

    /// Iterates over all messages contained within {@link #msgs} to return a list of
    /// loggable messages, which contain source class and method.
    /// @return a list of loggable Strings
    /// @see FeedbackMsg#logMsg()
    public ArrayList<String> getLoggableMsgs() {
        if (msgs == null) { return null; }
        ArrayList<String> result = new ArrayList<>();
        msgs.forEach(m -> {
            result.add(m.logMsg());
        });
        return result;
    }
}
