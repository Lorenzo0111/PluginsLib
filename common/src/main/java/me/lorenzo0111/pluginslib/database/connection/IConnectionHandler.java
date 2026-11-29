package me.lorenzo0111.pluginslib.database.connection;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Connection handler
 */
public interface IConnectionHandler {
    /**
     * @return a database connection
     * @throws SQLException if something went wrong
     */
    Connection getConnection() throws SQLException;

    /**
     * @return true if every call to {@link #getConnection()} borrows a connection that must be closed after using it,
     * false if the connection is shared and must be kept open
     */
    default boolean isPooled() {
        return false;
    }

    void close() throws SQLException;
}
