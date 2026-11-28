package uk.co.crimecraft.crimeserveressentials.module.alts;

import java.nio.file.Path;
import java.sql.*;
import java.util.*;

/** All calls belong to the module's single database worker, including close. No raw addresses. */
public final class AltStore implements AutoCloseable {
    public record Match(UUID uuid, String name, long lastShared, String status, String note, String reviewer) {}
    public record History(UUID uuid, String name, List<Match> matches) {}
    private final Connection db;
    public AltStore(Path path) throws SQLException {
        db = new org.sqlite.JDBC().connect("jdbc:sqlite:" + path.toAbsolutePath(), new Properties());
        try {
            execute("PRAGMA journal_mode=WAL");
            execute("PRAGMA busy_timeout=5000");
            execute("CREATE TABLE IF NOT EXISTS accounts (uuid TEXT PRIMARY KEY, name TEXT NOT NULL, last_seen INTEGER NOT NULL)");
            execute("CREATE TABLE IF NOT EXISTS connections (uuid TEXT NOT NULL, address TEXT NOT NULL, seen INTEGER NOT NULL)");
            execute("CREATE INDEX IF NOT EXISTS connections_address ON connections(address, seen)");
            execute("CREATE INDEX IF NOT EXISTS connections_seen ON connections(seen)");
            execute("CREATE TABLE IF NOT EXISTS pairs (a TEXT NOT NULL, b TEXT NOT NULL, last_shared INTEGER NOT NULL, last_alert INTEGER NOT NULL DEFAULT 0, status TEXT NOT NULL DEFAULT 'possible', note TEXT NOT NULL DEFAULT '', reviewer TEXT NOT NULL DEFAULT '', PRIMARY KEY(a,b))");
            execute("CREATE TABLE IF NOT EXISTS reviews (a TEXT NOT NULL, b TEXT NOT NULL, reviewed INTEGER NOT NULL, status TEXT NOT NULL, note TEXT NOT NULL, reviewer TEXT NOT NULL)");
            execute("CREATE INDEX IF NOT EXISTS pairs_last_shared ON pairs(last_shared)");
            execute("CREATE INDEX IF NOT EXISTS reviews_reviewed ON reviews(reviewed)");
        } catch (SQLException failure) { db.close(); throw failure; }
    }
    private void execute(String sql) throws SQLException { try (var s = db.createStatement()) { s.execute(sql); } }
    private void update(String sql, Object... args) throws SQLException {
        try (var s = statement(sql, args)) { s.executeUpdate(); }
    }
    private PreparedStatement statement(String sql, Object... args) throws SQLException {
        var s = db.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) s.setObject(i + 1, args[i]);
        return s;
    }
    private static String[] pair(UUID left, UUID right) {
        String a = left.toString(), b = right.toString();
        return a.compareTo(b) < 0 ? new String[]{a,b} : new String[]{b,a};
    }
    public List<Match> login(UUID uuid, String name, String address, long now, AltSettings settings) throws SQLException {
        db.setAutoCommit(false);
        try {
            purge(settings.cutoff(now));
            update("INSERT INTO accounts VALUES(?,?,?) ON CONFLICT(uuid) DO UPDATE SET name=excluded.name,last_seen=excluded.last_seen", uuid.toString(), name, now);
            var others = new ArrayList<UUID>();
            try (var s = statement("SELECT DISTINCT uuid FROM connections WHERE address=? AND uuid<>? AND seen>=?", address, uuid.toString(), settings.cutoff(now)); var rows = s.executeQuery()) {
                while (rows.next()) others.add(UUID.fromString(rows.getString(1)));
            }
            update("INSERT INTO connections VALUES(?,?,?)", uuid.toString(), address, now);
            var alerts = new ArrayList<Match>();
            for (var other : others) {
                var p = pair(uuid, other);
                update("INSERT INTO pairs(a,b,last_shared) VALUES(?,?,?) ON CONFLICT(a,b) DO UPDATE SET last_shared=excluded.last_shared", p[0],p[1],now);
                try (var s = statement("SELECT status,last_alert FROM pairs WHERE a=? AND b=?", p[0],p[1]); var rows = s.executeQuery()) {
                    rows.next();
                    if (!rows.getString(1).equals("household") && (rows.getLong(2) == 0 || now - rows.getLong(2) >= settings.cooldownMillis()))
                        alerts.add(match(other, now, rows.getString(1), "", ""));
                }
            }
            alerted(uuid, alerts, now);
            db.commit();
            return List.copyOf(alerts);
        } catch (SQLException | RuntimeException failure) { db.rollback(); throw failure; }
        finally { db.setAutoCommit(true); }
    }
    /** Persist the console/staff alert cooldown in the same transaction as its evidence. */
    public void alerted(UUID player, List<Match> matches, long now) throws SQLException {
        for (var match : matches) { var p = pair(player, match.uuid()); update("UPDATE pairs SET last_alert=? WHERE a=? AND b=?", now,p[0],p[1]); }
    }
    private Match match(UUID uuid, long seen, String status, String note, String reviewer) throws SQLException {
        try (var s = statement("SELECT name FROM accounts WHERE uuid=?", uuid.toString()); var rows = s.executeQuery()) {
            return new Match(uuid, rows.next() ? rows.getString(1) : uuid.toString(), seen,status,note,reviewer);
        }
    }
    public UUID resolve(String input) throws SQLException {
        try { return UUID.fromString(input); } catch (IllegalArgumentException ignored) {}
        try (var s = statement("SELECT uuid FROM accounts WHERE name=? COLLATE NOCASE", input); var rows = s.executeQuery()) {
            if (!rows.next()) throw new IllegalArgumentException("No recorded player found. Try their UUID.");
            UUID uuid = UUID.fromString(rows.getString(1));
            if (rows.next()) throw new IllegalArgumentException("That name is ambiguous; use a UUID.");
            return uuid;
        }
    }
    public History history(String input, int page) throws SQLException {
        var uuid = resolve(input);
        var matches = new ArrayList<Match>();
        try (var s = statement("SELECT a,b,last_shared,status,note,reviewer FROM pairs WHERE a=? OR b=? ORDER BY last_shared DESC,a,b LIMIT 11 OFFSET ?", uuid.toString(),uuid.toString(),(page-1L)*10); var rows = s.executeQuery()) {
            while (rows.next()) {
                var other = UUID.fromString(rows.getString(1).equals(uuid.toString()) ? rows.getString(2) : rows.getString(1));
                matches.add(match(other, rows.getLong(3),rows.getString(4),rows.getString(5),rows.getString(6)));
            }
        }
        return new History(uuid, match(uuid,0,"","","").name(),List.copyOf(matches));
    }
    public void review(String left, String right, String status, String note, String reviewer, long now) throws SQLException {
        if (!Set.of("possible","confirmed","household").contains(status)) throw new IllegalArgumentException("Use possible, confirmed or household.");
        if (note.isBlank() || note.length() > 256) throw new IllegalArgumentException("Review notes must contain 1–256 characters.");
        var a = resolve(left); var b = resolve(right);
        if (a.equals(b)) throw new IllegalArgumentException("Choose two different accounts.");
        var p = pair(a,b);
        db.setAutoCommit(false);
        try {
            try (var s = statement("UPDATE pairs SET status=?,note=?,reviewer=?,last_alert=0 WHERE a=? AND b=?",status,note,reviewer,p[0],p[1])) {
                if (s.executeUpdate() == 0) throw new IllegalArgumentException("These accounts have no recorded shared-address match.");
            }
            update("INSERT INTO reviews VALUES(?,?,?,?,?,?)",p[0],p[1],now,status,note,reviewer);
            db.commit();
        } catch (SQLException | RuntimeException failure) { db.rollback(); throw failure; }
        finally { db.setAutoCommit(true); }
    }
    public void purge(long cutoff) throws SQLException {
        update("DELETE FROM connections WHERE seen<?",cutoff);
        update("DELETE FROM reviews WHERE reviewed<? OR EXISTS(SELECT 1 FROM pairs WHERE pairs.a=reviews.a AND pairs.b=reviews.b AND last_shared<?)",cutoff,cutoff);
        update("DELETE FROM pairs WHERE last_shared<?",cutoff);
        update("DELETE FROM accounts WHERE last_seen<? AND NOT EXISTS(SELECT 1 FROM pairs WHERE a=accounts.uuid OR b=accounts.uuid)",cutoff);
    }
    @Override public void close() throws SQLException { db.close(); }
}
