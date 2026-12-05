package com.hippo.ehviewer.subscription;

import android.database.Cursor;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import org.greenrobot.greendao.database.Database;
import org.greenrobot.greendao.database.DatabaseStatement;

import java.io.*;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** GreenDAO's database API backed by a separate Python stdlib SQLite connection. */
final class SqliteFixture implements Database, AutoCloseable {
    private final Process process;
    private final BufferedReader response;
    private final PrintWriter requests;
    private final Deque<Boolean> transactions = new ArrayDeque<>();
    Runnable beforeBegin;

    SqliteFixture(String python, String worker) throws IOException {
        process = new ProcessBuilder(python, "-B", "-u", worker, "--sqlite-worker")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        response = process.inputReader(StandardCharsets.UTF_8);
        requests = new PrintWriter(process.outputWriter(StandardCharsets.UTF_8), true);
    }

    private JSONArray query(String sql, Object[] args) {
        requests.println(JSON.toJSONString(List.of(sql, args == null ? List.of() : Arrays.asList(args))));
        try {
            String line = response.readLine();
            if (line == null) throw new IllegalStateException("SQLite worker stopped");
            JSONObject result = JSON.parseObject(line);
            if (result.containsKey("error")) throw new IllegalStateException(sql + ": " + result.getString("error"));
            return result.getJSONArray("rows");
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    long scalar(String sql, Object... args) {
        return query(sql, args).getJSONArray(0).getLongValue(0);
    }

    public Cursor rawQuery(String sql, String[] args) {
        JSONArray rows = query(sql, args);
        int[] position = {-1};
        return (Cursor) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Cursor.class},
                (proxy, method, values) -> switch (method.getName()) {
                    case "moveToFirst" -> { position[0] = 0; yield !rows.isEmpty(); }
                    case "moveToNext" -> ++position[0] < rows.size();
                    case "getCount" -> rows.size();
                    case "getLong" -> rows.getJSONArray(position[0]).getLongValue((int) values[0]);
                    case "getInt" -> rows.getJSONArray(position[0]).getIntValue((int) values[0]);
                    case "getString" -> rows.getJSONArray(position[0]).getString((int) values[0]);
                    case "close" -> null;
                    default -> throw new UnsupportedOperationException(method.toString());
                });
    }

    public DatabaseStatement compileStatement(String sql) {
        Map<Integer, Object> bindings = new TreeMap<>();
        return (DatabaseStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class[]{DatabaseStatement.class}, (proxy, method, values) -> {
                    switch (method.getName()) {
                        case "bindString", "bindLong" -> bindings.put((int) values[0], values[1]);
                        case "clearBindings" -> bindings.clear();
                        case "executeInsert" -> { query(sql, bindings.values().toArray()); return scalar("SELECT last_insert_rowid()"); }
                        case "close" -> { }
                        default -> throw new UnsupportedOperationException(method.toString());
                    }
                    return null;
                });
    }

    public void execSQL(String sql) { query(sql, null); }
    public void execSQL(String sql, Object[] args) { query(sql, args); }

    public void beginTransaction() {
        Runnable hook = beforeBegin;
        beforeBegin = null;
        if (hook != null) hook.run();
        execSQL("SAVEPOINT tx" + transactions.size());
        transactions.push(false);
    }

    public void setTransactionSuccessful() {
        transactions.pop();
        transactions.push(true);
    }

    public void endTransaction() {
        boolean success = transactions.pop();
        String name = "tx" + transactions.size();
        if (!success) execSQL("ROLLBACK TO " + name);
        execSQL("RELEASE " + name);
    }

    public boolean inTransaction() { return !transactions.isEmpty(); }
    public boolean isDbLockedByCurrentThread() { return inTransaction(); }
    public Object getRawDatabase() { return this; }
    public void close() {
        requests.close();
        try {
            process.waitFor();
            response.close();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }
}
