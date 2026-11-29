/*
 * This file is part of PluginsLib, licensed under the MIT License.
 *
 * Copyright (c) Lorenzo0111
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package me.lorenzo0111.pluginslib.database.objects;

import me.lorenzo0111.pluginslib.StringUtils;
import me.lorenzo0111.pluginslib.database.DatabaseSerializable;
import me.lorenzo0111.pluginslib.database.connection.IConnectionHandler;
import me.lorenzo0111.pluginslib.database.connection.JavaConnection;
import me.lorenzo0111.pluginslib.database.query.Queries;
import me.lorenzo0111.pluginslib.scheduler.IScheduler;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * SQL Table
 */
@SuppressWarnings("unused")
public class Table {
    private final IScheduler scheduler;
    private final IConnectionHandler connection;
    private final String name;
    private final List<Column> columns;

    /**
     * @param scheduler Scheduler
     * @param connection SQL Connection
     * @param name Name of the table
     * @param columns List of columns
     * @see Column
     * @deprecated Use {@link Table#Table(IScheduler, IConnectionHandler, String, List)}
     */
    @Deprecated
    public Table(IScheduler scheduler, Connection connection, String name, List<Column> columns) {
        this(scheduler,new JavaConnection(connection),name,columns);
    }

    public Table(IScheduler scheduler, IConnectionHandler connection, String name, List<Column> columns) {
        this.scheduler = scheduler;
        this.connection = connection;
        this.name = name;
        this.columns = columns;
    }

    /**
     * Create the table in the database
     */
    public void create() {
        this.run(() -> {
            StringBuilder query = new StringBuilder(Queries.builder().query(Queries.CREATE_START).table(name).build());

            columns.forEach(column -> query.append(String.format("`%s` %s,",column.getName(),column.getType())));

            try {
                this.update(StringUtils.removeLastChar(query.toString()) + ");");
            } catch (SQLException ex) {
                ex.printStackTrace();
            }
        });
    }

    /**
     * Convert a ResultSet to a Database Serializable
     * @param set ResultSet to convert
     * @param serializable an instance of a serializable that has the {@link DatabaseSerializable#from(Map)} method
     * @return A future with a list of serializable
     */
    public CompletableFuture<List<DatabaseSerializable>> convertResult(ResultSet set, DatabaseSerializable serializable) {
        CompletableFuture<List<DatabaseSerializable>> future = new CompletableFuture<>();

        this.run(() -> {
            try {
                List<DatabaseSerializable> list = new ArrayList<>();

                while (set.next()) {
                    Map<String,Object> map = new HashMap<>();
                    columns.forEach((column) -> {
                        try {
                            map.put(column.getName(),set.getObject(column.getName()));
                        } catch (SQLException e) {
                            e.printStackTrace();
                        }
                    });
                    list.add(serializable.from(map));
                }

                future.complete(list);

            } catch (SQLException e) {
                e.printStackTrace();
            }
        });

        return future;
    }

    /**
     * Get all items from table
     * @return a future with all the entries of the table, completed exceptionally if the query fails.
     * The result set must be closed after reading it, this also closes its statement and gives a pooled connection
     * back to its pool. With a pooled connection, reading all the rows also closes it
     */
    public CompletableFuture<ResultSet> all() {
        CompletableFuture<ResultSet> future = new CompletableFuture<>();

        this.run(() -> {
            try {
                future.complete(this.query(Queries.builder().query(Queries.ALL).table(name).build()));
            } catch (SQLException e) {
                e.printStackTrace();
                future.completeExceptionally(e);
            }
        });

        return future;
    }

    /**
     * Add a {@link DatabaseSerializable} to the table
     * @param serializable Item to add to the table
     */
    public void add(DatabaseSerializable serializable) {
        this.run(() -> {
            try {
                StringBuilder builder = new StringBuilder(Queries.builder().query(Queries.INSERT_START).table(name).build());

                Map<String,Object> map = serializable.serialize();

                for (String column : map.keySet()) {
                    builder.append(column).append(",");
                }

                builder = new StringBuilder(StringUtils.removeLastChar(builder.toString()));

                builder.append(")");

                builder.append(" VALUES (");

                for (int i = 0; i < map.size(); i++) {
                    builder.append("?,");
                }

                builder = new StringBuilder(StringUtils.removeLastChar(builder.toString()));

                builder.append(");");

                this.update(builder.toString(), map.values().toArray());
            } catch (SQLException ex) {
                ex.printStackTrace();
            }
        });
    }

    /**
     * Clear the table
     */
    public void clear() {
        this.run(() -> {
            try {
                this.update(Queries.builder().query(Queries.CLEAR).table(name).build());
            } catch (SQLException ex) {
                ex.printStackTrace();
            }
        });
    }

    /**
     * Remove something from the table
     * @param key key to find
     * @param value Value of the key
     * @return A completable future with the amount of the affected tables, completed exceptionally if the query fails
     */
    public CompletableFuture<Integer> removeWhere(String key, Object value) {
        final CompletableFuture<Integer> completableFuture = new CompletableFuture<>();

        this.run(() -> {
            try {
                completableFuture.complete(this.update(Queries.builder().query(Queries.DELETE_WHERE).table(name).keys(key).build(), new Object[]{value}));
            } catch (SQLException e) {
                e.printStackTrace();
                completableFuture.completeExceptionally(e);
            }
        });

        return completableFuture;
    }

    /**
     * Remove something from the table
     * @param key key to find
     * @param serializable serializable that contains the key
     * @return A completable future with the amount of the affected tables
     */
    public CompletableFuture<Integer> removeWhere(String key, DatabaseSerializable serializable) {
        return this.removeWhere(key,serializable.serialize().get(key));
    }

    /**
     * Find something inside the table
     * @param key Key to find
     * @param value Value to find
     * @return A future with the matching entries, completed exceptionally if the query fails.
     * The result set must be closed after reading it, this also closes its statement and gives a pooled connection
     * back to its pool. With a pooled connection, reading all the rows also closes it
     */
    public CompletableFuture<ResultSet> find(String key, Object value) {
        final CompletableFuture<ResultSet> completableFuture = new CompletableFuture<>();

        this.run(() -> {
            try {
                completableFuture.complete(this.query(Queries.builder().query(Queries.FIND).table(name).keys(key).build(), new Object[]{value}));
            } catch (SQLException e) {
                e.printStackTrace();
                completableFuture.completeExceptionally(e);
            }
        });

        return completableFuture;
    }

    /**
     * Run an update and release its resources
     * @param sql Query to execute
     * @param parameters Parameters of the query
     * @return amount of the affected rows
     * @throws SQLException if something goes wrong
     */
    private int update(String sql, Object... parameters) throws SQLException {
        final Connection connection = getConnection();

        try (Connection ignored = this.connection.isPooled() ? connection : null;
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }

            return statement.executeUpdate();
        }
    }

    /**
     * Run a query, its resources are released together with the result set
     * @param sql Query to execute
     * @param parameters Parameters of the query
     * @return the open result set
     * @throws SQLException if something goes wrong, the resources are already released
     */
    private ResultSet query(String sql, Object... parameters) throws SQLException {
        final Connection connection = getConnection();
        PreparedStatement statement = null;

        try {
            statement = connection.prepareStatement(sql);

            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }

            ResultSet resultSet = statement.executeQuery();
            // Must be set before handing out the result set, the caller may close it right away
            statement.closeOnCompletion();
            return this.connection.isPooled() ? releasing(resultSet, connection) : resultSet;
        } catch (SQLException | RuntimeException e) {
            closeSuppressed(statement, e);
            if (this.connection.isPooled()) {
                closeSuppressed(connection, e);
            }
            throw e;
        }
    }

    private static void closeSuppressed(AutoCloseable closeable, Exception cause) {
        if (closeable == null) return;

        try {
            closeable.close();
        } catch (Exception e) {
            cause.addSuppressed(e);
        }
    }

    /**
     * Wrap a result set to give its connection back to the pool when it is closed or all the rows have been read
     * @param resultSet Result set to wrap
     * @param connection Pooled connection of the result set
     * @return the wrapped result set
     */
    private static ResultSet releasing(ResultSet resultSet, Connection connection) {
        final boolean[] exhausted = {false};

        return (ResultSet) Proxy.newProxyInstance(Table.class.getClassLoader(), new Class<?>[]{ResultSet.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "equals":
                    return proxy == args[0];
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "close":
                    try (Connection ignored = connection) {
                        resultSet.close();
                    }
                    return null;
                case "next":
                    if (exhausted[0]) return false;
                    if (resultSet.next()) return true;

                    exhausted[0] = true;
                    try (Connection ignored = connection) {
                        resultSet.close();
                    }
                    return false;
                default:
                    try {
                        return method.invoke(resultSet, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
            }
        });
    }

    /**
     * Run something async
     * @param runnable Runnable to run
     */
    public void run(Runnable runnable) {
        scheduler.async(runnable);
    }

    /**
     * @return Name of the table
     */
    public String getName() {
        return name;
    }

    /**
     * @return Connection, it must be closed after using it if the handler {@link IConnectionHandler#isPooled()}
     * @throws SQLException if something goes wrong
     */
    public Connection getConnection() throws SQLException {
        return connection.getConnection();
    }

    /**
     * @return Table columns
     */
    public List<Column> getColumns() {
        return columns;
    }
}