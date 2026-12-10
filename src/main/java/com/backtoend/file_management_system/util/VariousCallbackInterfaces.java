package com.backtoend.file_management_system.util;

import com.backtoend.file_management_system.error_handling.OperationResult;

import java.sql.Connection;
import java.sql.SQLException;

/// A collection of a few callback interfaces that are used across the entire application
/// and do not belong into one single owner class.
/// @author Rogue049
public class VariousCallbackInterfaces {
    /// Boolean bi-consumer interface; accepts two parameters and returns a boolean value.
    /// @param <T> datatype of the first parameter, `t`
    /// @param <U> datatype of the second parameter, `u`
    /// @author Rogue049
    @FunctionalInterface
    public interface IBooleanBiConsumer<T, U>{
        /// Executes the callback method with both parameters `t` and `u`, and returns a boolean.
        /// @param t first parameter of datatype `T`
        /// @param u second parameter of datatype `U`
        /// @return a boolean
        boolean accept(T t, U u);
    }

    /// Void tri-consumer interface - mostly relevant for logging. Accepts three parameters
    /// and returns nothing.
    /// @param <T> datatype of the first parameter, `t`
    /// @param <U> datatype of the second parameter, `u`
    /// @param <V> datatype of the third parameter, `v`
    /// @author Rogue049
    @FunctionalInterface
    public interface ITriConsumer<T, U, V> {
        /// Executes the callback method with all three parameters `t`, `u`, and `v`, and returns nothing.
        /// @param t first parameter of type `T`
        /// @param u second parameter of type `U`
        /// @param v third parameter of type `V`
        void accept(T t, U u, V v);
    }
}
