package com.backtoend.file_management_system.error_handling;

import com.backtoend.file_management_system.logging.AppLogger;
import com.backtoend.file_management_system.logging.SourceLocation;
import com.backtoend.file_management_system.util.I18n;

import java.text.MessageFormat;

/// Record class to store feedback messages collected during a longer process.
/// Primarily used with {@link OperationResult} instances,
/// but also as standalone info storage.
/// @param key a String translation key
/// @param args variable arguments object used for formatting variables into translation texts via {@link MessageFormat#format(Object)}
/// @param source class and method that created this feedback message; relevant for logging
public record FeedbackMsg(
        String key, Object[] args, SourceLocation source
) {
    /// Shortcut to create feedback messages.\
    /// More convenient than using the default constructor because the default constructor
    /// does not allow `Object... args` but enforces `Object[] {}`.\
    /// Using default constructor: `new FeedbackMsg("message.translation.key", new Object[] { "One argument used" }, AppLogger.getCaller());`\
    /// With this method: `FeedbackMsg.create("message.translation.key", "sourceMethodName", "SourceClassName", "One argument used");`\
    /// Note that this method is advised to be used when working from within lambda expressions, passing `sourceMethod` and
    /// `sourceClass` as parameters to prevent source method names from showing up weird in log messages. If thread-safe readable
    /// logging is not an issue, use {@link #create(String, Object...)} instead. It fetches the source location automatically.
    /// @param key String translation key - not raw text
    /// @param sourceMethod name of the method through which this instance was created
    /// @param sourceClass name of the class from which this instance was created
    /// @param args optional and variable number of arguments to be formatted into the translation key
    ///             for displaying this message. Do not pass `null` as parameter.
    /// @return `FeedbackMsg` based on all four parameters
    public static FeedbackMsg create(String key, String sourceMethod, String sourceClass, Object... args) {
        return new FeedbackMsg(key, args, new SourceLocation(sourceClass, sourceMethod, Thread.currentThread().getName()));
    }

    /// Shortcut to create feedback messages.\
    /// More convenient than using the default constructor because the default constructor
    /// does not allow `Object... args` but enforces `Object[] {}`.\
    /// Using default constructor: `new FeedbackMsg("message.translation.key", new Object[] { "One argument used" }, AppLogger.getCaller());`\
    /// Using this method: `FeedbackMsg.create("message.translation.key", "One argument used");`\
    /// Note that this method utilizes {@link AppLogger#getCaller()} to obtain the contained source location,
    /// which may produce strange method names and possibly incorrect class names when logging or otherwise
    /// displaying this message. To ensure source class and method are listed correctly - especially when working with
    /// lambda expressions - use {@link #create(String, String, String, Object...)} instead.
    /// @param key String translation key - not raw text
    /// @param args optional and variable number of arguments to be formatted into the translation key
    ///             for displaying this message. Do not pass `null` as parameter.
    /// @return `FeedbackMsg` based on both arguments and the source location obtained through `AppLogger`
    public static FeedbackMsg create(String key, Object... args) {
        SourceLocation source = AppLogger.getCaller();
        return FeedbackMsg.create(key, source.sourceMethod(), source.sourceClass(), args);
    }

    /// Transforms the stored translation key into a String translation, which is then formatted with all
    /// stored arguments.
    /// @return a printable String
    public String getMsg() {
        I18n i = I18n.getInstance();
        return MessageFormat.format(
                i.get(key), args
        );
    }

    /// Creates a loggable message from the result of {@link #getMsg()} and the stored source location.
    /// Messages are formatted into `Message: [{effective class name} / {source method name}] {message}`.
    /// @return a loggable String
    public String logMsg() {
        return (
                "Message: [" + source.getEffectiveClassName() + " / "
                + source.sourceMethod() + "] " + getMsg()
                );
    }
}
